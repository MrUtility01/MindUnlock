package com.mindunlock.app.reference

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mindunlock.app.QuickReference
import com.mindunlock.app.data.local.*
import java.io.File
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

private fun sample() = JsonParser.parseString(
    File("../../docs/mobile-v1/fixtures/reference.example.json").readText()
).asJsonArray[0].asJsonObject

private fun record(id: String, risk: String = "read"): JsonObject = sample().apply {
    addProperty("id", id)
    getAsJsonObject("case").addProperty("key", "case-$id")
    addProperty("risk", risk)
    if (risk == "info") add("commands", JsonArray())
}

private fun batch(vararg rows: JsonObject) = rows.joinToString(",", "[", "]")

class ReferenceCodecTest {
    private val catalog = mapOf("path-78c6803ee700545f480b3ca6" to "مبانی رایانش / مبانی شبکه و اینترنت")
    private suspend fun parse(json: String): List<ReferenceEntity> {
        val result = mutableListOf<ReferenceEntity>()
        ReferenceCodec.scan(json.byteInputStream(), catalog) { result += it }
        return result
    }

    @Test fun sourceLabelUsesExactFileDigestAndDoesNotGuessFromCount() {
        val hash = "3955b36e2127c2de255e28bc4a7d40a732aa0532b0346a61ad5d92c877b14f14"
        assertEquals("ویندوز ۰٫۲۲٫۵۶", sourceVersion(hash))
        assertEquals("نسخهٔ فایل نامشخص", sourceVersion(hash.dropLast(1) + "0"))
        assertEquals("نسخهٔ فایل نامشخص", sourceVersion(""))
    }

    @Test fun allRiskClassesMultiCommandAndPermutedKeysRetainStableSemantics() = runBlocking {
        val rows = riskNames.keys.map { record(it, it) }
        rows.last().getAsJsonArray("commands").add(rows.last().getAsJsonArray("commands")[0].deepCopy())
        rows.last().add("overlaps", JsonArray().apply { add("other") })
        val result = parse(batch(*rows.toTypedArray()))
        assertEquals(riskNames.keys.toList(), result.map { it.risk })
        val reverse = JsonObject()
        rows.last().entrySet().reversed().forEach { reverse.add(it.key, it.value) }
        assertEquals(result.last(), parse(batch(reverse)).single())
        assertEquals(2, JsonParser.parseString(result.last().payload).asJsonObject.getAsJsonArray("commands").size())
        assertNotEquals(result.last().digest, parse(batch(reverse.apply { addProperty("warning","تغییر") })).single().digest)
    }

    @Test fun rejectsDuplicateIdentityForeignNodeInvalidLinksAndHiddenControls() = runBlocking {
        val first = record("first")
        val duplicateKey = record("second").apply { getAsJsonObject("case").addProperty("key","case-first") }
        val invalid = listOf(
            record("a/b"), record("x", "unknown"), record("x").apply { addProperty("node_id","other") },
            record("x").apply { getAsJsonObject("case").addProperty("node_id","other") },
            record("x").apply { getAsJsonObject("case").addProperty("symptom","  1  ") },
            record("x").apply { getAsJsonObject("case").addProperty("title","1") },
            record("x").apply { addProperty("node_title","نام اشتباه") },
            record("x").apply { addProperty("review","2026-02-31") },
            record("x").apply { add("references", JsonArray().apply { add("file:///data/example") }) },
            record("x").apply { add("references", JsonArray().apply { add("https://user@example.invalid/path") }) },
            record("x").apply { addProperty("lab","../x") },
            record("x").apply { addProperty("asset","/local") },
            record("x").apply { addProperty("title","abc\u202Edef") },
            record("x").apply { addProperty("title",true) },
            record("x").apply { addProperty("extra","unsupported") },
            record("x").apply { add("commands",JsonArray()) },
            record("x").apply { remove("warning") }
        ).map { batch(it) } + listOf(batch(first, first), batch(first, duplicateKey), "[]", "{}", batch(first) + "{}",
            batch(first).replaceFirst("{","{\"id\":\"other\","), batch(first).replaceFirst("\"shell\":","\"shell\":\"other\",\"shell\":"),
            batch(first).replaceFirst("\"id\":","\"id\":null,\"id\":"), "[".repeat(60))
        for (text in invalid) assertTrue(runCatching { parse(text) }.isFailure)
    }

