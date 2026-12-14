package com.mindunlock.app

import android.content.Context
import com.mindunlock.app.reference.ReferenceLearning
import com.mindunlock.app.data.local.UserDatabase
import androidx.room.withTransaction
import kotlinx.coroutines.Dispatchers
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import kotlinx.coroutines.ensureActive

object UserDataBackupManager {
    suspend fun export(
        context: Context,
        userDb: UserDatabase,
        exportedAt: Long = System.currentTimeMillis()
    ): String = withContext(Dispatchers.IO) {
        val version = appVersion(context)
        userDb.withTransaction { BackupSnapshot.encode(userDb.backupPages(), exportedAt, version) }
    }

    private fun appVersion(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "unknown"
    }.getOrDefault("unknown")

    /**
     * Permanently removes user-owned records while preserving the separately managed learning content DB.
     * The database wipe is atomic; private restore-safety copies and diagnostics are removed afterwards.
     */
    suspend fun deleteAllPersonalData(context: Context, userDb: UserDatabase) = withContext(Dispatchers.IO) {
        userDb.withTransaction {
            userDb.progressDao().deleteAll()
            userDb.noteDao().deleteAll()
            userDb.bookmarkDao().deleteAll()
            userDb.studyTaskDao().deleteAll()
            userDb.mindDumpDao().deleteAll()
            userDb.journalEntryDao().deleteAll()
            userDb.laterTopicDao().deleteAll()
            userDb.labStepProgressDao().deleteAll()
            userDb.learningSessionDao().deleteAll()
            userDb.labQuestionResponseDao().deleteAll()
            userDb.learningProfileDao().deleteAll()
            userDb.learningSessionFeedbackDao().deleteAll()
            userDb.learningStageProgressDao().deleteAll()
            userDb.mindMapDao().deleteAllEdges()
            userDb.mindMapDao().deleteAllNodes()
        }

        if (!ReferenceLearning(context.getSharedPreferences("mindunlock_preferences", Context.MODE_PRIVATE)).clear()) {
            throw IOException("حذف منتخب‌ها و مرور مرجع کامل نشد.")
        }
        listOf(
            File(context.filesDir, "backup-safety"),
            File(context.filesDir, "diagnostics")
        ).forEach { directory ->
            if (directory.exists() && !directory.deleteRecursively()) {
                throw IOException("حذف فایل‌های خصوصی از مسیر ${directory.name} کامل نشد.")
            }
        }
    }

