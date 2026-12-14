package com.example.memoapp.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.ReminderRepeatRule
import com.example.memoapp.data.SearchHighlightHelper
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import com.example.memoapp.ui.theme.LocalAnimeStyle
import com.example.memoapp.ui.theme.LocalHasAppBackground
import kotlinx.coroutines.delay

/**
 * 极简无重框搜索胶囊：以柔和底色与 1dp 细描边替代厚重 OutlinedTextField。
 */
@Composable
fun MinimalSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "搜索标题、正文或待办",
    onSearchSubmit: (() -> Unit)? = null,
) {
    val hasAppBackground = LocalHasAppBackground.current
    val animeStyle = LocalAnimeStyle.current
    var focused by remember { mutableStateOf(false) }
    val borderColor by animateColorAsState(
        when {
            focused && animeStyle.enabled -> MaterialTheme.colorScheme.primary.copy(alpha = 0.72f)
            focused -> MaterialTheme.colorScheme.tertiary
            animeStyle.enabled -> MaterialTheme.colorScheme.primary.copy(alpha = 0.26f)
            else -> MaterialTheme.colorScheme.outlineVariant
        },
        label = "searchBorder",
    )
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp),
        shape = MemoPillShape,
        color = if (hasAppBackground) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.88f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        shadowElevation = if (animeStyle.enabled) 2.dp else 0.dp,
        border = BorderStroke(if (focused) 1.5.dp else 1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = if (animeStyle.enabled) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearchSubmit?.invoke() }),
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { focused = it.isFocused }
                        .testTag("search_input"),
                )
            }
            AnimatedVisibility(visible = query.isNotEmpty(), enter = fadeIn(), exit = fadeOut()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "清空搜索",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

fun buildHighlightedAnnotatedString(
    text: String,
    query: String,
    highlightBg: Color,
    highlightFg: Color,
): AnnotatedString {
    val ranges = SearchHighlightHelper.findMatchRanges(text, query)
    if (ranges.isEmpty()) return AnnotatedString(text)
    return buildAnnotatedString {
        append(text)
        ranges.forEach { range ->
            addStyle(
                style = SpanStyle(
                    background = highlightBg,
                    color = highlightFg,
                    fontWeight = FontWeight.Medium,
                ),
                start = range.first,
                end = range.last + 1,
            )
        }
    }
}

@Composable
fun EmptyState(
    hasQuery: Boolean,
    filterTitle: String,
    isTrash: Boolean = false,
) {
    val icon: ImageVector = when {
        hasQuery -> Icons.Outlined.Search
        isTrash -> Icons.Outlined.DeleteOutline
        else -> Icons.Outlined.Description
    }
    val headline = when {
        hasQuery -> "未找到相关备忘录"
        isTrash -> "最近删除为空"
        else -> "此处尚无记录"
    }
    val subtitle = when {
        hasQuery -> "尝试换一个关键词，或清空搜索条件"
        isTrash -> "删除的备忘录会暂存于此，方便随时恢复"
        else -> "当前分类：$filterTitle"
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(bottom = 64.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(32.dp),
                tint = MaterialTheme.colorScheme.outline,
            )
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun NoteRow(
    noteWithTags: NoteWithTags,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    compact: Boolean = false,
    highlightQuery: String = "",
    selectionMode: Boolean = false,
    selected: Boolean = false,
) {
    val note = noteWithTags.note
    val totalTodos = noteWithTags.todos.size
    val completedTodos = remember(noteWithTags.todos) { noteWithTags.todos.count { it.isDone } }
    val imageCount = noteWithTags.images.size
    val highlightBg = MaterialTheme.colorScheme.tertiaryContainer
    val highlightFg = MaterialTheme.colorScheme.onTertiaryContainer
    val matchingTodoSnippet = remember(noteWithTags.todos, highlightQuery) {
        if (highlightQuery.isBlank()) null
        else SearchHighlightHelper.findMatchingTodoSnippet(noteWithTags.todos, highlightQuery)
    }
    val metadataSegments = remember(note) {
        buildList {
            if (note.deletedAt != null) {
                add("删除于 ${formatCompactTime(note.deletedAt)}")
            } else {
                add(formatCompactTime(note.updatedAt))
            }
            if (note.reminderAt != null && note.reminderDone) {
                add("已提醒")
            }
        }
    }
    val hasAppBackground = LocalHasAppBackground.current
    val animeStyle = LocalAnimeStyle.current
    val pendingReminder = note.reminderAt?.takeIf { !note.reminderDone }
    val isReminderOverdue = pendingReminder != null && pendingReminder < System.currentTimeMillis()

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MemoCardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = MemoCardShape,
        color = if (selectionMode && selected) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else if (hasAppBackground) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        shadowElevation = if (animeStyle.enabled) 3.dp else 0.dp,
        border = BorderStroke(
            width = if (selectionMode && selected) 1.5.dp else 1.dp,
            color = when {
                selectionMode && selected -> MaterialTheme.colorScheme.tertiary
                animeStyle.enabled && note.isPinned && !note.isTrashed ->
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                animeStyle.enabled ->
                    MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
                note.isPinned && !note.isTrashed -> MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)
                else -> MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column {
            if (animeStyle.enabled && note.isPinned && !note.isTrashed) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(animeStyle.gradientStart, animeStyle.gradientEnd),
                            ),
                        ),
                )
            }
            Column(
                modifier = Modifier.padding(
                    horizontal = if (compact) 14.dp else 18.dp,
                    vertical = if (compact) 14.dp else 16.dp,
                ),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (note.isPinned && !note.isTrashed) {
                        Icon(
                            imageVector = Icons.Filled.PushPin,
                            contentDescription = "已置顶",
                            modifier = Modifier
                                .background(
                                    if (animeStyle.enabled) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    },
                                    CircleShape,
                                )
                                .padding(4.dp)
                                .size(13.dp),
                            tint = if (animeStyle.enabled) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                        )
                    }
                val titleText = note.title.ifBlank { "无标题" }
                val annotatedTitle = remember(titleText, highlightQuery, highlightBg, highlightFg, note.title) {
                    if (note.title.isBlank() || highlightQuery.isBlank()) {
                        AnnotatedString(titleText)
                    } else {
                        buildHighlightedAnnotatedString(titleText, highlightQuery, highlightBg, highlightFg)
                    }
                }
                Text(
                    text = annotatedTitle,
                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (note.title.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = if (compact) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (selectionMode) {
                    Icon(
                        imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                        contentDescription = if (selected) "已选中" else "未选中",
                        modifier = Modifier.size(18.dp),
                        tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                    )
                }
            }

            if (note.body.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                val annotatedBody = remember(note.body, highlightQuery, highlightBg, highlightFg) {
                    if (highlightQuery.isBlank()) {
                        AnnotatedString(note.body)
                    } else {
                        buildHighlightedAnnotatedString(note.body, highlightQuery, highlightBg, highlightFg)
                    }
                }
                Text(
                    text = annotatedBody,
                    style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (compact) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (matchingTodoSnippet != null) {
                Spacer(Modifier.height(6.dp))
                val annotatedTodo = remember(matchingTodoSnippet, highlightQuery, highlightBg, highlightFg) {
                    buildHighlightedAnnotatedString(
                        text = "待办命中：$matchingTodoSnippet",
                        query = highlightQuery,
                        highlightBg = highlightBg,
                        highlightFg = highlightFg,
                    )
                }
                Text(
                    text = annotatedTodo,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.tertiary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (noteWithTags.tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                TagChipRow(tags = noteWithTags.tags)
            }

            Spacer(Modifier.height(12.dp))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = metadataSegments.joinToString(" · "),
                    modifier = Modifier.align(Alignment.CenterVertically),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (totalTodos > 0) {
                    NoteMetadataBadge("待办 $completedTodos/$totalTodos")
                }
                if (imageCount > 0) {
                    NoteMetadataBadge("图片 $imageCount")
                }
                if (pendingReminder != null && !note.isTrashed) {
                    val badgeBg = if (isReminderOverdue) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.tertiaryContainer
                    }
                    val badgeFg = if (isReminderOverdue) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onTertiaryContainer
                    }
                    Surface(
                        modifier = Modifier.align(Alignment.CenterVertically),
                        shape = MemoPillShape,
                        color = badgeBg,
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.NotificationsNone,
                                contentDescription = null,
                                modifier = Modifier.size(12.dp),
                                tint = badgeFg,
                            )
                            val repeatTag = if (note.repeatRule != ReminderRepeatRule.NONE) {
                                " · ${note.repeatRule.label}"
                            } else {
                                ""
                            }
                            Text(
                                text = (if (isReminderOverdue) "提醒已过期" else formatCompactTime(pendingReminder)) + repeatTag,
                                style = MaterialTheme.typography.labelMedium,
                                color = badgeFg,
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
private fun NoteMetadataBadge(label: String) {
    val animeStyle = LocalAnimeStyle.current
    Surface(
        shape = MemoPillShape,
        color = if (animeStyle.enabled) {
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.78f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (animeStyle.enabled) {
            BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f))
        } else {
            null
        },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (animeStyle.enabled) {
                MaterialTheme.colorScheme.onSecondaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun TagSection(
    tags: List<TagEntity>,
    onManage: () -> Unit,
    readOnly: Boolean = false,
) {
    val hasAppBackground = LocalHasAppBackground.current
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MemoCardShape)
            .clickable(enabled = !readOnly, onClick = onManage),
        shape = MemoCardShape,
        color = if (hasAppBackground) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Tag,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = "标签",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (!readOnly) {
                    TextButton(onClick = onManage, shape = MemoPillShape) {
                        Text(if (tags.isEmpty()) "添加" else "管理")
                    }
                }
            }
            if (tags.isEmpty()) {
                Text(
                    text = "未分类",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                TagChipRow(tags = tags)
            }
        }
    }
}

/**
 * 纯文字极简标签胶囊（零 Emoji），以轻盈柔底呈现分类信息。
 */
@Composable
fun TagChipRow(tags: List<TagEntity>) {
    val animeStyle = LocalAnimeStyle.current
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        tags.forEach { tag ->
            Surface(
                shape = MemoPillShape,
                color = if (animeStyle.enabled) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                },
                border = if (animeStyle.enabled) {
                    BorderStroke(0.5.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                } else {
                    null
                },
            ) {
                Text(
                    text = "# ${tag.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (animeStyle.enabled) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
fun ReminderSummary(
    reminderAt: Long?,
    reminderDone: Boolean,
    onClick: () -> Unit,
    readOnly: Boolean = false,
    repeatRule: ReminderRepeatRule = ReminderRepeatRule.NONE,
) {
    val hasAppBackground = LocalHasAppBackground.current
    val reminderColor = when {
        reminderAt == null || reminderDone -> MaterialTheme.colorScheme.onSurfaceVariant
        reminderAt < System.currentTimeMillis() -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.tertiary
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MemoCardShape)
            .clickable(enabled = !readOnly, onClick = onClick),
        shape = MemoCardShape,
        color = if (hasAppBackground) {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.NotificationsNone,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = reminderColor,
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "提醒",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                val repeatSuffix = if (repeatRule != ReminderRepeatRule.NONE) " · ${repeatRule.label}" else ""
                Text(
                    text = when {
                        reminderAt == null -> "未设置"
                        reminderDone -> "已提醒 · ${formatFullTime(reminderAt)}$repeatSuffix"
                        else -> "${formatFullTime(reminderAt)}$repeatSuffix"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = reminderColor,
                )
            }
        }
    }
}

/**
 * 极简待办行组件：使用无重框 BasicTextField + 300ms 本地防抖同步回 Room，
 * 既保证中文输入法组合不丢字，又让待办清单呈现纸面清单般的纯净质感。
 */
@Composable
fun TodoRow(
    todo: TodoItemEntity,
    onTextChange: (String) -> Unit,
    onCheckedChange: (Boolean) -> Unit,
    onDelete: () -> Unit,
    canMoveUp: Boolean = false,
    canMoveDown: Boolean = false,
    onMoveUp: (() -> Unit)? = null,
    onMoveDown: (() -> Unit)? = null,
    onAddNext: (() -> Unit)? = null,
    readOnly: Boolean = false,
    allowCheckboxToggle: Boolean = !readOnly,
) {
    var localText by remember(todo.id) { mutableStateOf(todo.text) }
    var lastCommittedText by remember(todo.id) { mutableStateOf(todo.text) }
    var deleted by remember(todo.id) { mutableStateOf(false) }
    val latestOnTextChangeState = remember(todo.id) { mutableStateOf(onTextChange) }.apply {
        value = onTextChange
    }

    fun flushPendingText() {
        if (!deleted && localText != lastCommittedText) {
            lastCommittedText = localText
            latestOnTextChangeState.value(localText)
        }
    }

    LaunchedEffect(todo.id, todo.text) {
        if (todo.text != lastCommittedText && localText == lastCommittedText) {
            localText = todo.text
            lastCommittedText = todo.text
        }
    }

    LaunchedEffect(todo.id, localText) {
        if (deleted || localText == lastCommittedText) return@LaunchedEffect
        delay(300L)
        flushPendingText()
    }

    DisposableEffect(todo.id) {
        onDispose {
            flushPendingText()
        }
    }

    val todoTextStyle = MaterialTheme.typography.bodyLarge.copy(
        textDecoration = if (todo.isDone) TextDecoration.LineThrough else TextDecoration.None,
        color = if (todo.isDone) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurface
        },
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .padding(vertical = 2.dp),
        ) {
            Checkbox(
                checked = todo.isDone,
                onCheckedChange = if (allowCheckboxToggle) {
                    { checked ->
                        flushPendingText()
                        onCheckedChange(checked)
                    }
                } else {
                    null
                },
                colors = CheckboxDefaults.colors(
                    checkedColor = MaterialTheme.colorScheme.primary,
                    checkmarkColor = MaterialTheme.colorScheme.onPrimary,
                    uncheckedColor = MaterialTheme.colorScheme.outline,
                ),
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (readOnly) {
                    Text(
                        text = localText.ifEmpty { "待办事项" },
                        style = if (localText.isEmpty()) {
                            MaterialTheme.typography.bodyLarge.copy(
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            todoTextStyle
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    if (localText.isEmpty()) {
                        Text(
                            text = "待办事项",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    BasicTextField(
                        value = localText,
                        onValueChange = { localText = it },
                        readOnly = false,
                        singleLine = true,
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        keyboardOptions = KeyboardOptions(
                            imeAction = if (onAddNext != null) ImeAction.Next else ImeAction.Done,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = {
                                flushPendingText()
                                onAddNext?.invoke()
                            },
                            onDone = {
                                flushPendingText()
                                defaultKeyboardAction(ImeAction.Done)
                            },
                        ),
                        textStyle = todoTextStyle,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            if (!readOnly && onMoveUp != null && onMoveDown != null && (canMoveUp || canMoveDown)) {
                IconButton(
                    onClick = {
                        flushPendingText()
                        onMoveUp()
                    },
                    enabled = canMoveUp,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowUp,
                        contentDescription = "上移待办",
                        modifier = Modifier.size(18.dp),
                        tint = if (canMoveUp) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    )
                }
                IconButton(
                    onClick = {
                        flushPendingText()
                        onMoveDown()
                    },
                    enabled = canMoveDown,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = "下移待办",
                        modifier = Modifier.size(18.dp),
                        tint = if (canMoveDown) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.outlineVariant
                        },
                    )
                }
            }
            if (!readOnly) {
                IconButton(
                    onClick = {
                        deleted = true
                        onDelete()
                    },
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "删除待办",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f),
            modifier = Modifier.padding(start = 48.dp),
        )
    }
}
