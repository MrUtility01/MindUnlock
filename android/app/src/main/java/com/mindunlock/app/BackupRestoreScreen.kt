package com.mindunlock.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mindunlock.app.data.local.UserDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Composable
fun BackupRestoreScreen(userDb: UserDatabase) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("پشتیبان‌گیری رمزگذاری‌شده با گذرواژه توصیه می‌شود.") }
    var backupPassword by remember { mutableStateOf("") }
    var encryptBackups by remember { mutableStateOf(true) }
    var pending by remember { mutableStateOf<UserDataBackupDocument?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null && !busy) {
            scope.launch {
                busy = true
                status = "در حال آماده‌سازی پشتیبان..."
                try {
                    require(!encryptBackups || backupPassword.length >= 8) { "برای پشتیبان رمزگذاری‌شده، گذرواژه حداقل ۸ نویسه‌ای وارد کن." }
                    val encrypted = encryptBackups
                    val password = backupPassword.toCharArray()
                    backupPassword = ""
                    val size = try {
                        withContext(Dispatchers.IO) {
                            val plain = UserDataBackupManager.export(context, userDb)
                            val text = if (encrypted) UserDataBackupCodec.encrypt(plain, password) else plain
                            val bytes = text.toByteArray(Charsets.UTF_8)
                            require(bytes.size <= BackupSnapshot.MAX_BYTES) { "حجم پشتیبان از حد قابل بازیابی بیشتر است." }
                            ensureActive()
                            context.contentResolver.openOutputStream(uri, "wt")?.use { output ->
                                output.write(bytes)
                                output.flush()
                            } ?: error("فایل مقصد باز نشد.")
                            bytes.size
                        }
                    } finally {
                        password.fill(Char.MIN_VALUE)
                    }
                    status = PersianDate.toPersianDigits("پشتیبان ذخیره شد. حجم فایل ${size / 1024} کیلوبایت است.")
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    status = "ساخت پشتیبان ناموفق بود: ${error.message ?: "خطای نامشخص"}"
                } finally {
                    busy = false
                }
            }
        }
    }

    val markdownExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null && !busy) {
            scope.launch {
                busy = true
                status = "در حال آماده‌سازی خروجی Markdown..."
                try {
                    val written = withContext(Dispatchers.IO) {
                        val markdown = UserDataMarkdownExporter.export(context, userDb)
                        context.contentResolver.openOutputStream(uri, "w")?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                            writer.write(markdown)
                            writer.flush()
                            true
                        } ?: false
                    }
                    status = if (written) "خروجی Markdown با موفقیت ذخیره شد."
                    else "امکان نوشتن فایل Markdown وجود نداشت."
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    status = "ساخت خروجی Markdown ناموفق بود: ${error.message ?: "خطای نامشخص"}"
                } finally {
                    busy = false
                }
            }
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && !busy) {
            scope.launch {
                busy = true
                status = "در حال بررسی فایل پشتیبان..."
                try {
                    val password = backupPassword.toCharArray()
                    backupPassword = ""
                    val decoded = try {
                        withContext(Dispatchers.IO) {
                            val json = context.contentResolver.openInputStream(uri)?.use { input ->
                                val output = java.io.ByteArrayOutputStream()
                                val buffer = ByteArray(16384)
                                while (true) {
                                    ensureActive()
                                    val count = input.read(buffer)
                                    if (count < 0) break
                                    require(count > 0 && output.size() + count <= BackupSnapshot.MAX_BYTES) {
                                        "حداکثر حجم فایل پشتیبان ۲۵ مگابایت است."
                                    }
                                    output.write(buffer, 0, count)
                                }
                                Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(output.toByteArray())).toString()
                            } ?: error("فایل قابل خواندن نیست.")
                            val plain = UserDataBackupCodec.decryptIfEncrypted(json, password)
                            ensureActive()
                            UserDataBackupCodec.decode(plain)
                        }
                    } finally {
                        password.fill(Char.MIN_VALUE)
                    }
                    require(decoded.payload.totalRecords > 0) { "فایل معتبر است اما هیچ رکورد شخصی ندارد؛ برای جلوگیری از پاک‌شدن ناخواسته، بازیابی خالی مجاز نیست." }
                    pending = decoded
                    status = "فایل معتبر است. پیش از بازیابی، اطلاعات فعلی به‌صورت خودکار در پوشه خصوصی برنامه پشتیبان‌گیری می‌شود."
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    status = "فایل پشتیبان رد شد: ${error.message ?: "خطای نامشخص"}"
                } finally {
                    busy = false
                }
            }
        }
    }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("پشتیبان‌گیری و بازیابی", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("اطلاعات شخصی روی دستگاه نگهداری می‌شوند. برای انتقال به گوشی دیگر یا جلوگیری از ازدست‌رفتن اطلاعات، یک فایل پشتیبان JSON بساز.", style = MaterialTheme.typography.bodyMedium)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("موارد داخل پشتیبان", fontWeight = FontWeight.SemiBold)
                Text("• پیشرفت، پاسخ‌ها و زمان‌بندی مرور")
                Text("• یادداشت‌ها و نشانک‌ها")
                Text("• کارها و برنامه‌ریز")
                Text("• صندوق ورودی و دفتر روزانه")
                Text("• موضوعات برای بعد")
                Text("• وضعیت چک‌لیست آزمایشگاه‌ها")
                Text("• تاریخچه جلسه‌های یادگیری")
                Text("• گره‌ها و ارتباط‌های نقشه ذهنی / گراف دانش")
                Text("• در حالت رمزگذاری، فایل با AES-256-GCM و گذرواژه‌ای که تعیین می‌کنی محافظت می‌شود.")
            }
        }
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("موارد خارج از پشتیبان", fontWeight = FontWeight.SemiBold)
                Text("• کتابخانه محتوای آموزشی و فایل فصل‌ها؛ این محتوا از منبع همگام‌سازی دوباره دریافت می‌شود.")
                Text("• فایل‌های حافظهٔ موقت.")
                Text("• منتخب‌های بانک مرجع روی همین دستگاه می‌مانند و با پشتیبان نسخهٔ ۳ منتقل نمی‌شوند.")
                Text("• تنظیمات برنامه، رمز قفل و اطلاعات اتصال.")
                Text("این جداسازی مانع انتقال ناخواسته تنظیمات حساس یا فایل‌های حجیم می‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Button(
            onClick = { exportLauncher.launch("MindUnlock-backup-${System.currentTimeMillis()}.json") },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (busy) "لطفاً صبر کن..." else "ساخت و ذخیره فایل پشتیبان") }
        OutlinedButton(
            onClick = { markdownExportLauncher.launch("MindUnlock-export-${System.currentTimeMillis()}.md") },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("خروجی خوانای Markdown") }
        OutlinedButton(
            onClick = { importLauncher.launch(arrayOf("application/json", "text/json", "text/plain", "application/octet-stream")) },
            enabled = !busy,
            modifier = Modifier.fillMaxWidth()
        ) { Text("انتخاب فایل و بررسی پشتیبان") }
        Text(status, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Checkbox(checked = encryptBackups, enabled = !busy, onCheckedChange = { encryptBackups = it })
            Column(Modifier.weight(1f)) {
                Text("رمزگذاری فایل پشتیبان", fontWeight = FontWeight.SemiBold)
                Text("پیشنهاد می‌شود روشن بماند.", style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedTextField(
            value = backupPassword,
            enabled = !busy,
            onValueChange = { backupPassword = it },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("گذرواژه پشتیبان") },
            supportingText = { Text("حداقل ۸ نویسه؛ برای بازیابی همین گذرواژه را لازم داری.") },
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation(),
            singleLine = true
        )
        Text(
            if (encryptBackups) "رمزگذاری فعال: AES-256-GCM با مشتق‌سازی کلید PBKDF2-HMAC-SHA256. گذرواژه در فایل ذخیره نمی‌شود؛ فراموش‌کردن آن یعنی بازیابی فایل ممکن نیست."
            else "هشدار: رمزگذاری خاموش است؛ فایل شامل اطلاعات شخصی به‌صورت متن JSON خواهد بود.",
            style = MaterialTheme.typography.bodySmall,
            color = if (encryptBackups) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
        )
        Text("ساختار نسخه‌دار و SHA-256 برای تشخیص خرابی داده‌ها نیز بررسی می‌شود. SHA-256 جایگزین رمزگذاری یا احراز اصالت رمزنگاری‌شده نیست.", style = MaterialTheme.typography.bodySmall)
    }

    pending?.let { document ->
        val payload = document.payload
        AlertDialog(
            onDismissRequest = { if (!busy) pending = null },
            title = { Text("تأیید بازیابی اطلاعات") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("این عملیات داده‌های فعلی را با محتوای فایل جایگزین می‌کند.")
                    Text("تاریخ پشتیبان: ${PersianDate.format(document.exportedAt)}")
                    Text("نسخه برنامه هنگام ساخت: ${document.appVersion.ifBlank { "نامشخص" }}")
                    Text("مجموع رکوردها: ${payload.totalRecords}")
                    Text("پیشرفت: ${payload.progress.size} · یادداشت: ${payload.notes.size} · نشانک: ${payload.bookmarks.size}")
                    Text("کارها: ${payload.tasks.size} · صندوق ورودی: ${payload.mindDump.size} · دفتر روزانه: ${payload.journalEntries.size}")
                    Text("موضوعات بعدی: ${payload.laterTopics.size} · مراحل آزمایشگاه: ${payload.labStepProgress.size} · جلسه‌ها: ${payload.learningSessions.size} · پاسخ‌های آزمایشگاه: ${payload.labQuestionResponses.size}")
                    Text("نقشه ذهنی: ${payload.mindMapNodes.size} گره · ${payload.mindMapEdges.size} ارتباط")
                    Text("پیش از جایگزینی، یک نسخه اضطراری از اطلاعات فعلی در فضای خصوصی برنامه ذخیره می‌شود.")
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            busy = true
                            try {
                                UserDataBackupManager.restore(context, userDb, document)
                                status = "بازیابی با موفقیت انجام شد. اطلاعات قبلی نیز در نسخه اضطراری داخلی نگهداری شده است."
                                pending = null
                            } catch (error: Exception) {
                                status = "بازیابی انجام نشد و تراکنش لغو شد: ${error.message ?: "خطای نامشخص"}"
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy
                ) { Text("جایگزینی و بازیابی") }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }, enabled = !busy) { Text("انصراف") }
            }
        )
    }
}
