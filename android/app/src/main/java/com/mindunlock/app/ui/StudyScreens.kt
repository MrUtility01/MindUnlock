package com.mindunlock.app

import kotlinx.coroutines.flow.catch
import com.mindunlock.app.CrashDiagnostics
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import kotlinx.coroutines.withContext

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.withLock

import android.app.Activity
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.Html
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Divider
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import android.Manifest
import android.content.pm.PackageManager
import com.google.gson.JsonParser
import com.mindunlock.app.PersianDate
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import com.mindunlock.app.JalaliDate
import com.mindunlock.app.StudyReminderReceiver
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.data.local.UserDatabase
import com.mindunlock.app.data.local.BookmarkEntity
import com.mindunlock.app.data.local.ContentItemEntity
import com.mindunlock.app.data.local.LabStepProgressEntity
import com.mindunlock.app.data.local.LabQuestionResponseEntity
import com.mindunlock.app.data.local.LearningSessionFeedbackEntity
import com.mindunlock.app.data.local.NoteEntity
import com.mindunlock.app.data.local.NotePreview
import com.mindunlock.app.data.local.completeLab
import com.mindunlock.app.data.local.setLabStep
import com.mindunlock.app.data.repository.NoteFiles
import androidx.room.withTransaction
import com.mindunlock.app.data.local.MindDumpWorkflow
import com.mindunlock.app.data.local.ProgressEntity
import com.mindunlock.app.data.local.StudyTaskEntity
import com.mindunlock.app.data.repository.ProgressRepository
import com.mindunlock.app.data.repository.Deck
import com.mindunlock.app.data.repository.StudyQueueRepository
import com.mindunlock.app.data.repository.StudyPagesRepository
import com.mindunlock.app.data.repository.ManifestChapter
import com.mindunlock.app.data.repository.SyncRepository
import kotlinx.coroutines.launch
import java.time.LocalDateTime
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun ActionTile(label: String, destination: String, onNavigate: (String) -> Unit, modifier: Modifier = Modifier) {
    val icon = when (destination) {
        "courses", "subject", "chapter" -> MobileIcons.Bookmark
        "flashcards", "review" -> Icons.Default.PlayArrow
        "quiz", "exam" -> Icons.Default.Check
        "labs" -> MobileIcons.Download
        "notes" -> MobileIcons.Bookmark
        else -> Icons.Default.Add
    }
    Card(
        onClick = { onNavigate(destination) },
        modifier = modifier.height(120.dp),
        shape = MaterialTheme.shapes.large,
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp, pressedElevation = 5.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
    ) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(icon, contentDescription = null, modifier = Modifier.padding(8.dp).size(22.dp), tint = MaterialTheme.colorScheme.primary)
            }
            Text(
                label,
                fontWeight = FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.labelLarge
            )
        }
    }
}

