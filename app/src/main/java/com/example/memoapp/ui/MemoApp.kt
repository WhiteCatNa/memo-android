package com.example.memoapp.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.R
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import java.io.File
import java.io.FileInputStream
import java.text.DateFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val MemoInputShape = CartesianCurveShape(22.dp)
private val MemoCompactInputShape = CartesianCurveShape(16.dp)
private val MemoBodyInputShape = CartesianCurveShape(20.dp)

private class CartesianCurveShape(
    private val radius: Dp,
    private val exponent: Double = 4.0,
) : Shape {
    override fun createOutline(
        size: Size,
        layoutDirection: LayoutDirection,
        density: Density,
    ): Outline {
        val radiusPx = with(density) { radius.toPx() }
            .coerceAtMost(min(size.width, size.height) / 2f)
        val path = Path().apply {
            moveTo(radiusPx, 0f)
            lineTo(size.width - radiusPx, 0f)
            addCartesianCorner(size.width - radiusPx, radiusPx, -PI / 2, 0.0, radiusPx, exponent)
            lineTo(size.width, size.height - radiusPx)
            addCartesianCorner(size.width - radiusPx, size.height - radiusPx, 0.0, PI / 2, radiusPx, exponent)
            lineTo(radiusPx, size.height)
            addCartesianCorner(radiusPx, size.height - radiusPx, PI / 2, PI, radiusPx, exponent)
            lineTo(0f, radiusPx)
            addCartesianCorner(radiusPx, radiusPx, PI, 3 * PI / 2, radiusPx, exponent)
            close()
        }
        return Outline.Generic(path)
    }
}

private fun Path.addCartesianCorner(
    centerX: Float,
    centerY: Float,
    startAngle: Double,
    endAngle: Double,
    radius: Float,
    exponent: Double,
) {
    val steps = 14
    val power = 2.0 / exponent
    for (step in 1..steps) {
        val angle = startAngle + (endAngle - startAngle) * step / steps
        val x = centerX + radius * signedPower(cos(angle), power).toFloat()
        val y = centerY + radius * signedPower(sin(angle), power).toFloat()
        lineTo(x, y)
    }
}

private fun signedPower(value: Double, power: Double): Double =
    if (value < 0.0) -abs(value).pow(power) else value.pow(power)

