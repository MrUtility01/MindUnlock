package com.mindunlock.app.data.repository

import com.mindunlock.app.*
import com.mindunlock.app.data.local.*
import java.time.Instant
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import android.database.Cursor

internal data class ProgressPage(
    val report: LearningAnalyticsSnapshot, val sessions: List<SessionPreview>,
    val feedback: Map<Long, LearningSessionFeedbackEntity>, val more: Boolean
)

internal class ProgressRepository(db: AppDatabase, private val user: UserDatabase) {
    private val reader = StudyReadDao(db, user)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(page: Int) = reader.changes("progress", "study_tasks", "learning_sessions", "learning_session_feedback")
        .mapLatest { snapshot(page, System.currentTimeMillis(), ZoneId.systemDefault()) }

    suspend fun snapshot(page: Int, now: Long, zone: ZoneId): ProgressPage {
        val recent = user.dashboardDao().completed(now)
        val feedback = recent.mapNotNull { user.learningSessionFeedbackDao().get(it.id) }.associateBy { it.sessionId }
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return reader.read {
            val chapters = rows(CHAPTERS, (page.coerceAtLeast(0) * 20L).toString()) {
                ChapterLearningStats(getString(0), getString(1), getInt(2), getInt(3), getInt(4),
                    getInt(5), getInt(6), getInt(7), getInt(8) != 0)
            }
            val due = rows(StudySql.DUE, now.toString(), now.toString()) { getInt(2) }.single()
            val tasks = rows(TASKS, now.toString()) { Triple(getInt(0), getInt(1), getInt(2)) }.single()
            val days = (6 downTo 0).map { today.minusDays(it.toLong()) }
            val activity = mutableListOf<RecentLearningDay>()
            val reflections = mutableListOf<DailySessionReflection>()
            for (day in days) {
                val start = day.atStartOfDay(zone).toInstant().toEpochMilli().toString()
                val end = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli().toString()
                val changed = rows(CHANGED, start, end) { getInt(0) }.single()
                rows(SESSION_STATS + " AND s.startedAt>=? AND s.startedAt<?", now.toString(), start, end) {
                    activity.add(RecentLearningDay(day, LearningAnalytics.persianWeekday(day.dayOfWeek.value),
                        PersianDate.format(day), changed, getLong(1) / 60, getInt(0)))
                    reflections.add(DailySessionReflection(day, getInt(2), tenths(3), tenths(5)))
                }
            }
            val (completedSessions, minutes, stats) = rows(SESSION_STATS, now.toString()) {
                Triple(getInt(0), getLong(1)/60, SessionReflectionStats(
                    getInt(2), tenths(3), tenths(4), tenths(5), tenths(6), getInt(7), reflections
                ))
            }.single()
            val report = rows(TOTALS) {
                val attempts = getInt(2)
                val right = getInt(3)
                LearningAnalyticsSnapshot(
                    totalItems = getInt(0), completedItems = getInt(1), attempts = attempts, correct = right,
                    wrong = getInt(4), accuracyPercent = if (attempts == 0) 0 else (right*100f / attempts).roundToInt(),
                    scheduledReviewsDue = due, weakItems = getInt(5),
                    openTasks = tasks.first, overdueTasks = tasks.second, completedTasks = tasks.third,
                    totalStudyMinutes = minutes, completedSessions = completedSessions,
                    averageSessionMinutes = if (completedSessions == 0) 0 else minutes / completedSessions,
                    sessionReflection = stats, chapters = chapters.take(20), recentActivity = activity
                )
            }.single()
            ProgressPage(report, recent, feedback, chapters.size > 20)
        }
    }

    private fun Cursor.tenths(column: Int) = if (isNull(column)) null else (getDouble(column)*10).roundToInt()

    private companion object {
        const val RECORDS = """
            SELECT chapterId, done, trials, rightCount, min(trials-rightCount,wrongCount) AS misses, quality
            FROM (
              SELECT i.chapterId, coalesce(p.completed,0) AS done, max(0,coalesce(p.attempts,0)) AS trials,
                     min(max(0,coalesce(p.attempts,0)),max(0,coalesce(p.correct,0))) AS rightCount,
                     max(0,coalesce(p.wrong,0)) AS wrongCount, p.quality
              FROM catalog.content_items i LEFT JOIN learner.progress p
              ON p.itemUid=i.uid AND p.chapterId=i.chapterId WHERE i.sourceStatus='verified'
            )
        """
        const val TOTALS = """
            SELECT count(*),sum(done),sum(trials),sum(rightCount),sum(misses),
                   count(CASE WHEN trials>0 AND (misses>rightCount OR quality IN (1,2)) THEN 1 END)
            FROM ($RECORDS)
        """
        const val CHAPTERS = """
            SELECT a.chapterId,substr(coalesce(c.title,a.chapterId),1,220) AS label,
              a.total,a.completed,a.attempts,a.correct,a.wrong,a.accuracy,
              (a.attempts>0 AND (a.wrong>a.correct OR (a.attempts>=3 AND a.accuracy<60))) AS needs
            FROM (
                SELECT chapterId,count(*) AS total,sum(done) AS completed,sum(trials) AS attempts,
                       sum(rightCount) AS correct,sum(misses) AS wrong,
                       coalesce(round(sum(rightCount)*100.0/nullif(sum(trials),0)),0) AS accuracy
                FROM ($RECORDS) GROUP BY chapterId
            ) a LEFT JOIN catalog.chapters c ON c.id=a.chapterId
            ORDER BY needs DESC, a.accuracy, label, a.chapterId LIMIT 21 OFFSET ?
        """
        const val CHANGED = """
            SELECT count(*) FROM learner.progress p CROSS JOIN catalog.content_items i
            ON i.uid=p.itemUid AND i.chapterId=p.chapterId AND i.sourceStatus='verified'
            WHERE p.updatedAt>=? AND p.updatedAt<?
        """
        const val TASKS = """
            SELECT count(CASE WHEN completed=0 THEN 1 END),
                   count(CASE WHEN completed=0 AND dueAt<? THEN 1 END),
                   count(CASE WHEN completed=1 THEN 1 END)
            FROM learner.study_tasks
        """
        const val SESSION_STATS = """
            SELECT count(*),coalesce(sum((s.endedAt-s.startedAt)/1000),0),count(f.sessionId),
                avg(f.comprehension),avg(f.perceivedDifficulty),avg(f.focus),avg(f.energyAfter-f.energyBefore),
                count(CASE WHEN f.focus<=2 THEN 1 END)
            FROM learner.learning_sessions s LEFT JOIN learner.learning_session_feedback f
              ON f.sessionId=s.id AND f.comprehension BETWEEN 1 AND 5 AND f.perceivedDifficulty BETWEEN 1 AND 5
              AND f.focus BETWEEN 1 AND 5 AND (f.energyBefore IS NULL OR f.energyBefore BETWEEN 1 AND 5)
              AND (f.energyAfter IS NULL OR f.energyAfter BETWEEN 1 AND 5) AND coalesce(length(f.note),0)<=2000
            WHERE s.endedAt>=s.startedAt AND s.endedAt<=?
        """
    }
}
