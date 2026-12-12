package com.mindunlock.app.data.local

import com.mindunlock.app.LearningAnalytics
import com.mindunlock.app.data.repository.*
import java.time.ZoneId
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
@Config(sdk = [35])
@SQLiteMode(SQLiteMode.Mode.NATIVE)
class StudyPagesTest {
    private val context = RuntimeEnvironment.getApplication()
    private val db = AppDatabase.open(context, "pages.db")
    private val user = UserDatabase.open(context, "personal-pages.db")
    private val now = 1_800_000_000_000L
    private val zone = ZoneId.of("Asia/Tehran")

    @After fun cleanup() {
        db.close()
        user.close()
        context.deleteDatabase("pages.db")
        context.deleteDatabase("personal-pages.db")
    }

    @Test fun boundedQueuesRejectInvalidKeysAndMatchDashboardDue() = runBlocking {
        val records = listOf(
            ContentItemEntity("q1","c","quiz",metadataJson = """{"options":["A","B"],"correct_index":1}"""),
            ContentItemEntity("q2","c","quiz",metadataJson = """{"options":["A","B"],"correct_index":2}"""),
            ContentItemEntity("card","c","flashcard"),
            ContentItemEntity("card-draft","c","flashcard",sourceStatus="draft")
        )
        db.contentItemDao().upsertAll(records)
        user.progressDao().markOpened("q1","c",now)
        val queues = StudyQueueRepository(db,user)
        assertEquals(1, queues.turn(Deck.QUIZ,0,now).size)
        assertEquals("q1", queues.turn(Deck.QUIZ,0,now).item?.uid)
        assertEquals("card", queues.turn(Deck.CARDS,0,now).item?.uid)
        assertEquals(2, queues.turn(Deck.DUE,0,now).size)
        assertTrue(user.progressDao().recordAnswer("card","c",0,"wrong",now))
        assertEquals("q1",queues.turn(Deck.DUE,0,now).item?.uid)
        assertTrue(user.progressDao().recordAnswer("q1","c",4,"correct",now))
        assertEquals(0, queues.turn(Deck.DUE,0,now).size)
        assertEquals(1, queues.turn(Deck.DUE,0,now+600000).size)
        assertEquals(DashboardRepository(db,user).snapshot(now+600000,zone).due,
            queues.turn(Deck.DUE,0,now+600000).size)
        assertFalse(user.progressDao().recordAnswer("q1","other",0,"wrong",now))
        assertEquals(0,user.progressDao().get("q1")?.wrong)
    }

    @Test fun concurrentOpenCompleteAndReviewPreserveEachOthersFields() = runBlocking {
        val dao = user.progressDao()
        coroutineScope {
            launch(Dispatchers.IO) { dao.markRead("u","c",now) }
            launch(Dispatchers.IO) { dao.markOpened("u","c",now) }
            repeat(8) { launch(Dispatchers.IO) { dao.recordAnswer("u","c",4,"correct",now) } }
        }
        val record = requireNotNull(dao.get("u"))
        assertTrue(record.completed)
        assertEquals(now,record.lastOpenedAt)
        assertEquals(8, record.correct)
        assertEquals(8, record.attempts)
    }

    @Test fun thousandsOfBookmarksMissingItemsAndProjectsArePaged() = runBlocking {
        val items = (0..62).map {
            ContentItemEntity("lab-$it", "c","lab", "lab $it", summary="خ".repeat(900),
                content=if (it == 62) "only % match" else "data", orderIndex=it)
        }
        db.contentItemDao().upsertAll(items)
        user.bookmarkDao().upsertAll((0..1100).map { BookmarkEntity("lab-$it","c",it.toLong()) })
        user.studyTaskDao().upsertAll((1..8).map { StudyTaskEntity(title="پروژه", taskType="project") })
        val store = StudyPagesRepository(db,user)
        val first = store.saved("",0).first()
        assertEquals(1101,first.total)
        assertEquals(30,first.entries.size)
        assertTrue(first.hasNext)
        assertFalse(first.entries.first().available)
        assertEquals("lab-62", store.saved("%",0).first().entries.single().uid)
        assertTrue(store.saved("' OR 1=1 --",0).first().entries.isEmpty())
        val labs = store.labs("", "lab", 0, 0).first()
        assertEquals(63,labs.total)
        assertEquals(30,labs.items.size)
        assertEquals(400,labs.items[0].summary?.length)
        assertEquals(5,labs.projects.size)
        assertTrue(labs.moreProjects)
        assertEquals(3,store.labs("", "", 2, 1).first().projects.size)
        assertEquals("lab-62",store.labs("only","",0,0).first().items.single().uid)
    }