@Composable
fun MemoApp(
    viewModel: MemoViewModel,
    initialNoteId: Long?,
    onRequestNotificationPermission: () -> Unit,
) {
    var selectedNoteId by rememberSaveable { mutableStateOf(initialNoteId) }

    val currentNoteId = selectedNoteId

    Box(modifier = Modifier.fillMaxSize()) {
        Image(
            painter = painterResource(R.drawable.memo_background),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .blur(18.dp),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.White.copy(alpha = 0.74f)),
        )
        if (currentNoteId == null) {
            NoteListScreen(
                viewModel = viewModel,
                onOpenNote = { selectedNoteId = it },
            )
        } else {
            NoteEditorScreen(
                viewModel = viewModel,
                noteId = currentNoteId,
                onBack = { selectedNoteId = null },
                onRequestNotificationPermission = onRequestNotificationPermission,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteListScreen(
    viewModel: MemoViewModel,
    onOpenNote: (Long) -> Unit,
) {
    val notes by viewModel.notes.collectAsState()
    val query by viewModel.searchQuery.collectAsState()
    val tags by viewModel.tags.collectAsState()
    val selectedFilter by viewModel.selectedFilter.collectAsState()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            MemoDrawer(
                selectedFilter = selectedFilter,
                tags = tags,
                onSelectFilter = {
                    viewModel.setFilter(it)
                    scope.launch { drawerState.close() }
                },
            )
        },
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { scope.launch { drawerState.open() } }) {
                            Icon(Icons.Default.Menu, contentDescription = "打开分类")
                        }
                    },
                    title = {
                        Column {
                            Text(
                                text = "备忘录",
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = selectedFilter.title,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = Color.Transparent,
                        scrolledContainerColor = Color.Transparent,
                    ),
                )
            },
            floatingActionButton = {
                FloatingActionButton(
                    onClick = { viewModel.createNote(onOpenNote) },
                ) {
                    Icon(Icons.Default.Add, contentDescription = "新建")
                }
            },
            containerColor = Color.Transparent,
        ) { padding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
            ) {
                OutlinedTextField(
                    value = query,
                    onValueChange = viewModel::setSearchQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 68.dp),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("搜索标题或正文") },
                    trailingIcon = {
                        if (query.isNotBlank()) {
                            IconButton(onClick = { viewModel.setSearchQuery("") }) {
                                Icon(Icons.Default.Close, contentDescription = "清空搜索")
                            }
                        }
                    },
                )

                Spacer(Modifier.height(12.dp))

                if (notes.isEmpty()) {
                    EmptyState(hasQuery = query.isNotBlank(), filterTitle = selectedFilter.title)
                } else {
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(notes, key = { it.note.id }) { note ->
                            NoteRow(noteWithTags = note, onClick = { onOpenNote(note.note.id) })
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MemoDrawer(
    selectedFilter: NoteFilter,
    tags: List<TagEntity>,
    onSelectFilter: (NoteFilter) -> Unit,
) {
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = "整理",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            DrawerItem("全部", "📝", selectedFilter.type == NoteFilterType.ALL) {
                onSelectFilter(NoteFilter.All)
            }
            DrawerItem("已置顶", "📌", selectedFilter.type == NoteFilterType.PINNED) {
                onSelectFilter(NoteFilter.Pinned)
            }
            DrawerItem("有提醒", "⏰", selectedFilter.type == NoteFilterType.REMINDERS) {
                onSelectFilter(NoteFilter.Reminders)
            }
            DrawerItem("未分类", "📄", selectedFilter.type == NoteFilterType.UNTAGGED) {
                onSelectFilter(NoteFilter.Untagged)
            }
            DrawerItem("已归档", "📦", selectedFilter.type == NoteFilterType.ARCHIVED) {
                onSelectFilter(NoteFilter.Archived)
            }
            Text(
                text = "标签",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 4.dp),
            )
            if (tags.isEmpty()) {
                Text(
                    text = "还没有标签",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
            } else {
                tags.forEach { tag ->
                    DrawerItem(
                        label = tag.name,
                        icon = tag.icon,
                        selected = selectedFilter.type == NoteFilterType.TAG && selectedFilter.tagId == tag.id,
                    ) {
                        onSelectFilter(NoteFilter.tag(tag))
                    }
                }
            }
        }
    }
}

@Composable
private fun DrawerItem(
    label: String,
    icon: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    NavigationDrawerItem(
        label = { Text(label) },
        icon = { Text(icon, style = MaterialTheme.typography.titleMedium) },
        selected = selected,
        onClick = onClick,
    )
}

