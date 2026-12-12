package com.mindunlock.app

import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class StorageUsageTest {
    @Test fun cacheWalkDoesNotFollowLinksToUserData() = runBlocking {
        val root = Files.createTempDirectory("mu-storage")
        try {
            val user = Files.createDirectory(root.resolve("user"))
            val secret = Files.write(user.resolve("note"), byteArrayOf(1,2,3))
            val cache = Files.createDirectory(root.resolve("cache"))
            Files.write(Files.createDirectory(cache.resolve("sub")).resolve("part"),ByteArray(39))
            val link = Files.createSymbolicLink(cache.resolve("link"),user)
            Files.createSymbolicLink(cache.resolve("loop"),cache)
            assertTrue(runCatching { inspectStorage(link.toFile(),true) }.isFailure)
            assertEquals(39L,inspectStorage(cache.toFile()))
            assertEquals(39L,inspectStorage(cache.toFile(),true))
            assertTrue(Files.isDirectory(cache))
            assertEquals(0L,inspectStorage(cache.toFile()))
            assertArrayEquals(byteArrayOf(1,2,3),Files.readAllBytes(secret))
        } finally {
            Files.walk(root).use { paths ->
                paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) }
            }
        }
    }
}
