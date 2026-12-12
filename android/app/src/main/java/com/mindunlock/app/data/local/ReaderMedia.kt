package com.mindunlock.app.data.local

import java.io.File
import java.net.URLDecoder
import java.security.MessageDigest
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal object ReaderMedia {
    const val MAX_IMAGES = 50
    private val extensions = setOf("png", "jpg", "jpeg", "webp", "gif")
    private val attribute = Regex("""(?i)\b(?:src|image|image_path|media|url|path)["']?\s*[:=]\s*["']([^"'\r\n]{1,2048})["']""")
    private val markdown = Regex("""!\[[^\]\r\n]{0,512}]\(([^)\r\n]{1,2048})\)""")
    private val plain = Regex("""(?m)(?:^|\s)(/?media/[^<>"'\s]{1,2048})""")

    fun relativePath(raw: String): String? {
        if (raw.length !in 1..2048) return null
        val path = try {
            URLDecoder.decode(raw.trim().substringBefore('?').substringBefore('#').replace("+", "%2B"), "UTF-8")
        } catch (_: IllegalArgumentException) { return null }
        if (path.startsWith('/') && !path.startsWith("/media/")) return null
        val relative = path.removePrefix("/media/").let { if (path.startsWith("media/")) it.removePrefix("media/") else it }
        if (relative.any { it.isISOControl() || it in ":\\%?#" || it == '\uFFFD' }) return null
        if (relative.split('/').any { it.isBlank() || it == "." || it == ".." }) return null
        return relative.takeIf { it.substringAfterLast('.').lowercase(Locale.ROOT) in extensions }
    }

    // One sentinel beyond the display budget to show an explicit overflow notice.
    fun references(item: ContentItemEntity): List<String> {
        val found = linkedSetOf<String>()
        for (text in listOfNotNull(item.content, item.summary, item.metadataJson)) {
            for (pattern in listOf(markdown, attribute, plain)) {
                for (match in pattern.findAll(text)) {
                    val raw = match.groupValues[1].replace("\\/", "/")
                    relativePath(raw)?.let { found.add(it) }
                    if (found.size > MAX_IMAGES) return found.toList()
                }
            }
        }
        return found.toList()
    }

    fun objectFile(root: File, sha256: String) = File(File(root, ".objects"), sha256)

    suspend fun verifiedFile(root: File, entry: MediaCacheEntity): File? {
        if (entry.size !in 1L..40L*1024*1024 || !entry.sha256.matches(Regex("[0-9A-Fa-f]{64}"))) return null
        if (relativePath(entry.relativePath) != entry.relativePath) return null
        if (root.canonicalFile != root.absoluteFile) return null
        val legacy = File(root, entry.relativePath)
        val file = if (legacy.absolutePath == entry.localPath) legacy else objectFile(root, entry.sha256)
        if (file.absoluteFile != file.canonicalFile || file.absolutePath != entry.localPath ||
            !file.isFile || file.length() != entry.size) return null
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { stream ->
            val buffer = ByteArray(16384)
            var remaining = entry.size
            while (remaining > 0) {
                currentCoroutineContext().ensureActive()
                val count = stream.read(buffer)
                if (count < 1 || count > remaining) return null
                digest.update(buffer, 0, count)
                remaining -= count
            }
            if (stream.read() != -1) return null
        }
        val hash = digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 255) }
        return file.takeIf { hash.equals(entry.sha256, ignoreCase = true) }
    }
}