@Composable
private fun EmptyState(hasQuery: Boolean, filterTitle: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Text(
            text = if (hasQuery) "没有找到匹配的备忘录" else "$filterTitle 还没有备忘录",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NoteRow(
    noteWithTags: NoteWithTags,
    onClick: () -> Unit,
) {
    val note = noteWithTags.note
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
        ),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (note.isPinned) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = note.title.ifBlank { "无标题备忘录" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 28.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (note.body.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = note.body,
                    style = MaterialTheme.typography.bodyLarge,
                    lineHeight = 24.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (noteWithTags.tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                TagChipRow(tags = noteWithTags.tags)
            }
            Spacer(Modifier.height(12.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "编辑于 ${formatShortTime(note.updatedAt)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                note.reminderAt?.let {
                    Text(
                        text = "提醒 ${formatShortTime(it)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NoteEditorScreen(
    viewModel: MemoViewModel,
    noteId: Long,
    onBack: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val noteWithTodos by viewModel.observeNote(noteId).collectAsState(initial = null)
    val allTags by viewModel.tags.collectAsState()
    val note = noteWithTodos?.note
    var title by rememberSaveable(noteId) { mutableStateOf("") }
    var body by rememberSaveable(noteId) { mutableStateOf("") }
    var loadedNoteId by rememberSaveable { mutableLongStateOf(0L) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching { copyImageToNoteFolder(context, noteId, uri) }
                    .getOrNull()
                    ?.let { viewModel.addImage(noteId, it) }
            }
        }
    }

    LaunchedEffect(note?.id) {
        if (note != null && loadedNoteId != note.id) {
            title = note.title
            body = note.body
            loadedNoteId = note.id
        }
    }

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除备忘录？") },
            text = { Text("删除后无法从应用内恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteNote(noteId, onBack)
                    },
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("取消")
                }
            },
        )
    }

    if (showReminderDialog && note != null) {
        ReminderDialog(
            initialReminderAt = note.reminderAt,
            onDismiss = { showReminderDialog = false },
            onConfirm = {
                showReminderDialog = false
                viewModel.setReminder(noteId, it)
            },
            onClear = {
                showReminderDialog = false
                viewModel.setReminder(noteId, null)
            },
        )
    }

    if (showTagDialog && note != null) {
        TagManagerDialog(
            allTags = allTags,
            selectedTags = noteWithTodos?.tags.orEmpty(),
            onDismiss = { showTagDialog = false },
            onApply = {
                showTagDialog = false
                viewModel.replaceTagsForNote(noteId, it)
            },
            onCreateTag = viewModel::createTag,
            onUpdateTag = viewModel::updateTag,
            onDeleteTag = viewModel::deleteTag,
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "编辑备忘录",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Medium,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            note?.let { currentNote ->
                                viewModel.setArchived(
                                    noteId = currentNote.id,
                                    archived = !currentNote.isArchived,
                                    onArchived = onBack,
                                )
                            }
                        },
                    ) {
                        Icon(
                            imageVector = if (note?.isArchived == true) Icons.Default.Unarchive else Icons.Default.Archive,
                            contentDescription = if (note?.isArchived == true) "取消归档" else "归档",
                        )
                    }
                    IconButton(
                        onClick = {
                            note?.let { viewModel.setPinned(it.id, !it.isPinned) }
                        },
                    ) {
                        Icon(
                            imageVector = if (note?.isPinned == true) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = if (note?.isPinned == true) "取消置顶" else "置顶",
                        )
                    }
                    IconButton(
                        onClick = {
                            onRequestNotificationPermission()
                            showReminderDialog = true
                        },
                    ) {
                        Icon(Icons.Default.Alarm, contentDescription = "设置提醒")
                    }
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "删除")
                    }
                },
            )
        },
        containerColor = Color.Transparent,
    ) { padding ->
        if (note == null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
            ) {
                Text("正在打开备忘录")
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    OutlinedTextField(
                        value = title,
                        onValueChange = {
                            title = it
                            viewModel.updateNoteContent(noteId, title, body)
                        },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("标题") },
                        shape = MemoInputShape,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 25.sp,
                            lineHeight = 32.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        singleLine = true,
                    )
                }
                item {
                    OutlinedTextField(
                        value = body,
                        onValueChange = {
                            body = it
                            viewModel.updateNoteContent(noteId, title, body)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                        label = { Text("正文") },
                        shape = MemoBodyInputShape,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 18.sp,
                            lineHeight = 30.sp,
                        ),
                    )
                }
                item {
                    ImageSection(
                        images = noteWithTodos?.images.orEmpty().sortedBy { it.position },
                        onAddImage = { imagePicker.launch("image/*") },
                        onDeleteImage = {
                            deleteLocalImageFile(it.uri)
                            viewModel.deleteImage(it)
                        },
                    )
                }
                item {
                    TagSection(
                        tags = noteWithTodos?.tags.orEmpty(),
                        onManage = { showTagDialog = true },
                    )
                }
                item {
                    ReminderSummary(
                        reminderAt = note.reminderAt,
                        reminderDone = note.reminderDone,
                        onClick = {
                            onRequestNotificationPermission()
                            showReminderDialog = true
                        },
                    )
                }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "待办清单",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { viewModel.addTodo(noteId) }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Text("添加")
                        }
                    }
                }
                items(noteWithTodos?.todos.orEmpty().sortedBy { it.position }, key = { it.id }) { todo ->
                    TodoRow(
                        todo = todo,
                        onTextChange = { viewModel.updateTodo(todo, text = it) },
                        onCheckedChange = { viewModel.updateTodo(todo, isDone = it) },
                        onDelete = { viewModel.deleteTodo(todo) },
                    )
                }
                item {
                    Spacer(Modifier.height(80.dp))
                }
            }
        }
    }
}

