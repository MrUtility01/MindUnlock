package com.mindunlock.app.data.repository

import com.mindunlock.app.RoadmapCatalog
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.data.local.ChapterEntity
import com.mindunlock.app.data.local.ReaderMedia
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class WindowsTransferTest {
    private val context = RuntimeEnvironment.getApplication()
    private var db = AppDatabase.open(context, "windows.db")
    private val fixture = windowsFixture()
    private val manifest = fixture.getAsJsonObject("manifest")
    private val chapter = fixture.getAsJsonObject("response")
    private val id = chapter.getAsJsonObject("chapter").requiredText("id")
    private val host = "windows.invalid"
    private val media = File(context.filesDir, "media")
    private val catalog by lazy {
        syntheticCatalog(RoadmapCatalog.load(context), mapOf(id to 2)).toString()
    }
    private var status = """{"configured":true,"authenticated":false,"username":"tester"}"""
    private var loginOk = true
    private var confirm = true
    private var failAt = ""
    private val paths = mutableListOf<String>()
    private val client = OkHttpClient.Builder().addInterceptor { chain ->
        val request = chain.request()
        check(request.url.isHttps && request.url.host == host)
        val path = request.url.encodedPath
        paths.add(path)
        val text = when (path) {
            "/api/auth/status" -> status
            "/api/auth/login" -> {
                check(request.method == "POST")
                if (confirm) status = """{"configured":true,"authenticated":true,"username":"tester"}"""
                """{"ok":$loginOk,"username":"tester"}"""
            }
            "/api/sync/roadmap/catalog" -> catalog
            "/api/sync/manifest" -> {
                check(request.url.query == "roadmap_only=true")
                manifest.toString()
            }
            "/api/sync/chapter/$id" -> chapter.toString()
            "/media/a.png" -> "synthetic-image"
            else -> error("unexpected route")
        }
        Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
            .code(if (path == failAt) 401 else 200).message("mock").body(text.toResponseBody()).build()
    }.build()
    private fun repository() = SyncRepository(context, db, client, Dispatchers.Unconfined)
    private var sync = repository()
    private suspend fun preview() = sync.fetchManifest(host, 443, "tester", "fixture-only")
    private suspend fun select(list: List<ManifestChapter>, images: Boolean = false) =
        sync.syncSelected(host, 443, list, images)

    @After fun close() {
        db.close()
        context.deleteDatabase("windows.db")
        media.deleteRecursively()
    }

    @Test fun noSilentAccessOnMalformedStatusRefusedLoginOrUnconfirmedSession() = runBlocking {
        val original = status
        for (invalid in listOf("""{"configured":false,"authenticated":false}""",
            """{"configured":true,"authenticated":"true"}""", """{"configured":true}""")) {
            status = invalid
            assertTrue(runCatching { preview() }.isFailure)
        }
        status = original
        loginOk = false
        assertTrue(runCatching { preview() }.isFailure)
        status = original
        loginOk = true
        confirm = false
        assertTrue(runCatching { preview() }.isFailure)
        assertFalse(paths.any { it.startsWith("/api/sync") })
    }

    @Test fun selectedOnlyRepairIncompleteCacheAndReuseVerifiedMedia() = runBlocking {
        manifest.array("media_files").apply {
            get(0).asJsonObject.addProperty("url", "https://ignored.invalid/a.png")
            add(get(0).asJsonObject.deepCopy().apply { addProperty("path", "b.png") })
        }
        val selection = preview()
        assertTrue(runCatching { select(selection + selection) }.isFailure)
        assertTrue(runCatching { sync.syncSelected(host, 8443, selection) }.isFailure)
        db.chapterDao().upsert(ChapterEntity(id, "old", itemCount = 2, contentHash = selection.single().contentHash))
        assertEquals(1, select(selection).downloaded)
        assertEquals(1, select(selection).skipped)
        assertFalse(paths.any { it.startsWith("/media/") })
        assertEquals(1, select(selection, true).downloaded)
        assertEquals(1, select(selection, true).downloaded)
        assertEquals(1, paths.count { it == "/media/a.png" })
        val entry = db.mediaCacheDao().observePath("a.png").first()!!
        assertEquals("synthetic-image", ReaderMedia.verifiedFile(media, entry)!!.readText())
        assertNull(db.mediaCacheDao().observePath("b.png").first())
        assertEquals("verified", db.contentItemDao().get("a")!!.sourceStatus)
    }

    @Test fun sessionExpiryAndChangedRevisionLeavePreviousChapterIntact() = runBlocking {
        val selection = preview()
        db.chapterDao().upsert(ChapterEntity(id, "old"))
        val valid = status
        status = """{"configured":true,"authenticated":true,"username":"another"}"""
        assertTrue(runCatching { select(selection) }.isFailure)
        assertFalse(paths.any { "/chapter/" in it })
        status = valid
        failAt = "/api/sync/chapter/$id"
        assertTrue(runCatching { select(selection, true) }.isFailure)
        assertEquals(1, db.syncJournal().count())
        failAt = "/media/a.png"
        assertTrue(runCatching { sync.resumeSelected(host, 443, selection) }.isFailure)
        assertEquals(failAt, paths.last())
        assertEquals("old", db.chapterDao().get(id)?.title)
        failAt = ""
        manifest.array("chapters")[0].asJsonObject.addProperty("content_hash", fixture.requiredText("alternate_hash"))
        assertTrue(runCatching { sync.resumeSelected(host, 443, selection) }.isFailure)
        assertEquals(1, db.syncJournal().count())
        assertEquals("old", db.chapterDao().get(id)?.title)
        assertNull(db.contentItemDao().get("a"))
        val log = File(context.filesDir, "logs/downloads.log").readText()
        assertFalse("tester" in log || "fixture-only" in log || host in log || id in log)
    }

    @Test fun afterCloseAndReopenNoRequestUntilReconnectedAndExplicitlyResumed() = runBlocking {
        val selection = preview()
        failAt = "/media/a.png"
        assertTrue(runCatching { select(selection, true) }.isFailure)
        db.close()
        db = AppDatabase.open(context, "windows.db")
        sync = repository()
        paths.clear()
        sync.recoverInterruptedObjects()
        val pending = sync.pendingSelection.first()
        assertTrue(pending.images)
        assertEquals(1, pending.remaining)
        assertTrue(runCatching { sync.resumeSelected(host, 443, selection) }.isFailure)
        assertTrue(paths.isEmpty())
        failAt = ""
        val fresh = preview()
        val changed = fresh.map { it.copy(contentHash = "0".repeat(64)) }
        assertTrue(runCatching { sync.resumeSelected(host, 443, changed) }.isFailure)
        assertTrue(runCatching { select(fresh, false) }.isFailure)
        assertFalse(paths.any { it.startsWith("/media/") || "/chapter/" in it })
        assertEquals(1, sync.resumeSelected(host, 443, fresh).downloaded)
        assertEquals(0, db.syncJournal().count())
        assertEquals(1, paths.count { it.startsWith("/media/") })
        assertTrue(db.syncJournal().stagedPage().isEmpty())
    }

    @Test fun cachedChapterIsNotAcknowledgedAgainstAnOutdatedManifest() = runBlocking {
        val selection = preview()
        assertEquals(1, select(selection).downloaded)
        val reads = paths.count { "/chapter/" in it }
        manifest.array("chapters")[0].asJsonObject.addProperty("content_hash", fixture.requiredText("alternate_hash"))
        assertTrue(runCatching { select(selection) }.isFailure)
        assertEquals(1, db.syncJournal().count())
        assertEquals(reads, paths.count { "/chapter/" in it })
        assertEquals(selection.single().contentHash, db.chapterDao().get(id)?.contentHash)
        sync.forgetSelection()
        assertEquals(0, db.syncJournal().count())
        assertEquals("verified", db.contentItemDao().get("a")!!.sourceStatus)
    }
}
