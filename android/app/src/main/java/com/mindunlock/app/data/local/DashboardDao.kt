package com.mindunlock.app.data.local

import androidx.room.Dao
import androidx.room.Query

data class PersonalCounts(val inbox: Int, val essential: Int, val today: Int, val overdue: Int)
data class TaskPreview(val title: String, val dueAt: Long)
data class TopicPreview(val title: String, val details: String)
data class SessionPreview(val id: Long, val chapterId: String?, val topicTitle: String,
                          val startedAt: Long, val endedAt: Long?, val durationSeconds: Long)

@Dao
interface DashboardDao {
    @Query("""
        SELECT (SELECT count(*) FROM mind_dump WHERE status='inbox') AS inbox,
           (SELECT count(*) FROM later_topics WHERE priority=1 AND status!='done') AS essential,
           (SELECT count(*) FROM study_tasks WHERE completed=0 AND dueAt>=:start AND dueAt<:end) AS today,
           (SELECT count(*) FROM study_tasks WHERE completed=0 AND dueAt<:start) AS overdue
    """)
    suspend fun counts(start: Long, end: Long): PersonalCounts

    @Query("""
        SELECT substr(title,1,160) AS title, dueAt FROM study_tasks
        WHERE completed=0 AND dueAt>=:start AND dueAt<:end
        ORDER BY dueAt, createdAt DESC, id DESC LIMIT 3
    """)
    suspend fun tasks(start: Long, end: Long): List<TaskPreview>

    @Query("""
        SELECT substr(title,1,160) AS title, substr(details,1,320) AS details
        FROM later_topics WHERE status='active'
        ORDER BY priority, revisitAt IS NULL, revisitAt, updatedAt DESC, id DESC LIMIT 1
    """)
    suspend fun activeTopic(): TopicPreview?

    @Query("""
        SELECT id, chapterId, substr(topicTitle,1,200) AS topicTitle, startedAt, endedAt, durationSeconds
        FROM learning_sessions WHERE startedAt<=:now ORDER BY startedAt DESC, id DESC LIMIT 1
    """)
    suspend fun latest(now: Long): SessionPreview?

    @Query("""
        SELECT id, chapterId, substr(topicTitle,1,200) AS topicTitle, startedAt, endedAt, durationSeconds
        FROM learning_sessions WHERE endedAt>=startedAt AND endedAt<=:now
        ORDER BY startedAt DESC, id DESC LIMIT 5
    """)
    suspend fun completed(now: Long): List<SessionPreview>

    @Query("""
        SELECT id, chapterId, substr(topicTitle,1,200) AS topicTitle, startedAt, endedAt, durationSeconds
        FROM learning_sessions s WHERE endedAt>startedAt AND endedAt<=:now
        AND NOT EXISTS (SELECT 1 FROM learning_session_feedback f WHERE f.sessionId=s.id)
        ORDER BY startedAt DESC, id DESC LIMIT 1
    """)
    suspend fun awaitingFeedback(now: Long): SessionPreview?

    @Query("""
        SELECT sessionId,comprehension,perceivedDifficulty,focus,energyBefore,energyAfter,
               substr(note,1,2000) AS note,updatedAt FROM learning_session_feedback WHERE sessionId=:id LIMIT 1
    """)
    suspend fun reflection(id: Long): LearningSessionFeedbackEntity?
}

internal object StudySql {
    // All metrics use the same verified corpus. Match BOTH keys to reject stale UID reuse.
    const val TOTALS = """
        SELECT (SELECT count(*) FROM catalog.chapters),
               (SELECT count(*) FROM catalog.content_items WHERE sourceStatus='verified'),
               (SELECT count(*) FROM learner.progress p CROSS JOIN catalog.content_items i
                ON i.uid=p.itemUid AND i.chapterId=p.chapterId AND i.sourceStatus='verified' WHERE p.completed=1)
    """
    const val DUE = """
        SELECT count(*), min(CASE WHEN p.dueAt>? THEN p.dueAt END),
               coalesce(sum(CASE WHEN p.dueAt IS NULL OR p.dueAt<=? THEN 1 ELSE 0 END),0)
        FROM catalog.content_items i LEFT JOIN learner.progress p
        ON p.itemUid=i.uid AND p.chapterId=i.chapterId WHERE i.reviewKind IN (1,2)
    """
    const val LAST_READ = """
        SELECT i.uid, substr(i.title,1,220), i.chapterId FROM learner.progress p
        CROSS JOIN catalog.content_items i ON i.uid=p.itemUid AND i.chapterId=p.chapterId
        JOIN catalog.chapters c ON c.id=i.chapterId
        WHERE p.lastOpenedAt IS NOT NULL AND i.sourceStatus='verified'
        ORDER BY p.lastOpenedAt DESC, p.itemUid DESC LIMIT 1
    """
    const val CHAPTER = """
        SELECT id, substr(title,1,220), substr(groupName,1,120) FROM catalog.chapters
        ORDER BY CASE WHEN id=? THEN 0 WHEN id=? THEN 1 ELSE 2 END,
                 orderIndex, title COLLATE NOCASE, id LIMIT 1
    """
    const val CHAPTER_PROGRESS = """
        SELECT count(*), count(CASE WHEN p.completed=1 THEN 1 END) FROM catalog.content_items i
        LEFT JOIN learner.progress p ON p.itemUid=i.uid AND p.chapterId=i.chapterId
        WHERE i.sourceStatus='verified' AND i.chapterId=?
    """
}
