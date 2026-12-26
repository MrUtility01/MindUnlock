package com.mindunlock.app.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.gson.JsonObject
import com.mindunlock.app.data.local.BookmarkEntity
import com.mindunlock.app.data.local.LabQuestionResponseEntity
import com.mindunlock.app.data.local.NoteEntity
import com.mindunlock.app.data.local.UserDatabase
import com.mindunlock.app.data.repository.array
import com.mindunlock.app.data.repository.integer
import com.mindunlock.app.data.repository.requiredText
import com.mindunlock.app.reference.CommandActions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun label(row: LibraryRow): String =
    libraryKinds[row.kind].orEmpty() + if (row.status == "review_required" || row.status == "unverified") " · نیازمند بازبینی" else ""
internal fun JsonObject.text(name: String): String =
    get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString.orEmpty()
private data class Passage(val key: String, val text: String, val code: Boolean = false)

/** Preserve text and explicit fenced-code boundaries; HTML is never interpreted. */
private fun passages(text: String): List<Passage> {
    val result = mutableListOf<Passage>()
    val duplicates = hashMapOf<String, Int>()
    var code = false
    val current = StringBuilder()
    fun flush() {
        val value = current.toString().trimEnd('\n')
        current.clear()
        if (value.isBlank()) return
        val digest = libraryHash((code.toString() + "\n" + value).toByteArray())
        val n = (duplicates[digest] ?: 0) + 1
        duplicates[digest] = n
        result += Passage("paragraph-" + digest + "-" + n,value,code)
    }
    text.lineSequence().forEach { line ->
        if (line.trimStart().startsWith("\u0060\u0060\u0060")) {
            flush(); code = !code
        } else if (line.isBlank() && !code) flush()
        else current.append(line).append('\n')
    }
    flush()
    return result
}

