package com.example.memoapp.ui.dialogs

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.automirrored.outlined.ShortText
import androidx.compose.material.icons.outlined.Title
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.NoteAiAction
import com.example.memoapp.ai.NoteAiResult
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.ui.components.MarkdownNoteBody
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoInputShape
import com.example.memoapp.ui.components.formatFullTime
import kotlinx.coroutines.Job

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NoteAiAssistantSheet(
    aiSettings: AiSettings,
    title: String,
    body: String,
    existingTodos: List<String>,
    existingTags: List<String>,
    images: List<NoteImageEntity>,
    onOpenSettings: () -> Unit,
    onRunAction: (NoteAiAction, String, (String, Boolean) -> Unit, (NoteAiResult) -> Unit, (Throwable) -> Unit) -> Job,
    onAnalyzeImage: (String, String, (String) -> Unit, (Throwable) -> Unit) -> Job,
    onApplyTitle: (String) -> Unit,
    onReplaceBody: (String) -> Unit,
    onAppendBody: (String) -> Unit,
    onPrependBody: (String) -> Unit,
    onCopyText: (String) -> Unit,
    onAddTodos: (List<String>) -> Unit,
    onAddTags: (List<String>) -> Unit,
    onSetReminder: (Long) -> Unit,
    onOpenFullCommandSheet: (() -> Unit)? = null,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var customPrompt by remember { mutableStateOf("") }
    var isRunning by remember { mutableStateOf(false) }
    var runningLabel by remember { mutableStateOf("") }
    var runningAction by remember { mutableStateOf<NoteAiAction?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var activeRequestToken by remember { mutableStateOf<Any?>(null) }
    var streamingText by remember { mutableStateOf("") }
    var isThinking by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var activeResult by remember { mutableStateOf<NoteAiResult?>(null) }
    var isOcrResult by remember { mutableStateOf(false) }
    var selectedImageIndex by remember(images.size) { mutableIntStateOf(0) }

    var editableTextResult by remember { mutableStateOf("") }
    var editableTitleResult by remember { mutableStateOf("") }
    var selectedTodoIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var activeTagsResult by remember { mutableStateOf<List<String>>(emptyList()) }

    fun clearResultState() {
        activeResult = null
        editableTextResult = ""
        editableTitleResult = ""
        selectedTodoIndices = emptySet()
        activeTagsResult = emptyList()
    }

    fun isFreeTextAction(action: NoteAiAction): Boolean = when (action) {
        NoteAiAction.POLISH,
        NoteAiAction.SUMMARIZE,
        NoteAiAction.EXPAND,
        NoteAiAction.CUSTOM -> true
        NoteAiAction.EXTRACT_TODOS,
        NoteAiAction.SUGGEST_TITLE,
        NoteAiAction.SUGGEST_TAGS,
        NoteAiAction.EXTRACT_REMINDER -> false
    }

    DisposableEffect(Unit) {
        onDispose {
            activeRequestToken = null
            activeJob?.cancel()
        }
    }

    fun executeAction(action: NoteAiAction, prompt: String = "") {
        errorMessage = null
        clearResultState()
        activeJob?.cancel()
        val requestToken = Any()
        activeRequestToken = requestToken
        isRunning = true
        isOcrResult = false
        runningLabel = action.label
        runningAction = action
        streamingText = ""
        isThinking = false
        activeJob = onRunAction(
            action,
            prompt,
            { partial, thinking ->
                if (activeRequestToken === requestToken) {
                    streamingText = partial
                    isThinking = thinking
                }
            },
            { result ->
                if (activeRequestToken === requestToken) {
                    activeRequestToken = null
                    activeJob = null
                    isRunning = false
                    isThinking = false
                    activeResult = result
                    editableTextResult = result.text
                    editableTitleResult = result.suggestedTitle.orEmpty()
                    selectedTodoIndices = result.suggestedTodos.indices.toSet()
                    activeTagsResult = result.suggestedTags
                }
            },
            { err ->
                if (activeRequestToken === requestToken) {
                    activeRequestToken = null
                    activeJob = null
                    isRunning = false
                    isThinking = false
                    errorMessage = err.message ?: "${action.label} 失败，请稍后重试"
                }
            },
        )
    }

    fun executeImageOcr(imageUri: String) {
        if (!aiSettings.isVisionConfigured) {
            onOpenSettings()
            return
        }
        errorMessage = null
        clearResultState()
        activeJob?.cancel()
        val requestToken = Any()
        activeRequestToken = requestToken
        isRunning = true
        isOcrResult = true
        runningLabel = "图片 AI 识图"
        runningAction = NoteAiAction.CUSTOM
        streamingText = ""
        isThinking = false
        activeJob = onAnalyzeImage(
            imageUri,
            "",
            { recognized ->
                if (activeRequestToken === requestToken) {
                    activeRequestToken = null
                    activeJob = null
                    isRunning = false
                    val result = NoteAiResult(action = NoteAiAction.CUSTOM, text = recognized)
                    activeResult = result
                    editableTextResult = recognized
                }
            },
            { err ->
                if (activeRequestToken === requestToken) {
                    activeRequestToken = null
                    activeJob = null
                    isRunning = false
                    errorMessage = err.message ?: "图片识别失败，请检查 Vision 配置"
                }
            },
        )
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
    )

    val builtInActions = remember {
        listOf(
            NoteAiAction.POLISH,
            NoteAiAction.SUMMARIZE,
            NoteAiAction.EXTRACT_TODOS,
            NoteAiAction.SUGGEST_TITLE,
            NoteAiAction.SUGGEST_TAGS,
            NoteAiAction.EXTRACT_REMINDER,
            NoteAiAction.EXPAND,
        )
    }

    ModalBottomSheet(
        onDismissRequest = {
            activeRequestToken = null
            activeJob?.cancel()
            activeJob = null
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
                    text = "白猫 AI · 笔记助手",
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

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (onOpenFullCommandSheet != null) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenFullCommandSheet() },
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                        Text(
                            text = "用自然语言直接修改本条（支持改正文/待办/标签/提醒/复制）",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                        )
                    }
                }
            }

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
                            text = "请先填写 DeepSeek API Key，即可在当前笔记使用全部 AI 功能。",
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

            val currentResult = activeResult
            if (currentResult == null) {
                val hasNoteContent = title.isNotBlank() || body.isNotBlank() || existingTodos.isNotEmpty()
                builtInActions.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { action ->
                            ActionTile(
                                title = action.label,
                                icon = when (action) {
                                    NoteAiAction.EXTRACT_TODOS -> Icons.Outlined.CheckBoxOutlineBlank
                                    NoteAiAction.EXTRACT_REMINDER -> Icons.Outlined.NotificationsNone
                                    NoteAiAction.SUGGEST_TAGS -> Icons.Outlined.Tag
                                    NoteAiAction.SUMMARIZE -> Icons.AutoMirrored.Outlined.ShortText
                                    NoteAiAction.SUGGEST_TITLE -> Icons.Outlined.Title
                                    NoteAiAction.EXPAND -> Icons.AutoMirrored.Outlined.Notes
                                    else -> Icons.Outlined.AutoAwesome
                                },
                                subtitle = action.description,
                                enabled = !isRunning && hasNoteContent,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("note_ai_action_${action.name}"),
                                onClick = { executeAction(action) },
                            )
                        }
                        if (pair.size == 1) {
                            if (images.isNotEmpty()) {
                                val targetUri = images[selectedImageIndex.coerceIn(0, images.lastIndex)].uri
                                ActionTile(
                                    title = "图片 AI 识图",
                                    subtitle = if (aiSettings.isVisionConfigured) {
                                        "提取图文字并整理为正文"
                                    } else {
                                        "点击配置 Vision 密钥"
                                    },
                                    enabled = !isRunning,
                                    icon = Icons.Outlined.Image,
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("note_ai_action_OCR"),
                                    onClick = { executeImageOcr(targetUri) },
                                )
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }

                if (images.size > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "识图目标：",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        images.forEachIndexed { idx, _ ->
                            val selected = idx == selectedImageIndex
                            Surface(
                                modifier = Modifier.clickable { selectedImageIndex = idx },
                                shape = RoundedCornerShape(8.dp),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                },
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                            ) {
                                Text(
                                    text = "图片 ${idx + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = customPrompt,
                        onValueChange = {
                            customPrompt = it
                            errorMessage = null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("note_ai_custom_input"),
                        singleLine = true,
                        shape = MemoInputShape,
                        placeholder = { Text("自定义指令（如：翻译为英文 / 列成提纲）") },
                        colors = fieldColors,
                    )
                    Button(
                        onClick = { executeAction(NoteAiAction.CUSTOM, customPrompt) },
                        enabled = !isRunning && customPrompt.isNotBlank() && hasNoteContent,
                        modifier = Modifier.testTag("note_ai_custom_submit"),
                    ) {
                        Text("执行")
                    }
                }

                if (isRunning) {
                    AiPreviewPanel {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            val status = when {
                                isThinking && streamingText.isEmpty() -> "DeepSeek 深度思考中…"
                                streamingText.isNotEmpty() -> "正在实时生成「$runningLabel」…"
                                else -> "正在执行「$runningLabel」…"
                            }
                            AnimatedContent(status, modifier = Modifier.weight(1f), label = "生成状态") { label ->
                                Text(label, style = MaterialTheme.typography.bodyMedium)
                            }
                            TextButton(
                                onClick = {
                                    activeRequestToken = null
                                    activeJob?.cancel()
                                    activeJob = null
                                    isRunning = false
                                    isThinking = false
                                    val currentAction = runningAction
                                    val partial = streamingText.trim()
                                    streamingText = ""
                                    runningAction = null
                                    clearResultState()
                                    if (partial.isNotEmpty() && currentAction != null && isFreeTextAction(currentAction)) {
                                        activeResult = NoteAiResult(action = currentAction, text = partial)
                                        editableTextResult = partial
                                    }
                                },
                            ) {
                                Icon(Icons.Outlined.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Text("停止")
                            }
                        }
                        if (streamingText.isNotBlank()) {
                            SelectionContainer {
                                MarkdownNoteBody(
                                    markdown = streamingText,
                                    compact = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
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
            } else {
                // 结果预览与应用
                val headerLabel = if (isOcrResult) "图片 AI 识图结果" else "${currentResult.action.label}结果"
                Text(
                    text = headerLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Medium,
                )

                when (currentResult.action) {
                    NoteAiAction.POLISH, NoteAiAction.SUMMARIZE, NoteAiAction.EXPAND, NoteAiAction.CUSTOM -> {
                        OutlinedTextField(
                            value = editableTextResult,
                            label = { Text("编辑结果") },
                            onValueChange = { editableTextResult = it },
                            modifier = Modifier.fillMaxWidth(),
                            minLines = 3,
                            maxLines = 8,
                            shape = MemoInputShape,
                            colors = fieldColors,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                onClick = {
                                    onCopyText(editableTextResult)
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f),
                            ) {
                                Text("复制")
                            }
                            if (currentResult.action == NoteAiAction.SUMMARIZE) {
                                Button(
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    onClick = {
                                        onPrependBody(editableTextResult)
                                        onDismiss()
                                    },
                                    enabled = editableTextResult.isNotBlank(),
                                    modifier = Modifier.weight(1.4f),
                                ) {
                                    Text("插入正文顶部")
                                }
                            } else {
                                OutlinedButton(
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    onClick = {
                                        onAppendBody(editableTextResult)
                                        onDismiss()
                                    },
                                    enabled = editableTextResult.isNotBlank(),
                                    modifier = Modifier.weight(1.1f),
                                ) {
                                    Text("追加正文")
                                }
                                Button(
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    onClick = {
                                        onReplaceBody(editableTextResult)
                                        onDismiss()
                                    },
                                    enabled = editableTextResult.isNotBlank(),
                                    modifier = Modifier.weight(1.1f),
                                ) {
                                    Text("替换正文")
                                }
                            }
                        }
                    }

                    NoteAiAction.SUGGEST_TITLE -> {
                        OutlinedTextField(
                            value = editableTitleResult,
                            onValueChange = { editableTitleResult = it },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = MemoInputShape,
                            label = { Text("建议标题") },
                            colors = fieldColors,
                        )
                        Button(
                            onClick = {
                                onApplyTitle(editableTitleResult)
                                onDismiss()
                            },
                            enabled = editableTitleResult.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("应用此标题")
                        }
                    }

                    NoteAiAction.EXTRACT_TODOS -> {
                        if (currentResult.suggestedTodos.isEmpty()) {
                            Text(
                                text = "未发现新的待办事项（或已有待办清单已完整覆盖）。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            currentResult.suggestedTodos.forEachIndexed { index, todoText ->
                                val checked = index in selectedTodoIndices
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedTodoIndices = if (checked) {
                                                selectedTodoIndices - index
                                            } else {
                                                selectedTodoIndices + index
                                            }
                                        },
                                    shape = MemoCardShape,
                                    color = if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Checkbox(
                                            checked = checked,
                                            onCheckedChange = { isChecked ->
                                                selectedTodoIndices = if (isChecked) {
                                                    selectedTodoIndices + index
                                                } else {
                                                    selectedTodoIndices - index
                                                }
                                            },
                                        )
                                        Text(
                                            text = todoText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                            }
                            val pickedTodos = currentResult.suggestedTodos.filterIndexed { idx, _ ->
                                idx in selectedTodoIndices
                            }
                            Button(
                                onClick = {
                                    onAddTodos(pickedTodos)
                                    onDismiss()
                                },
                                enabled = pickedTodos.isNotEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("note_ai_apply_todos"),
                            ) {
                                Text("添加到待办清单（${pickedTodos.size} 项）")
                            }
                        }
                    }

                    NoteAiAction.SUGGEST_TAGS -> {
                        if (activeTagsResult.isEmpty()) {
                            Text(
                                text = "暂未匹配到更合适的新标签。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                activeTagsResult.forEach { tagName ->
                                    Surface(
                                        shape = RoundedCornerShape(50),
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
                                                    .clickable { activeTagsResult = activeTagsResult - tagName },
                                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                            )
                                        }
                                    }
                                }
                            }
                            Button(
                                onClick = {
                                    onAddTags(activeTagsResult)
                                    onDismiss()
                                },
                                enabled = activeTagsResult.isNotEmpty(),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("note_ai_apply_tags"),
                            ) {
                                Text("应用推荐标签")
                            }
                        }
                    }

                    NoteAiAction.EXTRACT_REMINDER -> {
                        val reminderAt = currentResult.suggestedReminderAt
                        if (reminderAt == null) {
                            Text(
                                text = "未在笔记内容中识别出明确的未来提醒时间。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = MemoCardShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.NotificationsNone,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                    )
                                    Text(
                                        text = "识别到提醒：${formatFullTime(reminderAt)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    onSetReminder(reminderAt)
                                    onDismiss()
                                },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("设为当前笔记提醒")
                            }
                        }
                    }
                }

                TextButton(
                    onClick = {
                        clearResultState()
                        isOcrResult = false
                    },
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                ) {
                    Text("返回选择其他 AI 功能")
                }
            }
        }
    }
}

@Composable
private fun ActionTile(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
) {
    Surface(
        modifier = modifier.clickable(enabled = enabled, onClick = onClick),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(17.dp),
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = if (enabled) 1f else 0.4f),
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.5f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
