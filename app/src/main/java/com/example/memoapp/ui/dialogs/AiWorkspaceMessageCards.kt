package com.example.memoapp.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.ui.components.MarkdownNoteBody
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoInputShape
import com.example.memoapp.ui.theme.LocalAnimeStyle

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkspaceScopeSection(
    aiSettings: AiSettings,
    allNotes: List<NoteWithTags>,
    notesById: Map<Long, NoteWithTags>,
    focusedNoteIds: Set<Long>,
    showScopePicker: Boolean,
    scopeSearchQuery: String,
    fieldColors: TextFieldColors,
    onToggleAutoExecute: (Boolean) -> Unit,
    onToggleScopePicker: () -> Unit,
    onUpdateFocusedNoteIds: (Set<Long>) -> Unit,
    onUpdateScopeSearchQuery: (String) -> Unit,
) {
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
                style = MaterialTheme.typography.labelMedium,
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
            modifier = Modifier.clickable(onClick = onToggleScopePicker),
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
                style = MaterialTheme.typography.labelMedium,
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
                modifier = Modifier.clickable { onUpdateFocusedNoteIds(emptySet()) },
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Text(
                    text = "清空锁定",
                    style = MaterialTheme.typography.labelMedium,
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
                                modifier = Modifier.clickable { onUpdateFocusedNoteIds(focusedNoteIds - targetId) },
                                shape = RoundedCornerShape(50),
                                color = MaterialTheme.colorScheme.primaryContainer,
                            ) {
                                Text(
                                    text = "$targetTitle ×",
                                    style = MaterialTheme.typography.labelMedium,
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
                        onValueChange = onUpdateScopeSearchQuery,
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
                                    onUpdateFocusedNoteIds(
                                        if (selected) focusedNoteIds - item.note.id else focusedNoteIds + item.note.id,
                                    )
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
                                    style = MaterialTheme.typography.labelMedium,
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
}

@Composable
internal fun WorkspaceChatMessageItem(
    msg: WorkspaceChatMessage,
    notesById: Map<Long, NoteWithTags>,
    selectedActionIndices: Set<Int>?,
    executingMessageId: Long?,
    isThisSpeaking: Boolean,
    isCopied: Boolean,
    onUpdateSelectedIndices: (Set<Int>) -> Unit,
    onExecuteMessageActions: (List<WorkspaceAiAction>) -> Unit,
    onUndoMessageActions: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onToggleSpeak: () -> Unit,
    onCopy: () -> Unit,
    onSaveAsNote: () -> Unit,
) {
    val animeStyle = LocalAnimeStyle.current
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
        return
    }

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
                WorkspaceActionPlanCard(
                    msg = msg,
                    notesById = notesById,
                    selectedActionIndices = selectedActionIndices,
                    executingMessageId = executingMessageId,
                    onUpdateSelectedIndices = onUpdateSelectedIndices,
                    onExecuteMessageActions = onExecuteMessageActions,
                    onUndoMessageActions = onUndoMessageActions,
                )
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
                                .clickable { onOpenNote(refId) },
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
                    onClick = onToggleSpeak,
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
                    onClick = onCopy,
                    modifier = Modifier.weight(1f),
                ) {
                    Text(if (isCopied) "已复制" else "复制")
                }
                OutlinedButton(
                    onClick = onSaveAsNote,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("存为笔记")
                }
            }
        }
    }
}

@Composable
private fun WorkspaceActionPlanCard(
    msg: WorkspaceChatMessage,
    notesById: Map<Long, NoteWithTags>,
    selectedActionIndices: Set<Int>?,
    executingMessageId: Long?,
    onUpdateSelectedIndices: (Set<Int>) -> Unit,
    onExecuteMessageActions: (List<WorkspaceAiAction>) -> Unit,
    onUndoMessageActions: () -> Unit,
) {
    val animeStyle = LocalAnimeStyle.current
    val selectedSet = selectedActionIndices ?: msg.actions.indices.toSet()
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
                            onUpdateSelectedIndices(if (isChecked) selectedSet - idx else selectedSet + idx)
                        },
                ) {
                    if (!msg.actionsApplied) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { checked ->
                                onUpdateSelectedIndices(if (checked) selectedSet + idx else selectedSet - idx)
                            },
                            enabled = executingMessageId == null,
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
                                style = MaterialTheme.typography.labelMedium,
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
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (msg.actionsApplied) {
                msg.executionSummary?.let { summary ->
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (msg.actionsUndone) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
                if (msg.canUndoActions && !msg.actionsUndone) {
                    OutlinedButton(
                        onClick = onUndoMessageActions,
                        enabled = executingMessageId == null,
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
                    onClick = { onExecuteMessageActions(selectedActions) },
                    enabled = executingMessageId == null && selectedActions.isNotEmpty(),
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

@Composable
internal fun WorkspaceStreamingCard(
    streamingAnswer: String,
    isThinking: Boolean,
) {
    val animeStyle = LocalAnimeStyle.current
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
            AiBadge(if (isThinking && streamingAnswer.isBlank()) "正在思考检索…" else "实时流式生成中")
            if (streamingAnswer.isNotBlank()) {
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

@Composable
internal fun WorkspaceDailyBriefTab(
    modifier: Modifier = Modifier,
    allNotesCount: Int,
    isRunning: Boolean,
    errorMessage: String?,
    briefDraft: AiMemoDraft?,
    onGenerateDailyBrief: () -> Unit,
    onStopGenerating: () -> Unit,
    onDismissError: () -> Unit,
    onUpdateDraft: (AiMemoDraft) -> Unit,
    onSaveDraft: (AiMemoDraft) -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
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
                onClick = onGenerateDailyBrief,
                enabled = !isRunning && allNotesCount > 0,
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
                OutlinedButton(onClick = onStopGenerating) {
                    Text("停止")
                }
            }
        }

        errorMessage?.let { msg ->
            AiErrorRetryCard(
                message = msg,
                onRetry = if (!isRunning && allNotesCount > 0) onGenerateDailyBrief else null,
                onDismiss = onDismissError,
            )
        }

        briefDraft?.let { draft ->
            DraftPreviewCard(
                draft = draft,
                onUpdateDraft = onUpdateDraft,
                confirmLabel = "保存简报为备忘录",
                onConfirm = { onSaveDraft(draft) },
            )
        }
    }
}

@Composable
internal fun WorkspaceInputBar(
    question: String,
    isRunning: Boolean,
    isRecordingVoice: Boolean,
    isTranscribingVoice: Boolean,
    questionFocusRequester: FocusRequester,
    onQuestionChange: (String) -> Unit,
    onVoiceButtonClick: () -> Unit,
    onSubmitQuestion: () -> Unit,
    onStopGenerating: () -> Unit,
) {
    val animeStyle = LocalAnimeStyle.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(
            onClick = onVoiceButtonClick,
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
                    onValueChange = onQuestionChange,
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
                                onSubmitQuestion()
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
            IconButton(onClick = onStopGenerating) {
                Icon(
                    imageVector = Icons.Outlined.Stop,
                    contentDescription = "停止生成",
                    tint = MaterialTheme.colorScheme.error,
                )
            }
        } else {
            FilledIconButton(
                onClick = onSubmitQuestion,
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
}
