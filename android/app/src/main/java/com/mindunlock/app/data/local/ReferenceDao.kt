package com.mindunlock.app.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteQuery
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "reference_cards", indices = [Index("caseKey", unique = true), Index("nodeId"), Index(value = ["risk", "id"])])
data class ReferenceEntity(
    @PrimaryKey val id: String,
    val caseKey: String,
    val nodeId: String,
    val title: String,
    val category: String,
    val risk: String,
    val reviewed: String,
    val searchText: String,
    val digest: String,
    val sourceDigest: String,
    val payload: String
)

data class ReferenceIdentity(val id: String, val caseKey: String, val digest: String)
data class ReferenceSummary(val id: String, val nodeId: String, val title: String, val category: String,
                            val risk: String, val reviewed: String)
data class ReferenceNodeCount(val nodeId: String, val total: Int)

@Dao
interface ReferenceDao {
    @Insert
    suspend fun insert(card: ReferenceEntity)

    @Query("SELECT id,caseKey,digest FROM reference_cards WHERE id IN (:ids) OR caseKey IN (:keys) LIMIT 40")
    suspend fun identities(ids: List<String>, keys: List<String>): List<ReferenceIdentity>

    @Query("SELECT * FROM reference_cards WHERE id = :id LIMIT 1")
    suspend fun detail(id: String): ReferenceEntity?

    @Query("SELECT id FROM reference_cards WHERE id IN (:ids) LIMIT 100")
    suspend fun present(ids: List<String>): List<String>

    @Query("SELECT title FROM reference_cards WHERE id = :id LIMIT 1")
    suspend fun title(id: String): String?

    @Query("SELECT COUNT(*) FROM reference_cards")
    fun observeCount(): Flow<Int>

    @Query("SELECT nodeId, COUNT(*) AS total FROM reference_cards WHERE nodeId IN (:nodes) GROUP BY nodeId LIMIT 50")
    fun counts(nodes: List<String>): Flow<List<ReferenceNodeCount>>

    @RawQuery
    suspend fun referencePage(query: SupportSQLiteQuery): List<ReferenceSummary>
}

internal object ReferenceMigration : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("""CREATE TABLE reference_cards (
            id TEXT NOT NULL PRIMARY KEY, caseKey TEXT NOT NULL, nodeId TEXT NOT NULL,
            title TEXT NOT NULL, category TEXT NOT NULL, risk TEXT NOT NULL, reviewed TEXT NOT NULL,
            searchText TEXT NOT NULL, digest TEXT NOT NULL, sourceDigest TEXT NOT NULL, payload TEXT NOT NULL
        )""")
        db.execSQL("CREATE UNIQUE INDEX index_reference_cards_caseKey ON reference_cards(caseKey)")
        db.execSQL("CREATE INDEX index_reference_cards_nodeId ON reference_cards(nodeId)")
        db.execSQL("CREATE INDEX index_reference_cards_risk_id ON reference_cards(risk,id)")
    }
}