@Composable
internal fun MobileLibraryScreen(userDb: UserDatabase, initialRecord: String, onExisting: () -> Unit, startScenarios: Boolean = false,
    startKind: String = "", startExam: Boolean = false, existingLabel: String = "دانشنامه و مطالعه قبلی"
) {
    val context = LocalContext.current
    val store = remember(context.applicationContext) { MobileLibraryStore(context) }
    val prefs = remember(context.applicationContext) { context.getSharedPreferences("mobile_library_reader_v1",0) }
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<LibrarySnapshot?>(null) }
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var node by rememberSaveable { mutableStateOf("") }
    var kind by rememberSaveable(startKind) { mutableStateOf(startKind) }
    var platform by rememberSaveable(kind) { mutableStateOf("") }
    var offset by rememberSaveable { mutableIntStateOf(0) }
    var record by rememberSaveable(initialRecord) { mutableStateOf(initialRecord) }
    var menu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    var shelf by rememberSaveable { mutableStateOf(startScenarios) }

    LaunchedEffect(store) {
        try {
            snapshot = store.current()
            if (snapshot == null && store.hasBundled()) {
                busy = true
                snapshot = store.installBundled()
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { notice = "خواندن یا نصب دانشنامه انجام نشد. بسته معتبر را دوباره انتخاب کنید." }
        finally { ready = true; busy = false }
    }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && !busy) {
            busy = true; notice = ""
            scope.launch {
                try {
                    require(uri.scheme == "content")
                    val next = store.install { checkNotNull(context.contentResolver.openInputStream(uri)) }
                    snapshot = next
                    record = ""; offset = 0; platform = ""; query = ""; kind = startKind; node = ""
                    notice = "بسته معتبر فعال شد. اطلاعات شخصی قبلی تغییر نکردند."
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { notice = "بسته پذیرفته نشد. ساختار، نسخه، حجم یا هش را بررسی کنید؛ نسخه قبلی محفوظ است." }
                finally { busy = false }
            }
        }
    }
    BackHandler(enabled = record.isNotEmpty() || node.isNotEmpty() || query.isNotEmpty() || kind.isNotEmpty() || offset > 0) {
        if (record.isNotEmpty()) record = ""
        else { node = ""; offset = 0; query = ""; kind = "" }
    }
    val active = snapshot
    if (!ready || busy) {
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text("اعتبارسنجی و آماده‌سازی دانشنامه آفلاین")
            Text("هیچ فایل یا فرمانی اجرا نمی‌شود و پایگاه شخصی جایگزین نخواهد شد.")
        }
        return
    }
    if (active == null) {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(if (shelf) "سناریوهای آفلاین" else "دانشنامه کامل ویندوز",style = MaterialTheme.typography.headlineSmall)
            Text("بسته خصوصی سازگار را یک بار انتخاب کنید. سپس تمام مطالب بدون اینترنت قابل مطالعه‌اند.")
            Button(onClick = { choose.launch(arrayOf("application/zip","application/octet-stream","application/x-zip-compressed")) }) { Text("انتخاب بسته دانشنامه") }
            OutlinedButton(onClick = onExisting) { Text(if (shelf) "دانشنامه" else existingLabel) }
            if (shelf) ScenarioSample()
            if (notice.isNotBlank()) Text(notice)
        }
        return
    }
    var inExam by rememberSaveable(startExam) { mutableStateOf(startExam) }
    var inWindowsTools by rememberSaveable { mutableStateOf(false) }
    if (inWindowsTools) {
        WindowsOfflineTools { inWindowsTools = false }
        return
    }
    if (inExam) {
        OfflineExam(store,active,node) { inExam=false }
        return
    }
    if (shelf) {
        ScenarioShelf(store, active, userDb, prefs, node,
            onExit = { if (startScenarios) onExisting() else shelf = false },
            onTopic = { node = it; query = ""; kind = ""; offset = 0; shelf = false },
            onImport = { choose.launch(arrayOf("application/zip","application/octet-stream","application/x-zip-compressed")) })
        return
    }
    if (record.isNotEmpty()) {
        LibraryReader(store,active,record,userDb,prefs,onBack = { record = "" },onOpen = { record = it },onNode = {
            node = it; query = ""; kind = ""; offset = 0; record = ""
        })
        return
    }
    val currentNode by key(active.key,node) {
        produceState<LibraryDetail?>(null,active.key,node) {
            value = try { if (node.isBlank()) null else store.detail(active,"node:" + node) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { null }
        }
    }
    val results by key(active.key,query,node,kind,offset,platform) {
        produceState<Result<List<LibraryRow>>?>(null,active.key,query,node,kind,offset,platform) {
            value = null
            delay(180)
            value = try { Result.success(store.page(active,query,node,kind,offset,platform)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Result.failure(e) }
        }
    }

    val rows = results?.getOrNull()
    val visible = rows.orEmpty().take(30)
    val ids = visible.filter { libraryCanMarkRead(it.kind) }.map { LIBRARY_UID_PREFIX + it.id }
    val completed = if (ids.isEmpty()) emptyMap<String,String>() else key(ids,userDb) {
        val history by remember { userDb.progressDao().observeReadPage(ids) }
            .collectAsStateWithLifecycle(initialValue = emptyList())
        history.associate { it.itemUid to it.chapterId }
    }
    fun read(row: LibraryRow) = libraryCanMarkRead(row.kind) &&
        completed[LIBRARY_UID_PREFIX + row.id] == "roadmap-" + row.node
    var includeNotes by remember(query.isBlank()) { mutableStateOf(false) }
    var skip by remember(query) { mutableIntStateOf(0) }
    LaunchedEffect(query,node,kind,offset,platform,includeNotes,skip) { listState.scrollToItem(0) }
    val term = query.trim()
    val resume = prefs.getString("last_record","").orEmpty()
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp),verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = { inExam=true }) { Text("آزمون") }
            if (startKind == "command") TextButton(onClick = onExisting) { Text(existingLabel) }
            TextButton(onClick = { shelf = true }) { Text("سناریوها") }
            if ((active.counts["command"] ?: 0) > 0) TextButton(onClick = {
                node = ""; query = ""; kind = "command"; platform = ""; offset = 0
            }) { Text("دستورها · " + active.counts["command"]) }
            TextButton(onClick = { choose.launch(arrayOf("application/zip","application/octet-stream","application/x-zip-compressed")) }) { Text("به‌روزرسانی") }
        }
        if (remember(context) { context.assets.list("windows-tools")?.contains("index.html") == true }) {
            OutlinedButton(onClick = { inWindowsTools = true }, modifier = Modifier.fillMaxWidth()) {
                Text("وایرلس، شبیه‌سازها و اطلس ویندوز")
            }
        }
        var relatedOpen by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { relatedOpen = true }, modifier = Modifier.fillMaxWidth()) {
                Text("مسیرهای زیرساخت، لاگ و امنیت")
            }
            DropdownMenu(expanded = relatedOpen, onDismissRequest = { relatedOpen = false }) {
                relatedWindowsTopics.forEach { (title, id) ->
                    DropdownMenuItem(text = { Text(title) }, onClick = {
                        node = id; query = ""; kind = ""; platform = ""; offset = 0
                        relatedOpen = false
                    })
                }
            }
        }
        Text(
            "ویندوز " + active.version + " · " + (active.counts["lesson"] ?: 0) + " درس · " +
            (active.counts["tip"] ?: 0) + " نکته · " +
            (active.counts["reference"] ?: 0) + " کارت",
            style = MaterialTheme.typography.bodySmall
        )
        if (notice.isNotBlank()) Text(notice,style = MaterialTheme.typography.bodySmall)
        OutlinedTextField(
            value = query,onValueChange = { query = it.take(160); offset = 0 },
            modifier = Modifier.fillMaxWidth(),singleLine = true,
            label = { Text("جست‌وجوی دانشنامه و یادداشت") }
        )
        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.weight(1f)) {
                OutlinedButton(onClick = { menu = true },modifier = Modifier.fillMaxWidth()) { Text(libraryKinds[kind] ?: "همه انواع") }
                DropdownMenu(expanded = menu,onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("همه انواع") },onClick = { kind = ""; offset = 0; menu = false })
                    libraryKinds.forEach { (k,v) ->
                        if ((active.counts[k] ?: 0) > 0) DropdownMenuItem(text = { Text(v) },onClick = { kind = k; offset = 0; menu = false })
                    }
                }
            }
            if (node.isNotEmpty()) TextButton(onClick = {
                node = currentNode?.row?.parent.orEmpty(); offset = 0; query = ""; kind = ""
            }) { Text("شاخه بالاتر") }
            TextButton(onClick = { node = ""; offset = 0; query = ""; kind = "" }) { Text("ریشه") }
        }
        if (kind == "command") {
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                commandPlatforms.forEach { (id,title) ->
                    FilterChip(selected = platform == id, onClick = { platform = id; offset = 0 }, label = { Text(title) })
                }
            }
        }
        if (node.isNotEmpty()) Text(currentNode?.row?.title ?: "شاخه انتخاب‌شده",fontWeight = FontWeight.SemiBold)
        // The old Room reader, decks, plans and synced verified content remain reachable.
        Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (term.length >= 2) {
                TextButton(onClick = { includeNotes = !includeNotes; skip = 0 }) {
                    Text(if (includeNotes) "پنهان کردن یادداشت‌ها" else "جست‌وجو در یادداشت‌ها")
                }
            } else if (resume.isNotBlank()) TextButton(onClick = { record = resume }) { Text("ادامه مطالعه") }
            TextButton(onClick = onExisting) { Text("مطالعه قبلی") }
        }
        when {
            results == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
            results?.isFailure == true -> Text("خواندن فهرست ناموفق بود.")
            rows == null -> Text("فهرست در دسترس نیست.")
            else -> LazyColumn(Modifier.weight(1f),state = listState,verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (term.length >= 2 && includeNotes) item {
                    key(term,skip,userDb) {
                        val hits by remember { userDb.noteDao().personalPage(term,skip) }
                            .collectAsStateWithLifecycle(initialValue = null)
                        Column(Modifier.fillMaxWidth()) {
                            Text("یادداشت‌های شخصی · همهٔ فصل‌ها", fontWeight = FontWeight.Bold)
                            val page = hits
                            if (page == null) LinearProgressIndicator()
                            else {
                                if (page.isEmpty()) Text("یادداشتی در این صفحه نیست.")
                                for (hit in page.take(5)) {
                                    val link = hit.itemUid?.takeIf { it.startsWith(LIBRARY_UID_PREFIX) }
                                    OutlinedCard(Modifier.fillMaxWidth()) {
                                        Column(Modifier.padding(8.dp)) {
                                            Text(hit.title, maxLines=2, fontWeight=FontWeight.Bold)
                                            SelectionContainer { Text(hit.preview.substringAfter("@color:").let {
                                                if (hit.preview.startsWith("@library-anchor:")) it.substringAfter('\n',"")
                                                else hit.preview
                                            }, maxLines=4) }
                                            if (link != null) TextButton(onClick={ record=link.removePrefix(LIBRARY_UID_PREFIX) }) {
                                                Text("باز کردن مطلب مرتبط")
                                            }
                                        }
                                    }
                                }
                                Row {
                                    if (skip > 0) TextButton(onClick={ skip -= 5 }) { Text("یادداشت قبلی") }
                                    if (page.size > 5) TextButton(onClick={ skip += 5 }) { Text("یادداشت بعدی") }
                                }
                            }
                        }
                    }
                }
                item {
                    if (visible.isEmpty()) Text("در دانشنامه موردی پیدا نشد.")
                    else {
                        val readable = visible.filter { libraryCanMarkRead(it.kind) }
                        val verified = readable.filter { it.status == "verified" }
                        if (readable.isNotEmpty()) Text(
                            "مطالعهٔ شخصی در این صفحه: ${readable.count(::read)} از ${readable.size} · از مطالب تأییدشده: ${verified.count(::read)} از ${verified.size}",
                            style = MaterialTheme.typography.bodySmall)
                    }
                }
                items(visible,key = { it.id }) { row ->
                    Card(onClick = {
                        if (row.kind == "node") { node = row.node; query = ""; kind = ""; offset = 0 }
                        else record = row.id
                    },modifier = Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(10.dp),verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(row.title,fontWeight = FontWeight.Medium,maxLines = 3)
                            Text((if (read(row)) "خوانده شد · " else "") + label(row) + (row.lessons?.let { " · درس مستقیم: " + it } ?: ""),style = MaterialTheme.typography.labelSmall,color = MaterialTheme.colorScheme.primary)
                            if (row.preview.isNotBlank()) Text(row.preview,style = MaterialTheme.typography.bodySmall,maxLines = 2)
                        }
                    }
                }
                if (offset > 0 || rows.size > 30) item("pager") {
                    Row(Modifier.fillMaxWidth(),horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(enabled = offset > 0,onClick = { offset = (offset-30).coerceAtLeast(0) }) { Text("قبلی") }
                        Text("صفحه " + (offset/30+1),modifier = Modifier.padding(top = 12.dp))
                        TextButton(enabled = rows.size > 30,onClick = { offset += 30 }) { Text("بعدی") }
                    }
                }
            }
        }
    }
}