    @Test fun rejectsInvalidUtf8OversizeAndStopsOnCancellation() = runBlocking {
        val bytes = batch(sample()).toByteArray().apply { this[12] = 0xff.toByte() }
        assertTrue(runCatching { ReferenceCodec.scan(bytes.inputStream(), catalog) {} }.isFailure)
        assertTrue(runCatching { parse(batch(sample()).replace("fixture-network-read", "x".repeat(90000))) }.isFailure)
        val large = "[" + " ".repeat(ReferenceCodec.MAX_BYTES.toInt()) + "]"
        assertTrue(runCatching { parse(large) }.isFailure)
        var accepted = 0
        val job = launch {
            ReferenceCodec.scan(batch(record("a"), record("b")).byteInputStream(), catalog) {
                accepted++
                currentCoroutineContext().cancel()
            }
        }
        job.join()
        assertTrue(job.isCancelled)
        assertEquals(1, accepted)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26,35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class ReferenceImportTest {
    private val app = RuntimeEnvironment.getApplication()
    private var db = AppDatabase.open(app, "refs.db")
    private var store = ReferenceStore(app, db)
    private fun reopen() {
        db.close()
        db = AppDatabase.open(app, "refs.db")
        store = ReferenceStore(app, db)
    }

    @After fun close() {
        db.close()
        app.deleteDatabase("refs.db")
        app.getSharedPreferences("ref-test",0).edit().clear().commit()
    }

    @Test fun migrationFromThreePreservesChapterQueueAndMedia() = runBlocking {
        db.chapterDao().upsert(ChapterEntity("old", "نام"))
        db.contentItemDao().upsertAll(listOf(ContentItemEntity("u","old","lesson",content="قبلی")))
        db.mediaCacheDao().upsert(MediaCacheEntity("a.png","/old","0".repeat(64),10))
        db.syncJournal().enqueue(listOf(PendingChapter("c","hash",2,"test",true)))
        // A synthetic v3 fixture, retaining all pre-existing tables and indices.
        db.openHelper.writableDatabase.apply {
            execSQL("DROP TABLE reference_cards")
            version = 3
        }
        reopen()
        assertEquals(0,db.references().observeCount().first())
        assertEquals(4,db.openHelper.readableDatabase.version)
        assertEquals("قبلی",db.contentItemDao().get("u")!!.content)
        assertTrue(db.syncJournal().referenced("/old"))
        assertEquals(1,db.syncJournal().count())
        db.openHelper.readableDatabase.query("PRAGMA integrity_check").use {
            assertTrue(it.moveToFirst())
            assertEquals("ok", it.getString(0))
        }
    }

    @Test fun previewIsReadOnlySelectionIsExactAndBuiltinsNeverCollide() = runBlocking {
        val json = batch(record("ipconfig"),record("other","remote"))
        val prefs = app.getSharedPreferences("ref-test",0)
        prefs.edit().putStringSet(QuickReference.FAVORITES_KEY,setOf("ipconfig")).commit()
        val preview = store.preview { json.byteInputStream() }
        assertEquals(0,db.references().observeCount().first())
        val ids = setOf("win:ipconfig")
        for (invalid in listOf(emptySet(),setOf("ipconfig"),setOf("win:unknown"))) {
            assertTrue(runCatching { store.importSelected(preview,invalid) { json.byteInputStream() } }.isFailure)
        }
        assertEquals(ImportResult(1,0),store.importSelected(preview,ids) { json.byteInputStream() })
        reopen()
        assertEquals(ImportResult(0,1),store.importSelected(preview,ids) { json.byteInputStream() })
        assertEquals(listOf(CardState.IDENTICAL,CardState.NEW),store.preview { json.byteInputStream() }.rows.map { it.state })
        assertEquals(1,db.references().observeCount().first())
        assertEquals(48,QuickReference.cards.size)
        assertEquals(setOf("ipconfig"),prefs.getStringSet(QuickReference.FAVORITES_KEY,null))
        assertEquals(0,store.page(selected = setOf("ipconfig")).rows.size)
        assertEquals(1,store.page("تنظيمات IPCONFIG",selected = ids).rows.size)
        assertEquals(0,store.page("%' OR 1=1 --").rows.size)
        assertEquals(0,store.page(risk="remote").rows.size)
        val node = preview.rows.first().let { db.references().detail(it.identity.id)!!.nodeId }
        assertEquals(1, db.references().counts(listOf(node)).first().single().total)
        assertEquals(1, store.page(nodeId=node).rows.size)
    }

    @Test fun changedFileAndStalePreviewConflictRollBackAnEarlierInsert() = runBlocking {
        val original = batch(record("a"),record("b"))
        val other = batch(record("b").apply { addProperty("title","تغییر") })
        val preview = store.preview { original.byteInputStream() }
        val ids = setOf("win:a","win:b")
        assertTrue(runCatching { store.importSelected(preview,ids) { (original+" ").byteInputStream() } }.isFailure)
        assertEquals(0,db.references().observeCount().first())
        val competing = store.preview { other.byteInputStream() }
        store.importSelected(competing,setOf("win:b")) { other.byteInputStream() }
        assertTrue(runCatching { store.importSelected(preview,ids) { original.byteInputStream() } }.isFailure)
        assertNull(db.references().detail("win:a"))
        assertEquals("تغییر",db.references().detail("win:b")!!.title)
        assertEquals(CardState.CONFLICT,store.preview { original.byteInputStream() }.rows.last().state)
        val collision = batch(record("different").apply { getAsJsonObject("case").addProperty("key","case-b") })
        assertEquals(CardState.CONFLICT,store.preview { collision.byteInputStream() }.rows.single().state)
    }

    @Test fun concurrentIdenticalRequestsCommitOnceAndInjectedFailureLeavesNothing() = runBlocking {
        val json = batch(record("a"), record("b"))
        val plan = store.preview { json.byteInputStream() }
        val ids = setOf("win:a","win:b")
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER injected BEFORE INSERT ON reference_cards WHEN NEW.id='win:b'
            BEGIN SELECT RAISE(ABORT,'full'); END
        """)
        assertTrue(runCatching { store.importSelected(plan,ids) { json.byteInputStream() } }.isFailure)
        assertEquals(0,db.references().observeCount().first())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER injected")
        val results = List(2) { async(Dispatchers.IO) { store.importSelected(plan,ids) { json.byteInputStream() } } }.awaitAll()
        assertEquals(2, results.sumOf { it.added })
        assertEquals(2, results.sumOf { it.unchanged })
        assertEquals(2, db.references().observeCount().first())
    }

    @Test fun pagedSyntheticBankDoesNotSkipOrDuplicateAtBoundaries() = runBlocking {
        val cards = (0 until 633).map { record("card-$it",riskNames.keys.elementAt(it%4)).toString() }
        val original = cards.take(570).joinToString(",", "[", "]")
        val first = store.preview { original.byteInputStream() }
        assertEquals(570,store.importSelected(first, first.rows.map { it.identity.id }.toSet()) { original.byteInputStream() }.added)
        val json = cards.joinToString(",", "[", "]")
        val plan = store.preview { json.byteInputStream() }
        val ids = plan.rows.map { it.identity.id }.toSet()
        assertEquals(570,plan.rows.count { it.state == CardState.IDENTICAL })
        assertEquals(63,plan.rows.count { it.state == CardState.NEW })
        assertEquals(ImportResult(63,570), store.importSelected(plan, ids) { json.byteInputStream() })
        reopen()
        assertEquals(ImportResult(0,633), store.importSelected(plan, ids) { json.byteInputStream() })
        val seen = linkedSetOf<String>()
        var cursor = ""
        do {
            val page = store.page(after = cursor)
            assertTrue(page.rows.size <= 30)
            page.rows.forEach { assertTrue(seen.add(it.id)) }
            cursor = page.rows.last().id
        } while (page.hasNext)
        assertEquals(ids, seen)
        assertEquals(30, store.page(risk = "change").rows.size)
        val favorites = ids + setOf("dns","win:absent")
        val schedule = ReferenceState(favorites).queue(db.references(), 1700000000000L)
        assertEquals(634, schedule.due.size)
        assertEquals(1, schedule.missing)
        val expected = plan.rows.filter { it.risk == "change" }.map { it.identity.id }.sorted()
        val actual = mutableListOf<String>()
        do {
            val page = store.page(risk = "change", selected = favorites, after = actual.lastOrNull().orEmpty())
            actual.addAll(page.rows.map { it.id })
        } while (page.hasNext)
        assertEquals(expected, actual)
        assertTrue(store.page(selected = setOf("win:' OR 1=1 --")).rows.isEmpty())
    }
}
