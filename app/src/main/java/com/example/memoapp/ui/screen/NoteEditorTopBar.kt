package com.example.memoapp.ui.screen

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Redo
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.Unarchive
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.MarkdownSnippet
import com.example.memoapp.ui.theme.LocalHasAppBackground

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorTopBar(
    isTrashed: Boolean,
    effectiveEditing: Boolean,
    hasNote: Boolean,
    isPinned: Boolean,
    isArchived: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    isSpeakingNote: Boolean,
    isSharingCard: Boolean,
    onNavigateBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onOpenAiAssistant: () -> Unit,
    onEnterEditMode: () -> Unit,
    onExitEditMode: () -> Unit,
    onToggleSpeak: () -> Unit,
    onShareMarkdown: () -> Unit,
    onShareLongCard: () -> Unit,
    onOpenReminder: () -> Unit,
    onRestoreNote: () -> Unit,
    onRequestPermanentDelete: () -> Unit,
    onTogglePinned: () -> Unit,
    onCopyMarkdown: () -> Unit,
    onDuplicateNote: () -> Unit,
    onToggleArchived: () -> Unit,
    onMoveToTrash: () -> Unit,
) {
    var showShareMenu by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }

    TopAppBar(
        title = {},
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = Color.Transparent,
            scrolledContainerColor = Color.Transparent,
        ),
        navigationIcon = {
            IconButton(onClick = onNavigateBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
            }
        },
        actions = {
            if (!isTrashed) {
                if (effectiveEditing) {
                    IconButton(enabled = canUndo, onClick = onUndo) {
                        Icon(Icons.AutoMirrored.Outlined.Undo, contentDescription = "撤销")
                    }
                    IconButton(enabled = canRedo, onClick = onRedo) {
                        Icon(Icons.AutoMirrored.Outlined.Redo, contentDescription = "重做")
                    }
                    IconButton(
                        onClick = onOpenAiAssistant,
                        modifier = Modifier.testTag("editor_ai_button"),
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "AI 笔记助手")
                    }
                    FilledTonalButton(
                        onClick = onExitEditMode,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .padding(end = 4.dp)
                            .testTag("editor_done_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Check,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("完成")
                    }
                } else {
                    FilledTonalButton(
                        onClick = onEnterEditMode,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("editor_edit_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Edit,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("编辑")
                    }
                    IconButton(onClick = onToggleSpeak) {
                        Icon(
                            imageVector = if (isSpeakingNote) {
                                Icons.Outlined.StopCircle
                            } else {
                                Icons.AutoMirrored.Outlined.VolumeUp
                            },
                            contentDescription = if (isSpeakingNote) "停止朗读" else "朗读备忘录",
                            tint = if (isSpeakingNote) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                    IconButton(
                        onClick = onOpenAiAssistant,
                        modifier = Modifier.testTag("editor_ai_button"),
                    ) {
                        Icon(Icons.Outlined.AutoAwesome, contentDescription = "AI 笔记助手")
                    }
                    Box {
                        IconButton(
                            onClick = { showShareMenu = true },
                            enabled = hasNote && !isSharingCard,
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = "分享备忘录")
                        }
                        DropdownMenu(
                            expanded = showShareMenu,
                            onDismissRequest = { showShareMenu = false },
                            containerColor = MaterialTheme.colorScheme.surface,
                        ) {
                            DropdownMenuItem(
                                text = { Text("分享精美手帐长图") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Image, contentDescription = null)
                                },
                                enabled = hasNote && !isSharingCard,
                                onClick = {
                                    showShareMenu = false
                                    onShareLongCard()
                                },
                            )
                            DropdownMenuItem(
                                text = { Text("分享 Markdown") },
                                leadingIcon = {
                                    Icon(Icons.Outlined.Description, contentDescription = null)
                                },
                                enabled = hasNote,
                                onClick = {
                                    showShareMenu = false
                                    onShareMarkdown()
                                },
                            )
                        }
                    }
                    IconButton(onClick = onOpenReminder) {
                        Icon(Icons.Outlined.NotificationsNone, contentDescription = "设置提醒")
                    }
                }
            }
            Box {
                IconButton(onClick = { showMoreMenu = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = "更多操作")
                }
                DropdownMenu(
                    expanded = showMoreMenu,
                    onDismissRequest = { showMoreMenu = false },
                    containerColor = MaterialTheme.colorScheme.surface,
                ) {
                    if (isTrashed) {
                        DropdownMenuItem(
                            text = { Text("恢复备忘录") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Restore, contentDescription = null)
                            },
                            onClick = {
                                showMoreMenu = false
                                onRestoreNote()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("永久删除", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.DeleteForever,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onRequestPermanentDelete()
                            },
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(if (isPinned) "取消置顶" else "置顶备忘录") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onTogglePinned()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("复制为 Markdown") },
                            leadingIcon = {
                                Icon(Icons.Outlined.ContentPaste, contentDescription = null)
                            },
                            onClick = {
                                showMoreMenu = false
                                onCopyMarkdown()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("分享 Markdown") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Share, contentDescription = null)
                            },
                            enabled = hasNote,
                            onClick = {
                                showMoreMenu = false
                                onShareMarkdown()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("分享精美手帐长图") },
                            leadingIcon = {
                                Icon(Icons.Outlined.Image, contentDescription = null)
                            },
                            enabled = hasNote && !isSharingCard,
                            onClick = {
                                showMoreMenu = false
                                onShareLongCard()
                            },
                        )
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        DropdownMenuItem(
                            text = { Text("复制一份") },
                            leadingIcon = {
                                Icon(Icons.Outlined.ContentCopy, contentDescription = null)
                            },
                            onClick = {
                                showMoreMenu = false
                                onDuplicateNote()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(if (isArchived) "取消归档" else "移入归档") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isArchived) Icons.Outlined.Unarchive else Icons.Outlined.Archive,
                                    contentDescription = null,
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onToggleArchived()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("移入最近删除", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Outlined.DeleteOutline,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            },
                            onClick = {
                                showMoreMenu = false
                                onMoveToTrash()
                            },
                        )
                    }
                }
            }
        },
    )
}

@Composable
fun NoteEditorWritingBar(
    onOpenAiAssistant: () -> Unit,
    onInsertSnippet: (MarkdownSnippet) -> Unit,
    onAddTodo: () -> Unit,
    onPickImage: () -> Unit,
) {
    val hasAppBackground = LocalHasAppBackground.current
    Surface(
        color = if (hasAppBackground) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WritingBarChip(
                label = "AI 助手",
                emphasized = true,
                icon = Icons.Outlined.AutoAwesome,
                onClick = onOpenAiAssistant,
            )
            MarkdownSnippet.entries.forEach { snippet ->
                WritingBarChip(
                    label = snippet.label,
                    onClick = { onInsertSnippet(snippet) },
                )
            }
            WritingBarChip(
                label = "待办",
                icon = Icons.Outlined.Add,
                onClick = onAddTodo,
            )
            Surface(
                onClick = onPickImage,
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Image,
                        contentDescription = "插入图片",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = "图片",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun WritingBarChip(
    label: String,
    onClick: () -> Unit,
    emphasized: Boolean = false,
    icon: ImageVector? = null,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (emphasized) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        contentColor = if (emphasized) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 48.dp)
                .padding(horizontal = 14.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
        }
    }
}
