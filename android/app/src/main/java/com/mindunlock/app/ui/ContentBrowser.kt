package com.mindunlock.app

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mindunlock.app.data.local.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*

private val types = linkedMapOf(
    "درس" to "lesson", "سؤال" to "question", "آزمون" to "exam", "فلش‌کارت" to "flashcard",
    "آزمایشگاه" to "lab", "تمرین" to "exercise", "دستور" to "command", "مثال" to "example",
    "نکته" to "tip", "عیب‌یابی" to "troubleshooting", "چک‌لیست" to "checklist", "پروژه" to "project",
    "واژه‌نامه" to "glossary", "مرجع" to "reference", "یادداشت" to "note"
)

@Composable
fun KnowledgeArchiveScreen(db: AppDatabase, onOpenItem: (String) -> Unit) =
    ContentBrowser(db, null, onOpenItem)

@Composable
fun ChapterContentScreen(db: AppDatabase, chapterId: String, onItemClick: (String) -> Unit) =
    ContentBrowser(db, chapterId, onItemClick)

@Composable
private fun ContentBrowser(db: AppDatabase, chapterId: String?, onOpen: (String) -> Unit) {
    val chapter by remember(chapterId, db) {
        if (chapterId == null) flowOf<ChapterHeader?>(null) else db.chapterDao().observeHeader(chapterId)
    }.collectAsStateWithLifecycle(initialValue = null)
    val filters = remember(chapterId) {
        if (chapterId == null) listOf("همه") + types.keys
        else listOf("مطالب اصلی", "همه") + types.keys + "قالب‌ها"
    }
    var query by rememberSaveable(chapterId) { mutableStateOf("") }
    var kind by rememberSaveable(chapterId) { mutableStateOf(filters.first()) }
    val cursorSaver = remember {
        listSaver<SearchCursor?, Any>(
            save = { if (it == null) emptyList() else listOf(it.chapter, it.order, it.uid, it.backwards) },
            restore = { SearchCursor(it[0] as String, it[1] as Int, it[2] as String, it[3] as Boolean) }
        )
    }
    var cursor by rememberSaveable(query, kind, chapterId, stateSaver = cursorSaver) { mutableStateOf<SearchCursor?>(null) }
    var number by rememberSaveable(query, kind, chapterId) { mutableIntStateOf(1) }
    var retry by remember { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (chapterId == null) "آرشیو دانش" else chapter?.title ?: "فصل",
            style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (chapterId == null) Text("جست‌وجو در عنوان، خلاصه و متن مطالب تأییدشده", style = MaterialTheme.typography.bodySmall)
        chapter?.description?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        OutlinedTextField(query, { query = it.take(160) }, Modifier.fillMaxWidth(), singleLine = true,
            label = { Text("جست‌وجو با آغاز واژه‌ها") })
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            filters.forEach { option -> FilterChip(selected = kind == option, onClick = { kind = option }, label = { Text(option) }) }
        }
        val position = key(chapterId, query, kind, number) { androidx.compose.foundation.lazy.rememberLazyListState() }
        key(db, chapterId, query, kind, cursor, retry) {
            // Capture immutable inputs. Changing a filter cancels the previous collector and its build.
            val results = remember {
                val input = query.trim()
                val anchor = cursor
                val type = types[kind].orEmpty()
                val status = when (kind) { "مطالب اصلی" -> "verified"; "قالب‌ها" -> "draft"; else -> "" }
                ContentSearch.page(db, chapterId, type, status, input, anchor)
                    .onStart { if (input.isNotEmpty() && anchor == null) delay(250) }
                    .map { Result.success(it) }.catch { emit(Result.failure(it)) }
            }
            val response by results.collectAsStateWithLifecycle(initialValue = null)
            val page = response?.getOrNull()
            when {
                response == null -> {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    if (query.isNotBlank()) Text("جست‌وجو در دستگاه… آماده‌سازی نخستین جست‌وجو ممکن است زمان ببرد.")
                }
                page == null -> {
                    Text("جست‌وجو انجام نشد. فضای آزاد دستگاه را بررسی کن.")
                    TextButton(onClick = { retry++ }) { Text("تلاش مجدد") }
                }
                page.entries.isEmpty() -> {
                    Text("مطلبی با این عبارت و فیلتر پیدا نشد.")
                    if (cursor != null) TextButton(onClick = { cursor = null; number = 1 }) { Text("صفحهٔ نخست") }
                }
                else -> {
                    LazyColumn(Modifier.weight(1f), state = position, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(page.entries, key = { it.uid }) { item ->
                            Card(onClick = { onOpen(item.uid) }, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(item.title ?: "بدون عنوان", fontWeight = FontWeight.SemiBold)
                                    val context = if (chapterId == null) " · " + (item.chapterTitle ?: item.chapterId) else ""
                                    Text(kindLabel(item.type) + context, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary)
                                    if (item.sourceStatus != "verified") Text("نیازمند بازبینی", color = MaterialTheme.colorScheme.tertiary)
                                    item.summary?.takeIf { it.isNotBlank() }?.let {
                                        Text(cleanHtml(it), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(enabled = page.previous != null, onClick = { cursor = page.previous; number-- }) { Text("قبلی") }
                        Text(PersianDate.toPersianDigits("صفحهٔ $number"), Modifier.padding(top = 12.dp))
                        TextButton(enabled = page.next != null, onClick = { cursor = page.next; number++ }) { Text("بعدی") }
                    }
                }
            }
        }
    }
}
