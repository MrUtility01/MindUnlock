package com.mindunlock.app.ui

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mindunlock.app.*
import com.mindunlock.app.data.local.AppDatabase
import kotlinx.coroutines.*

private fun digits(value: Int) = PersianDate.toPersianDigits(value.toString())

internal fun catalogColumns(width: Float, scale: Float) =
    if (width >= 640f * scale.coerceIn(1f, 1.25f)) 2 else 1

internal class CatalogIndex(val nodes: List<RoadmapNode>) {
    val children = nodes.groupBy { it.parentId }
    val lookup = nodes.associateBy { it.id }
    private val titles = nodes.map { QuickReference.normalize(it.title) }

    suspend fun find(query: String): List<RoadmapNode> {
        val words = QuickReference.normalize(query).split(' ').filter(String::isNotBlank).take(12)
        val context = currentCoroutineContext()
        return nodes.filterIndexed { i, _ ->
            if (i % 128 == 0) context.ensureActive()
            words.all { it in titles[i] }
        }
    }
}

@Composable
internal fun RoadmapCatalogScreen(db: AppDatabase, onOpenChapter: (String) -> Unit, onSync: () -> Unit, onReferences: (String) -> Unit) {
    val app = LocalContext.current.applicationContext
    val result by produceState<Result<CatalogIndex>?>(null, app) {
        value = withContext(Dispatchers.IO) { runCatching { CatalogIndex(RoadmapCatalog.load(app)) } }
    }
    val index = result?.getOrNull()
    if (index == null) {
        if (result == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else Text("فهرست دانشنامه معتبر نیست. فایل برنامه را بررسی کنید.")
        return
    }
    CatalogContent(index, db, onOpenChapter, onSync, onReferences)
}

@Composable
internal fun CatalogContent(index: CatalogIndex, db: AppDatabase, onOpenChapter: (String) -> Unit,
                            onSync: () -> Unit, onReferences: (String) -> Unit) {
    val total by remember(db) { db.chapterDao().observeRoadmapCount() }.collectAsStateWithLifecycle(initialValue = 0)
    var parent by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(0) }
    var first by rememberSaveable { mutableIntStateOf(0) }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var history by rememberSaveable { mutableStateOf(arrayListOf<Bundle>()) }
    fun reset() { first = 0; offset = 0 }
    fun back() {
        when {
            query.isNotBlank() -> { query = ""; page = 0; reset() }
            history.isNotEmpty() -> {
                val last = history.last()
                history = ArrayList(history.dropLast(1))
                parent = last.getString("parent")
                query = last.getString("query").orEmpty()
                page = last.getInt("page")
                first = last.getInt("first")
                offset = last.getInt("offset")
            }
            else -> { parent = index.lookup[parent]?.parentId; page = 0; reset() }
        }
    }
    val canBack = parent != null || query.isNotBlank()
    BackHandler(enabled = canBack) { back() }
    val match by key(query, parent) {
        produceState<List<RoadmapNode>?>(if (query.isBlank()) index.children[parent].orEmpty() else null) {
            if (query.isNotBlank()) {
                val input = query
                delay(150)
                value = withContext(Dispatchers.Default) { index.find(input) }
            }
        }
    }
    val title = index.lookup[parent]
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (canBack) TextButton(onClick = { back() }) { Text("بازگشت") }
            OutlinedTextField(query, {
                query = it.take(100)
                page = 0
                reset()
            }, Modifier.weight(1f).testTag("catalog-search"), singleLine = true,
                label = { Text("جست‌وجوی سرفصل") })
        }
        val matches = match
        if (matches == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        val visible = remember(matches, page) { matches.subList(minOf(page * 50, matches.size), minOf(page * 50 + 50, matches.size)) }
        val counts by remember(db, visible) {
            db.references().counts(visible.map { it.id })
        }.collectAsStateWithLifecycle(initialValue = emptyList())
        val refs = remember(counts) { counts.associate { it.nodeId to it.total } }
        val available by remember(db, visible) {
            db.chapterDao().observeAvailableRoadmapIds(visible.map { it.chapterId })
        }.collectAsStateWithLifecycle(initialValue = emptyList())
        val active by remember(db, title) {
            db.chapterDao().observeAvailableRoadmapIds(listOfNotNull(title?.chapterId))
        }.collectAsStateWithLifecycle(initialValue = emptyList())
        val state = key(parent, query, page) { rememberLazyGridState(first, offset) }
        fun descend(id: String) {
            val entry = Bundle().apply {
                putString("parent", parent)
                putString("query", query)
                putInt("page", page)
                putInt("first", state.firstVisibleItemIndex)
                putInt("offset", state.firstVisibleItemScrollOffset)
            }
            history = ArrayList(history.takeLast(11) + entry)
            parent = id
            query = ""
            page = 0
            reset()
        }
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val columns = catalogColumns(maxWidth.value, LocalDensity.current.fontScale)
            LazyVerticalGrid(GridCells.Fixed(columns), state = state,
                modifier = Modifier.fillMaxSize().testTag("catalog-grid-$columns"),
                contentPadding = PaddingValues(bottom = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item(key = "header", span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        Text(if (query.isNotBlank()) "${digits(matches.size)} نتیجه در دانشنامه"
                            else title?.title ?: "مسیر پیشرفت فناوری اطلاعات",
                            Modifier.semantics { heading() }, style = MaterialTheme.typography.titleMedium)
                        Text("${digits(index.nodes.size)} سرفصل · ${digits(total)} فصل دارای محتوای تأییدشده", style = MaterialTheme.typography.bodySmall)
                        if (title != null && query.isBlank() && title.chapterId in active) {
                            Button(onClick = { onOpenChapter(title.chapterId) }) { Text("مطالعه همین فصل") }
                        }
                        TextButton(onClick = onSync) { Text("دریافت مطالب از ویندوز") }
                        if (matches.isEmpty()) Text("عنوانی پیدا نشد. عبارت کوتاه‌تری را امتحان کنید.")
                    }
                }
                items(visible, key = { it.id }) { node ->
                    val children = index.children[node.id].orEmpty().size
                    OutlinedCard(Modifier.fillMaxWidth().testTag("topic-${node.id}")) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (query.isNotBlank()) index.lookup[node.parentId]?.let {
                                Text(it.title, style = MaterialTheme.typography.labelSmall)
                            }
                            Text(node.title, style = MaterialTheme.typography.titleMedium)
                            if (children > 0) OutlinedButton(onClick = { descend(node.id) }, modifier = Modifier.testTag("descend-${node.id}")) {
                                Text("${digits(children)} زیرفصل")
                            }
                            if (node.chapterId in available) Button(onClick = { onOpenChapter(node.chapterId) }) { Text("مطالعه") }
                            else Text("هنوز درس تأییدشده روی گوشی ندارد", style = MaterialTheme.typography.bodySmall)
                            refs[node.id]?.let { count ->
                                TextButton(onClick = { onReferences(node.id) }) { Text("${digits(count)} کارت مرجع ویندوز") }
                            }
                        }
                    }
                }
                if (matches.size > 50) item(key = "pages", span = { GridItemSpan(maxLineSpan) }) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        TextButton(enabled = page > 0, onClick = { reset(); page-- }) { Text("قبلی") }
                        Text("${digits(page + 1)} از ${digits((matches.size + 49) / 50)}")
                        TextButton(enabled = (page + 1) * 50 < matches.size, onClick = { reset(); page++ }) { Text("بعدی") }
                    }
                }
            }
        }
    }
}