@Composable
internal fun MetricCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(PersianDate.toPersianDigits(value), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun ReaderScreen(db: AppDatabase, userDb: UserDatabase, itemUid: String, preferences: android.content.SharedPreferences) {
    val keepAwakeContext = androidx.compose.ui.platform.LocalContext.current
    val keepAwakeActivity = androidx.compose.runtime.remember(keepAwakeContext) {
        var node: android.content.Context? = keepAwakeContext
        while (node != null && node !is android.app.Activity) {
            node = (node as? android.content.ContextWrapper)?.baseContext
        }
        node as? android.app.Activity
    }
    val keepAwakeEnabled = preferences.getBoolean("keep_screen_on_while_reading", false)
    val readingLineSpacing = preferences.getFloat("reading_line_spacing", 1.45f).coerceIn(1.1f, 2.2f)
    val readingHorizontalMargin = preferences.getFloat("reading_horizontal_margin", 16f).coerceIn(8f, 32f)
    androidx.compose.runtime.DisposableEffect(keepAwakeActivity, keepAwakeEnabled) {
        val window = keepAwakeActivity?.window
        if (keepAwakeEnabled) {
            window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    val readingScroll = rememberReadingScroll(itemUid)
    var readerLoadError by remember(itemUid) { mutableStateOf("") }
    var readerLoadAttempt by remember(itemUid) { mutableIntStateOf(0) }
    val readerFlow = remember(db, itemUid, readerLoadAttempt) {
        db.contentItemDao().observeReader(itemUid).catch {
            readerLoadError = "خواندن این مطلب ناموفق بود."
            emit(null)
        }
    }
    val item by readerFlow.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    var selectedOption by remember(itemUid) { mutableIntStateOf(-1) }
    var answerMessage by remember(itemUid) { mutableStateOf("") }
    var answerVisible by remember(itemUid) { mutableStateOf(false) }
    var noteDialog by remember { mutableStateOf(false) }
    var noteText by remember { mutableStateOf("") }
    if (item == null) {
        if (readerLoadError.isNotBlank()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("باز کردن مطلب با خطا روبه‌رو شد", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
                Text(readerLoadError, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { readerLoadError = ""; readerLoadAttempt += 1 }) { Text("تلاش مجدد") }
            }
        } else {
            EmptyMessage("در حال بارگذاری مطلب…")
        }
        return
    }
    val current = item?.takeIf { it.uid == itemUid } ?: return
    LaunchedEffect(current.uid, current.sourceStatus) {
        if (current.sourceStatus == "verified") {
            val openedAt = System.currentTimeMillis()
            userDb.progressDao().markOpened(current.uid, current.chapterId, openedAt)
        }
    }
    val metadata = remember(current.metadataJson) {
        runCatching { JsonParser.parseString(current.metadataJson ?: "{}").asJsonObject }.getOrNull()
    }
    val options = remember(current.optionsJson, metadata) {
        readStringArray(current.optionsJson ?: metadata?.get("options")?.toString())
    }
    val correctIndex = if (current.reviewKind == ReviewPolicy.QUESTION) {
        metadata?.get("correct_index")?.let { runCatching { it.asInt }.getOrNull() }
    } else null
    val marked by remember(userDb, current.uid, current.chapterId) {
        userDb.bookmarkDao().observeMarked(current.uid, current.chapterId)
    }.collectAsStateWithLifecycle(initialValue = false)
    val labDetails = remember(current.uid, current.metadataJson) {
        if (current.type in setOf("lab", "exercise", "practice", "project")) LabScenarioParser.parse(current.metadataJson)
        else LabScenarioMetadata()
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(readingScroll).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(kindLabel(current.type), color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
        Text(current.title ?: "بدون عنوان", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        if (!current.summary.isNullOrBlank()) Text(cleanHtml(current.summary), style = MaterialTheme.typography.titleSmall)
        ReaderGallery(db, current)
        if (labDetails.hasStructuredDetails) {
            LabScenarioReaderPanel(item = current, details = labDetails, userDb = userDb, preferences = preferences)
        }
        if (!current.content.isNullOrBlank()) {
                GrowthMarkdownContent(
                    source = current.content,
                    modifier = Modifier.padding(horizontal = readingHorizontalMargin.dp),
                    lineSpacing = readingLineSpacing
                )
            }
        when (current.type?.lowercase(Locale.ROOT)) {
            "question" -> {
                if (options.isNotEmpty()) {
                    Text("گزینه‌ها", fontWeight = FontWeight.Bold)
                    options.forEachIndexed { index, option ->
                        Row(Modifier.fillMaxWidth().clickable { selectedOption = index }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = selectedOption == index, onClick = { selectedOption = index })
                            Text(option)
                        }
                    }
                    Button(onClick = {
                        if (selectedOption < 0) answerMessage = "ابتدا یک گزینه را انتخاب کن."
                        else if (correctIndex == null) answerMessage = "کلید پاسخ برای این سؤال در بانک ذخیره نشده است."
                        else {
                            val correct = selectedOption == correctIndex
                            answerMessage = if (correct) "پاسخ درست است." else "پاسخ صحیح: گزینهٔ ${correctIndex + 1}"
                            scope.launch {
                                val saved = userDb.progressDao().recordAnswer(current.uid, current.chapterId,
                                    if (correct) 4 else 0, if (correct) "correct" else "wrong", System.currentTimeMillis())
                                if (!saved) answerMessage = "شناسهٔ این مطلب در فصل دیگری سابقه دارد. پاسخ ذخیره نشد."
                            }
                        }
                    }) { Text("بررسی پاسخ") }
                    if (answerMessage.isNotBlank()) Text(answerMessage, color = MaterialTheme.colorScheme.primary)
                    if (answerVisible || answerMessage.isNotBlank()) metadata?.get("explanation")?.takeIf { it.isJsonPrimitive }?.let { Text("توضیح: ${it.asString}") }
                } else if (!current.answer.isNullOrBlank()) {
                    Text("پاسخ", fontWeight = FontWeight.Bold)
                    Text(cleanHtml(current.answer.orEmpty()))
                }
            }
            "flashcard" -> {
                val back = metadata?.get("back")?.let { runCatching { it.asString }.getOrNull() }.orEmpty().ifBlank { current.summary ?: current.content.orEmpty() }
                OutlinedButton(onClick = { answerVisible = !answerVisible }) { Text(if (answerVisible) "پنهان‌کردن پاسخ" else "نمایش پاسخ") }
                if (answerVisible) Text(cleanHtml(back), style = MaterialTheme.typography.bodyLarge)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = {
                scope.launch {
                    if (marked) userDb.bookmarkDao().delete(current.uid)
                    else userDb.bookmarkDao().addIfAbsent(BookmarkEntity(current.uid, current.chapterId))
                }
            }) { Icon(MobileIcons.Bookmark, null); Text(if (marked) "حذف نشانک" else "نشانک") }
            OutlinedButton(onClick = { noteDialog = true }) { Text("یادداشت مرتبط") }
        }
        if (!labDetails.hasStructuredDetails) Button(enabled = current.sourceStatus == "verified", onClick = {
            scope.launch {
                userDb.progressDao().markRead(current.uid, current.chapterId, System.currentTimeMillis())
            }
        }, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.Check, null); Text("خواندم؛ ثبت در پیشرفت") }
        if (current.sourceStatus != "verified") Text("پیش‌نمایش محتوای نیازمند بازبینی. در پیشرفت مطالعه محاسبه نمی‌شود.", color = MaterialTheme.colorScheme.error)
    }
    if (noteDialog) {
        AlertDialog(onDismissRequest = { noteDialog = false }, title = { Text("یادداشت برای این مطلب") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { OutlinedTextField(noteText, { noteText = it }, label = { Text("متن یادداشت") }, minLines = 3) } },
            confirmButton = { TextButton(onClick = {
                if (noteText.isNotBlank()) scope.launch { userDb.noteDao().upsert(NoteEntity(itemUid = current.uid, chapterId = current.chapterId, title = current.title ?: "یادداشت", body = noteText.trim())) }
                noteText = ""; noteDialog = false
            }) { Text("ذخیره") } }, dismissButton = { TextButton(onClick = { noteDialog = false }) { Text("انصراف") } })
    }
}

@Composable
private fun LabScenarioReaderPanel(
    item: ContentItemEntity,
    details: LabScenarioMetadata,
    userDb: UserDatabase,
    preferences: android.content.SharedPreferences
) {
    val scope = rememberCoroutineScope()
    var stepPage by rememberSaveable(item.uid) { mutableIntStateOf(0) }
    var questionPage by rememberSaveable(item.uid) { mutableIntStateOf(0) }
    val startStep = stepPage * 10
    val startQuestion = questionPage * 5
    val totals = studyState(userDb, item.uid, details.commands.size, details.questions.size) {
        userDb.labPages().counts(item.uid, details.commands.size, details.questions.size)
    }
    val checks = studyState(userDb, item.uid, startStep, startQuestion) {
        userDb.labPages().visibleChecks(item.uid, startStep, startQuestion)
    }
    val savedAnswers = if (details.questions.isEmpty()) emptyList() else studyState(userDb, item.uid, startQuestion) {
        userDb.labPages().answers(item.uid, startQuestion)
    }
    val answerValues = remember(savedAnswers) { savedAnswers.orEmpty().associate { it.questionIndex to it.answer } }
    var answerDrafts by remember(item.uid, questionPage) { mutableStateOf(emptyMap<Int, String>()) }
    var answerSaveErrors by remember(item.uid, questionPage) { mutableStateOf(emptySet<Int>()) }
    var writing by remember(item.uid) { mutableIntStateOf(0) }
    val saveLock = remember(item.uid) { kotlinx.coroutines.sync.Mutex() }
    fun saveLabAnswer(index: Int, answer: String) {
        writing++
        scope.launch {
            try {
                saveLock.withLock {
                    if (answerDrafts[index] == answer) {
                        userDb.labQuestionResponseDao().upsert(LabQuestionResponseEntity(item.uid, index, answer))
                    }
                }
                answerSaveErrors = answerSaveErrors - index
            } catch (error: kotlinx.coroutines.CancellationException) {
                throw error
            } catch (_: Exception) {
                if (answerDrafts[index] == answer) answerSaveErrors = answerSaveErrors + index
            } finally { writing-- }
        }
    }
    val completedIndexes = checks.orEmpty().toSet()
    val saved by remember(userDb, item.uid, item.chapterId) {
        userDb.progressDao().observeItem(item.uid, item.chapterId)
    }.collectAsStateWithLifecycle(initialValue = null)
    val finishedSteps = totals?.finished ?: 0
    val allStepsDone = details.commands.isEmpty() || finishedSteps == details.commands.size
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        HorizontalDivider()
        Text("راهنمای اجرای آزمایشگاه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (details.goal.isNotBlank()) LabDetailLine("هدف آزمایش", details.goal)
        if (details.topology.isNotBlank()) LabDetailLine("توپولوژی", details.topology)
        if (details.prerequisites.isNotEmpty()) LabDetailLine("پیش‌نیازها", details.prerequisites.joinToString("، "))
        if (details.equipment.isNotEmpty()) LabDetailLine("تجهیزات موردنیاز", details.equipment.joinToString("، "))
        if (details.services.isNotEmpty()) LabDetailLine("سرویس‌ها و فناوری‌ها", details.services.joinToString("، "))
        if (details.commands.isNotEmpty()) {
            Text("چک‌لیست مراحل اجرا · ${finishedSteps} از ${details.commands.size}", fontWeight = FontWeight.SemiBold)
            LinearProgressIndicator(
                progress = { finishedSteps.toFloat() / details.commands.size.coerceAtLeast(1) },
                modifier = Modifier.fillMaxWidth()
            )
            PageButtons(stepPage, startStep + 10 < details.commands.size) { stepPage = it }
            details.commands.asSequence().drop(startStep).take(10).toList().forEachIndexed { local, command ->
                val index = startStep + local
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(
                        checked = index in completedIndexes,
                        enabled = checks != null,
                        onCheckedChange = { checked -> scope.launch { userDb.setLabStep(item, index, checked) } }
                    )
                    Text("${index + 1}. $command", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        if (details.expectedOutput.isNotEmpty()) {
            Text("معیار پذیرش / خروجی مورد انتظار", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            details.expectedOutput.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
        if (details.troubleshooting.isNotEmpty()) {
            Text("چک‌لیست عیب‌یابی", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            details.troubleshooting.forEachIndexed { index, issue -> Text("${index + 1}. $issue", style = MaterialTheme.typography.bodyMedium) }
        }
        if (details.questions.isNotEmpty()) {
            var revealedAnswers by remember(item.uid, details.questions, questionPage) { mutableStateOf(emptySet<Int>()) }
            val checkedQuestions = totals?.checked ?: 0
            Text("کنترل یادگیری · $checkedQuestions از ${details.questions.size} سؤال بررسی‌شده", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
            Text(
                "ابتدا پاسخ را بدون راهنما بنویس یا در ذهن مرور کن؛ سپس پاسخ مرجع را ببین و در صورت بررسی، سؤال را علامت بزن. این خودارزیابی است و نمرهٔ خودکار محسوب نمی‌شود.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (writing == 0 && answerSaveErrors.isEmpty()) {
                PageButtons(questionPage, startQuestion + 5 < details.questions.size) { questionPage = it }
            } else if (writing > 0) Text("در حال ذخیرهٔ پاسخ…")
            details.questions.asSequence().drop(startQuestion).take(5).toList().forEachIndexed { local, question ->
                val index = startQuestion + local
                val checkpointIndex = -(index + 1)
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = checkpointIndex in completedIndexes,
                            enabled = checks != null,
                            onCheckedChange = { checked ->
                                scope.launch {
                                    if (checked) {
                                        userDb.labStepProgressDao().upsert(
                                            LabStepProgressEntity(item.uid, checkpointIndex, true)
                                        )
                                    } else {
                                        userDb.labStepProgressDao().delete(item.uid, checkpointIndex)
                                    }
                                }
                            }
                        )
                        Text("${index + 1}. $question", modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    }
                    OutlinedTextField(
                        enabled = savedAnswers != null,
                        value = answerDrafts[index] ?: answerValues[index].orEmpty(),
                        onValueChange = { answer ->
                            answerDrafts = answerDrafts + (index to answer)
                            answerSaveErrors = answerSaveErrors - index
                            saveLabAnswer(index, answer)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("پاسخ من") },
                        minLines = 2,
                        maxLines = 5
                    )
                    if (index in answerSaveErrors) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "پاسخ ذخیره نشد؛ دوباره تلاش کن.",
                                modifier = Modifier.weight(1f),
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall
                            )
                            TextButton(onClick = {
                                saveLabAnswer(index, answerDrafts[index] ?: answerValues[index].orEmpty())
                            }) { Text("تلاش دوباره") }
                        }
                    }
                    val referenceAnswer = details.questionAnswers.getOrNull(index).orEmpty()
                    if (referenceAnswer.isNotBlank()) {
                        TextButton(onClick = {
                            revealedAnswers = if (index in revealedAnswers) revealedAnswers - index else revealedAnswers + index
                        }) {
                            Text(if (index in revealedAnswers) "پنهان‌کردن پاسخ مرجع" else "نمایش پاسخ مرجع")
                        }
                        if (index in revealedAnswers) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                shape = MaterialTheme.shapes.medium
                            ) {
                                Text(referenceAnswer, modifier = Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }
        }
        val metadataLine = listOfNotNull(
            details.difficulty.takeIf(String::isNotBlank),
            details.estimatedMinutes?.let { "زمان تخمینی: $it دقیقه" }
        ).joinToString(" · ")
        if (metadataLine.isNotBlank()) Text(metadataLine, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    scope.launch {
                        userDb.completeLab(item, details.commands.size, System.currentTimeMillis())
                    }
                },
                enabled = item.sourceStatus == "verified" && totals != null && allStepsDone && saved?.completed != true,
                modifier = Modifier.weight(1f)
            ) { Text(if (saved?.completed == true) "آزمایش ثبت شده" else "ثبت تکمیل آزمایش") }
        }
        if (saved?.completed == true) {
            Text("این آزمایش به‌عنوان تکمیل‌شده در پیشرفت محلی ثبت شده است.", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        } else if (!allStepsDone) {
            Text("برای ثبت تکمیل، همه مراحل بالا را علامت بزن. نتیجهٔ واقعی تجهیزات باید جداگانه بررسی شود.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun FlashcardsScreen(db: AppDatabase, userDb: UserDatabase, preferences: android.content.SharedPreferences, reviewOnly: Boolean = false) {
    var index by rememberSaveable(reviewOnly) { mutableIntStateOf(0) }
    val deck = studyState(db, userDb, reviewOnly, index) {
        StudyQueueRepository(db, userDb).observe(if (reviewOnly) Deck.DUE else Deck.CARDS, index)
    } ?: return
    val current = deck.item
    var flipped by rememberSaveable(current?.uid) { mutableStateOf(false) }
    var saving by remember(current?.uid) { mutableStateOf(false) }
    var failed by remember(current?.uid) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(if (reviewOnly) "مرور هوشمند روزانه" else "دستهٔ فلش‌کارت‌ها", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard(if (reviewOnly) "موارد سررسیدشده" else "فلش‌کارت‌ها", deck.size.toString(), Modifier.weight(1f))
            MetricCard("نیازمند تقویت", deck.weak.toString(), Modifier.weight(1f))
        }
        if (reviewOnly) {
            Text("پرسش‌های دارای کلید پاسخ و فلش‌کارت‌ها در یک صف مرور قرار می‌گیرند. پاسخ اشتباه پس از ۱۰ دقیقه دوباره سررسید می‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (current == null) {
            EmptyMessage(
                if (reviewOnly && deck.candidates > 0) "مرورهای سررسیدشده تمام شدند. موارد بعدی طبق فاصله‌گذاری در زمان مقرر نمایش داده می‌شوند."
                else if (reviewOnly) "هنوز فلش‌کارت یا پرسش چهارگزینه‌ای معتبر برای مرور وجود ندارد."
                else "هنوز فلش‌کارتی دریافت نشده است."
            )
        } else {
            Text("${index + 1} از ${deck.size}", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(progress = { (index + 1f) / deck.size.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
            val meta = runCatching { JsonParser.parseString(current.metadataJson ?: "{}").asJsonObject }.getOrNull()
            val isFlashcard = current.reviewKind == ReviewPolicy.CARD
            val options = readStringArray(current.optionsJson ?: meta?.get("options")?.toString())
            val correctIndex = meta?.get("correct_index")?.let { runCatching { it.asInt }.getOrNull() }
            val explanation = meta?.get("explanation")?.let { runCatching { it.asString }.getOrNull() }.orEmpty()
            val back = if (isFlashcard) {
                meta?.get("back")?.let { runCatching { it.asString }.getOrNull() }.orEmpty()
                    .ifBlank { current.summary ?: current.content.orEmpty() }
            } else {
                val answerText = correctIndex?.let { options.getOrNull(it) }.orEmpty()
                buildString {
                    append("پاسخ صحیح: ")
                    append(answerText)
                    if (explanation.isNotBlank()) {
                        append("\n\nتوضیح: ")
                        append(explanation)
                    }
                }
            }
            Card(onClick = { flipped = !flipped }, modifier = Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (flipped) "پاسخ" else "یادآوری فعال · پرسش", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium)
                    Text(cleanHtml(if (flipped) back else current.title ?: current.summary ?: current.content.orEmpty()), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(if (flipped) "برای بازگشت به روی کارت لمس کن" else "ابتدا پاسخ را در ذهن بازیابی کن؛ سپس کارت را برگردان.", style = MaterialTheme.typography.bodySmall)
                }
            }
            val old = deck.progress
            Text("تلاش‌ها: ${old?.attempts ?: 0} · درست: ${old?.correct ?: 0} · اشتباه: ${old?.wrong ?: 0} · فاصله: ${old?.intervalDays ?: 0} روز", style = MaterialTheme.typography.labelSmall)
            if (failed) Text("ثبت مرور انجام نشد. دادهٔ قبلی محفوظ است.", color = MaterialTheme.colorScheme.error)
            if (flipped) {
                Text("کیفیت یادآوری را صادقانه ارزیابی کن", fontWeight = FontWeight.SemiBold)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("دوباره" to 0, "سخت" to 3, "خوب" to 4, "آسان" to 5).forEach { (label, quality) ->
                        FilledTonalButton(enabled = !saving, onClick = {
                            if (!saving) {
                                saving = true
                                scope.launch {
                                    try {
                                        val result = when (quality) {
                                            0 -> "review_again"
                                            3 -> "review_hard"
                                            4 -> "review_good"
                                            else -> "review_easy"
                                        }
                                        failed = !userDb.progressDao().recordAnswer(current.uid, current.chapterId, quality, result, System.currentTimeMillis())
                                        if (!failed) {
                                            if (!reviewOnly) index = (index + 1).coerceAtMost((deck.size - 1).coerceAtLeast(0))
                                            flipped = false
                                        }
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                                    catch (_: Exception) { failed = true }
                                    finally { saving = false }
                                }
                            }
                        }, modifier = Modifier.weight(1f)) { Text(label) }
                    }
                }
                Text("دوباره: ۱۰ دقیقه · سخت: فاصله کوتاه · خوب: فاصله استاندارد · آسان: فاصله طولانی‌تر", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (!reviewOnly) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                OutlinedButton(onClick = { index = (index - 1).coerceAtLeast(0); flipped = false }, enabled = index > 0) { Text("قبلی") }
                OutlinedButton(onClick = { index = (index + 1).coerceAtMost((deck.size - 1)); flipped = false }, enabled = index < (deck.size - 1)) { Text("بعدی") }
            }
        }
    }
}

@Composable
fun QuizScreen(db: AppDatabase, userDb: UserDatabase, examMode: Boolean = false) {
    val scope = rememberCoroutineScope()
    var index by rememberSaveable(examMode) { mutableIntStateOf(0) }
    var answer by rememberSaveable(examMode) { mutableIntStateOf(-1) }
    var checked by rememberSaveable(examMode) { mutableStateOf(false) }
    var finished by rememberSaveable(examMode) { mutableStateOf(false) }
    var score by rememberSaveable(examMode) { mutableIntStateOf(0) }
    var scoredCount by rememberSaveable(examMode) { mutableIntStateOf(0) }
    val valid = studyState(db, userDb, index) {
        StudyQueueRepository(db, userDb).observe(Deck.QUIZ, index)
    } ?: return
    val item = valid.item
    var saving by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(if (examMode) "آزمون" else "تمرین", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (finished) {
            Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                Column(Modifier.fillMaxWidth().padding(24.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("نتیجهٔ آزمون", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text("$score از $scoredCount", style = MaterialTheme.typography.headlineLarge, color = MaterialTheme.colorScheme.primary)
                    Text("سؤال‌های دارای کلید پاسخ در نمره محاسبه شده‌اند.", style = MaterialTheme.typography.bodySmall)
                }
            }
            Button(onClick = { index = 0; answer = -1; checked = false; finished = false; score = 0; scoredCount = 0 }, modifier = Modifier.fillMaxWidth()) { Text("شروع دوباره") }
        } else if (item == null) EmptyMessage("سؤال چهارگزینه‌ای تأییدشده‌ای برای این بخش دریافت نشده است.") else {
            Text("سؤال ${index + 1} از ${valid.size}", color = MaterialTheme.colorScheme.primary)
            LinearProgressIndicator(progress = { (index + 1f) / valid.size.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
            Text(item.title.orEmpty(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(cleanHtml(item.content.orEmpty()), style = MaterialTheme.typography.bodyLarge)
            val meta = runCatching { JsonParser.parseString(item.metadataJson ?: "{}").asJsonObject }.getOrNull()
            val options = readStringArray(item.optionsJson ?: meta?.get("options")?.toString())
            options.forEachIndexed { i, option ->
                Card(
                    onClick = { if (!checked && !saving) answer = i },
                    colors = CardDefaults.cardColors(containerColor = if (answer == i) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = answer == i, onClick = { if (!checked && !saving) answer = i }, enabled = !checked && !saving)
                        Text(option)
                    }
                }
            }
            val correct = meta?.get("correct_index")?.let { runCatching { it.asInt }.getOrNull() }
            if (checked && !examMode) {
                Text(if (correct != null && answer == correct) "پاسخ درست است." else if (correct != null) "پاسخ صحیح: گزینهٔ ${correct + 1}" else "کلید پاسخ برای این سؤال ثبت نشده است؛ نمره‌ای محاسبه نشد.", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                meta?.get("explanation")?.takeIf { it.isJsonPrimitive }?.let { Text("نکته: ${it.asString}") }
            }
            if (failed) Text("پاسخ ذخیره نشد. دوباره تلاش کن.", color = MaterialTheme.colorScheme.error)
            Button(enabled = answer in options.indices && !checked && !saving && correct != null, onClick = {
                if (!saving && !checked && correct != null) {
                    val isCorrect = correct == answer
                    saving = true
                    scope.launch {
                        try {
                            failed = !userDb.progressDao().recordAnswer(item.uid, item.chapterId,
                                if (isCorrect) 4 else 0, if (isCorrect) "correct" else "wrong", System.currentTimeMillis())
                            if (!failed) {
                                checked = true
                                if (isCorrect) score++
                                scoredCount++
                                if (examMode) {
                                    if (index < valid.size - 1) { index++; answer = -1; checked = false }
                                    else finished = true
                                }
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) { throw cancelled }
                        catch (_: Exception) { failed = true }
                        finally { saving = false }
                    }
                }
            }, modifier = Modifier.fillMaxWidth()) { Text(if (examMode) "ثبت پاسخ و ادامه" else "بررسی پاسخ") }
            if (!examMode && checked) {
                OutlinedButton(onClick = { if (index < (valid.size - 1)) { index++; answer = -1; checked = false } else finished = true }, modifier = Modifier.fillMaxWidth()) { Text(if (index < (valid.size - 1)) "سؤال بعدی" else "پایان تمرین") }
            }
            if (examMode) Text("در حالت آزمون، پاسخ صحیح تا پایان نمایش داده نمی‌شود.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun NotesScreen(userDb: UserDatabase) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var showDialog by remember { mutableStateOf(false) }
    var edited by remember { mutableStateOf<NoteEntity?>(null) }
    var pendingDeletion by remember { mutableStateOf<NotePreview?>(null) }
    var saving by remember { mutableStateOf(false) }
    var opening by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var page by remember(query) { mutableIntStateOf(0) }
    var exportMessage by remember { mutableStateOf("") }

    fun openEditor(note: NoteEntity?) {
        edited = note
        title = note?.title.orEmpty()
        body = note?.body.orEmpty()
        saveError = ""
        showDialog = true
    }

    fun closeEditor() {
        showDialog = false
        edited = null
        title = ""
        body = ""
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                var imported = 0
                uris.forEach { uri ->
                    try {
                        withContext(Dispatchers.IO) {
                            val resolver = context.contentResolver
                            val name = resolver.query(
                                uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null
                            )?.use { if (it.moveToFirst()) it.getString(0) else null }
                                ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
                            val note = resolver.openInputStream(uri)?.use { NoteFiles.read(it, name) }
                                ?: error("فایل باز نشد.")
                            userDb.noteDao().upsert(note)
                        }
                        imported++
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        // Only report counts. The provider may include private paths in its error.
                    }
                }
                page = 0
                exportMessage = PersianDate.toPersianDigits(
                    "واردشده $imported از ${uris.size}" +
                        if (imported == uris.size) "" else " · فرمت، کدگذاری UTF-8 و سقف یک مگابایت هر فایل را بررسی کنید."
                )
            }
        }
    }
    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    val count = withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
                            NoteFiles.writeAll(userDb, it)
                        } ?: error("فایل باز نشد.")
                    }
                    exportMessage = PersianDate.toPersianDigits("خروجی $count یادداشت ذخیره شد.")
                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    exportMessage = "ذخیرهٔ خروجی کامل نشد. فایل مقصد را بررسی کنید."
                }
            }
        } else {
            exportMessage = "ذخیرهٔ خروجی لغو شد."
        }
    }

    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        val count = studyState(userDb) { userDb.personalPages().noteCount() }
        Text("یادداشت‌ها · " + PersianDate.toPersianDigits(count?.toString() ?: "…"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { openEditor(null) }, enabled = !opening,
                modifier = Modifier.weight(1f)
            ) { Icon(Icons.Default.Add, null); Text("نوشتن مطلب") }
            OutlinedButton(
                onClick = { importLauncher.launch(arrayOf("*/*")) },
                modifier = Modifier.weight(1f)
            ) { Icon(MobileIcons.Download, null); Text("ورود MD / JSON / TXT") }
        }
        OutlinedButton(
            onClick = { exportLauncher.launch("MindUnlock-Notes.txt") },
            enabled = (count ?: 0) > 0,
            modifier = Modifier.fillMaxWidth()
        ) { Icon(MobileIcons.Download, null); Text("خروجی همه یادداشت‌ها") }
        OutlinedTextField(query, { query = it.take(160) }, Modifier.fillMaxWidth(), label = { Text("جست‌وجو در یادداشت‌ها") }, singleLine = true)
        if (exportMessage.isNotBlank()) Text(exportMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
        val rows = studyState(userDb, query, page, debounce = query.isNotBlank()) {
            userDb.personalPages().notes(query.trim(), page * 10)
        }
        PageButtons(page, (rows?.size ?: 0) > 10) { page = it }
        if (rows == null) return@Column
        val tags = remember(rows) { rows.flatMap { note -> Regex("#[\\p{L}\\p{N}_\\u200c-]{1,60}").findAll(note.title + " " + note.body).map { it.value }.toList() }.distinct().take(24) }
        if(tags.isNotEmpty()) {
            Text("برچسب‌های این صفحه", style=MaterialTheme.typography.labelSmall)
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
                tags.forEach { tag -> FilterChip(selected=query == tag,onClick={ query=if(query == tag) "" else tag },label={ Text(tag) }) }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            if (rows.isEmpty()) {
                item { EmptyMessage(if (count == 0) "هنوز یادداشتی ذخیره نشده است." else "یادداشتی در این صفحه پیدا نشد.") }
            }
            items(rows.take(10), key = { it.id }) { note ->
                Card(onClick = {
                    if (!opening) {
                        opening = true
                        scope.launch {
                            try {
                                val full = userDb.noteDao().getById(note.id)
                                if (full == null) exportMessage = "این یادداشت دیگر وجود ندارد."
                                else openEditor(full)
                            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                throw cancelled
                            } catch (_: Exception) {
                                exportMessage = "باز کردن یادداشت ممکن نشد."
                            } finally { opening = false }
                        }
                    }
                }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(note.title, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            IconButton(onClick = { pendingDeletion = note }, enabled = !opening) {
                                Icon(Icons.Default.Delete, contentDescription = "حذف")
                            }
                        }
                        Text(note.body, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        if (note.sourceMindDumpId != null) {
                            Text("منبع: صندوق ورودی #${note.sourceMindDumpId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            OutlinedButton(
                                onClick = {
                                    scope.launch {
                                        try {
                                            MindDumpWorkflow.restoreNoteToInbox(userDb, note.id)
                                            exportMessage = "نسخه ویرایش‌شده به صندوق ورودی بازگشت."
                                        } catch (_: Exception) {
                                            exportMessage = "بازگردانی به صندوق انجام نشد."
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("بازگردانی نسخه به صندوق ورودی") }
                        }
                        if (!note.chapterId.isNullOrBlank()) Text("متصل به فصل", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
    }
    pendingDeletion?.let { note ->
        AlertDialog(
            onDismissRequest = { pendingDeletion = null },
            title = { Text("حذف یادداشت؟") },
            text = { Text(note.title) },
            confirmButton = {
                TextButton(onClick = {
                    pendingDeletion = null
                    scope.launch {
                        try {
                            val deleted = userDb.withTransaction {
                                if (userDb.noteDao().getById(note.id)?.updatedAt != note.updatedAt) false
                                else MindDumpWorkflow.deleteNoteAndRestoreInbox(userDb, note.id)
                            }
                            exportMessage = when {
                                !deleted -> "حذف انجام نشد. آخرین نسخه را بررسی کنید."
                                note.sourceMindDumpId != null -> "یادداشت حذف و متن نهایی به صندوق بازگردانده شد."
                                else -> "یادداشت حذف شد."
                            }
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) { exportMessage = "حذف انجام نشد." }
                    }
                }) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { pendingDeletion = null }) { Text("انصراف") } }
        )
    }
    if (showDialog) AlertDialog(
        onDismissRequest = { if (!saving) closeEditor() },
        title = { Text(if (edited == null) "یادداشت جدید" else "ویرایش یادداشت") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (saveError.isNotEmpty()) Text(saveError, color = MaterialTheme.colorScheme.error)
                OutlinedTextField(title, { title = it }, enabled = !saving, label = { Text("عنوان") }, singleLine = true)
                OutlinedTextField(body, { body = it }, enabled = !saving, label = { Text("متن") }, minLines = 4, maxLines = 10)
            }
        },
        confirmButton = {
            TextButton(enabled = body.isNotBlank() && !saving, onClick = {
                if (saving) return@TextButton
                saving = true
                val old = edited
                val name = title.ifBlank { "یادداشت" }
                val fullText = body
                scope.launch {
                    try {
                        if (old == null) {
                            userDb.noteDao().upsert(NoteEntity(title = name, body = fullText))
                        } else {
                            val now = maxOf(System.currentTimeMillis(), Math.addExact(old.updatedAt, 1L))
                            if (userDb.personalPages().editNote(old.id, name, fullText, now, old.updatedAt) != 1) {
                                saveError = "نسخهٔ اصلی تغییر کرده است. با ذخیرهٔ دوباره یک یادداشت جدا می‌سازید."
                                edited = null
                                return@launch
                            }
                        }
                        closeEditor()
                        page = 0
                        exportMessage = "یادداشت ذخیره شد."
                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        saveError = "ذخیره انجام نشد. دوباره تلاش کنید."
                    } finally { saving = false }
                }
            }) { Text(if (saving) "در حال ذخیره…" else "ذخیره") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = { closeEditor() }) { Text("انصراف") } }
    )
}

@Composable
fun LabsScreen(db: AppDatabase, userDb: UserDatabase, onOpenItem: (String) -> Unit) {
    var selected by rememberSaveable { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var page by remember(query, selected) { mutableIntStateOf(0) }
    var projectPage by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("آزمایشگاه و تمرین عملی", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedTextField(query, { query = it.take(160) }, Modifier.fillMaxWidth(), label = { Text("جست‌وجوی سناریو، دستور یا موضوع") }, singleLine = true)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("", "lab","exercise","command","example","project","troubleshooting","checklist").forEach { kind ->
                FilterChip(selected = selected == kind, onClick = { selected = kind },
                    label = { Text(if (kind.isEmpty()) "همه" else kindLabel(kind)) })
            }
        }
        val slice = studyState(db, userDb, query, selected, page, projectPage, debounce = query.isNotBlank()) {
            StudyPagesRepository(db, userDb).labs(query, selected, page, projectPage)
        } ?: return@Column
        Text(PersianDate.toPersianDigits("${slice.total} سناریو · ${slice.completed} تکمیل‌شده · ${slice.projectCount} پروژهٔ شخصی"))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
            if (slice.items.isEmpty()) item { EmptyMessage("با این فیلتر مورد عملی تأییدشده‌ای پیدا نشد.") }
            items(slice.items, key = { "item-" + it.uid }) { item ->
                Card(onClick = { onOpenItem(item.uid) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Text(kindLabel(item.type) + " · " + when {
                            item.done -> "تکمیل‌شده"
                            item.attempts > 0 -> "در حال تمرین"
                            else -> "شروع‌نشده"
                        }, color = MaterialTheme.colorScheme.primary)
                        Text(item.title ?: "سناریوی بدون عنوان", fontWeight = FontWeight.SemiBold)
                        item.summary?.let { Text(cleanHtml(it), maxLines = 3, overflow = TextOverflow.Ellipsis) }
                        Text("مشاهدهٔ جزئیات و مراحل", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
            item { PageButtons(page, slice.moreItems) { page = it } }
            if (slice.projectCount > 0) item { Text("پروژه‌های شخصی", fontWeight = FontWeight.Bold) }
            items(slice.projects, key = { "project-" + it.id }) { task ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(13.dp)) {
                        Text(task.title, fontWeight = FontWeight.SemiBold)
                        Text(task.details, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        Text(if (task.completed) "تکمیل‌شده" else "در حال انجام")
                    }
                }
            }
            item { PageButtons(projectPage, slice.moreProjects) { projectPage = it } }
        }
    }
}

@Composable
private fun LabDetailLine(label: String, value: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
        Text(value, style = MaterialTheme.typography.bodySmall)
    }
}


@Composable
fun PlannerScreen(userDb: UserDatabase) {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable { mutableStateOf("") }
    var whenText by rememberSaveable { mutableStateOf(PersianDate.formatInput(LocalDateTime.now().plusHours(2))) }
    var dateError by rememberSaveable { mutableStateOf("") }
    var type by rememberSaveable { mutableStateOf("task") }
    var reminder by rememberSaveable { mutableStateOf(true) }
    var showJalaliPicker by rememberSaveable { mutableStateOf(false) }
    var isSaving by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    var query by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf("pending") }
    var selectedPlannerDate by rememberSaveable { mutableStateOf("") }
    var showPlannerDatePicker by rememberSaveable { mutableStateOf(false) }
    var editingTask by remember { mutableStateOf<StudyTaskEntity?>(null) }
    var editTitle by rememberSaveable { mutableStateOf("") }
    var editDetails by rememberSaveable { mutableStateOf("") }
    var editWhen by rememberSaveable { mutableStateOf("") }
    var editType by rememberSaveable { mutableStateOf("task") }
    var editReminder by rememberSaveable { mutableStateOf(true) }
    var editError by rememberSaveable { mutableStateOf("") }
    var pendingDeleteTask by remember { mutableStateOf<StudyTaskEntity?>(null) }
    var pendingMoveTask by remember { mutableStateOf<StudyTaskEntity?>(null) }
    var busyTaskIds by remember { mutableStateOf(emptySet<Long>()) }

    fun cancelTaskReminder(taskId: Long) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, StudyReminderReceiver::class.java)
            .putExtra("task_id", taskId)
        val pending = PendingIntent.getBroadcast(
            context, taskId.toInt(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pending)
        pending.cancel()
    }

    fun runTaskAction(taskId: Long, action: suspend () -> Unit) {
        if (taskId in busyTaskIds) return
        busyTaskIds = busyTaskIds + taskId
        scope.launch {
            try {
                action()
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = "عملیات انجام نشد؛ اطلاعات قبلی حفظ شده است."
            } finally {
                busyTaskIds = busyTaskIds - taskId
            }
        }
    }

    val now = System.currentTimeMillis()
    val selectedLocalDate = selectedPlannerDate.takeIf { it.isNotBlank() }
        ?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    val zone = ZoneId.systemDefault()
    val start = selectedLocalDate?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
    val end = selectedLocalDate?.plusDays(1)?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
    var page by remember(start, end, filter, query) { mutableIntStateOf(0) }

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("برنامهٔ روزانه، تکلیف و پروژهٔ شخصی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        val dailyFocusTasks = studyState(userDb) { userDb.personalPages().focus() }.orEmpty()
        val stats = studyState(userDb, now / 60000L) { userDb.personalPages().plannerCounts(now) }
        val overdueCount = stats?.overdue ?: 0
        Text("کارهای عقب‌افتاده: $overdueCount · کل کارها: ${stats?.total ?: 0}", style = MaterialTheme.typography.bodySmall, color = if (overdueCount > 0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("سه تمرکز پیشنهادی امروز", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text("بر اساس موعدهای عقب‌افتاده، موعد امروز و سپس کارهای آینده مرتب شده‌اند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (dailyFocusTasks.isEmpty()) {
                    Text("کار بازی برای تمرکز امروز وجود ندارد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    dailyFocusTasks.forEachIndexed { index, focusTask ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = focusTask.completed,
                                enabled = focusTask.id !in busyTaskIds,
                                onCheckedChange = { checked ->
                                    runTaskAction(focusTask.id) {
                                        userDb.studyTaskDao().upsert(focusTask.copy(completed = checked))
                                        if (checked) cancelTaskReminder(focusTask.id)
                                        else if (focusTask.remindAt != null) {
                                            scheduleReminder(context, focusTask.id, focusTask.title, focusTask.remindAt)
                                        }
                                        message = if (checked) "اولویت امروز تکمیل شد." else "کار به فهرست فعال برگشت."
                                    }
                                }
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text("${index + 1}. ${focusTask.title}", fontWeight = FontWeight.Medium)
                                Text(
                                    focusTask.dueAt?.let { "موعد: ${PersianDate.format(it)}" } ?: "بدون موعد مشخص",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
        OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text("عنوان") }, singleLine = true)
        OutlinedTextField(details, { details = it }, Modifier.fillMaxWidth(), label = { Text("توضیحات") }, minLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = type == "task", onClick = { type = "task" }, label = { Text("کار مطالعاتی") })
            FilterChip(selected = type == "project", onClick = { type = "project" }, label = { Text("پروژه") })
        }
        OutlinedTextField(whenText, { whenText = it; dateError = "" }, Modifier.fillMaxWidth(), label = { Text("تاریخ و ساعت شمسی یا میلادی") }, isError = dateError.isNotBlank(), singleLine = true)
        OutlinedButton(onClick = { showJalaliPicker = true }, modifier = Modifier.fillMaxWidth()) {
            Text("انتخاب تاریخ از تقویم شمسی")
        }
        if (showJalaliPicker) {
            val parsedMillis = PersianDate.parseDateTime(whenText)
            val initialDate = parsedMillis?.let {
                PersianDate.fromGregorian(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate())
            } ?: PersianDate.fromGregorian(LocalDate.now())
            PersianJalaliDatePicker(
                initialDate = initialDate,
                onDismiss = { showJalaliPicker = false },
                onSelect = { selected ->
                    val currentTime = parsedMillis?.let {
                        Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalTime()
                    } ?: java.time.LocalTime.now()
                    whenText = PersianDate.formatInput(LocalDateTime.of(PersianDate.toGregorian(selected), currentTime))
                    dateError = ""
                    showJalaliPicker = false
                }
            )
        }
        if (dateError.isNotBlank()) Text(dateError, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = reminder, onCheckedChange = { reminder = it })
            Text("یادآور اعلان‌دار")
        }
        Button(
            enabled = title.isNotBlank() && !isSaving,
            onClick = {
                val cleanTitle = title.trim()
                val due = PersianDate.parseDateTime(whenText)
                if (due == null) {
                    dateError = "تاریخ یا ساعت معتبر نیست؛ نمونه: ۱۴۰۵/۰۸/۲۱ ۰۹:۳۰"
                } else if (!isSaving) {
                    isSaving = true
                    scope.launch {
                        try {
                            val id = userDb.studyTaskDao().upsert(
                                StudyTaskEntity(
                                    title = cleanTitle, details = details.trim(),
                                    taskType = type, dueAt = due,
                                    remindAt = if (reminder) due else null
                                )
                            )
                            if (reminder) scheduleReminder(context, id, cleanTitle, due)
                            title = ""; details = ""; dateError = ""; message = "کار به برنامه اضافه شد."
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            message = "ثبت کار انجام نشد؛ اطلاعات واردشده حفظ شد."
                        } finally {
                            isSaving = false
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) { Text(if (isSaving) "در حال ذخیره…" else "افزودن به برنامه") }
        if (message.isNotBlank()) Text(message, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)

        HorizontalDivider()
        Text("برنامه‌های ثبت‌شده", style = MaterialTheme.typography.titleMedium)
        OutlinedTextField(query, { query = it.take(160) }, Modifier.fillMaxWidth(), label = { Text("جست‌وجوی کارها") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("pending" to "در انتظار", "completed" to "انجام‌شده", "all" to "همه").forEach { (value, label) ->
                FilterChip(selected = filter == value, onClick = { filter = value }, label = { Text(label) })
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { showPlannerDatePicker = true }, modifier = Modifier.weight(1f)) {
                Text(selectedLocalDate?.let {
                    "روز: ${PersianDate.formatInput(it.atTime(12, 0))}"
                } ?: "فیلتر بر اساس روز")
            }
            if (selectedLocalDate != null) {
                TextButton(onClick = { selectedPlannerDate = "" }) { Text("نمایش همهٔ روزها") }
            }
        }
        if (showPlannerDatePicker) {
            val initialDate = selectedLocalDate?.let { PersianDate.fromGregorian(it) }
                ?: PersianDate.fromGregorian(LocalDate.now())
            PersianJalaliDatePicker(
                initialDate = initialDate,
                onDismiss = { showPlannerDatePicker = false },
                onSelect = { selected ->
                    selectedPlannerDate = PersianDate.toGregorian(selected).toString()
                    showPlannerDatePicker = false
                }
            )
        }
        val tasks = studyState(userDb, start, end, filter, query, page, debounce = query.isNotBlank()) {
            userDb.personalPages().tasks(filter, query.trim(), start, end, page * 10)
        }
        PageButtons(page, (tasks?.size ?: 0) > 10) { page = it }
        if (tasks == null) return@Column
        val visibleTasks = tasks.take(10)
        if (visibleTasks.isEmpty()) {
            Text("موردی مطابق فیلتر و جست‌وجو پیدا نشد.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        visibleTasks.forEach { task ->
            val isOverdue = !task.completed && task.dueAt != null && task.dueAt < now
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = task.completed,
                            enabled = task.id !in busyTaskIds,
                            onCheckedChange = { checked ->
                                runTaskAction(task.id) {
                                    userDb.studyTaskDao().upsert(task.copy(completed = checked))
                                    if (checked) cancelTaskReminder(task.id)
                                    else if (task.remindAt != null && task.dueAt != null) {
                                        scheduleReminder(context, task.id, task.title, task.remindAt)
                                    }
                                    message = if (checked) "کار تکمیل شد." else "کار دوباره فعال شد."
                                }
                            }
                        )
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(task.title, fontWeight = FontWeight.SemiBold, color = if (task.completed) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface)
                            Text(if (task.taskType == "project") "پروژه" else "کار مطالعاتی", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    if (task.dueAt != null) {
                        Text("موعد: ${PersianDate.format(task.dueAt)}", color = if (isOverdue) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
                    }
                    if (!task.completed && task.dueAt != null) {
                        TextButton(
                            enabled = task.id !in busyTaskIds,
                            onClick = { pendingMoveTask = task }
                        ) { Text("انتقال به فردا") }
                    }
                    if (task.details.isNotBlank()) Text(task.details, style = MaterialTheme.typography.bodySmall)
                    if (task.sourceMindDumpId != null) {
                        Text("منبع: صندوق ورودی #${task.sourceMindDumpId}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        OutlinedButton(
                            enabled = task.id !in busyTaskIds,
                            onClick = {
                                runTaskAction(task.id) {
                                    check(MindDumpWorkflow.restoreTaskToInbox(userDb, task.id) != null) { "Task restore failed" }
                                    message = "نسخه ویرایش‌شده به صندوق ورودی بازگشت؛ کار اصلی در برنامه حفظ شد."
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("بازگردانی نسخه به صندوق ورودی") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            enabled = task.id !in busyTaskIds,
                            onClick = {
                                editingTask = task
                                editTitle = task.title
                                editDetails = task.details
                                editWhen = task.dueAt?.let { PersianDate.formatInput(Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDateTime()) }.orEmpty()
                                editType = task.taskType
                                editReminder = task.remindAt != null
                                editError = ""
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("ویرایش") }
                        OutlinedButton(
                            enabled = task.id !in busyTaskIds,
                            onClick = { pendingDeleteTask = task },
                            modifier = Modifier.weight(1f)
                        ) { Text("حذف") }
                    }
                }
            }
        }
    }

    editingTask?.let { task ->
        AlertDialog(
            onDismissRequest = { editingTask = null },
            title = { Text("ویرایش کار") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(editTitle, { editTitle = it }, label = { Text("عنوان") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(editDetails, { editDetails = it }, label = { Text("توضیحات") }, minLines = 3, modifier = Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = editType == "task", onClick = { editType = "task" }, label = { Text("کار مطالعاتی") })
                        FilterChip(selected = editType == "project", onClick = { editType = "project" }, label = { Text("پروژه") })
                    }
                    OutlinedTextField(editWhen, { editWhen = it; editError = "" }, label = { Text("موعد شمسی یا میلادی") }, modifier = Modifier.fillMaxWidth(), isError = editError.isNotBlank())
                    if (editError.isNotBlank()) Text(editError, color = MaterialTheme.colorScheme.error)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = editReminder, onCheckedChange = { editReminder = it })
                        Text("یادآور اعلان‌دار")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = editTitle.isNotBlank() && task.id !in busyTaskIds,
                    onClick = {
                        val due = if (editWhen.isBlank()) null else PersianDate.parseDateTime(editWhen)
                        if (editWhen.isNotBlank() && due == null) {
                            editError = "تاریخ یا ساعت معتبر نیست."
                        } else {
                            runTaskAction(task.id) {
                                val updated = task.copy(
                                    title = editTitle.trim(),
                                    details = editDetails.trim(),
                                    taskType = editType,
                                    dueAt = due,
                                    remindAt = if (editReminder) due else null
                                )
                                userDb.studyTaskDao().upsert(updated)
                                if (editReminder && due != null && !task.completed) {
                                    scheduleReminder(context, task.id, updated.title, due)
                                } else {
                                    cancelTaskReminder(task.id)
                                }
                                editingTask = null
                                message = "کار به‌روزرسانی شد."
                            }
                        }
                    }
                ) { Text("ذخیره تغییرات") }
            },
            dismissButton = { TextButton(onClick = { editingTask = null }) { Text("انصراف") } }
        )
    }

    pendingMoveTask?.let { task ->
        AlertDialog(
            onDismissRequest = { pendingMoveTask = null },
            title = { Text("انتقال کار به فردا؟") },
            text = {
                Text("موعد «${task.title}» به روز تقویمی بعد منتقل می‌شود. ساعت محلی و فاصله زمانی یادآور حفظ می‌شود؛ یادآور فعلی جایگزین خواهد شد.")
            },
            confirmButton = {
                TextButton(
                    enabled = task.id !in busyTaskIds,
                    onClick = {
                        val moved = PlannerPolicy.moveIncompleteTaskToTomorrow(task)
                        pendingMoveTask = null
                        if (moved == null) {
                            message = "انتقال این کار ممکن نیست؛ موعد آن را بررسی کن."
                        } else {
                            runTaskAction(task.id) {
                                userDb.studyTaskDao().upsert(moved)
                                cancelTaskReminder(task.id)
                                moved.remindAt?.let { scheduleReminder(context, task.id, moved.title, it) }
                                message = "موعد کار به فردا منتقل شد."
                            }
                        }
                    }
                ) { Text("تأیید انتقال") }
            },
            dismissButton = {
                TextButton(onClick = { pendingMoveTask = null }) { Text("انصراف") }
            }
        )
    }

    pendingDeleteTask?.let { task ->
        AlertDialog(
            onDismissRequest = { pendingDeleteTask = null },
            title = { Text("حذف کار؟") },
            text = { Text(task.title + "\nاین عملیات قابل بازگشت نیست.") },
            confirmButton = {
                TextButton(
                    enabled = task.id !in busyTaskIds,
                    onClick = {
                        pendingDeleteTask = null
                        runTaskAction(task.id) {
                            val deleted = MindDumpWorkflow.deleteTaskAndRestoreInbox(userDb, task.id)
                            check(deleted) { "Task delete/recovery failed" }
                            cancelTaskReminder(task.id)
                            message = if (task.sourceMindDumpId != null) {
                                "کار حذف شد؛ آخرین نسخه آن به صندوق ورودی بازگشت و یادآور حذف شد."
                            } else {
                                "کار و یادآور آن حذف شدند."
                            }
                        }
                    }
                ) { Text("حذف") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteTask = null }) { Text("انصراف") } }
        )
    }
}

@Composable
fun PersianJalaliDatePicker(
    initialDate: JalaliDate,
    onDismiss: () -> Unit,
    onSelect: (JalaliDate) -> Unit
) {
    val monthNames = listOf(
        "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
        "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    )
    val weekDays = listOf("ش", "ی", "د", "س", "چ", "پ", "ج")
    var year by rememberSaveable(initialDate.year) { mutableIntStateOf(initialDate.year) }
    var month by rememberSaveable(initialDate.month) { mutableIntStateOf(initialDate.month) }
    val firstCell = remember(year, month) { PersianDate.firstWeekdayOffset(year, month) }
    val monthDays = remember(year, month) { PersianDate.daysInMonth(year, month) }
    val cellCount = ((firstCell + monthDays + 6) / 7) * 7

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("انتخاب تاریخ شمسی") },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = {
                        if (month == 1) { month = 12; year-- } else month--
                    }) { Text("ماه قبل") }
                    Text("${monthNames[month - 1]} ${PersianDate.toPersianDigits(year.toString())}", style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = {
                        if (month == 12) { month = 1; year++ } else month++
                    }) { Text("ماه بعد") }
                }
                Row {
                    weekDays.forEach { day ->
                        Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                            Text(day, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                for (week in 0 until (cellCount / 7)) {
                    Row {
                        for (column in 0..6) {
                            val day = week * 7 + column - firstCell + 1
                            Box(Modifier.weight(1f).height(40.dp), contentAlignment = Alignment.Center) {
                                if (day in 1..monthDays) {
                                    Box(
                                        Modifier.fillMaxWidth().height(40.dp).clickable {
                                            onSelect(JalaliDate(year, month, day))
                                        },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(PersianDate.toPersianDigits(day.toString()))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("بستن") } }
    )
}

@Composable
fun ProgressScreen(db: AppDatabase, userDb: UserDatabase) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    val slice = studyState(db, userDb, page) { ProgressRepository(db,userDb).observe(page) } ?: return
    val snapshot = slice.report
    val sessions = slice.sessions
    val feedbackBySession = slice.feedback
    val scope = rememberCoroutineScope()
    var selectedFeedbackSessionId by rememberSaveable { mutableStateOf<Long?>(null) }
    var feedbackComprehension by rememberSaveable { mutableIntStateOf(3) }
    var feedbackDifficulty by rememberSaveable { mutableIntStateOf(3) }
    var feedbackFocus by rememberSaveable { mutableIntStateOf(3) }
    var feedbackEnergyBefore by rememberSaveable { mutableIntStateOf(3) }
    var feedbackEnergyAfter by rememberSaveable { mutableIntStateOf(3) }
    var feedbackNote by rememberSaveable { mutableStateOf("") }
    val completion = if (snapshot.totalItems == 0) 0f else snapshot.completedItems.toFloat() / snapshot.totalItems
    val maxActivity = snapshot.recentActivity.maxOfOrNull { it.sessionMinutes }?.coerceAtLeast(1L) ?: 1L

    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("گزارش پیشرفت و تحلیل یادگیری", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        Text("آمار از محتوای تأییدشده و پیشرفت آموزشی همین دستگاه محاسبه می‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("پیشرفت محتوای آموزشی", fontWeight = FontWeight.SemiBold)
                    Text("${if (snapshot.totalItems == 0) 0 else (completion * 100).toInt()}٪", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
                LinearProgressIndicator(progress = { completion }, modifier = Modifier.fillMaxWidth())
                Text("${snapshot.completedItems} تکمیل‌شده از ${snapshot.totalItems} مطلب تأییدشده", style = MaterialTheme.typography.bodySmall)
            }
        }
        Text("عملکرد تمرین و مرور", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("کل تلاش‌ها", snapshot.attempts.toString(), Modifier.weight(1f))
            MetricCard("دقت پاسخ‌ها", "${snapshot.accuracyPercent}٪", Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("پاسخ درست", snapshot.correct.toString(), Modifier.weight(1f))
            MetricCard("پاسخ اشتباه", snapshot.wrong.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("مرورهای سررسیدشده", snapshot.scheduledReviewsDue.toString(), Modifier.weight(1f))
            MetricCard("موارد نیازمند تقویت", snapshot.weakItems.toString(), Modifier.weight(1f))
        }
        Text("زمان ثبت‌شدهٔ یادگیری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("زمان کل", "${snapshot.totalStudyMinutes} دقیقه", Modifier.weight(1f))
            MetricCard("جلسه‌های پایان‌یافته", snapshot.completedSessions.toString(), Modifier.weight(1f))
        }
        MetricCard("میانگین هر جلسه", "${snapshot.averageSessionMinutes} دقیقه", Modifier.fillMaxWidth())
        val reflection = snapshot.sessionReflection
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("خلاصه بازخوردهای ثبت‌شده", fontWeight = FontWeight.SemiBold)
                if (reflection.feedbackCount == 0) {
                    Text("هنوز بازخوردی ثبت نشده است؛ پس از چند جلسه می‌توان روند تجربه یادگیری را بررسی کرد.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    Text("${reflection.feedbackCount} بازخورد از جلسه‌های پایان‌یافته")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCard("میانگین درک", "${reflection.averageComprehensionTenths?.let { "%.1f".format(java.util.Locale.ROOT, it / 10.0) } ?: "—"}/۵", Modifier.weight(1f))
                        MetricCard("میانگین تمرکز", "${reflection.averageFocusTenths?.let { "%.1f".format(java.util.Locale.ROOT, it / 10.0) } ?: "—"}/۵", Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        MetricCard("سختی ادراک‌شده", "${reflection.averageDifficultyTenths?.let { "%.1f".format(java.util.Locale.ROOT, it / 10.0) } ?: "—"}/۵", Modifier.weight(1f))
                        MetricCard("تمرکز پایین", reflection.lowFocusSessions.toString(), Modifier.weight(1f))
                    }
                    val energyChange = reflection.averageEnergyChangeTenths
                    Text(
                        "میانگین تغییر انرژی: ${energyChange?.let { (if (it > 0) "+" else "") + "%.1f".format(java.util.Locale.ROOT, it / 10.0) } ?: "داده کافی نیست"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text("روند هفت‌روزه بازخورد", fontWeight = FontWeight.Medium)
                    reflection.recentDays.forEach { day ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("${PersianDate.format(day.date)} · ${day.feedbackCount} جلسه", style = MaterialTheme.typography.bodySmall)
                            Text(
                                day.averageFocusTenths?.let { "تمرکز ${"%.1f".format(java.util.Locale.ROOT, it / 10.0)}/۵" } ?: "بدون بازخورد",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Text("این شاخص‌ها خوداظهاری‌اند؛ آن‌ها را با دقت آزمون یا کیفیت اجرای آزمایشگاه یکی ندان.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text("بازخورد تجربه یادگیری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text("این بازخورد خوداظهاری است و از امتیاز آزمون یا سنجش عملکرد جدا نگه داشته می‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        val completedSessionsForFeedback = sessions
        if (completedSessionsForFeedback.isEmpty()) {
            EmptyMessage("پس از پایان اولین جلسه، می‌توانی تجربه یادگیری را ثبت کنی.")
        } else {
            completedSessionsForFeedback.forEach { session ->
                val savedFeedback = feedbackBySession[session.id]
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(session.topicTitle, fontWeight = FontWeight.SemiBold)
                        val elapsedSeconds = ((session.endedAt ?: session.startedAt) - session.startedAt).coerceAtLeast(0L) / 1000L
                        Text("${PersianDate.format(Instant.ofEpochMilli(session.startedAt).atZone(ZoneId.systemDefault()).toLocalDate())} · ${elapsedSeconds / 60L} دقیقه", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(if (savedFeedback == null) "بازخوردی ثبت نشده" else "درک: ${savedFeedback.comprehension}/۵ · تمرکز: ${savedFeedback.focus}/۵ · دشواری: ${savedFeedback.perceivedDifficulty}/۵", style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = {
                            feedbackComprehension = savedFeedback?.comprehension ?: 3
                            feedbackDifficulty = savedFeedback?.perceivedDifficulty ?: 3
                            feedbackFocus = savedFeedback?.focus ?: 3
                            feedbackEnergyBefore = savedFeedback?.energyBefore ?: 3
                            feedbackEnergyAfter = savedFeedback?.energyAfter ?: 3
                            feedbackNote = savedFeedback?.note.orEmpty()
                            selectedFeedbackSessionId = session.id
                        }) { Text(if (savedFeedback == null) "ثبت بازخورد" else "ویرایش بازخورد") }
                    }
                }
            }
        }
        Text("زمان‌ها با شروع و پایان دستی جلسه در موتور یادگیری محاسبه می‌شوند؛ زمان بیکاری یا توقف دستگاه به‌صورت خودکار تشخیص داده نمی‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("فعالیت هفت روز اخیر", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                snapshot.recentActivity.forEach { day ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Column(Modifier.width(76.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(day.label, style = MaterialTheme.typography.labelSmall)
                            Text(day.dateLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LinearProgressIndicator(
                            progress = { day.sessionMinutes.toFloat() / maxActivity.toFloat() },
                            modifier = Modifier.weight(1f)
                        )
                        Text("${day.sessionMinutes} د", modifier = Modifier.size(width = 38.dp, height = 24.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
                Text("نمودار بر اساس مدت جلسه‌هایی است که در همان روز شروع و به‌صورت دستی پایان داده شده‌اند. تعداد آیتم‌های آموزشی به‌روزشده در همان روز: ${snapshot.recentActivity.sumOf { it.updatedItems }} مورد.", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Text("وضعیت برنامه‌ریزی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("کارهای باز", snapshot.openTasks.toString(), Modifier.weight(1f))
            MetricCard("کارهای عقب‌افتاده", snapshot.overdueTasks.toString(), Modifier.weight(1f))
            MetricCard("کارهای تکمیل‌شده", snapshot.completedTasks.toString(), Modifier.weight(1f))
        }
        Text("تحلیل فصل‌ها و نقاط نیازمند تمرین", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (snapshot.chapters.isEmpty()) {
            EmptyMessage("هنوز محتوای آموزشی تأییدشده‌ای برای تحلیل فصل‌ها وجود ندارد.")
        } else {
            snapshot.chapters.forEach { chapter ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text(chapter.title, modifier = Modifier.weight(1f), fontWeight = FontWeight.SemiBold)
                            if (chapter.needsPractice) Text("نیازمند تمرین", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelSmall)
                        }
                        val chapterCompletion = if (chapter.totalItems == 0) 0f else chapter.completedItems.toFloat() / chapter.totalItems
                        LinearProgressIndicator(progress = { chapterCompletion }, modifier = Modifier.fillMaxWidth())
                        Text("${chapter.completedItems} از ${chapter.totalItems} مطلب · دقت ${chapter.accuracyPercent}٪ · ${chapter.attempts} تلاش", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (chapter.needsPractice) Text("پیشنهاد: این فصل را با تمرین و مرور فعال دوباره بررسی کن.", style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        PageButtons(page, slice.more) { page = it }
        Text("حریم خصوصی: این گزارش فقط از محتوای آموزشی، پیشرفت و کارهای برنامه‌ریز استفاده می‌کند؛ متن دفتر روزانه و صندوق ورودی وارد گزارش نمی‌شود و داده‌ای به سرور ارسال نمی‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val selectedSession = sessions.firstOrNull { it.id == selectedFeedbackSessionId }
    if (selectedSession != null) {
        AlertDialog(
            onDismissRequest = { selectedFeedbackSessionId = null },
            title = { Text("بازخورد جلسه یادگیری") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("درک مطلب: ${feedbackComprehension}/۵")
                    Slider(value = feedbackComprehension.toFloat(), onValueChange = { feedbackComprehension = it.roundToInt() }, valueRange = 1f..5f, steps = 3)
                    Text("دشواری ادراک‌شده: ${feedbackDifficulty}/۵")
                    Slider(value = feedbackDifficulty.toFloat(), onValueChange = { feedbackDifficulty = it.roundToInt() }, valueRange = 1f..5f, steps = 3)
                    Text("تمرکز: ${feedbackFocus}/۵")
                    Slider(value = feedbackFocus.toFloat(), onValueChange = { feedbackFocus = it.roundToInt() }, valueRange = 1f..5f, steps = 3)
                    Text("انرژی پیش از جلسه: ${feedbackEnergyBefore}/۵")
                    Slider(value = feedbackEnergyBefore.toFloat(), onValueChange = { feedbackEnergyBefore = it.roundToInt() }, valueRange = 1f..5f, steps = 3)
                    Text("انرژی پس از جلسه: ${feedbackEnergyAfter}/۵")
                    Slider(value = feedbackEnergyAfter.toFloat(), onValueChange = { feedbackEnergyAfter = it.roundToInt() }, valueRange = 1f..5f, steps = 3)
                    OutlinedTextField(value = feedbackNote, onValueChange = { if (it.length <= 2000) feedbackNote = it }, label = { Text("یادداشت اختیاری") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val sessionId = selectedSession.id
                    scope.launch {
                        userDb.learningSessionFeedbackDao().upsert(
                            LearningSessionFeedbackEntity(
                                sessionId = sessionId,
                                comprehension = feedbackComprehension,
                                perceivedDifficulty = feedbackDifficulty,
                                focus = feedbackFocus,
                                energyBefore = feedbackEnergyBefore,
                                energyAfter = feedbackEnergyAfter,
                                note = feedbackNote.trim().ifBlank { null }
                            )
                        )
                    }
                    selectedFeedbackSessionId = null
                }) { Text("ذخیره") }
            },
            dismissButton = { TextButton(onClick = { selectedFeedbackSessionId = null }) { Text("انصراف") } }
        )
    }
}

@Composable
fun BookmarksScreen(db: AppDatabase, userDb: UserDatabase, onOpenItem: (String) -> Unit) {
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var pendingRemoval by remember { mutableStateOf<String?>(null) }
    var removingBookmark by remember { mutableStateOf(false) }
    var bookmarkMessage by remember { mutableStateOf("") }

    var page by remember(query) { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("نشانک‌ها", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        OutlinedTextField(query, { query = it.take(160) }, Modifier.fillMaxWidth(), label = { Text("جست‌وجو در نشانک‌ها") }, singleLine = true)
        if (bookmarkMessage.isNotBlank()) {
            Text(bookmarkMessage, style = MaterialTheme.typography.bodySmall, color = if (bookmarkMessage.startsWith("حذف نشانک ناموفق")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        }
        val saved = studyState(db, userDb, query, page, debounce = query.isNotBlank()) {
            StudyPagesRepository(db, userDb).saved(query, page)
        } ?: return@Column
        val visible = saved.entries
        Text(PersianDate.toPersianDigits("${saved.total} نشانک ذخیره‌شده"))
        PageButtons(page, saved.hasNext) { page = it }
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (visible.isEmpty()) {
                item { EmptyMessage(if (saved.total == 0) "هنوز نشانکی ذخیره نشده است." else "نشانکی با این عبارت پیدا نشد.") }
            }
            items(visible, key = { it.uid }) { item ->
                Card(Modifier.fillMaxWidth()) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(
                            Modifier.weight(1f).clickable(enabled = item.available || item.uid.startsWith(com.mindunlock.app.library.LIBRARY_UID_PREFIX)) { onOpenItem(item.uid) },
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(if (item.available) item.title ?: "بدون عنوان" else if(item.uid.startsWith(com.mindunlock.app.library.LIBRARY_UID_PREFIX)) "باز کردن نشانک دانشنامه کامل" else "مطلب این نشانک روی دستگاه موجود نیست", fontWeight = FontWeight.SemiBold)
                            Text(kindLabel(item.type), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            if (!item.summary.isNullOrBlank()) {
                                Text(cleanHtml(item.summary), maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        IconButton(onClick = { pendingRemoval = item.uid }) {
                            Icon(Icons.Default.Delete, contentDescription = "حذف نشانک")
                        }
                    }
                }
            }
        }
    }

    pendingRemoval?.let { uid ->
        AlertDialog(
            onDismissRequest = { pendingRemoval = null },
            title = { Text("حذف نشانک") },
            text = { Text("این مطلب از فهرست نشانک‌ها حذف شود؟ محتوای اصلی و یادداشت‌های آن پاک نمی‌شوند.") },
            confirmButton = {
                TextButton(
                    enabled = !removingBookmark,
                    onClick = {
                        if (!removingBookmark) {
                            removingBookmark = true
                            scope.launch {
                                try {
                                    userDb.bookmarkDao().delete(uid)
                                    bookmarkMessage = "نشانک حذف شد؛ محتوای اصلی دست‌نخورده باقی ماند."
                                    pendingRemoval = null
                                } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                    throw cancelled
                                } catch (_: Exception) {
                                    bookmarkMessage = "حذف نشانک ناموفق بود؛ دوباره تلاش کن."
                                } finally {
                                    removingBookmark = false
                                }
                            }
                        }
                    }
                ) { Text(if (removingBookmark) "در حال حذف…" else "حذف نشانک") }
            },
            dismissButton = { TextButton(enabled = !removingBookmark, onClick = { pendingRemoval = null }) { Text("انصراف") } }
        )
    }
}

@Composable
fun SettingsScreen(
    userDb: UserDatabase,
    preferences: android.content.SharedPreferences,
    theme: String,
    onThemeChange: (String) -> Unit,
    onFontScaleChange: (Float) -> Unit,
    onLockApp: () -> Unit,
    onOpenSync: () -> Unit
) {
    var crashReportPreview by remember { mutableStateOf("") }
    val diagnosticContext = LocalContext.current
    val context = LocalContext.current
    var fontScale by remember { mutableStateOf(preferences.getFloat("font_scale", 1f).coerceIn(0.85f, 1.35f)) }
    var readingLineSpacing by remember { mutableStateOf(preferences.getFloat("reading_line_spacing", 1.45f).coerceIn(1.1f, 2.2f)) }
    var readingHorizontalMargin by remember { mutableStateOf(preferences.getFloat("reading_horizontal_margin", 16f).coerceIn(8f, 32f)) }
    var keepScreenOnWhileReading by remember { mutableStateOf(preferences.getBoolean("keep_screen_on_while_reading", false)) }
    var newAppPassword by remember { mutableStateOf("") }
    var passwordMessage by remember { mutableStateOf("") }
    var settingsMessage by remember { mutableStateOf("") }
    var showResetDialog by remember { mutableStateOf(false) }
    var diagnosticsRunning by remember { mutableStateOf(false) }
    var diagnosticsReport by remember { mutableStateOf("") }
    var showDeletePersonalDataDialog by remember { mutableStateOf(false) }
    var deletingPersonalData by remember { mutableStateOf(false) }
    val settingsScope = rememberCoroutineScope()

    var cacheBytes by remember { mutableStateOf(0L) }
    var storageBytes by remember { mutableStateOf(0L) }
    var storageBusy by remember { mutableStateOf(false) }
    fun refreshStorage(clearCache: Boolean = false) {
        if (storageBusy) return
        storageBusy = true
        settingsScope.launch {
            try {
                val (cache, data) = withContext(Dispatchers.IO) {
                    if (clearCache) inspectStorage(context.cacheDir, clearCache = true)
                    val databases = context.getDatabasePath("mindunlock.db").parentFile
                    inspectStorage(context.cacheDir) to
                        (inspectStorage(context.filesDir) + (databases?.let { inspectStorage(it) } ?: 0L))
                }
                cacheBytes = cache
                storageBytes = data
                if (clearCache) settingsMessage = "حافظهٔ موقت پاک شد."
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                settingsMessage = "بررسی یا پاک‌سازی فضای ذخیره‌سازی کامل نشد."
            } finally { storageBusy = false }
        }
    }
    LaunchedEffect(context) { refreshStorage() }
    val appVersion = remember {
        runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "نامشخص"
        }.getOrDefault("نامشخص")
    }

    fun runHealthCheck() {
        if (diagnosticsRunning) return
        diagnosticsRunning = true
        settingsScope.launch {
            try {
                val report = withContext(Dispatchers.IO) {
                    val databaseOk = runCatching {
                        userDb.openHelper.readableDatabase.query("SELECT 1").use { it.moveToFirst() }
                    }.getOrDefault(false)
                    val storageOk = runCatching {
                        val probe = java.io.File(context.cacheDir, "mindunlock-health-" + System.currentTimeMillis() + ".tmp")
                        probe.writeText("ok", Charsets.UTF_8)
                        val readable = probe.readText(Charsets.UTF_8) == "ok"
                        val removed = probe.delete()
                        readable && removed
                    }.getOrDefault(false)
                    buildList {
                        add("پایگاه‌داده محلی: " + if (databaseOk) "سالم" else "خطا در اجرای Query")
                        add("ذخیره‌سازی خصوصی: " + if (storageOk) "خواندن/نوشتن موفق" else "خطا در خواندن یا نوشتن")
                        add("گزارش کرش قبلی: " + if (CrashDiagnostics.readLastReport(context).isBlank()) "گزارشی ثبت نشده" else "گزارش موجود است")
                        add("نسخه: $appVersion · Android ${android.os.Build.VERSION.RELEASE} · API ${android.os.Build.VERSION.SDK_INT}")
                    }
                }
                diagnosticsReport = report.joinToString("\n")
            } catch (error: Exception) {
                diagnosticsReport = "اجرای عیب‌یابی کامل نشد: ${error.message ?: error.javaClass.simpleName}"
            } finally {
                diagnosticsRunning = false
            }
        }
    }

    Column(
        Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("مرکز تنظیمات MindUnlock", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text("تنظیمات ظاهری، مطالعه، امنیت، فضای ذخیره‌سازی و اتصال را از این بخش مدیریت کن.", style = MaterialTheme.typography.bodyMedium)


        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("۱. ظاهر و نمایش", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("قالب رنگی برنامه")
                listOf("dark" to "تیره", "light" to "روشن", "sepia" to "سپیا · مناسب مطالعه").forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onThemeChange(option.first) }.padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = theme == option.first, onClick = { onThemeChange(option.first) })
                        Text(option.second)
                    }
                }
                HorizontalDivider()
                Text("اندازه نوشته‌های برنامه: " + String.format(java.util.Locale.US, "%.0f", fontScale * 100f) + "٪")
                Slider(
                    value = fontScale,
                    onValueChange = {
                        fontScale = it
                        onFontScaleChange(it)
                    },
                    valueRange = 0.85f..1.35f
                )
                Text("این گزینه اندازه متن بخش‌های مختلف برنامه را تغییر می‌دهد.", style = MaterialTheme.typography.bodySmall)
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("۲. تنظیمات مطالعه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("فاصله خطوط: " + String.format(java.util.Locale.US, "%.2f", readingLineSpacing) + " برابر")
                Slider(
                    value = readingLineSpacing,
                    onValueChange = {
                        readingLineSpacing = it
                        preferences.edit().putFloat("reading_line_spacing", it).apply()
                    },
                    valueRange = 1.1f..2.2f
                )
                Text("حاشیه افقی متن: " + String.format(java.util.Locale.US, "%.0f", readingHorizontalMargin) + " dp")
                Slider(
                    value = readingHorizontalMargin,
                    onValueChange = {
                        readingHorizontalMargin = it
                        preferences.edit().putFloat("reading_horizontal_margin", it).apply()
                    },
                    valueRange = 8f..32f
                )
                OutlinedButton(
                    onClick = {
                        keepScreenOnWhileReading = !keepScreenOnWhileReading
                        preferences.edit().putBoolean("keep_screen_on_while_reading", keepScreenOnWhileReading).apply()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (keepScreenOnWhileReading) "روشن ماندن صفحه هنگام مطالعه: فعال" else "روشن ماندن صفحه هنگام مطالعه: غیرفعال")
                }
                Text("تنظیمات فاصله خطوط، حاشیه و روشن‌ماندن صفحه بلافاصله ذخیره می‌شوند.", style = MaterialTheme.typography.bodySmall)
            }
        }



        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("۴. امنیت و قفل برنامه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    if (com.mindunlock.app.AppLock.isConfigured(preferences)) "قفل برنامه فعال است؛ رمز به‌صورت هش‌شده نگهداری می‌شود."
                    else "هنوز رمز قفل تنظیم نشده است.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = newAppPassword,
                    onValueChange = {
                        newAppPassword = it
                        passwordMessage = ""
                    },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("رمز جدید (حداقل ۴ کاراکتر)") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                Button(
                    enabled = newAppPassword.length >= 4,
                    onClick = {
                        runCatching {
                            com.mindunlock.app.AppLock.setPassword(preferences, newAppPassword.toCharArray())
                        }.onSuccess {
                            newAppPassword = ""
                            passwordMessage = "رمز قفل با موفقیت تغییر کرد."
                        }.onFailure {
                            passwordMessage = it.message ?: "تغییر رمز ناموفق بود."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("ذخیره رمز جدید") }
                if (passwordMessage.isNotBlank()) {
                    Text(passwordMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
                OutlinedButton(onClick = onLockApp, modifier = Modifier.fillMaxWidth()) {
                    Text("قفل‌کردن برنامه اکنون")
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("۵. فضای ذخیره‌سازی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "داده‌های خصوصی برنامه: " + String.format(java.util.Locale.US, "%.1f", storageBytes / (1024.0 * 1024.0)) + " مگابایت"
                )
                Text(
                    "حافظه موقت: " + String.format(java.util.Locale.US, "%.1f", cacheBytes / (1024.0 * 1024.0)) + " مگابایت"
                )
                Text("پاک‌سازی حافظهٔ موقت یادداشت‌ها، پیشرفت و نشانک‌ها را حفظ می‌کند.", style = MaterialTheme.typography.bodySmall)
                if (storageBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
                OutlinedButton(
                    onClick = { refreshStorage(clearCache = true) },
                    enabled = !storageBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("پاک‌سازی امن حافظهٔ موقت") }
                TextButton(
                    onClick = { refreshStorage() },
                    enabled = !storageBusy,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("به‌روزرسانی اطلاعات حافظه") }
                if (settingsMessage.isNotBlank()) {
                    Text(settingsMessage, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("۶. اتصال، همگام‌سازی و حریم خصوصی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("این نسخه محتوای آموزشی را از سرور ویندوز دریافت می‌کند. یادداشت‌ها، نشانک‌ها و پیشرفت کاربر در پایگاه‌داده خصوصی همین دستگاه نگهداری می‌شوند و در قرارداد فعلی به سرور ارسال نمی‌شوند.", style = MaterialTheme.typography.bodySmall)
                Text("اتصال HTTP را فقط در شبکه محلی مورداعتماد استفاده کن و پورت سرور ویندوز را در اینترنت عمومی منتشر نکن.", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Button(onClick = onOpenSync, modifier = Modifier.fillMaxWidth()) {
                    Text("بازکردن تنظیمات اتصال به سرور ویندوز")
                }
                HorizontalDivider()
                Text("حذف دائمی اطلاعات شخصی", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                Text("این عملیات فقط داده‌های کاربر و نسخه‌های اضطراری داخلی را حذف می‌کند؛ کتابخانه آموزشی، تنظیمات برنامه و رمز قفل باقی می‌مانند. فایل‌های پشتیبان صادرشده در حافظه یا فضای ابری نیز باید جداگانه حذف شوند.", style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = { showDeletePersonalDataDialog = true },
                    enabled = !deletingPersonalData,
                    modifier = Modifier.fillMaxWidth()
                ) { Text(if (deletingPersonalData) "در حال حذف اطلاعات..." else "حذف همه اطلاعات شخصی", color = MaterialTheme.colorScheme.error) }
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("آزمون سلامت اجزای برنامه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("این آزمون پایگاه‌داده، ذخیره‌سازی و گزارش کرش را بررسی می‌کند.", style = MaterialTheme.typography.bodySmall)
                Button(onClick = { runHealthCheck() }, enabled = !diagnosticsRunning, modifier = Modifier.fillMaxWidth()) {
                    Text(if (diagnosticsRunning) "در حال بررسی اجزا…" else "اجرای بررسی سلامت")
                }
                if (diagnosticsRunning) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                if (diagnosticsReport.isNotBlank()) {
                    Text(diagnosticsReport, style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = {
                            val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                            if (clipboard != null) {
                                clipboard.setPrimaryClip(android.content.ClipData.newPlainText("MindUnlock health check", diagnosticsReport))
                                settingsMessage = "نتیجه بررسی سلامت کپی شد."
                            } else settingsMessage = "دسترسی به کلیپ‌بورد ممکن نشد."
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("کپی نتیجه بررسی سلامت") }
                }
                HorizontalDivider()
                Text("گزارش آخرین کرش", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text("خطاهای برنامه به‌صورت محلی ذخیره می‌شوند؛ گزارش شامل زمان، نسخه اندروید، دستگاه و Stack trace است.", style = MaterialTheme.typography.bodySmall)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { settingsScope.launch { crashReportPreview = withContext(Dispatchers.IO) { CrashDiagnostics.readLastReport(diagnosticContext).takeLast(5000) } } }, modifier = Modifier.weight(1f)) { Text("بررسی گزارش ذخیره‌شده") }
                    OutlinedButton(onClick = { CrashDiagnostics.shareLastReport(diagnosticContext) }, modifier = Modifier.weight(1f)) { Text("ارسال / اشتراک گزارش") }
                }
                if (crashReportPreview.isNotBlank()) {
                    Text(crashReportPreview.takeLast(5000), style = MaterialTheme.typography.bodySmall, maxLines = 14, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
                Text("۷. درباره برنامه و عیب‌یابی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text("MindUnlock · نسخه " + appVersion)
                Text("Android " + android.os.Build.VERSION.RELEASE + " · API " + android.os.Build.VERSION.SDK_INT, style = MaterialTheme.typography.bodySmall)
                Text("شناسه بسته: " + context.packageName, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(
                    onClick = {
                        val report = "MindUnlock " + appVersion +
                            "\nAndroid " + android.os.Build.VERSION.RELEASE +
                            " (API " + android.os.Build.VERSION.SDK_INT + ")" +
                            "\nPackage: " + context.packageName +
                            "\nTheme: " + theme +
                            "\nFont scale: " + fontScale +
                            "\nCache bytes: " + cacheBytes +
                            "\nPrivate data bytes: " + storageBytes
                        val clipboard = context.getSystemService(android.content.ClipboardManager::class.java)
                        if (clipboard != null) {
                            clipboard.setPrimaryClip(android.content.ClipData.newPlainText("MindUnlock diagnostics", report))
                            settingsMessage = "گزارش فنی در کلیپ‌بورد کپی شد."
                        } else {
                            settingsMessage = "دسترسی به کلیپ‌بورد ممکن نشد."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("کپی گزارش فنی برای پشتیبانی") }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = android.net.Uri.parse("package:" + context.packageName)
                                }
                            )
                        }.onFailure {
                            settingsMessage = "بازکردن تنظیمات اندروید ناموفق بود."
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("بازکردن تنظیمات سیستمی برنامه") }
                OutlinedButton(onClick = { showResetDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Text("بازنشانی تنظیمات برنامه")
                }
            }
        }
    }

    if (showDeletePersonalDataDialog) {
        AlertDialog(
            onDismissRequest = { if (!deletingPersonalData) showDeletePersonalDataDialog = false },
            title = { Text("حذف برگشت‌ناپذیر اطلاعات شخصی؟") },
            text = {
                Text("همه یادداشت‌ها، نشانک‌ها، کارها، صندوق ورودی، دفتر روزانه، موضوعات بعدی، پیشرفت مطالعه، جلسه‌ها، بازخوردها، پروفایل یادگیری و گراف دانش از این دستگاه حذف می‌شوند. نسخه‌های اضطراری بازیابی و گزارش‌های عیب‌یابی داخلی نیز پاک می‌شوند. این کار قابل بازگشت نیست و جایگزین ساخت فایل پشتیبان نیست.")
            },
            confirmButton = {
                Button(
                    enabled = !deletingPersonalData,
                    onClick = {
                        deletingPersonalData = true
                        settingsScope.launch {
                            try {
                                UserDataBackupManager.deleteAllPersonalData(context, userDb)
                                crashReportPreview = ""
                                refreshStorage()
                                settingsMessage = "همه داده‌های شخصی محلی حذف شدند. کتابخانه آموزشی و تنظیمات برنامه حفظ شده‌اند."
                                showDeletePersonalDataDialog = false
                            } catch (error: Exception) {
                                settingsMessage = "حذف کامل نشد: ${error.message ?: "خطای نامشخص"}"
                            } finally {
                                deletingPersonalData = false
                            }
                        }
                    }
                ) { Text(if (deletingPersonalData) "در حال حذف..." else "حذف دائمی") }
            },
            dismissButton = {
                TextButton(onClick = { showDeletePersonalDataDialog = false }, enabled = !deletingPersonalData) { Text("انصراف") }
            }
        )
    }


    if (showResetDialog) {
        AlertDialog(
            onDismissRequest = { showResetDialog = false },
            title = { Text("بازنشانی همه تنظیمات؟") },
            text = { Text("قالب، اندازه متن، فاصله خطوط، حاشیه مطالعه و روشن‌ماندن صفحه به حالت پیش‌فرض بازمی‌گردند. رمز قفل، یادداشت‌ها، نشانک‌ها، پیشرفت حذف نمی‌شوند.") },
            confirmButton = {
                Button(onClick = {
                    onThemeChange("light")
                    fontScale = 1f
                    onFontScaleChange(1f)
                    readingLineSpacing = 1.45f
                    readingHorizontalMargin = 16f
                    keepScreenOnWhileReading = false
                    preferences.edit()
                        .putString("theme", "light")
                        .putFloat("font_scale", 1f)
                        .putFloat("reading_line_spacing", 1.45f)
                        .putFloat("reading_horizontal_margin", 16f)
                        .putBoolean("keep_screen_on_while_reading", false)
                        .apply()
                    settingsMessage = "تنظیمات بازنشانی شد؛ اطلاعات شخصی و رمز قفل حفظ شده‌اند."
                    showResetDialog = false
                }) { Text("تأیید بازنشانی") }
            },
            dismissButton = {
                TextButton(onClick = { showResetDialog = false }) { Text("انصراف") }
            }
        )
    }
}


@Composable
fun SyncScreen(repository: SyncRepository, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    val windowsContext = LocalContext.current
    var host by remember { mutableStateOf(repository.savedHost()) }
    var port by remember { mutableStateOf(repository.savedPort().toString()) }
    var username by remember { mutableStateOf("admin") }
    var password by remember(host, port, username) { mutableStateOf("") }
    val cleartext = host.trim().startsWith("http://",ignoreCase = true)
    var legacyConsent by remember(host,port) { mutableStateOf(false) }
    var includeImages by remember(host,port) { mutableStateOf(false) }
    val endpointAllowed = !cleartext || legacyConsent
    var manifest by remember(host,port,username,legacyConsent) { mutableStateOf<List<ManifestChapter>>(emptyList()) }
    var manifestPage by remember { mutableIntStateOf(0) }
    val selected = remember(host,port,username,legacyConsent) { mutableStateListOf<String>() }
    var busy by remember { mutableStateOf(false) }
    var syncJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    var message by remember { mutableStateOf("آدرس IP رایانه‌ای را وارد کن که برنامهٔ ویندوز روی آن اجراست.") }
    var progress by remember { mutableStateOf(0f) }
    var progressText by remember { mutableStateOf("") }
    var diagnostic by remember(host,port,username) { mutableStateOf<com.mindunlock.app.data.repository.ConnectionDiagnostics?>(null) }
    var diagnosticBusy by remember { mutableStateOf(false) }
    val pending by repository.pendingSelection.collectAsStateWithLifecycle(initialValue = null)
    val remaining = pending?.remaining ?: -1
    var confirmForget by remember { mutableStateOf(false) }
    val editable = !busy && !diagnosticBusy

    fun startTransfer(resume: Boolean) {
        busy = true
        progress = 0f
        progressText = "در حال بررسی نشست و فهرست…"
        val ids = selected.toHashSet()
        val chosen = manifest.filter { it.id in ids }
        val update: (Int, Int, String) -> Unit = { current, total, title ->
            progress = (current - 1).toFloat() / total
            progressText = "$current از $total · $title"
        }
        syncJob = scope.launch {
            try {
                val result = if (resume) repository.resumeSelected(host, port.toInt(), manifest, update)
                    else repository.syncSelected(host, port.toInt(), chosen, includeImages, update)
                progress = 1f
                progressText = result.failures.take(5).joinToString("\n")
                selected.clear()
                message = "دریافت‌شده ${result.downloaded} فصل · بدون تغییر ${result.skipped} فصل · خطا ${result.failures.size}"
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                progress = 0f
                progressText = ""
                message = "دریافت متوقف شد. فصل‌های ثبت‌شده محفوظ‌اند."
                throw cancelled
            } catch (error: Exception) {
                progress = 0f
                message = error.message ?: "دریافت کامل نشد. دوباره به ویندوز وصل شوید."
            } finally {
                password = ""
                busy = false
                syncJob = null
            }
        }
    }

    if (confirmForget) {
        AlertDialog(
            onDismissRequest = { confirmForget = false },
            title = { Text("کنار گذاشتن صف دریافت") },
            text = { Text("فقط انتخاب‌های نیمه‌تمام پاک می‌شوند. فصل‌های دریافت‌شده، تصویرها و اطلاعات شخصی محفوظ می‌مانند.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmForget = false
                    busy = true
                    scope.launch {
                        try {
                            repository.forgetSelection()
                            selected.clear()
                            progress = 0f
                            message = "اکنون می‌توانید فصل‌های دیگری انتخاب کنید."
                        } catch (_: Exception) {
                            message = "تغییر صف انجام نشد."
                        } finally { busy = false }
                    }
                }) { Text("کنار گذاشتن صف") }
            },
            dismissButton = { TextButton(onClick = { confirmForget = false }) { Text("بازگشت") } }
        )
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        Text("اتصال به سرور ویندوز", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        OutlinedTextField(host, { host = it }, Modifier.fillMaxWidth(), enabled = editable, label = { Text("IP یا نام میزبان ویندوز") }, singleLine = true, placeholder = { Text("مثلاً 192.168.1.10") })
        OutlinedTextField(port, { port = it.filter(Char::isDigit).take(5) }, Modifier.fillMaxWidth(), enabled = editable, label = { Text("پورت") }, singleLine = true)
        OutlinedTextField(username, { username = it }, Modifier.fillMaxWidth(), enabled = editable, label = { Text("نام کاربری ویندوز") }, singleLine = true)
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), enabled = editable, label = { Text("رمز برنامهٔ ویندوز") }, singleLine = true, visualTransformation = PasswordVisualTransformation())
        Row {
            OutlinedButton(enabled=editable, onClick={ host="http://"+host.trim().substringAfter("://").trimEnd('/').substringBefore(':') }) { Text("HTTP محلی") }
            TextButton(enabled=editable, onClick={ host="https://"+host.trim().substringAfter("://").trimEnd('/').substringBefore(':') }) { Text("HTTPS") }
        }
        Text("برای سرور عادی ویندوز، ابتدا HTTP محلی و سپس IP رایانه و پورت جداگانه را وارد کن. پیش‌فرض HTTPS است. پورت را مطابق سرور وارد کنید. برای نسخهٔ قدیمی در شبکهٔ محلی، نشانی را با http:// شروع کنید.", style = MaterialTheme.typography.bodySmall)
        if (cleartext) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = legacyConsent, enabled = editable, onCheckedChange = { legacyConsent = it })
                Text("ارسال رمز و محتوای بدون رمزنگاری به این رایانه در شبکهٔ محلی را برای همین نوبت می‌پذیرم.", color = MaterialTheme.colorScheme.error)
            }
        }
        OutlinedButton(
            enabled = editable && endpointAllowed && host.isNotBlank() && ((port.toIntOrNull() ?: 0) in 1..65535),
            onClick = {
                diagnosticBusy = true; diagnostic = null
                scope.launch {
                    diagnostic = repository.diagnoseConnection(host, port.toIntOrNull() ?: 82, username, password)
                    diagnosticBusy = false
                }
            }, modifier = Modifier.fillMaxWidth()
        ) { if (diagnosticBusy) CircularProgressIndicator(Modifier.size(18.dp)) else Text("عیب‌یابی مرحله‌ای اتصال") }
        Button(enabled=editable && endpointAllowed && host.isNotBlank() && password.isNotBlank(), modifier=Modifier.fillMaxWidth(), onClick={
            busy=true
            message="در حال دریافت و کنترل بانک دانشنامه…"
            syncJob=scope.launch {
                try {
                    val count=repository.downloadLibrary(host,port.toInt(),username,password)
                    message="دانشنامه به‌روز شد. $count رکورد در بخش مطالعه در دسترس است."
                } catch (e:kotlinx.coroutines.CancellationException) { throw e }
                catch(e:Exception) { message=e.message ?: "دریافت ناموفق بود. عیب‌یابی اتصال را اجرا کن." }
                finally { busy=false; password=""; syncJob=null }
            }
        }) { Text("دریافت کامل دانشنامه، نکته‌ها و آزمون‌ها") }
        OutlinedButton(enabled=editable && endpointAllowed && host.isNotBlank(), onClick={
            try {
                val url=com.mindunlock.app.data.repository.SyncEndpointPolicy.baseUrl(host,port.toInt())
                windowsContext.startActivity(Intent(Intent.ACTION_VIEW,android.net.Uri.parse(url.trimEnd('/') + "/mobile-workspace")))
            } catch(e:Exception) { message="نشانی و مرورگر را بررسی کن." }
        }) { Text("فضای کار ویندوز در مرورگر") }
        diagnostic?.let { d ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("گزارش عیب‌یابی", fontWeight = FontWeight.Bold)
                    Text("۱. دسترسی IP و پورت (TCP): ${if (d.tcpReachable) "موفق" else "ناموفق"}")
                    Text("۲. پاسخ سرویس HTTP: ${if (d.httpReachable) "موفق" else "ناموفق"}")
                    Text("۳. احراز هویت: ${if (d.authenticated) "موفق" else "ناموفق / انجام‌نشده"}")
                    Text("۴. دریافت فهرست محتوا: ${if (d.manifestAvailable) "موفق" else "ناموفق / انجام‌نشده"}")
                    Text(d.message, color = if (d.manifestAvailable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error)
                }
            }
        }
        Button(enabled = editable && endpointAllowed && host.isNotBlank() && ((port.toIntOrNull() ?: 0) in 1..65535), onClick = {
            busy = true; message = "در حال اتصال و دریافت فهرست فصل‌ها…"; manifest = emptyList(); manifestPage = 0; selected.clear()
            progress = 0f
            syncJob = scope.launch {
                runCatching { repository.fetchManifest(host, port.toIntOrNull() ?: 82, username, password) }
                    .onSuccess { data ->
                        manifest = data
                        selected.clear()
                        message = "${data.size} فصل در دسترس است."
                    }
                    .onFailure { message = if (it is kotlinx.coroutines.CancellationException) "بررسی متوقف شد." else it.message ?: "اتصال ناموفق بود." }
                password = ""
                syncJob = null
                busy = false
            }
        }, modifier = Modifier.fillMaxWidth()) { if (busy) CircularProgressIndicator(Modifier.size(18.dp)) else Text("بررسی اتصال و نمایش محتوا") }
        Text(message, style = MaterialTheme.typography.bodyMedium, color = if (message.contains("ناموفق") || message.contains("لازم") || message.contains("رمز")) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary)
        if (remaining > 0) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("دریافت نیمه‌تمام · $remaining فصل", fontWeight = FontWeight.Bold)
                    Text(if (pending?.images == true) "متن و تصویرهای مطالعه" else "فقط متن فصل‌ها")
                    if (manifest.isEmpty()) Text("با همان حساب به همان رایانه متصل شوید و فهرست را بگیرید.")
                    Button(onClick = { startTransfer(true) }, enabled = editable && endpointAllowed && manifest.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth()) { Text("ادامهٔ دریافت فصل‌های باقی‌مانده") }
                    TextButton(onClick = { confirmForget = true }, enabled = editable) { Text("کنار گذاشتن صف و انتخاب دوباره") }
                }
            }
        }
        if (manifest.isNotEmpty() && remaining == 0 && syncJob == null) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("انتخاب فصل‌ها (${selected.size}/${manifest.size})", fontWeight = FontWeight.Bold)
                TextButton(enabled = editable, onClick = { if (selected.size == manifest.size) selected.clear() else { selected.clear(); selected.addAll(manifest.map { it.id }) } }) { Text(if (selected.size == manifest.size) "لغو همه" else "انتخاب همه") }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(enabled = manifestPage > 0, onClick = { manifestPage-- }) { Text("قبلی") }
                Text("صفحه ${manifestPage+1} از ${(manifest.size+39)/40}")
                TextButton(enabled = (manifestPage+1)*40 < manifest.size, onClick = { manifestPage++ }) { Text("بعدی") }
            }
            manifest.asSequence().drop(manifestPage*40).take(40).toList().forEach { ch ->
                Card {
                    Row(Modifier.fillMaxWidth().clickable(enabled = editable) {
                        if (selected.contains(ch.id)) selected.remove(ch.id) else selected.add(ch.id)
                    }.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = selected.contains(ch.id), enabled = editable, onCheckedChange = { checked -> if (checked) selected.add(ch.id) else selected.remove(ch.id) })
                        Column(Modifier.weight(1f)) {
                            Text(ch.title, fontWeight = FontWeight.SemiBold)
                            Text("${ch.groupName ?: "بدون گروه"} · ${ch.itemCount} مطلب", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = includeImages, enabled = editable, onCheckedChange = { includeImages = it })
                Text("تصویرهای مطالعه هم دریافت شوند (تا ۱۲۸ مگابایت برای هر فصل)")
            }
            Button(enabled = editable && endpointAllowed && selected.isNotEmpty(), onClick = { startTransfer(false) },
                modifier = Modifier.fillMaxWidth()) { Text("دانلود فصل‌های انتخاب‌شده") }
        }
        if (progress > 0f || (busy && manifest.isNotEmpty())) {
            LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
            if (progressText.isNotBlank()) Text(progressText, style = MaterialTheme.typography.bodySmall)
        }
        if (busy && syncJob != null) OutlinedButton(onClick = { syncJob?.cancel() },
            modifier = Modifier.fillMaxWidth()) { Text("لغو همگام‌سازی") }
        OutlinedButton(onClick = onDone, enabled = editable, modifier = Modifier.fillMaxWidth()) { Text("رفتن به کتابخانهٔ آفلاین") }
    }
}

@Composable
private fun EmptyMessage(text: String) {
    Box(Modifier.fillMaxWidth().padding(18.dp), contentAlignment = Alignment.Center) { Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium) }
}

internal fun kindLabel(kind: String?): String = when (kind?.lowercase(Locale.ROOT)) {
    "lesson" -> "درس"
    "question" -> "سؤال"
    "flashcard" -> "فلش‌کارت"
    "command" -> "دستور"
    "lab", "experiment" -> "آزمایشگاه"
    "exercise", "practice" -> "تمرین"
    "exam", "quiz" -> "آزمون"
    "project" -> "پروژه"
    "example" -> "مثال"
    "note" -> "یادداشت"
    "tip" -> "نکته"
    "troubleshooting" -> "عیب‌یابی"
    "checklist" -> "چک‌لیست"
    "glossary" -> "واژه‌نامه"
    "reference" -> "مرجع"
    "asset" -> "رسانه"
    else -> kind ?: "مطلب"
}

private data class GrowthMarkdownBlock(val kind: String, val text: String, val level: Int = 0)

private fun parseGrowthMarkdown(source: String): List<GrowthMarkdownBlock> {
    val result = mutableListOf<GrowthMarkdownBlock>()
    val paragraph = mutableListOf<String>()
    val lines = source.replace("\r\n", "\n").replace('\r', '\n').lines()
    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            result += GrowthMarkdownBlock("paragraph", paragraph.joinToString(" ").trim())
            paragraph.clear()
        }
    }
    var code = false
    val codeLines = mutableListOf<String>()
    for (line in lines) {
        val trimmed = line.trim()
        if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
            flushParagraph()
            if (code) {
                result += GrowthMarkdownBlock("code", codeLines.joinToString("\n"))
                codeLines.clear()
                code = false
            } else code = true
            continue
        }
        if (code) {
            codeLines += line
            continue
        }
        if (trimmed.isBlank()) {
            flushParagraph()
            continue
        }
        val heading = Regex("^(#{1,6})\\s+(.+)$").matchEntire(trimmed)
        if (heading != null) {
            flushParagraph()
            result += GrowthMarkdownBlock("heading", heading.groupValues[2], heading.groupValues[1].length)
            continue
        }
        if (trimmed.matches(Regex("^([-*_])\\1{2,}$"))) {
            flushParagraph()
            result += GrowthMarkdownBlock("divider", "")
            continue
        }
        val bullet = Regex("^\\s*[-*+]\\s+(.+)$").matchEntire(line)
        if (bullet != null) {
            flushParagraph()
            result += GrowthMarkdownBlock("bullet", bullet.groupValues[1])
            continue
        }
        val numbered = Regex("^\\s*\\d+[.)]\\s+(.+)$").matchEntire(line)
        if (numbered != null) {
            flushParagraph()
            result += GrowthMarkdownBlock("numbered", numbered.groupValues[1])
            continue
        }
        val quote = Regex("^\\s*>\\s?(.*)$").matchEntire(line)
        if (quote != null) {
            flushParagraph()
            result += GrowthMarkdownBlock("quote", quote.groupValues[1])
            continue
        }
        paragraph += trimmed
    }
    flushParagraph()
    if (codeLines.isNotEmpty()) result += GrowthMarkdownBlock("code", codeLines.joinToString("\n"))
    return result
}

@Composable
private fun GrowthMarkdownContent(source: String, modifier: Modifier = Modifier, lineSpacing: Float = 1.45f) {
    val blocks = remember(source) { parseGrowthMarkdown(source) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        blocks.forEachIndexed { index, block ->
            when (block.kind) {
                "heading" -> Text(
                    cleanHtml(block.text),
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    style = when (block.level) {
                        1 -> MaterialTheme.typography.titleLarge
                        2 -> MaterialTheme.typography.titleMedium
                        3 -> MaterialTheme.typography.titleSmall
                        else -> MaterialTheme.typography.bodyLarge
                    },
                    modifier = Modifier.padding(top = if (index == 0) 0.dp else 8.dp)
                )
                "code" -> Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        block.text,
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(12.dp),
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Start
                    )
                }
                "bullet", "numbered" -> Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Text(if (block.kind == "bullet") "•" else "${index + 1}.", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    Text(cleanHtml(block.text), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge.copy(lineHeight = MaterialTheme.typography.bodyLarge.fontSize * lineSpacing))
                }
                "quote" -> Surface(color = MaterialTheme.colorScheme.secondaryContainer, shape = MaterialTheme.shapes.small) {
                    Text(cleanHtml(block.text), modifier = Modifier.fillMaxWidth().padding(10.dp), style = MaterialTheme.typography.bodyMedium)
                }
                "divider" -> HorizontalDivider()
                else -> Text(
                    cleanHtml(block.text),
                    style = MaterialTheme.typography.bodyLarge.copy(
                        lineHeight = MaterialTheme.typography.bodyLarge.fontSize * lineSpacing
                    )
                )
            }
        }
    }
}

internal fun cleanHtml(value: String): String = Html.fromHtml(value, Html.FROM_HTML_MODE_COMPACT).toString()
    .replace(Regex("(?i)(?:https?://|file:/{0,3})?[^\\s<>\"]+\\.(?:png|jpe?g|webp|gif)(?:\\?[^\\s<>\"]*)?"), "")
    .replace(Regex("(?m)^\\s*(?:مسیر تصویر|image path)\\s*:?\\s*$"), "")
    .trim()

private fun readStringArray(value: String?): List<String> = runCatching {
    val json = JsonParser.parseString(value ?: "[]").asJsonArray
    json.mapNotNull { if (it.isJsonNull) null else runCatching { it.asString }.getOrNull() }
}.getOrDefault(emptyList())

private fun scheduleReminder(context: Context, id: Long, title: String, remindAt: Long) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
    val intent = Intent(context, StudyReminderReceiver::class.java).putExtra("title", title).putExtra("task_id", id)
    val pending = PendingIntent.getBroadcast(context, id.toInt(), intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, maxOf(remindAt, System.currentTimeMillis() + 5_000L), pending)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
        context is Activity) {
        ActivityCompat.requestPermissions(context, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 902)
    }
}
