package com.mindunlock.app.data.repository

import android.database.sqlite.SQLiteDatabase
import com.mindunlock.app.data.local.*
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [26, 35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class SyncRecoveryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val name = "recovery-test.db"
    private val root = File(context.filesDir, "test-media")
    private var db = AppDatabase.open(context, name)
    private val journal get() = db.syncJournal()
    private val recovery get() = SyncRecovery(db, root)
    private val origin = SyncRecovery.origin("https://windows.invalid:443", "learner")
    private val chapter = ManifestChapter("c", "درس", 1, null, null, 1, "1".repeat(64))

    private fun reopen() {
        db.close()
        db = AppDatabase.open(context, name)
    }

    private fun entry(text: String): MediaCacheEntity {
        val bytes = text.toByteArray()
        val hash = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        return MediaCacheEntity("$text.png", ReaderMedia.objectFile(root, hash).absolutePath, hash, bytes.size.toLong())
    }

    @After fun cleanup() {
        db.close()
        context.deleteDatabase(name)
        root.deleteRecursively()
    }

    @Test fun v2MigrationKeepsChaptersItemsLegacyPathsAndIndices() = runBlocking {
        val path = context.getDatabasePath(name)
        path.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use { sql ->
            sql.execSQL("CREATE TABLE chapters (id TEXT NOT NULL PRIMARY KEY,title TEXT NOT NULL,orderIndex INTEGER NOT NULL,groupName TEXT,description TEXT,itemCount INTEGER NOT NULL,contentHash TEXT,rawJson TEXT,syncedAt INTEGER NOT NULL)")
            sql.execSQL("CREATE TABLE content_items (uid TEXT NOT NULL PRIMARY KEY,chapterId TEXT NOT NULL,type TEXT,title TEXT,summary TEXT,content TEXT,orderIndex INTEGER NOT NULL,optionsJson TEXT,answer TEXT,explanation TEXT,metadataJson TEXT,sourceStatus TEXT NOT NULL,rawJson TEXT,reviewKind INTEGER NOT NULL DEFAULT 0)")
            sql.execSQL("CREATE INDEX index_content_items_chapterId ON content_items(chapterId)")
            sql.execSQL("CREATE INDEX index_content_items_type ON content_items(type)")
            sql.execSQL("CREATE INDEX index_content_items_sourceStatus_chapterId_orderIndex_uid ON content_items(sourceStatus,chapterId,orderIndex,uid)")
            sql.execSQL("CREATE INDEX index_content_items_reviewKind_uid_chapterId ON content_items(reviewKind,uid,chapterId)")
            sql.execSQL("CREATE TABLE media_cache (relativePath TEXT NOT NULL PRIMARY KEY,localPath TEXT NOT NULL,sha256 TEXT NOT NULL,size INTEGER NOT NULL,downloadedAt INTEGER NOT NULL)")
            sql.execSQL("CREATE TABLE server_config (id INTEGER PRIMARY KEY NOT NULL,host TEXT NOT NULL,port INTEGER NOT NULL,lastConnectedAt INTEGER)")
            sql.execSQL("INSERT INTO chapters VALUES('c','محفوظ',1,NULL,NULL,1,'v2',NULL,0)")
            sql.execSQL("INSERT INTO content_items(uid,chapterId,type,orderIndex,sourceStatus,reviewKind,rawJson) VALUES('u','c','flashcard',1,'verified',1,'legacy')")
            sql.execSQL("INSERT INTO media_cache VALUES('legacy.png','/old','hash',7,8)")
            sql.execSQL("INSERT INTO server_config VALUES(1,'local.invalid',82,0)")
            sql.version = 2
        }
        assertEquals(0, journal.count())
        assertEquals(3, db.openHelper.readableDatabase.version)
        assertEquals("محفوظ", db.chapterDao().get("c")!!.title)
        assertEquals("legacy", db.contentItemDao().get("u")!!.rawJson)
        assertEquals(1, db.contentItemDao().get("u")!!.reviewKind)
        assertEquals(82, db.serverConfigDao().get()!!.port)
        assertTrue(journal.referenced("/old"))
        db.openHelper.readableDatabase.query("EXPLAIN QUERY PLAN SELECT 1 FROM media_cache WHERE localPath='/old'").use {
            assertTrue(it.moveToFirst())
            assertTrue(it.getString(3).contains("index_media_cache_localPath"))
        }
        reopen()
        assertTrue(journal.referenced("/old"))
        db.openHelper.readableDatabase.query("PRAGMA integrity_check").use {
            assertTrue(it.moveToFirst())
            assertEquals("ok", it.getString(0))
        }
        db.openHelper.readableDatabase.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
    }

    @Test fun pendingPagesRequireSameOriginAccountVersionAndExplicitForget() = runBlocking {
        val all = List(83) { chapter.copy(id = "c-$it") }
        recovery.begin(origin, all, true)
        reopen()
        assertEquals(40, journal.pendingPage("").size)
        assertEquals(83, journal.count())
        assertTrue(runCatching { recovery.begin(origin, all.take(1), false) }.isFailure)
        for (wrong in listOf(SyncRecovery.origin("https://windows.invalid:443", "other"),
            SyncRecovery.origin("http://windows.invalid:443", "learner"),
            SyncRecovery.origin("https://windows.invalid:82", "learner"))) {
            assertTrue(runCatching { recovery.restore(wrong, all) }.isFailure)
        }
        assertTrue(runCatching { recovery.restore(origin, all.drop(1)) }.isFailure)
        assertTrue(runCatching { recovery.restore(origin, all.map { it.copy(itemCount = 2) }) }.isFailure)
        assertTrue(runCatching { recovery.restore(origin, all.map { it.copy(contentHash = "2".repeat(64)) }) }.isFailure)
        assertEquals(1, journal.finish(all[40].id, chapter.contentHash))
        val pending = recovery.restore(origin, all)
        assertEquals(all.filterIndexed { index, _ -> index != 40 }, pending.chapters)
        assertTrue(pending.images)
        db.chapterDao().upsert(ChapterEntity("other", "preserved"))
        journal.forget()
        assertEquals(0, journal.count())
        assertEquals("preserved", db.chapterDao().get("other")!!.title)
    }

    @Test fun restartCleansOnlyMarkedUnreferencedVerifiedFilesAndPartialWrites() = runBlocking {
        root.mkdirs()
        val legacy = File(root, "legacy.png").apply { writeText("old") }
        val orphan = entry("orphan")
        val dir = File(orphan.localPath).parentFile!!.apply { mkdirs() }
        val unknown = File(dir, "sync-unowned.part").apply { writeText("old") }
        val previous = entry("previous")
        File(previous.localPath).writeText("previous")
        assertTrue(runCatching { recovery.reserve(previous) }.isFailure)
        val ticket = recovery.reserve(orphan)
        SyncImages.stage(root, orphan, "orphan".byteInputStream(), ticket)
        val partial = recovery.reserve(entry("partial"))
        val temp = SyncRecovery.part(dir, partial.nonce).apply { writeText("p") }
        val active = entry("active")
        val activeTicket = recovery.reserve(active)
        SyncImages.stage(root, active, "active".byteInputStream(), activeTicket)
        db.mediaCacheDao().upsert(active.copy(relativePath = "shared.png"))
        val changed = entry("changed")
        recovery.reserve(changed)
        File(changed.localPath).writeText("altered")
        val alias = entry("alias")
        recovery.reserve(alias)
        val link = Files.createSymbolicLink(File(alias.localPath).toPath(), legacy.toPath())
        try {
            reopen()
            assertEquals(5, journal.stagedPage().size)
            recovery.recover()
            recovery.recover()
            assertTrue(journal.stagedPage().isEmpty())
            assertFalse(temp.exists())
            assertFalse(File(orphan.localPath).exists())
            assertEquals("old", legacy.readText())
            assertEquals("old", unknown.readText())
            assertEquals("active", File(active.localPath).readText())
            assertEquals("previous", File(previous.localPath).readText())
            assertEquals("altered", File(changed.localPath).readText())
            assertTrue(Files.isSymbolicLink(link))
        } finally { Files.deleteIfExists(link) }
        Unit
    }

    @Test fun queueAndReceiptAreAcknowledgedOnlyInsideSuccessfulChapterCommit() = runBlocking {
        val user = UserDatabase.open(context, "learner.db")
        try {
            user.noteDao().upsert(NoteEntity(title = "خصوصی", body = "یادداشت"))
            db.chapterDao().upsert(ChapterEntity("c", "old"))
            val next = ChapterEntity("c", "new", itemCount = 1, contentHash = chapter.contentHash)
            val items = listOf(ContentItemEntity("u", "c", "lesson"))
            val image = entry("test")
            recovery.begin(origin, listOf(chapter), true)
            val ticket = recovery.reserve(image)
            SyncImages.stage(root, image, "test".byteInputStream(), ticket)
            db.openHelper.writableDatabase.execSQL("""
                CREATE TRIGGER reject_finish BEFORE DELETE ON sync_pending
                BEGIN SELECT RAISE(ABORT,'interrupted'); END
            """)
            assertTrue(runCatching { db.activateDownloadedChapter(next, items, listOf(image), true) }.isFailure)
            reopen()
            assertEquals(1, journal.count())
            assertEquals(ticket, journal.stagedPage().single())
            assertNull(db.contentItemDao().get("u"))
            assertNull(db.mediaCacheDao().observePath(image.relativePath).first())
            assertEquals("old", db.chapterDao().get("c")!!.title)
            db.openHelper.writableDatabase.execSQL("DROP TRIGGER reject_finish")
            db.activateDownloadedChapter(next, items, listOf(image), true)
            reopen()
            recovery.recover()
            assertEquals(0, journal.count())
            assertTrue(journal.stagedPage().isEmpty())
            assertNotNull(ReaderMedia.verifiedFile(root, image))
            assertEquals("new", db.chapterDao().get("c")!!.title)
            assertEquals("یادداشت", user.noteDao().getAll().single().body)
        } finally {
            user.close()
            context.deleteDatabase("learner.db")
        }
    }
}
