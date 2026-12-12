package com.mindunlock.app.data.local

import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.withContext

/**
 * Optional, versioned external-content FTS4 index. No lesson text is duplicated.
 * Independent INTEGER keys survive VACUUM and REPLACE of a text primary key.
 * Build only on the first non-empty search, atomically with the maintenance triggers.
 */
internal object ContentSearchIndex {
    const val VIEW = """
        CREATE VIEW mu_source AS SELECT k.doc AS rowid,
          replace(replace(replace(i.title,'ي','ی'),'ك','ک'),'‌',' ') AS title,
          replace(replace(replace(i.summary,'ي','ی'),'ك','ک'),'‌',' ') AS summary,
          replace(replace(replace(i.content,'ي','ی'),'ك','ک'),'‌',' ') AS content,
          i.chapterId AS chapterId
        FROM mu_keys k JOIN content_items i ON i.uid=k.uid
    """
    const val KEYS = """CREATE TABLE mu_keys(doc INTEGER PRIMARY KEY, uid TEXT NOT NULL UNIQUE)"""
    const val INDEX = """CREATE VIRTUAL TABLE mu_search_v1 USING fts4(title, summary, content, chapterId, content='mu_source', tokenize=unicode61)"""
    const val SEED = """INSERT INTO mu_keys(uid) SELECT uid FROM content_items ORDER BY uid"""
    const val BATCH = """
        INSERT INTO mu_search_v1(docid,title,summary,content,chapterId)
        SELECT rowid,title,summary,content,chapterId FROM mu_source WHERE rowid>? AND rowid<=?
    """
    const val REPLACE = """
        CREATE TRIGGER mu_before_insert BEFORE INSERT ON content_items BEGIN
          DELETE FROM mu_search_v1 WHERE docid=(SELECT doc FROM mu_keys WHERE uid=NEW.uid);
          DELETE FROM mu_keys WHERE uid=NEW.uid;
        END
    """
    const val INSERT = """
        CREATE TRIGGER mu_insert AFTER INSERT ON content_items BEGIN
          INSERT INTO mu_keys(uid) VALUES (NEW.uid);
          INSERT INTO mu_search_v1(docid,title,summary,content,chapterId)
          SELECT rowid,title,summary,content,chapterId FROM mu_source WHERE rowid=(SELECT doc FROM mu_keys WHERE uid=NEW.uid);
        END
    """
    const val DELETE = """
        CREATE TRIGGER mu_delete BEFORE DELETE ON content_items BEGIN
          DELETE FROM mu_search_v1 WHERE docid=(SELECT doc FROM mu_keys WHERE uid=OLD.uid);
          DELETE FROM mu_keys WHERE uid=OLD.uid;
        END
    """
    const val BEFORE_UPDATE = """
        CREATE TRIGGER mu_before_update BEFORE UPDATE OF title,summary,content,chapterId,uid ON content_items BEGIN
          DELETE FROM mu_search_v1 WHERE docid=(SELECT doc FROM mu_keys WHERE uid=OLD.uid);
        END
    """
    const val AFTER_UPDATE = """
        CREATE TRIGGER mu_after_update AFTER UPDATE OF title,summary,content,chapterId,uid ON content_items BEGIN
          UPDATE mu_keys SET uid=NEW.uid WHERE uid=OLD.uid;
          INSERT INTO mu_search_v1(docid,title,summary,content,chapterId)
          SELECT rowid,title,summary,content,chapterId FROM mu_source WHERE rowid=(SELECT doc FROM mu_keys WHERE uid=NEW.uid);
        END
    """

    private fun installed(db: AppDatabase) = db.openHelper.readableDatabase.query(
        "SELECT 1 FROM sqlite_master WHERE type='table' AND name='mu_search_v1' LIMIT 1"
    ).use { it.moveToFirst() }

