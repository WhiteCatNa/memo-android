package com.example.memoapp.ui.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.SelectAll
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material.icons.outlined.ViewAgenda
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.NoteFilterType
import com.example.memoapp.data.NoteLayoutMode
import com.example.memoapp.data.NoteSortOrder
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.ui.components.MemoPillShape
import com.example.memoapp.ui.theme.LocalAnimeStyle
import com.example.memoapp.ui.theme.LocalHasAppBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteListTopBar(
    selectionMode: Boolean,
    selectedCount: Int,
    allSelected: Boolean,
    hasNotes: Boolean,
    notesCount: Int,
    filterTitle: String,
    query: String,
    isTrashView: Boolean,
    sortOrder: NoteSortOrder,
    layoutMode: NoteLayoutMode,
    showSortMenu: Boolean,
    showOverflowMenu: Boolean,
    onExitSelectionMode: () -> Unit,
    onToggleSelectAll: () -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenAiWorkspace: () -> Unit,
    onToggleLayoutMode: () -> Unit,
    onShowSortMenuChange: (Boolean) -> Unit,
    onSelectSortOrder: (NoteSortOrder) -> Unit,
    onShowOverflowMenuChange: (Boolean) -> Unit,
    onOpenVisionCapture: () -> Unit,
    onOpenTemplates: () -> Unit,
    onEnterSelectionMode: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenAiSettings: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    onOpenAbout: () -> Unit,
) {
    val hasAppBackground = LocalHasAppBackground.current
    val animeStyle = LocalAnimeStyle.current
    val barColor by animateColorAsState(
        targetValue = when {
            selectionMode -> MaterialTheme.colorScheme.secondaryContainer
            hasAppBackground -> MaterialTheme.colorScheme.surface.copy(alpha = 0.82f)
            else -> MaterialTheme.colorScheme.surface
        },
        label = "Selection bar",
    )

    if (selectionMode) {
        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onExitSelectionMode) {
                    Icon(Icons.Outlined.Close, contentDescription = "退出批量选择")
                }
            },
            title = {
                Text(
                    text = "已选 $selectedCount 篇",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                )
            },
            actions = {
                TextButton(onClick = onToggleSelectAll) {
                    Text(if (allSelected) "取消全选" else "全选")
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = barColor,
                scrolledContainerColor = barColor,
            ),
        )
    } else {
        val subtitle = when {
            query.isNotBlank() -> "搜索结果 · $notesCount 篇"
            isTrashView -> "$notesCount 篇待清理"
            else -> "$notesCount 篇 · ${sortOrder.label}"
        }

        TopAppBar(
            navigationIcon = {
                IconButton(onClick = onOpenDrawer) {
                    Icon(Icons.Outlined.Menu, contentDescription = "打开分类")
                }
            },
            title = {
                Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = filterTitle,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (animeStyle.enabled) {
                            Icon(
                                imageVector = Icons.Outlined.AutoAwesome,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Text(
                        text = subtitle,
                        modifier = if (query.isNotBlank()) {
                            Modifier
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, MemoPillShape)
                                .padding(horizontal = 8.dp, vertical = 1.dp)
                        } else {
                            Modifier
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            actions = {
                IconButton(
                    onClick = onOpenAiWorkspace,
                    modifier = Modifier.testTag("list_ai_workspace_button"),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AutoAwesome,
                        contentDescription = "AI 全局助手",
                    )
                }
                IconButton(onClick = onToggleLayoutMode) {
                    Icon(
                        imageVector = if (layoutMode == NoteLayoutMode.LIST) {
                            Icons.Outlined.GridView
                        } else {
                            Icons.Outlined.ViewAgenda
                        },
                        contentDescription = if (layoutMode == NoteLayoutMode.LIST) {
                            "切换双列卡片"
                        } else {
                            "切换单列列表"
                        },
                    )
                }
                if (!isTrashView) {
                    Box {
                        IconButton(onClick = { onShowSortMenuChange(true) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Sort,
                                contentDescription = "切换排序方式",
                            )
                        }
                        DropdownMenu(
                            expanded = showSortMenu,
                            onDismissRequest = { onShowSortMenuChange(false) },
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            NoteSortOrder.entries.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option.label) },
                                    trailingIcon = {
                                        if (option == sortOrder) {
                                            Icon(
                                                imageVector = Icons.Outlined.Check,
                                                contentDescription = "当前排序",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    },
                                    onClick = {
                                        onShowSortMenuChange(false)
                                        onSelectSortOrder(option)
                                    },
                                )
                            }
                        }
                    }
                }
                Box {
                    IconButton(onClick = { onShowOverflowMenuChange(true) }) {
                        Icon(Icons.Outlined.MoreVert, contentDescription = "更多选项")
                    }
                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { onShowOverflowMenuChange(false) },
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        if (!isTrashView) {
                            DropdownMenuItem(
                                text = { Text("拍照 / 相册识图建笔记") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.CameraAlt, contentDescription = null)
                                },
                                onClick = {
                                    onShowOverflowMenuChange(false)
                                    onOpenVisionCapture()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("从模板新建") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Description, contentDescription = null)
                                },
                                onClick = {
                                    onShowOverflowMenuChange(false)
                                    onOpenTemplates()
                                },
                            )
                        }
                        if (hasNotes) {
                            DropdownMenuItem(
                                text = { Text("批量选择") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.SelectAll, contentDescription = null)
                                },
                                onClick = {
                                    onShowOverflowMenuChange(false)
                                    onEnterSelectionMode()
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("外观与背景") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Palette, contentDescription = null)
                            },
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onOpenAppearance()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("AI 语音与 DeepSeek 设置") },
                            leadingIcon = {
                                Icon(Icons.Outlined.AutoAwesome, contentDescription = null)
                            },
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onOpenAiSettings()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("导出完整备份 (.zip)") },
                            leadingIcon = {
                                Icon(Icons.Outlined.FileUpload, contentDescription = null)
                            },
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onExportBackup()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("导入本地备份") },
                            leadingIcon = {
                                Icon(Icons.Outlined.FileDownload, contentDescription = null)
                            },
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onImportBackup()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("关于白猫手帐") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Info, contentDescription = null)
                            },
                            onClick = {
                                onShowOverflowMenuChange(false)
                                onOpenAbout()
                            },
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = barColor,
                scrolledContainerColor = barColor,
            ),
        )
    }
}

