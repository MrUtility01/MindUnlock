package com.mindunlock.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** No credentials, account names, chapter text, URLs or server paths. */
@Entity(tableName = "sync_pending")
data class PendingChapter(
    @PrimaryKey val chapterId: String,
    val revision: String,
    val itemCount: Int,
    val origin: String,
    val images: Boolean
)

@Entity(tableName = "sync_staged")
data class StagedObject(@PrimaryKey val sha256: String, val size: Long, val nonce: String)

data class PendingSummary(val remaining: Int, val images: Boolean)

@Dao
interface SyncJournalDao {
    @Query("SELECT COUNT(*) AS remaining, COALESCE(MAX(images),0) AS images FROM sync_pending")
    fun observeSummary(): Flow<PendingSummary>

    @Query("SELECT COUNT(*) FROM sync_pending")
    suspend fun count(): Int

    @Query("SELECT * FROM sync_pending WHERE chapterId > :cursor ORDER BY chapterId LIMIT 40")
    suspend fun pendingPage(cursor: String): List<PendingChapter>

    @Insert
    suspend fun enqueue(rows: List<PendingChapter>)

    @Query("DELETE FROM sync_pending WHERE chapterId=:id AND revision=:revision")
    suspend fun finish(id: String, revision: String): Int

    @Query("DELETE FROM sync_pending")
    suspend fun forget()

    @Insert
    suspend fun reserve(row: StagedObject)

    @Query("SELECT * FROM sync_staged ORDER BY sha256 LIMIT 32")
    suspend fun stagedPage(): List<StagedObject>

    @Query("DELETE FROM sync_staged WHERE sha256=:hash")
    suspend fun release(hash: String)

    @Query("SELECT EXISTS(SELECT 1 FROM media_cache WHERE localPath=:path)")
    suspend fun referenced(path: String): Boolean
}

internal object SyncJournalMigration : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE sync_pending (
            chapterId TEXT NOT NULL PRIMARY KEY, revision TEXT NOT NULL, itemCount INTEGER NOT NULL,
            origin TEXT NOT NULL, images INTEGER NOT NULL)""")
        db.execSQL("""CREATE TABLE sync_staged (
            sha256 TEXT NOT NULL PRIMARY KEY, size INTEGER NOT NULL, nonce TEXT NOT NULL)""")
        db.execSQL("CREATE INDEX index_media_cache_localPath ON media_cache(localPath)")
    }
}
