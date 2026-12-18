package com.mindunlock.app.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Room
import androidx.room.Update
import androidx.room.Transaction
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface MindMapDao {
    @Query("DELETE FROM mind_map_edges") suspend fun deleteAllEdges()
    @Query("DELETE FROM mind_map_nodes") suspend fun deleteAllNodes()
    @Query("SELECT * FROM mind_map_nodes") suspend fun getAllNodes(): List<MindMapNodeEntity>
    @Query("SELECT * FROM mind_map_edges") suspend fun getAllEdges(): List<MindMapEdgeEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertNode(node: MindMapNodeEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertLinkedNode(node: MindMapNodeEntity): Long
    @Query("SELECT * FROM mind_map_nodes WHERE sourceType = :sourceType AND sourceId = :sourceId LIMIT 1")
    suspend fun findBySource(sourceType: String, sourceId: Long): MindMapNodeEntity?
    @Update suspend fun updateNode(node: MindMapNodeEntity)
    @Transaction
    suspend fun createLinkedNode(node: MindMapNodeEntity): Long {
        val type = node.sourceType?.takeIf { it in setOf("mind_dump", "note", "task", "later_topic", "journal") } ?: return -1L
        val source = node.sourceId?.takeIf { it > 0 } ?: return -1L
        if (findBySource(type, source) != null) return -1L
        return insertLinkedNode(node.copy(sourceType = type, sourceId = source))
    }
    @Query("DELETE FROM mind_map_nodes WHERE id = :id") suspend fun deleteNode(id: Long)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertEdge(edge: MindMapEdgeEntity): Long
    @Query("DELETE FROM mind_map_edges WHERE id = :id") suspend fun deleteEdge(id: Long)
    @Query("SELECT EXISTS(SELECT 1 FROM mind_map_nodes WHERE id = :id)") suspend fun nodeExists(id: Long): Boolean
    @Transaction
    suspend fun connect(sourceId: Long, targetId: Long, relationType: String): Boolean {
        if (sourceId <= 0 || targetId <= 0 || sourceId == targetId) return false
        if (!nodeExists(sourceId) || !nodeExists(targetId)) return false
        return insertEdge(MindMapEdgeEntity(sourceNodeId = sourceId, targetNodeId = targetId, relationType = relationType.trim().take(80).ifBlank { "مرتبط با" })) != -1L
    }
}

@Dao
interface LearningProfileDao {
    @Query("SELECT * FROM learning_profile WHERE id = 1 LIMIT 1") suspend fun get(): LearningProfileEntity?
    @Query("SELECT * FROM learning_profile WHERE id = 1 LIMIT 1") fun observe(): Flow<LearningProfileEntity?>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(profile: LearningProfileEntity)
    @Query("DELETE FROM learning_profile") suspend fun deleteAll()
}

@Dao
interface ProgressDao {
    @Query("SELECT * FROM progress WHERE completed=1 AND itemUid IN (:ids) LIMIT 30")
    fun observeReadPage(ids: List<String>): Flow<List<ProgressEntity>>

    @Transaction
    suspend fun markRead(uid: String, chapterId: String, now: Long) {
        createIfAbsent(ProgressEntity(uid, chapterId))
        complete(uid, chapterId, now)
    }

    @Query("UPDATE progress SET completed=1, completedAt=:now, updatedAt=:now WHERE itemUid=:uid AND chapterId=:chapterId")
    suspend fun complete(uid: String, chapterId: String, now: Long)


    @Transaction
    suspend fun recordAnswer(uid: String, chapterId: String, quality: Int, result: String, now: Long): Boolean {
        require(quality in 0..5)
        val old = get(uid) ?: ProgressEntity(uid, chapterId)
        if (old.chapterId != chapterId) return false
        val next = com.mindunlock.app.ReviewScheduler.schedule(quality, old.intervalDays, now)
        upsert(old.copy(
            attempts = old.attempts + 1,
            correct = old.correct + if (quality >= 3) 1 else 0,
            wrong = old.wrong + if (quality < 3) 1 else 0,
            quality = quality, intervalDays = next.intervalDays, dueAt = next.dueAt,
            lastResult = result, updatedAt = now
        ))
        return true
    }

    @Query("SELECT * FROM progress WHERE itemUid=:uid AND chapterId=:chapterId LIMIT 1")
    fun observeItem(uid: String, chapterId: String): Flow<ProgressEntity?>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun createIfAbsent(progress: ProgressEntity): Long

    @Query("UPDATE progress SET lastOpenedAt=:openedAt WHERE itemUid=:uid AND chapterId=:chapterId")
    suspend fun updateOpened(uid: String, chapterId: String, openedAt: Long)

    @Transaction
    suspend fun markOpened(uid: String, chapterId: String, openedAt: Long) {
        if (createIfAbsent(ProgressEntity(uid, chapterId, lastOpenedAt=openedAt)) == -1L)
            updateOpened(uid, chapterId, openedAt)
    }

    @Query("SELECT * FROM progress ORDER BY updatedAt DESC") fun observeAll(): Flow<List<ProgressEntity>>
    @Query("SELECT * FROM progress") suspend fun getAll(): List<ProgressEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<ProgressEntity>)
    @Query("DELETE FROM progress") suspend fun deleteAll()
    @Query("SELECT * FROM progress WHERE itemUid = :uid LIMIT 1") suspend fun get(uid: String): ProgressEntity?
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(progress: ProgressEntity)
}

