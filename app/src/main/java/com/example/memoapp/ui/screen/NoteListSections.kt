package com.example.memoapp.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.NoteFilter
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteTemplate
import com.example.memoapp.data.NoteTemplates
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoDialogShape
import com.example.memoapp.ui.components.MemoPillShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteActionsBottomSheet(
    target: NoteWithTags,
    onDismiss: () -> Unit,
    onRestore: () -> Unit,
    onViewNote: () -> Unit,
    onStartSelection: () -> Unit,
    onPermanentDelete: () -> Unit,
    onTogglePin: () -> Unit,
    onDuplicate: () -> Unit,
    onToggleArchive: () -> Unit,
    onMoveToTrash: () -> Unit,
) {
    val note = target.note
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(top = 20.dp, bottom = 16.dp),
        ) {
            Text(
                text = note.title.ifBlank { "无标题备忘录" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            if (note.isTrashed) {
                BottomSheetActionRow(
                    icon = Icons.Outlined.Restore,
                    label = "恢复备忘录",
                    onClick = onRestore,
                )
                BottomSheetActionRow(
                    icon = Icons.Outlined.Visibility,
                    label = "查看内容",
                    onClick = onViewNote,
                )
                BottomSheetActionRow(
                    icon = Icons.Outlined.SelectAll,
                    label = "批量选择",
                    onClick = onStartSelection,
                )
                BottomSheetActionRow(
                    icon = Icons.Outlined.DeleteForever,
                    label = "永久删除",
                    isDestructive = true,
                    onClick = onPermanentDelete,
                )
            } else {
                BottomSheetActionRow(
                    icon = Icons.Outlined.PushPin,
                    label = if (note.isPinned) "取消置顶" else "置顶备忘录",
                    onClick = onTogglePin,
                )
                BottomSheetActionRow(
                    icon = Icons.Outlined.ContentCopy,
                    label = "复制一份",
                    onClick = onDuplicate,
                )
                BottomSheetActionRow(
                    icon = if (note.isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                    label = if (note.isArchived) "取消归档" else "移入归档",
                    onClick = onToggleArchive,
                )
                BottomSheetActionRow(
                    icon = Icons.Outlined.SelectAll,
                    label = "批量选择",
                    onClick = onStartSelection,
                )
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                )
                BottomSheetActionRow(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "移入最近删除",
                    isDestructive = true,
                    onClick = onMoveToTrash,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TemplatePickerBottomSheet(
    onDismiss: () -> Unit,
    onSelectTemplate: (NoteTemplate) -> Unit,
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(top = 20.dp, bottom = 18.dp),
        ) {
            Text(
                text = "从模板新建",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
            )
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                modifier = Modifier.padding(vertical = 6.dp),
            )
            NoteTemplates.builtIn.forEach { template ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelectTemplate(template) }
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = template.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = template.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun NoteListDeleteDialogs(
    permanentlyDeletingNote: NoteWithTags?,
    showEmptyTrashDialog: Boolean,
    trashCount: Int,
    showBatchPermanentDeleteDialog: Boolean,
    selectedIdsCount: Int,
    onDismissSingleDelete: () -> Unit,
    onConfirmSingleDelete: (NoteWithTags) -> Unit,
    onDismissEmptyTrash: () -> Unit,
    onConfirmEmptyTrash: () -> Unit,
    onDismissBatchDelete: () -> Unit,
    onConfirmBatchDelete: () -> Unit,
) {
    permanentlyDeletingNote?.let { target ->
        AlertDialog(
            onDismissRequest = onDismissSingleDelete,
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("永久删除备忘录") },
            text = {
                Text(
                    text = "将彻底删除“${target.note.title.ifBlank { "无标题备忘录" }}”及其关联图片，无法恢复。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = { onConfirmSingleDelete(target) }) {
                    Text("永久删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSingleDelete) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (showEmptyTrashDialog) {
        AlertDialog(
            onDismissRequest = onDismissEmptyTrash,
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("清空最近删除") },
            text = {
                Text(
                    text = "将永久清除回收站中的全部 $trashCount 篇备忘录及关联图片，无法恢复。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmEmptyTrash) {
                    Text("全部清空", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissEmptyTrash) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }

    if (showBatchPermanentDeleteDialog && selectedIdsCount > 0) {
        AlertDialog(
            onDismissRequest = onDismissBatchDelete,
            shape = MemoDialogShape,
            containerColor = MaterialTheme.colorScheme.surface,
            title = { Text("永久删除所选备忘录") },
            text = {
                Text(
                    text = "将彻底删除已选中的 $selectedIdsCount 篇备忘录及关联图片，无法恢复。",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = onConfirmBatchDelete) {
                    Text("永久删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissBatchDelete) {
                    Text("取消", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
        )
    }
}

@Composable
fun NoteListEmptyState(
    filter: NoteFilter,
    hasQuery: Boolean,
    queryText: String = "",
    onAskAiWithQuery: (() -> Unit)? = null,
    onCreate: () -> Unit,
    onReset: () -> Unit,
) {
    val (icon, title, hint) = when {
        hasQuery -> Triple(Icons.Outlined.Search, "未找到相关备忘录", "试试更短的关键词，或清除搜索。")
        else -> when (filter.type) {
            NoteFilterType.ALL -> Triple(Icons.Outlined.Description, "写下第一篇备忘录", "可以从一句话开始。")
            NoteFilterType.PINNED -> Triple(Icons.Outlined.PushPin, "暂无置顶备忘录", "将常用备忘录置顶，即可在这里找到。")
            NoteFilterType.REMINDERS -> Triple(Icons.Outlined.NotificationsNone, "暂无提醒", "为备忘录设置提醒后，可在这里查看。")
            NoteFilterType.UNTAGGED -> Triple(Icons.Outlined.FolderOpen, "暂无未分类备忘录", "还未添加标签的备忘录会出现在这里。")
            NoteFilterType.ARCHIVED -> Triple(Icons.Outlined.Archive, "归档为空", "归档后的备忘录会收在这里。")
            NoteFilterType.TRASH -> Triple(Icons.Outlined.DeleteOutline, "最近删除为空", "删除的备忘录会暂存于此。")
            NoteFilterType.TAG -> Triple(Icons.Outlined.Tag, "标签下暂无备忘录", "给备忘录添加此标签后，即可在这里查看。")
        }
    }
    val create = !hasQuery && filter.type == NoteFilterType.ALL
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 156.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerLow) {
            Icon(icon, null, Modifier.padding(14.dp).size(26.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(12.dp))
        Text(title, style = MaterialTheme.typography.titleMedium)
        Text(
            text = hint,
            modifier = Modifier.padding(vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )
        if (hasQuery && queryText.isNotBlank() && onAskAiWithQuery != null) {
            FilledTonalButton(
                onClick = onAskAiWithQuery,
                modifier = Modifier.padding(top = 6.dp),
            ) {
                Text("交给 AI 执行「${queryText.trim().take(16)}」")
            }
        }
        TextButton(onClick = if (create) onCreate else onReset) {
            Text(
                when {
                    create -> "新建备忘录"
                    hasQuery -> "清除搜索"
                    else -> "查看全部备忘录"
                },
            )
        }
    }
}

@Composable
fun TrashInfoBanner(
    hasItems: Boolean,
    onEmptyTrash: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "此处的备忘录可随时恢复，也可永久清除",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            if (hasItems) {
                TextButton(onClick = onEmptyTrash) {
                    Text(
                        text = "清空",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}

@Composable
fun SearchHistoryRow(
    history: List<String>,
    onSelect: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearAll: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.History,
            contentDescription = "最近搜索",
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        history.forEach { term ->
            Surface(
                shape = MemoPillShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .clickable { onSelect(term) }
                            .padding(start = 12.dp, end = 4.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = term,
                            modifier = Modifier.widthIn(max = 144.dp),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    IconButton(
                        onClick = { onRemove(term) },
                        modifier = Modifier.size(48.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "删除历史词 $term",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        TextButton(onClick = onClearAll) {
            Text(
                text = "清空",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun BottomSheetActionRow(
    icon: ImageVector,
    label: String,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = if (isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = contentColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = contentColor,
        )
    }
}
