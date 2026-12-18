package com.mindunlock.app

import com.google.gson.GsonBuilder
import com.mindunlock.app.data.local.*
import java.security.MessageDigest
import java.io.InputStream
import java.io.InputStreamReader
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Keep schema 3 and its exact digest rule (compact JSON of the payload).
 * The existing encryption envelope still needs one complete, bounded string.
 */
internal object BackupSnapshot {
    const val MAX_BYTES = 25 * 1024 * 1024
    private val gson = GsonBuilder().disableHtmlEscaping().create()

    suspend fun readUtf8(source: InputStream, limit: Int = MAX_BYTES): String {
        require(limit in 1..MAX_BYTES)
        val input = BoundedInput(source, currentCoroutineContext(), limit.toLong(), "حجم فایل پشتیبان بیش از حد مجاز است.")
        return InputStreamReader(input, Charsets.UTF_8.newDecoder()).use { it.readText() }
    }

    suspend fun encode(dao: BackupPagesDao, exportedAt: Long, version: String): String {
        val output = StringBuilder()
        write(dao, exportedAt, version) { text, _ -> output.append(text) }
        return output.toString()
    }

    /** The recovery copy is written a row at a time, using the exact same bytes as export. */
    suspend fun write(
        dao: BackupPagesDao, exportedAt: Long, version: String, emit: (String, ByteArray) -> Unit
    ) {
        require(exportedAt > 0)
        val digest = MessageDigest.getInstance("SHA-256")
        var bytes = 0
        var rows = 0L
        fun append(value: String, payload: Boolean = true) {
            val part = value.toByteArray(Charsets.UTF_8)
            require(part.size <= MAX_BYTES - bytes) { "حجم پشتیبان از حد قابل بازیابی بیشتر است." }
            bytes += part.size
            if (payload) digest.update(part)
            emit(value, part)
        }
        append("""{"schemaVersion":${UserDataBackupCodec.CURRENT_SCHEMA_VERSION},"exportedAt":$exportedAt,"appVersion":${gson.toJson(version.take(80))},"payload":""", false)
        append("{")
        var fields = 0
        suspend fun <T : Any> section(name: String, read: suspend (T?) -> List<T>) {
            if (fields++ > 0) append(",")
            append(gson.toJson(name) + ":[")
            var last: T? = null
            var offset = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val batch = read(last)
                check(batch.size <= 10)
                require(offset + batch.size <= 50_000) { "تعداد رکوردها از حد قابل بازیابی بیشتر است." }
                for (row in batch) {
                    if (offset++ > 0) append(",")
                    append(gson.toJson(row))
                    rows++
                }
                if (batch.size < 10) break
                last = batch.last()
            }
            append("]")
        }
        section("progress") { last: ProgressEntity? -> dao.progress(last?.itemUid ?: "", last == null) }
        section("notes") { last: NoteEntity? -> dao.notes(last?.id ?: Long.MIN_VALUE, last == null) }
        section("bookmarks") { last: BookmarkEntity? -> dao.bookmarks(last?.itemUid ?: "", last == null) }
        section("tasks") { last: StudyTaskEntity? -> dao.tasks(last?.id ?: Long.MIN_VALUE, last == null) }
        section("mindDump") { last: MindDumpEntity? -> dao.mindDump(last?.id ?: Long.MIN_VALUE, last == null) }
        section("journalEntries") { last: JournalEntryEntity? -> dao.journalEntries(last?.id ?: Long.MIN_VALUE, last == null) }
        section("laterTopics") { last: LaterTopicEntity? -> dao.laterTopics(last?.id ?: Long.MIN_VALUE, last == null) }
        section("labStepProgress") { last: LabStepProgressEntity? -> dao.labStepProgress(last?.itemUid ?: "", last?.stepIndex ?: Int.MIN_VALUE, last == null) }
        section("learningSessions") { last: LearningSessionEntity? -> dao.learningSessions(last?.id ?: Long.MIN_VALUE, last == null) }
        section("labQuestionResponses") { last: LabQuestionResponseEntity? -> dao.labQuestionResponses(last?.itemUid ?: "", last?.questionIndex ?: Int.MIN_VALUE, last == null) }
        section("learningProfile") { last: LearningProfileEntity? -> dao.learningProfile(last?.id ?: Int.MIN_VALUE, last == null) }
        section("learningSessionFeedback") { last: LearningSessionFeedbackEntity? -> dao.learningSessionFeedback(last?.sessionId ?: Long.MIN_VALUE, last == null) }
        section("learningStageProgress") { last: LearningStageProgressEntity? -> dao.learningStageProgress(last?.chapterId ?: "", last?.stageId ?: "", last == null) }
        section("mindMapNodes") { last: MindMapNodeEntity? -> dao.mindMapNodes(last?.id ?: Long.MIN_VALUE, last == null) }
        section("mindMapEdges") { last: MindMapEdgeEntity? -> dao.mindMapEdges(last?.id ?: Long.MIN_VALUE, last == null) }
        append("}")
        check(rows == dao.recordCount())
        val hash = digest.digest().joinToString("") { "%02x".format(it) }
        append(""","sha256":"$hash"}""", false)
    }
}
