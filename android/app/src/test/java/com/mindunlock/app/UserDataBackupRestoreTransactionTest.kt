package com.mindunlock.app

import androidx.room.Room
import com.mindunlock.app.data.local.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UserDataBackupRestoreTransactionTest {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var database: UserDatabase
    private val safetyDirectory: File
        get() = File(context.filesDir, "backup-safety")

    @Before
    fun setUp() {
        safetyDirectory.deleteRecursively()
        database = Room.inMemoryDatabaseBuilder(context, UserDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        database.close()
        safetyDirectory.deleteRecursively()
    }

    @Test
    fun restoreFailureRollsBackEverySeededTableAndPreservesSafetyBackup() = runBlocking {
        database.progressDao().upsert(
            ProgressEntity(
                itemUid = "existing-progress",
                chapterId = "existing-chapter",
                completed = true,
                correct = 3
            )
        )
        database.noteDao().upsert(
            NoteEntity(title = "یادداشت قبلی", body = "این داده باید حفظ شود.")
        )
        database.bookmarkDao().upsert(
            BookmarkEntity(itemUid = "existing-bookmark", chapterId = "existing-chapter")
        )
        database.studyTaskDao().upsert(
            StudyTaskEntity(title = "کار قبلی", details = "جزئیات حفظ‌شده")
        )
        database.mindDumpDao().insert(
            MindDumpEntity(content = "ورودی قبلی صندوق", category = "thought")
        )
        database.journalEntryDao().insert(
            JournalEntryEntity(title = "روزنگار قبلی", body = "متن خصوصی حفظ‌شده")
        )
        database.laterTopicDao().insert(
            LaterTopicEntity(title = "موضوع بعداً", details = "برای زمان مناسب")
        )
        database.labStepProgressDao().upsert(
            LabStepProgressEntity(itemUid = "existing-lab", stepIndex = 2, completed = true)
        )
        database.learningSessionDao().insert(
            LearningSessionEntity(topicTitle = "جلسه قبلی", startedAt = 1_700_000_000_000L)
        )

        // Force a deterministic SQLite failure after several replacement collections
        // have already been inserted inside the restore transaction.
        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER fail_restore_mind_dump
            BEFORE INSERT ON mind_dump
            BEGIN
                SELECT RAISE(ABORT, 'forced restore failure');
            END
            """.trimIndent()
        )

        val document = UserDataBackupDocument(
            schemaVersion = UserDataBackupCodec.CURRENT_SCHEMA_VERSION,
            exportedAt = 1_800_000_000_000L,
            appVersion = "transaction-test",
            payload = UserDataBackupPayload(
                progress = listOf(
                    ProgressEntity(
                        itemUid = "replacement-progress",
                        chapterId = "replacement-chapter",
                        completed = true
                    )
                ),
                notes = listOf(
                    NoteEntity(title = "یادداشت جایگزین", body = "نباید ثبت شود.")
                ),
                bookmarks = listOf(
                    BookmarkEntity(itemUid = "replacement-bookmark", chapterId = "replacement-chapter")
                ),
                tasks = listOf(
                    StudyTaskEntity(title = "کار جایگزین")
                ),
                mindDump = listOf(
                    MindDumpEntity(content = "ورودی جایگزین", category = "idea")
                )
            )
        )

        val result = runCatching {
            UserDataBackupManager.restore(context, database, document)
        }

        assertTrue("Restore must fail when SQLite rejects a mid-transaction insert.", result.isFailure)

        val progressAfterFailure = database.progressDao().getAll()
        assertEquals(1, progressAfterFailure.size)
        assertEquals("existing-progress", progressAfterFailure.single().itemUid)
        assertEquals(3, progressAfterFailure.single().correct)

        val notesAfterFailure = database.noteDao().getAll()
        assertEquals(1, notesAfterFailure.size)
        assertEquals("یادداشت قبلی", notesAfterFailure.single().title)
        assertEquals("این داده باید حفظ شود.", notesAfterFailure.single().body)

        val bookmarksAfterFailure = database.bookmarkDao().getAll()
        assertEquals(1, bookmarksAfterFailure.size)
        assertEquals("existing-bookmark", bookmarksAfterFailure.single().itemUid)

        val tasksAfterFailure = database.studyTaskDao().getAll()
        assertEquals(1, tasksAfterFailure.size)
        assertEquals("کار قبلی", tasksAfterFailure.single().title)

        val mindDumpAfterFailure = database.mindDumpDao().getAll()
        assertEquals(1, mindDumpAfterFailure.size)
        assertEquals("ورودی قبلی صندوق", mindDumpAfterFailure.single().content)

        val journalAfterFailure = database.journalEntryDao().getAll()
        assertEquals(1, journalAfterFailure.size)
        assertEquals("روزنگار قبلی", journalAfterFailure.single().title)

        val laterAfterFailure = database.laterTopicDao().getAll()
        assertEquals(1, laterAfterFailure.size)
        assertEquals("موضوع بعداً", laterAfterFailure.single().title)

        val labAfterFailure = database.labStepProgressDao().getAll()
        assertEquals(1, labAfterFailure.size)
        assertEquals("existing-lab", labAfterFailure.single().itemUid)
        assertEquals(2, labAfterFailure.single().stepIndex)

        val sessionsAfterFailure = database.learningSessionDao().getAll()
        assertEquals(1, sessionsAfterFailure.size)
        assertEquals("جلسه قبلی", sessionsAfterFailure.single().topicTitle)

        val safetyFiles = safetyDirectory.listFiles()
            ?.filter { it.isFile && it.extension == "json" }
            .orEmpty()
        assertEquals("A safety backup must be persisted before the restore transaction starts.", 1, safetyFiles.size)

        val safetyDocument = UserDataBackupCodec.decode(safetyFiles.single().readText(Charsets.UTF_8))
        assertEquals("existing-progress", safetyDocument.payload.progress.single().itemUid)
        assertEquals("یادداشت قبلی", safetyDocument.payload.notes.single().title)
        assertEquals("existing-bookmark", safetyDocument.payload.bookmarks.single().itemUid)
        assertEquals("کار قبلی", safetyDocument.payload.tasks.single().title)
        assertEquals("ورودی قبلی صندوق", safetyDocument.payload.mindDump.single().content)
        assertEquals("روزنگار قبلی", safetyDocument.payload.journalEntries.single().title)
        assertEquals("موضوع بعداً", safetyDocument.payload.laterTopics.single().title)
        assertEquals("existing-lab", safetyDocument.payload.labStepProgress.single().itemUid)
        assertEquals("جلسه قبلی", safetyDocument.payload.learningSessions.single().topicTitle)
    }

    @Test
    fun successfulRestoreReplacesAndRestoresAllNineCollections() = runBlocking {
        // Seed stale records in every collection; a successful restore must replace them.
        database.progressDao().upsert(
            ProgressEntity(itemUid = "stale-progress", chapterId = "old")
        )
        database.noteDao().upsert(NoteEntity(title = "یادداشت قدیمی", body = "حذف شود"))
        database.bookmarkDao().upsert(BookmarkEntity(itemUid = "stale-bookmark", chapterId = "old"))
        database.studyTaskDao().upsert(StudyTaskEntity(title = "کار قدیمی"))
        database.mindDumpDao().insert(MindDumpEntity(content = "ورودی قدیمی"))
        database.journalEntryDao().insert(JournalEntryEntity(title = "روزنگار قدیمی", body = "حذف شود"))
        database.laterTopicDao().insert(LaterTopicEntity(title = "موضوع قدیمی"))
        database.labStepProgressDao().upsert(
            LabStepProgressEntity(itemUid = "stale-lab", stepIndex = 1, completed = true)
        )
        database.learningSessionDao().insert(
            LearningSessionEntity(topicTitle = "جلسه قدیمی", startedAt = 1_600_000_000_000L)
        )

        val restoredPayload = UserDataBackupPayload(
            progress = listOf(
                ProgressEntity(
                    itemUid = "restored-progress",
                    chapterId = "networking",
                    completed = true,
                    attempts = 4,
                    correct = 3,
                    wrong = 1,
                    dueAt = 1_810_000_000_000L
                )
            ),
            notes = listOf(
                NoteEntity(id = 101, itemUid = "item-101", chapterId = "networking",
                    title = "یادداشت بازیابی‌شده", body = "متن کامل یادداشت", updatedAt = 1_810_000_000_100L)
            ),
            bookmarks = listOf(
                BookmarkEntity(itemUid = "restored-bookmark", chapterId = "networking", createdAt = 1_810_000_000_200L)
            ),
            tasks = listOf(
                StudyTaskEntity(id = 102, title = "کار بازیابی‌شده", details = "جزئیات کار",
                    taskType = "task", dueAt = 1_810_000_000_300L, completed = false,
                    createdAt = 1_810_000_000_300L)
            ),
            mindDump = listOf(
                MindDumpEntity(id = 103, content = "ورودی بازیابی‌شده", category = "idea",
                    status = "inbox", createdAt = 1_810_000_000_400L, updatedAt = 1_810_000_000_500L)
            ),
            journalEntries = listOf(
                JournalEntryEntity(id = 104, title = "روزنگار بازیابی‌شده", body = "متن روزنگار",
                    mood = "calm", tags = "آموزش,شبکه",
                    createdAt = 1_810_000_000_600L, updatedAt = 1_810_000_000_700L)
            ),
            laterTopics = listOf(
                LaterTopicEntity(id = 105, title = "موضوع بازیابی‌شده", details = "جزئیات موضوع",
                    priority = 1, revisitAt = 1_820_000_000_000L, status = "parked",
                    createdAt = 1_810_000_000_800L, updatedAt = 1_810_000_000_900L)
            ),
            labStepProgress = listOf(
                LabStepProgressEntity(itemUid = "restored-lab", stepIndex = 3,
                    completed = true, updatedAt = 1_810_000_001_000L)
            ),
            learningSessions = listOf(
                LearningSessionEntity(id = 106, chapterId = "networking",
                    topicTitle = "جلسه بازیابی‌شده", source = "learning_engine",
                    startedAt = 1_810_000_001_100L, endedAt = 1_810_000_002_100L,
                    durationSeconds = 1_000)
            )
        )
        val document = UserDataBackupDocument(
            schemaVersion = UserDataBackupCodec.CURRENT_SCHEMA_VERSION,
            exportedAt = 1_810_000_003_000L,
            appVersion = "transaction-test",
            payload = restoredPayload
        )

        UserDataBackupManager.restore(context, database, document)

        val progress = database.progressDao().getAll()
        assertEquals(1, progress.size)
        assertEquals("restored-progress", progress.single().itemUid)
        assertEquals(4, progress.single().attempts)
        assertEquals(3, progress.single().correct)
        assertEquals(1, progress.single().wrong)
        assertEquals(1_810_000_000_000L, progress.single().dueAt)

        val notes = database.noteDao().getAll()
        assertEquals(1, notes.size)
        assertEquals(101L, notes.single().id)
        assertEquals("یادداشت بازیابی‌شده", notes.single().title)
        assertEquals("متن کامل یادداشت", notes.single().body)

        val bookmarks = database.bookmarkDao().getAll()
        assertEquals(1, bookmarks.size)
        assertEquals("restored-bookmark", bookmarks.single().itemUid)

        val tasks = database.studyTaskDao().getAll()
        assertEquals(1, tasks.size)
        assertEquals(102L, tasks.single().id)
        assertEquals("کار بازیابی‌شده", tasks.single().title)
        assertEquals("جزئیات کار", tasks.single().details)
        assertEquals(1_810_000_000_300L, tasks.single().dueAt)

        val mindDump = database.mindDumpDao().getAll()
        assertEquals(1, mindDump.size)
        assertEquals(103L, mindDump.single().id)
        assertEquals("ورودی بازیابی‌شده", mindDump.single().content)
        assertEquals("idea", mindDump.single().category)

        val journal = database.journalEntryDao().getAll()
        assertEquals(1, journal.size)
        assertEquals(104L, journal.single().id)
        assertEquals("روزنگار بازیابی‌شده", journal.single().title)
        assertEquals("متن روزنگار", journal.single().body)
        assertEquals("calm", journal.single().mood)
        assertEquals("آموزش,شبکه", journal.single().tags)

        val later = database.laterTopicDao().getAll()
        assertEquals(1, later.size)
        assertEquals(105L, later.single().id)
        assertEquals("موضوع بازیابی‌شده", later.single().title)
        assertEquals(1, later.single().priority)
        assertEquals("parked", later.single().status)
        assertEquals(1_820_000_000_000L, later.single().revisitAt)

        val lab = database.labStepProgressDao().getAll()
        assertEquals(1, lab.size)
        assertEquals("restored-lab", lab.single().itemUid)
        assertEquals(3, lab.single().stepIndex)
        assertTrue(lab.single().completed)

        val sessions = database.learningSessionDao().getAll()
        assertEquals(1, sessions.size)
        assertEquals(106L, sessions.single().id)
        assertEquals("جلسه بازیابی‌شده", sessions.single().topicTitle)
        assertEquals(1_810_000_001_100L, sessions.single().startedAt)
        assertEquals(1_810_000_002_100L, sessions.single().endedAt)
        assertEquals(1_000L, sessions.single().durationSeconds)

        val safetyFiles = safetyDirectory.listFiles()
            ?.filter { it.isFile && it.extension == "json" }
            .orEmpty()
        assertEquals(1, safetyFiles.size)
        val safetyDocument = UserDataBackupCodec.decode(safetyFiles.single().readText(Charsets.UTF_8))
        assertEquals("stale-progress", safetyDocument.payload.progress.single().itemUid)
        assertEquals("یادداشت قدیمی", safetyDocument.payload.notes.single().title)
        assertEquals("stale-bookmark", safetyDocument.payload.bookmarks.single().itemUid)
        assertEquals("کار قدیمی", safetyDocument.payload.tasks.single().title)
        assertEquals("ورودی قدیمی", safetyDocument.payload.mindDump.single().content)
        assertEquals("روزنگار قدیمی", safetyDocument.payload.journalEntries.single().title)
        assertEquals("موضوع قدیمی", safetyDocument.payload.laterTopics.single().title)
        assertEquals("stale-lab", safetyDocument.payload.labStepProgress.single().itemUid)
        assertEquals("جلسه قدیمی", safetyDocument.payload.learningSessions.single().topicTitle)
    }
    @Test
    fun pagedJsonRestoresEveryCollectionAndKeepsFavoritesLocal() = runBlocking {
        val notes = (1L..31L).map { NoteEntity(id=it,title="عنوان $it",body="<tag> & ی/ک\nشماره $it \" نقل قول") }
        val payload = UserDataBackupPayload(
            progress = listOf(ProgressEntity("uid","chapter",completed=true, attempts=8, lastOpenedAt=100)),
            notes = notes,
            bookmarks = listOf(BookmarkEntity("uid","chapter")),
            tasks = listOf(StudyTaskEntity(2,"کار")),
            mindDump = listOf(MindDumpEntity(3,"صندوق")),
            journalEntries = listOf(JournalEntryEntity(4,body="یادداشت روزانه")),
            laterTopics = listOf(LaterTopicEntity(5,"موضوع")),
            labStepProgress = listOf(LabStepProgressEntity("lab",-1,true)),
            learningSessions = listOf(LearningSessionEntity(6,topicTitle="جلسه")),
            labQuestionResponses = listOf(LabQuestionResponseEntity("lab",0,"پاسخ")),
            learningProfile = listOf(LearningProfileEntity(answersCsv = List(20) { "4" }.joinToString(","))),
            learningSessionFeedback = listOf(LearningSessionFeedbackEntity(6,3,4,5)),
            learningStageProgress = listOf(LearningStageProgressEntity("chapter",LearningStagePolicy.stages.first().id,LearningStagePolicy.stages.first().order)),
            mindMapNodes = listOf(MindMapNodeEntity(7,"اول"),MindMapNodeEntity(8,"دوم")),
            mindMapEdges = listOf(MindMapEdgeEntity(9,7,8))
        )
        val prefs = context.getSharedPreferences("mindunlock_preferences",0)
        prefs.edit().putStringSet(QuickReference.FAVORITES_KEY,setOf("test-card")).commit()
        try {
            val doc = UserDataBackupCodec.decode(UserDataBackupCodec.encode(payload,1_820_000_000_000L,"test"))
            UserDataBackupManager.restore(context,database,doc)
            val snapshot = UserDataBackupManager.export(context,database)
            assertTrue(!snapshot.contains("test-card"))
            assertEquals(payload,UserDataBackupCodec.decode(snapshot).payload)
            assertEquals(setOf("test-card"),prefs.getStringSet(QuickReference.FAVORITES_KEY,null))
            database.noteDao().upsert(NoteEntity(1,title="جدید",body="حفظ شود"))
            UserDataBackupManager.restore(context,database,UserDataBackupCodec.decode(snapshot))
            assertEquals(notes,database.noteDao().getAll().sortedBy { it.id })
            assertTrue(safetyDirectory.listFiles()!!.any { file ->
                UserDataBackupCodec.decode(file.readText()).payload.notes.any { it.body=="حفظ شود" }
            })
        } finally { prefs.edit().remove(QuickReference.FAVORITES_KEY).commit() }
    }

    @Test
    fun emptyBackupAndUnavailableSafetyTargetNeverReplacePersonalData() = runBlocking {
        database.noteDao().upsert(NoteEntity(1,title="قبل",body="اصل"))
        val doc = UserDataBackupDocument(3,1234567,"test",UserDataBackupPayload())
        assertTrue(runCatching { UserDataBackupManager.restore(context,database,doc) }.isFailure)
        safetyDirectory.writeText("blocked")
        val incoming = doc.copy(payload=UserDataBackupPayload(notes=listOf(NoteEntity(2,title="بعد",body="تغییر"))))
        assertTrue(runCatching { UserDataBackupManager.restore(context,database,incoming) }.isFailure)
        assertEquals("اصل",database.noteDao().getAll().single().body)
    }

    @Test
    fun droppedInsertWithoutSqlErrorRollsBackOnCountMismatch() = runBlocking {
        database.noteDao().upsert(NoteEntity(1,title="قبلی",body="قبل"))
        database.openHelper.writableDatabase.execSQL("""
            CREATE TRIGGER skip_note BEFORE INSERT ON notes WHEN NEW.id=3
            BEGIN SELECT RAISE(IGNORE); END
        """.trimIndent())
        val doc = UserDataBackupDocument(3,1234567,"test",UserDataBackupPayload(
            notes=listOf(NoteEntity(2,title="n",body="2"),NoteEntity(3,title="m",body="3"))))
        assertTrue(runCatching { UserDataBackupManager.restore(context,database,doc) }.isFailure)
        assertEquals("قبل",database.noteDao().getAll().single().body)
    }
}
