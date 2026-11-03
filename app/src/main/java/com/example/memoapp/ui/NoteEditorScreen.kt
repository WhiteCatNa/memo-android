package com.example.memoapp.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Label
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.ai.AiAction
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun NoteEditorScreen(
    viewModel: MemoViewModel,
    noteId: Long,
    onBack: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarState = remember { SnackbarHostState() }
    val saveError by viewModel.saveError.collectAsState()
    var showAiSheet by remember { mutableStateOf(false) }
    val noteFlow = remember(viewModel, noteId) { viewModel.observeNote(noteId) }
    val noteWithTodos by noteFlow.collectAsState(initial = null)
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

    LaunchedEffect(saveError) {
        saveError?.let {
            snackbarState.showSnackbar(it)
            viewModel.clearSaveError()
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
            shape = MaterialTheme.shapes.extraLarge,
            containerColor = MaterialTheme.colorScheme.surface,
            icon = { Icon(Icons.Outlined.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("删除这篇笔记？") },
            text = { Text("删除后无法从应用内恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteNote(noteId, onBack)
                    },
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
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

    if (showAiSheet) {
        AiAssistantSheet(
            title = title,
            body = body,
            onDismiss = { showAiSheet = false },
            onApply = { result, onFinished ->
                val previousTitle = title
                val previousBody = body
                viewModel.applyAiResult(noteId, previousTitle, previousBody, result) { error ->
                    if (error == null) {
                        when (result.action) {
                            AiAction.SUMMARY -> body = listOf(previousBody, "摘要\n" + result.text)
                                .filter { it.isNotBlank() }.joinToString("\n\n")
                            AiAction.POLISH -> {
                                title = result.title
                                body = result.text
                            }
                            else -> Unit
                        }
                        val appliedTitle = title
                        val appliedBody = body
                        showAiSheet = false
                        scope.launch {
                            val canUndo = result.action == AiAction.SUMMARY || result.action == AiAction.POLISH
                            val choice = snackbarState.showSnackbar(
                                message = "AI 结果已应用",
                                actionLabel = if (canUndo) "撤销" else null,
                                duration = SnackbarDuration.Long,
                            )
                            if (choice == SnackbarResult.ActionPerformed) {
                                viewModel.restoreContent(
                                    noteId, appliedTitle, appliedBody, previousTitle, previousBody,
                                ) { undoError ->
                                    if (undoError == null) {
                                        title = previousTitle
                                        body = previousBody
                                    } else {
                                        scope.launch { snackbarState.showSnackbar(undoError) }
                                    }
                                }
                            }
                        }
                    }
                    onFinished(error)
                }
            },
        )
    }

    var showMoreMenu by remember { mutableStateOf(false) }
    val openReminder = {
        onRequestNotificationPermission()
        showReminderDialog = true
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarState) },
        modifier = Modifier.imePadding(),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("笔记", style = MaterialTheme.typography.titleMedium)
                        Text(
                            "修改自动保存",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(enabled = note != null, onClick = { showAiSheet = true }) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "AI 助手", tint = MaterialTheme.colorScheme.primary)
                    }
                    IconButton(
                        enabled = note != null,
                        onClick = { note?.let { viewModel.setPinned(it.id, !it.isPinned) } },
                    ) {
                        Icon(
                            Icons.Outlined.PushPin,
                            contentDescription = if (note?.isPinned == true) "取消置顶" else "置顶",
                            tint = if (note?.isPinned == true) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Box {
                        IconButton(
                            enabled = note != null,
                            onClick = { showMoreMenu = true },
                        ) {
                            Icon(Icons.Outlined.MoreHoriz, contentDescription = "更多操作")
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (note?.isArchived == true) "取消归档" else "归档笔记") },
                                leadingIcon = {
                                    Icon(
                                        if (note?.isArchived == true) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    note?.let {
                                        viewModel.setArchived(it.id, !it.isArchived, onBack)
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("删除笔记", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Outlined.Delete,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    showDeleteDialog = true
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    scrolledContainerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        bottomBar = {
            if (note != null) {
                Surface(color = MaterialTheme.colorScheme.surface) {
                    Column {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                        ) {
                            listOf(
                                Triple("图片", Icons.Outlined.Image, { imagePicker.launch("image/*") }),
                                Triple("标签", Icons.AutoMirrored.Outlined.Label, { showTagDialog = true }),
                                Triple("提醒", Icons.Outlined.Alarm, openReminder),
                                Triple("待办", Icons.Outlined.CheckCircle, { viewModel.addTodo(noteId) }),
                            ).forEach { (label, icon, action) ->
                                TextButton(
                                    onClick = action,
                                    modifier = Modifier.weight(1f),
                                    shape = MemoCompactInputShape,
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
                                        Text(label, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { padding ->
        if (note == null) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize().padding(padding),
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.dp,
                )
            }
        } else {
            Box(
                modifier = Modifier.fillMaxSize().padding(padding),
                contentAlignment = Alignment.TopCenter,
            ) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    item {
                        Surface(
                            shape = MaterialTheme.shapes.large,
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(Modifier.padding(20.dp)) {
                                BasicTextField(
                                    value = title,
                                    onValueChange = {
                                        title = it
                                        viewModel.updateNoteContent(noteId, title, body)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .semantics { contentDescription = "标题" },
                                    singleLine = true,
                                    textStyle = MaterialTheme.typography.headlineMedium.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Sentences,
                                        imeAction = ImeAction.Next,
                                    ),
                                    decorationBox = { innerTextField ->
                                        Box {
                                            if (title.isEmpty()) {
                                                Text(
                                                    "无标题",
                                                    style = MaterialTheme.typography.headlineMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            innerTextField()
                                        }
                                    },
                                )
                                Spacer(Modifier.height(12.dp))
                                Text(
                                    text = formatShortTime(note.updatedAt),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 20.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                BasicTextField(
                                    value = body,
                                    onValueChange = {
                                        body = it
                                        viewModel.updateNoteContent(noteId, title, body)
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 240.dp)
                                        .semantics { contentDescription = "正文" },
                                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                                        color = MaterialTheme.colorScheme.onSurface,
                                        lineHeight = 30.sp,
                                    ),
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Sentences,
                                    ),
                                    decorationBox = { innerTextField ->
                                        Box {
                                            if (body.isEmpty()) {
                                                Text(
                                                    "写下此刻的想法……",
                                                    style = MaterialTheme.typography.bodyLarge,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            innerTextField()
                                        }
                                    },
                                )
                            }
                        }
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
                            onClick = openReminder,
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
                        SectionHeading(
                            title = "待办清单",
                            icon = Icons.Outlined.CheckCircle,
                            actionLabel = "添加待办",
                            onAction = { viewModel.addTodo(noteId) },
                        )
                    }
                    if (noteWithTodos?.todos.isNullOrEmpty()) {
                        item {
                            Text(
                                "把想做的事，一件件记下来。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                            )
                        }
                    }
                    items(
                        noteWithTodos?.todos.orEmpty().sortedBy { it.position },
                        key = { it.id },
                    ) { todo ->
                        TodoRow(
                            todo = todo,
                            onTextChange = { viewModel.updateTodoText(todo, it) },
                            onCheckedChange = { viewModel.setTodoDone(todo, it) },
                            onDelete = { viewModel.deleteTodo(todo) },
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }
}
