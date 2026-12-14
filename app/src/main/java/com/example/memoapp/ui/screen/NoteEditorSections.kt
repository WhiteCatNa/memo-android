package com.example.memoapp.ui.screen

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.FormatListBulleted
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.data.NoteReadingStats
import com.example.memoapp.data.TodoItemEntity
import com.example.memoapp.ui.components.MarkdownNoteBody
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoPillShape
import com.example.memoapp.ui.components.TodoRow
import com.example.memoapp.ui.components.formatShortTime
import com.example.memoapp.ui.theme.LocalHasAppBackground

@Composable
fun TrashedNoteBanner(
    onRestore: () -> Unit,
    onPermanentDelete: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "最近删除",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = onRestore) {
                Text("恢复")
            }
            TextButton(onClick = onPermanentDelete) {
                Text("彻底删除", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
fun NoteReadingMetricsSection(
    effectiveEditing: Boolean,
    readingStats: NoteReadingStats,
    completedTodos: Int,
    totalTodos: Int,
    updatedAt: Long,
    isPinned: Boolean,
    isArchived: Boolean,
    isTrashed: Boolean,
    outlineHeadingCount: Int,
    onOpenOutline: () -> Unit,
) {
    val hasAppBackground = LocalHasAppBackground.current
    if (effectiveEditing) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val metaSummary = buildString {
                append("字数 ${readingStats.wordCount}")
                if (readingStats.estimatedReadMinutes > 0) {
                    append(" · 约 ${readingStats.estimatedReadMinutes} 分钟")
                }
                append(" · 更新于 ${formatShortTime(updatedAt)}")
            }
            Text(
                text = metaSummary,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (isPinned && !isTrashed) {
                StatusBadge(label = "置顶")
            }
            if (isArchived && !isTrashed) {
                StatusBadge(label = "归档")
            }
        }
    } else {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "更新于 ${formatShortTime(updatedAt)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (isPinned && !isTrashed) {
                    StatusBadge(label = "置顶")
                }
                if (isArchived && !isTrashed) {
                    StatusBadge(label = "归档")
                }
            }
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = if (hasAppBackground) {
                    MaterialTheme.colorScheme.surface.copy(alpha = 0.80f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                border = BorderStroke(
                    width = 0.75.dp,
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.78f),
                ),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "总字数 ${readingStats.wordCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                        if (totalTodos > 0) {
                            Text(
                                text = "·",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.outline,
                            )
                            Text(
                                text = "待办 $completedTodos/$totalTodos",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (completedTodos == totalTodos) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                            )
                        }
                        Text(
                            text = "·",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.outline,
                        )
                        Text(
                            text = "预计阅读 ${readingStats.estimatedReadMinutes} 分钟",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                    if (outlineHeadingCount >= 2) {
                        Surface(
                            onClick = onOpenOutline,
                            shape = MemoPillShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.testTag("reading_outline_button"),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.FormatListBulleted,
                                    contentDescription = "打开大纲",
                                    modifier = Modifier.size(14.dp),
                                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = "大纲",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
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
fun NoteCanvasSection(
    title: String,
    body: String,
    effectiveEditing: Boolean,
    isTrashed: Boolean,
    hasTodosOrImages: Boolean,
    onTitleChange: (String) -> Unit,
    onBodyChange: (String) -> Unit,
    onToggleTaskLine: (Int) -> Unit,
    onBodyTopInCanvasChanged: (Float) -> Unit,
    onHeadingPositioned: (headingIndex: Int, yInBodyPx: Float) -> Unit,
) {
    val hasAppBackground = LocalHasAppBackground.current
    val typography = MaterialTheme.typography
    val fontScale = typography.bodyLarge.fontSize.value / 16f
    val titleStyle = typography.headlineMedium.copy(
        fontSize = 26.sp * fontScale,
        lineHeight = 34.sp * fontScale,
        fontWeight = FontWeight.Medium,
    )
    val bodyStyle = typography.bodyLarge.copy(
        fontSize = 17.sp * fontScale,
        lineHeight = 29.sp * fontScale,
    )
    val dividerColor by animateColorAsState(
        targetValue = if (effectiveEditing) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.outlineVariant
        },
        label = "canvasDivider",
    )
    val canvasBody: @Composable () -> Unit = {
        if (effectiveEditing) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(modifier = Modifier.fillMaxWidth()) {
                    if (title.isEmpty()) {
                        Text(
                            text = "无标题",
                            style = titleStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = title,
                        onValueChange = onTitleChange,
                        readOnly = false,
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = titleStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("editor_title_input"),
                    )
                }

                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = dividerColor,
                )

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp),
                ) {
                    if (body.isEmpty()) {
                        Text(
                            text = "写下此刻的想法…",
                            style = bodyStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = body,
                        onValueChange = onBodyChange,
                        readOnly = false,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        textStyle = bodyStyle.copy(color = MaterialTheme.colorScheme.onSurface),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 180.dp)
                            .testTag("editor_body_input"),
                    )
                }
            }
        } else {
            SelectionContainer {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = title.ifBlank { "无标题" },
                        style = titleStyle,
                        color = if (title.isBlank()) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("viewer_title_text"),
                    )

                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = dividerColor,
                    )

                    if (body.isNotBlank()) {
                        MarkdownNoteBody(
                            markdown = body,
                            onToggleTask = if (!isTrashed) onToggleTaskLine else null,
                            onHeadingPositioned = onHeadingPositioned,
                            modifier = Modifier
                                .fillMaxWidth()
                                .onGloballyPositioned { coords ->
                                    onBodyTopInCanvasChanged(coords.positionInParent().y)
                                }
                                .testTag("viewer_body_text"),
                        )
                    } else if (!hasTodosOrImages) {
                        Text(
                            text = if (isTrashed) "暂无内容" else "暂无内容，点击右上角「编辑」开始记录",
                            style = bodyStyle,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }

    if (hasAppBackground) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MemoCardShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        ) {
            Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 18.dp)) {
                canvasBody()
            }
        }
    } else {
        canvasBody()
    }
}

