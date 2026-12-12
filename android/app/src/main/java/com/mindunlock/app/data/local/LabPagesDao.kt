package com.mindunlock.app.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow

data class LabCounts(val finished: Int, val checked: Int)

@Dao
interface LabPagesDao {
    @Query("""
        SELECT count(CASE WHEN stepIndex>=0 AND stepIndex<:steps THEN 1 END) AS finished,
               count(CASE WHEN stepIndex<0 AND stepIndex>=-:questions THEN 1 END) AS checked
          FROM lab_step_progress WHERE itemUid=:uid AND completed=1
    """)
    fun counts(uid: String, steps: Int, questions: Int): Flow<LabCounts>

    @Query("""
        SELECT stepIndex FROM lab_step_progress WHERE itemUid=:uid AND completed=1 AND
          ((stepIndex>=:step AND stepIndex<:step+10) OR (stepIndex< -:question AND stepIndex>= -:question-5))
          ORDER BY stepIndex LIMIT 15
    """)
    fun visibleChecks(uid: String, step: Int, question: Int): Flow<List<Int>>

    @Query("""
        SELECT * FROM lab_question_responses WHERE itemUid=:uid AND questionIndex>=:start
          AND questionIndex<:start+5 ORDER BY questionIndex LIMIT 5
    """)
    fun answers(uid: String, start: Int): Flow<List<LabQuestionResponseEntity>>

    @Query("""
        UPDATE progress SET completed=1, completedAt=:now, lastResult='lab_completed', updatedAt=:now
          WHERE itemUid=:uid AND chapterId=:chapter AND
          (SELECT count(*) FROM lab_step_progress WHERE itemUid=:uid AND stepIndex>=0
            AND stepIndex<:steps AND completed=1)=:steps
    """)
    suspend fun completeIfReady(uid: String, chapter: String, steps: Int, now: Long): Int

    @Query("""
        UPDATE progress SET completed=0, completedAt=NULL, lastResult='lab_in_progress', updatedAt=:now
          WHERE itemUid=:uid AND chapterId=:chapter AND completed=1 AND lastResult='lab_completed'
    """)
    suspend fun reopen(uid: String, chapter: String, now: Long)
}

internal suspend fun UserDatabase.completeLab(item: ContentItemEntity, steps: Int, now: Long): Boolean {
    if (item.sourceStatus != "verified" || steps < 0) return false
    return withTransaction {
        progressDao().createIfAbsent(ProgressEntity(item.uid, item.chapterId))
        labPages().completeIfReady(item.uid, item.chapterId, steps, now) == 1
    }
}

internal suspend fun UserDatabase.setLabStep(item: ContentItemEntity, index: Int, checked: Boolean) {
    require(index >= 0)
    withTransaction {
        if (checked) labStepProgressDao().upsert(LabStepProgressEntity(item.uid, index, true))
        else {
            labStepProgressDao().delete(item.uid, index)
            labPages().reopen(item.uid, item.chapterId, System.currentTimeMillis())
        }
    }
}
