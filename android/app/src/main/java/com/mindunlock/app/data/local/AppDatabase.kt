package com.mindunlock.app.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import com.mindunlock.app.ReviewPolicy
import kotlinx.coroutines.flow.Flow

@Dao
interface ChapterDao {
    @Query("SELECT * FROM chapters ORDER BY orderIndex ASC, title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<ChapterEntity>>

    @Query("SELECT id FROM chapters WHERE id LIKE 'roadmap-path-%' AND itemCount > 0 ORDER BY orderIndex")
    fun observeAvailableRoadmapIds(): Flow<List<String>>

    @Query("SELECT * FROM chapters ORDER BY orderIndex ASC, title COLLATE NOCASE ASC")
    suspend fun getAll(): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE id = :id LIMIT 1")
    suspend fun get(id: String): ChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(chapter: ChapterEntity)
}

data class ContentItemListEntry(
    val uid: String,
    val chapterId: String,
    val type: String?,
    val title: String?,
    val summary: String?,
    val orderIndex: Int,
    val sourceStatus: String
)

@Dao
interface ContentItemDao {
    @Query("SELECT uid, chapterId, type, title, orderIndex, optionsJson, answer, explanation, sourceStatus, metadataJson FROM content_items WHERE uid = :uid LIMIT 1")
    fun observeMetadata(uid: String): Flow<ContentItemEntity?>

    @Query("SELECT content FROM content_items WHERE uid = :uid LIMIT 1")
    fun observeContent(uid: String): Flow<String?>
    
    @Query("SELECT ci.* FROM content_items ci LEFT JOIN chapters c ON c.id = ci.chapterId ORDER BY COALESCE(c.orderIndex, 2147483647), ci.orderIndex, ci.title COLLATE NOCASE")
    fun observeAll(): Flow<List<ContentItemEntity>>

    @Query("SELECT COUNT(*) FROM content_items")
    fun observeItemCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM content_items WHERE lower(type) = 'flashcard'")
    fun observeFlashcardCount(): Flow<Int>

    @Query("SELECT * FROM content_items WHERE uid IN (:uids) ORDER BY chapterId, orderIndex, title")
    fun observeByUids(uids: List<String>): Flow<List<ContentItemEntity>>

    @Query("SELECT COUNT(*) FROM content_items WHERE chapterId = :chapterId AND (:sourceStatus = '' OR sourceStatus = :sourceStatus) AND (:type = '' OR lower(type) = :type) AND (:query = '' OR COALESCE(title, '') LIKE '%' || :query || '%' OR COALESCE(summary, '') LIKE '%' || :query || '%' OR COALESCE(content, '') LIKE '%' || :query || '%')")
    suspend fun getChapterFilteredCount(chapterId: String, type: String, query: String, sourceStatus: String = ""): Int

    @Query("SELECT COUNT(*) FROM content_items WHERE sourceStatus = 'verified' AND (:type = '' OR lower(type) = :type) AND (:query = '' OR COALESCE(title, '') LIKE '%' || :query || '%' OR COALESCE(summary, '') LIKE '%' || :query || '%' OR COALESCE(content, '') LIKE '%' || :query || '%' OR chapterId LIKE '%' || :query || '%')")
    suspend fun getArchiveFilteredCount(type: String, query: String): Int

    @Query("SELECT uid, chapterId, type, title, summary, orderIndex, sourceStatus FROM content_items WHERE sourceStatus = 'verified' AND (:type = '' OR lower(type) = :type) AND (:query = '' OR COALESCE(title, '') LIKE '%' || :query || '%' OR COALESCE(summary, '') LIKE '%' || :query || '%' OR COALESCE(content, '') LIKE '%' || :query || '%' OR chapterId LIKE '%' || :query || '%') ORDER BY chapterId, orderIndex, title COLLATE NOCASE LIMIT :limit OFFSET :offset")
    suspend fun getArchivePage(type: String, query: String, limit: Int, offset: Int): List<ContentItemListEntry>

