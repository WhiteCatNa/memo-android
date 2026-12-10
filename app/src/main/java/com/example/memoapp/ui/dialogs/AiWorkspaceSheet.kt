package com.example.memoapp.ui.dialogs

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import com.example.memoapp.ui.theme.LocalAnimeStyle
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.AiSpeechSpeaker
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.VoiceAudioRecorder
import com.example.memoapp.ai.WorkspaceActionExecutionResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.ui.components.MarkdownNoteBody
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoInputShape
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
    val animeStyle = LocalAnimeStyle.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = AI 对话与操作, 1 = 今日简报
    var question by remember { mutableStateOf("") }
    var focusedNoteIds by remember(initialFocusedNoteIds) { mutableStateOf(initialFocusedNoteIds) }
    var showScopePicker by remember { mutableStateOf(false) }
    var scopeSearchQuery by remember { mutableStateOf("") }
    var isRunning by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var actionJob by remember { mutableStateOf<Job?>(null) }
    var executingMessageId by remember { mutableStateOf<Long?>(null) }
    var selectedIndicesByMsg by remember { mutableStateOf<Map<Long, Set<Int>>>(emptyMap()) }
    var awaitAutoExecOnNextReply by remember { mutableStateOf(false) }
    val autoExecutedMsgIds = remember { mutableSetOf<Long>() }
    var streamingAnswer by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var qaResult by remember { mutableStateOf<WorkspaceQaResult?>(null) }
    var briefDraft by remember { mutableStateOf<AiMemoDraft?>(null) }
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
    var voiceHint by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedTag) {
        if (copiedTag != null) {
            delay(1_500L)
            copiedTag = null
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeJob?.cancel()
            actionJob?.cancel()
            sttJob?.cancel()
            recorder.cancelAndDelete()
            speaker.shutdown()
        }
    }

    fun startVoiceRecord() {
        errorMessage = null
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
    val chatScrollState = rememberScrollState()

    fun submitQuestion(rawText: String) {
        val submittedQuestion = rawText.trim()
        if (submittedQuestion.isEmpty() || isRunning) return
        errorMessage = null
        voiceHint = null
        speaker.stop()
        activeJob?.cancel()
        isRunning = true
        awaitAutoExecOnNextReply = aiSettings.aiAutoExecuteActions
        streamingAnswer = ""
        isThinking = false
        activeJob = onAskWorkspace(
            submittedQuestion,
            focusedNoteIds,
            { partial, thinking ->
                streamingAnswer = partial
                isThinking = thinking
            },
            { result ->
                activeJob = null
                isRunning = false
                isThinking = false
                qaResult = result
                question = ""
                if (aiSettings.ttsAutoSpeak) {
                    speaker.speak(
                        rawMarkdown = result.answer,
                        utteranceId = "auto_${System.currentTimeMillis()}",
                        speechRate = aiSettings.ttsSpeechRate,
                    )
                }
            },
            { err ->
                activeJob = null
                isRunning = false
                isThinking = false
                errorMessage = err.message ?: "问答失败，请重试"
            },
        )
    }

    LaunchedEffect(initialPromptToSend) {
        val prompt = initialPromptToSend?.trim().orEmpty()
        if (prompt.isNotEmpty()) {
            onInitialPromptConsumed()
            selectedTab = 0
            submitQuestion(prompt)
        }
    }

    LaunchedEffect(chatMessages.size, streamingAnswer.length) {
        if (selectedTab == 0) {
            chatScrollState.animateScrollTo(chatScrollState.maxValue)
        }
    }

    LaunchedEffect(chatMessages.size, awaitAutoExecOnNextReply, aiSettings.aiAutoExecuteActions) {
        if (!awaitAutoExecOnNextReply) return@LaunchedEffect
        val latest = chatMessages.lastOrNull() ?: return@LaunchedEffect
        if (latest.role != "assistant" || latest.id <= 0L) return@LaunchedEffect
        awaitAutoExecOnNextReply = false
        if (aiSettings.aiAutoExecuteActions &&
            latest.actions.isNotEmpty() &&
            !latest.actionsApplied &&
            latest.actions.none { it.type.isDestructive } &&
            autoExecutedMsgIds.add(latest.id)
        ) {
            errorMessage = null
            executingMessageId = latest.id
            actionJob?.cancel()
            actionJob = onExecuteActions(
                latest.id,
                latest.actions,
                {
                    executingMessageId = null
                    actionJob = null
                },
                { err ->
                    executingMessageId = null
                    actionJob = null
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
            activeJob?.cancel()
            actionJob?.cancel()
            sttJob?.cancel()
            recorder.cancelAndDelete()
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
                    text = "素笺 AI",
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
                            qaResult = null
                            onClearHistory()
                        },
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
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
                modifier = Modifier.fillMaxWidth().selectableGroup()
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AiBadge(if (aiSettings.isDeepSeekConfigured) "DeepSeek" else "待配置")
                    Surface(
                        modifier = Modifier.clickable { onToggleAutoExecute(!aiSettings.aiAutoExecuteActions) },
                        shape = RoundedCornerShape(50),
                        color = if (aiSettings.aiAutoExecuteActions) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        },
                    ) {
                        Text(
                            text = if (aiSettings.aiAutoExecuteActions) "自动执行" else "确认执行",
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            color = if (aiSettings.aiAutoExecuteActions) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    Surface(
                        modifier = Modifier.clickable { showScopePicker = !showScopePicker },
                        shape = RoundedCornerShape(50),
                        color = if (focusedNoteIds.isNotEmpty() || showScopePicker) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                        ),
                    ) {
                        Text(
                            text = if (focusedNoteIds.isEmpty()) {
                                "全部笔记 (${allNotes.size}) · 指定"
                            } else {
                                "已锁定 ${focusedNoteIds.size} 篇 · ${if (showScopePicker) "收起" else "调整"}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                            softWrap = false,
                            color = if (focusedNoteIds.isNotEmpty()) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        )
                    }
                    if (focusedNoteIds.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.clickable { focusedNoteIds = emptySet() },
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Text(
                                text = "清空锁定",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                softWrap = false,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }

                if (focusedNoteIds.isNotEmpty() || showScopePicker) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (focusedNoteIds.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    focusedNoteIds.forEach { targetId ->
                                        val targetNote = notesById[targetId]
                                        val targetTitle = targetNote?.note?.title?.ifBlank { "无标题 #$targetId" } ?: "备忘录 #$targetId"
                                        Surface(
                                            modifier = Modifier.clickable { focusedNoteIds = focusedNoteIds - targetId },
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                        ) {
                                            Text(
                                                text = "$targetTitle ×",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                            )
                                        }
                                    }
                                }
                            }
                            if (showScopePicker) {
                                OutlinedTextField(
                                    value = scopeSearchQuery,
                                    onValueChange = { scopeSearchQuery = it },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true,
                                    shape = MemoInputShape,
                                    placeholder = { Text("按标题、正文或标签过滤备忘录…", style = MaterialTheme.typography.bodySmall) },
                                    colors = fieldColors,
                                )
                                val scopeQ = scopeSearchQuery.trim().lowercase()
                                val filteredScopeNotes = remember(allNotes, scopeQ, focusedNoteIds) {
                                    allNotes.filter { item ->
                                        scopeQ.isEmpty() ||
                                            item.note.title.contains(scopeQ, ignoreCase = true) ||
                                            item.note.body.contains(scopeQ, ignoreCase = true) ||
                                            item.tags.any { it.name.contains(scopeQ, ignoreCase = true) }
                                    }.take(16)
                                }
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(max = 120.dp)
                                        .verticalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    filteredScopeNotes.forEach { item ->
                                        val selected = item.note.id in focusedNoteIds
                                        val statusSuffix = when {
                                            item.note.isTrashed -> " [回收站]"
                                            item.note.isArchived -> " [归档]"
                                            else -> ""
                                        }
                                        val chipText = item.note.title.ifBlank { "无标题 #${item.note.id}" }.take(16) + statusSuffix
                                        Surface(
                                            modifier = Modifier.clickable {
                                                focusedNoteIds = if (selected) {
                                                    focusedNoteIds - item.note.id
                                                } else {
                                                    focusedNoteIds + item.note.id
                                                }
                                            },
                                            shape = RoundedCornerShape(50),
                                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                                            border = BorderStroke(
                                                1.dp,
                                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                            ),
                                        ) {
                                            Text(
                                                text = chipText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .heightIn(min = 96.dp)
                        .verticalScroll(chatScrollState),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (chatMessages.isEmpty() && qaResult == null) {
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

                // 多轮对话历史（当 ViewModel 维护 chatMessages 时完整呈现每轮问答与可确认操作计划）
                val messagesToRender = if (chatMessages.isNotEmpty()) {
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

                messagesToRender.forEach { msg ->
                    if (msg.role == "user") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp, 4.dp, 14.dp, 14.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.fillMaxWidth(0.86f),
                            ) {
                                Text(
                                    text = msg.content,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                )
                            }
                        }
                    } else {
                        val utteranceKey = "msg_${msg.id}"
                        val isThisSpeaking = isSpeaking && speakingId == utteranceKey
                        val copyKey = "copy_${msg.id}"
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MemoCardShape,
                            color = if (animeStyle.enabled) {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                1.dp,
                                if (animeStyle.enabled) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                },
                            ),
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                SelectionContainer {
                                    MarkdownNoteBody(
                                        markdown = msg.content,
                                        compact = false,
                                    )
                                }

                                if (msg.actions.isNotEmpty() || msg.actionsApplied) {
                                    val selectedSet = selectedIndicesByMsg[msg.id] ?: msg.actions.indices.toSet()
                                    val selectedActions = msg.actions.filterIndexed { idx, _ -> idx in selectedSet }
                                    val hasDestructiveChecked = selectedActions.any { it.type.isDestructive }
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        border = BorderStroke(
                                            1.dp,
                                            if (animeStyle.enabled) {
                                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                                            } else {
                                                MaterialTheme.colorScheme.outlineVariant
                                            },
                                        ),
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(12.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = when {
                                                    msg.actionsUndone -> "已撤销本轮操作"
                                                    msg.actionsApplied -> if (msg.actions.isNotEmpty()) "已执行操作（${msg.actions.size} 项）" else "已执行操作"
                                                    else -> "待确认操作计划（已选 ${selectedActions.size}/${msg.actions.size} 项）"
                                                },
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Medium,
                                                color = when {
                                                    msg.actionsUndone -> MaterialTheme.colorScheme.onSurfaceVariant
                                                    msg.actionsApplied -> MaterialTheme.colorScheme.primary
                                                    else -> MaterialTheme.colorScheme.onSurface
                                                },
                                            )
                                            msg.actions.forEachIndexed { idx, act ->
                                                val isChecked = idx in selectedSet
                                                val targetTitle = act.noteId?.let { tid ->
                                                    notesById[tid]?.note?.title?.ifBlank { "无标题 #$tid" }
                                                }
                                                val detailHint = when (act.type) {
                                                    WorkspaceAiActionType.REPLACE_TEXT -> if (act.replaceText.isEmpty()) {
                                                        "删除「${act.findText.take(24)}」"
                                                    } else {
                                                        "替换「${act.findText.take(16)}」→「${act.replaceText.take(16)}」"
                                                    }
                                                    WorkspaceAiActionType.UPDATE_TODO -> if (act.newTodoText.isNotBlank()) {
                                                        "待办「${act.todoText.take(14)}」→「${act.newTodoText.take(14)}」"
                                                    } else null
                                                    WorkspaceAiActionType.UPDATE_NOTE -> buildList {
                                                        if (act.clearTitle) add("清空标题")
                                                        if (act.clearBody) add("清空正文")
                                                    }.joinToString("、").ifEmpty { null }
                                                    else -> null
                                                }
                                                Row(
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable(enabled = !msg.actionsApplied && executingMessageId != msg.id) {
                                                            val next = if (isChecked) selectedSet - idx else selectedSet + idx
                                                            selectedIndicesByMsg = selectedIndicesByMsg + (msg.id to next)
                                                        },
                                                ) {
                                                    if (!msg.actionsApplied) {
                                                        Checkbox(
                                                            checked = isChecked,
                                                            onCheckedChange = { checked ->
                                                                val next = if (checked) selectedSet + idx else selectedSet - idx
                                                                selectedIndicesByMsg = selectedIndicesByMsg + (msg.id to next)
                                                            },
                                                            enabled = executingMessageId != msg.id,
                                                        )
                                                    }
                                                    AiBadge(
                                                        label = act.type.label,
                                                        destructive = act.type.isDestructive || act.type == WorkspaceAiActionType.MOVE_TO_TRASH,
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = act.summary.ifBlank { act.type.label },
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                        val subLine = listOfNotNull(
                                                            targetTitle?.let { "目标：《$it》" },
                                                            detailHint,
                                                        ).joinToString(" · ")
                                                        if (subLine.isNotEmpty()) {
                                                            Text(
                                                                text = subLine,
                                                                style = MaterialTheme.typography.labelSmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (!msg.actionsApplied && hasDestructiveChecked) {
                                                Text(
                                                    text = "注意：含永久删除操作，执行后本地笔记与图片将无法恢复。",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            }
                                            if (msg.actionsApplied) {
                                                msg.executionSummary?.let { summary ->
                                                    Text(
                                                        text = summary,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = if (msg.actionsUndone) {
                                                            MaterialTheme.colorScheme.onSurfaceVariant
                                                        } else {
                                                            MaterialTheme.colorScheme.primary
                                                        },
                                                    )
                                                }
                                                if (msg.canUndoActions && !msg.actionsUndone) {
                                                    OutlinedButton(
                                                        onClick = {
                                                            errorMessage = null
                                                            executingMessageId = msg.id
                                                            actionJob?.cancel()
                                                            actionJob = onUndoActions(
                                                                msg.id,
                                                                {
                                                                    executingMessageId = null
                                                                    actionJob = null
                                                                },
                                                                { err ->
                                                                    executingMessageId = null
                                                                    actionJob = null
                                                                    errorMessage = err.message ?: "撤销 AI 操作失败"
                                                                },
                                                            )
                                                        },
                                                        enabled = executingMessageId != msg.id,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .testTag("workspace_ai_undo_actions_button"),
                                                    ) {
                                                        if (executingMessageId == msg.id) {
                                                            CircularProgressIndicator(
                                                                modifier = Modifier.size(16.dp),
                                                                strokeWidth = 2.dp,
                                                            )
                                                            Spacer(Modifier.size(6.dp))
                                                            Text("正在撤销改动…")
                                                        } else {
                                                            Text("撤销本轮改动")
                                                        }
                                                    }
                                                }
                                            } else {
                                                Button(
                                                    onClick = {
                                                        errorMessage = null
                                                        executingMessageId = msg.id
                                                        actionJob?.cancel()
                                                        actionJob = onExecuteActions(
                                                            msg.id,
                                                            selectedActions,
                                                            {
                                                                executingMessageId = null
                                                                actionJob = null
                                                            },
                                                            { err ->
                                                                executingMessageId = null
                                                                actionJob = null
                                                                errorMessage = err.message ?: "执行 AI 操作失败"
                                                            },
                                                        )
                                                    },
                                                    enabled = executingMessageId != msg.id && selectedActions.isNotEmpty(),
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .testTag("workspace_ai_execute_actions_button"),
                                                ) {
                                                    if (executingMessageId == msg.id) {
                                                        CircularProgressIndicator(
                                                            modifier = Modifier.size(16.dp),
                                                            strokeWidth = 2.dp,
                                                            color = MaterialTheme.colorScheme.onPrimary,
                                                        )
                                                        Spacer(Modifier.size(6.dp))
                                                        Text("正在执行操作…")
                                                    } else if (selectedActions.size == msg.actions.size) {
                                                        Text("确认执行全部操作")
                                                    } else {
                                                        Text("执行已选操作（${selectedActions.size}/${msg.actions.size}）")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                val validRefs = msg.referencedNoteIds.filter { it in notesById }
                                if (validRefs.isNotEmpty()) {
                                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = "引用备忘录 · 点击查看",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        validRefs.forEach { refId ->
                                            val noteTitle = notesById[refId]?.note?.title?.ifBlank { "无标题备忘录" }
                                                ?: "备忘录 #$refId"
                                            Surface(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        speaker.stop()
                                                        onOpenNote(refId)
                                                    },
                                                shape = RoundedCornerShape(50),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = "打开：$noteTitle",
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                                )
                                            }
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            if (isThisSpeaking) {
                                                speaker.stop()
                                            } else {
                                                speaker.speak(
                                                    rawMarkdown = msg.content,
                                                    utteranceId = utteranceKey,
                                                    speechRate = aiSettings.ttsSpeechRate,
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Icon(
                                            imageVector = if (isThisSpeaking) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.VolumeUp,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.size(4.dp))
                                        Text(if (isThisSpeaking) "停止" else "朗读")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            clipboard.setText(AnnotatedString(msg.content))
                                            copiedTag = copyKey
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text(if (copiedTag == copyKey) "已复制" else "复制")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            onSaveDraft(
                                                AiMemoDraft(
                                                    title = msg.content.lineSequence().firstOrNull().orEmpty().take(24).ifEmpty { "AI 对话记录" },
                                                    body = msg.content,
                                                ),
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                    ) {
                                        Text("存为笔记")
                                    }
                                }
                            }
                        }
                    }
                }

                if (isRunning && streamingAnswer.isNotBlank()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MemoCardShape,
                        color = if (animeStyle.enabled) {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerLow
                        },
                        border = BorderStroke(
                            1.dp,
                            if (animeStyle.enabled) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                            },
                        ),
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            AiBadge("实时流式生成中")
                            SelectionContainer {
                                MarkdownNoteBody(
                                    markdown = "$streamingAnswer ▍",
                                    compact = false,
                                )
                            }
                        }
                    }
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
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = {
                            if (isRecordingVoice) {
                                isRecordingVoice = false
                                val audioFile = recorder.stopAndGetFile()
                                if (audioFile == null) {
                                    errorMessage = "录音时长过短，请再试一次"
                                } else if (onTranscribeAudio != null) {
                                    isTranscribingVoice = true
                                    sttJob?.cancel()
                                    sttJob = onTranscribeAudio(
                                        audioFile,
                                        { text ->
                                            isTranscribingVoice = false
                                            sttJob = null
                                            question = if (question.isBlank()) text else "$question $text"
                                        },
                                        { err ->
                                            isTranscribingVoice = false
                                            sttJob = null
                                            errorMessage = err.message ?: "语音转写失败"
                                        },
                                    )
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
                        enabled = !isTranscribingVoice && !isRunning,
                    ) {
                        Icon(
                            imageVector = if (isRecordingVoice) Icons.Outlined.Stop else Icons.Outlined.Mic,
                            contentDescription = if (isRecordingVoice) "停止录音" else "语音输入",
                            tint = if (isRecordingVoice) {
                                MaterialTheme.colorScheme.error
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                        )
                    }
                    Surface(
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (animeStyle.enabled) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 40.dp)
                                .padding(horizontal = 14.dp, vertical = 9.dp),
                            contentAlignment = Alignment.CenterStart,
                        ) {
                            if (question.isEmpty()) {
                                Text(
                                    text = if (isTranscribingVoice) "正在语音转写…" else "输入指令，操作所有笔记…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            BasicTextField(
                                value = question,
                                onValueChange = {
                                    question = it
                                    errorMessage = null
                                    voiceHint = null
                                },
                                minLines = 1,
                                maxLines = 3,
                                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                                textStyle = MaterialTheme.typography.bodyMedium.copy(
                                    color = MaterialTheme.colorScheme.onSurface,
                                ),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(
                                    onSend = {
                                        if (!isRunning && question.isNotBlank()) {
                                            submitQuestion(question)
                                        }
                                    },
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 22.dp)
                                    .focusRequester(questionFocusRequester)
                                    .testTag("workspace_ai_question_input"),
                            )
                        }
                    }
                    if (isRunning) {
                        IconButton(
                            onClick = {
                                activeJob?.cancel()
                                activeJob = null
                                isRunning = false
                                isThinking = false
                                if (streamingAnswer.isNotBlank()) {
                                    qaResult = WorkspaceQaResult(answer = streamingAnswer.trim())
                                }
                            },
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Stop,
                                contentDescription = "停止生成",
                                tint = MaterialTheme.colorScheme.error,
                            )
                        }
                    } else {
                        FilledIconButton(
                            onClick = { submitQuestion(question) },
                            enabled = question.isNotBlank(),
                            modifier = Modifier
                                .size(40.dp)
                                .testTag("workspace_ai_ask_button"),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                                disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                disabledContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.Send,
                                contentDescription = "发送给 DeepSeek",
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "DeepSeek 会通览你全部在册备忘录、待办进度与即将到来的提醒，提炼今日行动简报。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Button(
                            onClick = {
                                errorMessage = null
                                activeJob?.cancel()
                                isRunning = true
                                activeJob = onGenerateDailyBrief(
                                    { draft ->
                                        activeJob = null
                                        isRunning = false
                                        briefDraft = draft
                                    },
                                    { err ->
                                        activeJob = null
                                        isRunning = false
                                        errorMessage = err.message ?: "生成简报失败，请重试"
                                    },
                                )
                            },
                            enabled = !isRunning && allNotes.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("workspace_ai_brief_button"),
                        ) {
                            if (isRunning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                )
                                Spacer(Modifier.size(6.dp))
                                Text("正在梳理今日简报…")
                            } else {
                                Text("生成今日行动简报")
                            }
                        }
                        if (isRunning) {
                            OutlinedButton(
                                onClick = {
                                    activeJob?.cancel()
                                    activeJob = null
                                    isRunning = false
                                },
                            ) {
                                Text("停止")
                            }
                        }
                    }

                    errorMessage?.let { msg ->
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }

                    briefDraft?.let { draft ->
                        DraftPreviewCard(
                            draft = draft,
                            onUpdateDraft = { briefDraft = it },
                            confirmLabel = "保存简报为备忘录",
                            onConfirm = { onSaveDraft(draft) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiBatchSheet(
    aiSettings: AiSettings,
    selectedNotes: List<NoteWithTags>,
    onOpenSettings: () -> Unit,
    onSummarizeBatch: ((AiMemoDraft) -> Unit, (Throwable) -> Unit) -> Job,
    onSuggestTagsBatch: ((List<BatchTagSuggestion>) -> Unit, (Throwable) -> Unit) -> Job,
    onSaveSummaryDraft: (AiMemoDraft) -> Unit,
    onApplyBatchTags: (List<BatchTagSuggestion>) -> Unit,
    onDismiss: () -> Unit,
) {
    val animeStyle = LocalAnimeStyle.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var isRunning by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var runningText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var summaryDraft by remember { mutableStateOf<AiMemoDraft?>(null) }
    var tagSuggestions by remember { mutableStateOf<List<BatchTagSuggestion>?>(null) }

    val selectedById = remember(selectedNotes) { selectedNotes.associateBy { it.note.id } }

    DisposableEffect(Unit) {
        onDispose {
            activeJob?.cancel()
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { AiSheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = "批量整理 · ${selectedNotes.size} 篇",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                AiBadge(if (aiSettings.isDeepSeekConfigured) "DeepSeek" else "待配置")
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = "AI 设置")
                }
            }

            if (!aiSettings.isDeepSeekConfigured) {
                DeepSeekMissingBanner(onOpenSettings = onOpenSettings)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = {
                        errorMessage = null
                        tagSuggestions = null
                        activeJob?.cancel()
                        isRunning = true
                        runningText = "正在汇总所选备忘录…"
                        activeJob = onSummarizeBatch(
                            { draft ->
                                activeJob = null
                                isRunning = false
                                summaryDraft = draft
                            },
                            { err ->
                                activeJob = null
                                isRunning = false
                                errorMessage = err.message ?: "批量汇总失败"
                            },
                        )
                    },
                    enabled = !isRunning && selectedNotes.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("AI 汇总成新笔记")
                }
                OutlinedButton(
                    onClick = {
                        errorMessage = null
                        summaryDraft = null
                        activeJob?.cancel()
                        isRunning = true
                        runningText = "正在批量分析推荐标签…"
                        activeJob = onSuggestTagsBatch(
                            { suggestions ->
                                activeJob = null
                                isRunning = false
                                tagSuggestions = suggestions
                            },
                            { err ->
                                activeJob = null
                                isRunning = false
                                errorMessage = err.message ?: "批量推荐标签失败"
                            },
                        )
                    },
                    enabled = !isRunning && selectedNotes.isNotEmpty(),
                    modifier = Modifier.weight(1f),
                ) {
                    Text("AI 批量打标签")
                }
            }

            if (isRunning) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    Text(
                        text = runningText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            activeJob?.cancel()
                            activeJob = null
                            isRunning = false
                        },
                    ) {
                        Text("停止")
                    }
                }
            }

            errorMessage?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            summaryDraft?.let { draft ->
                DraftPreviewCard(
                    draft = draft,
                    onUpdateDraft = { summaryDraft = it },
                    confirmLabel = "保存汇总备忘录",
                    onConfirm = { onSaveSummaryDraft(draft) },
                )
            }

            tagSuggestions?.let { list ->
                if (list.isEmpty()) {
                    Text(
                        text = "未生成需要补充的标签建议。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    list.forEach { suggestion ->
                        val noteTitle = selectedById[suggestion.noteId]?.note?.title?.ifBlank { "无标题备忘录" }
                            ?: "备忘录 #${suggestion.noteId}"
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MemoCardShape,
                            color = if (animeStyle.enabled) {
                                MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                1.dp,
                                if (animeStyle.enabled) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
                                },
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tag,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = noteTitle,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = suggestion.tagNames.joinToString("   ") { "#$it" },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                    Button(
                        onClick = { onApplyBatchTags(list) },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text("应用全部推荐标签（${list.size} 篇）")
                    }
                }
            }
        }
    }
}

@Composable
private fun DeepSeekMissingBanner(
    onOpenSettings: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "请先配置 DeepSeek API Key 后使用。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onOpenSettings) {
                Text("去配置")
            }
        }
    }
}

@Composable
private fun ModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.selectable(selected = selected, role = Role.Tab, onClick = onClick),
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
    ) {
        Row(
            modifier = Modifier.padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DraftPreviewCard(
    draft: AiMemoDraft,
    onUpdateDraft: (AiMemoDraft) -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
) {
    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    AiPreviewPanel {
        OutlinedTextField(
            value = draft.title,
            onValueChange = { onUpdateDraft(draft.copy(title = it)) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = MemoInputShape,
            label = { Text("标题") },
            colors = fieldColors,
        )
        OutlinedTextField(
            value = draft.body,
            onValueChange = { onUpdateDraft(draft.copy(body = it)) },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 8,
            shape = MemoInputShape,
            label = { Text("正文") },
            colors = fieldColors,
        )
        if (draft.todos.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "待办事项 · ${draft.todos.size}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                draft.todos.forEachIndexed { idx, todo ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CheckBoxOutlineBlank,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = todo,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = {
                                onUpdateDraft(
                                    draft.copy(todos = draft.todos.filterIndexed { i, _ -> i != idx }),
                                )
                            },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "移除待办", modifier = Modifier.size(14.dp))
                        }
                    }
                }
            }
        }
        if (draft.tagNames.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                draft.tagNames.forEach { tag ->
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = "# $tag",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }

    Button(
        onClick = onConfirm,
        enabled = draft.title.isNotBlank() || draft.body.isNotBlank() || draft.todos.isNotEmpty(),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(confirmLabel)
    }
}

@Composable
internal fun AiSheetHandle() {
    val animeStyle = LocalAnimeStyle.current
    if (animeStyle.enabled) {
        Box(
            modifier = Modifier
                .padding(top = 10.dp, bottom = 6.dp)
                .size(width = 48.dp, height = 4.dp)
                .background(
                    brush = Brush.horizontalGradient(
                        listOf(animeStyle.gradientStart, animeStyle.gradientEnd),
                    ),
                    shape = RoundedCornerShape(50),
                ),
        )
    } else {
        Surface(
            modifier = Modifier.padding(top = 10.dp, bottom = 4.dp).size(width = 36.dp, height = 4.dp),
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.outlineVariant,
        ) {}
    }
}

@Composable
internal fun AiBadge(
    label: String,
    destructive: Boolean = false,
) {
    val animeStyle = LocalAnimeStyle.current
    Surface(
        shape = RoundedCornerShape(50),
        color = when {
            destructive -> MaterialTheme.colorScheme.errorContainer
            animeStyle.enabled -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
            else -> MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (!destructive && animeStyle.enabled) {
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
        } else {
            null
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = when {
                destructive -> MaterialTheme.colorScheme.onErrorContainer
                animeStyle.enabled -> MaterialTheme.colorScheme.onPrimaryContainer
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
        )
    }
}

@Composable
internal fun AiPreviewPanel(content: @Composable () -> Unit) {
    val animeStyle = LocalAnimeStyle.current
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoCardShape,
        color = if (animeStyle.enabled) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = if (animeStyle.enabled) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
        } else {
            null
        },
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}
