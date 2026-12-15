package com.mindunlock.app.reference

import android.content.SharedPreferences
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.mindunlock.app.PersianDate
import com.mindunlock.app.QuickReferenceScreen
import com.mindunlock.app.ReferenceCode
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.data.local.ReferenceEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.security.MessageDigest

@Composable
internal fun RiskChips(selected: String, onChange: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected.isEmpty(), { onChange("") }, label = { Text("همهٔ سطح‌ها") })
        riskNames.forEach { (key, title) ->
            FilterChip(selected == key, { onChange(key) }, label = { Text(title) })
        }
    }
}

@Composable
internal fun ReferenceScreen(
    preferences: SharedPreferences, db: AppDatabase, initialNode: String, onChapter: (String) -> Unit
) {
    val context = LocalContext.current
    val store = remember(db) { ReferenceStore(context, db) }
    val count by remember(db) { db.references().observeCount() }.collectAsStateWithLifecycle(initialValue = 0)
    var bank by rememberSaveable(initialNode) { mutableIntStateOf(if (initialNode.isBlank()) 0 else 1) }
    val learning = remember(preferences) { ReferenceLearning(preferences) }
    val scope = rememberCoroutineScope()
    var progress by remember(learning) { mutableStateOf<ReferenceState?>(null) }
    var warning by remember { mutableStateOf("") }
    LaunchedEffect(learning, bank) {
        try {
            progress = learning.snapshot()
            warning = ""
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { warning = "خواندن منتخب‌ها ناموفق بود. اطلاعات قبلی محفوظ است." }
    }
    fun toggle(id: String) {
        scope.launch {
            try {
                progress = learning.toggle(id)
                warning = ""
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { warning = "ذخیرهٔ منتخب انجام نشد. ظرفیت و فضای آزاد را بررسی کنید." }
        }
    }
    val tabs = rememberSaveableStateHolder()
    var importing by rememberSaveable { mutableStateOf(false) }
    var notice by remember { mutableStateOf("") }
    if (importing) {
        ReferenceImportScreen(store, onClose = { importing = false }) {
            importing = false
            bank = 1
            notice = "${fa(it.added)} کارت اضافه شد. ${fa(it.unchanged)} کارت از قبل موجود بود."
        }
        return
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val scale = LocalDensity.current.fontScale.coerceIn(1f, 1.5f)
        val side = maxWidth >= 760.dp && maxHeight >= 220.dp
        val rail = (166 * scale).dp
        val tabsUi: @Composable () -> Unit = {
            FilterChip(bank == 0, { bank = 0 }, label = { Text("همراه · ۴۸") })
            FilterChip(bank == 1, { bank = 1 }, label = { Text("ویندوز · ${fa(count)}") })
            FilterChip(bank == 2, { bank = 2 }, label = { Text("مرور و پشتیبان") })
        }
        if (side) {
            Column(Modifier.width(rail).fillMaxHeight().verticalScroll(rememberScrollState())
                .padding(horizontal = 10.dp).testTag("reference-side"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                tabsUi()
            }
        }
        Column(Modifier.fillMaxSize().padding(start = if (side) rail else 0.dp)) {
            if (!side) {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp)
                    .testTag("reference-top"), horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) { tabsUi() }
            }
            if (warning.isNotEmpty()) Text(warning, color = MaterialTheme.colorScheme.error)
            val current = progress
            Box(Modifier.weight(1f)) {
                tabs.SaveableStateProvider(bank) {
                    when (bank) {
                        1 -> WindowsCards(current?.favorites.orEmpty(), ::toggle, db, store, initialNode, count, notice, onChapter) {
                            importing = true
                        }
                        2 -> if (current != null) {
                            ReferencePracticeScreen(current, learning, db) { progress = it }
                        } else if (warning.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                        else -> QuickReferenceScreen(current?.favorites.orEmpty(), ::toggle)
                    }
                }
            }
        }
    }
}

@Composable
private fun WindowsCards(
    favorites: Set<String>, toggle: (String) -> Unit, db: AppDatabase, store: ReferenceStore, initialNode: String,
    count: Int, notice: String, onChapter: (String) -> Unit, onImport: () -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    var risk by rememberSaveable { mutableStateOf("") }
    var node by rememberSaveable(initialNode) { mutableStateOf(initialNode) }
    var savedOnly by rememberSaveable { mutableStateOf(false) }
    var expanded by rememberSaveable { mutableStateOf("") }
    var comparison by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var comparing by remember { mutableStateOf(false) }
    val saved = if (savedOnly) favorites else null
    var history by rememberSaveable(query, risk, node, savedOnly) { mutableStateOf(arrayListOf("")) }
    val cursor = history.last()
    val list = key(query, risk, node, savedOnly, cursor) { rememberLazyListState() }
    var page by remember(query, risk, node, saved, cursor, count) { mutableStateOf<ReferencePage?>(null) }
    var failure by remember { mutableStateOf(false) }
    LaunchedEffect(query, risk, node, saved, cursor, count) {
        if (count == 0) return@LaunchedEffect
        failure = false
        if (query.isNotBlank()) delay(180)
        try {
            page = store.page(query, risk, node, saved, cursor)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) { failure = true }
    }
    if (comparing) {
        AlertDialog(onDismissRequest = { comparing = false }, title = { Text("مقایسهٔ کارت‌ها") }, text = {
            LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                items(comparison, key = { it }) { id -> WindowsDetail(db, id, null) }
            }
        }, confirmButton = { TextButton(onClick = { comparing = false }) { Text("بستن") } })
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (count == 0) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Text("بانک ویندوز خالی است.", style = MaterialTheme.typography.titleMedium)
            Text("فایل کارت‌های مرجع را از رایانه به گوشی منتقل کنید. پس از پیش‌نمایش، کارت‌هایی را که برای مطالعهٔ آفلاین می‌خواهید انتخاب کنید.")
            ReferenceCode("static/reference/cards.json")
            Button(onClick = onImport) { Text("انتخاب فایل کارت‌ها") }
            }
            return@Column
        }
        OutlinedTextField(query, { query = it.take(160) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            label = { Text("عنوان، دستور، سیستم‌عامل، خطا یا برچسب") },
            trailingIcon = { if (query.isNotBlank()) TextButton(onClick = { query = "" }) { Text("پاک") } })
        RiskChips(risk) { risk = it }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onImport) { Text("ورود فایل") }
            FilterChip(savedOnly, { savedOnly = !savedOnly }, label = { Text("منتخب‌ها") })
            if (node.isNotEmpty()) FilterChip(true, { node = "" }, label = { Text("این سرفصل ×") })
            if (comparison.isNotEmpty()) {
                TextButton(enabled = comparison.size >= 2, onClick = { comparing = true }) {
                    Text("مقایسه ${fa(comparison.size)} / ۴")
                }
                TextButton(onClick = { comparison = arrayListOf() }) { Text("لغو انتخاب") }
            }
        }
        val visible = page
        if (failure) Text("خواندن کارت‌ها ناموفق بود.", color = MaterialTheme.colorScheme.error)
        else if (visible == null) LinearProgressIndicator(Modifier.fillMaxWidth())
        else {
            LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (notice.isNotBlank()) item { Text(notice, color = MaterialTheme.colorScheme.primary) }
                if (visible.rows.isEmpty()) item { Text("کارتی پیدا نشد. عبارت یا فیلترها را تغییر دهید.") }
                items(visible.rows, key = { it.id }) { row ->
                    OutlinedCard(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            RiskLabel(row.category, row.risk)
                            Text(row.title, fontWeight = FontWeight.SemiBold)
                            Row(Modifier.horizontalScroll(rememberScrollState()),
                                verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { expanded = if (expanded == row.id) "" else row.id }) {
                                    Text(if (expanded == row.id) "بستن کارت" else "مشاهدهٔ کارت")
                                }
                                TextButton(onClick = { toggle(row.id) }) { Text(if (row.id in favorites) "حذف منتخب" else "ذخیره") }
                                FilterChip(selected = row.id in comparison,
                                    enabled = row.id in comparison || comparison.size < 4,
                                    onClick = {
                                        comparison = ArrayList(if (row.id in comparison) comparison - row.id else comparison + row.id)
                                    }, label = { Text("مقایسه") })
                            }
                            if (expanded == row.id) WindowsDetail(db, row.id, onChapter)
                        }
                    }
                }
            }
            if (history.size > 1 || visible.hasNext) Row(Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                TextButton(enabled = history.size > 1, onClick = { if (history.size > 1) history = ArrayList(history.dropLast(1)) }) { Text("قبلی") }
                Text("صفحهٔ ${fa(history.size)}")
                TextButton(enabled = visible.hasNext, onClick = { history = ArrayList(history + visible.rows.last().id) }) { Text("بعدی") }
            }
        }
    }
}

