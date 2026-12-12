package com.mindunlock.app.data.local

import androidx.room.Dao
import androidx.room.Query

/** Read only inside a single Room snapshot. Stable primary-key order prevents page drift. */
@Dao
interface BackupPagesDao {
    @Query("SELECT * FROM progress ORDER BY itemUid LIMIT 10 OFFSET :offset")
    suspend fun progress(offset: Int): List<ProgressEntity>

    @Query("SELECT * FROM notes ORDER BY id LIMIT 10 OFFSET :offset")
    suspend fun notes(offset: Int): List<NoteEntity>

    @Query("SELECT * FROM bookmarks ORDER BY itemUid LIMIT 10 OFFSET :offset")
    suspend fun bookmarks(offset: Int): List<BookmarkEntity>

    @Query("SELECT * FROM study_tasks ORDER BY id LIMIT 10 OFFSET :offset")
    suspend fun tasks(offset: Int): List<StudyTaskEntity>

    @Query("SELECT * FROM mind_dump ORDER BY id LIMIT 10 OFFSET :offset")
    suspend fun mindDump(offset: Int): List<MindDumpEntity>

    @Query("SELECT * FROM journal_entries ORDER BY id LIMIT 10 OFFSET :offset")
    suspend fun journalEntries(offset: Int): List<JournalEntryEntity>

    @Query("SELECT * FROM later_topics ORDER BY id LIMIT 10 OFFSET :offset")
    suspend fun laterTopics(offset: Int): List<LaterTopicEntity>

    @Query("SELECT * FROM lab_step_progress ORDER BY itemUid,stepIndex LIMIT 10 OFFSET :offset")
    suspend fun labStepProgress(offset: Int): List<LabStepProgressEntity>

    @Query("SELECT * FROM learning_sessions ORDER BY id LIMIT 10 OFFSET :offset")
    suspend fun learningSessions(offset: Int): List<LearningSessionEntity>

    @Query("SELECT * FROM lab_question_responses ORDER BY itemUid,questionIndex LIMIT 10 OFFSET :offset")
    suspend fun labQuestionResponses(offset: Int): List<LabQuestionResponseEntity>

    @Query("SELECT * FROM learning_profile ORDER BY id LIMIT 10 OFFSET :offset")
    suspend fun learningProfile(offset: Int): List<LearningProfileEntity>

    @Query("SELECT * FROM learning_session_feedback ORDER BY sessionId LIMIT 10 OFFSET :offset")
    suspend fun learningSessionFeedback(offset: Int): List<LearningSessionFeedbackEntity>

    @Query("SELECT * FROM learning_stage_progress ORDER BY chapterId,stageId LIMIT 10 OFFSET :offset")
    suspend fun learningStageProgress(offset: Int): List<LearningStageProgressEntity>

    @Query("SELECT * FROM mind_map_nodes ORDER BY id LIMIT 10 OFFSET :offset")
    suspend fun mindMapNodes(offset: Int): List<MindMapNodeEntity>

    @Query("SELECT * FROM mind_map_edges ORDER BY id LIMIT 10 OFFSET :offset")
    suspend fun mindMapEdges(offset: Int): List<MindMapEdgeEntity>

    @Query("""SELECT
        (SELECT count(*) FROM progress) +
        (SELECT count(*) FROM notes) +
        (SELECT count(*) FROM bookmarks) +
        (SELECT count(*) FROM study_tasks) +
        (SELECT count(*) FROM mind_dump) +
        (SELECT count(*) FROM journal_entries) +
        (SELECT count(*) FROM later_topics) +
        (SELECT count(*) FROM lab_step_progress) +
        (SELECT count(*) FROM learning_sessions) +
        (SELECT count(*) FROM lab_question_responses) +
        (SELECT count(*) FROM learning_profile) +
        (SELECT count(*) FROM learning_session_feedback) +
        (SELECT count(*) FROM learning_stage_progress) +
        (SELECT count(*) FROM mind_map_nodes) +
        (SELECT count(*) FROM mind_map_edges)
    """)
    suspend fun recordCount(): Long
}
