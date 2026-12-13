package com.mindunlock.app.data.local

import androidx.room.Dao
import androidx.room.Query

/** Read only inside a single Room snapshot. Stable primary-key order prevents page drift. */
@Dao
interface BackupPagesDao {
    @Query("SELECT * FROM progress WHERE itemUid>=:k AND (:first OR itemUid>:k) ORDER BY itemUid LIMIT 10")
    suspend fun progress(k: String, first: Boolean): List<ProgressEntity>

    @Query("SELECT * FROM notes WHERE id>=:k AND (:first OR id>:k) ORDER BY id LIMIT 10")
    suspend fun notes(k: Long, first: Boolean): List<NoteEntity>

    @Query("SELECT * FROM bookmarks WHERE itemUid>=:k AND (:first OR itemUid>:k) ORDER BY itemUid LIMIT 10")
    suspend fun bookmarks(k: String, first: Boolean): List<BookmarkEntity>

    @Query("SELECT * FROM study_tasks WHERE id>=:k AND (:first OR id>:k) ORDER BY id LIMIT 10")
    suspend fun tasks(k: Long, first: Boolean): List<StudyTaskEntity>

    @Query("SELECT * FROM mind_dump WHERE id>=:k AND (:first OR id>:k) ORDER BY id LIMIT 10")
    suspend fun mindDump(k: Long, first: Boolean): List<MindDumpEntity>

    @Query("SELECT * FROM journal_entries WHERE id>=:k AND (:first OR id>:k) ORDER BY id LIMIT 10")
    suspend fun journalEntries(k: Long, first: Boolean): List<JournalEntryEntity>

    @Query("SELECT * FROM later_topics WHERE id>=:k AND (:first OR id>:k) ORDER BY id LIMIT 10")
    suspend fun laterTopics(k: Long, first: Boolean): List<LaterTopicEntity>

    @Query("SELECT * FROM lab_step_progress WHERE itemUid>=:k AND (:first OR itemUid>:k OR stepIndex>:subKey) ORDER BY itemUid,stepIndex LIMIT 10")
    suspend fun labStepProgress(k: String, subKey: Int, first: Boolean): List<LabStepProgressEntity>

    @Query("SELECT * FROM learning_sessions WHERE id>=:k AND (:first OR id>:k) ORDER BY id LIMIT 10")
    suspend fun learningSessions(k: Long, first: Boolean): List<LearningSessionEntity>

    @Query("SELECT * FROM lab_question_responses WHERE itemUid>=:k AND (:first OR itemUid>:k OR questionIndex>:subKey) ORDER BY itemUid,questionIndex LIMIT 10")
    suspend fun labQuestionResponses(k: String, subKey: Int, first: Boolean): List<LabQuestionResponseEntity>

    @Query("SELECT * FROM learning_profile WHERE id>=:k AND (:first OR id>:k) ORDER BY id LIMIT 10")
    suspend fun learningProfile(k: Int, first: Boolean): List<LearningProfileEntity>

    @Query("SELECT * FROM learning_session_feedback WHERE sessionId>=:k AND (:first OR sessionId>:k) ORDER BY sessionId LIMIT 10")
    suspend fun learningSessionFeedback(k: Long, first: Boolean): List<LearningSessionFeedbackEntity>

    @Query("SELECT * FROM learning_stage_progress WHERE chapterId>=:k AND (:first OR chapterId>:k OR stageId>:subKey) ORDER BY chapterId,stageId LIMIT 10")
    suspend fun learningStageProgress(k: String, subKey: String, first: Boolean): List<LearningStageProgressEntity>

    @Query("SELECT * FROM mind_map_nodes WHERE id>=:k AND (:first OR id>:k) ORDER BY id LIMIT 10")
    suspend fun mindMapNodes(k: Long, first: Boolean): List<MindMapNodeEntity>

    @Query("SELECT * FROM mind_map_edges WHERE id>=:k AND (:first OR id>:k) ORDER BY id LIMIT 10")
    suspend fun mindMapEdges(k: Long, first: Boolean): List<MindMapEdgeEntity>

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
