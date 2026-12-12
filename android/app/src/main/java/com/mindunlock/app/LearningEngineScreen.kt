package com.mindunlock.app

import android.content.SharedPreferences
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mindunlock.app.data.repository.LearningRepository
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.mindunlock.app.PersianDate
import com.mindunlock.app.data.local.AppDatabase
import com.mindunlock.app.data.local.UserDatabase
import com.mindunlock.app.data.local.LearningSessionEntity
import com.mindunlock.app.data.local.LearningStageProgressEntity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.launch

@Composable
fun LearningEngineScreen(
    db: AppDatabase,
    userDb: UserDatabase,
    preferences: SharedPreferences,
    onOpenChapter: (String) -> Unit,
    onNavigate: (String) -> Unit
) {
    val repository = remember(db,userDb) { LearningRepository(db,userDb) }
    val sessionState by remember(userDb) { userDb.learningSessionDao().observeActive() }.collectAsStateWithLifecycle(initialValue = null)
    val activeSession = sessionState
    val learningProfile by remember(userDb) { userDb.learningProfileDao().observe() }.collectAsStateWithLifecycle(initialValue = null)
    val scope = rememberCoroutineScope()
    val learningStrategy = remember(learningProfile) {
        learningProfile?.let { profile ->
            LearningPersonalization.build(
                answers = profile.answersCsv.split(",").mapNotNull { it.toIntOrNull() },
                sessionMinutes = profile.sessionMinutes,
                maxTopics = profile.maxTopics,
                guidedMode = profile.guidedMode
            )
        }
    }
    val sessionLifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(activeSession?.id, sessionLifecycle) {
        val session = activeSession
        if (session == null) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_STOP) {
                    scope.launch {
                        userDb.learningSessionDao().pause(session.id, System.currentTimeMillis())
                    }
                }
            }
            sessionLifecycle.addObserver(observer)
            onDispose { sessionLifecycle.removeObserver(observer) }
        }
    }
    var sessionStartMessage by rememberSaveable { mutableStateOf("") }
    var search by rememberSaveable { mutableStateOf("") }
    var selectedId by rememberSaveable {
        mutableStateOf(preferences.getString("learning_engine_selected_chapter", null).orEmpty())
    }
    var sessionMinutes by rememberSaveable {
        mutableStateOf(preferences.getInt("learning_session_minutes", 30).toFloat())
    }
    LaunchedEffect(learningProfile?.updatedAt) {
        learningProfile?.let { profile ->
            if (profile.sessionMinutes in 15..90) {
                sessionMinutes = profile.sessionMinutes.toFloat()
                preferences.edit().putInt("learning_session_minutes", profile.sessionMinutes).apply()
            }
        }
    }
    val overview = studyState(repository, selectedId) { repository.overview(selectedId) } ?: return
    val completedItems = overview.completed
    val totalContentItems = overview.verified
    val sessions = overview.sessions
    val personalLearningTopics = overview.topics
    val overallProgress = if (totalContentItems == 0) 0f else (completedItems.toFloat() / totalContentItems).coerceIn(0f, 1f)
    val selected = overview.selected
    val nextChapter = overview.next
    val stageChapter = selected ?: nextChapter
    val stageProgress by remember(userDb, stageChapter?.id) {
        userDb.learningStageProgressDao().observeByChapter(stageChapter?.id.orEmpty())
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val completedStageIds = remember(stageProgress) { stageProgress.filter { it.completed }.mapTo(HashSet()) { it.stageId } }
    val stageMode = learningProfile?.guidedMode ?: "guided"
    var page by remember(search) { mutableStateOf(0) }
    var listFailure by remember(search, page) { mutableStateOf(false) }
    val results by remember(repository, search, page) {
        repository.list(search, page).map { it as com.mindunlock.app.data.repository.LearningList? }.catch { listFailure = true; emit(null) }
    }.collectAsStateWithLifecycle(initialValue = null)
    val visibleChapters = results?.chapters.orEmpty()

    LazyColumn(
        modifier = Modifier.fillMaxSize().imePadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("موتور یادگیری", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("مسیر یادگیری را از فصل‌های دریافت‌شده انتخاب کن؛ محتوای دانلودشده بدون اینترنت قابل مطالعه است.")
                    Text("پیشرفت ثبت‌شده: $completedItems مورد تکمیل‌شده از $totalContentItems مورد")
                    LinearProgressIndicator(
                        progress = { overallProgress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ثبت زمان واقعی یادگیری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (activeSession == null) {
                        Text("زمان شروع با زدن دکمه ثبت می‌شود؛ با خروج از برنامه یا پایان دستی، زمان پایان ثبت و مدت جلسه محاسبه می‌شود.")
                        if (sessionStartMessage.isNotBlank()) {
                            Text(sessionStartMessage, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        }
                        Button(
                            onClick = {
                                val target = selected ?: nextChapter
                                scope.launch {
                                    val startedId = userDb.learningSessionDao().startIfNone(
                                        LearningSessionEntity(
                                            chapterId = target?.id,
                                            topicTitle = target?.title ?: "مطالعه آزاد",
                                            source = "learning_engine",
                                            startedAt = System.currentTimeMillis()
                                        )
                                    )
                                    sessionStartMessage = if (startedId == null) {
                                        "یک جلسهٔ یادگیری فعال وجود دارد؛ ابتدا همان جلسه را پایان بده."
                                    } else {
                                        ""
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("شروع جلسه یادگیری") }
                    } else {
                        Text("جلسه فعال: ${activeSession?.topicTitle}", fontWeight = FontWeight.SemiBold)
                        Text("شروع: " + PersianDate.format(activeSession?.startedAt ?: 0L), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                        if (activeSession?.pausedAt != null) {
                            Text("جلسه متوقف است؛ زمان مکث محاسبه نمی‌شود. برای ادامه، دکمه زیر را بزن.", style = MaterialTheme.typography.bodySmall)
                            Button(
                                onClick = {
                                    val session = activeSession ?: return@Button
                                    scope.launch {
                                        userDb.learningSessionDao().resume(session.id, System.currentTimeMillis())
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("ادامه جلسه") }
                        } else {
                            Text("با رفتن برنامه به پس‌زمینه، جلسه به‌صورت مکث ذخیره می‌شود و زمان پس‌زمینه محاسبه نمی‌شود.", style = MaterialTheme.typography.bodySmall)
                            Button(
                                onClick = {
                                    val session = activeSession ?: return@Button
                                    scope.launch {
                                        userDb.learningSessionDao().pause(session.id, System.currentTimeMillis())
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("مکث جلسه") }
                        }
                        Button(
                            onClick = {
                                val session = activeSession ?: return@Button
                                scope.launch {
                                    userDb.learningSessionDao().finish(session.id, System.currentTimeMillis())
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("پایان جلسه و ثبت زمان") }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("تاریخچه جلسات یادگیری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val recentSessions = sessions
                    if (recentSessions.isEmpty()) {
                        Text("پس از پایان اولین جلسه، تاریخچه آن در این بخش نمایش داده می‌شود.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    } else {
                        recentSessions.forEach { session ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(session.topicTitle, fontWeight = FontWeight.SemiBold)
                                Text("شروع: " + PersianDate.format(session.startedAt), style = MaterialTheme.typography.bodySmall)
                                Text("پایان: " + PersianDate.format(session.endedAt ?: session.startedAt), style = MaterialTheme.typography.bodySmall)
                                Text("مدت: " + formatSessionDuration(session.durationSeconds), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("موضوعات یادگیری شخصی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        "ورودی‌های دسته‌بندی‌شدهٔ یادگیری که به «موضوع برای بعد» تبدیل شده‌اند، اینجا در دسترس‌اند.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (personalLearningTopics.isEmpty()) {
                        Text("هنوز موضوع یادگیری شخصی ثبت نشده است. در تخلیه ذهن، دستهٔ «یادگیری» را انتخاب و ورودی را به موضوع برای بعد تبدیل کن.")
                    } else {
                        Text("تعداد موضوع‌های باز: ${overview.topicCount}", style = MaterialTheme.typography.labelMedium)
                        personalLearningTopics.forEach { topic ->
                            Card(Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(topic.title, fontWeight = FontWeight.SemiBold)
                                    if (topic.details.isNotBlank()) {
                                        Text(
                                            topic.details,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2
                                        )
                                    }
                                    Text(
                                        if (topic.status == "active") "در حال پیگیری" else "برای مطالعه بعدی",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Button(
                                        onClick = {
                                            val sourceId = topic.sourceMindDumpId
                                            scope.launch {
                                                val startedId = userDb.learningSessionDao().startIfNone(
                                                    LearningSessionEntity(
                                                        topicTitle = topic.title,
                                                        source = "mind_dump:$sourceId",
                                                        startedAt = System.currentTimeMillis()
                                                    )
                                                )
                                                sessionStartMessage = if (startedId == null) {
                                                    "یک جلسهٔ یادگیری فعال وجود دارد؛ ابتدا همان جلسه را پایان بده."
                                                } else {
                                                    ""
                                                }
                                            }
                                        },
                                        enabled = activeSession == null,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(if (activeSession == null) "شروع جلسه برای این موضوع" else "ابتدا جلسه فعلی را پایان بده")
                                    }
                                }
                            }
                        }
                        if (overview.topicCount > 5) {
                            Text(
                                "برای مدیریت همهٔ موضوع‌ها، از بخش «موضوعات برای بعد» استفاده کن.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        item {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("جلسه پیشنهادی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("مدت جلسه: ${sessionMinutes.toInt()} دقیقه")
                    Slider(
                        value = sessionMinutes,
                        onValueChange = {
                            sessionMinutes = it
                            preferences.edit().putInt("learning_session_minutes", it.toInt()).apply()
                        },
                        valueRange = 15f..90f,
                        steps = 14
                    )
                    learningStrategy?.let { strategy ->
                        Card(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text("پیشنهاد شخصی‌سازی‌شده", fontWeight = FontWeight.SemiBold)
                                Text("گرایش یادگیری: ${strategy.dominantPreference} · میانگین ${"%.1f".format(java.util.Locale.ROOT, strategy.score)} از ۵")
                                Text(strategy.teachingEmphasis, style = MaterialTheme.typography.bodySmall)
                                Text("ساختار پیشنهادی:", fontWeight = FontWeight.Medium)
                                strategy.sessionStructure.forEachIndexed { index, step ->
                                    Text("${index + 1}. $step", style = MaterialTheme.typography.bodySmall)
                                }
                                Text("حداکثر موضوع فعال: ${strategy.maxActiveTopics} · ${strategy.modeDescription}", style = MaterialTheme.typography.bodySmall)
                                Text("این پیشنهاد از ترجیحات خوداظهاری ساخته شده و معادل سنجش توانایی نیست.", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                    val sessionPlan = LearningPathPolicy.sessionPlan(sessionMinutes.toInt())
                    Text("تقسیم زمان: ${sessionPlan.learnMinutes} دقیقه یادگیری · ${sessionPlan.practiceMinutes} دقیقه تمرین · ${sessionPlan.reviewMinutes} دقیقه مرور")
                    Text("این برنامه زمان‌بندی پیشنهادی است؛ با زدن هر مرحله، بخش مربوطه باز می‌شود.", style = MaterialTheme.typography.bodySmall)
                    Button(
                        onClick = {
                            val target = selected?.id ?: nextChapter?.id
                            if (target != null) {
                                preferences.edit()
                                    .putString("learning_engine_selected_chapter", target)
                                    .putString("learning_engine_last_action", "learn")
                                    .apply()
                                onOpenChapter(target)
                            }
                        },
                        enabled = selected != null || nextChapter != null,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (selected != null) "ادامه فصل انتخاب‌شده" else "شروع از فصل بعدی") }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = false,
                            onClick = { preferences.edit().putString("learning_engine_last_action", "practice").apply(); onNavigate("quiz") },
                            label = { Text("مرحله تمرین") }
                        )
                        FilterChip(
                            selected = false,
                            onClick = { preferences.edit().putString("learning_engine_last_action", "review").apply(); onNavigate("review") },
                            label = { Text("مرحله مرور") }
                        )
                    }
                }
            }
        }
        item {
            stageChapter?.let { chapter ->
                val stagePercent = LearningStagePolicy.completionPercent(completedStageIds)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("مسیر ۹ مرحله‌ای یادگیری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(chapter.title, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LinearProgressIndicator(progress = { stagePercent / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("${completedStageIds.size} از ۹ مرحله · ${stagePercent}٪ · حالت ${if (stageMode == "flexible") "آزاد" else "هدایت‌شده"}", style = MaterialTheme.typography.labelMedium)
                        LearningStagePolicy.stages.forEach { stage ->
                            val done = stage.id in completedStageIds
                            val canStart = LearningStagePolicy.canComplete(stage.id, completedStageIds, stageMode)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text("${stage.order + 1}. ${stage.title}", fontWeight = FontWeight.SemiBold)
                                    Text(stage.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Button(
                                    enabled = done || canStart,
                                    onClick = {
                                        scope.launch {
                                            if (done) {
                                                if (stageMode == "guided") {
                                                    userDb.learningStageProgressDao().deleteFromIndex(chapter.id, stage.order)
                                                } else {
                                                    userDb.learningStageProgressDao().delete(chapter.id, stage.id)
                                                }
                                            } else {
                                                val timestamp = System.currentTimeMillis()
                                                userDb.learningStageProgressDao().upsert(
                                                    LearningStageProgressEntity(
                                                        chapterId = chapter.id,
                                                        stageId = stage.id,
                                                        stageIndex = stage.order,
                                                        completed = true,
                                                        completedAt = timestamp,
                                                        updatedAt = timestamp
                                                    )
                                                )
                                            }
                                        }
                                    }
                                ) { Text(if (done) "بازنشانی" else if (canStart) "تکمیل" else "قفل") }
                            }
                        }
                        Text(
                            if (stageMode == "flexible") "در حالت آزاد، هر مرحله را می‌توانی مستقل انجام بدهی."
                            else "در حالت هدایت‌شده، هر مرحله پس از تکمیل مرحله‌های قبلی باز می‌شود. بازنشانی یک مرحله، مراحل بعدی را نیز پاک می‌کند.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            Text("مسیرها و فصل‌ها", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            OutlinedTextField(
                value = search,
                onValueChange = { search = it.take(160) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("جست‌وجوی فصل یا موضوع") },
                singleLine = true
            )
        }
        if (listFailure) {
            item { Text("فهرست فصل‌ها بارگذاری نشد.") }
        } else if (results == null) {
            item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
        } else if (visibleChapters.isEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(if (overview.chapterCount == 0) "هنوز محتوایی دریافت نشده است." else "نتیجه‌ای برای جست‌وجو پیدا نشد.")
                        if (overview.chapterCount == 0) Button(onClick = { onNavigate("sync") }) { Text("دریافت محتوای آموزشی") }
                    }
                }
            }
        } else {
            items(visibleChapters, key = { it.id }) { chapter ->
                val done = chapter.done
                val chapterTotal = chapter.itemCount
                val ratio = if (chapterTotal == 0) 0f else (done.toFloat() / chapterTotal).coerceIn(0f, 1f)
                Card(
                    Modifier.fillMaxWidth().clickable {
                        selectedId = chapter.id
                        preferences.edit().putString("learning_engine_selected_chapter", chapter.id).apply()
                    }
                ) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(chapter.title, fontWeight = FontWeight.SemiBold)
                        Text(chapter.groupName ?: "بدون دسته‌بندی", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        LinearProgressIndicator(progress = { ratio }, modifier = Modifier.fillMaxWidth())
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(if (chapterTotal == 0) "شروع‌نشده" else "$done از $chapterTotal تکمیل", style = MaterialTheme.typography.labelSmall)
                            Text(if (selectedId == chapter.id) "انتخاب‌شده" else "انتخاب فصل", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        Button(onClick = {
                            selectedId = chapter.id
                            preferences.edit()
                                .putString("learning_engine_selected_chapter", chapter.id)
                                .putString("learning_engine_last_action", "learn")
                                .apply()
                            onOpenChapter(chapter.id)
                        }, modifier = Modifier.fillMaxWidth()) { Text("باز کردن فصل") }
                    }
                }
            }
        }
        item { PageButtons(page, results?.more == true) { page = it } }
        item {
            Text(
                "نشانک‌ها، یادداشت‌های درس و وضعیت تکمیل از ماژول‌های مطالعه و پایگاه داده محلی موجود استفاده می‌کنند. مدیریت دانلود و جست‌وجوی سراسری محتوا در گام‌های بعدی موتور یادگیری تکمیل می‌شود.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun formatSessionDuration(totalSeconds: Long): String {
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return "%02d:%02d:%02d".format(hours, minutes, seconds)
}
