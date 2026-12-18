package com.mindunlock.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mindunlock.app.data.local.*
import com.mindunlock.app.data.repository.Dashboard
import com.mindunlock.app.data.repository.DashboardRepository
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

internal sealed interface HomeState {
    data object Loading : HomeState
    data object Failed : HomeState
    data class Ready(val data: Dashboard) : HomeState
}

@OptIn(ExperimentalCoroutinesApi::class)
internal class DashboardViewModel(private val repository: DashboardRepository) : ViewModel() {
    private val retry = MutableStateFlow(0)
    val state = retry.flatMapLatest {
        repository.observe().map<Dashboard, HomeState> { HomeState.Ready(it) }
            .onStart { emit(HomeState.Loading) }
            .catch { emit(HomeState.Failed) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(replayExpirationMillis = 0), HomeState.Loading)

    fun reload() { retry.value++ }
    suspend fun save(feedback: LearningSessionFeedbackEntity) = repository.save(feedback)
}

@Composable
fun DashboardScreen(
    db: AppDatabase,
    userDb: UserDatabase,
    onNavigate: (String) -> Unit,
    onContinue: (String) -> Unit
) {
    val model = viewModel { DashboardViewModel(DashboardRepository(db, userDb)) }
    val state by model.state.collectAsStateWithLifecycle()
    when (val current = state) {
        HomeState.Loading -> LinearProgressIndicator(Modifier.fillMaxWidth())
        HomeState.Failed -> Column(Modifier.padding(16.dp)) {
            Text("خلاصهٔ مطالعه بارگذاری نشد. اطلاعات ذخیره‌شده را می‌توان از بخش‌های دیگر دید.")
            TextButton(onClick = model::reload) { Text("تلاش مجدد") }
            TextButton(onClick = { onNavigate("courses") }) { Text("دانشنامه") }
            TextButton(onClick = { onNavigate("reference") }) { Text("مرجع سریع آفلاین") }
            TextButton(onClick = { onNavigate("scenarios") }) { Text("سناریوها") }
        }
        is HomeState.Ready -> DashboardContent(current.data, model::save, onNavigate, onContinue)
    }
}

@Composable
private fun DashboardContent(
    data: Dashboard,
    save: suspend (LearningSessionFeedbackEntity) -> Unit,
    onNavigate: (String) -> Unit,
    onContinue: (String) -> Unit
) {
    val feedbackSession = data.awaitingFeedback
    val lastCompletedSession = data.lastCompleted
    val lastSessionReflection = data.reflection
    val lastReadItem = data.read
    val last = data.chapter
    val activeTopic = data.activeTopic
    val todayTasks = data.tasks
    var feedbackComprehension by remember(feedbackSession?.id) { mutableIntStateOf(3) }
    var feedbackDifficulty by remember(feedbackSession?.id) { mutableIntStateOf(3) }
    var feedbackFocus by remember(feedbackSession?.id) { mutableIntStateOf(3) }
    var feedbackEnergyBefore by remember(feedbackSession?.id) { mutableIntStateOf(3) }
    var feedbackEnergyAfter by remember(feedbackSession?.id) { mutableIntStateOf(3) }
    var feedbackNote by remember(feedbackSession?.id) { mutableStateOf("") }
    val feedbackScope = rememberCoroutineScope()
    var isSavingFeedback by remember(feedbackSession?.id) { mutableStateOf(false) }
    var feedbackMessage by remember(feedbackSession?.id) { mutableStateOf("") }
    val resumeAction = ResumeActionPolicy.select(
        dueReviewCount = data.due,
        overdueTaskCount = data.counts.overdue,
        todayTaskCount = data.counts.today,
        activeTopicTitle = activeTopic?.title,
        lastReadItemUid = lastReadItem?.uid,
        lastReadChapterId = lastReadItem?.chapterId ?: data.lastSession?.chapterId?.takeIf { it == last?.id },
        fallbackChapterId = last?.id,
        essentialTopicCount = data.counts.essential
    )
    val nextActionTitle = resumeAction.title
    val nextActionDescription = PersianDate.toPersianDigits(resumeAction.description)
    val nextAction = {
        when (resumeAction.kind) {
            ResumeActionKind.REVIEW -> onNavigate("review")
            ResumeActionKind.OVERDUE_TASKS -> onNavigate("planner")
            ResumeActionKind.TODAY_TASKS -> onNavigate("planner")
            ResumeActionKind.ESSENTIAL_TOPICS -> onNavigate("later")
            ResumeActionKind.ACTIVE_TOPIC -> onNavigate("later")
            ResumeActionKind.RESUME_ITEM -> resumeAction.targetId?.let { onContinue("item:$it") }
            ResumeActionKind.RESUME_CHAPTER -> resumeAction.targetId?.let { onContinue("chapter:$it") }
            ResumeActionKind.START_LEARNING -> onNavigate("learning")
        }
    }
    Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("MindUnlock", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                Text("خلاصهٔ مطالعه و برنامهٔ امروز", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(PersianDate.format(data.date), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
            Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer) {
                Icon(MobileIcons.Bookmark, contentDescription = null, modifier = Modifier.padding(12.dp), tint = MaterialTheme.colorScheme.primary)
            }
        }
        ActionTile("سناریوها", "scenarios", onNavigate, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("فصل‌ها", data.chapterCount.toString(), Modifier.weight(1f))
            MetricCard("مطالب تأییدشده", data.verified.toString(), Modifier.weight(1f))
            MetricCard("تکمیل‌شده", data.completed.toString(), Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("صندوق ورودی", data.counts.inbox.toString(), Modifier.weight(1f))
            MetricCard("کارهای امروز", data.counts.today.toString(), Modifier.weight(1f))
            MetricCard("مرورهای سررسید", data.due.toString(), Modifier.weight(1f))
        }
        if (lastCompletedSession == null) {
            Text("اولویت بعدی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Card(onClick = { nextAction() }, modifier = Modifier.fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(nextActionTitle, fontWeight = FontWeight.SemiBold)
                        Text(nextActionDescription, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.PlayArrow, contentDescription = "رفتن به اقدام بعدی")
                }
            }
        }
        if (lastCompletedSession != null) {
            Text("خلاصه آخرین جلسه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(lastCompletedSession.topicTitle, fontWeight = FontWeight.SemiBold)
                    // durationSeconds stores only active study time; wall-clock elapsed time incorrectly includes pauses.
                    val elapsedSeconds = lastCompletedSession.durationSeconds.coerceAtLeast(0L)
                    Text(
                        "${PersianDate.format(lastCompletedSession.startedAt)} · مدت ${elapsedSeconds / 60} دقیقه و ${elapsedSeconds % 60} ثانیه",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (lastSessionReflection != null) {
                        Text(
                            "بازخورد شخصی · درک ${lastSessionReflection.comprehension}/۵ · تمرکز ${lastSessionReflection.focus}/۵ · دشواری ${lastSessionReflection.perceivedDifficulty}/۵",
                            style = MaterialTheme.typography.bodySmall
                        )
                        val energyDelta = (lastSessionReflection.energyAfter ?: 0) - (lastSessionReflection.energyBefore ?: 0)
                        if (lastSessionReflection.energyBefore != null && lastSessionReflection.energyAfter != null) {
                            Text(
                                "تغییر انرژی: ${if (energyDelta > 0) "+" else ""}${PersianDate.toPersianDigits(energyDelta.toString())}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        lastSessionReflection.note?.takeIf { it.isNotBlank() }?.let {
                            Text("یادداشت جلسه: $it", style = MaterialTheme.typography.bodySmall)
                        }
                    } else {
                        Text("برای این جلسه هنوز بازخوردی ثبت نشده است.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text("گام بعدی پیشنهادی", fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                    Text(nextActionTitle)
                    Text(nextActionDescription, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = { nextAction() }, modifier = Modifier.fillMaxWidth()) {
                        Text("ادامه از همین مسیر")
                    }
                }
            }
        }
        Text("کارهای امروز", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (todayTasks.isEmpty()) {
            Text("برای امروز کار زمان‌بندی‌شده‌ای نداری.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            todayTasks.forEach { task ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(task.title, fontWeight = FontWeight.SemiBold)
                        task.dueAt.let { Text(PersianDate.format(it), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
            }
        }
        Text("موضوع در حال پیگیری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (activeTopic != null) {
            Card(onClick = { onNavigate("later") }, modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(activeTopic.title, fontWeight = FontWeight.SemiBold)
                    if (activeTopic.details.isNotBlank()) Text(activeTopic.details, style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        } else {
            Text("موضوع فعالی برای پیگیری انتخاب نشده است.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("شروع یادگیری", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        ActionTile("دانشنامه کامل و جست‌وجوی یکپارچه", "library", onNavigate, Modifier.fillMaxWidth())
        ActionTile("مرجع سریع آفلاین IT", "reference", onNavigate, Modifier.fillMaxWidth())
        ActionTile("نقشه ذهنی و گراف دانش", "mindmap", onNavigate, Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("دانشنامه", "courses", onNavigate, Modifier.weight(1f))
            ActionTile("فلش‌کارت‌ها", "flashcards", onNavigate, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("مرور امروز", "review", onNavigate, Modifier.weight(1f))
            ActionTile("تمرین", "quiz", onNavigate, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("آزمون", "exam", onNavigate, Modifier.weight(1f))
            ActionTile("آزمایشگاه", "labs", onNavigate, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("دفتر یادداشت", "notes", onNavigate, Modifier.weight(1f))
            ActionTile("برنامه‌ریز", "planner", onNavigate, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("ثبت فکر سریع", "inbox", onNavigate, Modifier.weight(1f))
            ActionTile("موضوعات برای بعد", "later", onNavigate, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("آرشیو دانش", "archive", onNavigate, Modifier.weight(1f))
            ActionTile("گزارش پیشرفت", "progress", onNavigate, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("دفتر روزانه", "journal", onNavigate, Modifier.weight(1f))
            ActionTile("نشانک‌ها", "bookmarks", onNavigate, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("موتور یادگیری", "learning", onNavigate, Modifier.weight(1f))
            ActionTile("پروفایل یادگیری", "profile", onNavigate, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("پشتیبان‌گیری و بازیابی", "backup", onNavigate, Modifier.weight(1f))
            ActionTile("تنظیمات", "settings", onNavigate, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            ActionTile("اتصال و دریافت محتوا", "sync", onNavigate, Modifier.weight(1f))
            ActionTile("درباره ما", "about", onNavigate, Modifier.weight(1f))
        }
        if (feedbackSession != null) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ثبت بازخورد جلسه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${feedbackSession.topicTitle} · ${PersianDate.format(feedbackSession.endedAt ?: feedbackSession.startedAt)}", style = MaterialTheme.typography.bodySmall)
                    Text("میزان درک مطلب: ${feedbackComprehension} از ۵")
                    Slider(value = feedbackComprehension.toFloat(), onValueChange = { feedbackComprehension = it.roundToInt().coerceIn(1, 5) }, valueRange = 1f..5f, steps = 3)
                    Text("سختی ادراک‌شده: ${feedbackDifficulty} از ۵")
                    Slider(value = feedbackDifficulty.toFloat(), onValueChange = { feedbackDifficulty = it.roundToInt().coerceIn(1, 5) }, valueRange = 1f..5f, steps = 3)
                    Text("تمرکز: ${feedbackFocus} از ۵")
                    Slider(value = feedbackFocus.toFloat(), onValueChange = { feedbackFocus = it.roundToInt().coerceIn(1, 5) }, valueRange = 1f..5f, steps = 3)
                    Text("انرژی قبل از جلسه: ${feedbackEnergyBefore} از ۵")
                    Slider(value = feedbackEnergyBefore.toFloat(), onValueChange = { feedbackEnergyBefore = it.roundToInt().coerceIn(1, 5) }, valueRange = 1f..5f, steps = 3)
                    Text("انرژی بعد از جلسه: ${feedbackEnergyAfter} از ۵")
                    Slider(value = feedbackEnergyAfter.toFloat(), onValueChange = { feedbackEnergyAfter = it.roundToInt().coerceIn(1, 5) }, valueRange = 1f..5f, steps = 3)
                    OutlinedTextField(value = feedbackNote, onValueChange = { if (it.length <= 2000) feedbackNote = it }, label = { Text("یادداشت اختیاری") }, modifier = Modifier.fillMaxWidth(), minLines = 2)
                    Button(
                        onClick = {
                            if (!isSavingFeedback) {
                                isSavingFeedback = true
                                feedbackScope.launch {
                                    try {
                                        save(
                                            LearningSessionFeedbackEntity(
                                                sessionId = feedbackSession.id,
                                                comprehension = feedbackComprehension,
                                                perceivedDifficulty = feedbackDifficulty,
                                                focus = feedbackFocus,
                                                energyBefore = feedbackEnergyBefore,
                                                energyAfter = feedbackEnergyAfter,
                                                note = feedbackNote.trim().takeIf { it.isNotEmpty() }
                                            )
                                        )
                                        feedbackMessage = "بازخورد ذخیره شد."
                                    } catch (cancelled: kotlinx.coroutines.CancellationException) {
                                        throw cancelled
                                    } catch (_: Exception) {
                                        feedbackMessage = "ذخیره بازخورد انجام نشد؛ دوباره تلاش کن."
                                    } finally {
                                        isSavingFeedback = false
                                    }
                                }
                            }
                        },
                        enabled = !isSavingFeedback,
                        modifier = Modifier.fillMaxWidth()
                    ) { Text(if (isSavingFeedback) "در حال ذخیره…" else "ذخیره بازخورد") }
                    if (feedbackMessage.isNotBlank()) {
                        Text(feedbackMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    Text("این داده‌ها برداشت شخصی تو از جلسه‌اند و از نمره آزمون یا عملکرد عملی جدا نگهداری می‌شوند.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        Text("ادامهٔ مطالعه", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (last != null) {
            Card(
                onClick = {
                    onContinue(lastReadItem?.let { "item:${it.uid}" } ?: "chapter:${last.id}")
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.fillMaxWidth().padding(15.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(lastReadItem?.title ?: last.title, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (lastReadItem != null) "آخرین مطلب بازشده · ${last.title}" else (last.groupName ?: "بدون موضوع"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (data.chapterSize > 0) {
                            val percent = (data.chapterCompleted * 100L) / data.chapterSize
                            Text(
                                "پیشرفت فصل: ${PersianDate.toPersianDigits(data.chapterCompleted.toString())} از ${PersianDate.toPersianDigits(data.chapterSize.toString())} مطلب · ${PersianDate.toPersianDigits(percent.toString())}٪",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            LinearProgressIndicator(
                                progress = { data.chapterCompleted.toFloat() / data.chapterSize.toFloat() },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text("محتوای تأییدشده‌ای برای نمایش پیشرفت این فصل موجود نیست.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        data.lastSession?.startedAt?.let {
                            Text("آخرین نشست: ${PersianDate.format(it)}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Icon(Icons.Default.PlayArrow, contentDescription = "ادامه")
                }
            }
        } else Text("هنوز محتوایی دریافت نشده است.")
    }
}
