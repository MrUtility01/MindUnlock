package com.mindunlock.app.ui

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mindunlock.app.PersianDate
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.mindunlock.app.RoadmapCatalog
import com.mindunlock.app.RoadmapNode
import com.mindunlock.app.data.local.AppDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun normalizeSearch(s: String) = s.lowercase(java.util.Locale.ROOT).replace('ي','ی').replace('ك','ک').replace('\u200c',' ').trim()

@Composable
internal fun RoadmapCatalogScreen(db: AppDatabase, onOpenChapter: (String) -> Unit, onSync: () -> Unit, onReferences: (String) -> Unit) {
    val context = LocalContext.current
    val result by produceState<Result<List<RoadmapNode>>?>(null, context) {
        value = withContext(Dispatchers.IO) { runCatching { RoadmapCatalog.load(context) } }
    }
    val all = result?.getOrNull().orEmpty()
    val total by remember(db) { db.chapterDao().observeRoadmapCount() }.collectAsStateWithLifecycle(initialValue = 0)
    val groups = remember(all) { all.groupBy { it.parentId } }
    val lookup = remember(all) { all.associateBy { it.id } }
    var parent by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var page by rememberSaveable { mutableIntStateOf(0) }
    val filtered = remember(all, parent, query) {
        val q = normalizeSearch(query)
        if(q.isBlank()) groups[parent].orEmpty() else all.filter { normalizeSearch(it.title).contains(q) }
    }
    fun goBack() { if(query.isNotBlank()) query="" else parent=lookup[parent]?.parentId; page=0 }
    BackHandler(enabled = parent != null || query.isNotBlank()) { goBack() }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("مسیر پیشرفت فناوری اطلاعات", style = MaterialTheme.typography.titleLarge)
        if(result == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return@Column }
        result?.exceptionOrNull()?.let { Text("خطای فهرست: " + (it.message ?: "نامشخص")); return@Column }
        Text(PersianDate.toPersianDigits("${all.size} عنوان · $total فصل دارای محتوای تأییدشده"), style=MaterialTheme.typography.bodySmall)
        OutlinedTextField(query, { query=it; page=0 }, Modifier.fillMaxWidth(), singleLine=true, label={Text("جست‌وجوی عنوان فارسی و انگلیسی")})
        Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            if(parent!=null || query.isNotBlank()) TextButton(onClick={goBack()}) { Text("بازگشت") }
            TextButton(onClick=onSync) { Text("دریافت مطالب از ویندوز") }
        }
        val visible = remember(filtered, page) { filtered.drop(page*50).take(50) }
        val visibleIds = remember(visible) { visible.map { it.chapterId } }
        val counts by remember(db, visible) {
            db.references().counts(visible.map { it.id })
        }.collectAsStateWithLifecycle(initialValue = emptyList())
        val byNode = remember(counts) { counts.associate { it.nodeId to it.total } }
        val available by remember(db, visibleIds) {
            db.chapterDao().observeAvailableRoadmapIds(visibleIds)
        }.collectAsStateWithLifecycle(initialValue = emptyList())
        val availableSet = remember(available) { available.toHashSet() }
        val activeId = lookup[parent]?.chapterId
        val parentAvailable by remember(db,activeId) {
            db.chapterDao().observeAvailableRoadmapIds(listOfNotNull(activeId))
        }.collectAsStateWithLifecycle(initialValue = emptyList())
        lookup[parent]?.let { n -> Text(n.title, style=MaterialTheme.typography.titleMedium) }
        if(parent!=null && activeId != null && activeId in parentAvailable) Button(onClick={onOpenChapter(lookup.getValue(parent!!).chapterId)}, modifier=Modifier.fillMaxWidth()) { Text("مطالعه همین فصل") }
        LazyColumn(Modifier.weight(1f), verticalArrangement=Arrangement.spacedBy(6.dp)) {
            items(visible,key={it.id}) { n ->
                val children = groups[n.id].orEmpty().size
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(n.title, style=MaterialTheme.typography.titleMedium)
                        Text(if(children>0) PersianDate.toPersianDigits("$children زیرفصل") else "عنوان آموزشی", style=MaterialTheme.typography.bodySmall)
                        byNode[n.id]?.let { count ->
                            TextButton(onClick = { onReferences(n.id) }) {
                                Text(PersianDate.toPersianDigits("$count کارت مرجع ویندوز"))
                            }
                        }
                        Row(horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                            if(children>0) TextButton(onClick={parent=n.id; query=""; page=0}) {Text("زیرفصل‌ها")}
                            if(n.chapterId in availableSet) TextButton(onClick={onOpenChapter(n.chapterId)}) {Text("مطالعه")}
                            else Text("هنوز محتوای محلی تأییدشده ندارد", modifier=Modifier.padding(top=10.dp), style=MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
        if(filtered.size>50) Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(enabled=page>0,onClick={page--}){Text("قبلی")}
            Text(PersianDate.toPersianDigits("${page+1} از ${(filtered.size+49)/50}"))
            TextButton(enabled=(page+1)*50<filtered.size,onClick={page++}){Text("بعدی")}
        }
    }
}
