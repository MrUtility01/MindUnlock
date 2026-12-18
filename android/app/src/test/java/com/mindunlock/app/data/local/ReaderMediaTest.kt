package com.mindunlock.app.data.local

import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ReaderMediaTest {
    @Test fun exactLocalRefsAreDeduplicatedAndBounded() {
        val item = ContentItemEntity("u","c",content = "![الف](/media/a/same.png) ![ب](b/same.png) ![ج](a/same.png)",
            metadataJson = """{"image_path":"media/a/تصویر%20من.webp?x=3"}""")
        assertEquals(listOf("a/same.png","b/same.png","a/تصویر من.webp"), ReaderMedia.references(item))
        val many = item.copy(content=(0..200).joinToString(" ") { "![](/media/$it.png)" })
        assertEquals(51, ReaderMedia.references(many).size)
    }

    @Test fun rejectsTraversalSchemesAndAmbiguousNames() {
        for (path in listOf("https://x/a.jpg","file:///dir/a.jpg","../a.jpg","media/%2e%2e/a.png",
            "x%00/a.png","/sdcard/a.jpg","/media//a.jpg","a%5Cb.png","c:a.webp","x.svg","x%252f.png")) {
            assertNull(path, ReaderMedia.relativePath(path))
        }
    }

    @Test fun hashSizeAndSymlinkAreCheckedBeforeDecoding() = runBlocking {
        val dir = Files.createTempDirectory("mu-media").toFile()
        try {
            val root = File(dir, "media").apply { mkdir() }
            val image = File(root,"image.png").apply { writeText("synthetic") }
            val hash = MessageDigest.getInstance("SHA-256").digest(image.readBytes()).joinToString("") { "%02x".format(it) }
            val entry = MediaCacheEntity("image.png", image.absolutePath, hash, image.length())
            assertEquals(image, ReaderMedia.verifiedFile(root, entry))
            assertNull(ReaderMedia.verifiedFile(root, entry.copy(sha256 = "0".repeat(64))))
            assertNull(ReaderMedia.verifiedFile(root, entry.copy(size = 2)))
            val outside = File(dir, "other.png").apply { writeText("synthetic") }
            assertNull(ReaderMedia.verifiedFile(root, entry.copy(localPath = outside.path)))
            image.delete()
            Files.createSymbolicLink(image.toPath(), outside.toPath())
            assertNull(ReaderMedia.verifiedFile(root, entry))
        } finally { dir.deleteRecursively() }
        Unit
    }
}