    @Query("SELECT uid, chapterId, type, title, summary, orderIndex, sourceStatus FROM content_items WHERE chapterId = :chapterId AND (:sourceStatus = '' OR sourceStatus = :sourceStatus) AND (:type = '' OR lower(type) = :type) AND (:query = '' OR COALESCE(title, '') LIKE '%' || :query || '%' OR COALESCE(summary, '') LIKE '%' || :query || '%' OR COALESCE(content, '') LIKE '%' || :query || '%') ORDER BY orderIndex, title LIMIT :limit OFFSET :offset")
    suspend fun getChapterPage(chapterId: String, type: String, query: String, limit: Int, offset: Int, sourceStatus: String = ""): List<ContentItemListEntry>

    @Query("SELECT * FROM content_items WHERE chapterId = :chapterId ORDER BY orderIndex, title")
    fun observeForChapter(chapterId: String): Flow<List<ContentItemEntity>>

    @Query("SELECT uid, chapterId, type, title, orderIndex, optionsJson, answer, explanation, sourceStatus, metadataJson FROM content_items WHERE chapterId = :chapterId ORDER BY orderIndex, title LIMIT :limit OFFSET :offset")
    fun observeForChapterPage(chapterId: String, limit: Int, offset: Int): Flow<List<ContentItemEntity>>

    @Query("SELECT * FROM content_items WHERE chapterId = :chapterId ORDER BY orderIndex, title")
    suspend fun getForChapter(chapterId: String): List<ContentItemEntity>

    @Query("SELECT * FROM content_items WHERE uid = :uid LIMIT 1")
    fun observe(uid: String): Flow<ContentItemEntity?>

    @Query("SELECT * FROM content_items WHERE uid = :uid LIMIT 1")
    suspend fun get(uid: String): ContentItemEntity?

    @Query("SELECT * FROM content_items WHERE uid IN (:uids)")
    suspend fun getByUids(uids: List<String>): List<ContentItemEntity>

    @Query("SELECT COUNT(*) FROM content_items WHERE chapterId <> :chapterId AND uid IN (:uids)")
    suspend fun countConflictingUids(chapterId: String, uids: List<String>): Int

    @Query("SELECT ci.* FROM content_items ci LEFT JOIN chapters c ON c.id = ci.chapterId WHERE lower(ci.type) IN (:types) ORDER BY COALESCE(c.orderIndex, 2147483647), ci.orderIndex, ci.title COLLATE NOCASE")
    fun observeByTypes(types: List<String>): Flow<List<ContentItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertClassified(items: List<ContentItemEntity>)

    @Transaction
    suspend fun upsertAll(items: List<ContentItemEntity>) {
        var offset = 0
        while (offset < items.size) {
            val end = minOf(items.size, offset + 50)
            insertClassified(items.subList(offset, end).map { it.copy(reviewKind = ReviewPolicy.classify(it)) })
            offset = end
        }
    }

    @Query("DELETE FROM content_items WHERE chapterId = :chapterId")
    suspend fun deleteForChapter(chapterId: String)
}

@Dao
interface ServerConfigDao {
    @Query("SELECT * FROM server_config WHERE id = 1 LIMIT 1")
    suspend fun get(): ServerConfigEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(config: ServerConfigEntity)
}

@Dao
interface MediaCacheDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(media: MediaCacheEntity)

    @Query("SELECT * FROM media_cache")
    fun observeAll(): Flow<List<MediaCacheEntity>>
}

@Database(
    entities = [ChapterEntity::class, ContentItemEntity::class, ServerConfigEntity::class, MediaCacheEntity::class],
    version = 2,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chapterDao(): ChapterDao
    abstract fun contentItemDao(): ContentItemDao
    abstract fun serverConfigDao(): ServerConfigDao
    abstract fun mediaCacheDao(): MediaCacheDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: open(context, "mindunlock-content.db").also { instance = it }
        }

        internal fun open(context: Context, name: String): AppDatabase {
            return Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .addMigrations(ContentMigration).build()
        }
    }
}