@Composable
private fun ImageSection(
    images: List<NoteImageEntity>,
    onAddImage: () -> Unit,
    onDeleteImage: (NoteImageEntity) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoBodyInputShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "图片",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onAddImage) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("添加图片")
                }
            }
            if (images.isEmpty()) {
                Text(
                    text = "还没有添加图片",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                images.forEach { image ->
                    NoteImagePreview(
                        image = image,
                        onDelete = { onDeleteImage(image) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteImagePreview(
    image: NoteImageEntity,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, image.uri) {
        value = withContext(Dispatchers.IO) {
            decodeImageBitmap(context, image.uri)
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoBodyInputShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
        ),
    ) {
        Column {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
            ) {
                if (bitmap == null) {
                    Text(
                        text = "图片无法打开",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    Image(
                        bitmap = requireNotNull(bitmap),
                        contentDescription = "备忘录图片",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = null)
                    Text("删除图片")
                }
            }
        }
    }
}

@Composable
private fun TagSection(
    tags: List<TagEntity>,
    onManage: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onManage),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.82f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null)
                Text(
                    text = "标签",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onManage) {
                    Text(if (tags.isEmpty()) "添加" else "管理")
                }
            }
            if (tags.isEmpty()) {
                Text(
                    text = "未分类",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                TagChipRow(tags = tags)
            }
        }
    }
}

@Composable
private fun TagChipRow(tags: List<TagEntity>) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { tag ->
            AssistChip(
                onClick = {},
                label = { Text("${tag.icon} ${tag.name}") },
            )
        }
    }
}

