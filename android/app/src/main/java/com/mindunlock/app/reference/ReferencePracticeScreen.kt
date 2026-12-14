package com.mindunlock.app.reference

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mindunlock.app.PersianDate
import com.mindunlock.app.QuickReference
import com.mindunlock.app.ReferenceCode
import com.mindunlock.app.data.local.AppDatabase
import kotlinx.coroutines.*

@Composable
internal fun ReferencePracticeScreen(
    state: ReferenceState, learning: ReferenceLearning, db: AppDatabase, changed: (ReferenceState) -> Unit
) {
    val scope = rememberCoroutineScope()
    val list = rememberLazyListState()
    var refresh by remember { mutableIntStateOf(0) }
    var available by remember(db, state.favorites, refresh) { mutableStateOf<Set<String>?>(null) }
    var queue by remember(refresh, state) { mutableStateOf<ReferenceQueue?>(null) }
    var message by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var transfer by remember { mutableStateOf(false) }
    LaunchedEffect(state, refresh) {
        try {
            val cached = available
            val (present, schedule) = withContext(Dispatchers.IO) {
                val keys = cached ?: state.available(db.references())
                keys to state.queue(keys, System.currentTimeMillis())
            }
            available = present
            queue = schedule
            list.scrollToItem(0)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { message = "بررسی کارت‌های سررسیده ناموفق بود. دوباره تلاش کنید." }
    }
    val current = queue
    val id = current?.due?.firstOrNull()
    LazyColumn(Modifier.fillMaxSize().imePadding().padding(horizontal = 12.dp), state = list,
        contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("منتخب‌ها · ${fa(state.favorites.size)}", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(enabled = !busy, onClick = { transfer = !transfer }) {
                    Text(if (transfer) "بازگشت به مرور" else "پشتیبان و بازیابی")
                }
            }
            if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.primary)
        }
        if (transfer) {
            item {
                ReferenceTransfer(state, learning, busy, { busy = it }) {
                    changed(it)
                    transfer = false
                    message = "اطلاعات جدید اضافه شد و مرورهای قبلی محفوظ ماند."
                }
            }
        } else {
            item {
                if (current == null && message.isEmpty()) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (current != null) {
                    Text("آمادهٔ مرور · ${fa(current.due.size)}")
                    current.next?.let { Text("نزدیک‌ترین مرور بعدی · ${PersianDate.format(it)}") }
                    if (current.missing > 0) Text("${fa(current.missing)} کارت پس از ورود فایل ویندوز به مرور اضافه می‌شود.")
                    if (state.favorites.isEmpty()) Text("با دکمهٔ «ذخیره» کنار کارت‌های همراه یا ویندوز، آن‌ها را برای مرور انتخاب کنید.")
                    else if (id == null) Text("اکنون کارتی برای مرور ندارید.")
                }
                TextButton(enabled = !busy, onClick = { message = ""; refresh++ }) { Text("تازه‌سازی صف") }
            }
            if (id != null) item(key = id) {
                ReviewQuestion(db, id, busy) { rating ->
                    if (!busy) {
                        busy = true
                        scope.launch {
                            try {
                                val result = learning.rate(id, rating, System.currentTimeMillis())
                                changed(result)
                                val due = result.reviews.getValue(id).dueAt
                                message = "مرور بعدی این کارت · ${PersianDate.format(due)}"
                            } catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { message = "ثبت مرور انجام نشد. صف را تازه کنید." }
                            finally { busy = false }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReviewQuestion(db: AppDatabase, id: String, busy: Boolean, rate: (Int) -> Unit) {
    val builtin = remember(id) { QuickReference.cards.find { it.id == id } }
    val title by produceState<String?>(builtin?.title, id) {
        if (builtin == null) {
            value = try { db.references().title(id).orEmpty() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { "" }
        }
    }
    var reveal by remember(id) { mutableStateOf(false) }
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (title == null) { LinearProgressIndicator(); return@Column }
            if (title.isNullOrBlank()) { Text("کارت پیدا نشد. صف را تازه کنید."); return@Column }
            Text(title.orEmpty(), style = MaterialTheme.typography.titleMedium)
            Text("روش انجام و بررسی نتیجه را به یاد بیاورید.")
            if (!reveal) {
                Button(onClick = { reveal = true }) { Text("نمایش پاسخ") }
            } else if (builtin != null) {
                Text(builtin.shell)
                ReferenceCode(builtin.command)
                Text(builtin.verification)
                Text(builtin.caution)
                RatingButtons(busy, rate)
            } else {
                WindowsDetail(db, id, null) { RatingButtons(busy, rate) }
            }
        }
    }
}

@Composable
private fun RatingButtons(busy: Boolean, rate: (Int) -> Unit) {
    Text("پاسخ را چقدر به یاد داشتید؟", fontWeight = FontWeight.SemiBold)
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        listOf(1 to "دوباره", 3 to "سخت", 4 to "خوب", 5 to "آسان").forEach { (value, label) ->
            OutlinedButton(enabled = !busy, onClick = { rate(value) }) { Text(label) }
        }
    }
}

@Composable
private fun ReferenceTransfer(
    state: ReferenceState, learning: ReferenceLearning, busy: Boolean,
    setBusy: (Boolean) -> Unit, merged: (ReferenceState) -> Unit
) {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var password by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<ReferenceState?>(null) }
    var status by remember { mutableStateOf("") }
    fun perform(action: suspend () -> Unit) {
        if (busy) return
        setBusy(true)
        status = ""
        scope.launch {
            try { action() }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                status = "عملیات کامل نشد. رمز، نوع فایل، دسترسی، ظرفیت و فضای آزاد را بررسی کنید."
            } finally { setBusy(false) }
        }
    }
    fun transferFile(uri: android.net.Uri?, writing: Boolean) {
        if (uri == null) { password = ""; return }
        if (password.length !in 8..128) { status = "رمز را دوباره وارد کنید."; return }
        perform {
            val secret = password.toCharArray()
            password = ""
            try {
                val incoming = withContext(Dispatchers.IO) {
                    require(uri.scheme == "content")
                    if (writing) {
                        val bytes = ReferenceBackup.encrypt(learning.snapshot(), secret)
                        ensureActive()
                        checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(bytes) }
                        null
                    } else {
                        checkNotNull(resolver.openInputStream(uri)).use { ReferenceBackup.decrypt(it, secret) }
                    }
                }
                pending = incoming
                if (writing) status = "پشتیبان رمزگذاری‌شدهٔ مرجع ذخیره شد."
            } finally { secret.fill(Char.MIN_VALUE) }
        }
    }
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) {
        transferFile(it, true)
    }
    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { transferFile(it, false) }
    val candidate = pending
    if (candidate != null) {
        val added = remember(candidate, state) { (candidate.favorites - state.favorites).size }
        val fresh = remember(candidate, state) { (candidate.reviews.keys - state.reviews.keys).size }
        AlertDialog(onDismissRequest = { pending = null }, title = { Text("ادغام با اطلاعات گوشی") },
            text = { Text("${fa(added)} منتخب و ${fa(fresh)} زمان مرور تازه اضافه می‌شود. هیچ موردی حذف نمی‌شود. زمان مرور فعلی گوشی اولویت دارد.") },
            confirmButton = {
                Button(onClick = {
                    pending = null
                    perform { merged(learning.merge(candidate)) }
                }) { Text("تأیید ادغام") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("لغو") } })
    }
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("انتقال منتخب‌ها و سوابق مرور", style = MaterialTheme.typography.titleMedium)
        Text("این فایل جدا از پشتیبان شخصی است و فقط شناسه‌ها و زمان مرور را دارد. خود فایل کارت‌های ویندوز را هم نگه دارید.")
        Text("رمز را در جای امن نگه دارید. بدون آن بازیابی ممکن نیست.", color = MaterialTheme.colorScheme.error)
        Text("${fa(state.favorites.size)} منتخب و ${fa(state.reviews.size)} سابقهٔ مرور")
        OutlinedTextField(password, { password = it }, modifier = Modifier.fillMaxWidth(),
            label = { Text("گذرواژهٔ فایل · ۸ تا ۱۲۸ نویسه") }, isError = password.length > 128, singleLine = true,
            enabled = !busy, visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password))
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status)
        Button(enabled = !busy && password.length in 8..128, modifier = Modifier.fillMaxWidth(),
            onClick = { save.launch("MindUnlock-Reference-v1.json") }) { Text("ذخیرهٔ پشتیبان رمزگذاری‌شده") }
        OutlinedButton(enabled = !busy && password.length in 8..128, modifier = Modifier.fillMaxWidth(),
            onClick = { open.launch(arrayOf("application/json","application/octet-stream","text/plain")) }) {
            Text("انتخاب فایل و پیش‌نمایش بازیابی")
        }
    }
}
