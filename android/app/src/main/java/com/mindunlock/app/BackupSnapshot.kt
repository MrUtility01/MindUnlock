package com.mindunlock.app

import com.google.gson.GsonBuilder
import com.mindunlock.app.data.local.BackupPagesDao
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Keep schema 3 and its exact digest rule (compact JSON of the payload).
 * The existing encryption envelope still needs one complete, bounded string.
 */
internal object BackupSnapshot {
    const val MAX_BYTES = 25 * 1024 * 1024
    private val gson = GsonBuilder().disableHtmlEscaping().create()

    suspend fun encode(dao: BackupPagesDao, exportedAt: Long, version: String): String {
        require(exportedAt > 0)
        val digest = MessageDigest.getInstance("SHA-256")
        val output = StringBuilder()
        var bytes = 0
        var rows = 0L
        fun append(value: String, payload: Boolean = true) {
            val part = value.toByteArray(Charsets.UTF_8)
            require(part.size <= MAX_BYTES - bytes) { "حجم پشتیبان از حد قابل بازیابی بیشتر است." }
            bytes += part.size
            if (payload) digest.update(part)
            output.append(value)
        }
        append("""{"schemaVersion":${UserDataBackupCodec.CURRENT_SCHEMA_VERSION},"exportedAt":$exportedAt,"appVersion":${gson.toJson(version.take(80))},"payload":""", false)
        append("{")
        var fields = 0
        suspend fun <T> section(name: String, read: suspend (Int) -> List<T>) {
            if (fields++ > 0) append(",")
            append(gson.toJson(name) + ":[")
            var offset = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val batch = read(offset)
                check(batch.size <= 10)
                require(offset + batch.size <= 50_000) { "تعداد رکوردها از حد قابل بازیابی بیشتر است." }
                for (row in batch) {
                    if (offset++ > 0) append(",")
                    append(gson.toJson(row))
                    rows++
                }
                if (batch.size < 10) break
            }
            append("]")
        }
        section("progress", dao::progress)
        section("notes", dao::notes)
        section("bookmarks", dao::bookmarks)
        section("tasks", dao::tasks)
        section("mindDump", dao::mindDump)
        section("journalEntries", dao::journalEntries)
        section("laterTopics", dao::laterTopics)
        section("labStepProgress", dao::labStepProgress)
        section("learningSessions", dao::learningSessions)
        section("labQuestionResponses", dao::labQuestionResponses)
        section("learningProfile", dao::learningProfile)
        section("learningSessionFeedback", dao::learningSessionFeedback)
        section("learningStageProgress", dao::learningStageProgress)
        section("mindMapNodes", dao::mindMapNodes)
        section("mindMapEdges", dao::mindMapEdges)
        append("}")
        check(rows == dao.recordCount())
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        append(""","sha256":"$hash"}""", false)
        return output.toString()
    }
}
