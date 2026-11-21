package com.example.memoapp.ui.screen

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.data.NoteMarkdownFormatter
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.components.ImageSection
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoDialogShape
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
    val isTrashed = note?.isTrashed == true
    var title by rememberSaveable(noteId) { mutableStateOf("") }
    var body by rememberSaveable(noteId) { mutableStateOf("") }
    var loadedNoteId by rememberSaveable(noteId) { mutableLongStateOf(0L) }
    var showPermanentDeleteDialog by remember { mutableStateOf(false) }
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

    if (showPermanentDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showPermanentDeleteDialog = false },
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("永久删除备忘录") },
            text = {
                Text(
                    text = "删除后无法恢复，关联图片也会一并清除。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showPermanentDeleteDialog = false
                        viewModel.deleteNote(noteId) {
                            onShowMessage("已永久删除", null, null)
                            onBack()
                        }
                    },
                ) {
                    Text("永久删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showPermanentDeleteDialog = false }) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (showReminderDialog && note != null && !isTrashed) {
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

    if (showTagDialog && note != null && !isTrashed) {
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
                title = {},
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
                    if (!isTrashed) {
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
                            Icon(Icons.Outlined.Share, contentDescription = "分享 Markdown")
                        }
                        IconButton(
                            onClick = {
                                onRequestNotificationPermission()
                                showReminderDialog = true
                            },
                        ) {
                            Icon(Icons.Outlined.NotificationsNone, contentDescription = "设置提醒")
                        }
                    }
                    Box {
                        IconButton(onClick = { showMoreMenu = true }) {
                            Icon(Icons.Outlined.MoreVert, contentDescription = "更多操作")
                        }
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false },
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            if (isTrashed) {
                                DropdownMenuItem(
                                    text = { Text("恢复备忘录") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.Restore, contentDescription = null)
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.restoreNote(noteId) {
                                            onShowMessage("已恢复备忘录", null, null)
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text("永久删除", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.DeleteForever,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        showPermanentDeleteDialog = true
                                    },
                                )
                            } else {
                                DropdownMenuItem(
                                    text = { Text(if (note?.isPinned == true) "取消置顶" else "置顶备忘录") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (note?.isPinned == true) {
                                                Icons.Filled.PushPin
                                            } else {
                                                Icons.Outlined.PushPin
                                            },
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
                                        Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        note?.let { currentNote ->
                                            viewModel.duplicateNote(currentNote.id) { duplicatedId ->
                                                onShowMessage("已创建副本", null, null)
                                                onOpenNote(duplicatedId)
                                            }
                                        }
                                    },
                                )
                                DropdownMenuItem(
                                    text = { Text(if (note?.isArchived == true) "取消归档" else "移入归档") },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = if (note?.isArchived == true) {
                                                Icons.Outlined.Unarchive
                                            } else {
                                                Icons.Outlined.Archive
                                            },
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
                                    text = { Text("移入最近删除", color = MaterialTheme.colorScheme.error) },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Outlined.DeleteOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.error,
                                        )
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        viewModel.moveNoteToTrash(noteId) {
                                            onShowMessage("已移入最近删除", "撤销") {
                                                viewModel.restoreNote(noteId)
                                            }
                                            onBack()
                                        }
                                    },
                                )
                            }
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
                Text(
                    text = "正在打开…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                    .padding(padding),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (isTrashed) {
                    item {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MemoCardShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "位于最近删除，恢复后可编辑",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    onClick = {
                                        viewModel.restoreNote(noteId) {
                                            onShowMessage("已恢复备忘录", null, null)
                                        }
                                    },
                                ) {
                                    Text("恢复")
                                }
                                TextButton(onClick = { showPermanentDeleteDialog = true }) {
                                    Text("彻底删除", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }

                // 极简元信息条
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "字数 $charCount · 更新于 ${formatShortTime(note.updatedAt)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (note.isPinned && !isTrashed) {
                            StatusBadge(label = "置顶")
                        }
                        if (note.isArchived && !isTrashed) {
                            StatusBadge(label = "归档")
                        }
                    }
                }

                // 无框沉浸式标题与正文纸面画布
                item {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            if (title.isEmpty()) {
                                Text(
                                    text = "无标题",
                                    style = MaterialTheme.typography.headlineMedium.copy(
                                        fontSize = 26.sp,
                                        lineHeight = 34.sp,
                                        fontWeight = FontWeight.Medium,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                )
                            }
                            BasicTextField(
                                value = title,
                                onValueChange = { nextTitle ->
                                    if (!isTrashed) {
                                        title = nextTitle
                                        viewModel.scheduleNoteContentSave(noteId, nextTitle, body)
                                    }
                                },
                                readOnly = isTrashed,
                                singleLine = true,
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                textStyle = MaterialTheme.typography.headlineMedium.copy(
                                    fontSize = 26.sp,
                                    lineHeight = 34.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        HorizontalDivider(
                            thickness = 0.5.dp,
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 180.dp),
                        ) {
                            if (body.isEmpty()) {
                                Text(
                                    text = "写下此刻的想法…",
                                    style = MaterialTheme.typography.bodyLarge.copy(
                                        fontSize = 17.sp,
                                        lineHeight = 29.sp,
                                    ),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                                )
                            }
                            BasicTextField(
                                value = body,
                                onValueChange = { nextBody ->
                                    if (!isTrashed) {
                                        body = nextBody
                                        viewModel.scheduleNoteContentSave(noteId, title, nextBody)
                                    }
                                },
                                readOnly = isTrashed,
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                textStyle = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 17.sp,
                                    lineHeight = 29.sp,
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 180.dp),
                            )
                        }
                    }
                }

                // 待办清单区块
                item {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (sortedTodos.isEmpty()) {
                                "待办清单"
                            } else {
                                "待办清单 · $completedTodoCount/${sortedTodos.size}"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        if (!isTrashed && completedTodoCount > 0) {
                            TextButton(
                                onClick = {
                                    viewModel.deleteCompletedTodos(noteId) { removed ->
                                        if (removed > 0) {
                                            onShowMessage("已清除 $removed 条已完成待办", null, null)
                                        }
                                    }
                                },
                            ) {
                                Text("清除已完成", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        if (!isTrashed) {
                            TextButton(onClick = { viewModel.addTodo(noteId) }) {
                                Icon(
                                    imageVector = Icons.Outlined.Add,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("添加")
                            }
                        }
                    }
                }
                itemsIndexed(sortedTodos, key = { _, item -> item.id }) { index, todo ->
                    TodoRow(
                        todo = todo,
                        readOnly = isTrashed,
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
                    Spacer(Modifier.height(4.dp))
                    TagSection(
                        tags = noteWithTodos?.tags.orEmpty(),
                        readOnly = isTrashed,
                        onManage = { showTagDialog = true },
                    )
                }
                item {
                    ReminderSummary(
                        reminderAt = note.reminderAt,
                        reminderDone = note.reminderDone,
                        readOnly = isTrashed,
                        onClick = {
                            onRequestNotificationPermission()
                            showReminderDialog = true
                        },
                    )
                }
                item {
                    ImageSection(
                        images = sortedImages,
                        readOnly = isTrashed,
                        onAddImage = { imagePicker.launch("image/*") },
                        onDeleteImage = { viewModel.deleteImage(it) },
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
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
