package com.example.memoapp.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteWithTags
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

private sealed interface ImageLoadState {
    data object Loading : ImageLoadState
    data class Loaded(val bitmap: ImageBitmap) : ImageLoadState
    data object Failed : ImageLoadState
}

/**
 * 极简无重框搜索胶囊：以柔和底色与 1dp 细描边替代厚重 OutlinedTextField。
 */
@Composable
fun MinimalSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "搜索标题、正文或待办",
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp),
        shape = MemoPillShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = { onQueryChange("") },
                    modifier = Modifier.size(28.dp),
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
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteRow(
    noteWithTags: NoteWithTags,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    compact: Boolean = false,
) {
    val note = noteWithTags.note
    val totalTodos = noteWithTags.todos.size
    val completedTodos = remember(noteWithTags.todos) { noteWithTags.todos.count { it.isDone } }
    val imageCount = noteWithTags.images.size
    val metadataSegments = remember(note, totalTodos, completedTodos, imageCount) {
        buildList {
            if (note.deletedAt != null) {
                add("删除于 ${formatShortTime(note.deletedAt)}")
            } else {
                add(formatShortTime(note.updatedAt))
            }
            if (totalTodos > 0) {
                add("待办 $completedTodos/$totalTodos")
            }
            if (imageCount > 0) {
                add("图片 $imageCount")
            }
            note.reminderAt?.let { reminderTime ->
                add(if (note.reminderDone) "已提醒" else "提醒 ${formatShortTime(reminderTime)}")
            }
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MemoCardShape)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (note.isPinned && !note.isTrashed) {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.75f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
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
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = note.title.ifBlank { "无标题" },
                    style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    color = if (note.title.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = if (compact) 2 else 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }

            if (note.body.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = note.body,
                    style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (compact) 4 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            if (noteWithTags.tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                TagChipRow(tags = noteWithTags.tags)
            }

            Spacer(Modifier.height(12.dp))
            Text(
                text = metadataSegments.joinToString(" · "),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                maxLines = if (compact) 2 else 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ImageSection(
    images: List<NoteImageEntity>,
    onAddImage: () -> Unit,
    onDeleteImage: (NoteImageEntity) -> Unit,
    readOnly: Boolean = false,
) {
    var previewImageUri by remember { mutableStateOf<String?>(null) }

    previewImageUri?.let { uri ->
        FullScreenImageDialog(
            uriString = uri,
            onDismiss = { previewImageUri = null },
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Image,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = if (images.isEmpty()) "图片" else "图片 · ${images.size}",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                if (!readOnly) {
                    TextButton(onClick = onAddImage) {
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
            if (images.isEmpty()) {
                Text(
                    text = "暂无图片附件",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                )
            } else {
                images.forEach { image ->
                    NoteImagePreview(
                        image = image,
                        readOnly = readOnly,
                        onPreview = { previewImageUri = image.uri },
                        onDelete = { onDeleteImage(image) },
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteImagePreview(
    image: NoteImageEntity,
    readOnly: Boolean,
    onPreview: () -> Unit,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    var loadState by remember(image.uri) { mutableStateOf<ImageLoadState>(ImageLoadState.Loading) }
    LaunchedEffect(image.uri) {
        loadState = ImageLoadState.Loading
        val decoded = withContext(Dispatchers.IO) {
            runCatching { decodeImageBitmap(context, image.uri) }.getOrNull()
        }
        loadState = if (decoded != null) ImageLoadState.Loaded(decoded) else ImageLoadState.Failed
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .height(188.dp)
            .clip(MemoCompactInputShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .clickable(enabled = loadState is ImageLoadState.Loaded, onClick = onPreview),
    ) {
        when (val state = loadState) {
            ImageLoadState.Loading -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(24.dp),
                    strokeWidth = 2.dp,
                )
            }
            is ImageLoadState.Loaded -> {
                Image(
                    bitmap = state.bitmap,
                    contentDescription = "备忘录图片，点击全屏查看",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            }
            ImageLoadState.Failed -> {
                Text(
                    text = "图片无法读取",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        if (!readOnly) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(30.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onDelete),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.56f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "删除图片",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FullScreenImageDialog(
    uriString: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    var loadState by remember(uriString) { mutableStateOf<ImageLoadState>(ImageLoadState.Loading) }
    LaunchedEffect(uriString) {
        loadState = ImageLoadState.Loading
        val decoded = withContext(Dispatchers.IO) {
            runCatching { decodeImageBitmap(context, uriString, maxDimension = 2400) }.getOrNull()
        }
        loadState = if (decoded != null) ImageLoadState.Loaded(decoded) else ImageLoadState.Failed
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            when (val state = loadState) {
                ImageLoadState.Loading -> CircularProgressIndicator(color = Color.White, strokeWidth = 2.dp)
                is ImageLoadState.Loaded -> {
                    Image(
                        bitmap = state.bitmap,
                        contentDescription = "全屏图片预览",
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp),
                        contentScale = ContentScale.Fit,
                    )
                }
                ImageLoadState.Failed -> {
                    Text(text = "图片无法读取", color = Color.White)
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "关闭预览",
                    tint = Color.White,
                )
            }
        }
    }
}

@Composable
fun TagSection(
    tags: List<TagEntity>,
    onManage: () -> Unit,
    readOnly: Boolean = false,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MemoCardShape)
            .clickable(enabled = !readOnly, onClick = onManage),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surface,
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
                    TextButton(onClick = onManage) {
                        Text(if (tags.isEmpty()) "添加" else "管理")
                    }
                }
            }
            if (tags.isEmpty()) {
                Text(
                    text = "未分类",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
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
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        tags.forEach { tag ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            ) {
                Text(
                    text = "# ${tag.name}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
) {
    val isActiveReminder = reminderAt != null && !reminderDone
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MemoCardShape)
            .clickable(enabled = !readOnly, onClick = onClick),
        shape = MemoCardShape,
        color = MaterialTheme.colorScheme.surface,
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
                tint = if (isActiveReminder) {
                    MaterialTheme.colorScheme.tertiary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "提醒",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = when {
                        reminderAt == null -> "未设置"
                        reminderDone -> "已提醒 · ${formatFullTime(reminderAt)}"
                        else -> formatFullTime(reminderAt)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (isActiveReminder) {
                        MaterialTheme.colorScheme.tertiary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f)
                    },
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
) {
    var localText by remember(todo.id) { mutableStateOf(todo.text) }
    var lastCommittedText by remember(todo.id) { mutableStateOf(todo.text) }
    val latestOnTextChange by rememberUpdatedState(onTextChange)

    LaunchedEffect(todo.id, todo.text) {
        if (todo.text != lastCommittedText && localText == lastCommittedText) {
            localText = todo.text
            lastCommittedText = todo.text
        }
    }

    LaunchedEffect(todo.id, localText) {
        if (localText == lastCommittedText) return@LaunchedEffect
        delay(300L)
        lastCommittedText = localText
        latestOnTextChange(localText)
    }

    DisposableEffect(todo.id) {
        onDispose {
            if (localText != lastCommittedText) {
                lastCommittedText = localText
                latestOnTextChange(localText)
            }
        }
    }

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
                onCheckedChange = if (readOnly) null else onCheckedChange,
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
                if (localText.isEmpty()) {
                    Text(
                        text = "待办事项",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                    )
                }
                BasicTextField(
                    value = localText,
                    onValueChange = { if (!readOnly) localText = it },
                    readOnly = readOnly,
                    singleLine = true,
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    keyboardOptions = KeyboardOptions(
                        imeAction = if (onAddNext != null && !readOnly) ImeAction.Next else ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = {
                            if (localText != lastCommittedText) {
                                lastCommittedText = localText
                                latestOnTextChange(localText)
                            }
                            onAddNext?.invoke()
                        },
                    ),
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 16.sp,
                        lineHeight = 23.sp,
                        textDecoration = if (todo.isDone) TextDecoration.LineThrough else TextDecoration.None,
                        color = if (todo.isDone) {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (!readOnly && onMoveUp != null && onMoveDown != null && (canMoveUp || canMoveDown)) {
                IconButton(
                    onClick = onMoveUp,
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
                    onClick = onMoveDown,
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
                    onClick = onDelete,
                    modifier = Modifier.size(34.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "删除待办",
                        modifier = Modifier.size(16.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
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

private fun decodeImageBitmap(
    context: Context,
    uriString: String,
    maxDimension: Int = 1600,
): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openImageStream(context, uriString)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val sampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return openImageStream(context, uriString)?.use {
        BitmapFactory.decodeStream(it, null, options)
    }?.asImageBitmap()
}

private fun openImageStream(context: Context, uriString: String) =
    Uri.parse(uriString).let { uri ->
        if (uri.scheme == "file") {
            uri.path?.let { path ->
                val file = File(path)
                if (file.exists()) FileInputStream(file) else null
            }
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }

private fun calculateInSampleSize(width: Int, height: Int, maxDimension: Int): Int {
    var sampleSize = 1
    while (width / sampleSize > maxDimension || height / sampleSize > maxDimension) {
        sampleSize *= 2
    }
    return sampleSize
}
