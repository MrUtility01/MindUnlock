package com.mindunlock.app.reference

import android.content.Context
import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.mindunlock.app.BoundedInput
import com.mindunlock.app.QuickReference
import com.mindunlock.app.RoadmapCatalog
import com.mindunlock.app.data.local.*
import java.io.InputStream
import java.security.DigestInputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okio.Buffer

internal enum class CardState { NEW, IDENTICAL, CONFLICT }

internal data class ImportRow(
    val identity: ReferenceIdentity, val title: String, val category: String, val risk: String,
    val reviewed: String, val state: CardState = CardState.NEW,
    val searchName: String = QuickReference.normalize("$title $category")
)

internal data class ReferencePreview(val sourceDigest: String, val rows: List<ImportRow>)
internal data class ImportResult(val added: Int, val unchanged: Int)
internal data class ReferencePage(val rows: List<ReferenceSummary>, val hasNext: Boolean)

internal class ReferenceStore(context: Context, private val db: AppDatabase) {
    private val app = context.applicationContext
    private val dao = db.references()
    private val catalog by lazy { ReferenceCodec.catalog(RoadmapCatalog.load(app)) }

    private fun state(identity: ReferenceIdentity, existing: List<ReferenceIdentity>): CardState {
        val matches = existing.filter { it.id == identity.id || it.caseKey == identity.caseKey }
        return when {
            matches.isEmpty() -> CardState.NEW
            matches.singleOrNull() == identity -> CardState.IDENTICAL
            else -> CardState.CONFLICT
        }
    }

    suspend fun preview(open: () -> InputStream): ReferencePreview = withContext(Dispatchers.IO) {
        val rows = mutableListOf<ImportRow>()
        val source = open().use { input ->
            ReferenceCodec.scan(input, catalog) {
                rows += ImportRow(ReferenceIdentity(it.id, it.caseKey, it.digest), it.title, it.category, it.risk, it.reviewed)
            }
        }
        // A unique ID and a unique case key can each match one different record.
        for (start in rows.indices step 20) {
            val page = rows.subList(start, minOf(start + 20, rows.size))
            val known = dao.identities(page.map { it.identity.id }, page.map { it.identity.caseKey })
            page.forEachIndexed { index, row ->
                rows[start + index] = row.copy(state = state(row.identity, known))
            }
        }
        ReferencePreview(source, rows)
    }

    suspend fun importSelected(
        preview: ReferencePreview, selected: Set<String>, open: () -> InputStream
    ): ImportResult = withContext(Dispatchers.IO) {
        val ids = selected.toSet()
        require(ids.isNotEmpty() && ids.size <= ReferenceCodec.MAX_CARDS) { "حداقل یک کارت انتخاب کنید." }
        val wanted = preview.rows.filter { it.identity.id in ids }.associateBy { it.identity.id }
        require(wanted.keys == ids && wanted.values.none { it.state == CardState.CONFLICT }) {
            "انتخاب با پیش‌نمایش یکسان نیست یا کارت ناسازگار دارد."
        }
        // Read a non-seekable SAF provider outside the writer transaction. The bounded
        // buffer is local to this operation and consumed segment by segment on replay.
        val buffer = Buffer()
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            val ctx = currentCoroutineContext()
            open().use { raw ->
                val source = BoundedInput(raw, ctx, ReferenceCodec.MAX_BYTES, "فایل مرجع بیش از حد بزرگ است.")
                DigestInputStream(source, digest).use { buffer.readFrom(it) }
            }
            require(digest.digest().referenceHex() == preview.sourceDigest) { "فایل پس از پیش‌نمایش تغییر کرد. دوباره انتخاب کنید." }
            db.withTransaction {
                var added = 0
                var same = 0
                val checked = ReferenceCodec.scan(buffer.inputStream(), catalog) { card ->
                    val row = wanted[card.id] ?: return@scan
                    require(row.identity == ReferenceIdentity(card.id, card.caseKey, card.digest)) { "پیش‌نمایش کارت تغییر کرده است." }
                    val matches = dao.identities(listOf(card.id), listOf(card.caseKey))
                    when (state(row.identity, matches)) {
                        CardState.IDENTICAL -> same++
                        CardState.CONFLICT -> throw IllegalStateException("تضاد شناسه یا محتوا. هیچ‌یک از انتخاب‌های این نوبت ثبت نشد.")
                        CardState.NEW -> {
                            dao.insert(card.copy(sourceDigest = preview.sourceDigest))
                            added++
                        }
                    }
                }
                check(checked == preview.sourceDigest && added + same == ids.size)
                currentCoroutineContext().ensureActive()
                ImportResult(added, same)
            }
        } finally { buffer.clear() }
    }

    suspend fun page(
        query: String = "", risk: String = "", nodeId: String = "", selected: Set<String>? = null,
        after: String = ""
    ): ReferencePage = withContext(Dispatchers.IO) {
        require(risk.isEmpty() || risk in riskNames)
        val filters = mutableListOf("id > ?")
        val params = mutableListOf<Any>(after)
        if (risk.isNotEmpty()) { filters += "risk = ?"; params += risk }
        if (nodeId.isNotEmpty()) { filters += "nodeId = ?"; params += nodeId }
        QuickReference.normalize(query.take(160)).split(' ').filter(String::isNotEmpty).take(12).forEach {
            filters += "instr(searchText, ?) > 0"
            params += it
        }
        val prefix = "SELECT id,nodeId,title,category,risk,reviewed FROM reference_cards WHERE " +
            filters.joinToString(" AND ")
        val sort = " ORDER BY id LIMIT 31"
        val rows = if (selected == null) {
            dao.referencePage(SimpleSQLiteQuery(prefix + sort, params.toTypedArray()))
        } else {
            // Ordered disjoint sets keep pagination stable and allow primary-key lookup
            // instead of a linear membership test for every row in the entire bank.
            val result = ArrayList<ReferenceSummary>(31)
            val keys = selected.filter { it.startsWith("win:") && it > after }.sorted()
            for (batch in keys.chunked(50)) {
                currentCoroutineContext().ensureActive()
                val clause = batch.joinToString(",", " AND id IN (", ")") { "?" }
                val next = dao.referencePage(SimpleSQLiteQuery(prefix + clause + sort, (params + batch).toTypedArray()))
                result.addAll(next.take(31 - result.size))
                if (result.size == 31) break
            }
            result
        }
        ReferencePage(rows.take(30), rows.size > 30)
    }
}
