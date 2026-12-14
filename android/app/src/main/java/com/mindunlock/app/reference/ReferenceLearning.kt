package com.mindunlock.app.reference

import android.content.SharedPreferences
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.mindunlock.app.QuickReference
import com.mindunlock.app.ReviewScheduler
import com.mindunlock.app.UserDataBackupCodec
import com.mindunlock.app.data.local.ReferenceDao
import com.mindunlock.app.data.repository.*
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val MAX_RECORDS = 5000
private val scoped = Regex("win:[A-Za-z0-9_-]{1,80}")
private val builtIn by lazy { QuickReference.cards.map { it.id }.toSet() }
private fun validId(id: String) = id in builtIn || scoped.matches(id)

internal data class ReviewStamp(val reviewedAt: Long, val days: Int) {
    init {
        require(reviewedAt in 1L..4102444799999L && days in 0..ReviewScheduler.MAX_INTERVAL_DAYS)
    }
    val dueAt: Long get() = reviewedAt + if (days == 0) 600_000L else days * 86_400_000L
}

internal data class ReferenceState(
    val favorites: Set<String> = emptySet(), val reviews: Map<String, ReviewStamp> = emptyMap()
) {
    init {
        require(favorites.size <= MAX_RECORDS && reviews.size <= MAX_RECORDS)
        require(favorites.all(::validId) && reviews.keys.all(::validId))
    }

    // Keep progress even if the user unstars a card or its content is temporarily missing.
    fun merge(incoming: ReferenceState) = ReferenceState(favorites + incoming.favorites, incoming.reviews + reviews)

    fun rate(id: String, quality: Int, now: Long): ReferenceState {
        val prior = reviews[id]
        require(id in favorites && quality in setOf(1, 3, 4, 5) && (prior == null || prior.dueAt <= now))
        val scheduled = ReviewScheduler.schedule(quality, prior?.days ?: 0, now)
        val stamp = ReviewStamp(now, scheduled.intervalDays)
        check(stamp.dueAt == scheduled.dueAt)
        return copy(reviews = reviews + (id to stamp))
    }

    suspend fun available(dao: ReferenceDao): Set<String> {
        val present = favorites.filterTo(mutableSetOf()) { it in builtIn }
        favorites.filter { it.startsWith("win:") }.chunked(50).forEach {
            currentCoroutineContext().ensureActive()
            present.addAll(dao.present(it))
        }
        return present
    }

    suspend fun queue(dao: ReferenceDao, now: Long): ReferenceQueue = queue(available(dao), now)

    fun queue(present: Set<String>, now: Long): ReferenceQueue {
        // Already-due reviews first, then unstudied cards. Missing content never blocks the queue.
        val due = present.filter { (reviews[it]?.dueAt ?: 0) <= now }
            .sortedWith(compareBy<String> { reviews[it]?.dueAt ?: Long.MAX_VALUE }.thenBy { it })
        val next = present.mapNotNull { reviews[it]?.dueAt }.filter { it > now }.minOrNull()
        return ReferenceQueue(due, favorites.size - present.size, next)
    }
}

internal data class ReferenceQueue(val due: List<String>, val missing: Int, val next: Long?)

/** The original key is retained. Both sets are written in one preferences edit, outside Main. */
internal class ReferenceLearning(private val prefs: SharedPreferences) {
    companion object {
        const val REVIEWS = "reference_reviews_v1"
        private val mutex = Mutex()
    }

    private fun read(): ReferenceState {
        val records = mutableMapOf<String, ReviewStamp>()
        prefs.getStringSet(REVIEWS, emptySet()).orEmpty().forEach { value ->
            val parts = value.split('|')
            require(parts.size == 3 && parts[0] !in records)
            records[parts[0]] = ReviewStamp(parts[1].toLong(), parts[2].toInt())
        }
        return ReferenceState(prefs.getStringSet(QuickReference.FAVORITES_KEY, emptySet()).orEmpty().toSet(), records)
    }

    suspend fun snapshot() = withContext(Dispatchers.IO) { mutex.withLock { read() } }

