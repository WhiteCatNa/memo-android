package com.example.memoapp.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.exifinterface.media.ExifInterface
import com.example.memoapp.data.ExifTransform
import com.example.memoapp.data.ImageTransformHelper
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.ui.theme.LocalHasAppBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream

private const val DEFAULT_PREVIEW_MAX_DIMENSION = 1600
private const val FULLSCREEN_MAX_DIMENSION = 2400

private sealed interface ImageLoadState {
    data object Loading : ImageLoadState
    data class Loaded(val bitmap: ImageBitmap) : ImageLoadState
    data object Failed : ImageLoadState
}

@Composable
fun ImageSection(
    images: List<NoteImageEntity>,
    onAddImage: () -> Unit,
    onDeleteImage: (NoteImageEntity) -> Unit,
    readOnly: Boolean = false,
    onQuickAnalyze: ((String) -> Unit)? = null,
) {
    val hasAppBackground = LocalHasAppBackground.current
    var previewImageUri by remember { mutableStateOf<String?>(null) }

    previewImageUri?.let { uri ->
        FullScreenImageDialog(
            uriString = uri,
            onDismiss = { previewImageUri = null },
            onQuickAnalyze = onQuickAnalyze?.let { handler ->
                {
                    previewImageUri = null
                    handler(uri)
                }
            },
        )
    }

    Surface(
        modifier = Modifier.fillMaxWidth(),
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
                    TextButton(onClick = onAddImage, shape = MemoPillShape) {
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    var loadState by remember(image.uri) {
        val cached = MemoBitmapCache.get(image.uri, DEFAULT_PREVIEW_MAX_DIMENSION)
        mutableStateOf<ImageLoadState>(
            if (cached != null) ImageLoadState.Loaded(cached) else ImageLoadState.Loading,
        )
    }
    LaunchedEffect(image.uri) {
        val cached = MemoBitmapCache.get(image.uri, DEFAULT_PREVIEW_MAX_DIMENSION)
        if (cached != null) {
            loadState = ImageLoadState.Loaded(cached)
            return@LaunchedEffect
        }
        loadState = ImageLoadState.Loading
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                decodeImageBitmap(context, image.uri, DEFAULT_PREVIEW_MAX_DIMENSION)
            }.getOrNull()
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
fun FullScreenImageDialog(
    uriString: String,
    onDismiss: () -> Unit,
    onQuickAnalyze: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    var loadState by remember(uriString) {
        val cached = MemoBitmapCache.get(uriString, FULLSCREEN_MAX_DIMENSION)
        mutableStateOf<ImageLoadState>(
            if (cached != null) ImageLoadState.Loaded(cached) else ImageLoadState.Loading,
        )
    }
    var scale by remember(uriString) { mutableFloatStateOf(1f) }
    var offset by remember(uriString) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    fun clampOffset(rawOffset: Offset, currentScale: Float): Offset {
        if (currentScale <= 1.02f || containerSize == IntSize.Zero) return Offset.Zero
        val maxX = ((containerSize.width * (currentScale - 1f)) / 2f).coerceAtLeast(0f)
        val maxY = ((containerSize.height * (currentScale - 1f)) / 2f).coerceAtLeast(0f)
        return Offset(
            x = rawOffset.x.coerceIn(-maxX, maxX),
            y = rawOffset.y.coerceIn(-maxY, maxY),
        )
    }

    val transformableState = rememberTransformableState { zoomChange, panChange, _ ->
        val nextScale = (scale * zoomChange).coerceIn(1f, 4f)
        scale = nextScale
        offset = if (nextScale <= 1.02f) {
            Offset.Zero
        } else {
            clampOffset(offset + panChange, nextScale)
        }
    }

    LaunchedEffect(uriString) {
        val cached = MemoBitmapCache.get(uriString, FULLSCREEN_MAX_DIMENSION)
        if (cached != null) {
            loadState = ImageLoadState.Loaded(cached)
            return@LaunchedEffect
        }
        loadState = ImageLoadState.Loading
        val decoded = withContext(Dispatchers.IO) {
            runCatching { decodeImageBitmap(context, uriString, maxDimension = FULLSCREEN_MAX_DIMENSION) }.getOrNull()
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
                .onSizeChanged { containerSize = it }
                .pointerInput(uriString) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.05f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                                offset = Offset.Zero
                            }
                        },
                        onTap = {
                            if (scale <= 1.02f) {
                                onDismiss()
                            }
                        },
                    )
                },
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
                            .transformable(state = transformableState)
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offset.x
                                translationY = offset.y
                            }
                            .padding(16.dp),
                        contentScale = ContentScale.Fit,
                    )
                    if (scale <= 1.02f) {
                        Text(
                            text = "双指缩放 · 双击放大",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.68f),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 24.dp),
                        )
                    }
                }
                ImageLoadState.Failed -> {
                    Text(text = "图片无法读取", color = Color.White)
                }
            }
            if (onQuickAnalyze != null) {
                Surface(
                    onClick = onQuickAnalyze,
                    shape = MemoPillShape,
                    color = Color.Black.copy(alpha = 0.52f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(16.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = Color.White,
                        )
                        Text(
                            text = "AI 识图",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                    }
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

private object MemoBitmapCache {
    private const val MAX_CACHE_KB = 24 * 1024
    private val cache = object : LruCache<String, ImageBitmap>(MAX_CACHE_KB) {
        override fun sizeOf(key: String, value: ImageBitmap): Int =
            ((value.width * value.height * 4L) / 1024L).toInt().coerceAtLeast(1)
    }

    fun get(uriString: String, maxDimension: Int): ImageBitmap? =
        cache.get("$uriString#$maxDimension")

    fun put(uriString: String, maxDimension: Int, bitmap: ImageBitmap) {
        cache.put("$uriString#$maxDimension", bitmap)
    }
}

private fun decodeImageBitmap(
    context: Context,
    uriString: String,
    maxDimension: Int = DEFAULT_PREVIEW_MAX_DIMENSION,
): ImageBitmap? {
    MemoBitmapCache.get(uriString, maxDimension)?.let { return it }

    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    openImageStream(context, uriString)?.use {
        BitmapFactory.decodeStream(it, null, bounds)
    }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val sampleSize = ImageTransformHelper.calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
    val exifOrientation = readExifOrientation(context, uriString)
    val options = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    val rawBitmap = openImageStream(context, uriString)?.use {
        BitmapFactory.decodeStream(it, null, options)
    } ?: return null

    val transform = ImageTransformHelper.computeExifTransform(exifOrientation)
    val orientedBitmap = applyExifTransform(rawBitmap, transform)
    val imageBitmap = orientedBitmap.asImageBitmap()
    MemoBitmapCache.put(uriString, maxDimension, imageBitmap)
    return imageBitmap
}

private fun readExifOrientation(context: Context, uriString: String): Int =
    runCatching {
        openImageStream(context, uriString)?.use { stream ->
            ExifInterface(stream).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
        } ?: ExifInterface.ORIENTATION_NORMAL
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

private fun applyExifTransform(bitmap: Bitmap, transform: ExifTransform): Bitmap {
    if (transform == ExifTransform()) return bitmap
    val matrix = Matrix().apply {
        if (transform.flipHorizontal) {
            postScale(-1f, 1f)
        }
        if (transform.rotationDegrees != 0f) {
            postRotate(transform.rotationDegrees)
        }
    }
    val transformed = runCatching {
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }.getOrNull() ?: return bitmap
    if (transformed !== bitmap) {
        bitmap.recycle()
    }
    return transformed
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
