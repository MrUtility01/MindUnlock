package com.mindunlock.app.data.local

import android.database.sqlite.SQLiteDatabase
import androidx.room.withTransaction
import com.mindunlock.app.data.repository.DashboardRepository
import java.time.ZoneOffset
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.SQLiteMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class DashboardRepositoryTest {
    private val context = RuntimeEnvironment.getApplication()
    private val content = AppDatabase.open(context, "catalog-test.db")
    private val user = UserDatabase.open(context, "learner-test.db")
    private val repo = DashboardRepository(content, user)
    private val now = 86_400_000L

    @After fun cleanup() {
        content.close()
        user.close()
        context.deleteDatabase("catalog-test.db")
        context.deleteDatabase("learner-test.db")
    }

    @Test fun exactCrossStoreCountsTimeWindowsAndResumeAfterManyStaleRows() = runBlocking {
        assertNull(repo.snapshot(now, ZoneOffset.UTC).chapter)
        content.chapterDao().upsert(ChapterEntity("a", "الف"))
        val items = listOf(
            ContentItemEntity("card", "a", "flashcard"),
            ContentItemEntity("test", "a", "question", metadataJson = """{"correct_index":1,"options":["X","Y"]}"""),
            ContentItemEntity("new", "a", "flashcard"),
            ContentItemEntity("future", "a", "flashcard"),
            ContentItemEntity("invalid", "a", "exam", reviewKind = 2),
            ContentItemEntity("draft", "a", "flashcard", sourceStatus = "review_required"),
            ContentItemEntity("wrongChapter", "a", "lesson")
        )
        content.contentItemDao().upsertAll(items)
        user.progressDao().upsertAll((1..80).map { ProgressEntity("gone-$it", "a", true, lastOpenedAt = now + it) } + listOf(
            ProgressEntity("card", "a", true, dueAt = now, lastOpenedAt = now - 1),
            ProgressEntity("test", "a", lastOpenedAt = now - 2),
            ProgressEntity("future", "a", dueAt = now + 5),
            ProgressEntity("draft", "a", true, lastOpenedAt = now),
            ProgressEntity("wrongChapter", "b", true, lastOpenedAt = now)
        ))
        user.studyTaskDao().upsertAll((-1L..4L).map { StudyTaskEntity(title = "task", dueAt = now + it) } + listOf(
            StudyTaskEntity(title = "tomorrow", dueAt = 2 * now),
            StudyTaskEntity(title = "done", dueAt = now, completed = true)
        ))
        user.learningSessionDao().upsertAll((1L..7L).map {
            LearningSessionEntity(id = it, topicTitle = "session-$it", startedAt = it, endedAt = it + 30, durationSeconds = 12)
        })
        user.learningSessionFeedbackDao().upsertAll((2L..7L).map { LearningSessionFeedbackEntity(it, 3, 4, 5) })
        val result = repo.snapshot(now, ZoneOffset.UTC)
        assertEquals(6, result.verified)
        assertEquals(1, result.completed)
        assertEquals(3, result.due)
        assertEquals(now + 5, result.refreshAt)
        assertEquals("card", result.read?.uid)
        assertEquals(6, result.chapterSize)
        assertEquals(1, result.chapterCompleted)
        assertEquals(5, result.counts.today)
        assertEquals(1, result.counts.overdue)
        assertEquals(3, result.tasks.size)
        assertEquals(7L, result.reflection?.sessionId)
        assertEquals(1L, result.awaitingFeedback?.id)
        assertEquals(12L, result.lastCompleted?.durationSeconds)
    }

    @Test fun observesBothStoresAndCancelsWithoutPolling() = runBlocking {
        val emissions = kotlinx.coroutines.channels.Channel<Pair<Int, Int>>(4)
        val collector = launch { repo.observe().collect { emissions.send(it.verified to it.completed) } }
        try {
            withTimeout(15000) {
                assertEquals(0 to 0, emissions.receive())
                content.contentItemDao().upsertAll(listOf(ContentItemEntity("id", "c")))
                assertEquals(1 to 0, emissions.receive())
                user.progressDao().upsert(ProgressEntity("id", "c", true))
                assertEquals(1 to 1, emissions.receive())
            }
        } finally { collector.cancelAndJoin() }
        assertTrue(collector.isCancelled)
    }

    @Test fun readerProjectsOneItemPreservingPersonalStatsAndExactPaths() = runBlocking {
        content.contentItemDao().upsertAll(listOf(ContentItemEntity("a","c", summary="خلاصه", content="بدنه", rawJson="discard")))
        val item = content.contentItemDao().observeReader("a").first()
        assertEquals("خلاصه", item?.summary)
        assertEquals("بدنه", item?.content)
        assertNull(item?.rawJson)
        user.progressDao().upsert(ProgressEntity("a", "c", attempts=5, dueAt=42))
        user.progressDao().markOpened("a", "c", 99)
        user.progressDao().markOpened("a", "other", 101)
        val progress = user.progressDao().observeItem("a", "c").first()
        assertEquals(99L, progress?.lastOpenedAt)
        assertEquals(5, progress?.attempts)
        assertEquals(42L, progress?.dueAt)
        user.bookmarkDao().upsert(BookmarkEntity("a", "c"))
        assertTrue(user.bookmarkDao().observeMarked("a", "c").first())
        assertFalse(user.bookmarkDao().observeMarked("a", "different").first())
        content.mediaCacheDao().upsert(MediaCacheEntity("folder/test.jpg", "path", "hash", 20))
        assertNull(content.mediaCacheDao().observePath("elsewhere/test.jpg").first())
        assertEquals("path", content.mediaCacheDao().observePath("folder/test.jpg").first()?.localPath)
    }

    @Test fun indexedSearchKeepsOnlyOneStablePageAcrossTiesAndRollbacks() = runBlocking {
        content.chapterDao().upsert(ChapterEntity("a", "شبکه"))
        val items = (0..60).map { ContentItemEntity("u-$it", "a", "lesson", title="ميكروتيك",
            content="VLAN داده‌ها", summary="خ".repeat(900), orderIndex=3) }
        content.contentItemDao().upsertAll(items + items.first().copy(uid="draft",sourceStatus="draft"))
        suspend fun page(cursor: SearchCursor? = null) =
            ContentSearch.page(content, null, "", "", "میکرو vlan", cursor).first()
        val first = page()
        val second = page(requireNotNull(first.next))
        val third = page(requireNotNull(second.next))
        assertEquals(30, first.entries.size)
        assertEquals(1, third.entries.size)
        assertNull(third.next)
        assertNull(first.previous)
        assertEquals(first.entries, page(requireNotNull(second.previous)).entries)
        assertEquals(items.map { it.uid }.sorted(), (first.entries + second.entries + third.entries).map { it.uid })
        assertTrue(second.entries.all { it.summary?.length == 400 && it.chapterTitle == "شبکه" })
        assertEquals("draft", ContentSearch.page(content, "a", "lesson", "draft", "داده ها", null).first().entries.single().uid)
        assertTrue(ContentSearch.page(content, null, "", "", "%*()", null).first().entries.isEmpty())
        assertTrue(ContentSearch.page(content, null, "", "", "vlan OR unknown", null).first().entries.isEmpty())
        content.contentItemDao().upsertAll(listOf(items[0].copy(title="updated",content="changed")))
        suspend fun changed() = ContentSearch.page(content, null, "", "", "changed", null).first().entries
        assertEquals("u-0", changed().single().uid)
        try {
            content.withTransaction {
                content.contentItemDao().deleteForChapter("a")
                throw CancellationException("cancel import")
            }
        } catch (_: CancellationException) {}
        assertEquals(1, changed().size)
        content.contentItemDao().deleteForChapter("a")
        assertTrue(changed().isEmpty())
    }

    @Test fun newQueriesCancelOldResultsAndNoIndexOnIdleBrowse() = runBlocking {
        content.contentItemDao().upsertAll(listOf(ContentItemEntity("a","c",title="عنوان")))
        assertEquals(1, ContentSearch.page(content, null, "", "", "", null).first().entries.size)
        withContext(Dispatchers.IO) {
            content.openHelper.readableDatabase.query("SELECT name FROM sqlite_master WHERE name='mu_search_v1'").use {
                assertFalse(it.moveToFirst())
            }
        }
        val terms = MutableStateFlow("قدیمی")
        val results = kotlinx.coroutines.channels.Channel<SearchPage>(2)
        val collector = launch {
            terms.collectLatest { term -> ContentSearch.page(content, null, "", "", term, null).collect { results.send(it) } }
        }
        try {
            withTimeout(15000) {
                assertTrue(results.receive().entries.isEmpty())
                terms.value = "عنوا"
                assertEquals("a", results.receive().entries.single().uid)
            }
        } finally { collector.cancelAndJoin() }
        assertTrue(collector.isCancelled)
    }

    @Test fun splitV1OpensThroughProductionBuilderAndBackfillsWithoutLosingPayload() = runBlocking {
        val path = context.getDatabasePath("catalog-test.db")
        path.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(path, null).use { db ->
            db.execSQL("CREATE TABLE chapters (id TEXT NOT NULL PRIMARY KEY,title TEXT NOT NULL,orderIndex INTEGER NOT NULL,groupName TEXT,description TEXT,itemCount INTEGER NOT NULL,contentHash TEXT,rawJson TEXT,syncedAt INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE content_items (uid TEXT NOT NULL PRIMARY KEY,chapterId TEXT NOT NULL,type TEXT,title TEXT,summary TEXT,content TEXT,orderIndex INTEGER NOT NULL,optionsJson TEXT,answer TEXT,explanation TEXT,metadataJson TEXT,sourceStatus TEXT NOT NULL,rawJson TEXT)")
            db.execSQL("CREATE INDEX index_content_items_chapterId ON content_items(chapterId)")
            db.execSQL("CREATE INDEX index_content_items_type ON content_items(type)")
            db.execSQL("CREATE TABLE media_cache (relativePath TEXT NOT NULL PRIMARY KEY,localPath TEXT NOT NULL,sha256 TEXT NOT NULL,size INTEGER NOT NULL,downloadedAt INTEGER NOT NULL)")
            db.execSQL("CREATE TABLE server_config (id INTEGER PRIMARY KEY NOT NULL,host TEXT NOT NULL,port INTEGER NOT NULL,lastConnectedAt INTEGER)")
            db.execSQL("INSERT INTO chapters VALUES ('c','عنوان',1,NULL,NULL,66,'hash',NULL,0)")
            repeat(65) {
                db.execSQL("""INSERT INTO content_items VALUES (?, 'c','quiz','عنوان','خلاصه','متن',1,'["A","B"]',NULL,NULL,'{"correct_index":1}','verified','raw')""", arrayOf("q-$it"))
            }
            db.execSQL("INSERT INTO content_items(uid,chapterId,type,orderIndex,sourceStatus) VALUES('f','c','flashcard',2,'verified')")
            db.version = 1
        }
        user.noteDao().upsert(NoteEntity(title = "شخصی", body = "محفوظ"))
        val migrated = repo.snapshot(now, ZoneOffset.UTC)
        assertEquals(66, migrated.due)
        assertEquals("متن", content.contentItemDao().get("q-64")?.content)
        assertEquals("raw", content.contentItemDao().get("q-0")?.rawJson)
        assertEquals("محفوظ", user.noteDao().getAll().single().body)
        withContext(Dispatchers.IO) {
            for (db in listOf(content.openHelper.readableDatabase, user.openHelper.readableDatabase)) {
                db.query("PRAGMA integrity_check").use { assertTrue(it.moveToFirst()); assertEquals("ok", it.getString(0)) }
                db.query("PRAGMA foreign_key_check").use { assertFalse(it.moveToFirst()) }
            }
        }
        Unit
    }
}