    suspend fun ensure(db: AppDatabase) = withContext(Dispatchers.IO) {
        if (installed(db)) return@withContext
        db.withTransaction {
            if (installed(db)) return@withTransaction
            val sql = db.openHelper.writableDatabase
            for (statement in listOf(KEYS, VIEW, INDEX, SEED)) sql.execSQL(statement)
            val last = sql.query("SELECT coalesce(max(doc),0) FROM mu_keys").use { it.moveToFirst(); it.getLong(0) }
            var cursor = 0L
            while (cursor < last) {
                currentCoroutineContext().ensureActive()
                sql.execSQL(BATCH, arrayOf(cursor, cursor + 256))
                cursor += 256
            }
            for (statement in listOf(REPLACE, INSERT, DELETE, BEFORE_UPDATE, AFTER_UPDATE)) sql.execSQL(statement)
        }
    }
}

internal data class SearchCursor(val chapter: String, val order: Int, val uid: String, val backwards: Boolean)
internal data class SearchPage(val entries: List<ContentItemListEntry>, val previous: SearchCursor?, val next: SearchCursor?)

internal object ContentSearch {
    const val PAGE = 30
    private val words = Regex("""[\p{L}\p{N}]+""")

    fun expression(input: String): String {
        val normalized = input.take(160).lowercase(Locale.ROOT).replace('ي','ی').replace('ك','ک').replace('\u200c',' ')
        // Only quoted words. Operator, column, wildcard and grouping syntax cannot pass through.
        return words.findAll(normalized).take(10).joinToString(" ") { "\"" + it.value.take(64) + "*\"" }
    }

    fun page(db: AppDatabase, chapterId: String?, type: String, status: String,
             input: String, cursor: SearchCursor?): Flow<SearchPage> = flow {
        val terms = expression(input)
        if (input.isNotBlank() && terms.isEmpty()) {
            emit(SearchPage(emptyList(), null, null))
            return@flow
        }
        if (terms.isNotEmpty()) ContentSearchIndex.ensure(db)
        val reverse = cursor?.backwards == true
        val order = if (reverse) "DESC" else "ASC"
        val comparator = if (reverse) "<" else ">"
        val args = mutableListOf<Any>()
        val sql = buildString {
            append("""SELECT i.uid, i.chapterId, i.type, substr(i.title,1,240) AS title,
                      substr(i.summary,1,400) AS summary, i.orderIndex, i.sourceStatus,
                      substr(c.title,1,180) AS chapterTitle FROM """)
            if (terms.isEmpty()) append("content_items i ")
            else append("mu_search_v1 CROSS JOIN mu_keys k ON k.doc=mu_search_v1.docid CROSS JOIN content_items i ON i.uid=k.uid ")
            append("LEFT JOIN chapters c ON c.id=i.chapterId WHERE 1=1 ")
            if (terms.isNotEmpty()) { append("AND mu_search_v1 MATCH ? "); args.add(terms) }
            if (chapterId != null) { append("AND i.chapterId=? "); args.add(chapterId) }
            if (chapterId == null || status.isNotEmpty()) {
                append("AND i.sourceStatus=? ")
                args.add(if (chapterId == null) "verified" else status)
            }
            if (type.isNotEmpty()) { append("AND lower(i.type)=? "); args.add(type) }
            if (cursor != null) {
                append("AND (i.chapterId,i.orderIndex,i.uid) $comparator (?,?,?) ")
                args.add(cursor.chapter)
                args.add(cursor.order)
                args.add(cursor.uid)
            }
            append("ORDER BY i.chapterId $order,i.orderIndex $order,i.uid $order LIMIT 31")
        }
        val query = SimpleSQLiteQuery(sql, args.toTypedArray())
        emitAll(db.contentItemDao().observeSearchPage(query).map { raw ->
            val rows = raw.take(PAGE).let { if (reverse) it.reversed() else it }
            val before = if (reverse) raw.size > PAGE else cursor != null
            val after = if (reverse) true else raw.size > PAGE
            val previous = rows.firstOrNull()?.takeIf { before }?.let { SearchCursor(it.chapterId, it.orderIndex, it.uid, true) }
            val next = rows.lastOrNull()?.takeIf { after }?.let { SearchCursor(it.chapterId, it.orderIndex, it.uid, false) }
            SearchPage(rows, previous, next)
        })
    }.flowOn(Dispatchers.IO)
}