@Dao
interface LearningStageProgressDao {
    @Query("SELECT * FROM learning_stage_progress WHERE chapterId = :chapterId AND stageId IN ('why','overview','concepts','explanation','scenario','practice','recap','personal','knowledge') ORDER BY stageIndex ASC LIMIT 9")
    fun observeByChapter(chapterId: String): Flow<List<LearningStageProgressEntity>>
    @Query("SELECT * FROM learning_stage_progress")
    suspend fun getAll(): List<LearningStageProgressEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(progress: LearningStageProgressEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<LearningStageProgressEntity>)
    @Query("DELETE FROM learning_stage_progress WHERE chapterId = :chapterId AND stageId = :stageId")
    suspend fun delete(chapterId: String, stageId: String)
    @Query("DELETE FROM learning_stage_progress WHERE chapterId = :chapterId AND stageIndex >= :stageIndex")
    suspend fun deleteFromIndex(chapterId: String, stageIndex: Int)
    @Query("DELETE FROM learning_stage_progress")
    suspend fun deleteAll()
}

@Dao
interface LearningSessionFeedbackDao {
    @Query("SELECT * FROM learning_session_feedback ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<LearningSessionFeedbackEntity>>
    @Query("SELECT * FROM learning_session_feedback WHERE sessionId = :sessionId LIMIT 1")
    suspend fun get(sessionId: Long): LearningSessionFeedbackEntity?
    @Query("SELECT * FROM learning_session_feedback")
    suspend fun getAll(): List<LearningSessionFeedbackEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(feedback: LearningSessionFeedbackEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(items: List<LearningSessionFeedbackEntity>)
    @Query("DELETE FROM learning_session_feedback WHERE sessionId = :sessionId")
    suspend fun delete(sessionId: Long)
    @Query("DELETE FROM learning_session_feedback")
    suspend fun deleteAll()
}

@Dao
interface LearningSessionDao {
    @Query("SELECT * FROM learning_sessions ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<LearningSessionEntity>>
    @Query("SELECT * FROM learning_sessions") suspend fun getAll(): List<LearningSessionEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<LearningSessionEntity>)
    @Query("DELETE FROM learning_sessions") suspend fun deleteAll()

    @Query("SELECT * FROM learning_sessions WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    fun observeActive(): Flow<LearningSessionEntity?>

    @Query("SELECT * FROM learning_sessions WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    suspend fun getActive(): LearningSessionEntity?

    @Insert
    suspend fun insert(session: LearningSessionEntity): Long

    @Transaction
    suspend fun startIfNone(session: LearningSessionEntity): Long? {
        if (getActive() != null) return null
        return insert(session)
    }

    @Query("UPDATE learning_sessions SET durationSeconds = durationSeconds + CASE WHEN resumedAt IS NOT NULL THEN MAX(0, (:pausedAt - resumedAt) / 1000) ELSE 0 END, pausedAt = :pausedAt, resumedAt = NULL WHERE id = :id AND endedAt IS NULL AND pausedAt IS NULL")
    suspend fun pause(id: Long, pausedAt: Long)

    @Query("UPDATE learning_sessions SET pausedAt = NULL, resumedAt = :resumedAt WHERE id = :id AND endedAt IS NULL AND pausedAt IS NOT NULL")
    suspend fun resume(id: Long, resumedAt: Long)

    @Query("UPDATE learning_sessions SET durationSeconds = durationSeconds + CASE WHEN resumedAt IS NOT NULL THEN MAX(0, (:endedAt - resumedAt) / 1000) ELSE 0 END, endedAt = :endedAt, pausedAt = NULL, resumedAt = NULL WHERE id = :id AND endedAt IS NULL")
    suspend fun finish(id: Long, endedAt: Long)
}

@Dao
interface LabStepProgressDao {
    @Query("SELECT * FROM lab_step_progress WHERE itemUid = :uid ORDER BY stepIndex ASC")
    fun observeByItem(uid: String): Flow<List<LabStepProgressEntity>>
    @Query("SELECT * FROM lab_step_progress") suspend fun getAll(): List<LabStepProgressEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<LabStepProgressEntity>)
    @Query("DELETE FROM lab_step_progress") suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(step: LabStepProgressEntity)

    @Query("DELETE FROM lab_step_progress WHERE itemUid = :uid AND stepIndex = :stepIndex")
    suspend fun delete(uid: String, stepIndex: Int)
}

@Dao
interface LabQuestionResponseDao {
    @Query("SELECT * FROM lab_question_responses WHERE itemUid=:uid AND questionIndex=:index LIMIT 1")
    fun observeLibraryAnswer(uid: String, index: Int): Flow<LabQuestionResponseEntity?>
    @Query("SELECT * FROM lab_question_responses WHERE itemUid = :uid ORDER BY questionIndex ASC") fun observeByItem(uid: String): Flow<List<LabQuestionResponseEntity>>
    @Query("SELECT * FROM lab_question_responses") suspend fun getAll(): List<LabQuestionResponseEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(response: LabQuestionResponseEntity)
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<LabQuestionResponseEntity>)
    @Query("DELETE FROM lab_question_responses WHERE itemUid = :uid AND questionIndex = :questionIndex") suspend fun delete(uid: String, questionIndex: Int)
    @Query("DELETE FROM lab_question_responses") suspend fun deleteAll()
}

data class PersonalHit(val id: Long, val itemUid: String?, val title: String, val preview: String)

@Dao
interface NoteDao {
    @Query("""SELECT id,itemUid,substr(title,1,100) AS title,substr(body,1,220) AS preview
        FROM notes WHERE length(trim(:term)) >= 2 AND
        instr(lower(replace(replace(title || ' ' || body,'ي','ی'),'ك','ک')),
              lower(replace(replace(trim(:term),'ي','ی'),'ك','ک'))) > 0
        ORDER BY updatedAt DESC,id DESC LIMIT 6 OFFSET :skip""")
    fun personalPage(term: String, skip: Int): Flow<List<PersonalHit>>

    @Query("SELECT * FROM notes WHERE itemUid=:uid ORDER BY updatedAt DESC,id DESC LIMIT 100")
    fun observeLibraryNotes(uid: String): Flow<List<NoteEntity>>
    @Query("SELECT * FROM notes ORDER BY updatedAt DESC") fun observeAll(): Flow<List<NoteEntity>>
    @Query("SELECT * FROM notes") suspend fun getAll(): List<NoteEntity>
    @Query("SELECT * FROM notes WHERE id = :id LIMIT 1") suspend fun getById(id: Long): NoteEntity?
    @Query("SELECT * FROM notes WHERE sourceMindDumpId = :sourceId ORDER BY updatedAt DESC, id DESC LIMIT 1") suspend fun findBySourceMindDumpId(sourceId: Long): NoteEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertFromMindDump(note: NoteEntity): Long
    @Query("SELECT id, substr(title, 1, 160) AS title FROM notes WHERE TRIM(title) != '' AND title LIKE '%' || :query || '%' ORDER BY updatedAt DESC LIMIT :limit") suspend fun searchMindMapSources(query: String, limit: Int): List<MindMapSourceItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<NoteEntity>)
    @Query("DELETE FROM notes") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(note: NoteEntity)
    @Query("DELETE FROM notes WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE itemUid GLOB 'library:*' ORDER BY createdAt DESC, itemUid LIMIT 100 OFFSET :offset")
    suspend fun libraryBookmarkPage(offset: Int): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addIfAbsent(bookmark: BookmarkEntity): Long

    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE itemUid=:uid AND chapterId=:chapterId)")
    fun observeMarked(uid: String, chapterId: String): Flow<Boolean>

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC") fun observeAll(): Flow<List<BookmarkEntity>>
    @Query("SELECT * FROM bookmarks") suspend fun getAll(): List<BookmarkEntity>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<BookmarkEntity>)
    @Query("DELETE FROM bookmarks") suspend fun deleteAll()
    @Query("SELECT EXISTS(SELECT 1 FROM bookmarks WHERE itemUid = :uid)") suspend fun exists(uid: String): Boolean
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(bookmark: BookmarkEntity)
    @Query("DELETE FROM bookmarks WHERE itemUid = :uid") suspend fun delete(uid: String)
}

