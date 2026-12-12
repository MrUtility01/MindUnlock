package com.mindunlock.app.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.mindunlock.app.ReviewPolicy

/** Split content DB v1 already has summary/status/rawJson. Personal tables live elsewhere. */
internal object ContentMigration : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE content_items ADD COLUMN reviewKind INTEGER NOT NULL DEFAULT 0")
        rebuildReviewKinds(db)
        db.execSQL("CREATE INDEX index_content_items_sourceStatus_chapterId_orderIndex_uid ON content_items(sourceStatus, chapterId, orderIndex, uid)")
        db.execSQL("CREATE INDEX index_content_items_reviewKind_uid_chapterId ON content_items(reviewKind, uid, chapterId)")
    }

    // Only read candidate JSON. No lesson payload or rawJson crosses a CursorWindow.
    fun rebuildReviewKinds(db: SupportSQLiteDatabase) {
        db.execSQL("UPDATE content_items SET reviewKind=1 WHERE sourceStatus='verified' AND lower(type)='flashcard'")
        var after = Long.MIN_VALUE
        db.compileStatement("UPDATE content_items SET reviewKind=? WHERE rowid=?").use { update ->
            while (true) {
                val batch = mutableListOf<Pair<Long, Int>>()
                db.query("""
                    SELECT rowid, type, optionsJson, metadataJson FROM content_items
                    WHERE rowid > ? AND sourceStatus='verified'
                      AND lower(type) IN ('question','quiz','exam','exercise','practice')
                      AND length(metadataJson)<=131072 AND coalesce(length(optionsJson),0)<=65536
                    ORDER BY rowid LIMIT 32
                """, arrayOf(after)).use { rows ->
                    while (rows.moveToNext()) {
                        after = rows.getLong(0)
                        batch.add(after to ReviewPolicy.classify(rows.getString(1), "verified", rows.getString(2), rows.getString(3)))
                    }
                }
                for ((id, kind) in batch) {
                    update.bindLong(1, kind.toLong())
                    update.bindLong(2, id)
                    update.executeUpdateDelete()
                }
                if (batch.size < 32) return
            }
        }
    }
}
