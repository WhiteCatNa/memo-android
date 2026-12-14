package com.example.memoapp.ui.screen

import android.content.Context
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.memoapp.ai.AiSpeechSpeaker
import com.example.memoapp.data.MarkdownInsertHelper
import com.example.memoapp.data.MarkdownParser
import com.example.memoapp.data.NoteMarkdownFormatter
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.NoteEditHistory
import com.example.memoapp.ui.components.ImageSection
import com.example.memoapp.ui.components.MemoDialogShape
import com.example.memoapp.ui.components.NoteReadingOutlineSheet
import com.example.memoapp.ui.components.NoteShareCardRenderer
import com.example.memoapp.ui.components.ReminderSummary
import com.example.memoapp.ui.components.TagSection
import com.example.memoapp.ui.components.rememberShareCardPalette
import com.example.memoapp.ui.dialogs.AiSettingsDialog
import com.example.memoapp.ui.dialogs.AiWorkspaceSheet
import com.example.memoapp.ui.dialogs.NoteAiAssistantSheet
import com.example.memoapp.ui.dialogs.ReminderDialog
import com.example.memoapp.ui.dialogs.TagManagerDialog
import com.example.memoapp.ui.theme.LocalHasAppBackground
import kotlinx.coroutines.launch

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
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    val noteWithTodos by viewModel.observeNote(noteId).collectAsState(initial = null)
    val allTags by viewModel.tags.collectAsState()
    val allNotesForAi by viewModel.allNotesForAi.collectAsState()
    val workspaceChatMessages by viewModel.workspaceChatMessages.collectAsState()
    val aiSettings by viewModel.aiSettings.collectAsState()
    val hasAppBackground = LocalHasAppBackground.current
    val shareCardPalette = rememberShareCardPalette()

    val note = noteWithTodos?.note
    val isTrashed = note?.isTrashed == true
    var isEditing by rememberSaveable(noteId) { mutableStateOf(isNewNote) }
    val effectiveEditing = isEditing && !isTrashed
    var title by rememberSaveable(noteId) { mutableStateOf("") }
    var body by rememberSaveable(noteId) { mutableStateOf("") }
    var loadedNoteId by rememberSaveable(noteId) { mutableLongStateOf(0L) }
    var lastObservedDbTitle by rememberSaveable(noteId) { mutableStateOf("") }
    var lastObservedDbBody by rememberSaveable(noteId) { mutableStateOf("") }
    var hasDraftMutations by rememberSaveable(noteId) { mutableStateOf(false) }
    var isExiting by remember(noteId) { mutableStateOf(false) }
    val inFlightLocalSignatures = remember(noteId) { ArrayDeque<NoteContentSignature>() }
    val editHistory = remember(noteId) {
        NoteEditHistory().apply { reset(title, body) }
    }
    var historyTick by remember(noteId) { mutableIntStateOf(0) }

    var showPermanentDeleteDialog by remember { mutableStateOf(false) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var showTagDialog by remember { mutableStateOf(false) }
    var showNoteAiSheet by remember { mutableStateOf(false) }
    var showNoteCommandSheet by remember { mutableStateOf(false) }
    var pendingEditorDraftSaveError by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }
    var showAiSettingsDialog by remember { mutableStateOf(false) }
    var showReadingOutlineSheet by remember { mutableStateOf(false) }
    var isSharingCard by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val headingYInBody = remember(noteId) { mutableStateMapOf<Int, Float>() }
    var bodyTopInCanvasPx by remember(noteId) { mutableFloatStateOf(0f) }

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

    fun enqueueLocalSignature(nextTitle: String, nextBody: String) {
        val signature = NoteContentSignature.of(nextTitle, nextBody)
        if (inFlightLocalSignatures.lastOrNull() != signature) {
            if (inFlightLocalSignatures.size >= MAX_IN_FLIGHT_LOCAL_SIGNATURES) {
                inFlightLocalSignatures.removeFirst()
            }
            inFlightLocalSignatures.addLast(signature)
        }
    }

    fun applyLocalContentMutation(
        nextTitle: String,
        nextBody: String,
        recordInHistory: Boolean = true,
        flushImmediately: Boolean = false,
    ) {
        title = nextTitle
        body = nextBody
        if (recordInHistory) {
            editHistory.record(nextTitle, nextBody)
        }
        historyTick++
        enqueueLocalSignature(nextTitle, nextBody)
        viewModel.scheduleNoteContentSave(noteId, nextTitle, nextBody)
        if (flushImmediately) {
            viewModel.flushPendingNoteSave(noteId)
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
            hasDraftMutations = true
            viewModel.importAndAddImage(
                noteId = noteId,
                sourceUri = uri.toString(),
                onError = { onShowMessage("添加图片失败，请重试", null, null) },
            )
        }
    }

    LaunchedEffect(note?.id, note?.title, note?.body) {
        val currentNote = note ?: return@LaunchedEffect
        if (loadedNoteId != currentNote.id) {
            title = currentNote.title
            body = currentNote.body
            loadedNoteId = currentNote.id
            lastObservedDbTitle = currentNote.title
            lastObservedDbBody = currentNote.body
            inFlightLocalSignatures.clear()
            editHistory.reset(currentNote.title, currentNote.body)
            historyTick++
            return@LaunchedEffect
        }
        val dbChanged = currentNote.title != lastObservedDbTitle || currentNote.body != lastObservedDbBody
        if (!dbChanged) return@LaunchedEffect

        lastObservedDbTitle = currentNote.title
        lastObservedDbBody = currentNote.body

        if (currentNote.title == title && currentNote.body == body) {
            inFlightLocalSignatures.clear()
            return@LaunchedEffect
        }

        val dbSignature = NoteContentSignature.of(currentNote.title, currentNote.body)
        val matchedIndex = inFlightLocalSignatures.indexOf(dbSignature)
        if (matchedIndex >= 0) {
            repeat(matchedIndex + 1) { inFlightLocalSignatures.removeFirst() }
            return@LaunchedEffect
        }

        // 仅在确认是外部（如全局 AI 工作台改动/撤销或外部写库）变更时同步，不覆盖本地未回显的编辑
        inFlightLocalSignatures.clear()
        title = currentNote.title
        body = currentNote.body
        editHistory.record(currentNote.title, currentNote.body)
        historyTick++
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
        if (isExiting) return
        isExiting = true
        viewModel.finishEditingNote(
            noteId = noteId,
            cleanupBlankDraft = isNewNote && !hasDraftMutations,
            onFinished = onBack,
        )
    }

    fun switchToNote(targetId: Long) {
        if (targetId == noteId || isExiting) return
        isExiting = true
        viewModel.finishEditingNote(
            noteId = noteId,
            cleanupBlankDraft = isNewNote && !hasDraftMutations,
            onFinished = { onOpenNote(targetId) },
        )
    }

    fun handleShareMarkdown() {
        val currentNote = note ?: return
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

    fun handleShareLongCard() {
        val currentNote = note ?: return
        if (isSharingCard) return
        isSharingCard = true
        coroutineScope.launch {
            try {
                val uri = NoteShareCardRenderer.renderAndShareCard(
                    context = context,
                    noteId = currentNote.id,
                    title = title,
                    body = body,
                    updatedAt = currentNote.updatedAt,
                    tags = noteWithTodos?.tags.orEmpty(),
                    todos = noteWithTodos?.todos.orEmpty(),
                    palette = shareCardPalette,
                )
                val launched = NoteShareCardRenderer.launchShareImageIntent(
                    context = context,
                    imageUri = uri,
                    subject = title.ifBlank { "无标题备忘录" },
                    showToastOnFailure = false,
                )
                if (!launched) {
                    onShowMessage("未找到可分享图片的应用", null, null)
                }
            } catch (_: Exception) {
                onShowMessage("生成手帐长图失败，请重试", null, null)
            } finally {
                isSharingCard = false
            }
        }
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
                        if (!isExiting) {
                            isExiting = true
                            viewModel.deleteNote(noteId) {
                                onShowMessage("已永久删除", null, null)
                                onBack()
                            }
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
                hasDraftMutations = true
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
                if (it.isNotEmpty()) hasDraftMutations = true
                viewModel.replaceTagsForNote(noteId, it)
            },
            onCreateTag = viewModel::createTag,
            onUpdateTag = viewModel::updateTag,
            onDeleteTag = viewModel::deleteTag,
        )
    }

    if (showNoteAiSheet && note != null && !isTrashed) {
        fun commitAiTitle(nextTitle: String) {
            applyLocalContentMutation(nextTitle, body, flushImmediately = true)
        }

        fun commitAiBody(nextBody: String) {
            applyLocalContentMutation(title, nextBody, flushImmediately = true)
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
                if (todosToAdd.isNotEmpty()) hasDraftMutations = true
                viewModel.appendTodosToNote(noteId, todosToAdd) { added ->
                    onShowMessage(
                        if (added > 0) "已添加 $added 条待办" else "待办已存在，未重复添加",
                        null,
                        null,
                    )
                }
            },
            onAddTags = { tagsToAdd ->
                if (tagsToAdd.isNotEmpty()) hasDraftMutations = true
                viewModel.addTagNamesToNote(noteId, tagsToAdd) { added ->
                    onShowMessage(
                        if (added > 0) "已应用 $added 个标签" else "标签已在当前笔记中",
                        null,
                        null,
                    )
                }
            },
            onSetReminder = { reminderAt ->
                hasDraftMutations = true
                onRequestNotificationPermission()
                viewModel.setReminder(noteId, reminderAt)
                onShowMessage("已设置 AI 识别的提醒", null, null)
            },
            onOpenFullCommandSheet = {
                showNoteAiSheet = false
                viewModel.flushPendingNoteSave(noteId) {
                    inFlightLocalSignatures.clear()
                    showNoteCommandSheet = true
                }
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
                if (draft.reminderAt != null) {
                    onRequestNotificationPermission()
                }
                fun retryReminderOnly(createdId: Long) {
                    viewModel.retryDraftPostCommitSideEffects(
                        noteId = createdId,
                        retryReminder = true,
                    ) { retryRes ->
                        if (retryRes.isFullySucceeded) {
                            onShowMessage("已重新设置提醒", null, null)
                        } else {
                            onShowMessage(retryRes.formatPartialSuccessMessage(), "重试提醒") {
                                retryReminderOnly(createdId)
                            }
                        }
                    }
                }
                fun saveEditorWorkspaceDraft() {
                    viewModel.saveAiMemoDraft(
                        draft = draft,
                        onCreated = { createdId ->
                            showNoteCommandSheet = false
                            onShowMessage("已保存 AI 生成的备忘录", null, null)
                            switchToNote(createdId)
                        },
                        onPartialSuccess = { partial ->
                            showNoteCommandSheet = false
                            onShowMessage(partial.formatPartialSuccessMessage(), "重试提醒") {
                                retryReminderOnly(partial.noteId)
                            }
                            switchToNote(partial.noteId)
                        },
                        onError = { err ->
                            val msg = err.message?.takeIf { it.isNotBlank() }?.let { "保存未完成：$it\n草稿已保留，可直接重试。" }
                                ?: "保存未完成，草稿已保留，可直接重试。"
                            pendingEditorDraftSaveError = msg to { saveEditorWorkspaceDraft() }
                        },
                    )
                }
                saveEditorWorkspaceDraft()
            },
            onOpenNote = { targetId ->
                showNoteCommandSheet = false
                if (targetId != noteId) {
                    switchToNote(targetId)
                }
            },
            onDismiss = { showNoteCommandSheet = false },
            chatMessages = workspaceChatMessages,
            onClearHistory = viewModel::clearWorkspaceChatHistory,
            onExecuteActions = { msgId, actions, onDone, onErr ->
                inFlightLocalSignatures.clear()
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
                inFlightLocalSignatures.clear()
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

    pendingEditorDraftSaveError?.let { (errorText, retryAction) ->
        AlertDialog(
            onDismissRequest = { pendingEditorDraftSaveError = null },
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("保存未完成") },
            text = {
                Text(
                    text = errorText,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingEditorDraftSaveError = null
                        retryAction()
                    },
                ) {
                    Text("重试保存")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingEditorDraftSaveError = null }) {
                    Text("返回检查", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (showAiSettingsDialog) {
        AiSettingsDialog(
            initialSettings = aiSettings,
            onDismiss = { showAiSettingsDialog = false },
            onSave = {
                showAiSettingsDialog = false
                onShowMessage("已保存 AI 设置", null, null)
            },
            onSaveWithResult = { updated -> viewModel.updateAiSettings(updated) },
            onRetryReload = { viewModel.reloadAiSettings() },
            onTestConnection = { candidate, onSuccess, onError ->
                viewModel.testDeepSeekConnection(candidate, onSuccess, onError)
            },
        )
    }

    val sortedImages = remember(noteWithTodos?.images) {
        noteWithTodos?.images.orEmpty().sortedBy { it.position }
    }
    val sortedTodos = remember(noteWithTodos?.todos) {
        noteWithTodos?.todos.orEmpty().sortedWith(compareBy({ it.position }, { it.id }))
    }
    val completedTodoCount = remember(sortedTodos) { sortedTodos.count { it.isDone } }
    val readingStats = remember(title, body) {
        MarkdownParser.computeReadingStats(body, title)
    }
    val outlineHeadings = remember(body) {
        MarkdownParser.extractMarkdownHeadings(body)
    }
    val lazyItemKeys = remember(
        isTrashed,
        effectiveEditing,
        sortedTodos.isNotEmpty(),
        noteWithTodos?.tags.orEmpty().isNotEmpty(),
        note?.reminderAt,
        sortedImages.isNotEmpty(),
    ) {
        buildList {
            if (isTrashed) add("trashed_banner")
            add("reading_metrics_strip")
            add(BODY_MARKDOWN_ITEM_KEY)
            if (effectiveEditing || sortedTodos.isNotEmpty()) add("todo_section_card")
            if (effectiveEditing || noteWithTodos?.tags.orEmpty().isNotEmpty()) add("tag_section")
            if (effectiveEditing || note?.reminderAt != null) add("reminder_section")
            if (effectiveEditing || sortedImages.isNotEmpty()) add("image_section")
        }
    }

    LaunchedEffect(outlineHeadings) {
        headingYInBody.keys
            .filter { it >= outlineHeadings.size }
            .forEach { headingYInBody.remove(it) }
    }

    if (showReadingOutlineSheet && !effectiveEditing && outlineHeadings.size >= 2) {
        NoteReadingOutlineSheet(
            headings = outlineHeadings,
            onSelectHeading = { headingIndex, _ ->
                coroutineScope.launch {
                    var canvasInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                        it.key == BODY_MARKDOWN_ITEM_KEY
                    }
                    if (canvasInfo == null) {
                        val targetIndex = lazyItemKeys.indexOf(BODY_MARKDOWN_ITEM_KEY)
                        if (targetIndex >= 0) {
                            listState.animateScrollToItem(targetIndex)
                            withFrameNanos { }
                            canvasInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull {
                                it.key == BODY_MARKDOWN_ITEM_KEY
                            }
                        }
                    }
                    val headingY = headingYInBody[headingIndex]
                    if (canvasInfo != null && headingY != null) {
                        val surfaceTopPaddingPx = with(density) { if (hasAppBackground) 18.dp.toPx() else 0f }
                        val topTargetPaddingPx = with(density) { 12.dp.toPx() }
                        val delta = canvasInfo.offset + surfaceTopPaddingPx + bodyTopInCanvasPx + headingY - topTargetPaddingPx
                        listState.animateScrollBy(delta)
                    }
                }
            },
            onDismiss = { showReadingOutlineSheet = false },
        )
    }

    val canUndo = remember(historyTick) { editHistory.canUndo }
    val canRedo = remember(historyTick) { editHistory.canRedo }

    Scaffold(
        topBar = {
            NoteEditorTopBar(
                isTrashed = isTrashed,
                effectiveEditing = effectiveEditing,
                hasNote = note != null,
                isPinned = note?.isPinned == true,
                isArchived = note?.isArchived == true,
                canUndo = canUndo,
                canRedo = canRedo,
                isSpeakingNote = isSpeakingNote,
                isSharingCard = isSharingCard,
                onNavigateBack = ::navigateBack,
                onUndo = {
                    editHistory.undo()?.let { snapshot ->
                        applyLocalContentMutation(
                            nextTitle = snapshot.title,
                            nextBody = snapshot.body,
                            recordInHistory = false,
                        )
                    }
                },
                onRedo = {
                    editHistory.redo()?.let { snapshot ->
                        applyLocalContentMutation(
                            nextTitle = snapshot.title,
                            nextBody = snapshot.body,
                            recordInHistory = false,
                        )
                    }
                },
                onOpenAiAssistant = { showNoteAiSheet = true },
                onEnterEditMode = { isEditing = true },
                onExitEditMode = ::exitEditMode,
                onToggleSpeak = {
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
                onShareMarkdown = ::handleShareMarkdown,
                onShareLongCard = ::handleShareLongCard,
                onOpenReminder = {
                    onRequestNotificationPermission()
                    showReminderDialog = true
                },
                onRestoreNote = {
                    viewModel.restoreNote(noteId) {
                        onShowMessage("已恢复备忘录", null, null)
                    }
                },
                onRequestPermanentDelete = { showPermanentDeleteDialog = true },
                onTogglePinned = {
                    note?.let { currentNote ->
                        val nextPinned = !currentNote.isPinned
                        viewModel.setPinned(currentNote.id, nextPinned)
                        onShowMessage(if (nextPinned) "已置顶" else "已取消置顶", null, null)
                    }
                },
                onCopyMarkdown = {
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
                onDuplicateNote = {
                    note?.let { currentNote ->
                        if (!isExiting) {
                            viewModel.flushPendingNoteSave(noteId) {
                                viewModel.duplicateNote(currentNote.id) { duplicatedId ->
                                    onShowMessage("已创建副本", null, null)
                                    onOpenNote(duplicatedId)
                                }
                            }
                        }
                    }
                },
                onToggleArchived = {
                    note?.let { currentNote ->
                        val nextArchived = !currentNote.isArchived
                        if (nextArchived) {
                            if (isExiting) return@let
                            isExiting = true
                            viewModel.flushPendingNoteSave(noteId) {
                                viewModel.setArchived(
                                    noteId = currentNote.id,
                                    archived = true,
                                    onArchived = {
                                        onShowMessage("已移入归档", "撤销") {
                                            viewModel.setArchived(currentNote.id, archived = false)
                                        }
                                        onBack()
                                    },
                                )
                            }
                        } else {
                            viewModel.flushPendingNoteSave(noteId) {
                                viewModel.setArchived(noteId = currentNote.id, archived = false)
                                onShowMessage("已取消归档", null, null)
                            }
                        }
                    }
                },
                onMoveToTrash = {
                    if (!isExiting) {
                        isExiting = true
                        viewModel.flushPendingNoteSave(noteId) {
                            viewModel.moveNoteToTrash(noteId) {
                                onShowMessage("已移入最近删除", "撤销") {
                                    viewModel.restoreNote(noteId)
                                }
                                onBack()
                            }
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (note != null && effectiveEditing) {
                NoteEditorWritingBar(
                    onOpenAiAssistant = { showNoteAiSheet = true },
                    onInsertSnippet = { snippet ->
                        val updatedBody = MarkdownInsertHelper.insert(body, snippet)
                        applyLocalContentMutation(title, updatedBody)
                    },
                    onAddTodo = {
                        hasDraftMutations = true
                        viewModel.addTodo(noteId)
                    },
                    onPickImage = { imagePicker.launch("image/*") },
                )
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
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                lazyItemKeys.forEach { itemKey ->
                    item(key = itemKey) {
                        when (itemKey) {
                            "trashed_banner" -> TrashedNoteBanner(
                                onRestore = {
                                    viewModel.restoreNote(noteId) {
                                        onShowMessage("已恢复备忘录", null, null)
                                    }
                                },
                                onPermanentDelete = { showPermanentDeleteDialog = true },
                            )

                            "reading_metrics_strip" -> NoteReadingMetricsSection(
                                effectiveEditing = effectiveEditing,
                                readingStats = readingStats,
                                completedTodos = completedTodoCount + readingStats.completedTaskCount,
                                totalTodos = sortedTodos.size + readingStats.taskCount,
                                updatedAt = note.updatedAt,
                                isPinned = note.isPinned,
                                isArchived = note.isArchived,
                                isTrashed = isTrashed,
                                outlineHeadingCount = outlineHeadings.size,
                                onOpenOutline = { showReadingOutlineSheet = true },
                            )

                            BODY_MARKDOWN_ITEM_KEY -> NoteCanvasSection(
                                title = title,
                                body = body,
                                effectiveEditing = effectiveEditing,
                                isTrashed = isTrashed,
                                hasTodosOrImages = sortedTodos.isNotEmpty() || sortedImages.isNotEmpty(),
                                onTitleChange = { nextTitle ->
                                    applyLocalContentMutation(nextTitle, body)
                                },
                                onBodyChange = { nextBody ->
                                    applyLocalContentMutation(title, nextBody)
                                },
                                onToggleTaskLine = { lineIndex ->
                                    val toggled = MarkdownParser.toggleTaskLine(body, lineIndex)
                                    if (toggled != body) {
                                        applyLocalContentMutation(title, toggled, flushImmediately = true)
                                    }
                                },
                                onBodyTopInCanvasChanged = { bodyTopInCanvasPx = it },
                                onHeadingPositioned = { headingIndex, yInBodyPx ->
                                    headingYInBody[headingIndex] = yInBodyPx
                                },
                            )

                            "todo_section_card" -> NoteTodoSection(
                                sortedTodos = sortedTodos,
                                completedTodoCount = completedTodoCount,
                                effectiveEditing = effectiveEditing,
                                isTrashed = isTrashed,
                                onAddTodo = {
                                    hasDraftMutations = true
                                    viewModel.addTodo(noteId)
                                },
                                onToggleAllDone = { allCompleted ->
                                    viewModel.setAllTodosDone(noteId, !allCompleted) {
                                        onShowMessage(
                                            if (allCompleted) "已重置全部待办" else "已全部标记完成",
                                            null,
                                            null,
                                        )
                                    }
                                },
                                onClearCompleted = {
                                    viewModel.deleteCompletedTodos(noteId) { removed ->
                                        if (removed > 0) {
                                            onShowMessage("已清除 $removed 条已完成待办", null, null)
                                        }
                                    }
                                },
                                onUpdateTodoText = { todo, text -> viewModel.updateTodo(todo, text = text) },
                                onUpdateTodoDone = { todo, done -> viewModel.updateTodo(todo, isDone = done) },
                                onDeleteTodo = { todo -> viewModel.deleteTodo(todo) },
                                onMoveTodo = { todoId, moveUp -> viewModel.moveTodo(noteId, todoId, moveUp) },
                            )

                            "tag_section" -> {
                                Spacer(Modifier.height(4.dp))
                                TagSection(
                                    tags = noteWithTodos?.tags.orEmpty(),
                                    readOnly = !effectiveEditing,
                                    onManage = { showTagDialog = true },
                                )
                            }

                            "reminder_section" -> ReminderSummary(
                                reminderAt = note.reminderAt,
                                reminderDone = note.reminderDone,
                                readOnly = !effectiveEditing,
                                repeatRule = note.repeatRule,
                                onClick = {
                                    onRequestNotificationPermission()
                                    showReminderDialog = true
                                },
                            )

                            "image_section" -> ImageSection(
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
}

private const val BODY_MARKDOWN_ITEM_KEY = "note_body_markdown"
private const val MAX_IN_FLIGHT_LOCAL_SIGNATURES = 64

private data class NoteContentSignature(
    val titleLength: Int,
    val titleHash: Long,
    val bodyLength: Int,
    val bodyHash: Long,
) {
    companion object {
        fun of(title: String, body: String): NoteContentSignature = NoteContentSignature(
            titleLength = title.length,
            titleHash = fnv1a64(title),
            bodyLength = body.length,
            bodyHash = fnv1a64(body),
        )

        private fun fnv1a64(value: String): Long {
            var hash = -3750763034362895579L
            for (i in 0 until value.length) {
                hash = (hash xor value[i].code.toLong()) * 1099511628211L
            }
            return hash
        }
    }
}

private fun shareNoteMarkdown(context: Context, subject: String, content: String): Boolean {
    val sendIntent = Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, subject)
        putExtra(Intent.EXTRA_TEXT, content)
    }
    return runCatching {
        context.startActivity(Intent.createChooser(sendIntent, "分享备忘录"))
        true
    }.getOrDefault(false)
}
