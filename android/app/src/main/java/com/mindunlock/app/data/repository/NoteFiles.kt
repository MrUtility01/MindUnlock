package com.mindunlock.app.data.repository

import androidx.room.withTransaction
import com.google.gson.JsonParser
import com.mindunlock.app.data.local.NoteEntity
import com.mindunlock.app.data.local.UserDatabase
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.Writer
import java.nio.ByteBuffer
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal object NoteFiles {
    const val MAX_BYTES = 1024 * 1024

    suspend fun read(input: InputStream, filename: String): NoteEntity {
        val ext = filename.substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(ext in setOf("md", "markdown", "txt", "json")) { "نوع فایل پشتیبانی نمی‌شود." }
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16384)
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = input.read(buffer)
            if (n < 0) break
            require(n > 0 && out.size() + n <= MAX_BYTES) { "حجم هر یادداشت باید حداکثر یک مگابایت باشد." }
            out.write(buffer,0,n)
        }
        val raw = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(out.toByteArray())).toString().removePrefix("\uFEFF")
        val name = filename.substringBeforeLast('.').ifBlank { "یادداشت واردشده" }
        val (title, body) = if (ext == "json") {
            val obj = JsonParser.parseString(raw).takeIf { it.isJsonObject }?.asJsonObject
            val label = obj?.get("title")?.takeIf { it.isJsonPrimitive }?.asString
            val value = listOf("body","content","markdown","text","description").firstNotNullOfOrNull {
                obj?.get(it)?.takeIf { field -> field.isJsonPrimitive }?.asString
            }
            label to (value ?: raw)
        } else {
            raw.lineSequence().firstOrNull { it.trimStart().startsWith("# ") }?.trim()?.removePrefix("# ")?.trim() to raw
        }
        require(body.isNotBlank()) { "متن یادداشت خالی است." }
        val finalTitle = title?.takeIf { it.isNotBlank() } ?: name
        require(finalTitle.length <= 2048) { "عنوان فایل بیش از حد طولانی است." }
        return NoteEntity(title=finalTitle, body=body)
    }

    /** One consistent snapshot; no page retained once its contents reach the writer. */
    suspend fun writeAll(user: UserDatabase, writer: Writer): Int = user.withTransaction {
        val dao = user.personalPages()
        val count = dao.exportCount()
        writer.appendLine("یادداشت‌های MindUnlock")
        writer.appendLine("تعداد: $count")
        writer.appendLine()
        var stamp: Long? = null
        var id = 0L
        var written = 0
        while (written < count) {
            currentCoroutineContext().ensureActive()
            val batch = dao.exportNotes(stamp,id)
            check(batch.isNotEmpty())
            for (note in batch) {
                writer.appendLine((++written).toString() + ". " + note.title)
                writer.appendLine(note.body)
                if (!note.chapterId.isNullOrBlank()) writer.appendLine("شناسه فصل: " + note.chapterId)
                if (!note.itemUid.isNullOrBlank()) writer.appendLine("شناسه مطلب: " + note.itemUid)
                writer.appendLine()
                writer.appendLine("----------------------------------------")
                writer.appendLine()
            }
            stamp = batch.last().updatedAt
            id = batch.last().id
        }
        check(written == count)
        written
    }
}
