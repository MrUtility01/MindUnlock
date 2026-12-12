package com.mindunlock.app.data.repository

import com.mindunlock.app.data.local.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive

internal data class ReadTarget(val uid: String, val title: String?, val chapterId: String)
internal data class ChapterPreview(val id: String, val title: String, val groupName: String?)
internal data class Dashboard(
    val date: LocalDate, val chapterCount: Int, val verified: Int, val completed: Int,
    val due: Int, val refreshAt: Long, val counts: PersonalCounts,
    val tasks: List<TaskPreview>, val activeTopic: TopicPreview?,
    val lastSession: SessionPreview?, val lastCompleted: SessionPreview?,
    val reflection: LearningSessionFeedbackEntity?, val awaitingFeedback: SessionPreview?,
    val read: ReadTarget?, val chapter: ChapterPreview?, val chapterSize: Int, val chapterCompleted: Int
)

internal class DashboardRepository(content: AppDatabase, private val user: UserDatabase) {
    private val reader = StudyReadDao(content, user)
    private val dao = user.dashboardDao()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(): Flow<Dashboard> = reader.changes(
        "progress", "learning_sessions", "learning_session_feedback", "study_tasks", "mind_dump", "later_topics"
    ).flatMapLatest {
        flow {
            while (currentCoroutineContext().isActive) {
                val state = snapshot(System.currentTimeMillis(), ZoneId.systemDefault())
                emit(state)
                // No polling. Recompute at local midnight or at the next actual review deadline.
                delay((state.refreshAt - System.currentTimeMillis()).coerceAtLeast(1L))
            }
        }
    }.distinctUntilChanged()

    suspend fun snapshot(now: Long, zone: ZoneId): Dashboard {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val counts = dao.counts(start, end)
        val tasks = dao.tasks(start, end)
        val active = dao.activeTopic()
        val last = dao.latest(now)
        val completed = dao.completed(now).firstOrNull()
        val reflection = completed?.let { dao.reflection(it.id) }
        val awaiting = dao.awaitingFeedback(now)
        return reader.read {
            val totals = rows(StudySql.TOTALS) { Triple(getInt(0), getInt(1), getInt(2)) }.single()
            val (due, deadline) = rows(StudySql.DUE, now.toString(), now.toString()) {
                getInt(2) to if (isNull(1)) end else minOf(end, getLong(1))
            }.single()
            val target = rows(StudySql.LAST_READ) { ReadTarget(getString(0), getString(1), getString(2)) }.singleOrNull()
            val chapter = rows(StudySql.CHAPTER, target?.chapterId.orEmpty(), last?.chapterId.orEmpty()) {
                ChapterPreview(getString(0), getString(1), getString(2))
            }.singleOrNull()
            val (size, done) = if (chapter == null) 0 to 0 else rows(StudySql.CHAPTER_PROGRESS, chapter.id) {
                getInt(0) to getInt(1)
            }.single()
            Dashboard(date, totals.first, totals.second, totals.third, due, deadline, counts, tasks, active,
                last, completed, reflection, awaiting, target, chapter, size, done)
        }
    }

    suspend fun save(feedback: LearningSessionFeedbackEntity) = user.learningSessionFeedbackDao().upsert(feedback)
}