@Composable
fun NoteTodoSection(
    sortedTodos: List<TodoItemEntity>,
    completedTodoCount: Int,
    effectiveEditing: Boolean,
    isTrashed: Boolean,
    onAddTodo: () -> Unit,
    onToggleAllDone: (allCompleted: Boolean) -> Unit,
    onClearCompleted: () -> Unit,
    onUpdateTodoText: (TodoItemEntity, String) -> Unit,
    onUpdateTodoDone: (TodoItemEntity, Boolean) -> Unit,
    onDeleteTodo: (TodoItemEntity) -> Unit,
    onMoveTodo: (todoId: Long, moveUp: Boolean) -> Unit,
) {
    val hasAppBackground = LocalHasAppBackground.current
    val todoContent: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (sortedTodos.isEmpty()) {
                        "待办清单"
                    } else {
                        "待办清单 · $completedTodoCount/${sortedTodos.size}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (effectiveEditing) {
                    TextButton(
                        onClick = onAddTodo,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Add,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.size(4.dp))
                        Text("添加")
                    }
                }
            }
            if (sortedTodos.isNotEmpty()) {
                LinearProgressIndicator(
                    progress = { completedTodoCount.toFloat() / sortedTodos.size },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
            }
            if (effectiveEditing && sortedTodos.isNotEmpty()) {
                val allCompleted = completedTodoCount == sortedTodos.size
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        modifier = Modifier.weight(1f),
                        onClick = { onToggleAllDone(allCompleted) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = if (allCompleted) "全部重置" else "全部完成",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (completedTodoCount > 0) {
                        TextButton(
                            modifier = Modifier.weight(1f),
                            onClick = onClearCompleted,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = "清除已完成",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
            sortedTodos.forEachIndexed { index, todo ->
                key(todo.id) {
                    TodoRow(
                        todo = todo,
                        readOnly = !effectiveEditing,
                        allowCheckboxToggle = !isTrashed,
                        onTextChange = { onUpdateTodoText(todo, it) },
                        onCheckedChange = { onUpdateTodoDone(todo, it) },
                        onDelete = { onDeleteTodo(todo) },
                        canMoveUp = index > 0,
                        canMoveDown = index < sortedTodos.lastIndex,
                        onMoveUp = { onMoveTodo(todo.id, true) },
                        onMoveDown = { onMoveTodo(todo.id, false) },
                        onAddNext = onAddTodo,
                    )
                }
            }
        }
    }

    if (hasAppBackground) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = MemoCardShape,
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.86f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        ) {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                todoContent()
            }
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HorizontalDivider(
                thickness = 0.5.dp,
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            todoContent()
        }
    }
}

@Composable
private fun StatusBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
