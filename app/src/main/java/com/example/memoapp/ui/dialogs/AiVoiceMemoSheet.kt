package com.example.memoapp.ui.dialogs

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.VoiceAudioRecorder
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoInputShape
import com.example.memoapp.ui.components.formatFullTime
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiVoiceMemoSheet(
    aiSettings: AiSettings,
    onOpenSettings: () -> Unit,
    onTranscribeAudio: (File, (String) -> Unit, (Throwable) -> Unit) -> Job,
    onGenerateDraft: (String, (AiMemoDraft) -> Unit, (Throwable) -> Unit) -> Job,
    onConfirmSave: (AiMemoDraft) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val recorder = remember(context) { VoiceAudioRecorder(context) }
    val transcriptFocusRequester = remember { FocusRequester() }

    var transcript by rememberSaveable { mutableStateOf("") }
    var autoOrganizeAfterStt by rememberSaveable { mutableStateOf(true) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var waveform by remember { mutableStateOf(List(24) { 0f }) }
    var isTranscribing by remember { mutableStateOf(false) }
    var isGenerating by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var errorMessage by rememberSaveable { mutableStateOf<String?>(null) }
    var lastFailedOrganizeText by rememberSaveable { mutableStateOf<String?>(null) }
    var previewDraft by rememberSaveable(stateSaver = AiUiSavers.NullableAiMemoDraftSaver) {
        mutableStateOf(null)
    }

    fun triggerOrganize(sourceText: String) {
        if (sourceText.isBlank()) {
            errorMessage = "请先输入或录制需要整理的口述内容"
            lastFailedOrganizeText = null
            return
        }
        errorMessage = null
        lastFailedOrganizeText = null
        activeJob?.cancel()
        isGenerating = true
        activeJob = onGenerateDraft(
            sourceText,
            { draft ->
                activeJob = null
                isGenerating = false
                lastFailedOrganizeText = null
                previewDraft = draft
            },
            { err ->
                activeJob = null
                isGenerating = false
                lastFailedOrganizeText = sourceText
                errorMessage = err.message ?: "DeepSeek 整理失败，请稍后重试"
            },
        )
    }

    LaunchedEffect(aiSettings.isDeepSeekConfigured, aiSettings.isSttConfigured) {
        if (aiSettings.isDeepSeekConfigured && !aiSettings.isSttConfigured && previewDraft == null) {
            delay(180L)
            runCatching { transcriptFocusRequester.requestFocus() }
        }
    }

    fun startInAppRecording() {
        errorMessage = null
        if (recorder.start()) {
            isRecording = true
            recordingSeconds = 0
            waveform = List(24) { 0f }
        } else {
            errorMessage = "无法启动麦克风录音，请检查系统录音权限或改用输入法语音"
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            startInAppRecording()
        } else {
            errorMessage = "未授予麦克风权限，也可直接在下方输入框使用输入法语音按钮"
        }
    }

    LaunchedEffect(isRecording) {
        if (!isRecording) return@LaunchedEffect
        val startTime = System.currentTimeMillis()
        while (isRecording) {
            recordingSeconds = ((System.currentTimeMillis() - startTime) / 1000L).toInt()
            waveform = waveform.drop(1) + recorder.maxAmplitudeNormalized().coerceIn(0f, 1f)
            delay(100L)
        }
    }

    DisposableEffect(recorder) {
        onDispose {
            activeJob?.cancel()
            recorder.cancelAndDelete()
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
    )

    ModalBottomSheet(
        onDismissRequest = {
            activeJob?.cancel()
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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 顶部标题与设置入口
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
                    text = if (previewDraft == null) "白猫 AI · 语音速记" else "确认 AI 整理结果",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                AiBadge(if (aiSettings.isDeepSeekConfigured) "DeepSeek" else "待配置")
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("ai_open_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Settings,
                        contentDescription = "AI 设置",
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            AiBadge(when {
                previewDraft != null -> "整理完成 · 核对预览"
                isGenerating -> "正在整理"
                isTranscribing -> "正在转写"
                isRecording -> "正在录音"
                transcript.isNotBlank() -> "编辑口述 · 准备整理"
                aiSettings.isSttConfigured -> "录音 · 转写 · 整理"
                else -> "口述 · 整理"
            })
            val currentDraft = previewDraft
            if (currentDraft == null) {
                if (!aiSettings.isDeepSeekConfigured) {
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
                                text = "配置 DeepSeek 后，可将口述整理为正文、待办和提醒。",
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

                // 模式一：App 内按住/点击录音并调用转写接口
                if (aiSettings.isSttConfigured) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MemoCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            when {
                                isRecording -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = "录音中 ${(recordingSeconds / 60).toString().padStart(2, '0')}:${(recordingSeconds % 60).toString().padStart(2, '0')}",
                                            style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                        Row(
                                            modifier = Modifier.weight(1f).height(32.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        ) {
                                            waveform.forEach { level ->
                                                Box(
                                                    Modifier.weight(1f).height((3f + 27f * level).dp)
                                                        .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(50)),
                                                )
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        OutlinedButton(
                                            onClick = {
                                                recorder.cancelAndDelete()
                                                isRecording = false
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Text("取消录音")
                                        }
                                        Button(
                                            onClick = {
                                                isRecording = false
                                                val audioFile = recorder.stopAndGetFile()
                                                if (audioFile == null) {
                                                    errorMessage = "录音时间过短或失败，请重试"
                                                } else {
                                                    errorMessage = null
                                                    activeJob?.cancel()
                                                    isTranscribing = true
                                                    activeJob = onTranscribeAudio(
                                                        audioFile,
                                                        { text ->
                                                            activeJob = null
                                                            isTranscribing = false
                                                            val combined = if (transcript.isBlank()) {
                                                                text
                                                            } else {
                                                                "${transcript.trimEnd()}\n$text"
                                                            }
                                                            transcript = combined
                                                            if (autoOrganizeAfterStt && aiSettings.isDeepSeekConfigured) {
                                                                triggerOrganize(combined)
                                                            }
                                                        },
                                                        { err ->
                                                            activeJob = null
                                                            isTranscribing = false
                                                            lastFailedOrganizeText = null
                                                            errorMessage = err.message ?: "语音转文字失败"
                                                        },
                                                    )
                                                }
                                            },
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Stop,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Spacer(Modifier.size(4.dp))
                                            Text("停止并转写")
                                        }
                                    }
                                }
                                isTranscribing -> {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                        Text(
                                            text = "正在上传语音并转写为文字…",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                else -> {
                                    FilledTonalButton(
                                        onClick = {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO,
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (granted) {
                                                startInAppRecording()
                                            } else {
                                                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        },
                                        enabled = !isGenerating,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("ai_record_button"),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Mic,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(Modifier.size(6.dp))
                                        Text("点击开始 App 内录音")
                                    }
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { autoOrganizeAfterStt = !autoOrganizeAfterStt },
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = autoOrganizeAfterStt,
                                            onCheckedChange = { autoOrganizeAfterStt = it },
                                        )
                                        Text(
                                            text = "转写完成后自动用 DeepSeek 整理",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else {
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
                                text = "点入口述框，使用键盘麦克风听写。配置 STT 后也可直接录音。",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = onOpenSettings) {
                                Text("配置录音")
                            }
                        }
                    }
                }

                // 模式二：输入法语音口述或手动润色口述文本
                OutlinedTextField(
                    value = transcript,
                    onValueChange = {
                        transcript = it
                        errorMessage = null
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(transcriptFocusRequester)
                        .testTag("ai_transcript_input"),
                    minLines = 3,
                    maxLines = 6,
                    shape = MemoInputShape,
                    label = { Text("口述草稿") },
                    placeholder = { Text("用输入法口述、输入或粘贴一段话…") },
                    trailingIcon = {
                        if (transcript.isNotEmpty() && !isGenerating) {
                            IconButton(onClick = { transcript = "" }) {
                                Icon(Icons.Outlined.Close, contentDescription = "清空口述内容")
                            }
                        }
                    },
                    colors = fieldColors,
                )

                errorMessage?.let { msg ->
                    val retrySource = lastFailedOrganizeText?.takeIf { it.isNotBlank() }
                    AiErrorRetryCard(
                        message = msg,
                        onRetry = if (retrySource != null && !isGenerating && !isTranscribing && !isRecording) {
                            { triggerOrganize(retrySource) }
                        } else {
                            null
                        },
                        onDismiss = {
                            errorMessage = null
                            lastFailedOrganizeText = null
                        },
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = {
                            if (isGenerating || isTranscribing) {
                                activeJob?.cancel()
                                activeJob = null
                                isGenerating = false
                                isTranscribing = false
                            } else {
                                recorder.cancelAndDelete()
                                onDismiss()
                            }
                        },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text(if (isGenerating || isTranscribing) "停止" else "取消")
                    }
                    Button(
                        onClick = { triggerOrganize(transcript) },
                        enabled = transcript.isNotBlank() && !isGenerating && !isTranscribing && !isRecording,
                        modifier = Modifier
                            .weight(1.6f)
                            .testTag("ai_generate_button"),
                    ) {
                        if (isGenerating) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("整理中…")
                        } else {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text("DeepSeek 智能整理")
                        }
                    }
                }
            } else {
                // Stage 2: 结构化结果预览与微调后一键确认保存
                AiPreviewPanel {
                    OutlinedTextField(
                        value = currentDraft.title,
                        textStyle = MaterialTheme.typography.titleMedium,
                        onValueChange = { previewDraft = currentDraft.copy(title = it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_preview_title"),
                        singleLine = true,
                        shape = MemoInputShape,
                        label = { Text("标题") },
                        colors = fieldColors,
                    )
                    OutlinedTextField(
                        value = currentDraft.body,
                        onValueChange = { previewDraft = currentDraft.copy(body = it) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("ai_preview_body"),
                        minLines = 2,
                        maxLines = 6,
                        shape = MemoInputShape,
                        label = { Text("正文") },
                        colors = fieldColors,
                    )

                    if (currentDraft.todos.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "提取待办 · ${currentDraft.todos.size}",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            currentDraft.todos.forEachIndexed { index, todoText ->
                                Surface(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = MemoCardShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.CheckBoxOutlineBlank,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = todoText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(
                                            onClick = {
                                                previewDraft = currentDraft.copy(
                                                    todos = currentDraft.todos.filterIndexed { i, _ -> i != index },
                                                )
                                            },
                                            modifier = Modifier.size(32.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "移除待办",
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (currentDraft.tagNames.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "建议标签",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                currentDraft.tagNames.forEach { tagName ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.secondaryContainer,
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Text(
                                                text = "# $tagName",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                            Icon(
                                                imageVector = Icons.Outlined.Close,
                                                contentDescription = "移除标签 $tagName",
                                                modifier = Modifier
                                                    .size(16.dp)
                                                    .clickable {
                                                        previewDraft = currentDraft.copy(
                                                            tagNames = currentDraft.tagNames - tagName,
                                                        )
                                                    },
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    currentDraft.reminderAt?.let { reminderMillis ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MemoCardShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.NotificationsNone,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.tertiary,
                                )
                                Text(
                                    text = "提醒时间：${formatFullTime(reminderMillis)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = { previewDraft = currentDraft.copy(reminderAt = null) },
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = "清除提醒",
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                val canSave = currentDraft.title.isNotBlank() ||
                    currentDraft.body.isNotBlank() ||
                    currentDraft.todos.isNotEmpty()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { previewDraft = null },
                        modifier = Modifier.weight(1f),
                    ) {
                        Text("返回修改口述")
                    }
                    Button(
                        onClick = { onConfirmSave(currentDraft) },
                        enabled = canSave,
                        modifier = Modifier
                            .weight(1.4f)
                            .testTag("ai_confirm_save_button"),
                    ) {
                        Text("保存为备忘录")
                    }
                }
            }
        }
    }
}