@Composable
private fun RiskLabel(group: String, risk: String) {
    Text("$group · ${riskNames[risk] ?: "نامشخص"}", style = MaterialTheme.typography.labelLarge,
        color = if (risk == "change" || risk == "remote") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
}

private data class Detail(val entry: ReferenceEntity, val json: JsonObject)

@Composable
internal fun WindowsDetail(
    db: AppDatabase, id: String, onChapter: ((String) -> Unit)?, after: (@Composable () -> Unit)? = null
) {
    val clipboard = LocalClipboardManager.current
    val data by produceState<Result<Detail>?>(null, id) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val entry = checkNotNull(db.references().detail(id))
                check(MessageDigest.getInstance("SHA-256").digest(entry.payload.toByteArray()).referenceHex() == entry.digest)
                Detail(entry, JsonParser.parseString(entry.payload).asJsonObject)
            }
        }
    }
    if (data == null) { LinearProgressIndicator(Modifier.fillMaxWidth()); return }
    val detail = data?.getOrNull()
    if (detail == null) { Text("کارت پیدا نشد یا دادهٔ ذخیره‌شده آسیب دیده است."); return }
    val card = detail.entry
    val root = detail.json
    val record = root.getAsJsonObject("case")
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (onChapter == null) {
            RiskLabel(card.category, card.risk)
            Text(card.title, fontWeight = FontWeight.Bold)
        }
        Text(root["node_title"].asString, style = MaterialTheme.typography.bodySmall)
        Text(root["description"].asString)
        Text("هشدار منبع", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.error)
        Text(root["warning"].asString)
        for (command in root.getAsJsonArray("commands")) {
            val cmd = command.asJsonObject
            val code = cmd["text"].asString
            Text(cmd["shell"].asString, fontWeight = FontWeight.SemiBold)
            ReferenceCode(code)
            CommandActions(code, card.risk, root["warning"].asString)
        }
        Text("روش بررسی", fontWeight = FontWeight.SemiBold)
        Text(root["verification"].asString)
        if (onChapter != null) {
            var showCase by rememberSaveable(id) { mutableStateOf(false) }
            TextButton(onClick = { showCase = !showCase }) {
                Text(if (showCase) "بستن تجربهٔ عملی" else "تجربهٔ عملی و عیب‌یابی")
            }
            if (showCase) {
                for ((key, label) in listOf("symptom" to "نشانه", "environment" to "محیط", "cause" to "علت",
                    "diagnosis" to "تشخیص", "solution" to "راهکار", "verification" to "بررسی نتیجه",
                    "prevention" to "پیشگیری", "rollback" to "بازگشت", "tags" to "برچسب‌ها")) {
                    record[key]?.asString?.takeIf { it.isNotBlank() }?.let {
                        Text(label, style = MaterialTheme.typography.labelLarge)
                        Text(it)
                    }
                }
            }
            val chapter = "roadmap-" + card.nodeId
            val available by remember(db, chapter) {
                db.chapterDao().observeAvailableRoadmapIds(listOf(chapter))
            }.collectAsStateWithLifecycle(initialValue = emptyList())
            if (available.isNotEmpty()) OutlinedButton(onClick = { onChapter(chapter) }) { Text("مطالعهٔ سرفصل مرتبط") }
            else Text("درس این سرفصل هنوز به گوشی منتقل نشده است.", style = MaterialTheme.typography.bodySmall)
        }
        HorizontalDivider()
        Text("${sourceVersion(card.sourceDigest)} · بازبینی منبع ${PersianDate.toPersianDigits(card.reviewed)}",
            style = MaterialTheme.typography.labelMedium)
        Text("کارت واردشده است و صحت محتوای آن در گوشی تأیید نشده است.", style = MaterialTheme.typography.bodySmall)
        Text(root["source"].asString, style = MaterialTheme.typography.bodySmall)
        root.getAsJsonArray("references").forEach { ref ->
            TextButton(onClick = { clipboard.setText(AnnotatedString(ref.asString)) }) { Text("کپی نشانی ${ref.asString}") }
        }
        after?.invoke()
    }
}