@Composable
fun NoteListSelectionBottomBar(
    selectedNotes: List<NoteWithTags>,
    selectedFilterType: NoteFilterType,
    isTrashView: Boolean,
    onRestoreSelected: (List<Long>) -> Unit,
    onRequestBatchPermanentDelete: () -> Unit,
    onTogglePinSelected: (List<Long>, nextPinned: Boolean) -> Unit,
    onOpenBatchTag: () -> Unit,
    onToggleArchiveSelected: (List<Long>, nextArchived: Boolean) -> Unit,
    onOpenBatchAi: () -> Unit,
    onTrashSelected: (List<Long>) -> Unit,
) {
    val targetIds = selectedNotes.map { it.note.id }
    val hasSelection = targetIds.isNotEmpty()
    val allPinned = hasSelection && selectedNotes.all { it.note.isPinned }
    val allArchived = hasSelection && selectedNotes.all { it.note.isArchived }
    val unarchiveAction = selectedFilterType == NoteFilterType.ARCHIVED || allArchived

    Surface(
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isTrashView) {
                SelectionBarAction(
                    icon = Icons.Outlined.Restore,
                    label = "恢复",
                    enabled = hasSelection,
                    onClick = { onRestoreSelected(targetIds) },
                )
                SelectionBarAction(
                    icon = Icons.Outlined.DeleteForever,
                    label = "永久删除",
                    enabled = hasSelection,
                    isDestructive = true,
                    onClick = onRequestBatchPermanentDelete,
                )
            } else {
                SelectionBarAction(
                    icon = Icons.Outlined.PushPin,
                    label = if (allPinned) "取消置顶" else "置顶",
                    enabled = hasSelection,
                    onClick = { onTogglePinSelected(targetIds, !allPinned) },
                )
                SelectionBarAction(
                    icon = Icons.Outlined.Tag,
                    label = "标签",
                    enabled = hasSelection,
                    onClick = onOpenBatchTag,
                )
                SelectionBarAction(
                    icon = if (unarchiveAction) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                    label = if (unarchiveAction) "取消归档" else "归档",
                    enabled = hasSelection,
                    onClick = { onToggleArchiveSelected(targetIds, !unarchiveAction) },
                )
                SelectionBarAction(
                    icon = Icons.Outlined.AutoAwesome,
                    label = "AI",
                    enabled = hasSelection,
                    onClick = onOpenBatchAi,
                )
                SelectionBarAction(
                    icon = Icons.Outlined.DeleteOutline,
                    label = "删除",
                    enabled = hasSelection,
                    isDestructive = true,
                    onClick = { onTrashSelected(targetIds) },
                )
            }
        }
    }
}

@Composable
fun HomeAiCommandBar(
    commandText: String,
    onCommandTextChange: (String) -> Unit,
    onOpenAiWorkspace: () -> Unit,
    onSendCommand: (String) -> Unit,
) {
    val hasAppBackground = LocalHasAppBackground.current
    val animeStyle = LocalAnimeStyle.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                if (hasAppBackground) {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
                } else {
                    MaterialTheme.colorScheme.surface
                },
            )
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    ) {
        HorizontalDivider(thickness = 0.5.dp, color = MaterialTheme.colorScheme.outlineVariant)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(onClick = onOpenAiWorkspace) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = "打开 AI 对话与操作",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(24.dp),
                color = if (animeStyle.enabled) {
                    MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.92f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(
                    1.dp,
                    if (animeStyle.enabled) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.30f)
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
                    if (commandText.isEmpty()) {
                        Text(
                            text = "输入指令，操作所有笔记…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = commandText,
                        onValueChange = onCommandTextChange,
                        singleLine = false,
                        maxLines = 3,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface,
                        ),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (commandText.isNotBlank()) {
                                    onSendCommand(commandText)
                                }
                            },
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 22.dp)
                            .testTag("home_ai_command_input"),
                    )
                }
            }
            IconButton(
                onClick = {
                    if (commandText.isNotBlank()) {
                        onSendCommand(commandText)
                    }
                },
                enabled = commandText.isNotBlank(),
                modifier = Modifier.testTag("home_ai_command_send_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.Send,
                    contentDescription = "发送 AI 指令",
                    tint = if (commandText.isNotBlank()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun SelectionBarAction(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    val contentColor = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        isDestructive -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurface
    }
    Column(
        modifier = Modifier
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            modifier = Modifier.size(20.dp),
            tint = contentColor,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = contentColor,
        )
    }
}