    suspend fun restore(context: Context, userDb: UserDatabase, document: UserDataBackupDocument) = withContext(Dispatchers.IO) {
        require(document.schemaVersion in 1..UserDataBackupCodec.CURRENT_SCHEMA_VERSION) {
            "نسخه ساختار پشتیبان پشتیبانی نمی‌شود."
        }
        require(document.exportedAt > 0 && document.payload.totalRecords > 0) { "پشتیبان خالی یا نامعتبر است." }
        UserDataBackupCodec.validateUniqueKeys(document.payload)
        val safetyDirectory = File(context.filesDir, "backup-safety")
        val version = appVersion(context)
        val retained = userDb.withTransaction {
            // No writer may slip between snapshot and replacement. Any failure aborts all writes.
            val snapshotTime = System.currentTimeMillis()
            val safetyFile = persistSafetyCopy(safetyDirectory, snapshotTime) { output ->
                BackupSnapshot.write(userDb.backupPages(), snapshotTime, version) { _, bytes ->
                    output.write(bytes)
                }
            }
            currentCoroutineContext().ensureActive()

            userDb.progressDao().deleteAll()
            userDb.noteDao().deleteAll()
            userDb.bookmarkDao().deleteAll()
            userDb.studyTaskDao().deleteAll()
            userDb.mindDumpDao().deleteAll()
            userDb.journalEntryDao().deleteAll()
            userDb.laterTopicDao().deleteAll()
            userDb.labStepProgressDao().deleteAll()
            userDb.learningSessionDao().deleteAll()
            userDb.labQuestionResponseDao().deleteAll()
            userDb.learningProfileDao().deleteAll()
            userDb.learningSessionFeedbackDao().deleteAll()
            userDb.learningStageProgressDao().deleteAll()
            userDb.mindMapDao().deleteAllEdges()
            userDb.mindMapDao().deleteAllNodes()

            document.payload.progress.takeIf { it.isNotEmpty() }?.let { userDb.progressDao().upsertAll(it) }
            document.payload.notes.takeIf { it.isNotEmpty() }?.let { userDb.noteDao().upsertAll(it) }
            document.payload.bookmarks.takeIf { it.isNotEmpty() }?.let { userDb.bookmarkDao().upsertAll(it) }
            document.payload.tasks.takeIf { it.isNotEmpty() }?.let { userDb.studyTaskDao().upsertAll(it) }
            document.payload.mindDump.takeIf { it.isNotEmpty() }?.let { userDb.mindDumpDao().upsertAll(it) }
            document.payload.journalEntries.takeIf { it.isNotEmpty() }?.let { userDb.journalEntryDao().upsertAll(it) }
            document.payload.laterTopics.takeIf { it.isNotEmpty() }?.let { userDb.laterTopicDao().upsertAll(it) }
            document.payload.labStepProgress.takeIf { it.isNotEmpty() }?.let { userDb.labStepProgressDao().upsertAll(it) }
            document.payload.learningSessions.takeIf { it.isNotEmpty() }?.let { userDb.learningSessionDao().upsertAll(it) }
            document.payload.labQuestionResponses.takeIf { it.isNotEmpty() }?.let { userDb.labQuestionResponseDao().upsertAll(it) }
            document.payload.learningProfile.singleOrNull()?.let { userDb.learningProfileDao().upsert(it) }
            document.payload.learningSessionFeedback.takeIf { it.isNotEmpty() }?.let { userDb.learningSessionFeedbackDao().upsertAll(it) }
            document.payload.learningStageProgress.takeIf { it.isNotEmpty() }?.let { userDb.learningStageProgressDao().upsertAll(it) }
            document.payload.mindMapNodes.forEach { userDb.mindMapDao().insertNode(it) }
            document.payload.mindMapEdges.forEach { check(userDb.mindMapDao().insertEdge(it) != -1L) }
            check(userDb.backupPages().recordCount() == document.payload.totalRecords.toLong()) {
                "تعداد ردیف‌های بازیابی‌شده با نسخهٔ پشتیبان هم‌خوانی ندارد."
            }
            val sql = userDb.openHelper.writableDatabase
            sql.query("PRAGMA foreign_key_check").use { check(!it.moveToFirst()) { "پیوند نامعتبر است." } }
            sql.query("PRAGMA quick_check(1)").use {
                check(it.moveToFirst() && it.getString(0) == "ok") { "سلامت پایگاه‌داده تأیید نشد." }
            }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            safetyFile
        }
        // Only prune older snapshots after a successful commit. Never remove the current snapshot.
        runCatching {
            safetyDirectory.listFiles()?.filter { it != retained && it.isFile && it.name.startsWith("before-restore-") && it.name.endsWith(".json") }
                ?.sortedByDescending { it.lastModified() }?.drop(2)?.forEach { it.delete() }
        }
        Unit
    }
}


internal fun writeSafetyBackupAtomically(
    safetyDirectory: File,
    safetyJson: String,
    timestamp: Long = System.currentTimeMillis()
): File = persistSafetyCopy(safetyDirectory, timestamp) { it.write(safetyJson.toByteArray(Charsets.UTF_8)) }

internal inline fun persistSafetyCopy(
    safetyDirectory: File, timestamp: Long, write: (OutputStream) -> Unit
): File {
    if (Files.isSymbolicLink(safetyDirectory.toPath()) ||
        safetyDirectory.canonicalFile.parentFile != safetyDirectory.absoluteFile.parentFile?.canonicalFile) {
        throw IOException("مسیر پشتیبان ایمنی معتبر نیست.")
    }
    if (!safetyDirectory.exists() && !safetyDirectory.mkdirs()) {
        throw IOException("ایجاد پوشه پشتیبان ایمنی پیش از بازیابی ناموفق بود.")
    }
    if (!safetyDirectory.isDirectory) {
        throw IOException("مسیر پشتیبان ایمنی معتبر نیست.")
    }

    val temporaryFile = File.createTempFile("restore-safety-", ".tmp", safetyDirectory)
    try {
        val expected = MessageDigest.getInstance("SHA-256")
        FileOutputStream(temporaryFile).use { file ->
            val output = DigestOutputStream(file, expected).buffered(16 * 1024)
            write(output)
            output.flush()
            file.fd.sync()
        }
        val actual = MessageDigest.getInstance("SHA-256")
        temporaryFile.inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                actual.update(buffer, 0, count)
            }
        }
        check(temporaryFile.length() > 0 && MessageDigest.isEqual(expected.digest(), actual.digest())) {
            "نسخهٔ ایمنی روی دیسک تأیید نشد."
        }
        val safetyFile = File(
            safetyDirectory,
            "before-restore-$timestamp-${UUID.randomUUID()}.json"
        )
        Files.move(temporaryFile.toPath(), safetyFile.toPath(), StandardCopyOption.ATOMIC_MOVE)
        return safetyFile
    } finally {
        if (temporaryFile.exists()) temporaryFile.delete()
    }
}