@Composable
private fun TagManagerDialog(
    allTags: List<TagEntity>,
    selectedTags: List<TagEntity>,
    onDismiss: () -> Unit,
    onApply: (List<Long>) -> Unit,
    onCreateTag: (String, String, ((Long) -> Unit)?) -> Unit,
    onUpdateTag: (TagEntity, String, String) -> Unit,
    onDeleteTag: (TagEntity) -> Unit,
) {
    var selectedIds by remember(selectedTags) {
        mutableStateOf(selectedTags.map { it.id }.toSet())
    }
    var newIcon by remember { mutableStateOf(TagEntity.DEFAULT_ICON) }
    var newName by remember { mutableStateOf("") }
    var editingTag by remember { mutableStateOf<TagEntity?>(null) }
    var deletingTag by remember { mutableStateOf<TagEntity?>(null) }

    editingTag?.let { tag ->
        TagEditDialog(
            title = "编辑标签",
            initialName = tag.name,
            initialIcon = tag.icon,
            onDismiss = { editingTag = null },
            onConfirm = { name, icon ->
                editingTag = null
                onUpdateTag(tag, name, icon)
            },
        )
    }

    deletingTag?.let { tag ->
        AlertDialog(
            onDismissRequest = { deletingTag = null },
            title = { Text("删除标签？") },
            text = { Text("删除“${tag.icon} ${tag.name}”后，笔记不会被删除，只会移除这个标签。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedIds = selectedIds - tag.id
                        deletingTag = null
                        onDeleteTag(tag)
                    },
                ) {
                    Text("删除")
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingTag = null }) {
                    Text("取消")
                }
            },
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("管理标签") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "为这条备忘录选择标签",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 260.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (allTags.isEmpty()) {
                        Text(
                            text = "还没有标签，可以先新建一个。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        allTags.forEach { tag ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilterChip(
                                    selected = selectedIds.contains(tag.id),
                                    onClick = {
                                        selectedIds = if (selectedIds.contains(tag.id)) {
                                            selectedIds - tag.id
                                        } else {
                                            selectedIds + tag.id
                                        }
                                    },
                                    label = { Text("${tag.icon} ${tag.name}") },
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(onClick = { editingTag = tag }) {
                                    Icon(Icons.Default.Edit, contentDescription = "编辑标签")
                                }
                                IconButton(onClick = { deletingTag = tag }) {
                                    Icon(Icons.Default.Delete, contentDescription = "删除标签")
                                }
                            }
                        }
                    }
                }
                Text(
                    text = "新建标签",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newIcon,
                        onValueChange = { newIcon = it.take(4) },
                        modifier = Modifier.width(76.dp),
                        singleLine = true,
                        shape = MemoCompactInputShape,
                        label = { Text("图标") },
                    )
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        shape = MemoInputShape,
                        label = { Text("名称") },
                    )
                }
                TextButton(
                    onClick = {
                        val name = newName.trim()
                        if (name.isNotBlank()) {
                            onCreateTag(name, newIcon) { tagId ->
                                selectedIds = selectedIds + tagId
                            }
                            newName = ""
                            newIcon = TagEntity.DEFAULT_ICON
                        }
                    },
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("新建并选中")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onApply(selectedIds.toList()) }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun TagEditDialog(
    title: String,
    initialName: String,
    initialIcon: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var icon by remember(initialIcon) { mutableStateOf(initialIcon) }
    var name by remember(initialName) { mutableStateOf(initialName) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = icon,
                    onValueChange = { icon = it.take(4) },
                    singleLine = true,
                    shape = MemoCompactInputShape,
                    label = { Text("图标") },
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("名称") },
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (name.isNotBlank()) {
                        onConfirm(name, icon)
                    }
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        },
    )
}

@Composable
private fun ReminderSummary(
    reminderAt: Long?,
    reminderDone: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.82f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(Icons.Default.Alarm, contentDescription = null)
            Column(Modifier.weight(1f)) {
                Text("提醒", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = when {
                        reminderAt == null -> "未设置"
                        reminderDone -> "已提醒：${formatFullTime(reminderAt)}"
                        else -> formatFullTime(reminderAt)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    lineHeight = 24.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun TodoRow(
    todo: TodoItemEntity,
    onTextChange: (String) -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Checkbox(
            checked = todo.isDone,
            onCheckedChange = { onCheckedChange(it) },
        )
        OutlinedTextField(
            value = todo.text,
            onValueChange = onTextChange,
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 64.dp),
            singleLine = true,
            shape = MemoInputShape,
            placeholder = { Text("待办事项") },
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 17.sp,
                lineHeight = 24.sp,
            ),
            leadingIcon = {
                Icon(
                    imageVector = if (todo.isDone) Icons.Default.CheckBox else Icons.Default.CheckBoxOutlineBlank,
                    contentDescription = null,
                )
            },
        )
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = "删除待办")
        }
    }
}

