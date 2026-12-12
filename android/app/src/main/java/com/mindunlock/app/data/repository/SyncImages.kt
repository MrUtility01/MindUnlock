package com.mindunlock.app.data.repository

import com.google.gson.JsonArray
import com.mindunlock.app.data.local.MediaCacheEntity
import com.mindunlock.app.data.local.ReaderMedia
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Download only the reader's exact paths. Never write content to a remote-supplied filename. */
internal object SyncImages {
    const val MAX_REFS = 256
    private const val MAX_TOTAL = 128L * 1024 * 1024
    private const val MAX_FILE = 40L * 1024 * 1024
    private val hashFormat = Regex("[0-9a-f]{64}")

    fun plan(root: File, paths: Set<String>, files: JsonArray): List<MediaCacheEntity> {
        require(paths.size <= MAX_REFS) { "تعداد تصاویر فصل از سقف همگام‌سازی بیشتر است." }
        val mapped = linkedMapOf<String,MediaCacheEntity>()
        var total = 0L
        for (element in files) {
            if (!element.isJsonObject) continue
            val obj = element.asJsonObject
            val path = obj.get("path")?.asString ?: continue
            if (path !in paths) continue
            require(ReaderMedia.relativePath(path) == path && path !in mapped) { "مسیر تصویر نامعتبر یا تکراری است." }
            val hash = obj.get("sha256")?.asString.orEmpty().lowercase()
            val size = obj.get("size")?.asString?.toLongOrNull() ?: 0L
            require(hashFormat.matches(hash) && size in 1..MAX_FILE) { "هش یا اندازهٔ تصویر نامعتبر است." }
            total += size
            require(total <= MAX_TOTAL) { "حجم تصاویر فصل از حد مجاز بیشتر است." }
            mapped[path] = MediaCacheEntity(path, ReaderMedia.objectFile(root,hash).absolutePath,hash,size)
        }
        require(mapped.keys == paths) { "اطلاعات برخی تصاویر در فهرست همگام‌سازی وجود ندارد." }
        return mapped.values.toList()
    }

    /** Inactive immutable objects can be reused after a failed transaction. */
    suspend fun stage(root: File, entry: MediaCacheEntity, input: InputStream) {
        require(hashFormat.matches(entry.sha256) && entry.size in 1..MAX_FILE)
        require(ReaderMedia.relativePath(entry.relativePath) == entry.relativePath)
        val file = ReaderMedia.objectFile(root,entry.sha256)
        require(file.absolutePath == entry.localPath)
        val parent = requireNotNull(file.parentFile)
        for (dir in listOf(root, parent)) {
            require(!Files.isSymbolicLink(dir.toPath()) && dir.absoluteFile == dir.canonicalFile)
            if (!dir.exists()) dir.mkdir()
            require(Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS))
        }
        require(!Files.isSymbolicLink(file.toPath()))
        val temp = File.createTempFile("sync-", ".part",parent)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(16384)
            var remaining = entry.size
            FileOutputStream(temp).use { output ->
                while (remaining > 0) {
                    currentCoroutineContext().ensureActive()
                    val n = input.read(buffer,0,minOf(remaining,buffer.size.toLong()).toInt())
                    require(n > 0) { "تصویر ناقص است." }
                    digest.update(buffer,0,n)
                    output.write(buffer,0,n)
                    remaining -= n
                }
                require(input.read() == -1) { "حجم تصویر بیش از مقدار اعلام‌شده است." }
                output.fd.sync()
            }
            val actual = digest.digest().joinToString("") { "%02x".format(it) }
            require(actual == entry.sha256) { "هش تصویر تأیید نشد." }
            currentCoroutineContext().ensureActive()
            Files.move(temp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            check(ReaderMedia.verifiedFile(root,entry) != null) { "صحت تصویر ذخیره‌شده تأیید نشد." }
        } finally { temp.delete() }
    }
}
