package com.mindunlock.app.data.repository

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.mindunlock.app.data.local.ReaderMedia
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class SyncImagesTest {
    private val path = "تصویر/درس 1.png"
    private val data = ByteArray(64007) { it.toByte() }
    private val hash = MessageDigest.getInstance("SHA-256").digest(data).joinToString("") { "%02x".format(it) }

    private fun files(name: String = path, length: Long = data.size.toLong()) = JsonArray().apply {
        add(JsonObject().apply {
            addProperty("path",name)
            addProperty("url","https://example.invalid/ignore")
            addProperty("size",length)
            addProperty("sha256",hash)
        })
    }

    @Test fun streamsExactBytesRejectsCorruptOrLongInputAndPreservesLegacyCopy() = runBlocking {
        val root = Files.createTempDirectory("mu-img").toFile()
        try {
            val original = File(root,path)
            original.parentFile!!.mkdirs()
            original.writeText("old")
            val image = SyncImages.plan(root,setOf(path),files()).single()
            SyncImages.stage(root,image,data.inputStream())
            assertEquals("old",original.readText())
            assertArrayEquals(data,ReaderMedia.verifiedFile(root,image)!!.readBytes())
            for (bad in listOf(data.copyOf(data.size-1),data + 1.toByte(),ByteArray(data.size))) {
                assertTrue(runCatching { SyncImages.stage(root,image,bad.inputStream()) }.isFailure)
                assertArrayEquals(data,ReaderMedia.verifiedFile(root,image)!!.readBytes())
            }
            assertTrue(root.walk().none { it.name.endsWith(".part") })
        } finally { root.deleteRecursively() }
    }

    @Test fun cancellationRemovesTempAndRejectsDirectoryAlias() = runBlocking {
        val root = Files.createTempDirectory("mu-img")
        val outside = Files.createTempDirectory("mu-out")
        try {
            val image = SyncImages.plan(root.toFile(),setOf(path),files()).single()
            val link = Files.createSymbolicLink(root.resolve(".objects"),outside)
            assertTrue(runCatching { SyncImages.stage(root.toFile(),image,data.inputStream()) }.isFailure)
            assertTrue(outside.toFile().listFiles()!!.isEmpty())
            Files.delete(link)
            val job = launch {
                val worker = currentCoroutineContext()
                SyncImages.stage(root.toFile(),image,object : ByteArrayInputStream(data) {
                    override fun read(b: ByteArray, off: Int, len: Int): Int {
                        worker.cancel()
                        return super.read(b,off,len)
                    }
                })
            }
            job.join()
            assertTrue(job.isCancelled)
            assertTrue(root.toFile().walk().none { it.isFile })
        } finally {
            Files.deleteIfExists(root.resolve(".objects"))
            root.toFile().deleteRecursively()
            outside.toFile().deleteRecursively()
        }
    }

    @Test fun planRejectsDuplicatesTraversalMissingMetadataAndOversizeBeforeWriting() {
        val root = File("not-created")
        val duplicate = files().apply { add(get(0)) }
        for (manifest in listOf(duplicate,files(length=41L*1024*1024),files(length=0),JsonArray())) {
            assertThrows(IllegalArgumentException::class.java) { SyncImages.plan(root,setOf(path),manifest) }
        }
        for (bad in listOf("../x.png","img/%2e%2e/x.png","/media/other.png","hidden.html")) {
            assertThrows(IllegalArgumentException::class.java) { SyncImages.plan(root,setOf(bad),files(bad)) }
        }
        assertTrue(SyncImages.plan(root,emptySet(),files()).isEmpty())
    }
}