@Composable
private fun ReminderDialog(
    initialReminderAt: Long?,
    onDismiss: () -> Unit,
    onConfirm: (Long) -> Unit,
    onClear: () -> Unit,
) {
    val initialCalendar = remember(initialReminderAt) {
        Calendar.getInstance().apply {
            timeInMillis = initialReminderAt ?: (System.currentTimeMillis() + 60 * 60 * 1000)
        }
    }
    var year by rememberSaveable(initialReminderAt) {
        mutableStateOf(initialCalendar.get(Calendar.YEAR).toString())
    }
    var month by rememberSaveable(initialReminderAt) {
        mutableStateOf((initialCalendar.get(Calendar.MONTH) + 1).toString())
    }
    var day by rememberSaveable(initialReminderAt) {
        mutableStateOf(initialCalendar.get(Calendar.DAY_OF_MONTH).toString())
    }
    var hour by rememberSaveable(initialReminderAt) {
        mutableStateOf(initialCalendar.get(Calendar.HOUR_OF_DAY).toString().padStart(2, '0'))
    }
    var minute by rememberSaveable(initialReminderAt) {
        mutableStateOf(initialCalendar.get(Calendar.MINUTE).toString().padStart(2, '0'))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("设置提醒时间") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "请输入提醒的日期和时间",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        value = year,
                        onValueChange = { year = it.onlyDigits(4) },
                        label = "年",
                        modifier = Modifier.weight(1.25f),
                    )
                    NumberField(
                        value = month,
                        onValueChange = { month = it.onlyDigits(2) },
                        label = "月",
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(
                        value = day,
                        onValueChange = { day = it.onlyDigits(2) },
                        label = "日",
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumberField(
                        value = hour,
                        onValueChange = { hour = it.onlyDigits(2) },
                        label = "时",
                        modifier = Modifier.weight(1f),
                    )
                    NumberField(
                        value = minute,
                        onValueChange = { minute = it.onlyDigits(2) },
                        label = "分",
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val calendar = Calendar.getInstance().apply {
                        set(Calendar.YEAR, year.toIntOrNull() ?: get(Calendar.YEAR))
                        set(Calendar.MONTH, ((month.toIntOrNull() ?: (get(Calendar.MONTH) + 1)) - 1).coerceIn(0, 11))
                        set(Calendar.DAY_OF_MONTH, (day.toIntOrNull() ?: get(Calendar.DAY_OF_MONTH)).coerceIn(1, 31))
                        set(Calendar.HOUR_OF_DAY, (hour.toIntOrNull() ?: get(Calendar.HOUR_OF_DAY)).coerceIn(0, 23))
                        set(Calendar.MINUTE, (minute.toIntOrNull() ?: get(Calendar.MINUTE)).coerceIn(0, 59))
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    onConfirm(calendar.timeInMillis)
                },
            ) {
                Text("保存")
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = onClear) {
                    Text("清除")
                }
                TextButton(onClick = onDismiss) {
                    Text("取消")
                }
            }
        },
    )
}

@Composable
private fun NumberField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        singleLine = true,
        shape = MemoCompactInputShape,
        label = { Text(label) },
    )
}

private fun String.onlyDigits(maxLength: Int): String =
    filter { it.isDigit() }.take(maxLength)

private suspend fun copyImageToNoteFolder(context: Context, noteId: Long, source: Uri): String =
    withContext(Dispatchers.IO) {
        val imageDir = File(context.filesDir, "note_images").apply { mkdirs() }
        val target = File(imageDir, "note_${noteId}_${System.currentTimeMillis()}.image")
        context.contentResolver.openInputStream(source).use { input ->
            requireNotNull(input) { "无法打开所选图片" }
            target.outputStream().use { output ->
                input.copyTo(output)
            }
        }
        Uri.fromFile(target).toString()
    }

private fun deleteLocalImageFile(uriString: String) {
    val uri = Uri.parse(uriString)
    if (uri.scheme == "file") {
        uri.path?.let { File(it).delete() }
    }
}

private fun decodeImageBitmap(
    context: Context,
    uriString: String,
    maxDimension: Int = 1600,
): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openImageStream(context, uriString)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return openImageStream(context, uriString)?.use {
        BitmapFactory.decodeStream(it, null, options)
    }?.asImageBitmap()
}

private fun openImageStream(context: Context, uriString: String) =
    Uri.parse(uriString).let { uri ->
        if (uri.scheme == "file") {
            uri.path?.let { FileInputStream(File(it)) }
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }

private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
    var sampleSize = 1
    while (width / sampleSize > maxDimension || height / sampleSize > maxDimension) {
        sampleSize *= 2
    }
    return sampleSize
}

private fun formatShortTime(timeMillis: Long): String =
    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(timeMillis))

private fun formatFullTime(timeMillis: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(timeMillis))
