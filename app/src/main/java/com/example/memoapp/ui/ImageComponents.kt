package com.example.memoapp.ui

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteImageFiles
import java.io.File
import java.io.FileInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun ImageSection(
    images: List<NoteImageEntity>,
    onAddImage: () -> Unit,
    onDeleteImage: (NoteImageEntity) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        MetadataRow(
            label = "图片",
            value = if (images.isEmpty()) "还没有添加图片" else "${images.size} 张",
            actionLabel = "添加",
            onClick = onAddImage,
        )
        if (images.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(images, key = { it.id }) { image ->
                    NoteImagePreview(
                        image = image,
                        onDelete = { onDeleteImage(image) },
                    )
                }
            }
        }
    }
}

@Composable
fun MetadataRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(enabled = onClick != null, onClick = { onClick?.invoke() })
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        if (actionLabel != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun NoteImagePreview(
    image: NoteImageEntity,
    onDelete: () -> Unit,
) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(initialValue = null, image.uri) {
        value = withContext(Dispatchers.IO) {
            decodeImageBitmap(context, image.uri, maxDimension = 480)
        }
    }

    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(MemoInputShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        if (bitmap == null) {
            Text(
                text = "图片无法打开",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(6.dp),
            )
        } else {
            Image(
                bitmap = requireNotNull(bitmap),
                contentDescription = "备忘录图片",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(28.dp),
        ) {
            Icon(
                Icons.Default.Close,
                contentDescription = "删除图片",
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

internal suspend fun copyImageToNoteFolder(context: Context, noteId: Long, source: Uri): String =
    withContext(Dispatchers.IO) {
        val imageDir = File(context.filesDir, "note_images").apply { mkdirs() }
        val target = File(imageDir, "note_${noteId}_${System.currentTimeMillis()}.image")
        try {
            context.contentResolver.openInputStream(source).use { input ->
                requireNotNull(input) { "无法打开所选图片" }
                target.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        } catch (error: Exception) {
            target.delete()
            throw error
        }
        Uri.fromFile(target).toString()
    }

internal fun deleteLocalImageFile(uriString: String) {
    NoteImageFiles.delete(uriString)
}

internal fun decodeImageBitmap(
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
            uri.path?.let { FileInputStream(File(it)) }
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
