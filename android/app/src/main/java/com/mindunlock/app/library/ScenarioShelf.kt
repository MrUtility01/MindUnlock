package com.mindunlock.app.library

import android.content.SharedPreferences
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.mindunlock.app.data.local.UserDatabase
import com.mindunlock.app.data.repository.array
import com.mindunlock.app.reference.CommandActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
internal fun ScenarioShelf(
    store: MobileLibraryStore, active: LibrarySnapshot, userDb: UserDatabase, prefs: SharedPreferences,
    initialNode: String, onExit: () -> Unit, onTopic: (String) -> Unit, onImport: () -> Unit
) {
    var node by rememberSaveable { mutableStateOf(initialNode) }
    var mode by rememberSaveable { mutableStateOf("all") }
    var term by rememberSaveable { mutableStateOf("") }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var selected by rememberSaveable { mutableStateOf("") }
    val scroll = rememberLazyListState()
    fun reset() { mode = "all"; term = ""; offset = 0; node = "" }
    fun open(id: String) {
        prefs.edit().putString("last_scenario", id).apply()
        selected = id
    }
    BackHandler {
        when {
            selected.isNotBlank() -> selected = ""
            term.isNotBlank() || mode != "all" || offset > 0 || node.isNotEmpty() -> reset()
            else -> onExit()
        }
    }
    val result by key(active.key,term,node,mode,offset) {
        produceState<Result<List<LibraryRow>>?>(null, mode == "marked" && selected.isNotEmpty()) {
            if (mode == "marked" && selected.isNotEmpty()) return@produceState
            delay(180)
            value = try {
                Result.success(store.scenarios(active,term,node,mode,offset,userDb.bookmarkDao()))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { Result.failure(e) }
        }
    }
    if (selected.isNotEmpty()) {
        LibraryReader(store,active,selected,userDb,prefs,onBack={selected=""},onOpen={open(it)},onNode=onTopic,fieldMode=true)
        return
    }
    val rows = result?.getOrNull()
    LaunchedEffect(rows,offset) {
        if (rows != null && rows.isEmpty() && offset > 0) offset = (offset - 30).coerceAtLeast(0)
    }
    val lastId = prefs.getString("last_scenario",null)
    val available by produceState(false,active.key,lastId) {
        value = !lastId.isNullOrBlank() && try {
            store.detail(active,lastId)?.row?.kind in setOf("scenario","reference")
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { false }
    }
    val resume = lastId?.takeIf { available }
    val filters = listOf("all" to "همه", "recent" to "تازه‌های این نسخه", "practice" to "دارای آزمون", "field" to "بدون آزمون", "marked" to "نشان‌شده")
    val topic by produceState<String>("",node,active.key) {
        value = if (node.isEmpty()) "" else try { store.detail(active,"node:$node")?.row?.title.orEmpty() }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { "" }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            TextButton(onClick=onExit) { Text("دانشنامه") }
            TextButton(onClick=onImport) { Text("ورود بسته") }
        }
        OutlinedTextField(value=term,onValueChange={term=it.take(160);offset=0},singleLine=true,
            label={Text("جست‌وجوی سناریو، نشانه یا دستور")},modifier=Modifier.fillMaxWidth())
        Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
            filters.forEach { (k,title) ->
                FilterChip(selected=mode==k,onClick={mode=k;offset=0},label={Text(title)})
            }
        }
        LazyColumn(state=scroll,modifier=Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            item("summary") {
                Text("سناریوها • ویندوز ${active.version} • ${active.counts["scenario"] ?: 0} تمرین آزمون‌دار در بسته",style=MaterialTheme.typography.bodySmall)
                if (node.isNotEmpty()) TextButton(onClick={node="";offset=0}) { Text("$topic • همهٔ سرفصل‌ها") }
                if (!resume.isNullOrBlank()) TextButton(onClick={open(resume)}) { Text("ادامهٔ آخرین سناریو") }
            }
            if (rows == null) item("loading") {
                if (result == null) LinearProgressIndicator(Modifier.fillMaxWidth())
                else Text("خواندن فهرست ممکن نشد. بستهٔ فعال را بررسی کن.")
            } else {
                if (rows.isEmpty()) item("empty") {
                    Text(if (mode=="marked") "سناریوی نشان‌شده‌ای در این محدوده نیست." else "برای این محدوده نتیجه‌ای پیدا نشد.")
                    TextButton(onClick={reset()}) { Text("پاک کردن فیلترها") }
                }
                items(rows.take(30),key={"case:"+it.id}) { row ->
                    Card(onClick={open(row.id)},modifier=Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                            Text(if(row.kind=="scenario") "تمرین و تحلیل" else "بررسی عملی",style=MaterialTheme.typography.labelMedium,color=MaterialTheme.colorScheme.primary)
                            Text(row.title,fontWeight=FontWeight.Bold,maxLines=3)
                            if(row.preview.isNotBlank()) Text(row.preview,style=MaterialTheme.typography.bodySmall,maxLines=2)
                            if(node.isEmpty() && row.node.isNotEmpty()) TextButton(onClick={node=row.node;offset=0}) { Text("همین سرفصل") }
                        }
                    }
                }
                if (offset>0 || rows.size>30) item("pages") {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                        TextButton(enabled=offset>0,onClick={offset=(offset-30).coerceAtLeast(0)}) { Text("قبلی") }
                        Text("صفحه ${offset/30+1}",Modifier.padding(top=10.dp))
                        TextButton(enabled=rows.size>30,onClick={offset+=30}) { Text("بعدی") }
                    }
                }
            }
        }
    }
    // Preserve the viewport on return from a detail. Only reset on a new filter/page.
    var lastKey by remember { mutableStateOf<List<Any>?>(null) }
    LaunchedEffect(term,mode,offset,node) {
        val next = listOf(term,mode,offset,node)
        if(lastKey!=null && lastKey!=next) scroll.scrollToItem(0)
        lastKey=next
    }
}

