package com.example.memoapp.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.data.TodoItemEntity
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    viewModel: MemoViewModel,
    noteId: Long,
    onBack: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val noteWithTodos by viewModel.observeNote(noteId).collectAsState(initial = null)
    val allTags by viewModel.tags.collectAsState()
    val note = noteWithTodos?.note
    var title by rememberSaveable(noteId) { mutableStateOf("") }
    var body by rememberSaveable(noteId) { mutableStateOf("") }
    var loadedNoteId by rememberSaveable { mutableLongStateOf(0L) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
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
            shape = MemoDialogShape,
            title = { Text("删除备忘录？") },
            text = { Text("删除后无法从应用内恢复。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteNote(noteId, onBack)
                    },
                ) {
                    Text("删除", color = scheme.error)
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
                    containerColor = scheme.background,
                    scrolledContainerColor = scheme.background,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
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
                    Box {
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "更多")
                        }
                        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (note?.isArchived == true) "取消归档" else "归档") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (note?.isArchived == true) {
                                            Icons.Default.Unarchive
                                        } else {
                                            Icons.Default.Archive
                                        },
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    note?.let { currentNote ->
                                        viewModel.setArchived(
                                            noteId = currentNote.id,
                                            archived = !currentNote.isArchived,
                                            onArchived = onBack,
                                        )
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("删除", color = scheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Delete,
                                        contentDescription = null,
                                        tint = scheme.error,
                                    )
                                },
                                onClick = {
                                    showMenu = false
                                    showDeleteDialog = true
                                },
                            )
                        }
                    }
                },
            )
        },
        containerColor = scheme.background,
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
            val todos = noteWithTodos?.todos.orEmpty().sortedBy { it.position }
            val doneCount = todos.count { it.isDone }
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                item {
                    BasicTextField(
                        value = title,
                        onValueChange = {
                            title = it
                            viewModel.updateNoteContent(noteId, title, body)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 12.dp),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 28.sp,
                            lineHeight = 36.sp,
                            fontWeight = FontWeight.Medium,
                            color = scheme.onSurface,
                        ),
                        cursorBrush = SolidColor(scheme.primary),
                        decorationBox = { inner ->
                            Box {
                                if (title.isEmpty()) {
                                    Text(
                                        text = "标题",
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            fontSize = 28.sp,
                                            lineHeight = 36.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = scheme.onSurfaceVariant,
                                        ),
                                    )
                                }
                                inner()
                            }
                        },
                    )
                }
                item {
                    TextField(
                        value = body,
                        onValueChange = {
                            body = it
                            viewModel.updateNoteContent(noteId, title, body)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 160.dp),
                        placeholder = { Text("正文") },
                        shape = MemoCardShape,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = 16.sp,
                            lineHeight = 24.sp,
                        ),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = scheme.surfaceContainer,
                            unfocusedContainerColor = scheme.surfaceContainer,
                            disabledContainerColor = scheme.surfaceContainer,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            disabledIndicatorColor = Color.Transparent,
                        ),
                    )
                }
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (todos.isEmpty()) "待办清单" else "待办清单  $doneCount/${todos.size}",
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
                items(todos, key = { it.id }) { todo ->
                    TodoRow(
                        todo = todo,
                        onTextChange = { viewModel.updateTodo(todo, text = it) },
                        onCheckedChange = { viewModel.updateTodo(todo, isDone = it) },
                        onDelete = { viewModel.deleteTodo(todo) },
                    )
                }
                item {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp, bottom = 24.dp),
                        shape = MemoCardShape,
                        colors = CardDefaults.cardColors(
                            containerColor = scheme.surfaceContainerLow,
                        ),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    ) {
                        ImageSection(
                            images = noteWithTodos?.images.orEmpty().sortedBy { it.position },
                            onAddImage = { imagePicker.launch("image/*") },
                            onDeleteImage = {
                                deleteLocalImageFile(it.uri)
                                viewModel.deleteImage(it)
                            },
                        )
                        HorizontalDivider(color = scheme.outlineVariant)
                        TagSection(
                            tags = noteWithTodos?.tags.orEmpty(),
                            onManage = { showTagDialog = true },
                        )
                        HorizontalDivider(color = scheme.outlineVariant)
                        ReminderSummary(
                            reminderAt = note.reminderAt,
                            reminderDone = note.reminderDone,
                            onClick = {
                                onRequestNotificationPermission()
                                showReminderDialog = true
                            },
                        )
                    }
                }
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
    val scheme = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
    ) {
        Checkbox(
            checked = todo.isDone,
            onCheckedChange = { onCheckedChange(it) },
        )
        BasicTextField(
            value = todo.text,
            onValueChange = onTextChange,
            modifier = Modifier.weight(1f),
            singleLine = true,
            textStyle = TextStyle(
                fontSize = 16.sp,
                lineHeight = 24.sp,
                color = if (todo.isDone) scheme.onSurfaceVariant else scheme.onSurface,
                textDecoration = if (todo.isDone) TextDecoration.LineThrough else TextDecoration.None,
            ),
            cursorBrush = SolidColor(scheme.primary),
            decorationBox = { inner ->
                Box {
                    if (todo.text.isEmpty()) {
                        Text(
                            text = "待办事项",
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    inner()
                }
            },
        )
        IconButton(onClick = onDelete) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "删除待办",
                tint = scheme.onSurfaceVariant,
            )
        }
    }
}
