package com.example.memoapp.ui.screen

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.memoapp.ai.AiSpeechSpeaker
import com.example.memoapp.data.MarkdownInsertHelper
import com.example.memoapp.data.MarkdownParser
import com.example.memoapp.data.MarkdownSnippet
import com.example.memoapp.data.NoteMarkdownFormatter
import com.example.memoapp.data.NoteStatsCalculator
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.NoteEditHistory
import com.example.memoapp.ui.components.ImageSection
import com.example.memoapp.ui.components.MarkdownNoteBody
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoDialogShape
import com.example.memoapp.ui.components.ReminderSummary
import com.example.memoapp.ui.components.TagSection
import com.example.memoapp.ui.components.TodoRow
import com.example.memoapp.ui.components.formatShortTime
import com.example.memoapp.ui.dialogs.AiSettingsDialog
import com.example.memoapp.ui.dialogs.AiWorkspaceSheet
import com.example.memoapp.ui.dialogs.NoteAiAssistantSheet
import com.example.memoapp.ui.dialogs.ReminderDialog
import com.example.memoapp.ui.dialogs.TagManagerDialog
import com.example.memoapp.ui.theme.LocalHasAppBackground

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
    val lifecycleOwner = LocalLifecycleOwner.current
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val noteWithTodos by viewModel.observeNote(noteId).collectAsState(initial = null)
    val allTags by viewModel.tags.collectAsState()
    val allNotesForAi by viewModel.allNotesForAi.collectAsState()
    val workspaceChatMessages by viewModel.workspaceChatMessages.collectAsState()
    val aiSettings by viewModel.aiSettings.collectAsState()
    val hasAppBackground = LocalHasAppBackground.current
    val note = noteWithTodos?.note
    val isTrashed = note?.isTrashed == true
    var isEditing by rememberSaveable(noteId) { mutableStateOf(isNewNote) }
    val effectiveEditing = isEditing && !isTrashed
    var title by rememberSaveable(noteId) { mutableStateOf("") }
    var body by rememberSaveable(noteId) { mutableStateOf("") }
    var loadedNoteId by rememberSaveable(noteId) { mutableLongStateOf(0L) }
    val editHistory = remember(noteId) {
        NoteEditHistory().apply { reset(title, body) }
    }
    var historyTick by remember(noteId) { mutableIntStateOf(0) }
    var showPermanentDeleteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showNoteAiSheet by remember { mutableStateOf(false) }
    var showNoteCommandSheet by remember { mutableStateOf(false) }
    var showAiSettingsDialog by remember { mutableStateOf(false) }

    val speaker = remember(context) { AiSpeechSpeaker(context) }
    val isSpeakingNote by speaker.isSpeaking.collectAsState()
    val noteSpeechError by speaker.lastError.collectAsState()

    LaunchedEffect(noteSpeechError) {
        noteSpeechError?.let { err ->
            onShowMessage(err, null, null)
        }
    }

    DisposableEffect(speaker) {
        onDispose {
            speaker.shutdown()
        }
    }

    LaunchedEffect(isTrashed) {
        if (isTrashed) {
            isEditing = false
        }
    }

    fun exitEditMode() {
        viewModel.flushPendingNoteSave(noteId)
        focusManager.clearFocus()
        keyboardController?.hide()
        isEditing = false
    }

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
            editHistory.reset(note.title, note.body)
            historyTick++
        }
    }

    LaunchedEffect(note?.id, note?.updatedAt, effectiveEditing) {
        if (note != null && loadedNoteId == note.id && !effectiveEditing && (title != note.title || body != note.body)) {
            title = note.title
            body = note.body
            editHistory.reset(note.title, note.body)
            historyTick++
        }
    }

    // 应用切入后台（ON_STOP）或离开编辑页时确保将防抖队列中未落盘文本立即写入数据库
    DisposableEffect(lifecycleOwner, noteId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                viewModel.flushPendingNoteSave(noteId)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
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
            initialRepeatRule = note.repeatRule,
            onDismiss = { showReminderDialog = false },
            onConfirm = { reminderTime, repeatRule ->
                showReminderDialog = false
                viewModel.setReminder(noteId, reminderTime, repeatRule)
                onShowMessage("已设置提醒（${repeatRule.label}）", null, null)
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

    if (showNoteAiSheet && note != null && !isTrashed) {
        fun commitAiTitle(nextTitle: String) {
            title = nextTitle
            editHistory.record(nextTitle, body)
            historyTick++
            viewModel.scheduleNoteContentSave(noteId, nextTitle, body)
            viewModel.flushPendingNoteSave(noteId)
        }

        fun commitAiBody(nextBody: String) {
            body = nextBody
            editHistory.record(title, nextBody)
            historyTick++
            viewModel.scheduleNoteContentSave(noteId, title, nextBody)
            viewModel.flushPendingNoteSave(noteId)
        }

        NoteAiAssistantSheet(
            aiSettings = aiSettings,
            title = title,
            body = body,
            existingTodos = noteWithTodos?.todos.orEmpty().map { it.text },
            existingTags = noteWithTodos?.tags.orEmpty().map { it.name },
            images = noteWithTodos?.images.orEmpty().sortedBy { it.position },
            onOpenSettings = { showAiSettingsDialog = true },
            onRunAction = { action, customPrompt, onStreamUpdate, onSuccess, onError ->
                viewModel.runNoteAiAction(
                    action = action,
                    title = title,
                    body = body,
                    existingTodos = noteWithTodos?.todos.orEmpty().map { it.text },
                    existingNoteTags = noteWithTodos?.tags.orEmpty().map { it.name },
                    customPrompt = customPrompt,
                    onStreamUpdate = onStreamUpdate,
                    onSuccess = onSuccess,
                    onError = onError,
                )
            },
            onAnalyzeImage = viewModel::analyzeNoteImageAi,
            onApplyTitle = { newTitle ->
                commitAiTitle(newTitle)
                onShowMessage("已应用 AI 建议标题", null, null)
            },
            onReplaceBody = { newBody ->
                commitAiBody(newBody)
                onShowMessage("已更新正文内容", null, null)
            },
            onAppendBody = { extraBody ->
                val merged = if (body.isBlank()) extraBody else "${body.trimEnd()}\n\n$extraBody"
                commitAiBody(merged)
                onShowMessage("已追加到正文", null, null)
            },
            onPrependBody = { summary ->
                val summaryBlock = "> AI 摘要\n> ${summary.replace("\n", "\n> ")}"
                val merged = if (body.isBlank()) summaryBlock else "$summaryBlock\n\n$body"
                commitAiBody(merged)
                onShowMessage("已将摘要插入正文顶部", null, null)
            },
            onCopyText = { textToCopy ->
                clipboardManager.setText(AnnotatedString(textToCopy))
                onShowMessage("已复制 AI 结果", null, null)
            },
            onAddTodos = { todosToAdd ->
                viewModel.appendTodosToNote(noteId, todosToAdd) { added ->
                    onShowMessage(
                        if (added > 0) "已添加 $added 条待办" else "待办已存在，未重复添加",
                        null,
                        null,
                    )
                }
            },
            onAddTags = { tagsToAdd ->
                viewModel.addTagNamesToNote(noteId, tagsToAdd) { added ->
                    onShowMessage(
                        if (added > 0) "已应用 $added 个标签" else "标签已在当前笔记中",
                        null,
                        null,
                    )
                }
            },
            onSetReminder = { reminderAt ->
                onRequestNotificationPermission()
                viewModel.setReminder(noteId, reminderAt)
                onShowMessage("已设置 AI 识别的提醒", null, null)
            },
            onOpenFullCommandSheet = {
                showNoteAiSheet = false
                showNoteCommandSheet = true
            },
            onDismiss = { showNoteAiSheet = false },
        )
    }

    if (showNoteCommandSheet && note != null) {
        AiWorkspaceSheet(
            aiSettings = aiSettings,
            allNotes = allNotesForAi,
            onOpenSettings = { showAiSettingsDialog = true },
            onAskWorkspace = { q, focusedIds, onStream, onSuccess, onError ->
                viewModel.askWorkspaceAi(
                    question = q,
                    focusedNoteIds = focusedIds,
                    onStreamUpdate = onStream,
                    onSuccess = onSuccess,
                    onError = onError,
                )
            },
            onGenerateDailyBrief = viewModel::generateDailyBriefAi,
            onSaveDraft = { draft ->
                showNoteCommandSheet = false
                viewModel.saveAiMemoDraft(draft) { createdId ->
                    onShowMessage("已保存 AI 生成的备忘录", null, null)
                    onOpenNote(createdId)
                }
            },
            onOpenNote = { targetId ->
                showNoteCommandSheet = false
                if (targetId != noteId) {
                    onOpenNote(targetId)
                }
            },
            onDismiss = { showNoteCommandSheet = false },
            chatMessages = workspaceChatMessages,
            onClearHistory = viewModel::clearWorkspaceChatHistory,
            onExecuteActions = { msgId, actions, onDone, onErr ->
                viewModel.executeWorkspaceAiActions(
                    messageId = msgId,
                    actions = actions,
                    onCompleted = { res ->
                        onShowMessage("已执行 ${res.appliedCount} 项 AI 操作", null, null)
                        onDone(res)
                    },
                    onError = onErr,
                )
            },
            onUndoActions = { msgId, onDone, onErr ->
                viewModel.undoWorkspaceAiActions(
                    messageId = msgId,
                    onCompleted = { reverted ->
                        onShowMessage("已撤销本轮 AI 对 $reverted 篇笔记的改动", null, null)
                        onDone(reverted)
                    },
                    onError = onErr,
                )
            },
            onToggleAutoSpeak = {
                viewModel.updateAiSettings(aiSettings.copy(ttsAutoSpeak = !aiSettings.ttsAutoSpeak))
            },
            onToggleAutoExecute = { enabled ->
                viewModel.updateAiSettings(aiSettings.copy(aiAutoExecuteActions = enabled))
            },
            initialFocusedNoteIds = setOf(noteId),
            onTranscribeAudio = viewModel::transcribeVoiceAudio,
        )
    }

    if (showAiSettingsDialog) {
        AiSettingsDialog(
            initialSettings = aiSettings,
            onDismiss = { showAiSettingsDialog = false },
            onSave = { updated ->
                viewModel.updateAiSettings(updated)
                showAiSettingsDialog = false
                onShowMessage("已保存 AI 设置", null, null)
            },
            onTestConnection = { candidate, onSuccess, onError ->
                viewModel.testDeepSeekConnection(candidate, onSuccess, onError)
            },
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
                        if (effectiveEditing) {
                            val canUndo = remember(historyTick) { editHistory.canUndo }
                            val canRedo = remember(historyTick) { editHistory.canRedo }
                            IconButton(
                                enabled = canUndo,
                                onClick = {
                                    editHistory.undo()?.let { snapshot ->
                                        title = snapshot.title
                                        body = snapshot.body
                                        historyTick++
                                        viewModel.scheduleNoteContentSave(noteId, snapshot.title, snapshot.body)
                                    }
                                },
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "撤销")
                            }
                            IconButton(
                                enabled = canRedo,
                                onClick = {
                                    editHistory.redo()?.let { snapshot ->
                                        title = snapshot.title
                                        body = snapshot.body
                                        historyTick++
                                        viewModel.scheduleNoteContentSave(noteId, snapshot.title, snapshot.body)
                                    }
                                },
                            ) {
                                Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "重做")
                            }
                            IconButton(
                                onClick = { showNoteAiSheet = true },
                                modifier = Modifier.testTag("editor_ai_button"),
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = "AI 笔记助手")
                            }
                            FilledTonalButton(
                                onClick = ::exitEditMode,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .testTag("editor_done_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Check,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("完成")
                            }
                        } else {
                            FilledTonalButton(
                                onClick = { isEditing = true },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.testTag("editor_edit_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Edit,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.size(4.dp))
                                Text("编辑")
                            }
                            IconButton(
                                onClick = {
                                    if (isSpeakingNote) {
                                        speaker.stop()
                                    } else {
                                        val fullSpeechText = buildString {
                                            if (title.isNotBlank()) appendLine(title.trim())
                                            if (body.isNotBlank()) appendLine(body.trim())
                                            val todosList = noteWithTodos?.todos.orEmpty()
                                            if (todosList.isNotEmpty()) {
                                                appendLine("待办事项：")
                                                todosList.forEach { t ->
                                                    appendLine("${if (t.isDone) "已完成" else "未完成"}：${t.text}")
                                                }
                                            }
                                        }
                                        speaker.speak(
                                            rawMarkdown = fullSpeechText,
                                            utteranceId = "note_$noteId",
                                            speechRate = aiSettings.ttsSpeechRate,
                                        )
                                    }
                                },
                            ) {
                                Icon(
                                    imageVector = if (isSpeakingNote) {
                                        Icons.Outlined.StopCircle
                                    } else {
                                        Icons.AutoMirrored.Outlined.VolumeUp
                                    },
                                    contentDescription = if (isSpeakingNote) "停止朗读" else "朗读备忘录",
                                    tint = if (isSpeakingNote) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                )
                            }
                            IconButton(
                                onClick = { showNoteAiSheet = true },
                                modifier = Modifier.testTag("editor_ai_button"),
                            ) {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = "AI 笔记助手")
                            }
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
                                    text = { Text("复制为 Markdown") },
                                    leadingIcon = {
                                        Icon(Icons.Outlined.ContentPaste, contentDescription = null)
                                    },
                                    onClick = {
                                        showMoreMenu = false
                                        note?.let { currentNote ->
                                            val markdown = NoteMarkdownFormatter.format(
                                                title = title,
                                                body = body,
                                                tags = noteWithTodos?.tags.orEmpty(),
                                                todos = noteWithTodos?.todos.orEmpty(),
                                                reminderAt = currentNote.reminderAt,
                                                reminderDone = currentNote.reminderDone,
                                            )
                                            clipboardManager.setText(AnnotatedString(markdown))
                                            onShowMessage("已复制 Markdown", null, null)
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
        bottomBar = {
            if (note != null && effectiveEditing) {
                Surface(
                    color = if (hasAppBackground) {
                        MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        WritingBarChip(
                            label = "AI 助手",
                            emphasized = true,
                            icon = Icons.Outlined.AutoAwesome,
                            onClick = { showNoteAiSheet = true },
                        )
                        MarkdownSnippet.entries.forEach { snippet ->
                            WritingBarChip(
                                label = snippet.label,
                                onClick = {
                                    val updatedBody = MarkdownInsertHelper.insert(body, snippet)
                                    body = updatedBody
                                    editHistory.record(title, updatedBody)
                                    historyTick++
                                    viewModel.scheduleNoteContentSave(noteId, title, updatedBody)
                                },
                            )
                        }
                        WritingBarChip(
                            label = "待办",
                            icon = Icons.Outlined.Add,
                            onClick = { viewModel.addTodo(noteId) },
                        )
                        Surface(
                            onClick = { imagePicker.launch("image/*") },
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Row(
                                modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Image,
                                    contentDescription = "插入图片",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "图片",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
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
            val stats = remember(title, body, sortedTodos) {
                NoteStatsCalculator.calculate(title, body, sortedTodos)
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
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                                    text = "最近删除",
                                    style = MaterialTheme.typography.titleSmall,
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
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val metaSummary = buildString {
                            append("字数 ${stats.charCount}")
                            if (stats.estimatedReadMinutes > 0) {
                                append(" · 约 ${stats.estimatedReadMinutes} 分钟")
                            }
                            append(" · 更新于 ${formatShortTime(note.updatedAt)}")
                        }
                        Text(
                            text = metaSummary,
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

                // 无框沉浸式标题与正文纸面画布（浏览模式纯阅读可复制，编辑模式启用输入框）
                item {
                    val typography = MaterialTheme.typography
                    val fontScale = typography.bodyLarge.fontSize.value / 16f
                    val titleStyle = typography.headlineMedium.copy(
                        fontSize = 26.sp * fontScale,
                        lineHeight = 34.sp * fontScale,
                        fontWeight = FontWeight.Medium,
                    )
                    val bodyStyle = typography.bodyLarge.copy(
                        fontSize = 17.sp * fontScale,
                        lineHeight = 29.sp * fontScale,
                    )
                    val dividerColor by animateColorAsState(
                        targetValue = if (effectiveEditing) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                      else MaterialTheme.colorScheme.outlineVariant,
                        label = "canvasDivider",
                    )
                    val canvasBody: @Composable () -> Unit = {
                        if (effectiveEditing) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Box(modifier = Modifier.fillMaxWidth()) {
                                if (title.isEmpty()) {
                                    Text(
                                        text = "无标题",
                                        style = titleStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                BasicTextField(
                                    value = title,
                                    onValueChange = { nextTitle ->
                                        title = nextTitle
                                        editHistory.record(nextTitle, body)
                                        historyTick++
                                        viewModel.scheduleNoteContentSave(noteId, nextTitle, body)
                                    },
                                    readOnly = false,
                                    singleLine = true,
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    textStyle = titleStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("editor_title_input"),
                                )
                            }

                            HorizontalDivider(
                                thickness = 0.5.dp,
                                color = dividerColor,
                            )

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 180.dp),
                            ) {
                                if (body.isEmpty()) {
                                    Text(
                                        text = "写下此刻的想法…",
                                        style = bodyStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                BasicTextField(
                                    value = body,
                                    onValueChange = { nextBody ->
                                        body = nextBody
                                        editHistory.record(title, nextBody)
                                        historyTick++
                                        viewModel.scheduleNoteContentSave(noteId, title, nextBody)
                                    },
                                    readOnly = false,
                                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                    textStyle = bodyStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 180.dp)
                                        .testTag("editor_body_input"),
                                )
                            }
                        }
                    } else {
                        SelectionContainer {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                Text(
                                    text = title.ifBlank { "无标题" },
                                    style = titleStyle,
                                    color = if (title.isBlank()) {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("viewer_title_text"),
                                )

                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = dividerColor,
                                )

                                if (body.isNotBlank()) {
                                    MarkdownNoteBody(
                                        markdown = body,
                                        onToggleTask = if (!isTrashed) {
                                            { lineIndex ->
                                                val toggled = MarkdownParser.toggleTaskLine(body, lineIndex)
                                                if (toggled != body) {
                                                    body = toggled
                                                    editHistory.record(title, toggled)
                                                    historyTick++
                                                    viewModel.scheduleNoteContentSave(noteId, title, toggled)
                                                    viewModel.flushPendingNoteSave(noteId)
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("viewer_body_text"),
                                    )
                                } else if (sortedTodos.isEmpty() && sortedImages.isEmpty()) {
                                    Text(
                                        text = if (isTrashed) "暂无内容" else "暂无内容，点击右上角「编辑」开始记录",
                                        style = bodyStyle,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                    }
                    if (hasAppBackground) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MemoCardShape,
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
                        ) {
                            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
                                canvasBody()
                            }
                        }
                    } else {
                        canvasBody()
                    }
                }

                // 待办清单区块（存在壁纸时使用柔和磨砂卡片包裹，保持对比度和视觉整体性）
                if (effectiveEditing || sortedTodos.isNotEmpty()) {
                    item(key = "todo_section_card") {
                        val todoContent: @Composable () -> Unit = {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (effectiveEditing) {
                                        TextButton(
                                            onClick = { viewModel.addTodo(noteId) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        ) {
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
                                if (sortedTodos.isNotEmpty()) {
                                    LinearProgressIndicator(
                                        progress = { completedTodoCount.toFloat() / sortedTodos.size },
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                                    )
                                }
                                if (effectiveEditing && sortedTodos.isNotEmpty()) {
                                    val allCompleted = completedTodoCount == sortedTodos.size
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        TextButton(
                                            modifier = Modifier.weight(1f),
                                            onClick = {
                                                viewModel.setAllTodosDone(noteId, !allCompleted) {
                                                    onShowMessage(
                                                        if (allCompleted) "已重置全部待办" else "已全部标记完成",
                                                        null,
                                                        null,
                                                    )
                                                }
                                            },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text(
                                                text = if (allCompleted) "全部重置" else "全部完成",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (completedTodoCount > 0) {
                                            TextButton(
                                                modifier = Modifier.weight(1f),
                                                onClick = {
                                                    viewModel.deleteCompletedTodos(noteId) { removed ->
                                                        if (removed > 0) {
                                                            onShowMessage("已清除 $removed 条已完成待办", null, null)
                                                        }
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                            ) {
                                                Text(
                                                    text = "清除已完成",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                        }
                                    }
                                }
                                sortedTodos.forEachIndexed { index, todo ->
                                    androidx.compose.runtime.key(todo.id) {
                                        TodoRow(
                                            todo = todo,
                                            readOnly = !effectiveEditing,
                                            allowCheckboxToggle = !isTrashed,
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
                                }
                            }
                        }

                        if (hasAppBackground) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MemoCardShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
                            ) {
                                Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                                    todoContent()
                                }
                            }
                        } else {
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HorizontalDivider(
                                    thickness = 0.5.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                                todoContent()
                            }
                        }
                    }
                }

                if (effectiveEditing || noteWithTodos?.tags.orEmpty().isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(4.dp))
                        TagSection(
                            tags = noteWithTodos?.tags.orEmpty(),
                            readOnly = !effectiveEditing,
                            onManage = { showTagDialog = true },
                        )
                    }
                }
                if (effectiveEditing || note.reminderAt != null) {
                    item {
                        ReminderSummary(
                            reminderAt = note.reminderAt,
                            reminderDone = note.reminderDone,
                            readOnly = !effectiveEditing,
                            repeatRule = note.repeatRule,
                            onClick = {
                                onRequestNotificationPermission()
                                showReminderDialog = true
                            },
                        )
                    }
                }
                if (effectiveEditing || sortedImages.isNotEmpty()) {
                    item {
                        ImageSection(
                            images = sortedImages,
                            readOnly = !effectiveEditing,
                            onAddImage = { imagePicker.launch("image/*") },
                            onDeleteImage = { viewModel.deleteImage(it) },
                            onQuickAnalyze = if (!isTrashed) {
                                { showNoteAiSheet = true }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WritingBarChip(
    label: String,
    onClick: () -> Unit,
    emphasized: Boolean = false,
    icon: ImageVector? = null,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (emphasized) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = if (emphasized) MaterialTheme.colorScheme.onPrimaryContainer
                       else MaterialTheme.colorScheme.onSurface,
    ) {
        Row(
            modifier = Modifier.heightIn(min = 48.dp).padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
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