@Composable
internal fun ScenarioReveal(detail: LibraryDetail, linked: LibraryDetail?) {
    var reveal by rememberSaveable(detail.row.id) { mutableStateOf(false) }
    val data = detail.data
    val ref = if(detail.row.kind=="reference") data else linked?.data
    val case = ref?.get("case")?.takeIf { it.isJsonObject }?.asJsonObject
    Column(Modifier.fillMaxWidth().padding(bottom=18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        OutlinedButton(onClick={reveal=!reveal}) { Text(if(reveal) "بستن تحلیل" else "مشاهده تحلیل و معیار پذیرش") }
        if(reveal) {
            val sections = listOf(
                "محیط" to case?.text("environment"),
                "تحلیل" to data.text("analysis").ifBlank { case?.text("cause").orEmpty().ifBlank { ref?.text("description").orEmpty() } },
                "روش بررسی" to data.text("action").ifBlank { case?.text("diagnosis").orEmpty() },
                "راهکار" to case?.text("solution"),
                "معیار پذیرش" to data.text("accept").ifBlank { case?.text("verification").orEmpty() },
                "نکته" to data.text("tip").ifBlank { case?.text("prevention").orEmpty() },
                "بازگشت" to case?.text("rollback"),
                "پارامتر" to listOf(data.text("param"),data.text("explain")).filter(String::isNotBlank).joinToString(" — "),
                "احتیاط" to ref?.text("warning")
            )
            val commands = ref?.array("commands")?.map { it.asJsonObject }.orEmpty()
            val commandTexts = commands.map { it.text("text") }
            sections.filter { !it.second.isNullOrBlank() && it.second.orEmpty() !in commandTexts }.distinctBy { it.second }.forEach { (name,value) ->
                Text(name,style=MaterialTheme.typography.titleSmall,color=MaterialTheme.colorScheme.primary)
                SelectionContainer { Text(value.orEmpty()) }
            }
            commands.forEach { cmd ->
                val code = cmd.text("text")
                Text(cmd.text("shell"),fontWeight=FontWeight.Bold)
                SelectionContainer { Text(code,style=MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Ltr)) }
                CommandActions(code,ref?.text("risk"),ref?.text("warning").orEmpty())
            }
            if(commands.isEmpty() && data.text("cmd").isNotBlank()) {
                SelectionContainer { Text(data.text("cmd"),style=MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Ltr)) }
                CommandActions(data.text("cmd"),"change","فرمان آموزشی را پیش از استفاده بررسی کنید.")
            }
        }
    }
}

@Composable
internal fun ScenarioSample() {
    var answer by rememberSaveable { mutableIntStateOf(-1) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            Text("نمونهٔ تمرینی • بدون بسته",fontWeight=FontWeight.Bold)
            Text("یک گزارش روی دو رایانه با سرعت متفاوت باز می‌شود. برای مقایسه چه چیزی را ثابت نگه می‌داری؟")
            OutlinedButton(onClick={answer=0}) { Text("گزارش، بازه و دادهٔ آزمایشی") }
            OutlinedButton(onClick={answer=1}) { Text("فقط مدل نمایشگر") }
            if(answer>=0) Text((if(answer==0) "درست است. " else "دوباره بررسی کن. ")+"حجم داده و بازهٔ یکسان کمک می‌کنند اثر دستگاه را جدا بسنجی.")
        }
    }
}
