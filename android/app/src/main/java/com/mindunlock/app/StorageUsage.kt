package com.mindunlock.app

import java.io.File
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Walk one internal directory without following links or allocating a list of descendants. */
internal suspend fun inspectStorage(directory: File, clearCache: Boolean = false): Long = withContext(Dispatchers.IO) {
    val root = directory.toPath()
    if (!Files.exists(root, LinkOption.NOFOLLOW_LINKS)) return@withContext 0L
    require(Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS))
    val jobContext = currentCoroutineContext()
    var total = 0L
    Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            jobContext.ensureActive()
            return FileVisitResult.CONTINUE
        }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            jobContext.ensureActive()
            if (attrs.isRegularFile) total += attrs.size()
            if (clearCache && file != root) Files.deleteIfExists(file)
            return FileVisitResult.CONTINUE
        }

        override fun postVisitDirectory(dir: Path, exc: java.io.IOException?): FileVisitResult {
            if (exc != null) throw exc
            jobContext.ensureActive()
            if (clearCache && dir != root) Files.deleteIfExists(dir)
            return FileVisitResult.CONTINUE
        }
    })
    total
}
