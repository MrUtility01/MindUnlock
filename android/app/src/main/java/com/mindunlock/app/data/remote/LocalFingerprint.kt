package com.mindunlock.app.data.remote

import androidx.room.withTransaction
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.data.local.ChapterEntity
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Same UTF-8 bytes, field delimiters and key order as the existing sync preferences. */
internal class LocalFingerprint(private val db: AppDatabase) {
    private class Digest {
        private val hash = MessageDigest.getInstance("SHA-256")
        fun line(vararg fields: String?) {
            fields.forEachIndexed { index, text ->
                if (index != 0) hash.update(31.toByte())
                if (text != null) hash.update(text.toByteArray(Charsets.UTF_8))
            }
            hash.update(10.toByte())
        }
        fun finish() = hash.digest().joinToString("") { "%02x".format(it) }
    }

    suspend fun chapter(header: ChapterEntity): String = db.withTransaction {
        digestChapter(header)
    }

    private suspend fun digestChapter(header: ChapterEntity): String {
        val digest = Digest()
        digest.line(header.id, header.title, header.orderIndex.toString(), header.groupName, header.description)
        var after = ""
        var first = true
        while (true) {
            currentCoroutineContext().ensureActive()
            val rows = db.contentItemDao().fingerprintPage(header.id,after,first)
            for (row in rows) {
                // SQL BINARY and JVM String differ for some non-BMP identifiers. Never commit
                // an incompatible replacement fingerprint for such a mixed-order catalog.
                require(first || row.uid > after) { "ترتیب شناسه‌های محلی ناسازگار است. همگام‌سازی متوقف شد." }
                digest.line(row.uid,row.type,row.title,row.summary,row.content,row.orderIndex.toString(),
                    row.optionsJson,row.answer,row.explanation,row.metadataJson,row.sourceStatus)
                after = row.uid
                first = false
            }
            if (rows.size < 10) return digest.finish()
        }
    }

    suspend fun bundle(prefix: String): String = db.withTransaction {
        val digest = Digest()
        var after = ""
        do {
            currentCoroutineContext().ensureActive()
            val headers = db.chapterDao().bundlePage(prefix,after)
            for (chapter in headers) {
                require(chapter.id > after) { "ترتیب شناسه‌های فصل ناسازگار است." }
                digest.line(digestChapter(chapter))
                after = chapter.id
            }
        } while (headers.size == 20)
        digest.finish()
    }
}
