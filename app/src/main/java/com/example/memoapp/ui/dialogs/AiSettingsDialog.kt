package com.example.memoapp.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.memoapp.ai.AiConnectionTestResult
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.AiSettingsSaveResult
import com.example.memoapp.ai.AiSpeechSpeaker
import com.example.memoapp.ai.SecretKeyState
import com.example.memoapp.ui.components.MemoCompactInputShape
import com.example.memoapp.ui.components.MemoDialogShape
import com.example.memoapp.ui.components.MemoInputShape
import kotlinx.coroutines.Job
import kotlin.math.abs

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiSettingsDialog(
    initialSettings: AiSettings,
    onDismiss: () -> Unit,
    onSave: (AiSettings) -> Unit,
    onTestConnection: ((AiSettings, (AiConnectionTestResult) -> Unit, (Throwable) -> Unit) -> Job)? = null,
    onSaveWithResult: ((AiSettings) -> AiSettingsSaveResult)? = null,
    onRetryReload: (() -> AiSettings)? = null,
) {
    var baseSettings by remember { mutableStateOf(initialSettings) }
    var deepSeekApiKey by remember { mutableStateOf(initialSettings.deepSeekApiKey) }
    var deepSeekBaseUrl by remember { mutableStateOf(initialSettings.deepSeekBaseUrl) }
    var deepSeekModel by remember { mutableStateOf(initialSettings.deepSeekModel) }
    var sttBaseUrl by remember { mutableStateOf(initialSettings.sttBaseUrl) }
    var sttApiKey by remember { mutableStateOf(initialSettings.sttApiKey) }
    var sttModel by remember { mutableStateOf(initialSettings.sttModel) }
    var visionBaseUrl by remember { mutableStateOf(initialSettings.visionBaseUrl) }
    var visionApiKey by remember { mutableStateOf(initialSettings.visionApiKey) }
    var visionModel by remember { mutableStateOf(initialSettings.visionModel) }
    var ttsAutoSpeak by remember { mutableStateOf(initialSettings.ttsAutoSpeak) }
    var ttsSpeechRate by remember { mutableFloatStateOf(initialSettings.ttsSpeechRate) }
    var aiAutoExecuteActions by remember { mutableStateOf(initialSettings.aiAutoExecuteActions) }
    var clearDeepSeekKey by remember { mutableStateOf(false) }
    var clearSttKey by remember { mutableStateOf(false) }
    var clearVisionKey by remember { mutableStateOf(false) }
    var saveErrorMessage by remember { mutableStateOf<String?>(null) }
    var keyNoticeMessage by remember { mutableStateOf<String?>(null) }
    var showDeepSeekKey by remember { mutableStateOf(false) }
    var showSttKey by remember { mutableStateOf(false) }
    var showVisionKey by remember { mutableStateOf(false) }
    var isTestingConnection by remember { mutableStateOf(false) }
    var testJob by remember { mutableStateOf<Job?>(null) }
    var testStatusText by remember { mutableStateOf<String?>(null) }
    var testStatusError by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val speaker = remember(context) { AiSpeechSpeaker(context) }
    val isSpeakingPreview by speaker.isSpeaking.collectAsState()
    val speechPreviewError by speaker.lastError.collectAsState()

    var activeTest by remember { mutableStateOf<Any?>(null) }

    fun resetConnectionTest() {
        activeTest = null
        testJob?.cancel()
        testJob = null
        isTestingConnection = false
        testStatusText = null
        testStatusError = false
    }

    DisposableEffect(Unit) {
        onDispose {
            resetConnectionTest()
        }
    }

    DisposableEffect(speaker) {
        onDispose {
            speaker.shutdown()
        }
    }

    fun dismissDialog() {
        resetConnectionTest()
        speaker.stop()
        onDismiss()
    }

    fun buildCurrentSettings(): AiSettings = AiSettings(
        deepSeekApiKey = deepSeekApiKey,
        deepSeekBaseUrl = deepSeekBaseUrl,
        deepSeekModel = deepSeekModel,
        sttBaseUrl = sttBaseUrl,
        sttApiKey = sttApiKey,
        sttModel = sttModel,
        visionBaseUrl = visionBaseUrl,
        visionApiKey = visionApiKey,
        visionModel = visionModel,
        ttsAutoSpeak = ttsAutoSpeak,
        ttsSpeechRate = ttsSpeechRate,
        aiAutoExecuteActions = aiAutoExecuteActions,
        deepSeekKeyState = baseSettings.deepSeekKeyState,
        sttKeyState = baseSettings.sttKeyState,
        visionKeyState = baseSettings.visionKeyState,
        clearDeepSeekKey = clearDeepSeekKey && deepSeekApiKey.isBlank(),
        clearSttKey = clearSttKey && sttApiKey.isBlank(),
        clearVisionKey = clearVisionKey && visionApiKey.isBlank(),
    )

    fun submitSave(candidate: AiSettings = buildCurrentSettings()) {
        resetConnectionTest()
        speaker.stop()
        if (onSaveWithResult != null) {
            val result = onSaveWithResult(candidate)
            if (result.isSuccess) {
                saveErrorMessage = null
                keyNoticeMessage = null
                onSave(result.savedSettings)
            } else {
                baseSettings = baseSettings.copy(
                    deepSeekKeyState = result.savedSettings.deepSeekKeyState,
                    sttKeyState = result.savedSettings.sttKeyState,
                    visionKeyState = result.savedSettings.visionKeyState,
                )
                saveErrorMessage = result.warningMessage ?: "保存未完成，请稍后重试"
            }
        } else {
            onSave(candidate)
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
    )

    AlertDialog(
        onDismissRequest = ::dismissDialog,
        shape = MemoDialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("白猫 AI · 服务设置") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                saveErrorMessage?.let { errorText ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MemoCompactInputShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = errorText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                            )
                            if (onSaveWithResult != null) {
                                OutlinedButton(onClick = { submitSave() }) {
                                    Text("重试保存", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val current = buildCurrentSettings()
                    val remainingUnreadableLabels = buildList {
                        if (baseSettings.deepSeekKeyState == SecretKeyState.UNREADABLE && deepSeekApiKey.isBlank()) {
                            add("DeepSeek")
                        }
                        if (baseSettings.sttKeyState == SecretKeyState.UNREADABLE && sttApiKey.isBlank()) {
                            add("语音转写")
                        }
                        if (baseSettings.visionKeyState == SecretKeyState.UNREADABLE && visionApiKey.isBlank()) {
                            add("图片识图")
                        }
                    }
                    val hasClearableUnreadableKeys =
                        (baseSettings.deepSeekKeyState == SecretKeyState.UNREADABLE && deepSeekApiKey.isBlank() && !clearDeepSeekKey) ||
                            (baseSettings.sttKeyState == SecretKeyState.UNREADABLE && sttApiKey.isBlank() && !clearSttKey) ||
                            (baseSettings.visionKeyState == SecretKeyState.UNREADABLE && visionApiKey.isBlank() && !clearVisionKey)

                    if (remainingUnreadableLabels.isNotEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MemoCompactInputShape,
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "本地加密密钥暂时不可读（${remainingUnreadableLabels.joinToString("、")}），旧密文已安全保留。保存其他设置不会清除旧密文。",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (onRetryReload != null) {
                                        OutlinedButton(
                                            onClick = {
                                                val reloaded = onRetryReload()
                                                baseSettings = baseSettings.copy(
                                                    deepSeekApiKey = reloaded.deepSeekApiKey,
                                                    sttApiKey = reloaded.sttApiKey,
                                                    visionApiKey = reloaded.visionApiKey,
                                                    deepSeekKeyState = reloaded.deepSeekKeyState,
                                                    sttKeyState = reloaded.sttKeyState,
                                                    visionKeyState = reloaded.visionKeyState,
                                                )
                                                if (deepSeekApiKey.isBlank() && reloaded.deepSeekApiKey.isNotBlank()) {
                                                    deepSeekApiKey = reloaded.deepSeekApiKey
                                                    clearDeepSeekKey = false
                                                    resetConnectionTest()
                                                } else if (reloaded.deepSeekKeyState != SecretKeyState.UNREADABLE) {
                                                    clearDeepSeekKey = false
                                                }
                                                if (sttApiKey.isBlank() && reloaded.sttApiKey.isNotBlank()) {
                                                    sttApiKey = reloaded.sttApiKey
                                                    clearSttKey = false
                                                } else if (reloaded.sttKeyState != SecretKeyState.UNREADABLE) {
                                                    clearSttKey = false
                                                }
                                                if (visionApiKey.isBlank() && reloaded.visionApiKey.isNotBlank()) {
                                                    visionApiKey = reloaded.visionApiKey
                                                    clearVisionKey = false
                                                } else if (reloaded.visionKeyState != SecretKeyState.UNREADABLE) {
                                                    clearVisionKey = false
                                                }
                                                saveErrorMessage = null
                                                keyNoticeMessage = if (reloaded.hasUnreadableSecretKeys) {
                                                    "加密密钥仍暂时不可读，已继续保留原密文，请稍后重试"
                                                } else {
                                                    null
                                                }
                                            },
                                        ) {
                                            Text("重试读取", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                    if (hasClearableUnreadableKeys) {
                                        TextButton(
                                            onClick = {
                                                if (baseSettings.deepSeekKeyState == SecretKeyState.UNREADABLE && deepSeekApiKey.isBlank()) {
                                                    clearDeepSeekKey = true
                                                }
                                                if (baseSettings.sttKeyState == SecretKeyState.UNREADABLE && sttApiKey.isBlank()) {
                                                    clearSttKey = true
                                                }
                                                if (baseSettings.visionKeyState == SecretKeyState.UNREADABLE && visionApiKey.isBlank()) {
                                                    clearVisionKey = true
                                                }
                                                saveErrorMessage = null
                                                keyNoticeMessage = "已标记主动清除不可读的旧密文，点击「保存」生效"
                                            },
                                        ) {
                                            Text(
                                                text = "主动清除旧密文",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = MaterialTheme.colorScheme.onErrorContainer,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    keyNoticeMessage?.let { notice ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MemoCompactInputShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = notice,
                                modifier = Modifier.padding(12.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            Triple(
                                "DeepSeek 对话",
                                current.isDeepSeekConfigured,
                                baseSettings.deepSeekKeyState == SecretKeyState.UNREADABLE && !clearDeepSeekKey && deepSeekApiKey.isBlank(),
                            ),
                            Triple(
                                "STT 语音转写",
                                current.isSttConfigured,
                                baseSettings.sttKeyState == SecretKeyState.UNREADABLE && !clearSttKey && sttApiKey.isBlank(),
                            ),
                            Triple(
                                "Vision 识图",
                                current.isVisionConfigured,
                                baseSettings.visionKeyState == SecretKeyState.UNREADABLE && !clearVisionKey && visionApiKey.isBlank(),
                            ),
                        ).forEach { (service, configured, unreadable) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(service, style = MaterialTheme.typography.bodyMedium)
                            AiBadge(
                                when {
                                    configured -> "已配置"
                                    unreadable -> "旧密文不可读"
                                    else -> "待配置"
                                },
                            )
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    text = "DeepSeek 对话与整理模型",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                OutlinedTextField(
                    value = deepSeekApiKey,
                    onValueChange = {
                        deepSeekApiKey = it
                        if (it.isNotBlank()) clearDeepSeekKey = false
                        saveErrorMessage = null
                        if (!clearDeepSeekKey && !clearSttKey && !clearVisionKey) {
                            keyNoticeMessage = null
                        }
                        resetConnectionTest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("DeepSeek API Key") },
                    placeholder = {
                        Text(
                            if (baseSettings.deepSeekKeyState == SecretKeyState.UNREADABLE && !clearDeepSeekKey) {
                                "原加密密钥暂时不可读（留空保存将保留原密文）"
                            } else {
                                "sk-..."
                            },
                        )
                    },
                    visualTransformation = if (showDeepSeekKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showDeepSeekKey = !showDeepSeekKey }) {
                            Icon(
                                imageVector = if (showDeepSeekKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showDeepSeekKey) "隐藏密钥" else "显示密钥",
                            )
                        }
                    },
                    colors = fieldColors,
                )
                OutlinedTextField(
                    value = deepSeekBaseUrl,
                    onValueChange = {
                        deepSeekBaseUrl = it
                        resetConnectionTest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("DeepSeek Base URL") },
                    placeholder = { Text(AiSettings.DEFAULT_DEEPSEEK_BASE_URL) },
                    colors = fieldColors,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AiSettings.DEEPSEEK_MODELS.forEach { presetModel ->
                        PresetChip(
                            label = presetModel,
                            selected = deepSeekModel.trim() == presetModel,
                            onClick = {
                                deepSeekModel = presetModel
                                resetConnectionTest()
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = deepSeekModel,
                    onValueChange = {
                        deepSeekModel = it
                        resetConnectionTest()
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("模型名称") },
                    colors = fieldColors,
                )

                if (onTestConnection != null) {
                    OutlinedButton(
                        onClick = {
                            resetConnectionTest()
                            val settings = buildCurrentSettings()
                            val request = Any()
                            activeTest = request
                            isTestingConnection = true

                            fun finishTest(text: String, isError: Boolean) {
                                if (activeTest !== request ||
                                    deepSeekApiKey != settings.deepSeekApiKey ||
                                    deepSeekBaseUrl != settings.deepSeekBaseUrl ||
                                    deepSeekModel != settings.deepSeekModel
                                ) return

                                activeTest = null
                                testJob = null
                                isTestingConnection = false
                                testStatusError = isError
                                testStatusText = text
                            }

                            val job = onTestConnection(
                                settings,
                                { result -> finishTest("连接成功（${result.model} · ${result.latencyMs}ms）", false) },
                                { err -> finishTest(err.message ?: "连接失败，请检查密钥与网络", true) },
                            )
                            if (activeTest === request) testJob = job
                        },
                        enabled = deepSeekApiKey.isNotBlank() && !isTestingConnection,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        if (isTestingConnection) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.size(8.dp))
                            Text("正在测试 DeepSeek 连接…")
                        } else {
                            Text("测试 DeepSeek 连接")
                        }
                    }
                    testStatusText?.let { status ->
                        Text(
                            text = status,
                            modifier = Modifier.fillMaxWidth().background(
                                if (testStatusError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                                MemoCompactInputShape,
                            ).padding(12.dp),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (testStatusError) {
                                MaterialTheme.colorScheme.onErrorContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "App 内录音转文字（可选）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "不配置也可直接用豆包 / 搜狗输入法语音键在口述框输入；若希望 App 内直接录音转写，可填入兼容接口密钥（如硅基流动 SenseVoiceSmall）。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AiSettings.STT_PRESETS.forEach { preset ->
                        PresetChip(
                            label = preset.label,
                            selected = sttBaseUrl.trim() == preset.baseUrl && sttModel.trim() == preset.model,
                            onClick = {
                                sttBaseUrl = preset.baseUrl
                                sttModel = preset.model
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = sttApiKey,
                    onValueChange = {
                        sttApiKey = it
                        if (it.isNotBlank()) clearSttKey = false
                        saveErrorMessage = null
                        if (!clearDeepSeekKey && !clearSttKey && !clearVisionKey) {
                            keyNoticeMessage = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("STT API Key（可选）") },
                    placeholder = {
                        Text(
                            if (baseSettings.sttKeyState == SecretKeyState.UNREADABLE && !clearSttKey) {
                                "原加密密钥暂时不可读（留空保存将保留原密文）"
                            } else {
                                "sk-..."
                            },
                        )
                    },
                    visualTransformation = if (showSttKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showSttKey = !showSttKey }) {
                            Icon(
                                imageVector = if (showSttKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showSttKey) "隐藏密钥" else "显示密钥",
                            )
                        }
                    },
                    colors = fieldColors,
                )
                OutlinedTextField(
                    value = sttBaseUrl,
                    onValueChange = { sttBaseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("STT Base URL") },
                    colors = fieldColors,
                )
                OutlinedTextField(
                    value = sttModel,
                    onValueChange = { sttModel = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("STT 模型") },
                    colors = fieldColors,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "图片 AI 识图（可选）",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (deepSeekApiKey.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    visionApiKey = deepSeekApiKey
                                    visionBaseUrl = deepSeekBaseUrl.ifBlank { AiSettings.DEFAULT_VISION_BASE_URL }
                                    clearVisionKey = false
                                    saveErrorMessage = null
                                    if (!clearDeepSeekKey && !clearSttKey) {
                                        keyNoticeMessage = null
                                    }
                                },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                            ) {
                                Text("复用主模型密钥", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                        if (sttApiKey.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    visionApiKey = sttApiKey
                                    visionBaseUrl = sttBaseUrl.ifBlank { AiSettings.DEFAULT_VISION_BASE_URL }
                                    clearVisionKey = false
                                    saveErrorMessage = null
                                    if (!clearDeepSeekKey && !clearSttKey) {
                                        keyNoticeMessage = null
                                    }
                                },
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp),
                            ) {
                                Text("复用语音密钥", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AiSettings.VISION_PRESETS.forEach { preset ->
                        PresetChip(
                            label = preset.label,
                            selected = visionBaseUrl.trim() == preset.baseUrl && visionModel.trim() == preset.model,
                            onClick = {
                                visionBaseUrl = preset.baseUrl
                                visionModel = preset.model
                            },
                        )
                    }
                }
                OutlinedTextField(
                    value = visionApiKey,
                    onValueChange = {
                        visionApiKey = it
                        if (it.isNotBlank()) clearVisionKey = false
                        saveErrorMessage = null
                        if (!clearDeepSeekKey && !clearSttKey && !clearVisionKey) {
                            keyNoticeMessage = null
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("Vision API Key（可选）") },
                    placeholder = {
                        Text(
                            if (baseSettings.visionKeyState == SecretKeyState.UNREADABLE && !clearVisionKey) {
                                "原加密密钥暂时不可读（留空保存将保留原密文）"
                            } else {
                                "sk-..."
                            },
                        )
                    },
                    visualTransformation = if (showVisionKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { showVisionKey = !showVisionKey }) {
                            Icon(
                                imageVector = if (showVisionKey) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                                contentDescription = if (showVisionKey) "隐藏密钥" else "显示密钥",
                            )
                        }
                    },
                    colors = fieldColors,
                )
                OutlinedTextField(
                    value = visionBaseUrl,
                    onValueChange = { visionBaseUrl = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("Vision Base URL") },
                    colors = fieldColors,
                )
                OutlinedTextField(
                    value = visionModel,
                    onValueChange = { visionModel = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = MemoInputShape,
                    label = { Text("Vision 模型") },
                    colors = fieldColors,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    text = "AI 说话（本地语音朗读 · 免 API Key）",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("AI 回复后自动朗读", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "全局 AI 对话完成时自动用系统中文语音播报，随时可点击停止",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = ttsAutoSpeak,
                        onCheckedChange = { ttsAutoSpeak = it },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                        Text("自动执行 AI 常规修改", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "对话给出改动计划时自动生效；含永久删除时仍会强制弹出确认",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = aiAutoExecuteActions,
                        onCheckedChange = { aiAutoExecuteActions = it },
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AiSettings.TTS_SPEED_PRESETS.forEach { (label, rate) ->
                        PresetChip(
                            label = label,
                            selected = abs(ttsSpeechRate - rate) < 0.05f,
                            onClick = { ttsSpeechRate = rate },
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        if (isSpeakingPreview) {
                            speaker.stop()
                        } else {
                            speaker.speak(
                                rawMarkdown = "你好，我是白猫手帐 AI 助手，可以为你管理并朗读全部备忘录。",
                                utteranceId = "settings_tts_preview",
                                speechRate = ttsSpeechRate,
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(
                        imageVector = if (isSpeakingPreview) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.VolumeUp,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.size(6.dp))
                    Text(if (isSpeakingPreview) "停止试听" else "试听系统语音朗读")
                }
                speechPreviewError?.let { sErr ->
                    Text(
                        text = sErr,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Text(
                    text = "密钥仅保存在本机私有目录，不随备份导出。",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submitSave() }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = ::dismissDialog) {
                Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
    )
}

@Composable
private fun PresetChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.clickable(onClick = onClick),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Row(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}
