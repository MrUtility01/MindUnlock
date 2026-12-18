package com.mindunlock.app.data.local

import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.os.CancellationSignal
import androidx.room.InvalidationTracker
import androidx.room.RoomDatabase
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Cross-store projections. Never ATTACH to Room's pooled connections. The disposable
 * connection has no files of its own, no write API, and no default corruption handler
 * that might delete attached databases. Room owns both schemas and all writes.
 */
internal class StudyReadDao(private val content: AppDatabase, private val user: UserDatabase) {
    fun changes(vararg personalTables: String): Flow<Unit> =
        combine(content.changes("content_items", "chapters"), user.changes(*personalTables)) { _, _ -> Unit }
            .conflate()

    private fun RoomDatabase.changes(vararg names: String): Flow<Unit> = callbackFlow {
        openHelper.readableDatabase // finish Room migrations before observing
        val observer = object : InvalidationTracker.Observer(names.first(), *names.drop(1).toTypedArray()) {
            override fun onInvalidated(tables: Set<String>) { trySend(Unit) }
        }
        invalidationTracker.addObserver(observer)
        trySend(Unit)
        awaitClose { invalidationTracker.removeObserver(observer) }
    }.flowOn(Dispatchers.IO)

    suspend fun <T> read(block: Projections.() -> T): T = withContext(Dispatchers.IO) {
        val contentPath = requireNotNull(content.openHelper.readableDatabase.path)
        val userPath = requireNotNull(user.openHelper.readableDatabase.path)
        check(contentPath != userPath && File(contentPath).isFile && File(userPath).isFile)
        suspendCancellableCoroutine { continuation ->
            val signal = CancellationSignal()
            continuation.invokeOnCancellation { signal.cancel() }
            try {
                val result = SQLiteDatabase.openDatabase(
                    ":memory:", null, SQLiteDatabase.CREATE_IF_NECESSARY or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
                    { /* Recovery must never automatically delete either store. */ }
                ).use { db ->
                    db.execSQL("PRAGMA query_only=ON")
                    db.execSQL("ATTACH DATABASE ? AS catalog", arrayOf(contentPath))
                    db.execSQL("ATTACH DATABASE ? AS learner", arrayOf(userPath))
                    check(db.rawQuery("PRAGMA query_only", null).use { it.moveToFirst() && it.getInt(0) == 1 })
                    Projections(db, signal).block()
                }
                continuation.resume(result)
            } catch (error: Exception) {
                continuation.resumeWithException(error)
            }
        }
    }

    class Projections(private val db: SQLiteDatabase, private val signal: CancellationSignal) {
        fun <T> rows(sql: String, vararg args: String, row: Cursor.() -> T): List<T> {
            require(sql.trimStart().startsWith("SELECT "))
            signal.throwIfCanceled()
            return db.rawQuery(sql, args, signal).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        signal.throwIfCanceled()
                        check(size < 50)
                        add(cursor.row())
                    }
                }
            }
        }
    }
}