@Dao
interface StudyTaskDao {
    @Query("SELECT * FROM study_tasks ORDER BY completed ASC, COALESCE(dueAt, 9223372036854775807) ASC, createdAt DESC") fun observeAll(): Flow<List<StudyTaskEntity>>
    @Query("SELECT * FROM study_tasks") suspend fun getAll(): List<StudyTaskEntity>
    @Query("SELECT * FROM study_tasks WHERE id = :id LIMIT 1") suspend fun getById(id: Long): StudyTaskEntity?
    @Query("SELECT * FROM study_tasks WHERE sourceMindDumpId = :sourceId ORDER BY createdAt DESC, id DESC LIMIT 1") suspend fun findBySourceMindDumpId(sourceId: Long): StudyTaskEntity?
    @Query("SELECT id, substr(title, 1, 160) AS title FROM study_tasks WHERE TRIM(title) != '' AND title LIKE '%' || :query || '%' ORDER BY createdAt DESC LIMIT :limit") suspend fun searchMindMapSources(query: String, limit: Int): List<MindMapSourceItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<StudyTaskEntity>)
    @Query("DELETE FROM study_tasks") suspend fun deleteAll()
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsert(task: StudyTaskEntity): Long
    @Query("DELETE FROM study_tasks WHERE id = :id") suspend fun delete(id: Long)
}

