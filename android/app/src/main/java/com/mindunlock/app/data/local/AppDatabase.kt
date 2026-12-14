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

data class ContentOwner(val uid: String, val chapterId: String)

@Dao
interface ChapterDao {
    @Query("SELECT substr(title,1,220) AS title, substr(description,1,400) AS description FROM chapters WHERE id=:id LIMIT 1")
    fun observeHeader(id: String): Flow<ChapterHeader?>


    @Query("""SELECT c.id FROM chapters c WHERE c.id IN (:ids) AND EXISTS
        (SELECT 1 FROM content_items i WHERE i.chapterId=c.id AND i.sourceStatus='verified') LIMIT 50""")
    fun observeAvailableRoadmapIds(ids: List<String>): Flow<List<String>>

    @Query("""SELECT count(*) FROM chapters c WHERE c.id LIKE 'roadmap-path-%' AND EXISTS
        (SELECT 1 FROM content_items i WHERE i.chapterId=c.id AND i.sourceStatus='verified')""")
    fun observeRoadmapCount(): Flow<Int>

    @Query("""
        SELECT id,title,orderIndex,groupName,description,itemCount,contentHash,NULL AS rawJson,syncedAt
          FROM chapters WHERE substr(id,1,length(:prefix))=:prefix AND id>:after
          ORDER BY id LIMIT 20
    """)
    suspend fun bundlePage(prefix: String, after: String): List<ChapterEntity>

    @Query("""
        SELECT title FROM chapters WHERE substr(id,1,length(:prefix))=:prefix
          ORDER BY orderIndex,title COLLATE NOCASE,id LIMIT 1
    """)
    suspend fun firstBundleTitle(prefix: String): String?

    @Query("""
        SELECT EXISTS(SELECT 1 FROM chapters c WHERE c.id=:id AND c.contentHash=:hash AND c.itemCount=:count
            AND (SELECT COUNT(*) FROM content_items i WHERE i.chapterId=c.id AND i.sourceStatus='verified')=:count
            AND NOT EXISTS(SELECT 1 FROM content_items i WHERE i.chapterId=c.id AND i.sourceStatus<>'verified'))
    """)
    suspend fun isCurrent(id: String, hash: String, count: Int): Boolean

    @Query("SELECT * FROM chapters WHERE id = :id LIMIT 1")
    suspend fun get(id: String): ChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(chapter: ChapterEntity)
}

data class ChapterHeader(val title: String, val description: String?)

data class ContentItemListEntry(
    val uid: String,
    val chapterId: String,
    val type: String?,
    val title: String?,
    val summary: String?,
    val orderIndex: Int,
    val sourceStatus: String,
    val chapterTitle: String?
)

@Dao
interface ContentItemDao {
    @Query("SELECT uid, chapterId, type, title, summary, content, orderIndex, optionsJson, answer, explanation, sourceStatus, metadataJson, reviewKind FROM content_items WHERE uid = :uid LIMIT 1")
    fun observeReader(uid: String): Flow<ContentItemEntity?>

    @Query("SELECT chapterId FROM content_items WHERE uid=:uid AND sourceStatus='verified' LIMIT 1")
    suspend fun verifiedChapterId(uid: String): String?

    @androidx.room.RawQuery(observedEntities = [ContentItemEntity::class, ChapterEntity::class])
    fun observeSearchPage(sql: androidx.sqlite.db.SupportSQLiteQuery): Flow<List<ContentItemListEntry>>

    @Query("""
        SELECT uid,chapterId,type,title,summary,content,orderIndex,optionsJson,answer,explanation,
               sourceStatus,metadataJson,reviewKind,NULL AS rawJson
          FROM content_items WHERE chapterId=:chapterId AND uid>=:after AND (:first OR uid<>:after)
          ORDER BY uid LIMIT 10
    """)
    suspend fun fingerprintPage(chapterId: String, after: String, first: Boolean): List<ContentItemEntity>

    @Query("SELECT * FROM content_items WHERE uid = :uid LIMIT 1")
    fun observe(uid: String): Flow<ContentItemEntity?>

    @Query("SELECT * FROM content_items WHERE uid = :uid LIMIT 1")
    suspend fun get(uid: String): ContentItemEntity?

    @Query("SELECT uid, chapterId FROM content_items WHERE uid IN (:uids) LIMIT 50")
    suspend fun getByUids(uids: List<String>): List<ContentOwner>

    suspend fun firstCollision(uids: List<String>, targetIds: Set<String>): ContentOwner? {
        for (start in uids.indices step 50) {
            val owners = getByUids(uids.subList(start, minOf(start + 50, uids.size)))
            owners.firstOrNull { it.chapterId !in targetIds }?.let { return it }
        }
        return null
    }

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

    @Query("SELECT * FROM media_cache WHERE relativePath = :path LIMIT 1")
    fun observePath(path: String): Flow<MediaCacheEntity?>
}

@Database(
    entities = [ChapterEntity::class, ContentItemEntity::class, ServerConfigEntity::class, MediaCacheEntity::class, PendingChapter::class, StagedObject::class, ReferenceEntity::class],
    version = 4,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun chapterDao(): ChapterDao
    abstract fun contentItemDao(): ContentItemDao
    abstract fun serverConfigDao(): ServerConfigDao
    abstract fun mediaCacheDao(): MediaCacheDao
    abstract fun syncJournal(): SyncJournalDao
    abstract fun references(): ReferenceDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: open(context, "mindunlock-content.db").also { instance = it }
        }

        internal fun open(context: Context, name: String): AppDatabase {
            return Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, name)
                .addMigrations(ContentMigration, SyncJournalMigration, ReferenceMigration).build()
        }
    }
}
