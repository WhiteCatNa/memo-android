package com.example.memoapp.ui.dialogs

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.AiSpeechSpeaker
import com.example.memoapp.ai.VoiceAudioRecorder
import com.example.memoapp.ai.WorkspaceActionExecutionResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.NoteWithTags
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiWorkspaceSheet(
    aiSettings: AiSettings,
    allNotes: List<NoteWithTags>,
    onOpenSettings: () -> Unit,
    onAskWorkspace: (String, Set<Long>, (String, Boolean) -> Unit, (WorkspaceQaResult) -> Unit, (Throwable) -> Unit) -> Job,
    onGenerateDailyBrief: ((AiMemoDraft) -> Unit, (Throwable) -> Unit) -> Job,
    onSaveDraft: (AiMemoDraft) -> Unit,
    onOpenNote: (Long) -> Unit,
    onDismiss: () -> Unit,
    chatMessages: List<WorkspaceChatMessage> = emptyList(),
    onClearHistory: () -> Unit = {},
    onExecuteActions: (Long, List<WorkspaceAiAction>, (WorkspaceActionExecutionResult) -> Unit, (Throwable) -> Unit) -> Job = { _, _, _, _ -> Job().apply { complete() } },
    onUndoActions: (Long, (Int) -> Unit, (Throwable) -> Unit) -> Job = { _, _, _ -> Job().apply { complete() } },
    onToggleAutoSpeak: () -> Unit = {},
    onToggleAutoExecute: (Boolean) -> Unit = {},
    initialFocusedNoteIds: Set<Long> = emptySet(),
    initialPromptToSend: String? = null,
    onInitialPromptConsumed: () -> Unit = {},
    onTranscribeAudio: ((File, (String) -> Unit, (Throwable) -> Unit) -> Job)? = null,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedTab by rememberSaveable { mutableIntStateOf(0) } // 0 = AI 对话与操作, 1 = 今日简报
    var question by rememberSaveable { mutableStateOf("") }
    var focusedNoteIds by rememberSaveable(initialFocusedNoteIds, stateSaver = AiUiSavers.LongSetSaver) {
        mutableStateOf(initialFocusedNoteIds)
    }
    var showScopePicker by rememberSaveable { mutableStateOf(false) }
    var scopeSearchQuery by rememberSaveable { mutableStateOf("") }
    var selectedIndicesByMsg by rememberSaveable(stateSaver = AiUiSavers.SelectedIndicesMapSaver) {
        mutableStateOf(emptyMap())
    }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var lastFailedQuestion by rememberSaveable { mutableStateOf<String?>(null) }
    var qaResult by rememberSaveable(stateSaver = AiUiSavers.NullableWorkspaceQaResultSaver) {
        mutableStateOf(null)
    }
    var briefDraft by rememberSaveable(stateSaver = AiUiSavers.NullableAiMemoDraftSaver) {
        mutableStateOf(null)
    }

    var isRunning by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var activeRequestToken by remember { mutableStateOf<Any?>(null) }
    var executingMessageId by remember { mutableStateOf<Long?>(null) }
    var pendingAutoExecAfterMsgId by remember { mutableStateOf<Long?>(null) }
    val autoExecutedMsgIds = remember { mutableSetOf<Long>() }
    var streamingAnswer by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }

    val clipboard = LocalClipboardManager.current
    var copiedTag by remember { mutableStateOf<String?>(null) }

    val speaker = remember(context) { AiSpeechSpeaker(context) }
    val isSpeaking by speaker.isSpeaking.collectAsState()
    val speakingId by speaker.speakingId.collectAsState()
    val speechError by speaker.lastError.collectAsState()

    val recorder = remember(context) { VoiceAudioRecorder(context) }
    val questionFocusRequester = remember { FocusRequester() }
    var isRecordingVoice by remember { mutableStateOf(false) }
    var isTranscribingVoice by remember { mutableStateOf(false) }
    var sttJob by remember { mutableStateOf<Job?>(null) }
    var activeSttToken by remember { mutableStateOf<Any?>(null) }
    var voiceHint by remember { mutableStateOf<String?>(null) }

    fun cancelActiveVoiceSession() {
        if (isRecordingVoice) {
            isRecordingVoice = false
            recorder.cancelAndDelete()
        }
        if (isTranscribingVoice || sttJob != null || activeSttToken != null) {
            activeSttToken = null
            sttJob?.cancel()
            sttJob = null
            isTranscribingVoice = false
        }
    }

    LaunchedEffect(copiedTag) {
        if (copiedTag != null) {
            delay(1_500L)
            copiedTag = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeRequestToken = null
            activeSttToken = null
            pendingAutoExecAfterMsgId = null
            activeJob?.cancel()
            // actionJob 由 viewModelScope 托管执行写库、消息状态更新与撤销快照保存，
            // 抽屉关闭或屏幕旋转时不得取消，避免出现数据已落库但状态/撤销快照丢失
            sttJob?.cancel()
            recorder.cancelAndDelete()
            speaker.shutdown()
        }
    }

    fun startVoiceRecord() {
        errorMessage = null
        lastFailedQuestion = null
        voiceHint = null
        if (recorder.start()) {
            isRecordingVoice = true
        } else {
            errorMessage = "无法启动麦克风录音，请检查录音权限"
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startVoiceRecord()
        } else {
            voiceHint = "未授予麦克风权限，可直接点输入框用键盘语音键输入"
            runCatching { questionFocusRequester.requestFocus() }
        }
    }

    val notesById = remember(allNotes) { allNotes.associateBy { it.note.id } }
    val chatListState = rememberLazyListState()

    fun submitQuestion(rawText: String) {
        val submittedQuestion = rawText.trim()
        if (submittedQuestion.isEmpty() || isRunning) return
        cancelActiveVoiceSession()
        errorMessage = null
        lastFailedQuestion = null
        voiceHint = null
        speaker.stop()
        activeJob?.cancel()
        val requestToken = Any()
        activeRequestToken = requestToken
        isRunning = true
        val baselineMsgId = chatMessages.maxOfOrNull { it.id } ?: 0L
        pendingAutoExecAfterMsgId = if (aiSettings.aiAutoExecuteActions) baselineMsgId else null
        streamingAnswer = ""
        isThinking = false
        activeJob = onAskWorkspace(
            submittedQuestion,
            focusedNoteIds,
            { partial, thinking ->
                if (activeRequestToken === requestToken) {
                    streamingAnswer = partial
                    isThinking = thinking
                }
            },
            { result ->
                if (activeRequestToken === requestToken) {
                    activeRequestToken = null
                    activeJob = null
                    isRunning = false
                    isThinking = false
                    lastFailedQuestion = null
                    qaResult = result
                    question = ""
                    if (aiSettings.ttsAutoSpeak) {
                        speaker.speak(
                            rawMarkdown = result.answer,
                            utteranceId = "auto_${System.currentTimeMillis()}",
                            speechRate = aiSettings.ttsSpeechRate,
                        )
                    }
                }
            },
            { err ->
                if (activeRequestToken === requestToken) {
                    activeRequestToken = null
                    activeJob = null
                    isRunning = false
                    isThinking = false
                    pendingAutoExecAfterMsgId = null
                    lastFailedQuestion = submittedQuestion
                    errorMessage = err.message ?: "问答失败，请重试"
                }
            },
        )
    }

    fun triggerDailyBrief() {
        cancelActiveVoiceSession()
        errorMessage = null
        pendingAutoExecAfterMsgId = null
        activeJob?.cancel()
        val requestToken = Any()
        activeRequestToken = requestToken
        isRunning = true
        activeJob = onGenerateDailyBrief(
            { draft ->
                if (activeRequestToken === requestToken) {
                    activeRequestToken = null
                    activeJob = null
                    isRunning = false
                    briefDraft = draft
                }
            },
            { err ->
                if (activeRequestToken === requestToken) {
                    activeRequestToken = null
                    activeJob = null
                    isRunning = false
                    errorMessage = err.message ?: "生成简报失败，请重试"
                }
            },
        )
    }

    val messagesToRender = remember(chatMessages, qaResult) {
        if (chatMessages.isNotEmpty()) {
            chatMessages
        } else {
            qaResult?.let {
                listOf(
                    WorkspaceChatMessage(
                        id = -1L,
                        role = "assistant",
                        content = it.answer,
                        referencedNoteIds = it.referencedNoteIds,
                        actions = it.actions,
                    ),
                )
            }.orEmpty()
        }
    }

    val showStreamingCard = isRunning && (streamingAnswer.isNotBlank() || isThinking)

    LaunchedEffect(initialPromptToSend) {
        val prompt = initialPromptToSend?.trim().orEmpty()
        if (prompt.isNotEmpty()) {
            onInitialPromptConsumed()
            selectedTab = 0
            submitQuestion(prompt)
        }
    }

    LaunchedEffect(selectedTab, messagesToRender.size, streamingAnswer.length, isThinking) {
        if (selectedTab != 0) return@LaunchedEffect
        val totalItems = chatListState.layoutInfo.totalItemsCount
        if (totalItems <= 0) return@LaunchedEffect
        val targetIndex = totalItems - 1
        if (isRunning && streamingAnswer.isNotEmpty()) {
            chatListState.scrollToItem(targetIndex)
        } else {
            chatListState.animateScrollToItem(targetIndex)
        }
    }

    LaunchedEffect(
        chatMessages,
        pendingAutoExecAfterMsgId,
        isRunning,
        executingMessageId,
        aiSettings.aiAutoExecuteActions,
    ) {
        val baselineId = pendingAutoExecAfterMsgId ?: return@LaunchedEffect
        if (isRunning) return@LaunchedEffect
        val latest = chatMessages.lastOrNull() ?: return@LaunchedEffect
        if (latest.role != "assistant" || latest.id <= baselineId) return@LaunchedEffect
        if (executingMessageId != null) return@LaunchedEffect
        pendingAutoExecAfterMsgId = null
        if (aiSettings.aiAutoExecuteActions &&
            latest.actions.isNotEmpty() &&
            !latest.actionsApplied &&
            latest.actions.none { it.type.isDestructive } &&
            autoExecutedMsgIds.add(latest.id)
        ) {
            errorMessage = null
            executingMessageId = latest.id
            onExecuteActions(
                latest.id,
                latest.actions,
                {
                    if (executingMessageId == latest.id) {
                        executingMessageId = null
                    }
                },
                { err ->
                    if (executingMessageId == latest.id) {
                        executingMessageId = null
                    }
                    errorMessage = err.message ?: "自动执行 AI 操作失败"
                },
            )
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
    )

    val quickQuestions = remember {
        listOf(
            "我还有哪些未完成待办？",
            "帮我把本周重点整理成新备忘录",
            "把指定备忘录内容精简并提取待办",
            "梳理所有待提醒日程并置顶重要事项",
        )
    }

    ModalBottomSheet(
        onDismissRequest = {
            speaker.stop()
            activeRequestToken = null
            pendingAutoExecAfterMsgId = null
            activeJob?.cancel()
            activeJob = null
            cancelActiveVoiceSession()
            onDismiss()
        },
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { AiSheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "白猫 AI",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selectedTab == 0 && (chatMessages.isNotEmpty() || qaResult != null)) {
                    TextButton(
                        onClick = {
                            speaker.stop()
                            pendingAutoExecAfterMsgId = null
                            qaResult = null
                            lastFailedQuestion = null
                            errorMessage = null
                            onClearHistory()
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp),
                    ) {
                        Text("清空", maxLines = 1, softWrap = false)
                    }
                }
                IconButton(
                    onClick = {
                        if (aiSettings.ttsAutoSpeak && isSpeaking) {
                            speaker.stop()
                        }
                        onToggleAutoSpeak()
                    },
                ) {
                    Icon(
                        imageVector = if (aiSettings.ttsAutoSpeak) {
                            Icons.AutoMirrored.Outlined.VolumeUp
                        } else {
                            Icons.AutoMirrored.Outlined.VolumeOff
                        },
                        contentDescription = if (aiSettings.ttsAutoSpeak) "关闭自动朗读" else "开启自动朗读",
                        tint = if (aiSettings.ttsAutoSpeak) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                }
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = "AI 设置")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .background(MaterialTheme.colorScheme.surfaceContainerLow, RoundedCornerShape(50))
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                ModePill(
                    label = "AI 对话与操作",
                    selected = selectedTab == 0,
                    onClick = {
                        selectedTab = 0
                        errorMessage = null
                    },
                    modifier = Modifier.weight(1f),
                )
                ModePill(
                    label = "AI 今日简报",
                    selected = selectedTab == 1,
                    onClick = {
                        cancelActiveVoiceSession()
                        selectedTab = 1
                        errorMessage = null
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            if (!aiSettings.isDeepSeekConfigured) {
                DeepSeekMissingBanner(onOpenSettings = onOpenSettings)
            }

            if (selectedTab == 0) {
                WorkspaceScopeSection(
                    aiSettings = aiSettings,
                    allNotes = allNotes,
                    notesById = notesById,
                    focusedNoteIds = focusedNoteIds,
                    showScopePicker = showScopePicker,
                    scopeSearchQuery = scopeSearchQuery,
                    fieldColors = fieldColors,
                    onToggleAutoExecute = onToggleAutoExecute,
                    onToggleScopePicker = { showScopePicker = !showScopePicker },
                    onUpdateFocusedNoteIds = { focusedNoteIds = it },
                    onUpdateScopeSearchQuery = { scopeSearchQuery = it },
                )

                LazyColumn(
                    state = chatListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (messagesToRender.isEmpty()) {
                        item(key = "quick_questions") {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                quickQuestions.forEach { preset ->
                                    Surface(
                                        modifier = Modifier.clickable { question = preset },
                                        shape = RoundedCornerShape(50),
                                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                    ) {
                                        Text(
                                            text = preset,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = messagesToRender,
                        key = { idx, msg -> "${idx}_${msg.role}_${msg.id}" },
                    ) { _, msg ->
                        val utteranceKey = "msg_${msg.id}"
                        val copyKey = "copy_${msg.id}"
                        WorkspaceChatMessageItem(
                            msg = msg,
                            notesById = notesById,
                            selectedActionIndices = selectedIndicesByMsg[msg.id],
                            executingMessageId = executingMessageId,
                            isThisSpeaking = isSpeaking && speakingId == utteranceKey,
                            isCopied = copiedTag == copyKey,
                            onUpdateSelectedIndices = { nextSet ->
                                selectedIndicesByMsg = selectedIndicesByMsg + (msg.id to nextSet)
                            },
                            onExecuteMessageActions = { actionsToRun ->
                                if (executingMessageId == null && actionsToRun.isNotEmpty() && !msg.actionsApplied) {
                                    errorMessage = null
                                    executingMessageId = msg.id
                                    onExecuteActions(
                                        msg.id,
                                        actionsToRun,
                                        {
                                            if (executingMessageId == msg.id) {
                                                executingMessageId = null
                                            }
                                        },
                                        { err ->
                                            if (executingMessageId == msg.id) {
                                                executingMessageId = null
                                            }
                                            errorMessage = err.message ?: "执行 AI 操作失败"
                                        },
                                    )
                                }
                            },
                            onUndoMessageActions = {
                                if (executingMessageId == null && msg.canUndoActions && !msg.actionsUndone) {
                                    errorMessage = null
                                    executingMessageId = msg.id
                                    onUndoActions(
                                        msg.id,
                                        {
                                            if (executingMessageId == msg.id) {
                                                executingMessageId = null
                                            }
                                        },
                                        { err ->
                                            if (executingMessageId == msg.id) {
                                                executingMessageId = null
                                            }
                                            errorMessage = err.message ?: "撤销 AI 操作失败"
                                        },
                                    )
                                }
                            },
                            onOpenNote = { refId ->
                                speaker.stop()
                                onOpenNote(refId)
                            },
                            onToggleSpeak = {
                                if (isSpeaking && speakingId == utteranceKey) {
                                    speaker.stop()
                                } else {
                                    speaker.speak(
                                        rawMarkdown = msg.content,
                                        utteranceId = utteranceKey,
                                        speechRate = aiSettings.ttsSpeechRate,
                                    )
                                }
                            },
                            onCopy = {
                                clipboard.setText(AnnotatedString(msg.content))
                                copiedTag = copyKey
                            },
                            onSaveAsNote = {
                                onSaveDraft(
                                    AiMemoDraft(
                                        title = msg.content.lineSequence().firstOrNull().orEmpty().take(24).ifEmpty { "AI 对话记录" },
                                        body = msg.content,
                                    ),
                                )
                            },
                        )
                    }

                    if (showStreamingCard) {
                        item(key = "streaming_answer") {
                            WorkspaceStreamingCard(
                                streamingAnswer = streamingAnswer,
                                isThinking = isThinking,
                            )
                        }
                    }

                    item(key = "bottom_anchor") {
                        Spacer(Modifier.height(1.dp))
                    }
                }

                speechError?.let { sErr ->
                    Text(
                        text = sErr,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                voiceHint?.let { hint ->
                    Text(
                        text = hint,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                errorMessage?.let { msg ->
                    val retryTarget = lastFailedQuestion?.takeIf { it.isNotBlank() }
                        ?: question.trim().takeIf { it.isNotEmpty() }
                    AiErrorRetryCard(
                        message = msg,
                        onRetry = if (!isRunning && retryTarget != null) {
                            { submitQuestion(retryTarget) }
                        } else {
                            null
                        },
                        onDismiss = {
                            errorMessage = null
                            lastFailedQuestion = null
                        },
                    )
                }

                if (isTranscribingVoice) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "正在语音转写…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = { cancelActiveVoiceSession() },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                        ) {
                            Text("取消转写", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                WorkspaceInputBar(
                    question = question,
                    isRunning = isRunning,
                    isRecordingVoice = isRecordingVoice,
                    isTranscribingVoice = isTranscribingVoice,
                    questionFocusRequester = questionFocusRequester,
                    onQuestionChange = {
                        question = it
                        errorMessage = null
                        voiceHint = null
                    },
                    onVoiceButtonClick = {
                        if (isRecordingVoice) {
                            isRecordingVoice = false
                            val audioFile = recorder.stopAndGetFile()
                            if (audioFile == null) {
                                errorMessage = "录音时长过短，请再试一次"
                            } else if (onTranscribeAudio != null) {
                                isTranscribingVoice = true
                                sttJob?.cancel()
                                val sttToken = Any()
                                activeSttToken = sttToken
                                sttJob = onTranscribeAudio(
                                    audioFile,
                                    { text ->
                                        if (activeSttToken === sttToken) {
                                            activeSttToken = null
                                            isTranscribingVoice = false
                                            sttJob = null
                                            question = if (question.isBlank()) text else "$question $text"
                                        }
                                    },
                                    { err ->
                                        if (activeSttToken === sttToken) {
                                            activeSttToken = null
                                            isTranscribingVoice = false
                                            sttJob = null
                                            lastFailedQuestion = null
                                            errorMessage = err.message ?: "语音转写失败"
                                        }
                                    },
                                )
                            } else {
                                audioFile.delete()
                            }
                        } else if (aiSettings.isSttConfigured && onTranscribeAudio != null) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                startVoiceRecord()
                            } else {
                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        } else {
                            voiceHint = "当前未配置云端 STT，可直接点击输入框使用豆包/搜狗输入法语音键说话"
                            runCatching { questionFocusRequester.requestFocus() }
                        }
                    },
                    onSubmitQuestion = { submitQuestion(question) },
                    onStopGenerating = {
                        activeRequestToken = null
                        pendingAutoExecAfterMsgId = null
                        activeJob?.cancel()
                        activeJob = null
                        isRunning = false
                        isThinking = false
                        if (streamingAnswer.isNotBlank()) {
                            qaResult = WorkspaceQaResult(answer = streamingAnswer.trim())
                        }
                    },
                )
            } else {
                WorkspaceDailyBriefTab(
                    modifier = Modifier.weight(1f, fill = false),
                    allNotesCount = allNotes.size,
                    isRunning = isRunning,
                    errorMessage = errorMessage,
                    briefDraft = briefDraft,
                    onGenerateDailyBrief = { triggerDailyBrief() },
                    onStopGenerating = {
                        activeRequestToken = null
                        pendingAutoExecAfterMsgId = null
                        activeJob?.cancel()
                        activeJob = null
                        isRunning = false
                    },
                    onDismissError = { errorMessage = null },
                    onUpdateDraft = { briefDraft = it },
                    onSaveDraft = onSaveDraft,
                )
            }
        }
    }
}
