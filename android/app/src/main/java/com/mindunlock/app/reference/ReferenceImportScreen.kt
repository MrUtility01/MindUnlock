package com.mindunlock.app.reference

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mindunlock.app.PersianDate
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal fun fa(value: Int) = PersianDate.toPersianDigits(value.toString())

@Composable
internal fun ReferenceImportScreen(store: ReferenceStore, onClose: () -> Unit, onImported: (ImportResult) -> Unit) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var uri by remember { mutableStateOf<Uri?>(null) }
    var preview by remember { mutableStateOf<ReferencePreview?>(null) }
    var job by remember { mutableStateOf<Job?>(null) }
    // Never persist a provider capability, untrusted document body or stale confirmation.
    var hadSelection by rememberSaveable { mutableStateOf(false) }
    var message by remember {
        mutableStateOf(if (hadSelection) "برای بررسی دوباره، فایل را انتخاب کنید. نتیجهٔ ورود قبلی را در بانک ببینید." else "")
    }
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirm by remember { mutableStateOf(false) }
    val list = rememberLazyListState()
    fun open(value: Uri) = checkNotNull(resolver.openInputStream(value))
    fun operation(action: suspend () -> Unit) {
        message = ""
        job = scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                message = "عملیات متوقف شد. نتیجه را در بانک مرجع بررسی کنید."
                throw cancelled
            } catch (_: java.io.IOException) {
                message = "فایل خوانده نشد. ساختار JSON و کدگذاری UTF-8 را بررسی کنید."
            } catch (e: IllegalArgumentException) {
                message = e.message?.takeIf { it.any { c -> c in '\u0600'..'\u06ff' } } ?: "فایل معتبر نیست."
            } catch (_: Exception) {
                message = "ثبت انجام نشد. دسترسی فایل، فضای آزاد یا تضاد شناسه را بررسی کنید."
            } finally { job = null }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { value ->
        if (value != null && job == null) {
            hadSelection = true
            preview = null
            selected = emptySet()
            query = ""
            filter = ""
            uri = null
            operation {
                require(value.scheme == "content") { "فایل را از انتخابگر اسناد اندروید باز کنید." }
                val data = store.preview { open(value) }
                uri = value
                preview = data
            }
        }
    }
    BackHandler { if (job != null) job?.cancel() else onClose() }
    val data = preview
    val rows = remember(data, filter, query) {
        val term = com.mindunlock.app.QuickReference.normalize(query)
        data?.rows.orEmpty().filter {
            (filter.isEmpty() || it.risk == filter) && (term.isEmpty() ||
                term in it.searchName)
        }
    }
    LaunchedEffect(query, filter, data) { list.scrollToItem(0) }
    val newIds = remember(rows) { rows.filter { it.state == CardState.NEW }.map { it.identity.id }.toSet() }
    val counts = remember(data) { data?.rows.orEmpty().groupingBy { it.state }.eachCount() }

    if (confirm && data != null) {
        val special = data.rows.count { it.identity.id in selected && it.risk in setOf("change", "remote") }
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("ورود ${fa(selected.size)} کارت") },
            text = { Text("${fa(special)} کارت مربوط به تغییر تنظیمات یا ارتباط راه دور است. فقط متن ذخیره می‌شود. هیچ فرمان، پیوست یا پیوندی باز نمی‌شود.") },
            confirmButton = {
                Button(onClick = {
                    confirm = false
                    val input = uri ?: return@Button
                    val choice = selected
                    operation { onImported(store.importSelected(data, choice) { open(input) }) }
                }) { Text("ثبت کارت‌ها") }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("بازگشت") } }
        )
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("ورود کارت‌های ویندوز", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            TextButton(onClick = { if (job == null) onClose() else job?.cancel() }) {
                Text(if (job == null) "بازگشت" else "لغو عملیات")
            }
        }
        if (job != null) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.error)
        LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                if (data == null) {
                    Text("در پوشهٔ برنامهٔ ویندوز، فایل زیر را به گوشی منتقل کنید. فایل JSON را جداگانه انتخاب کنید. حجم مجاز تا ۵ میبی‌بایت و حداکثر ۲۰۰۰ کارت است.")
                    Spacer(Modifier.height(8.dp))
                    com.mindunlock.app.ReferenceCode("static/reference/cards.json")
                }
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) },
                    enabled = job == null, modifier = Modifier.fillMaxWidth()
                ) { Text(if (data == null) "انتخاب فایل و پیش‌نمایش" else "انتخاب فایل دیگر") }
            }
            if (data != null) {
                item {
                    Text("${sourceVersion(data.sourceDigest)} · ${fa(data.rows.size)} کارت", fontWeight = FontWeight.Bold)
                    Text("جدید ${fa(counts[CardState.NEW] ?: 0)} · موجود ${fa(counts[CardState.IDENTICAL] ?: 0)} · ناسازگار ${fa(counts[CardState.CONFLICT] ?: 0)}")
                    if (CardState.CONFLICT in counts) Text("کارت ناسازگار شناسهٔ یکسان و محتوای متفاوت دارد. نسخهٔ قبلی محفوظ می‌ماند.", color = MaterialTheme.colorScheme.error)
                    Text("تاریخ و ریسک را منبع فایل اعلام کرده است. پیش از استفاده، اعتبار محتوا را بررسی کنید.", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(query, { query = it.take(80) }, label = { Text("جست‌وجو در عنوان و دسته") },
                        singleLine = true, modifier = Modifier.fillMaxWidth())
                    RiskChips(filter) { filter = it }
                    TextButton(onClick = { selected = selected + newIds }, enabled = newIds.isNotEmpty() && job == null) {
                        Text("انتخاب همهٔ نتایج جدید (${fa(newIds.size)})")
                    }
                }
                items(rows, key = { it.identity.id }) { row ->
                    val id = row.identity.id
                    val enabled = job == null && row.state == CardState.NEW
                    fun toggle() { selected = if (id in selected) selected - id else selected + id }
                    OutlinedCard(Modifier.fillMaxWidth().clickable(enabled = enabled) { toggle() }) {
                        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = id in selected, onCheckedChange = null, enabled = enabled)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(row.title, fontWeight = FontWeight.SemiBold)
                                Text("${row.category} · ${riskNames[row.risk]}", style = MaterialTheme.typography.bodySmall)
                                when (row.state) {
                                    CardState.NEW -> Text("بازبینی منبع ${PersianDate.toPersianDigits(row.reviewed)}", style = MaterialTheme.typography.labelSmall)
                                    CardState.IDENTICAL -> Text("از قبل موجود است")
                                    CardState.CONFLICT -> Text("تضاد شناسه", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
        if (data != null) Row(verticalAlignment = Alignment.CenterVertically) {
            Button(onClick = { confirm = true }, enabled = selected.isNotEmpty() && job == null,
                modifier = Modifier.weight(1f)) { Text("ورود ${fa(selected.size)} کارت") }
            TextButton(onClick = { selected = emptySet() }, enabled = job == null) { Text("لغو انتخاب") }
        }
    }
}
