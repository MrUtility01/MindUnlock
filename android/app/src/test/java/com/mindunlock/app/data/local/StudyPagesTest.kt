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

    @Test fun notePreviewsStaySmallAndExportPreservesAllTiedTimestampsAndFullBodies() = runBlocking {
        val pages = user.personalPages()
        val full = "س".repeat(3000) + " پیوست  "
        val notes = (1L..25L).map { id ->
            NoteEntity(id, "u$id", "c$id", "n$id", "<$id>$full", now, id)
        }
        user.noteDao().upsertAll(notes)
        assertEquals(25, pages.noteCount().first())
        val first = pages.notes("پیوست", 0).first()
        assertEquals(11, first.size)
        assertEquals(400, first.first().body.length)
        assertEquals(25L, first.first().id)
        assertEquals(15L, pages.notes("", 10).first().first().id)
        assertEquals(5, pages.notes("", 20).first().size)
        val old = user.noteDao().getById(first.first().id)!!
        assertEquals(1, pages.editNote(old.id,"جدید",old.body,now+1,now))
        assertEquals(0, pages.editNote(old.id,"قدیمی","lost",now+2,now))
        assertEquals(old.copy(title="جدید",updatedAt=now+1),user.noteDao().getById(old.id))
        val out = java.io.StringWriter()
        assertEquals(25,NoteFiles.writeAll(user,out))
        val contents = out.toString()
        assertEquals(notes.reversed().map { it.body },contents.lines().filter { it.startsWith("<") })
        assertTrue(contents.contains("شناسه مطلب: u25"))
        assertTrue(contents.contains("شناسه فصل: c25"))
    }

    @Test fun rejectUnsafeNoteInputsWithoutReplacingExistingData() = runBlocking {
        val input = """{"title":"عنوان","markdown":"متن کامل"}"""
        val note = NoteFiles.read(input.byteInputStream(), "test.JSON")
        assertEquals("عنوان",note.title)
        assertEquals("متن کامل",note.body)
        user.noteDao().upsert(note)
        val cases = listOf(
            "bad.txt" to byteArrayOf(0xc0.toByte(),0x80.toByte()),
            "huge.md" to ByteArray(NoteFiles.MAX_BYTES + 1) { 65 },
            "blank.txt" to "  ".toByteArray(),
            "run.exe" to "test".toByteArray(),
            "bad.json" to "{".toByteArray()
        )
        for ((name,bytes) in cases) {
            assertTrue(name, runCatching { NoteFiles.read(bytes.inputStream(),name) }.isFailure)
        }
        assertEquals(1,user.personalPages().noteCount().first())
        assertEquals("# تیتر\nخلاصه",NoteFiles.read("# تیتر\nخلاصه".byteInputStream(),"n.md").body)
    }

    @Test fun plannerFiltersUseExclusiveEndAndFocusOrder() = runBlocking {
        val tasks = listOf(
            StudyTaskEntity(1,"a",dueAt=now-1), StudyTaskEntity(2,"a",dueAt=now),
            StudyTaskEntity(3,"a",dueAt=now+999), StudyTaskEntity(4,"a",dueAt=now+1000),
            StudyTaskEntity(5,"b",dueAt=now+45,completed=true), StudyTaskEntity(6,"c")
        )
        user.studyTaskDao().upsertAll(tasks)
        val pages = user.personalPages()
        assertEquals(PlannerCounts(6,1),pages.plannerCounts(now).first())
        assertEquals(com.mindunlock.app.PlannerPolicy.selectDailyFocusTasks(tasks,now),pages.focus().first())
        assertEquals(listOf(2L,3L),pages.tasks("pending","A",now,now+1000,0).first().map { it.id })
        assertEquals(listOf(5L),pages.tasks("completed","",now,now+1000,0).first().map { it.id })
        assertEquals(6,pages.tasks("all","",null,null,0).first().size)
    }

    @Test fun personalSearchUsesBoundedPagesAndLiteralWildcards() = runBlocking {
        val ids = 1L..24L
        user.mindDumpDao().upsertAll(ids.map {
            MindDumpEntity(it,"ایده %$it",status=if(it>20) "archived" else "inbox",updatedAt=now)
        })
        user.journalEntryDao().upsertAll(ids.map {
            JournalEntryEntity(it,body="entry$it",tags=if(it==1L) "DNS" else "IP",updatedAt=now)
        })
        user.laterTopicDao().upsertAll(ids.map {
            LaterTopicEntity(it,"موضوع $it",priority=if(it==3L) 1 else 2,updatedAt=now)
        })
        val pages = user.personalPages()
        assertEquals(InboxCounts(20,4),pages.inboxCounts().first())
        assertEquals(11,pages.inbox("inbox","",0).first().size)
        assertEquals(10,pages.inbox("inbox","",10).first().size)
        assertEquals(listOf(22L),pages.inbox("archived","%22",0).first().map { it.id })
        assertEquals(1L,pages.journal("dns",0).first().single().id)
        assertEquals(4,pages.journal("",20).first().size)
        assertEquals(3L,pages.topics("parked",1,"موضوع",0).first().single().id)
        assertEquals(11,pages.topics("all",0,"",0).first().size)
        assertTrue(pages.topics("active",0,"",0).first().isEmpty())
    }

    @Test fun graphKeepsCrossPageRelationsVisibleAndDenseEdgesReachable() = runBlocking {
        val dao = user.mindMapDao()
        val pages = user.personalPages()
        for (i in 1L..40L) {
            dao.insertNode(MindMapNodeEntity(i,"Node-$i",sourceType="note",sourceId=i,updatedAt=now))
        }
        for (i in 2L..40L) assertTrue(dao.connect(1,i,"پیوند"))
        val ids = pages.graphNodes("",0).first().map { it.id }
        assertEquals((40L downTo 25L).toList(),ids)
        assertEquals(8,pages.graphNodes("",32).first().size)
        for (from in ids.take(4)) for (to in ids) if (from!=to) {
            assertTrue(dao.connect(from,to,"dense"))
        }
        assertEquals(GraphCounts(40,11,99),pages.graphCounts("node-1").first())
        val first = pages.graphEdges(ids,0).first()
        val next = pages.graphEdges(ids,48).first()
        assertEquals(49,first.size)
        assertEquals(12,next.size)
        assertEquals(60,(first.take(48)+next).map { it.id }.distinct().size)
        val links = (0..3).flatMap { pages.relations(1,it*10).first().take(10) }
        assertEquals(39,links.size)
        assertTrue(links.any { it.otherTitle=="Node-40" })
        assertEquals(2,pages.endpoints(1,40).first().size)
        assertEquals(40L,pages.nodeChoices("40",0).first().single().id)
        assertEquals(11,pages.nodeChoices("",10).first().size)
        assertEquals(1,pages.editNode(1,"تغییر","توضیح","نوع",now+1,now))
        assertEquals(0,pages.editNode(1,"کهنه","","نوع",now+2,now))
        assertEquals("تغییر",dao.findBySource("note",1)?.title)
        assertEquals(11,pages.relations(1,0).first().size)
        dao.deleteNode(1)
        assertEquals(GraphCounts(39,39,60),pages.graphCounts("").first())
        dao.deleteAllEdges()
        dao.deleteAllNodes()
        assertEquals(GraphCounts(0,0,0),pages.graphCounts("").first())
    }

    @Test fun ownershipCheckDoesNotDropConflictsAfterFirstBatch() = runBlocking {
        val content = db.contentItemDao()
        val items = (0..110).map { ContentItemEntity("key-$it", if (it==110) "other" else "c", "lesson") }
        content.upsertAll(items)
        val keys = items.map { it.uid }
        assertEquals(ContentOwner("key-110","other"),content.firstCollision(keys,setOf("c")))
        assertNull(content.firstCollision(keys,setOf("c","other")))
        assertNull(content.firstCollision(emptyList(),emptySet()))
    }

    @Test fun labPagesKeepSignedIndicesAndCompletionRechecksPersistence() = runBlocking {
        val lab = ContentItemEntity("lab-item","c","lab")
        val dao = user.labPages()
        user.labStepProgressDao().upsertAll((-75..120).map { LabStepProgressEntity(lab.uid,it,true) })
        user.labQuestionResponseDao().upsertAll((0..60).map { LabQuestionResponseEntity(lab.uid,it,"پاسخ $it") })
        assertEquals(LabCounts(100,50),dao.counts(lab.uid,100,50).first())
        assertEquals((-10..-6).toList()+(10..19).toList(),dao.visibleChecks(lab.uid,10,5).first())
        assertEquals((5..9).toList(),dao.answers(lab.uid,5).first().map { it.questionIndex })
        assertFalse(user.completeLab(lab.copy(sourceStatus="draft"),100,now))
        assertNull(user.progressDao().get(lab.uid))
        user.progressDao().recordAnswer(lab.uid,lab.chapterId,4,"correct",now)
        val due = user.progressDao().get(lab.uid)?.dueAt
        user.setLabStep(lab,42,false)
        assertFalse(user.completeLab(lab,100,now))
        user.setLabStep(lab,42,true)
        assertTrue(user.completeLab(lab,100,now))
        assertTrue(user.progressDao().get(lab.uid)!!.completed)
        user.setLabStep(lab,99,false)
        val after = user.progressDao().get(lab.uid)!!
        assertFalse(after.completed)
        assertEquals(1,after.correct)
        assertEquals(due,after.dueAt)
        assertEquals(99,dao.counts(lab.uid,100,50).first().finished)
    }
    @Test fun fingerprintPagesMatchLegacyUtf8WithEmptyChaptersAndSeparators() = runBlocking {
        val hash = com.mindunlock.app.data.remote.LocalFingerprint(db)
        fun digest(text: String) = java.security.MessageDigest.getInstance("SHA-256")
            .digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
        val chapters = (0..20).map { ChapterEntity("github_x-$it","فصل $it",it,description="سطر\nدو",rawJson="excluded") }
        val records = (1..30).map { i ->
            ContentItemEntity("کلید-$i",chapters.first().id,"lesson","درس $i",content="الف\nب - ک\u001f ی",
                orderIndex=i,metadataJson="""{"i":$i}""",rawJson="raw excluded")
        }
        for (c in chapters.reversed()) db.chapterDao().upsert(c)
        db.chapterDao().upsert(ChapterEntity("githubXx-1","other"))
        db.contentItemDao().upsertAll(records.reversed())
        val expected = chapters.sortedBy { it.id }.map { chapter ->
            val previous = buildString {
                append(listOf(chapter.id,chapter.title,chapter.orderIndex.toString(),chapter.groupName.orEmpty(),
                    chapter.description.orEmpty()).joinToString("\u001f")).append('\n')
                for (row in records.filter { it.chapterId == chapter.id }.sortedBy { it.uid }) {
                    append(listOf(row.uid,row.type,row.title,row.summary,row.content,row.orderIndex.toString(),
                        row.optionsJson,row.answer,row.explanation,row.metadataJson,row.sourceStatus)
                        .joinToString("\u001f") { it.orEmpty() }).append('\n')
                }
            }
            digest(previous).also { assertEquals(it, hash.chapter(chapter)) }
        }
        assertEquals(digest(expected.joinToString("\n",postfix="\n")),hash.bundle("github_x-"))
        assertEquals(20,db.chapterDao().bundlePage("github_x-","").size)
        assertEquals("فصل 0",db.chapterDao().firstBundleTitle("github_x-"))
        val page = db.contentItemDao().fingerprintPage(chapters.first().id,"",true)
        assertEquals(10,page.size)
        assertTrue(page.all { it.rawJson == null })
        db.contentItemDao().upsertAll(listOf(records.last().copy(content="تغییر")))
        assertNotEquals(expected.first(),hash.chapter(chapters.first()))
    }
    @Test fun chapterAndImageMappingsRollBackTogetherOnStorageFailure() = runBlocking {
        val old = ChapterEntity("c","قبل",itemCount=1)
        val before = ContentItemEntity("u","c","lesson",content="قبلی")
        val image = MediaCacheEntity("a.png","/old","a".repeat(64),1)
        db.activateDownloadedChapter(old,listOf(before),listOf(image))
        val next = old.copy(title="بعد")
        val item = before.copy(content="جدید")
        val changed = image.copy(localPath="/new",sha256="b".repeat(64))
        assertTrue(runCatching { db.activateDownloadedChapter(next,listOf(item.copy(sourceStatus="draft")),listOf(changed)) }.isFailure)
        db.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER injected BEFORE INSERT ON media_cache
            BEGIN SELECT RAISE(ABORT,'storage failure'); END
        """.trimIndent())
        assertTrue(runCatching { db.activateDownloadedChapter(next,listOf(item),listOf(changed)) }.isFailure)
        assertEquals(old,db.chapterDao().get("c"))
        assertEquals("قبلی",db.contentItemDao().get("u")?.content)
        assertEquals(image,db.mediaCacheDao().observePath("a.png").first())
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER injected")
        db.activateDownloadedChapter(next,listOf(item),listOf(changed))
        assertEquals("جدید",db.contentItemDao().get("u")?.content)
        assertEquals(changed,db.mediaCacheDao().observePath("a.png").first())
    }
}
