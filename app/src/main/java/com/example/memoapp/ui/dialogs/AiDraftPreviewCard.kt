package com.example.memoapp.ui.dialogs

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckBoxOutlineBlank
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.MemoBackupCodec
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoInputShape
import com.example.memoapp.ui.theme.LocalAnimeStyle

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
internal fun AiErrorRetryCard(
    message: String,
    onRetry: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
    retryLabel: String = "重试上次指令",
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.42f)),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.ErrorOutline,
                    contentDescription = null,
                    modifier = Modifier
                        .padding(top = 1.dp)
                        .size(18.dp),
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1f),
                )
                if (onDismiss != null) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(24.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "关闭错误提示",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
            if (onRetry != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedButton(
                        onClick = onRetry,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.45f)),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp),
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = retryLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun DeepSeekMissingBanner(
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
internal fun ModePill(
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
            style = MaterialTheme.typography.labelMedium,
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

internal object AiUiSavers {
    val LongSetSaver: Saver<Set<Long>, LongArray> = Saver(
        save = { it.toLongArray() },
        restore = { it.toSet() },
    )

    val SelectedIndicesMapSaver: Saver<Map<Long, Set<Int>>, ArrayList<String>> = Saver(
        save = { map ->
            ArrayList(
                map.entries.map { (msgId, indices) ->
                    "$msgId:${indices.joinToString(",")}"
                },
            )
        },
        restore = { list ->
            buildMap {
                list.forEach { row ->
                    val sep = row.indexOf(':')
                    if (sep > 0) {
                        val id = row.substring(0, sep).toLongOrNull() ?: return@forEach
                        val indices = row.substring(sep + 1)
                            .split(',')
                            .mapNotNull { it.trim().toIntOrNull() }
                            .toSet()
                        put(id, indices)
                    }
                }
            }
        },
    )

    val NullableAiMemoDraftSaver: Saver<AiMemoDraft?, String> = Saver(
        save = { draft ->
            if (draft == null) "" else encodeDraftJson(draft)
        },
        restore = { raw ->
            if (raw.isBlank()) null else decodeDraftJson(raw)
        },
    )

    val NullableWorkspaceQaResultSaver: Saver<WorkspaceQaResult?, String> = Saver(
        save = { result ->
            if (result == null) "" else encodeQaResultJson(result)
        },
        restore = { raw ->
            if (raw.isBlank()) null else decodeQaResultJson(raw)
        },
    )

    private fun encodeDraftJson(draft: AiMemoDraft): String = buildString {
        append('{')
        append("\"title\":").append(MemoBackupCodec.encodeJsonString(draft.title))
        append(",\"body\":").append(MemoBackupCodec.encodeJsonString(draft.body))
        append(",\"todos\":[").append(draft.todos.joinToString(",") { MemoBackupCodec.encodeJsonString(it) }).append(']')
        append(",\"tags\":[").append(draft.tagNames.joinToString(",") { MemoBackupCodec.encodeJsonString(it) }).append(']')
        append(",\"reminderAt\":").append(draft.reminderAt?.toString() ?: "null")
        append('}')
    }

    private fun decodeDraftJson(raw: String): AiMemoDraft? {
        val map = runCatching { MemoBackupCodec.parseJsonValue(raw) as? Map<*, *> }.getOrNull() ?: return null
        val title = (map["title"] as? String).orEmpty()
        val body = (map["body"] as? String).orEmpty()
        val todos = (map["todos"] as? List<*>).orEmpty().mapNotNull { it as? String }
        val tags = (map["tags"] as? List<*>).orEmpty().mapNotNull { it as? String }
        val reminderAt = (map["reminderAt"] as? Number)?.toLong()
        return AiMemoDraft(title = title, body = body, todos = todos, tagNames = tags, reminderAt = reminderAt)
    }

    private fun encodeQaResultJson(result: WorkspaceQaResult): String = buildString {
        append('{')
        append("\"answer\":").append(MemoBackupCodec.encodeJsonString(result.answer))
        append(",\"refs\":[").append(result.referencedNoteIds.joinToString(",")).append(']')
        append(",\"actions\":[").append(result.actions.joinToString(",") { encodeActionJson(it) }).append(']')
        append('}')
    }

    private fun decodeQaResultJson(raw: String): WorkspaceQaResult? {
        val map = runCatching { MemoBackupCodec.parseJsonValue(raw) as? Map<*, *> }.getOrNull() ?: return null
        val answer = (map["answer"] as? String).orEmpty()
        if (answer.isBlank()) return null
        val refs = (map["refs"] as? List<*>).orEmpty().mapNotNull { (it as? Number)?.toLong() }
        val actions = (map["actions"] as? List<*>).orEmpty().mapNotNull { decodeActionMap(it as? Map<*, *>) }
        return WorkspaceQaResult(answer = answer, referencedNoteIds = refs, actions = actions)
    }

    private fun encodeActionJson(act: WorkspaceAiAction): String = buildString {
        append('{')
        append("\"type\":").append(MemoBackupCodec.encodeJsonString(act.type.name))
        append(",\"noteId\":").append(act.noteId?.toString() ?: "null")
        append(",\"summary\":").append(MemoBackupCodec.encodeJsonString(act.summary))
        append(",\"title\":").append(MemoBackupCodec.encodeJsonString(act.title))
        append(",\"body\":").append(MemoBackupCodec.encodeJsonString(act.body))
        append(",\"todos\":[").append(act.todos.joinToString(",") { MemoBackupCodec.encodeJsonString(it) }).append(']')
        append(",\"tags\":[").append(act.tags.joinToString(",") { MemoBackupCodec.encodeJsonString(it) }).append(']')
        append(",\"todoText\":").append(MemoBackupCodec.encodeJsonString(act.todoText))
        append(",\"todoDone\":").append(act.todoDone)
        append(",\"flagValue\":").append(act.flagValue)
        append(",\"reminderAt\":").append(act.reminderAt?.toString() ?: "null")
        append(",\"clearReminder\":").append(act.clearReminder)
        append(",\"findText\":").append(MemoBackupCodec.encodeJsonString(act.findText))
        append(",\"replaceText\":").append(MemoBackupCodec.encodeJsonString(act.replaceText))
        append(",\"replaceAll\":").append(act.replaceAll)
        append(",\"newTodoText\":").append(MemoBackupCodec.encodeJsonString(act.newTodoText))
        append(",\"todoDoneSpecified\":").append(act.todoDoneSpecified)
        append(",\"clearTitle\":").append(act.clearTitle)
        append(",\"clearBody\":").append(act.clearBody)
        append(",\"sourceNoteIds\":[").append(act.sourceNoteIds.joinToString(",")).append(']')
        append(",\"pinned\":").append(act.pinned?.toString() ?: "null")
        append(",\"archived\":").append(act.archived?.toString() ?: "null")
        append('}')
    }

    private fun decodeActionMap(map: Map<*, *>?): WorkspaceAiAction? {
        if (map == null) return null
        val typeName = (map["type"] as? String).orEmpty()
        val type = WorkspaceAiActionType.entries.firstOrNull { it.name == typeName } ?: return null
        return WorkspaceAiAction(
            type = type,
            noteId = (map["noteId"] as? Number)?.toLong(),
            summary = (map["summary"] as? String).orEmpty(),
            title = (map["title"] as? String).orEmpty(),
            body = (map["body"] as? String).orEmpty(),
            todos = (map["todos"] as? List<*>).orEmpty().mapNotNull { it as? String },
            tags = (map["tags"] as? List<*>).orEmpty().mapNotNull { it as? String },
            todoText = (map["todoText"] as? String).orEmpty(),
            todoDone = map["todoDone"] as? Boolean ?: true,
            flagValue = map["flagValue"] as? Boolean ?: true,
            reminderAt = (map["reminderAt"] as? Number)?.toLong(),
            clearReminder = map["clearReminder"] as? Boolean ?: false,
            findText = (map["findText"] as? String).orEmpty(),
            replaceText = (map["replaceText"] as? String).orEmpty(),
            replaceAll = map["replaceAll"] as? Boolean ?: false,
            newTodoText = (map["newTodoText"] as? String).orEmpty(),
            todoDoneSpecified = map["todoDoneSpecified"] as? Boolean ?: false,
            clearTitle = map["clearTitle"] as? Boolean ?: false,
            clearBody = map["clearBody"] as? Boolean ?: false,
            sourceNoteIds = (map["sourceNoteIds"] as? List<*>).orEmpty().mapNotNull { (it as? Number)?.toLong() },
            pinned = map["pinned"] as? Boolean,
            archived = map["archived"] as? Boolean,
        )
    }
}
