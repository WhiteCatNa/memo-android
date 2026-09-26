package com.example.memoapp.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.data.TodoItemEntity
import com.example.memoapp.ui.glass.GlassDialog
import com.example.memoapp.ui.glass.GlassMenu
import com.example.memoapp.ui.glass.GlassMenuItem
import com.example.memoapp.ui.glass.GlassMotion
import com.example.memoapp.ui.glass.GlassSnackbarHost
import com.example.memoapp.ui.glass.GlassSurface
import com.example.memoapp.ui.glass.GlassTopBar
import com.example.memoapp.ui.glass.ProvideHazeState
import com.example.memoapp.ui.glass.memoHazeSource
import com.example.memoapp.ui.glass.rememberGlassScroll
import com.example.memoapp.ui.glass.rememberMemoHazeState
import kotlinx.coroutines.launch

private data class LoadedNote(val value: NoteWithTodos?)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun NoteEditorScreen(
    viewModel: MemoViewModel,
    noteId: Long,
    onBack: () -> Unit,
    onDuplicated: (Long) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val snackbarHostState = remember { SnackbarHostState() }
    val loadedNote by produceState<LoadedNote?>(initialValue = null, noteId) {
        viewModel.observeNote(noteId).collect { value = LoadedNote(it) }
    }
    val noteWithTodos = loadedNote?.value
    val allTags by viewModel.tags.collectAsState()
    val note = noteWithTodos?.note
    var title by rememberSaveable(noteId) { mutableStateOf("") }
    var body by rememberSaveable(noteId) { mutableStateOf("") }
    var loadedNoteId by rememberSaveable { mutableLongStateOf(0L) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    val hazeState = rememberMemoHazeState()
    val listState = rememberLazyListState()
    val glassScroll = rememberGlassScroll(listState)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val copied = runCatching { copyImageToNoteFolder(context, noteId, uri) }
                copied.onSuccess { viewModel.addImage(noteId, it) }
                copied.onFailure { error ->
                    snackbarHostState.showSnackbar(error.message?.takeIf { it.isNotBlank() } ?: "无法打开所选图片")
                }
            }
        }
    }

    val blockingOverlay = showDeleteDialog || showReminderDialog || showTagDialog
    BackHandler(enabled = showMenu) { showMenu = false }
    BackHandler(enabled = !showMenu && !blockingOverlay) { onBack() }

    LaunchedEffect(note?.id) {
        if (note != null && loadedNoteId != note.id) {
            title = note.title
            body = note.body
            loadedNoteId = note.id
        }
    }

    ProvideHazeState(hazeState) {
        with(sharedTransitionScope) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .sharedBounds(
                        sharedContentState = rememberSharedContentState(key = "note-$noteId"),
                        animatedVisibilityScope = animatedVisibilityScope,
                        boundsTransform = { _, _ ->
                            spring(dampingRatio = GlassMotion.Damping, stiffness = Spring.StiffnessMedium)
                        },
                    ),
            ) {
                Scaffold(
                    containerColor = scheme.background,
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    snackbarHost = {
                        GlassSnackbarHost(
                            hostState = snackbarHostState,
                            modifier = Modifier.navigationBarsPadding(),
                            bottomPadding = 16.dp,
                        )
                    },
                ) { _ ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .memoHazeSource(hazeState),
                    ) {
                        if (loadedNote == null) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = statusTop + 72.dp),
                            ) {
                                Text("正在打开备忘录")
                            }
                        } else if (note == null) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = statusTop + 72.dp),
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("这条备忘录不存在")
                                    TextButton(onClick = onBack) {
                                        Text("返回")
                                    }
                                }
                            }
                        } else {
                            val todos = noteWithTodos?.todos.orEmpty().sortedBy { it.position }
                            val doneCount = todos.count { it.isDone }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = statusTop + 72.dp,
                                    bottom = navBottom + 24.dp,
                                ),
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
                                    GlassSurface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp, bottom = 24.dp),
                                        shape = RoundedCornerShape(28.dp),
                                        tint = scheme.surface.copy(alpha = 0.55f),
                                        captureBlur = false,
                                        shadowElevation = 8.dp,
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
                GlassTopBar(
                    scrollProgress = glassScroll.progress,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                        }
                    },
                    title = {
                        Text(
                            text = "编辑备忘录",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(start = 4.dp),
                        )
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
                                showMenu = false
                                showReminderDialog = true
                            },
                        ) {
                            Icon(Icons.Default.Alarm, contentDescription = "设置提醒")
                        }
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Default.MoreVert, contentDescription = "更多")
                        }
                    },
                )
                if (showMenu) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.12f))
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { showMenu = false },
                            ),
                    )
                }
                GlassMenu(
                    expanded = showMenu,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = statusTop + 78.dp, end = 16.dp),
                ) {
                    GlassMenuItem(
                        label = "分享",
                        icon = { Icon(Icons.Default.Share, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            val current = note ?: return@GlassMenuItem
                            val reminderText = current.reminderAt?.let { reminderAt ->
                                val formatted = formatFullTime(reminderAt)
                                if (current.reminderDone) "已提醒 $formatted" else formatted
                            }
                            val text = NoteShareText.format(
                                title = title,
                                body = body,
                                todos = noteWithTodos?.todos.orEmpty(),
                                tags = noteWithTodos?.tags.orEmpty(),
                                reminderText = reminderText,
                            )
                            val subject = title.trim().ifBlank { "备忘录" }
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, subject)
                                putExtra(Intent.EXTRA_TEXT, text)
                            }
                            context.startActivity(Intent.createChooser(send, "分享备忘录"))
                        },
                    )
                    GlassMenuItem(
                        label = "复制",
                        icon = { Icon(Icons.Default.ContentCopy, contentDescription = null) },
                        onClick = {
                            showMenu = false
                            viewModel.duplicateNote(noteId, onDuplicated)
                        },
                    )
                    GlassMenuItem(
                        label = if (note?.isArchived == true) "取消归档" else "归档",
                        icon = {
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
                    GlassMenuItem(
                        label = "删除",
                        labelColor = scheme.error,
                        icon = {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = scheme.error)
                        },
                        onClick = {
                            showMenu = false
                            showDeleteDialog = true
                        },
                    )
                }
                if (showDeleteDialog) {
                    GlassDialog(
                        onDismissRequest = { showDeleteDialog = false },
                        title = { Text("删除备忘录？") },
                        text = { Text("删除后可以在列表里撤销。") },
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
    var text by rememberSaveable(todo.id) { mutableStateOf(todo.text) }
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
            value = text,
            onValueChange = {
                text = it
                onTextChange(it)
            },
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
                    if (text.isEmpty()) {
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