@Composable
internal fun LibraryReader(
    store: MobileLibraryStore,snapshot: LibrarySnapshot,id: String,userDb: UserDatabase,
    prefs: android.content.SharedPreferences,onBack: () -> Unit,onOpen: (String) -> Unit,onNode: (String) -> Unit, fieldMode: Boolean = false
) {
    val result by key(snapshot.key,id) {
        produceState<Result<LibraryDetail?>?>(null,snapshot.key,id) {
            value = try { Result.success(store.detail(snapshot,id)) }
            catch (e: CancellationException) { throw e }
            catch (e: Exception) { Result.failure(e) }
        }
    }
    val detail = result?.getOrNull()
    if (detail == null) {
        Column(Modifier.padding(16.dp)) {
            if (result == null) LinearProgressIndicator(Modifier.fillMaxWidth())
            else Text("این مطلب در نسخه فعلی موجود نیست.")
            TextButton(onClick = onBack) { Text("بازگشت به فهرست") }
        }
        return
    }
    key(id) { LibraryReaderBody(store,snapshot,detail,userDb,prefs,onBack,onOpen,onNode,fieldMode) }
}
@Composable
private fun LibraryReaderBody(
    store: MobileLibraryStore,snapshot: LibrarySnapshot,detail: LibraryDetail,userDb: UserDatabase,
    prefs: android.content.SharedPreferences,onBack: () -> Unit,onOpen: (String) -> Unit,onNode: (String) -> Unit,fieldMode: Boolean
) {
    val row = detail.row
    val uid = LIBRARY_UID_PREFIX + row.id
    val chapter = "roadmap-" + row.node
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    val notes by remember(uid,userDb) { userDb.noteDao().observeLibraryNotes(uid) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val marked by remember(uid,userDb) { userDb.bookmarkDao().observeMarked(uid,chapter) }.collectAsStateWithLifecycle(initialValue = false)
    val progress by remember(uid,userDb) { userDb.progressDao().observeItem(uid,chapter) }.collectAsStateWithLifecycle(initialValue = null)
    val field = fieldMode && row.kind == "reference"
    val fieldData = detail.data.get("case")?.takeIf { it.isJsonObject }?.asJsonObject
    val text = if (field) fieldData?.text("symptom").orEmpty().ifBlank { row.title }
        else if (row.kind == "scenario") listOf(detail.data.text("symptom"),detail.data.text("output"),detail.data.text("evidence")).filter { it.isNotBlank() }.joinToString("\n\n")
        else if (row.kind == "question") "" else detail.body
    val blocks = remember(text) { passages(text) }
    val anchors = remember(notes) {
        notes.asReversed().mapNotNull { note ->
            val lines = note.body.lineSequence().take(2).toList()
            if (lines.size == 2 && lines[0].startsWith("@library-anchor:") && lines[1].startsWith("@color:"))
                lines[0].removePrefix("@library-anchor:") to lines[1].removePrefix("@color:") else null
        }.toMap()
    }
    val lastAnchor = remember(uid) { if (prefs.getString("last_record","") == row.id) prefs.getString("last_anchor","") else "" }
    val first = remember(blocks,lastAnchor) { blocks.indexOfFirst { it.key == lastAnchor }.let { if (it >= 0) it+1 else 0 } }
    val state = rememberLazyListState(initialFirstVisibleItemIndex = first)
    LaunchedEffect(row.id,state) {
        prefs.edit().putString("last_record",row.id).apply()
        snapshotFlow { state.layoutInfo.visibleItemsInfo.firstOrNull()?.key as? String }.collect { anchor ->
            if (anchor != null) prefs.edit().putString("last_anchor",anchor).apply()
        }
    }
    var notePassage by remember { mutableStateOf<Passage?>(null) }
    var noteOpen by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }
    var color by remember { mutableStateOf("yellow") }
    val fileWriter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null && !saving) {
            saving = true
            scope.launch {
                try {
                    require(uri.scheme == "content")
                    store.exportAsset(snapshot,row.id) { checkNotNull(context.contentResolver.openOutputStream(uri,"wt")) }
                    status = "پیوست با بررسی هش ذخیره شد؛ اجرا نشده است."
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { status = "ذخیره کامل نشد." }
                finally { saving = false }
            }
        }
    }
    if (noteOpen) AlertDialog(
        onDismissRequest = { if (!saving) noteOpen = false },
        title = { Text(if (notePassage == null) "یادداشت مرتبط" else "هایلایت و حاشیه‌نویسی بند") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (notePassage != null) {
                    Text("رنگ هایلایت")
                    Row {
                        listOf("yellow" to "زرد","green" to "سبز","blue" to "آبی").forEach { (value,title) ->
                            FilterChip(selected = color == value,onClick = { color = value },label = { Text(title) })
                        }
                    }
                }
                OutlinedTextField(value = noteText,onValueChange = { noteText = it.take(8000) },label = { Text("یادداشت و #برچسب") })
            }
        },
        confirmButton = {
            TextButton(enabled = !saving && (notePassage != null || noteText.isNotBlank()),onClick = {
                val p = notePassage
                val body = if (p == null) noteText.trim() else "@library-anchor:" + p.key + "\n@color:" + color + "\n" +
                    p.text.take(1200) + "\n\n" + noteText.trim()
                saving = true
                scope.launch {
                    try {
                        userDb.noteDao().upsert(NoteEntity(itemUid=uid,chapterId=chapter,title=row.title,body=body))
                        noteOpen = false; noteText = ""; status = "یادداشت در پایگاه شخصی ذخیره شد."
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { status = "ذخیره یادداشت ناموفق بود." }
                    finally { saving = false }
                }
            }) { Text("ذخیره") }
        },
        dismissButton = { TextButton(enabled = !saving,onClick = { noteOpen = false }) { Text("لغو") } }
    )
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp),state=state,verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item("header") {
            TextButton(onClick=onBack) { Text("بازگشت به فهرست") }
            Text(row.title,style=MaterialTheme.typography.headlineSmall)
            Text(label(row),style=MaterialTheme.typography.bodySmall,color=MaterialTheme.colorScheme.primary)
            if (row.node.isNotEmpty()) TextButton(onClick={ onNode(row.node) }) { Text("تمام مطالب مرتبط با سرفصل") }
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(enabled = !saving,onClick = {
                    saving = true
                    scope.launch {
                        try {
                            if (marked) userDb.bookmarkDao().delete(uid)
                            else userDb.bookmarkDao().addIfAbsent(BookmarkEntity(uid,chapter))
                        } catch (e: CancellationException) { throw e }
                        catch (_: Exception) { status = "ذخیره نشانک ناموفق بود." }
                        finally { saving = false }
                    }
                }) { Text(if(marked) "حذف نشانک" else "نشانک") }
                TextButton(onClick={ notePassage=null;noteText="";noteOpen=true }) { Text("یادداشت") }
                if (libraryCanMarkRead(row.kind)) TextButton(enabled=!saving && progress?.completed != true,onClick={
                    saving=true
                    scope.launch {
                        try { userDb.progressDao().markRead(uid,chapter,System.currentTimeMillis()) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { status = "ثبت پیشرفت ناموفق بود." }
                        finally { saving=false }
                    }
                }) { Text(if(progress?.completed == true) "مطالعه شد" else if (row.status == "verified") "تکمیل مطالعه" else "خواندم (شخصی)") }
            }
            if(status.isNotBlank()) Text(status,style=MaterialTheme.typography.bodySmall)
        }
        items(blocks,key={it.key}) { p ->
            val highlight = when(anchors[p.key]) {
                "yellow" -> Color(0xFFFFE08A)
                "green" -> Color(0xFFBDE6CA)
                "blue" -> Color(0xFFC5DFFF)
                else -> Color.Unspecified
            }
            val colorText = if (highlight != Color.Unspecified) Color(0xFF16221F) else MaterialTheme.colorScheme.onSurface
            Surface(color=if(highlight == Color.Unspecified) MaterialTheme.colorScheme.surface else highlight,shape=MaterialTheme.shapes.small) {
                Column(Modifier.fillMaxWidth().padding(8.dp)) {
                    SelectionContainer {
                        if (p.code) CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Text(p.text,color=colorText,style=MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Ltr))
                        } else Text(p.text,color=colorText,style=MaterialTheme.typography.bodyLarge)
                    }
                    Row {
                        TextButton(onClick={ notePassage=p;noteText="";color="yellow";noteOpen=true }) { Text("هایلایت / نکته") }
                        
                    }
                    if(p.code) CommandActions(p.text,"change","متن آموزشی را قبل از استفاده بررسی کنید.")
                }
            }
        }
        if (field) item("field-guide") { ScenarioReveal(detail, null) }
        if (row.kind == "reference" && !field) {
            val commands = detail.data.array("commands").map { it.asJsonObject }
            items(commands.size,key={"command-" + it}) { index ->
                val command = commands[index]
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(command.requiredText("shell"),fontWeight=FontWeight.Bold)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            SelectionContainer { Text(command.requiredText("text"),style=MaterialTheme.typography.bodyMedium.copy(textDirection=TextDirection.Ltr)) }
                        }
                        CommandActions(command.requiredText("text"),detail.data.requiredText("risk"),detail.data.text("warning"))
                    }
                }
            }
            item("related") {
                val lab = detail.data.text("lab")
                val asset = detail.data.text("asset")
                if (lab.isNotBlank()) TextButton(onClick={ onOpen("asset:reference/labs/" + lab) }) { Text("فایل آزمایشگاه مرتبط") }
                if (asset.isNotBlank()) TextButton(onClick={ onOpen("asset:reference/labs/" + asset) }) { Text("پیوست مرتبط") }
                detail.data.getAsJsonArray("references")?.forEach { ref ->
                    if(ref.isJsonPrimitive) SelectionContainer { Text(ref.asString,style=MaterialTheme.typography.bodySmall) }
                }
            }
        }
        if (row.kind == "tip") item("lesson_link") {
            TextButton(onClick={onOpen(detail.data.requiredText("lesson_id"))}) { Text("درس مرتبط") }
        }
        if (row.kind in setOf("question","scenario")) {
            val questions = if (row.kind == "question") listOf(detail.data) else detail.data.array("questions").map { it.asJsonObject }
            items(questions.size,key={"question-" + it}) { index ->
                LibraryPractice(uid,index,questions[index],userDb)
            }
            if (row.kind == "scenario") item("analysis") {
                val linked by produceState<LibraryDetail?>(null, snapshot.key, row.id) {
                    try { value = store.scenarioReference(snapshot, row) }
                    catch (e: CancellationException) { throw e }
                    catch (_: Exception) { value = null }
                }
                ScenarioReveal(detail, linked)
            }
        }
        if (row.kind in setOf("asset","lab_package")) item("asset_save") {
            Text("پیوست اصلی؛ اجرای خودکار و WebView غیرفعال است.")
            Button(enabled=!saving,onClick={ fileWriter.launch(detail.data.requiredText("name")) }) { Text("ذخیره فایل") }
        }
        if(notes.isNotEmpty()) item("annotations") {
            Text("یادداشت‌ها و حاشیه‌ها",style=MaterialTheme.typography.titleMedium)
            notes.take(100).forEach { n -> Text(n.body,style=MaterialTheme.typography.bodySmall); HorizontalDivider() }
        }
    }
}
@Composable
private fun LibraryPractice(uid: String,index: Int,question: JsonObject,userDb: UserDatabase) {
    val options = question.array("options").map { it.asString }
    val correct = question.integer("correct_index")
    val token = libraryHash(question.toString().toByteArray()) + ":"
    val scope = rememberCoroutineScope()
    val saved by remember(uid,index,userDb) { userDb.labQuestionResponseDao().observeLibraryAnswer(uid,index) }.collectAsStateWithLifecycle(initialValue=null)
    val stored = saved?.answer?.takeIf { it.startsWith(token) }?.removePrefix(token)?.toIntOrNull()?.takeIf { it in options.indices }
    var chosen by rememberSaveable(token,index) { mutableIntStateOf(-1) }
    var checked by rememberSaveable(token,index) { mutableStateOf(false) }
    var retrying by rememberSaveable(token,index) { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var warning by remember { mutableStateOf("") }
    val effective = if(chosen >= 0) chosen else if (retrying) -1 else stored ?: -1
    val revealed = checked || (!retrying && chosen < 0 && stored != null)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
            Text(question.requiredText("question"),fontWeight=FontWeight.Bold)
            options.forEachIndexed { i,option ->
                Row {
                    RadioButton(selected=effective == i,onClick={ chosen=i;checked=false },enabled=!busy)
                    Text(option,Modifier.padding(top=12.dp).weight(1f))
                }
            }
            Button(enabled=effective in options.indices && !busy,onClick={
                busy=true
                scope.launch {
                    try {
                        userDb.labQuestionResponseDao().upsert(LabQuestionResponseEntity(uid,index,token + effective))
                        retrying=false
                        checked=true
                    } catch (e: CancellationException) { throw e }
                    catch (_: Exception) { warning="ثبت پاسخ ناموفق بود." }
                    finally { busy=false }
                }
            }) { Text("بررسی پاسخ") }
            if(revealed) {
                Text(if(effective == correct) "پاسخ درست" else "پاسخ صحیح: " + options[correct])
                Text(question.requiredText("explanation"))
                TextButton(enabled=!busy,onClick={ chosen=-1; checked=false; retrying=true; warning="" }) { Text("تمرین دوباره") }
            }
            if(warning.isNotBlank()) Text(warning)
            Text("تمرین آموزشی؛ بدون ارتقای وضعیت علمی یا ورود به آزمون رسمی.",style=MaterialTheme.typography.labelSmall)
        }
    }
}