    private suspend fun update(change: (ReferenceState) -> ReferenceState) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val current = read()
            val next = change(current)
            if (next != current) {
                val rows = next.reviews.mapTo(mutableSetOf()) { (id, stamp) ->
                    "$id|${stamp.reviewedAt}|${stamp.days}"
                }
                currentCoroutineContext().ensureActive()
                check(prefs.edit().putStringSet(QuickReference.FAVORITES_KEY, next.favorites)
                    .putStringSet(REVIEWS, rows).commit())
            }
            next
        }
    }

    suspend fun toggle(id: String) = update {
        it.copy(favorites = if (id in it.favorites) it.favorites - id else it.favorites + id)
    }
    suspend fun rate(id: String, quality: Int, now: Long) = update { it.rate(id, quality, now) }
    suspend fun merge(incoming: ReferenceState) = update { it.merge(incoming) }

    suspend fun clear() = withContext(Dispatchers.IO) {
        mutex.withLock { prefs.edit().remove(QuickReference.FAVORITES_KEY).remove(REVIEWS).commit() }
    }
}

/** Encrypted companion only. The v3 personal backup reader and writer stay unchanged. */
internal object ReferenceBackup {
    const val FORMAT = "mindunlock-reference-state-v1"
    private const val PLAIN_LIMIT = 1536L * 1024
    private const val LIMIT = 2200L * 1024

    internal fun body(state: ReferenceState): String = JsonObject().apply {
        addProperty("format", FORMAT)
        add("favorites", JsonArray().apply { state.favorites.sorted().forEach { add(it) } })
        add("reviews", JsonArray().apply {
            state.reviews.toSortedMap().forEach { (id, stamp) ->
                add(JsonObject().apply {
                    addProperty("id", id)
                    addProperty("reviewedAt", stamp.reviewedAt)
                    addProperty("days", stamp.days)
                })
            }
        })
    }.toString()

    internal suspend fun parse(input: InputStream): ReferenceState {
        val obj = SyncJson.read(input, PLAIN_LIMIT)
        require(obj.keySet() == setOf("format", "favorites", "reviews") && obj.requiredText("format") == FORMAT)
        val favorites = mutableSetOf<String>()
        val reviews = mutableMapOf<String, ReviewStamp>()
        obj.array("favorites").also { require(it.size() <= MAX_RECORDS) }.forEach {
            require(it.isJsonPrimitive && it.asJsonPrimitive.isString && favorites.add(it.asString))
        }
        obj.array("reviews").also { require(it.size() <= MAX_RECORDS) }.forEach {
            require(it.isJsonObject)
            val row = it.asJsonObject
            require(row.keySet() == setOf("id", "reviewedAt", "days"))
            val id = row.requiredText("id")
            val time = row["reviewedAt"]
            require(id !in reviews && time.isJsonPrimitive && time.asJsonPrimitive.isNumber)
            reviews[id] = ReviewStamp(time.asString.toLong(), row.integer("days"))
        }
        return ReferenceState(favorites, reviews)
    }

    fun encrypt(state: ReferenceState, password: CharArray): ByteArray = try {
        val text = body(state)
        require(text.toByteArray().size <= PLAIN_LIMIT)
        UserDataBackupCodec.encrypt(text, password).toByteArray().also { require(it.size <= LIMIT) }
    } finally { password.fill(Char.MIN_VALUE) }

    suspend fun decrypt(input: InputStream, password: CharArray): ReferenceState = try {
        val envelope = SyncJson.read(input, LIMIT)
        require(envelope.keySet() == setOf("format", "kdf", "iterations", "cipher", "salt", "iv", "ciphertext"))
        require(envelope.requiredText("format") == "mindunlock-encrypted-backup-v1" &&
            envelope.requiredText("kdf") == "PBKDF2WithHmacSHA256" && envelope.integer("iterations") == 210_000 &&
            envelope.requiredText("cipher") == "AES-256-GCM")
        for (key in listOf("iv","salt","ciphertext")) envelope.requiredText(key)
        val text = UserDataBackupCodec.decryptIfEncrypted(envelope.toString(), password)
        parse(text.byteInputStream())
    } finally { password.fill(Char.MIN_VALUE) }
}
