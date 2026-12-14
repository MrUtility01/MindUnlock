package com.mindunlock.app.reference

import com.google.gson.JsonParser
import com.mindunlock.app.QuickReference
import com.mindunlock.app.UserDataBackupCodec
import com.mindunlock.app.data.local.AppDatabase
import java.io.File
import kotlinx.coroutines.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

private const val now = 1700000000000L
private const val importedId = "win:fixture-network-read"
private fun fixture() = File("../../docs/mobile-v1/fixtures/reference-state-v1.example.json").readText()

class ReferenceBackupTest {
    @Test fun v1FixtureRatingAndNonDestructiveMerge() = runBlocking {
        val first = ReferenceBackup.parse(fixture().byteInputStream())
        val local = first.rate(importedId, 1, now)
        assertEquals(now + 600000, local.reviews.getValue(importedId).dueAt)
        assertTrue(runCatching { local.rate(importedId, 4, now) }.isFailure)
        val later = local.rate(importedId, 4, now + 600000)
        assertEquals(now + 600000 + 86400000, later.reviews.getValue(importedId).dueAt)
        val incoming = ReferenceState(setOf("dns", importedId), mapOf(importedId to ReviewStamp(now, 5)))
        val merged = later.merge(incoming)
        assertEquals(setOf("dns", "ipconfig", importedId), merged.favorites)
        assertEquals(later.reviews, merged.reviews)
        assertEquals(merged, merged.merge(incoming))
        assertEquals(merged, ReferenceBackup.parse(ReferenceBackup.body(merged).byteInputStream()))
        assertEquals(3, UserDataBackupCodec.CURRENT_SCHEMA_VERSION)
        assertTrue(runCatching { UserDataBackupCodec.decode(fixture()) }.isFailure)
    }

    @Test fun ambiguousUnknownAndOutOfBudgetStateCannotBeMerged() = runBlocking {
        val text = fixture()
        listOf(text.replace("-v1", "-v2"), text + "[]", text.replaceFirst("{","{\"extra\":true,"),
            text.replaceFirst("{","{\"favorites\":[],"),
            text.replace("ipconfig","missing"), text.replace(importedId,"win:../bad"),
            text.replace(importedId,"ipconfig"), text.replace("1700000000000","\"1700000000000\""),
            text.replace("1700000000000","9223372036854775807"), text.replace("\"days\": 1","\"days\": 181"),
            text.replace("\"days\": 1","\"days\": true"), text.replace("\"days\": 1","\"days\": -1"),
            text.replace("}]","},{\"id\":\"ipconfig\",\"reviewedAt\":1,\"days\":0}]"),
            " ".repeat(1536 * 1024) + text).forEach {
            assertTrue(runCatching { ReferenceBackup.parse(it.byteInputStream()) }.isFailure)
        }
        val cap = (1..5000).map { "win:" + "x".repeat(75) + it.toString().padStart(5, '0') }.toSet()
        val full = ReferenceState(cap, cap.associateWith { ReviewStamp(now,180) })
        assertEquals(full, ReferenceBackup.parse(ReferenceBackup.body(full).byteInputStream()))
        assertTrue(runCatching { full.merge(ReferenceState(setOf("dns"))) }.isFailure)
    }

    @Test fun encryptedExportRejectsWrongPasswordPlaintextAndTampering() = runBlocking {
        val progress = ReferenceBackup.parse(fixture().byteInputStream())
        fun password() = "synthetic-قبول".toCharArray()
        val secret = password()
        val bytes = ReferenceBackup.encrypt(progress, secret)
        assertTrue(secret.all { it == Char.MIN_VALUE })
        assertFalse(String(bytes).contains(importedId))
        assertEquals(progress, ReferenceBackup.decrypt(bytes.inputStream(), password()))
        val wrong = "wrong-test".toCharArray()
        assertTrue(runCatching { ReferenceBackup.decrypt(bytes.inputStream(), wrong) }.isFailure)
        assertTrue(wrong.all { it == Char.MIN_VALUE })
        val envelope = JsonParser.parseString(String(bytes)).asJsonObject
        val cipher = envelope["ciphertext"].asString
        envelope.addProperty("ciphertext", (if (cipher.startsWith('A')) "B" else "A") + cipher.drop(1))
        listOf(fixture(), envelope.toString(), String(bytes).replace("210000","200000"),
            String(bytes).replaceFirst("{","{\"iv\":\"x\","), "{}").forEach {
            assertTrue(runCatching { ReferenceBackup.decrypt(it.byteInputStream(), password()) }.isFailure)
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26,35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ReferenceLearningTest {
    private val app = RuntimeEnvironment.getApplication()
    private val prefs = app.getSharedPreferences("ref-learning-test",0)
    private val db = AppDatabase.open(app, "learning-test.db")
    private val learning = ReferenceLearning(prefs)

    @After fun close() {
        db.close()
        app.deleteDatabase("learning-test.db")
        prefs.edit().clear().commit()
    }

    @Test fun pendingImportedCardReturnsToQueueWithoutLosingProgress() = runBlocking {
        prefs.edit().putStringSet(QuickReference.FAVORITES_KEY,setOf("ipconfig")).putBoolean("keep", true).commit()
        assertEquals(setOf("ipconfig"), learning.snapshot().favorites)
        val incoming = ReferenceBackup.parse(fixture().byteInputStream())
        val result = learning.merge(incoming)
        val dao = db.references()
        assertEquals(ReferenceQueue(emptyList(), 1, now + 86400000), result.queue(dao, now))
        val store = ReferenceStore(app, db)
        val file = File("../../docs/mobile-v1/fixtures/reference.example.json")
        val preview = store.preview { file.inputStream() }
        store.importSelected(preview, setOf(importedId)) { file.inputStream() }
        assertEquals(listOf(importedId),result.queue(dao,now).due)
        val rated = learning.rate(importedId, 1, now)
        assertEquals(listOf(importedId,"ipconfig"), rated.queue(dao,now + 86400000).due)
        assertTrue(rated.queue(dao, now).due.isEmpty())
        assertFalse(importedId in learning.toggle(importedId).favorites)
        assertEquals(rated, ReferenceLearning(prefs).merge(incoming))
        val restored = ReferenceLearning(prefs).snapshot()
        assertEquals(rated, restored)
        assertTrue(learning.clear())
        assertTrue(prefs.getBoolean("keep", false))
        assertFalse(prefs.contains(QuickReference.FAVORITES_KEY))
        assertFalse(prefs.contains(ReferenceLearning.REVIEWS))
        assertNotNull(dao.detail(importedId))
    }

    @Test fun serializedUpdatesNeverDropSelectionsAndCorruptionFailsClosed() = runBlocking {
        val ids = QuickReference.cards.map { it.id }
        ids.map { async { ReferenceLearning(prefs).toggle(it) } }.awaitAll()
        assertEquals(ids.toSet(), learning.snapshot().favorites)
        val results = (1..2).map { async { runCatching { learning.rate(ids.first(),4,now) }.isSuccess } }.awaitAll()
        assertEquals(1, results.count { it })
        prefs.edit().putStringSet(ReferenceLearning.REVIEWS,setOf("broken")).commit()
        assertTrue(runCatching { learning.merge(ReferenceState()) }.isFailure)
        assertEquals(ids.toSet(), prefs.getStringSet(QuickReference.FAVORITES_KEY,null))
        assertEquals(setOf("broken"), prefs.getStringSet(ReferenceLearning.REVIEWS,null))
    }
}
