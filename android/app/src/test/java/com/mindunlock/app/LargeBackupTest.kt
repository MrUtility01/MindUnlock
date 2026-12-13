package com.mindunlock.app

import androidx.room.withTransaction
import com.mindunlock.app.data.local.*
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class LargeBackupTest {
    private val context = RuntimeEnvironment.getApplication()
    private val name = "large-personal.db"
    private val safety = File(context.filesDir, "backup-safety")
    private var db = UserDatabase.open(context, name)

    @After fun close() {
        db.close()
        context.deleteDatabase(name)
        safety.deleteRecursively()
    }

    @Test fun tenThousandRecordsAndCompositePageBoundariesRoundTripWithVerifiedSafetyCopy() = runBlocking {
        val body = "یادداشت <الف> & واژهٔ فارسی و English\\۳\n".repeat(18)
        val now = 1_800_000_000_000L
        db.withTransaction {
            repeat(50) { group ->
                val ids = (1..100).map { group * 100 + it }
                db.noteDao().upsertAll(ids.map {
                    NoteEntity(it.toLong(), title = "موضوع $it", body = "$it $body", updatedAt = now)
                })
                db.progressDao().upsertAll(ids.map { ProgressEntity("u-$it", "c-$group", completed = it % 2 == 0) })
            }
            for (uid in listOf("a", "الف", "ی")) {
                db.labStepProgressDao().upsertAll((-1..18).map { LabStepProgressEntity(uid, it, true, now) })
                db.labQuestionResponseDao().upsertAll((0..19).map { LabQuestionResponseEntity(uid, it, "متن", now) })
            }
        }
        val count = 10_120
        assertEquals(count.toLong(), db.backupPages().recordCount())
        var largest = 0
        var bytes = 0
        val digest = MessageDigest.getInstance("SHA-256")
        db.withTransaction {
            BackupSnapshot.write(db.backupPages(), now, "test") { _, chunk ->
                digest.update(chunk)
                bytes += chunk.size
                largest = maxOf(largest, chunk.size)
            }
        }
        assertTrue(bytes > 4_000_000)
        assertTrue(largest < 4096)
        val plain = db.withTransaction { BackupSnapshot.encode(db.backupPages(), now, "test") }
        assertArrayEquals(digest.digest(), MessageDigest.getInstance("SHA-256").digest(plain.toByteArray()))
        val doc = withContext(Dispatchers.IO) { UserDataBackupCodec.decode(plain) }
        assertEquals(count, doc.payload.totalRecords)
        assertEquals((1L..5000L).toList(), doc.payload.notes.map { it.id })
        assertEquals(60, doc.payload.labStepProgress.size)
        assertEquals(60, doc.payload.labQuestionResponses.size)
        db.noteDao().upsert(NoteEntity(2001, title = "تغییر", body = "محفوظ"))
        UserDataBackupManager.restore(context, db, doc)
        db.close()
        db = UserDatabase.open(context, name)
        assertEquals(count.toLong(), db.backupPages().recordCount())
        val exported = UserDataBackupManager.export(context, db)
        val roundtrip = withContext(Dispatchers.IO) { UserDataBackupCodec.decode(exported) }
        assertEquals(doc.payload, roundtrip.payload)
        val copy = safety.listFiles()!!.single()
        val previous = withContext(Dispatchers.IO) {
            UserDataBackupCodec.decode(BackupSnapshot.readUtf8(copy.inputStream()))
        }
        assertEquals(count, previous.payload.totalRecords)
        assertEquals("محفوظ", previous.payload.notes.single { it.id == 2001L }.body)
        println("BACKUP_STRESS sdk=${android.os.Build.VERSION.SDK_INT} rows=$count bytes=$bytes max_chunk=$largest")
    }

    @Test fun failureMidStreamOrDiskMutationNeverPublishesPartialSafetyCopy() = runBlocking {
        db.noteDao().upsertAll((1L..40L).map { NoteEntity(it, title = "متن", body = "پیشین") })
        val original = writeSafetyBackupAtomically(safety, "previous")
        val failed = runCatching {
            db.withTransaction {
                persistSafetyCopy(safety, 1) { output ->
                    var chunks = 0
                    BackupSnapshot.write(db.backupPages(), 1, "test") { _, bytes ->
                        if (++chunks == 32) throw CancellationException("interrupted")
                        output.write(bytes)
                    }
                }
            }
        }
        assertTrue(failed.exceptionOrNull() is CancellationException)
        val changed = runCatching {
            persistSafetyCopy(safety, 2) { output ->
                output.write("valid".toByteArray())
                output.flush()
                safety.listFiles()!!.single { it.extension == "tmp" }.appendText("corrupt")
            }
        }
        assertTrue(changed.exceptionOrNull() is IllegalStateException)
        assertEquals(listOf(original), safety.listFiles()!!.toList())
        assertEquals("previous", original.readText())
        assertEquals(40L, db.backupPages().recordCount())
    }
}
