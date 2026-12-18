package com.mindunlock.app.reference

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import kotlinx.coroutines.*

/** Only copy text or create a plain document. Never hand a command to a launcher or shell. */
@Composable
internal fun CommandActions(command: String, risk: String? = null, warning: String = "") {
    val resolver = LocalContext.current.contentResolver
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var confirm by remember(command) { mutableStateOf<String?>(null) }
    var status by remember(command) { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val writer = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri != null && !busy) {
            busy = true
            scope.launch {
                try {
                    withContext(Dispatchers.IO) {
                        require(uri.scheme == "content")
                        ensureActive()
                        checkNotNull(resolver.openOutputStream(uri, "wt")).use { it.write(command.toByteArray()) }
                    }
                    status = "فایل متنی ذخیره شد."
                } catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { status = "ذخیرهٔ فایل کامل نشد." }
                finally { busy = false }
            }
        }
    }
    fun perform(action: String) {
        if (action == "copy") {
            clipboard.setText(AnnotatedString(command))
            status = "متن کپی شد."
        } else writer.launch("MindUnlock-command.txt")
    }
    fun request(action: String) {
        status = ""
        if (risk == "change" || risk == "remote") confirm = action else perform(action)
    }
    val action = confirm
    if (action != null) {
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text("احتیاط · ${riskNames[risk]}") },
            text = { Text("$warning\nپیش از استفاده، مقصد و مجوز تغییر را بررسی کنید.") },
            confirmButton = {
                Button(onClick = { confirm = null; perform(action) }) {
                    Text(if (action == "copy") "کپی متن" else "ذخیرهٔ متن")
                }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text("لغو") } })
    }
    Row {
        TextButton(enabled = !busy, onClick = { request("copy") }) { Text("کپی دستور") }
        TextButton(enabled = !busy, onClick = { request("save") }) { Text("دانلود کد") }
    }
    if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
}
