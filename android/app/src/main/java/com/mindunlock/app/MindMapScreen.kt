package com.mindunlock.app

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mindunlock.app.data.local.MindMapNodeEntity
import com.mindunlock.app.data.local.MindMapSourceItem
import com.mindunlock.app.data.local.UserDatabase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun MindMapScreen(userDb: UserDatabase) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var selectedGraphNodeId by rememberSaveable { mutableStateOf<Long?>(null) }
    var graphPage by rememberSaveable { mutableStateOf(0) }
    val graphPageSize = 16
    var graphScale by rememberSaveable { mutableStateOf(1f) }
    var status by rememberSaveable { mutableStateOf("") }
    var showNodeDialog by rememberSaveable { mutableStateOf(false) }
    var showEdgeDialog by rememberSaveable { mutableStateOf(false) }
    var showSourceDialog by rememberSaveable { mutableStateOf(false) }
    var sourceKind by rememberSaveable { mutableStateOf("mind_dump") }
    var sourceKindMenu by remember { mutableStateOf(false) }
    var editingId by rememberSaveable { mutableStateOf<Long?>(null) }
    var pendingDeleteId by rememberSaveable { mutableStateOf<Long?>(null) }
    var nodeTitle by rememberSaveable { mutableStateOf("") }
    var nodeDescription by rememberSaveable { mutableStateOf("") }
    var nodeType by rememberSaveable { mutableStateOf("ایده") }
    var selectedSource by rememberSaveable { mutableStateOf(0L) }
    var selectedTarget by rememberSaveable { mutableStateOf(0L) }
    var relationType by rememberSaveable { mutableStateOf("مرتبط با") }
    var editingVersion by rememberSaveable { mutableStateOf(0L) }
    var expandedId by rememberSaveable { mutableStateOf<Long?>(null) }
    val counts = studyState(userDb, query, debounce = query.isNotBlank()) {
        userDb.personalPages().graphCounts(query.trim())
    }
    val result = studyState(userDb, query, graphPage, debounce = query.isNotBlank()) {
        userDb.personalPages().graphNodes(query.trim(), graphPage * graphPageSize)
    }
    val visibleNodes = result.orEmpty()
    val graphIds = visibleNodes.map { it.id }
    val graphPageCount = (((counts?.matching ?: 0) + graphPageSize - 1) / graphPageSize).coerceAtLeast(1)
    LaunchedEffect(counts, graphPage) {
        if (counts != null && graphPage >= graphPageCount) graphPage = graphPageCount - 1
    }
    LaunchedEffect(result) {
        if (result != null && graphIds.none { it == selectedGraphNodeId }) selectedGraphNodeId = null
        if (result != null && graphIds.none { it == expandedId }) expandedId = null
    }
    var edgePage by remember(graphIds) { mutableStateOf(0) }
    val edges = if (graphIds.isEmpty()) emptyList() else studyState(userDb, graphIds, edgePage) {
        userDb.personalPages().graphEdges(graphIds, edgePage * 48)
    }.orEmpty()
    var sourceSearch by rememberSaveable { mutableStateOf("") }
    var sourceChoices by remember { mutableStateOf<List<MindMapSourceItem>>(emptyList()) }
    val sourceKindLabel = when (sourceKind) {
        "mind_dump" -> "تخلیه ذهن"
        "note" -> "یادداشت"
        "task" -> "وظیفه"
        "later_topic" -> "موضوع بعدی"
        "journal" -> "ژورنال"
        else -> "منبع"
    }

    // Query only while the picker is visible. SQL returns a bounded projection,
    // not complete journal/note/task bodies; typing is debounced to avoid query churn.
    LaunchedEffect(showSourceDialog, sourceKind, sourceSearch) {
        if (!showSourceDialog) {
            sourceChoices = emptyList()
            return@LaunchedEffect
        }
        sourceChoices = emptyList()
        if (sourceSearch.isNotBlank()) delay(250)
        val term = sourceSearch.trim().take(120)
        sourceChoices = try {
            when (sourceKind) {
                "mind_dump" -> userDb.mindDumpDao().searchMindMapSources(term, 50)
                "note" -> userDb.noteDao().searchMindMapSources(term, 50)
                "task" -> userDb.studyTaskDao().searchMindMapSources(term, 50)
                "later_topic" -> userDb.laterTopicDao().searchMindMapSources(term, 50)
                "journal" -> userDb.journalEntryDao().searchMindMapSources(term, 50)
                else -> emptyList()
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            status = "منابع برای افزودن بارگذاری نشدند؛ دوباره تلاش کن."
            emptyList()
        }
    }
    fun edit(node: MindMapNodeEntity? = null) {
        editingId = node?.id
        editingVersion = node?.updatedAt ?: 0L
        nodeTitle = node?.title.orEmpty()
        nodeDescription = node?.description.orEmpty()
        nodeType = node?.nodeType ?: "ایده"
        showNodeDialog = true
    }

    LazyColumn(
        Modifier.fillMaxSize().imePadding().padding(horizontal = 16.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("نقشه ذهنی و گراف دانش", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text("ایده‌ها، یادداشت‌ها، پروژه‌ها و موضوعات یادگیری را به گره تبدیل کن و ارتباط معنایی میان آن‌ها بساز. داده‌ها به‌صورت محلی ذخیره می‌شوند.")
        }
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { edit() }, modifier = Modifier.weight(1f)) { Text("گره جدید") }
                OutlinedButton(
                    onClick = {
                        selectedSource = selectedGraphNodeId ?: visibleNodes.firstOrNull()?.id ?: 0L
                        selectedTarget = visibleNodes.firstOrNull { it.id != selectedSource }?.id ?: 0L
                        relationType = "مرتبط با"
                        showEdgeDialog = true
                    },
                    enabled = (counts?.nodes ?: 0) >= 2,
                    modifier = Modifier.weight(1f)
                ) { Text("ایجاد ارتباط") }
            }
            OutlinedButton(onClick = { showSourceDialog = true }, modifier = Modifier.fillMaxWidth()) {
                Text("افزودن گره از اطلاعات موجود")
            }
        }
        item {
            OutlinedTextField(query, { query = it.take(160); graphPage = 0 }, modifier = Modifier.fillMaxWidth(), label = { Text("جست‌وجوی گره‌ها") }, singleLine = true)
            if (counts != null) Text(PersianDate.toPersianDigits("گره‌ها: ${counts.nodes}  ·  ارتباط‌ها: ${counts.edges}"), style = MaterialTheme.typography.labelLarge)
            if (status.isNotBlank()) Text(status, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall)
        }
        if (visibleNodes.isNotEmpty()) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("نمای گراف", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text("نام هر گره داخل خود گره نمایش داده می‌شود. برای حرکت در صفحه، عمودی اسکرول کن؛ لمس گره آن را انتخاب می‌کند.", style = MaterialTheme.typography.bodySmall)
                        Box(
                            Modifier.fillMaxWidth()
                                .heightIn(max = 340.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            MindMapGraphCanvas(
                                nodes = visibleNodes,
                                edges = edges.take(48),
                                selectedNodeId = selectedGraphNodeId,
                                scale = graphScale,
                                onSelectNode = { selectedGraphNodeId = it }
                            )
                        }
                        if (edgePage > 0 || edges.size > 48) {
                            Text("صفحه‌بندی خط‌های ارتباطی این نما", style = MaterialTheme.typography.labelSmall)
                            PageButtons(edgePage, edges.size > 48) { edgePage = it }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = { graphScale = (graphScale - 0.1f).coerceAtLeast(0.8f) }, enabled = graphScale > 0.8f) { Text("کوچک‌تر") }
                            Text("اندازه: ${(graphScale * 100).toInt()}٪", style = MaterialTheme.typography.labelSmall)
                            TextButton(onClick = { graphScale = (graphScale + 0.1f).coerceAtMost(1.25f) }, enabled = graphScale < 1.25f) { Text("بزرگ‌تر") }
                        }
                    }
                }
                if (graphPageCount > 1) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { graphPage = (graphPage - 1).coerceAtLeast(0) }, enabled = graphPage > 0) { Text("صفحه قبل") }
                        Text(PersianDate.toPersianDigits("گره‌های ${graphPage * graphPageSize + 1} تا ${graphPage * graphPageSize + visibleNodes.size} از ${counts?.matching ?: 0}"), style = MaterialTheme.typography.labelSmall)
                        TextButton(onClick = { graphPage = (graphPage + 1).coerceAtMost(graphPageCount - 1) }, enabled = graphPage < graphPageCount - 1) { Text("صفحه بعد") }
                    }
                }
                val selected = visibleNodes.firstOrNull { it.id == selectedGraphNodeId }
                if (selected != null) Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(selected.title, fontWeight = FontWeight.SemiBold)
                        Text(selected.nodeType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        if (selected.description.isNotBlank()) Text(selected.description, style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { edit(selected) }) { Text("ویرایش گره انتخاب‌شده") }
                    }
                }
                if (graphPageCount > 1) Text("برای دیدن همه گره‌ها از صفحه‌بندی استفاده کن؛ فهرست پایین نیز جزئیات و ارتباط‌ها را نشان می‌دهد.", style = MaterialTheme.typography.bodySmall)
            }
        }
        if (counts?.nodes == 0) {
            item {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("نقشه هنوز خالی است.", fontWeight = FontWeight.SemiBold)
                        Text("با ساخت چند گره و اتصال آن‌ها، شبکه دانش شخصی خودت را شکل بده.")
                    }
                }
            }
        } else if (result != null && visibleNodes.isEmpty()) {
            item { Text("گرهی با این عبارت پیدا نشد.") }
        }
        itemsIndexed(visibleNodes, key = { _, node -> node.id }) { index, node ->
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Column(Modifier.weight(1f)) {
                            Text(node.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(node.nodeType, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            if (node.sourceType != null && node.sourceId != null) {
                                val sourceLabel = when (node.sourceType) {
                                    "mind_dump" -> "تخلیه ذهن"
                                    "note" -> "یادداشت"
                                    "task" -> "وظیفه"
                                    "later_topic" -> "موضوع بعدی"
                                    "journal" -> "ژورنال"
                                    else -> "منبع"
                                }
                                Text("منبع پیوندشده: $sourceLabel #${node.sourceId}", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        Text("${graphPage * graphPageSize + index + 1} · #${node.id}", style = MaterialTheme.typography.labelSmall)
                    }
                    if (node.description.isNotBlank()) Text(node.description)
                    TextButton(onClick = { expandedId = if (expandedId == node.id) null else node.id }) {
                        Text(if (expandedId == node.id) "بستن ارتباط‌ها" else "مشاهدهٔ همهٔ ارتباط‌های گره")
                    }
                    if (expandedId == node.id) {
                        var page by remember(node.id) { mutableStateOf(0) }
                        val related = studyState(userDb, node.id, page) { userDb.personalPages().relations(node.id, page * 10) }
                        PageButtons(page, (related?.size ?: 0) > 10) { page = it }
                        if (related?.isEmpty() == true) Text("ارتباطی در این صفحه نیست.")
                        related.orEmpty().take(10).forEach { edge ->
                            val direction = if (edge.sourceNodeId == node.id) "به" else "از"
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("• $direction «${edge.otherTitle}» — ${edge.relationType}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = { scope.launch { userDb.mindMapDao().deleteEdge(edge.id); status = "ارتباط حذف شد." } }) { Text("حذف") }
                            }
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = {
                            selectedGraphNodeId = node.id
                        }) { Text("نمایش در گراف") }
                        TextButton(onClick = { edit(node) }) { Text("ویرایش") }
                        TextButton(onClick = { pendingDeleteId = node.id }) { Text("حذف") }
                    }
                }
            }
        }
    }

    if (showSourceDialog) AlertDialog(
        onDismissRequest = { showSourceDialog = false },
        title = { Text("افزودن از اطلاعات موجود") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box {
                    OutlinedButton(onClick = { sourceKindMenu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("نوع منبع: $sourceKindLabel")
                    }
                    DropdownMenu(expanded = sourceKindMenu, onDismissRequest = { sourceKindMenu = false }) {
                        listOf(
                            "mind_dump" to "تخلیه ذهن",
                            "note" to "یادداشت",
                            "task" to "وظیفه",
                            "later_topic" to "موضوع بعدی",
                            "journal" to "ژورنال"
                        ).forEach { (kind, label) ->
                            DropdownMenuItem(text = { Text(label) }, onClick = { sourceKind = kind; sourceChoices = emptyList(); sourceKindMenu = false })
                        }
                    }
                }
                OutlinedTextField(
                    value = sourceSearch,
                    onValueChange = { sourceSearch = it; sourceChoices = emptyList() },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("جست‌وجو در منابع") },
                    singleLine = true
                )
                Text("حداکثر ۵۰ نتیجهٔ مرتبط، برای یافتن موارد قدیمی‌تر، عبارت دقیق‌تری جست‌وجو کن.", style = MaterialTheme.typography.bodySmall)
                if (sourceChoices.isEmpty()) {
                    Text(if (sourceSearch.isBlank()) "در این بخش داده‌ای برای افزودن وجود ندارد." else "موردی با این عبارت پیدا نشد.")
                } else {
                    Text("یک مورد را انتخاب کن؛ فقط عنوان و شناسه از پایگاه داده خوانده می‌شود.", style = MaterialTheme.typography.bodySmall)
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                        items(sourceChoices, key = { it.id }) { choice ->
                            TextButton(
                                onClick = {
                                    scope.launch {
                                        val title = choice.title.trim().ifBlank { "بدون عنوان" }.take(200)
                                        val created = userDb.mindMapDao().createLinkedNode(
                                            MindMapNodeEntity(
                                                title = title,
                                                description = "ایجادشده از بخش $sourceKindLabel",
                                                nodeType = sourceKindLabel,
                                                sourceType = sourceKind,
                                                sourceId = choice.id
                                            )
                                        )
                                        status = if (created > 0) "گره منبع با موفقیت افزوده شد." else "این منبع قبلاً به نقشه اضافه شده است."
                                        showSourceDialog = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(choice.title, maxLines = 2) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { showSourceDialog = false }) { Text("بستن") } }
    )

    if (pendingDeleteId != null) {
        val deletingNode = visibleNodes.firstOrNull { it.id == pendingDeleteId }
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("حذف گره؟") },
            text = { Text("«${deletingNode?.title ?: "این گره"}» و تمام ارتباط‌های متصل به آن حذف می‌شود. این عمل قابل بازگشت مستقیم نیست.") },
            confirmButton = {
                Button(onClick = {
                    val id = pendingDeleteId
                    pendingDeleteId = null
                    if (id != null) scope.launch {
                        userDb.mindMapDao().deleteNode(id)
                        if (selectedGraphNodeId == id) selectedGraphNodeId = null
                        status = "گره و ارتباط‌های وابسته حذف شدند."
                    }
                }) { Text("حذف قطعی") }
            },
            dismissButton = { TextButton(onClick = { pendingDeleteId = null }) { Text("انصراف") } }
        )
    }

    if (showNodeDialog) AlertDialog(
        onDismissRequest = { showNodeDialog = false },
        title = { Text(if (editingId == null) "ساخت گره" else "ویرایش گره") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nodeTitle, { nodeTitle = it.take(200) }, label = { Text("عنوان") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
                OutlinedTextField(nodeDescription, { nodeDescription = it.take(4000) }, label = { Text("توضیحات") }, modifier = Modifier.fillMaxWidth(), minLines = 3)
                OutlinedTextField(nodeType, { nodeType = it.take(40) }, label = { Text("نوع گره؛ ایده، یادداشت، پروژه، یادگیری...") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            }
        },
        confirmButton = {
            Button(enabled = nodeTitle.isNotBlank() && nodeType.isNotBlank(), onClick = {
                scope.launch {
                    val now = System.currentTimeMillis()
                    val id = editingId
                    if (id == null) {
                        userDb.mindMapDao().insertNode(MindMapNodeEntity(title = nodeTitle.trim(), description = nodeDescription.trim(), nodeType = nodeType.trim(), createdAt = now, updatedAt = now))
                    } else {
                        val changed = userDb.personalPages().editNode(
                            id, nodeTitle.trim(), nodeDescription.trim(), nodeType.trim(),
                            maxOf(now, editingVersion + 1), editingVersion
                        )
                        if (changed != 1) {
                            status = "گره تغییر کرده است. متن در ویرایشگر باقی ماند."
                            return@launch
                        }
                    }
                    graphPage = 0
                    status = "گره ذخیره شد."
                    showNodeDialog = false
                }
            }) { Text("ذخیره") }
        },
        dismissButton = { TextButton(onClick = { showNodeDialog = false }) { Text("انصراف") } }
    )

    if (showEdgeDialog) AlertDialog(
        onDismissRequest = { showEdgeDialog = false },
        title = { Text("ایجاد ارتباط معنایی") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val names = studyState(userDb, selectedSource, selectedTarget) {
                    userDb.personalPages().endpoints(selectedSource, selectedTarget)
                }.orEmpty().associate { it.id to it.title }
                var picking by remember { mutableStateOf("") }
                OutlinedButton(onClick = { picking = "source" }, modifier = Modifier.fillMaxWidth()) {
                    Text("مبدأ: ${names[selectedSource] ?: "انتخاب گره"}")
                }
                OutlinedButton(onClick = { picking = "target" }, modifier = Modifier.fillMaxWidth()) {
                    Text("مقصد: ${names[selectedTarget] ?: "انتخاب گره"}")
                }
                if (picking.isNotEmpty()) {
                    var term by remember(picking) { mutableStateOf("") }
                    var page by remember(picking, term) { mutableStateOf(0) }
                    val label = if (picking == "source") "مبدأ" else "مقصد"
                    OutlinedTextField(term, { term = it.take(120) }, label = { Text("عنوان یا شناسهٔ $label") }, singleLine = true)
                    val choices = studyState(userDb, term, page, debounce = term.isNotBlank()) {
                        userDb.personalPages().nodeChoices(term.trim(), page * 10)
                    }
                    PageButtons(page, (choices?.size ?: 0) > 10) { page = it }
                    choices.orEmpty().take(10).forEach { choice ->
                        TextButton(onClick = {
                            if (picking == "source") selectedSource = choice.id else selectedTarget = choice.id
                            picking = ""
                        }) { Text("#${choice.id} · ${choice.title}", maxLines = 2) }
                    }
                    if (choices?.isEmpty() == true) Text("گرهی پیدا نشد.")
                }
                OutlinedTextField(relationType, { relationType = it.take(80) }, label = { Text("نوع ارتباط؛ مانند پیش‌نیاز یا مرتبط با") }, modifier = Modifier.fillMaxWidth(), singleLine = true)
            }
        },
        confirmButton = {
            Button(enabled = selectedSource > 0 && selectedTarget > 0 && selectedSource != selectedTarget, onClick = {
                scope.launch {
                    val added = userDb.mindMapDao().connect(selectedSource, selectedTarget, relationType)
                    status = if (added) "ارتباط ذخیره شد." else "این ارتباط نامعتبر است یا قبلاً ثبت شده است."
                    showEdgeDialog = false
                }
            }) { Text("ثبت ارتباط") }
        },
        dismissButton = { TextButton(onClick = { showEdgeDialog = false }) { Text("انصراف") } }
    )
}
@Composable
private fun MindMapGraphCanvas(
    nodes: List<MindMapNodeEntity>,
    edges: List<com.mindunlock.app.data.local.MindMapEdgeEntity>,
    selectedNodeId: Long?,
    scale: Float,
    onSelectNode: (Long) -> Unit
) {
    // Compose Text handles Persian shaping/RTL; Canvas is retained only for light edge lines.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val columns = when {
            maxWidth >= 600.dp -> 4
            maxWidth >= 360.dp -> 3
            else -> 2
        }
        val rows = nodes.chunked(columns)
        val gap = 8.dp
        val nodeHeight = 82.dp
        val canvasHeight = nodeHeight * rows.size + gap * (rows.size - 1).coerceAtLeast(0)
        val edgeColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
        Box(Modifier.fillMaxWidth().height(canvasHeight)) {
            Canvas(Modifier.fillMaxSize()) {
                val gapPx = gap.toPx()
                val cellWidth = (size.width - gapPx * (columns - 1)) / columns
                val cellHeight = nodeHeight.toPx()
                val centers = nodes.mapIndexed { index, node ->
                    val column = if (layoutDirection == androidx.compose.ui.unit.LayoutDirection.Rtl)
                        columns - 1 - index % columns else index % columns
                    val row = index / columns
                    node.id to Offset(
                        column * (cellWidth + gapPx) + cellWidth / 2f,
                        row * (cellHeight + gapPx) + cellHeight / 2f
                    )
                }.toMap()
                edges.forEach { edge ->
                    val from = centers[edge.sourceNodeId]
                    val to = centers[edge.targetNodeId]
                    if (from != null && to != null) {
                        drawLine(
                            color = edgeColor,
                            start = from,
                            end = to,
                            strokeWidth = 1.5.dp.toPx()
                        )
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(gap)
            ) {
                rows.forEach { rowNodes ->
                    Row(
                        Modifier.fillMaxWidth().height(nodeHeight),
                        horizontalArrangement = Arrangement.spacedBy(gap)
                    ) {
                        rowNodes.forEach { node ->
                            Card(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(nodeHeight)
                                    .clickable { onSelectNode(node.id) },
                                colors = androidx.compose.material3.CardDefaults.cardColors(
                                    containerColor = if (node.id == selectedNodeId)
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    else MaterialTheme.colorScheme.primaryContainer
                                )
                            ) {
                                Box(
                                    Modifier.fillMaxSize().padding(8.dp),
                                    contentAlignment = androidx.compose.ui.Alignment.Center
                                ) {
                                    Text(
                                        text = node.title.trim().ifBlank { "بدون عنوان" },
                                        color = if (node.id == selectedNodeId)
                                            MaterialTheme.colorScheme.onTertiaryContainer
                                        else MaterialTheme.colorScheme.onPrimaryContainer,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = (13f * scale).coerceIn(11f, 17f).sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        maxLines = 3,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        repeat(columns - rowNodes.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
