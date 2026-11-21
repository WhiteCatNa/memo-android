package com.example.memoapp.ui.screen

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.data.NoteMarkdownFormatter
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.components.ImageSection
import com.example.memoapp.ui.components.MemoBodyInputShape
import com.example.memoapp.ui.components.MemoInputShape
import com.example.memoapp.ui.components.ReminderSummary
import com.example.memoapp.ui.components.TagSection
import com.example.memoapp.ui.components.TodoRow
import com.example.memoapp.ui.components.formatShortTime
import com.example.memoapp.ui.dialogs.ReminderDialog
import com.example.memoapp.ui.dialogs.TagManagerDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    viewModel: MemoViewModel,
    noteId: Long,
    isNewNote: Boolean,
    snackbarHostState: SnackbarHostState,
    onShowMessage: (String, String?, (() -> Unit)?) -> Unit,
    onOpenNote: (Long) -> Unit,
    onBack: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    val context = LocalContext.current
    val noteWithTodos by viewModel.observeNote(noteId).collectAsState(initial = null)
    val allTags by viewModel.tags.collectAsState()
    val note = noteWithTodos?.note
    var title by rememberSaveable(noteId) { mutableStateOf("") }
    var body by rememberSaveable(noteId) { mutableStateOf("") }
    var loadedNoteId by rememberSaveable(noteId) { mutableLongStateOf(0L) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            viewModel.importAndAddImage(
                noteId = noteId,
                sourceUri = uri.toString(),
                onError = { onShowMessage("添加图片失败，请重试", null, null) },
            )
        }
    }

    LaunchedEffect(note?.id) {
        if (note != null && loadedNoteId != note.id) {
            title = note.title
            body = note.body
            loadedNoteId = note.id
        }
    }

    // 离开编辑页时确保把防抖队列中未落盘的文本立即写入数据库
    DisposableEffect(noteId) {
        onDispose {
            viewModel.flushPendingNoteSave(noteId)
        }
    }

    fun navigateBack() {
        viewModel.finishEditingNote(
            noteId = noteId,
            cleanupBlankDraft = isNewNote,
            onFinished = onBack,
        )
    }

    // 拦截系统返回手势/返回键，使其返回列表而不是直接退出应用
    BackHandler(onBack = ::navigateBack)

    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("删除备忘录？") },
            text = { Text("删除后无法从应用内恢复，关联图片也会同步清理。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDeleteDialog = false
                        viewModel.deleteNote(noteId) {
                            onShowMessage("已删除备忘录", null, null)
                            onBack()
                        }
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
            onConfirm = { reminderTime ->
                showReminderDialog = false
                viewModel.setReminder(noteId, reminderTime)
                onShowMessage("已设置提醒", null, null)
            },
            onClear = {
                showReminderDialog = false
                viewModel.setReminder(noteId, null)
                onShowMessage("已清除提醒", null, null)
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
                    IconButton(onClick = ::navigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    // 高频操作保留在外层，低频操作收入更多菜单，避免窄屏设备挤压标题空间
                    IconButton(
                        onClick = {
                            note?.let { currentNote ->
                                val markdown = NoteMarkdownFormatter.format(
                                    title = title,
                                    body = body,
                                    tags = noteWithTodos?.tags.orEmpty(),
                                    todos = noteWithTodos?.todos.orEmpty(),
                                    reminderAt = currentNote.reminderAt,
                                    reminderDone = currentNote.reminderDone,
                                )
                                shareNoteMarkdown(context, title.ifBlank { "无标题备忘录" }, markdown)
                            }
                        },
                    ) {
                        Icon(Icons.Default.Share, contentDescription = "分享 Markdown")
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
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "更多操作")
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (note?.isPinned == true) "取消置顶" else "置顶备忘录") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (note?.isPinned == true) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    note?.let { currentNote ->
                                        val nextPinned = !currentNote.isPinned
                                        viewModel.setPinned(currentNote.id, nextPinned)
                                        onShowMessage(if (nextPinned) "已置顶" else "已取消置顶", null, null)
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("复制一份") },
                                leadingIcon = {
                                    Icon(Icons.Default.ContentCopy, contentDescription = null)
                                },
                                onClick = {
                                    showMoreMenu = false
                                    note?.let { currentNote ->
                                        viewModel.duplicateNote(currentNote.id) { duplicatedId ->
                                            onShowMessage("已复制备忘录，正在打开副本", null, null)
                                            onOpenNote(duplicatedId)
                                        }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text(if (note?.isArchived == true) "取消归档" else "移入归档") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (note?.isArchived == true) Icons.Default.Unarchive else Icons.Default.Archive,
                                        contentDescription = null,
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    note?.let { currentNote ->
                                        val nextArchived = !currentNote.isArchived
                                        viewModel.setArchived(
                                            noteId = currentNote.id,
                                            archived = nextArchived,
                                            onArchived = {
                                                onShowMessage("已移入归档", "撤销") {
                                                    viewModel.setArchived(currentNote.id, archived = false)
                                                }
                                                onBack()
                                            },
                                        )
                                        if (!nextArchived) {
                                            onShowMessage("已取消归档", null, null)
                                        }
                                    }
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("删除备忘录", color = MaterialTheme.colorScheme.error) },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Delete,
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
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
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
            val sortedImages = remember(noteWithTodos?.images) {
                noteWithTodos?.images.orEmpty().sortedBy { it.position }
            }
            val sortedTodos = remember(noteWithTodos?.todos) {
                noteWithTodos?.todos.orEmpty().sortedWith(compareBy({ it.position }, { it.id }))
            }
            val completedTodoCount = remember(sortedTodos) { sortedTodos.count { it.isDone } }
            val charCount = remember(title, body) {
                title.count { !it.isWhitespace() } + body.count { !it.isWhitespace() }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "字数 $charCount",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = "更新于 ${formatShortTime(note.updatedAt)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (note.isPinned) {
                            Text(
                                text = "已置顶",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        if (note.isArchived) {
                            Text(
                                text = "已归档",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
                item {
                    OutlinedTextField(
                        value = title,
                        onValueChange = { nextTitle ->
                            title = nextTitle
                            viewModel.scheduleNoteContentSave(noteId, nextTitle, body)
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
                        onValueChange = { nextBody ->
                            body = nextBody
                            viewModel.scheduleNoteContentSave(noteId, title, nextBody)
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
                        images = sortedImages,
                        onAddImage = { imagePicker.launch("image/*") },
                        onDeleteImage = { viewModel.deleteImage(it) },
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
                            text = if (sortedTodos.isEmpty()) "待办清单" else "待办清单 ($completedTodoCount/${sortedTodos.size})",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        if (completedTodoCount > 0) {
                            TextButton(
                                onClick = {
                                    viewModel.deleteCompletedTodos(noteId) { removed ->
                                        if (removed > 0) {
                                            onShowMessage("已清除 $removed 条已完成待办", null, null)
                                        }
                                    }
                                },
                            ) {
                                Text("清除已完成")
                            }
                        }
                        TextButton(onClick = { viewModel.addTodo(noteId) }) {
                            Icon(Icons.Default.Add, contentDescription = null)
                            Text("添加")
                        }
                    }
                }
                itemsIndexed(sortedTodos, key = { _, item -> item.id }) { index, todo ->
                    TodoRow(
                        todo = todo,
                        onTextChange = { viewModel.updateTodo(todo, text = it) },
                        onCheckedChange = { viewModel.updateTodo(todo, isDone = it) },
                        onDelete = { viewModel.deleteTodo(todo) },
                        canMoveUp = index > 0,
                        canMoveDown = index < sortedTodos.lastIndex,
                        onMoveUp = { viewModel.moveTodo(noteId, todo.id, moveUp = true) },
                        onMoveDown = { viewModel.moveTodo(noteId, todo.id, moveUp = false) },
                        onAddNext = { viewModel.addTodo(noteId) },
                    )
                }
                item {
                    Spacer(Modifier.height(80.dp))
                }
            }
        }
    }
}

private fun shareNoteMarkdown(context: Context, subject: String, content: String) {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, content)
    }
    context.startActivity(Intent.createChooser(sendIntent, "分享备忘录"))
}
