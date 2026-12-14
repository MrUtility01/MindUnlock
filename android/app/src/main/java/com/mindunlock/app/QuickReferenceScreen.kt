package com.mindunlock.app
import android.content.SharedPreferences
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import java.time.LocalDate

@Composable
fun QuickReferenceScreen(preferences: SharedPreferences) {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    var onlySaved by rememberSaveable { mutableStateOf(false) }
    var compact by rememberSaveable { mutableStateOf(true) }
    var menu by remember { mutableStateOf(false) }
    var openId by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<String>()) }
    var compare by rememberSaveable { mutableStateOf(false) }
    var favorites by remember(preferences) { mutableStateOf(preferences.getStringSet(QuickReference.FAVORITES_KEY, emptySet()).orEmpty().toSet()) }
    val clipboard = LocalClipboardManager.current
    val daily = remember { QuickReference.daily(LocalDate.now().toEpochDay()) }
    var results by remember { mutableStateOf<List<ReferenceCard>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    val listState = rememberLazyListState()
    LaunchedEffect(query, group, onlySaved, favorites) {
        loading = true
        if (query.isNotBlank()) delay(120)
        results = withContext(Dispatchers.Default) { QuickReference.search(query, group, if (onlySaved) favorites else null) }
        listState.scrollToItem(0)
        loading = false
    }
    fun toggleFavorite(id: String) {
        val next = if (id in favorites) favorites - id else favorites + id
        preferences.edit().putStringSet(QuickReference.FAVORITES_KEY, next).apply()
        favorites = next
    }
    if (compare) {
        AlertDialog(onDismissRequest = { compare = false }, title = { Text("مقایسه مرجع‌ها") }, text = {
            LazyColumn(Modifier.heightIn(max = 440.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items(QuickReference.comparison(selected), key = { it.id }) { card ->
                    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(card.title, fontWeight = FontWeight.Bold)
                        Text(card.shell, style = MaterialTheme.typography.labelMedium)
                        ReferenceCode(card.command)
                        Text(card.verification)
                        Text(card.caution, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { clipboard.setText(AnnotatedString(card.command)) }) { Text("کپی") }
                        HorizontalDivider()
                    }
                }
            }
        }, confirmButton = { TextButton(onClick = { compare = false }) { Text("بستن") } })
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(value = query, onValueChange = { query = it.take(160) }, label = { Text("عنوان، دستور، خطا یا ابزار") }, modifier = Modifier.fillMaxWidth(), singleLine = true,
            trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("پاک") } })
        Box(Modifier.fillMaxWidth()) {
            OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) { Text(group.ifEmpty { "همه دسته‌ها" }) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("همه دسته‌ها") }, onClick = { group = ""; menu = false })
                QuickReference.groups.forEach { (g, n) -> DropdownMenuItem(text = { Text(g + " · " + PersianDate.toPersianDigits(n.toString())) }, onClick = { group = g; menu = false }) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = onlySaved, onClick = { onlySaved = !onlySaved }, label = { Text("منتخب‌ها") })
            FilterChip(selected = compact, onClick = { compact = !compact }, label = { Text("فشرده") })
        }
        if (selected.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { compare = true }, enabled = selected.size >= 2, modifier = Modifier.weight(1f)) { Text("مقایسه " + PersianDate.toPersianDigits(selected.size.toString()) + " / ۴") }
            TextButton(onClick = { selected = arrayListOf() }) { Text("لغو انتخاب") }
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        else Text(PersianDate.toPersianDigits(results.size.toString()) + " کارت · آفلاین · بدون اجرای دستور", style = MaterialTheme.typography.labelMedium)
        LazyColumn(state = listState, modifier = Modifier.weight(1f), contentPadding = PaddingValues(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (query.isBlank() && group.isBlank() && !onlySaved) item(key = "daily-header") {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text("مرجع روز · انتخاب از بانک محلی", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(daily.title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        ReferenceCode(daily.command)
                        Text(daily.verification, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        Text(daily.caution, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        TextButton(onClick = { clipboard.setText(AnnotatedString(daily.command)) }) { Text("کپی دستور") }
                    }
                }
            }
            if (!loading && results.isEmpty()) item { Text("موردی پیدا نشد؛ فیلتر یا عبارت را تغییر بده.", modifier = Modifier.padding(12.dp)) }
            items(results, key = { it.id }) { card ->
                val expanded = !compact || openId == card.id
                OutlinedCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(card.group + " · " + card.shell, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(card.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        ReferenceCode(card.command)
                        if (expanded) {
                            Text("بررسی: " + card.verification)
                            Text("احتیاط: " + card.caution, style = MaterialTheme.typography.bodySmall)
                            Text("مستندات پیشنهادی؛ اجرا روی تجهیزات تأیید نشده است.", style = MaterialTheme.typography.labelSmall)
                            TextButton(onClick = { clipboard.setText(AnnotatedString(card.source)) }) { Text("کپی نشانی مستندات") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(onClick = { clipboard.setText(AnnotatedString(card.command)) }) { Text("کپی") }
                            TextButton(onClick = { toggleFavorite(card.id) }) { Text(if (card.id in favorites) "حذف منتخب" else "ذخیره") }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (compact) TextButton(onClick = { openId = if (expanded) "" else card.id }) { Text(if (expanded) "بستن" else "جزئیات") }
                            FilterChip(selected = card.id in selected, enabled = card.id in selected || selected.size < 4, onClick = {
                                selected = ArrayList(if (card.id in selected) selected - card.id else selected + card.id)
                            }, label = { Text("مقایسه") })
                        }
                    }
                }
            }
            item { Text("منتخب‌ها محلی‌اند و هنوز در فایل پشتیبان JSON وارد نمی‌شوند. هیچ دستور یا فیلتر به‌طور خودکار اجرا نمی‌شود.", style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
internal fun ReferenceCode(command: String) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.small) {
            Text(command, modifier = Modifier.padding(10.dp), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodyMedium)
        }
    }
}