@Dao
interface MindDumpDao {
    @Query("SELECT * FROM mind_dump ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MindDumpEntity>>
    @Query("SELECT * FROM mind_dump") suspend fun getAll(): List<MindDumpEntity>
    @Query("SELECT id, substr(content, 1, 160) AS title FROM mind_dump WHERE TRIM(content) != '' AND content LIKE '%' || :query || '%' ORDER BY updatedAt DESC LIMIT :limit") suspend fun searchMindMapSources(query: String, limit: Int): List<MindMapSourceItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<MindDumpEntity>)
    @Query("DELETE FROM mind_dump") suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: MindDumpEntity): Long

    @Query("SELECT * FROM mind_dump WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MindDumpEntity?

    @Query("SELECT * FROM mind_dump WHERE linkedTaskId = :taskId ORDER BY updatedAt DESC, id DESC LIMIT 1")
    suspend fun getByLinkedTaskId(taskId: Long): MindDumpEntity?

    @Query("UPDATE mind_dump SET content = :content, status = 'inbox', updatedAt = :updatedAt, linkedTaskId = NULL WHERE id = :id")
    suspend fun restoreToInbox(id: Long, content: String, updatedAt: Long)

    @Query("SELECT * FROM study_tasks WHERE id = :id LIMIT 1")
    suspend fun getLinkedTask(id: Long): StudyTaskEntity?

    @Query("SELECT * FROM study_tasks WHERE sourceMindDumpId = :sourceId ORDER BY createdAt DESC, id DESC LIMIT 1")
    suspend fun getTaskBySourceMindDumpId(sourceId: Long): StudyTaskEntity?

    @Query("SELECT * FROM later_topics WHERE sourceMindDumpId = :sourceId ORDER BY updatedAt DESC, id DESC LIMIT 1")
    suspend fun getLaterTopicBySourceMindDumpId(sourceId: Long): LaterTopicEntity?
    @Query("SELECT * FROM later_topics WHERE id = :topicId LIMIT 1")
    suspend fun getLaterTopicById(topicId: Long): LaterTopicEntity?

    @Query("DELETE FROM later_topics WHERE id = :topicId")
    suspend fun deleteLaterTopic(topicId: Long)

    /**
     * Restores a parked topic to Inbox atomically. A stale/missing source link is repaired
     * by recreating the captured text instead of silently losing the user's content.
     * Returns the restored or newly-created Mind Dump ID, or null for a missing topic.
     */
    @Transaction
    suspend fun returnLaterTopicToInbox(topicId: Long): Long? {
        val topic = getLaterTopicById(topicId) ?: return null
        val source = topic.sourceMindDumpId?.let { getById(it) }
        val now = System.currentTimeMillis()
        val title = topic.title.trim()
        val details = topic.details.trim()
        val content = when {
            title.isBlank() -> details
            details.isBlank() -> title
            details.startsWith(title) -> details
            else -> "$title\n\n$details"
        }
        if (content.isBlank()) return null
        val restoredId = if (source != null) {
            restoreToInbox(source.id, content, now)
            source.id
        } else {
            insert(MindDumpEntity(content = content, category = "learning", createdAt = now, updatedAt = now))
        }
        deleteLaterTopic(topic.id)
        return restoredId
    }

    @Insert
    suspend fun insertLaterTopic(topic: LaterTopicEntity): Long

    @Insert
    suspend fun insertTask(task: StudyTaskEntity): Long

    /**
     * Creates a Later Topic and updates its source in the same Room transaction.
     * Retries reuse the existing linked topic instead of overwriting user edits.
     */
    @Transaction
    suspend fun convertToLaterTopic(entryId: Long, priority: Int = 2): Long? {
        val entry = getById(entryId) ?: return null
        val existing = getLaterTopicBySourceMindDumpId(entryId)
        // Preserve edits and classification on retries; apply the selected priority only
        // when the source is first converted into a Later Topic.
        val topicId = existing?.id ?: insertLaterTopic(
            LaterTopicEntity(
                title = entry.content.lineSequence()
                    .map { it.trim() }
                    .firstOrNull { it.isNotEmpty() }
                    ?.take(120)
                    ?: "موضوع جدید",
                details = entry.content,
                priority = priority.coerceIn(1, 3),
                sourceMindDumpId = entry.id
            )
        )
        updateStatus(entry.id, "later", System.currentTimeMillis(), entry.linkedTaskId)
        return topicId
    }

    /**
     * Idempotently creates the Planner task and persists its source link in one Room transaction.
     * A valid existing link is reused; a stale link is repaired by creating a replacement task.
     * Returns null only when the source Mind Dump entry no longer exists.
     */
    @Transaction
    suspend fun convertToTask(entryId: Long): Long? {
        val entry = getById(entryId) ?: return null
        val linkedTask = entry.linkedTaskId?.let { getLinkedTask(it) }
            ?: getTaskBySourceMindDumpId(entry.id)
        val taskId = linkedTask?.id ?: insertTask(MindDumpTaskMapper.toStudyTask(entry))
        updateStatus(entry.id, "task", System.currentTimeMillis(), taskId)
        return taskId
    }

    @Query("UPDATE mind_dump SET status = :status, updatedAt = :updatedAt, linkedTaskId = :linkedTaskId WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, updatedAt: Long, linkedTaskId: Long?)

    @Query("UPDATE mind_dump SET content = :content, category = :category, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateContentAndCategory(id: Long, content: String, category: String, updatedAt: Long)

    @Query("UPDATE mind_dump SET content = :content, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateContent(id: Long, content: String, updatedAt: Long)

    @Query("DELETE FROM mind_dump WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface JournalEntryDao {
    @Query("SELECT * FROM journal_entries ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<JournalEntryEntity>>
    @Query("SELECT * FROM journal_entries") suspend fun getAll(): List<JournalEntryEntity>
    @Query("SELECT * FROM journal_entries WHERE id = :id LIMIT 1") suspend fun getById(id: Long): JournalEntryEntity?
    @Query("SELECT * FROM journal_entries WHERE sourceMindDumpId = :sourceId ORDER BY updatedAt DESC, id DESC LIMIT 1") suspend fun findBySourceMindDumpId(sourceId: Long): JournalEntryEntity?
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun insertFromMindDump(entry: JournalEntryEntity): Long
    @Query("SELECT id, CASE WHEN TRIM(title) = '' THEN substr(body, 1, 160) ELSE substr(title, 1, 160) END AS title FROM journal_entries WHERE (title LIKE '%' || :query || '%' OR body LIKE '%' || :query || '%') AND (TRIM(title) != '' OR TRIM(body) != '') ORDER BY updatedAt DESC LIMIT :limit") suspend fun searchMindMapSources(query: String, limit: Int): List<MindMapSourceItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<JournalEntryEntity>)
    @Query("DELETE FROM journal_entries") suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: JournalEntryEntity): Long

    @androidx.room.Update
    suspend fun update(entry: JournalEntryEntity)

    @Query("DELETE FROM journal_entries WHERE id = :id")
    suspend fun delete(id: Long)
}


@Dao
interface LaterTopicDao {
    @Query("SELECT * FROM later_topics ORDER BY CASE status WHEN 'active' THEN 0 WHEN 'parked' THEN 1 ELSE 2 END, priority ASC, COALESCE(revisitAt, 9223372036854775807) ASC, updatedAt DESC")
    fun observeAll(): Flow<List<LaterTopicEntity>>
    @Query("SELECT * FROM later_topics") suspend fun getAll(): List<LaterTopicEntity>
    @Query("SELECT id, substr(title, 1, 160) AS title FROM later_topics WHERE TRIM(title) != '' AND title LIKE '%' || :query || '%' ORDER BY updatedAt DESC LIMIT :limit") suspend fun searchMindMapSources(query: String, limit: Int): List<MindMapSourceItem>
    @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun upsertAll(items: List<LaterTopicEntity>)
    @Query("DELETE FROM later_topics") suspend fun deleteAll()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(topic: LaterTopicEntity): Long

    @Query("UPDATE later_topics SET status = :status, updatedAt = :updatedAt WHERE id = :id")
    suspend fun updateStatus(id: Long, status: String, updatedAt: Long)

    @Update
    suspend fun update(topic: LaterTopicEntity)

    @Query("DELETE FROM later_topics WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(entities = [ProgressEntity::class, NoteEntity::class, BookmarkEntity::class, StudyTaskEntity::class, MindDumpEntity::class, JournalEntryEntity::class, LaterTopicEntity::class, LabStepProgressEntity::class, LearningSessionEntity::class, LabQuestionResponseEntity::class, LearningProfileEntity::class, LearningSessionFeedbackEntity::class, LearningStageProgressEntity::class, MindMapNodeEntity::class, MindMapEdgeEntity::class], version = 15, exportSchema = false)
abstract class UserDatabase : RoomDatabase() {
    abstract fun backupPages(): BackupPagesDao
    abstract fun labPages(): LabPagesDao
    abstract fun personalPages(): PersonalPagesDao
    abstract fun dashboardDao(): DashboardDao
    abstract fun progressDao(): ProgressDao
    abstract fun noteDao(): NoteDao
    abstract fun bookmarkDao(): BookmarkDao
    abstract fun studyTaskDao(): StudyTaskDao
    abstract fun mindDumpDao(): MindDumpDao
    abstract fun journalEntryDao(): JournalEntryDao
    abstract fun laterTopicDao(): LaterTopicDao
    abstract fun labStepProgressDao(): LabStepProgressDao
    abstract fun labQuestionResponseDao(): LabQuestionResponseDao
    abstract fun learningSessionDao(): LearningSessionDao
    abstract fun learningProfileDao(): LearningProfileDao
    abstract fun learningSessionFeedbackDao(): LearningSessionFeedbackDao
    abstract fun learningStageProgressDao(): LearningStageProgressDao
    abstract fun mindMapDao(): MindMapDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS mind_dump (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, content TEXT NOT NULL, category TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, linkedTaskId INTEGER)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mind_dump_createdAt ON mind_dump(createdAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mind_dump_status ON mind_dump(status)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS journal_entries (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, body TEXT NOT NULL, mood TEXT, tags TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_journal_entries_createdAt ON journal_entries(createdAt)")
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS later_topics (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, details TEXT NOT NULL, priority INTEGER NOT NULL, revisitAt INTEGER, status TEXT NOT NULL, sourceMindDumpId INTEGER, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_later_topics_status ON later_topics(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_later_topics_revisitAt ON later_topics(revisitAt)")
            }
        }
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS lab_step_progress (itemUid TEXT NOT NULL, stepIndex INTEGER NOT NULL, completed INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(itemUid, stepIndex))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_lab_step_progress_itemUid ON lab_step_progress(itemUid)")
            }
        }
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS learning_sessions (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, chapterId TEXT, topicTitle TEXT NOT NULL, source TEXT NOT NULL, startedAt INTEGER NOT NULL, endedAt INTEGER, durationSeconds INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_learning_sessions_startedAt ON learning_sessions(startedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_learning_sessions_endedAt ON learning_sessions(endedAt)")
            }
        }
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE progress ADD COLUMN lastOpenedAt INTEGER")
            }
        }
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS lab_question_responses (itemUid TEXT NOT NULL, questionIndex INTEGER NOT NULL, answer TEXT NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(itemUid, questionIndex))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_lab_question_responses_itemUid ON lab_question_responses(itemUid)")
            }
        }
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS learning_profile (id INTEGER NOT NULL PRIMARY KEY, answersCsv TEXT NOT NULL, sessionMinutes INTEGER NOT NULL, maxTopics INTEGER NOT NULL, guidedMode TEXT NOT NULL, completed INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
            }
        }
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS learning_session_feedback (sessionId INTEGER NOT NULL PRIMARY KEY, comprehension INTEGER NOT NULL, perceivedDifficulty INTEGER NOT NULL, focus INTEGER NOT NULL, energyBefore INTEGER, energyAfter INTEGER, note TEXT, updatedAt INTEGER NOT NULL)")
            }
        }
        val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS learning_stage_progress (chapterId TEXT NOT NULL, stageId TEXT NOT NULL, stageIndex INTEGER NOT NULL, completed INTEGER NOT NULL, completedAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL, PRIMARY KEY(chapterId, stageId))")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_learning_stage_progress_chapterId ON learning_stage_progress(chapterId)")
            }
        }
        val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE learning_sessions ADD COLUMN pausedAt INTEGER")
                db.execSQL("ALTER TABLE learning_sessions ADD COLUMN resumedAt INTEGER")
                db.execSQL("UPDATE learning_sessions SET resumedAt = startedAt WHERE endedAt IS NULL")
            }
        }
        val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS mind_map_nodes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, description TEXT NOT NULL, nodeType TEXT NOT NULL, createdAt INTEGER NOT NULL, updatedAt INTEGER NOT NULL)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mind_map_nodes_updatedAt ON mind_map_nodes(updatedAt)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mind_map_nodes_nodeType ON mind_map_nodes(nodeType)")
                db.execSQL("CREATE TABLE IF NOT EXISTS mind_map_edges (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, sourceNodeId INTEGER NOT NULL, targetNodeId INTEGER NOT NULL, relationType TEXT NOT NULL, createdAt INTEGER NOT NULL, FOREIGN KEY(sourceNodeId) REFERENCES mind_map_nodes(id) ON UPDATE NO ACTION ON DELETE CASCADE, FOREIGN KEY(targetNodeId) REFERENCES mind_map_nodes(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mind_map_edges_sourceNodeId ON mind_map_edges(sourceNodeId)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_mind_map_edges_targetNodeId ON mind_map_edges(targetNodeId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_mind_map_edges_sourceNodeId_targetNodeId ON mind_map_edges(sourceNodeId, targetNodeId)")
            }
        }
        val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE mind_map_nodes ADD COLUMN sourceType TEXT")
                db.execSQL("ALTER TABLE mind_map_nodes ADD COLUMN sourceId INTEGER")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_mind_map_nodes_sourceType_sourceId ON mind_map_nodes(sourceType, sourceId)")
            }
        }
        val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN sourceMindDumpId INTEGER")
                db.execSQL("ALTER TABLE study_tasks ADD COLUMN sourceMindDumpId INTEGER")
                db.execSQL("ALTER TABLE journal_entries ADD COLUMN sourceMindDumpId INTEGER")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_notes_sourceMindDumpId ON notes(sourceMindDumpId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_study_tasks_sourceMindDumpId ON study_tasks(sourceMindDumpId)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_journal_entries_sourceMindDumpId ON journal_entries(sourceMindDumpId)")
                db.execSQL("UPDATE study_tasks SET sourceMindDumpId = (SELECT id FROM mind_dump WHERE mind_dump.linkedTaskId = study_tasks.id ORDER BY updatedAt DESC, id DESC LIMIT 1) WHERE EXISTS (SELECT 1 FROM mind_dump WHERE mind_dump.linkedTaskId = study_tasks.id)")
            }
        }
        @Volatile private var instance: UserDatabase? = null
        fun getInstance(context: Context): UserDatabase = instance ?: synchronized(this) {
            instance ?: open(context, "mindunlock-user.db").also { instance = it }
        }

        internal fun open(context: Context, name: String): UserDatabase =
            Room.databaseBuilder(context.applicationContext, UserDatabase::class.java, name)
                .addMigrations(
                    MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6,
                    MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11,
                    MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14, MIGRATION_14_15
                ).build()
    }
}
