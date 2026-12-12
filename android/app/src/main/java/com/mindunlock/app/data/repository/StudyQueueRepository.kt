package com.mindunlock.app.data.repository

import com.mindunlock.app.ReviewPolicy
import com.mindunlock.app.data.local.*
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.isActive

internal enum class Deck { CARDS, DUE, QUIZ }

internal data class StudyTurn(
    val size: Int, val weak: Int, val candidates: Int,
    val item: ContentItemEntity?, val progress: ProgressEntity?, val nextDue: Long?
)

internal class StudyQueueRepository(private val db: AppDatabase, private val user: UserDatabase) {
    private val reader = StudyReadDao(db, user)

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(deck: Deck, index: Int): Flow<StudyTurn> = reader.changes("progress").flatMapLatest {
        flow {
            while (currentCoroutineContext().isActive) {
                val turn = turn(deck, index, System.currentTimeMillis())
                emit(turn)
                val due = turn.nextDue ?: break
                // Keep a turned card stable. Wake only when an empty queue becomes due.
                if (deck != Deck.DUE || turn.size > 0) break
                delay((due - System.currentTimeMillis()).coerceAtLeast(1L))
            }
        }
    }.distinctUntilChanged()

    suspend fun turn(deck: Deck, index: Int, now: Long): StudyTurn {
        require(index >= 0)
        val (counts, uid) = reader.read {
            val counts = rows(QUEUE_COUNTS, now.toString(), now.toString()) {
                Counts(getInt(0), getInt(1), getInt(2), getInt(3), if (isNull(4)) null else getLong(4))
            }.single()
            val uid = if (deck == Deck.DUE) {
                rows(NEXT_REVIEW, now.toString()) { getString(0) }.singleOrNull()
            } else {
                val kind = if (deck == Deck.CARDS) ReviewPolicy.CARD else ReviewPolicy.QUESTION
                rows(AT_INDEX, kind.toString(), index.toString()) { getString(0) }.singleOrNull()
            }
            counts to uid
        }
        val size = when (deck) {
            Deck.CARDS -> counts.cards
            Deck.QUIZ -> counts.questions
            Deck.DUE -> counts.due
        }
        val current = uid?.let { db.contentItemDao().observeReader(it).first() }?.takeIf {
            it.sourceStatus == "verified" && when (deck) {
                Deck.CARDS -> it.reviewKind == ReviewPolicy.CARD
                Deck.QUIZ -> it.reviewKind == ReviewPolicy.QUESTION
                Deck.DUE -> it.reviewKind in 1..2
            }
        }
        val progress = current?.let { user.progressDao().get(it.uid) }?.takeIf { it.chapterId == current?.chapterId }
        return StudyTurn(size, counts.weak, counts.cards + counts.questions, current, progress, counts.next)
    }

    private data class Counts(val cards: Int, val questions: Int, val due: Int, val weak: Int, val next: Long?)
    private companion object {
        const val QUEUE_COUNTS = """
            SELECT count(CASE WHEN i.reviewKind=1 THEN 1 END), count(CASE WHEN i.reviewKind=2 THEN 1 END),
                   count(CASE WHEN p.dueAt IS NULL OR p.dueAt<=? THEN 1 END),
                   count(CASE WHEN p.attempts>0 AND (p.wrong>p.correct OR p.quality IN (1,2)) THEN 1 END),
                   min(CASE WHEN p.dueAt>? THEN p.dueAt END)
            FROM catalog.content_items i LEFT JOIN learner.progress p
            ON p.itemUid=i.uid AND p.chapterId=i.chapterId WHERE i.reviewKind IN (1,2)
        """
        const val NEXT_REVIEW = """
            SELECT i.uid FROM catalog.content_items i LEFT JOIN learner.progress p
            ON p.itemUid=i.uid AND p.chapterId=i.chapterId
            WHERE i.reviewKind IN (1,2) AND (p.dueAt IS NULL OR p.dueAt<=?)
            ORDER BY coalesce(p.dueAt,0),coalesce(p.quality,-1),i.uid LIMIT 1
        """
        const val AT_INDEX = """
            SELECT uid FROM catalog.content_items WHERE reviewKind=? ORDER BY uid LIMIT 1 OFFSET ?
        """
    }
}