internal fun libraryCanMarkRead(kind: String): Boolean = kind in setOf(
    "lesson", "case", "tip", "reference", "command", "diagram"
)

@Composable
private fun OfflineExam(store: MobileLibraryStore, active: LibrarySnapshot, node: String, exit: () -> Unit) {
    val context=LocalContext.current
    val prefs=remember { context.getSharedPreferences("offline_exam_v1",0) }
    val key=active.digest
    val scope=rememberCoroutineScope()
    var ids by remember(key) { mutableStateOf(prefs.getString(key,"").orEmpty().split("\n").filter { it.isNotBlank() }) }
    var index by remember(key) { mutableIntStateOf(prefs.getInt(key+"-index",0).coerceIn(0,maxOf(0,ids.lastIndex))) }
    var answers by remember(key) { mutableStateOf(prefs.getString(key+"-answers","").orEmpty().split(",").mapNotNull { it.toIntOrNull() }.takeIf { it.size==ids.size } ?: List(ids.size){-1}) }
    var done by remember(key) { mutableStateOf(prefs.getBoolean(key+"-done",false)) }
    var score by remember(key) { mutableIntStateOf(prefs.getInt(key+"-score",0)) }
    var size by remember { mutableIntStateOf(20) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    fun save() {
        prefs.edit().putString(key,ids.joinToString("\n")).putInt(key+"-index",index)
            .putString(key+"-answers",answers.joinToString(",")).putBoolean(key+"-done",done).putInt(key+"-score",score).apply()
    }
    fun start(chapter:String,radio:Boolean) {
        busy=true
        scope.launch {
            try {
                val list=store.examIds(active,chapter,radio,size)
                if(list.isEmpty()) message="این فصل سؤال مستقیم ندارد. آزمون کل بانک را انتخاب کن."
                else { ids=list;index=0;answers=List(list.size){-1};score=0;done=false;message="";save() }
            } finally { busy=false }
        }
    }
    BackHandler { exit() }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        TextButton(onClick=exit) { Text("بازگشت به دانشنامه") }
        Text("آزمون آفلاین", style=MaterialTheme.typography.headlineSmall)
        if(message.isNotEmpty()) Text(message)
        if(ids.isEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState())) {
                for(n in listOf(10,20,30,50,100)) FilterChip(selected=size==n,onClick={size=n},label={Text("$n سؤال")})
            }
            Button(enabled=!busy,onClick={start("",false)}) { Text("همه پرسش‌های تأییدشده") }
            if(node.isNotEmpty()) OutlinedButton(enabled=!busy,onClick={start(node,false)}) { Text("فصل انتخابی") }
            OutlinedButton(enabled=!busy,onClick={start("",true)}) { Text("وایرلس") }
            Text(prefs.getString("history","").orEmpty())
        } else {
            if(done) Text("نتیجه  $score از "+ids.size,style=MaterialTheme.typography.titleLarge)
            Text("سؤال "+(index+1)+" از "+ids.size+" · پاسخ داده شده "+answers.count { it>=0 })
            val id=ids[index]
            androidx.compose.runtime.key(id) {
                val detail by produceState<LibraryDetail?>(null,id) { value=store.detail(active,id) }
                detail?.data?.let { q ->
                    Text(q.requiredText("question"))
                    q.array("options").forEachIndexed { i,o ->
                        OutlinedButton(modifier=Modifier.fillMaxWidth(),enabled=!done && !busy,onClick={
                            answers=answers.mapIndexed { pos,v -> if(pos==index)i else v };save()
                        }) { Text((if(answers[index]==i)"● " else "○ ")+o.asString) }
                    }
                    if(done) {
                        val correct=q.integer("correct_index")
                        Text("گزینه صحیح "+(correct+1)+" · "+q.array("options")[correct].asString)
                        Text(q.requiredText("explanation"))
                    }
                }
            }
            Row {
                TextButton(enabled=index>0 && !busy,onClick={index--;save()}) { Text("قبلی") }
                TextButton(enabled=index<ids.lastIndex && !busy,onClick={index++;save()}) { Text("بعدی") }
            }
            if(!done) Button(enabled=!busy,onClick={
                busy=true
                scope.launch {
                    try {
                        var total=0
                        for(i in ids.indices) if(answers[i]==checkNotNull(store.detail(active,ids[i])).data.integer("correct_index")) total++
                        score=total;done=true;index=0;save()
                        val history=java.util.Date().toString()+"  "+score+"/"+ids.size+"\n"+prefs.getString("history","").orEmpty()
                        prefs.edit().putString("history",history.lines().take(20).joinToString("\n")).apply()
                    } finally { busy=false }
                }
            }) { Text("پایان و تصحیح با احتساب سؤال‌های بی‌پاسخ") }
            else Button(onClick={ids=emptyList();answers=emptyList();index=0;done=false;save()}) { Text("آزمون تازه") }
        }
    }
}
private const val OFFLINE_HOST = "mindunlock-assets.invalid"
private const val OFFLINE_PATH = "/windows-tools/"
private const val OFFLINE_CSP = "default-src 'self'; script-src 'self' 'unsafe-inline'; style-src 'self' 'unsafe-inline'; img-src 'self' data:; connect-src 'self'; object-src 'none'; frame-src 'none'; form-action 'none'; base-uri 'none'"

