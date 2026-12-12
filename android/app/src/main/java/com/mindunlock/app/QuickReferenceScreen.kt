package com.mindunlock.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Composable
fun QuickReferenceScreen() {
    var query by rememberSaveable { mutableStateOf("") }
    var group by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val results = remember(query, group) { QuickReference.search(query, group) }
    val groups = remember { QuickReference.cards.map { it.group }.distinct().sorted() }
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("دستورهای تشخیصی آفلاین؛ فقط کپی، بدون اجرا", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(value = query, onValueChange = { query = it.take(160) }, label = { Text("جست‌وجوی عنوان، دستور یا خطا") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
        Box {
            OutlinedButton(onClick = { menu = true }) { Text(group.ifEmpty { "همه دسته‌ها" }) }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                (listOf("") + groups).forEach { g -> DropdownMenuItem(text = { Text(g.ifEmpty { "همه دسته‌ها" }) }, onClick = { group = g; menu = false }) }
            }
        }
        Text("${PersianDate.toPersianDigits(results.size.toString())} کارت · مرجع اولیه؛ اجرا روی تجهیزات تأیید نشده است", style = MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(results, key = { it.id }) { card ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(card.title, style = MaterialTheme.typography.titleMedium)
                        Text(card.shell, style = MaterialTheme.typography.labelMedium)
                        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                            Surface(color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                                Text(card.command, modifier = Modifier.padding(8.dp), fontFamily = FontFamily.Monospace)
                            }
                        }
                        Text("بررسی: " + card.verification)
                        Text("احتیاط: " + card.caution, style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { clipboard.setText(AnnotatedString(card.command)) }) { Text("کپی دستور") }
                        TextButton(onClick = { clipboard.setText(AnnotatedString(card.source)) }) { Text("کپی نشانی مستندات") }
                    }
                }
            }
        }
    }
}
