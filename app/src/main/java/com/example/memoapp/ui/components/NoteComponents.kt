package com.example.memoapp.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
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

@Composable
fun EmptyState(hasQuery: Boolean, filterTitle: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.fillMaxSize(),
    ) {
        Text(
            text = if (hasQuery) "没有找到匹配的备忘录" else "$filterTitle 还没有备忘录",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun NoteRow(
    noteWithTags: NoteWithTags,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
) {
    val note = noteWithTags.note
    val totalTodos = noteWithTags.todos.size
    val completedTodos = remember(noteWithTags.todos) { noteWithTags.todos.count { it.isDone } }
    val imageCount = noteWithTags.images.size

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
        ),
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (note.isPinned) {
                    Icon(
                        Icons.Filled.PushPin,
                        contentDescription = "已置顶",
                        modifier = Modifier.size(18.dp),
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = note.title.ifBlank { "无标题备忘录" },
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 28.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (note.body.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = note.body,
                    style = MaterialTheme.typography.bodyLarge,
                    lineHeight = 24.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (noteWithTags.tags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                TagChipRow(tags = noteWithTags.tags)
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "编辑于 ${formatShortTime(note.updatedAt)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (totalTodos > 0) {
                    Text(
                        text = "待办 $completedTodos/$totalTodos",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (completedTodos == totalTodos) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.secondary
                        },
                    )
                }
                if (imageCount > 0) {
                    Text(
                        text = "图片 $imageCount",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
                note.reminderAt?.let { reminderTime ->
                    Text(
                        text = if (note.reminderDone) {
                            "已提醒 ${formatShortTime(reminderTime)}"
                        } else {
                            "提醒 ${formatShortTime(reminderTime)}"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = if (note.reminderDone) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            }
        }
    }
}

@Composable
fun ImageSection(
    images: List<NoteImageEntity>,
    onAddImage: () -> Unit,
    onDeleteImage: (NoteImageEntity) -> Unit,
) {
    var previewImageUri by remember { mutableStateOf<String?>(null) }

    previewImageUri?.let { uri ->
        FullScreenImageDialog(
            uriString = uri,
            onDismiss = { previewImageUri = null },
        )
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoBodyInputShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (images.isEmpty()) "图片" else "图片 (${images.size})",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onAddImage) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Text("添加图片")
                }
            }
            if (images.isEmpty()) {
                Text(
                    text = "还没有添加图片",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                images.forEach { image ->
                    NoteImagePreview(
                        image = image,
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

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MemoBodyInputShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
        ),
    ) {
        Column {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
                    .clickable(enabled = loadState is ImageLoadState.Loaded, onClick = onPreview),
            ) {
                when (val state = loadState) {
                    ImageLoadState.Loading -> {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp))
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
                            text = "图片无法打开",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = null)
                    Text("删除图片")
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
                .background(Color.Black.copy(alpha = 0.92f))
                .clickable(onClick = onDismiss),
            contentAlignment = Alignment.Center,
        ) {
            when (val state = loadState) {
                ImageLoadState.Loading -> CircularProgressIndicator(color = Color.White)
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
                    Text(text = "图片无法打开", color = Color.White)
                }
            }
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(16.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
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
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onManage),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.84f),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(Icons.AutoMirrored.Filled.Label, contentDescription = null)
                Text(
                    text = "标签",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onManage) {
                    Text(if (tags.isEmpty()) "添加" else "管理")
                }
            }
            if (tags.isEmpty()) {
                Text(
                    text = "未分类",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                TagChipRow(tags = tags)
            }
        }
    }
}

@Composable
fun TagChipRow(tags: List<TagEntity>) {
    Row(
        modifier = Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        tags.forEach { tag ->
            AssistChip(
                onClick = {},
                label = { Text("${tag.icon} ${tag.name}") },
            )
        }
    }
}

@Composable
fun ReminderSummary(
    reminderAt: Long?,
    reminderDone: Boolean,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.84f),
        ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Default.Alarm,
                contentDescription = null,
                tint = if (reminderAt != null && !reminderDone) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            Column(Modifier.weight(1f)) {
                Text("提醒", style = MaterialTheme.typography.titleSmall)
                Text(
                    text = when {
                        reminderAt == null -> "未设置"
                        reminderDone -> "已提醒：${formatFullTime(reminderAt)}"
                        else -> formatFullTime(reminderAt)
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    lineHeight = 24.sp,
                    color = if (reminderAt != null && !reminderDone) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

/**
 * 待办行组件：使用本地文本缓冲 + 300ms 防抖同步回 Room，
 * 避免中文输入法（IME）组合期间因数据库异步回流导致丢字或光标跳动；
 * 组件离开组合树时自动刷入最后一次未落盘修改。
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

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Checkbox(
            checked = todo.isDone,
            onCheckedChange = onCheckedChange,
        )
        OutlinedTextField(
            value = localText,
            onValueChange = { localText = it },
            modifier = Modifier
                .weight(1f)
                .heightIn(min = 60.dp),
            singleLine = true,
            shape = MemoInputShape,
            placeholder = { Text("待办事项") },
            keyboardOptions = KeyboardOptions(
                imeAction = if (onAddNext != null) ImeAction.Next else ImeAction.Done,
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
                fontSize = 17.sp,
                lineHeight = 24.sp,
                textDecoration = if (todo.isDone) TextDecoration.LineThrough else TextDecoration.None,
                color = if (todo.isDone) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            ),
        )
        if (onMoveUp != null && onMoveDown != null && (canMoveUp || canMoveDown)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(
                    onClick = onMoveUp,
                    enabled = canMoveUp,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowUp,
                        contentDescription = "上移待办",
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = onMoveDown,
                    enabled = canMoveDown,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "下移待办",
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Default.Delete, contentDescription = "删除待办")
        }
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