private fun offlineAsset(uri: android.net.Uri): String? {
    if (uri.scheme != "https" || uri.host != OFFLINE_HOST || uri.port != -1) return null
    val path = uri.path ?: return null
    if (!path.startsWith(OFFLINE_PATH)) return null
    val relative = path.removePrefix("/")
    if (relative.split('/').any { !it.matches(Regex("[A-Za-z0-9._-]+")) || it == "." || it == ".." }) return null
    return relative
}

@Composable
private fun WindowsOfflineTools(onClose: () -> Unit) {
    var browser by remember { mutableStateOf<android.webkit.WebView?>(null) }
    fun back() {
        browser?.takeIf { it.canGoBack() }?.goBack() ?: onClose()
    }
    BackHandler { back() }
    Column(Modifier.fillMaxSize()) {
        Row {
            TextButton(onClick = ::back) { Text("بازگشت") }
            TextButton(onClick = onClose) { Text("دانشنامه") }
        }
        androidx.compose.ui.viewinterop.AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { context ->
                android.webkit.WebView(context).apply {
                    browser = this
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.blockNetworkLoads = true
                    settings.setSupportMultipleWindows(false)
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    webViewClient = object : android.webkit.WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: android.webkit.WebView, request: android.webkit.WebResourceRequest
                        ): Boolean = offlineAsset(request.url) == null

                        override fun shouldInterceptRequest(
                            view: android.webkit.WebView, request: android.webkit.WebResourceRequest
                        ): android.webkit.WebResourceResponse {
                            val path = offlineAsset(request.url)
                            val mime = when (path?.substringAfterLast('.')) {
                                "html" -> "text/html"
                                "css" -> "text/css"
                                "js" -> "application/javascript"
                                "json" -> "application/json"
                                "txt", "sql", "csv" -> "text/plain"
                                "png" -> "image/png"
                                "svg" -> "image/svg+xml"
                                "pcap" -> "application/octet-stream"
                                else -> null
                            }
                            if (path != null && mime != null && request.method == "GET") {
                                try {
                                    val stream = context.assets.open(path)
                                    return android.webkit.WebResourceResponse(
                                        mime, "UTF-8", 200, "OK",
                                        mapOf("Content-Security-Policy" to OFFLINE_CSP, "X-Content-Type-Options" to "nosniff"),
                                        stream
                                    )
                                } catch (_: java.io.IOException) { /* Fall through to the local missing-file response. */ }
                            }
                            return android.webkit.WebResourceResponse(
                                "text/plain", "UTF-8", 404, "Not Found", emptyMap(),
                                "این صفحه در بسته آفلاین موجود نیست.".byteInputStream()
                            )
                        }
                    }
                    loadUrl("https://$OFFLINE_HOST${OFFLINE_PATH}index.html")
                }
            },
            onReset = null,
            onRelease = { view ->
                view.stopLoading()
                view.destroy()
                browser = null
            }
        )
    }
}

private val relatedWindowsTopics = listOf(
    "مانیتورینگ و لاگ" to "path-21ddec33ab7f80105e716ad5",
    "عملیات امنیت و جرم‌یابی" to "path-cc7bcd791e0ec9b308237bc0",
    "ارزیابی مجاز کنترل‌ها" to "path-bd18e31f797f252c05a5add4",
    "امنیت زیرساخت" to "path-dd037d9f8126cfc2bdcae44a",
    "اتوماسیون زیرساخت" to "path-489a36a2c4b607b4bd1e04c6",
    "تلفن و ارتباطات یکپارچه" to "path-bbf7e0fb51456f3d84a916a1",
    "برنامه‌نویسی و اسکریپت" to "path-3332a99dab42a5f1859f3f71",
    "مبانی بانک اطلاعاتی" to "path-5e7686d7c4b71915ef9797c2"
)