    @Test fun catalogAvailabilityUsesVerifiedRowsAndEngineReadsFiveTopics() = runBlocking {
        val ids = (0..60).map { "roadmap-path-$it" }
        ids.forEachIndexed { index,id -> db.chapterDao().upsert(ChapterEntity(id, "chapter $index", index, itemCount=0)) }
        db.contentItemDao().upsertAll(ids.mapIndexed { index, id ->
            ContentItemEntity("u-$index",id,"lesson",sourceStatus=if(index==0) "draft" else "verified")
        })
        user.progressDao().markRead("u-1", ids[1], now)
        repeat(7) { index ->
            val id = user.mindDumpDao().insert(MindDumpEntity(content = "topic $index", category="learning"))
            user.mindDumpDao().convertToLaterTopic(id)
        }
        val catalog = db.chapterDao()
        assertEquals(60, catalog.observeRoadmapCount().first())
        assertEquals(49,catalog.observeAvailableRoadmapIds(ids.take(50)).first().size)
        assertTrue(catalog.observeAvailableRoadmapIds(emptyList()).first().isEmpty())
        val repo = LearningRepository(db,user)
        val overview = repo.overview(ids[5]).first()
        assertEquals(ids[2],overview.next?.id)
        assertEquals(ids[5],overview.selected?.id)
        assertEquals(7,overview.topicCount)
        assertEquals(5,overview.topics.size)
        val first = repo.list("",0).first()
        assertTrue(first.more)
        assertEquals(30,first.chapters.size)
        assertEquals(1,first.chapters[1].done)
        assertEquals(ids.last(),repo.list("",2).first().chapters.single().id)
        assertEquals(1,repo.list("chapter 60",0).first().chapters.size)
    }

    @Test fun aggregateReportMatchesOriginalReferenceCalculationAndPaginates() = runBlocking {
        val chapters = listOf(ChapterEntity("a","الف"), ChapterEntity("b","ب"))
        val items = listOf(ContentItemEntity("x","a","flashcard"), ContentItemEntity("y","b","lesson"),
            ContentItemEntity("z","a","lesson",sourceStatus="draft"))
        val records = listOf(
            ProgressEntity("x","a",true, attempts=4, correct=1, wrong=8, quality=2, dueAt=now, updatedAt=now),
            ProgressEntity("y","b", attempts=2, correct=7, wrong=-3, updatedAt=now-86400000),
            ProgressEntity("z","a",true,updatedAt=now),ProgressEntity("stale","a",true,updatedAt=now))
        val sessions = listOf(
            LearningSessionEntity(id=1,startedAt=now-91000,endedAt=now,durationSeconds=70),
            LearningSessionEntity(id=2,startedAt=now-86430000,endedAt=now-86240000),
            LearningSessionEntity(id=3,startedAt=now-1,endedAt=now-10),
            LearningSessionEntity(id=4,startedAt=now-20,endedAt=now+10))
        val tasks = listOf(StudyTaskEntity(title="y",dueAt=now-1), StudyTaskEntity(title="x",completed=true))
        val feedback = listOf(LearningSessionFeedbackEntity(1,3,4,2,5,3),
            LearningSessionFeedbackEntity(2,5,4,5),LearningSessionFeedbackEntity(4,4,4,5))
        chapters.forEach { db.chapterDao().upsert(it) }
        db.contentItemDao().upsertAll(items)
        user.progressDao().upsertAll(records)
        user.learningSessionDao().upsertAll(sessions)
        user.studyTaskDao().upsertAll(tasks)
        user.learningSessionFeedbackDao().upsertAll(feedback)
        val expected = LearningAnalytics.build(chapters, items, records, tasks, sessions, now, zone, feedback)
        val repository = ProgressRepository(db,user)
        assertEquals(expected, repository.snapshot(0,now,zone).report)
        db.contentItemDao().upsertAll((1..24).map { ContentItemEntity("extra-$it","part-$it","lesson") })
        val first = repository.snapshot(0,now,zone)
        assertEquals(20, first.report.chapters.size)
        assertTrue(first.more)
        assertEquals(6,repository.snapshot(1,now,zone).report.chapters.size)
    }
}
