package com.example.memoapp.ui.dialogs

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.FontScaleMode
import com.example.memoapp.data.ImageOptimizationResult
import com.example.memoapp.data.ImageStorageStats
import com.example.memoapp.data.ImageTransformHelper
import com.example.memoapp.data.ThemeMode
import com.example.memoapp.ui.components.MemoCompactInputShape
import com.example.memoapp.ui.components.MemoDialogShape
import com.example.memoapp.ui.components.drawableResOrNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AppearanceDialog(
    themeMode: ThemeMode,
    fontScaleMode: FontScaleMode,
    backgroundSettings: BackgroundSettings = BackgroundSettings(preset = BackgroundPreset.DEFAULT),
    onSelectThemeMode: (ThemeMode) -> Unit,
    onSelectFontScaleMode: (FontScaleMode) -> Unit,
    onSelectBackgroundPreset: (BackgroundPreset) -> Unit = {},
    onPickCustomWallpaper: () -> Unit = {},
    onChangeScrimAlpha: (Float) -> Unit = {},
    onToggleAnimeAccent: (Boolean) -> Unit = {},
    onInspectStorageStats: (((ImageStorageStats) -> Unit) -> Unit)? = null,
    onOptimizeStorage: (((ImageOptimizationResult) -> Unit, (Throwable) -> Unit) -> Job)? = null,
    onDismiss: () -> Unit,
) {
    var storageStats by remember { mutableStateOf<ImageStorageStats?>(null) }
    var isOptimizingStorage by remember { mutableStateOf(false) }

    LaunchedEffect(onInspectStorageStats) {
        onInspectStorageStats?.invoke { stats ->
            storageStats = stats
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = MemoDialogShape,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("外观与背景") },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "二次元背景与壁纸",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    BackgroundPreset.entries.chunked(3).forEach { rowPresets ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectableGroup(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            rowPresets.forEach { preset ->
                                val selected = preset == backgroundSettings.preset
                                BackgroundPresetChip(
                                    preset = preset,
                                    customImagePath = backgroundSettings.customImagePath,
                                    selected = selected,
                                    onClick = {
                                        if (preset == BackgroundPreset.CUSTOM_IMAGE &&
                                            backgroundSettings.customImagePath.isBlank()
                                        ) {
                                            onPickCustomWallpaper()
                                        } else {
                                            onSelectBackgroundPreset(preset)
                                        }
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }

                    OutlinedButton(
                        onClick = onPickCustomWallpaper,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(Modifier.size(6.dp))
                        Text(
                            text = if (backgroundSettings.customImagePath.isNotBlank()) {
                                "更换相册自定义壁纸"
                            } else {
                                "从相册选择自定义壁纸"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }

                    if (backgroundSettings.preset != BackgroundPreset.DEFAULT) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = "背景柔化（保证文字清晰）",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = "${(backgroundSettings.scrimAlpha * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            Slider(
                                value = backgroundSettings.scrimAlpha,
                                onValueChange = onChangeScrimAlpha,
                                valueRange = BackgroundSettings.MIN_SCRIM_ALPHA..BackgroundSettings.MAX_SCRIM_ALPHA,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(
                                    text = "全局二次元风格（主题配色与流光卡片）",
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "随所选壁纸联动替换全站配色、流光卡片、渐变按钮与星光点缀",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = backgroundSettings.animeAccentEnabled,
                                onCheckedChange = onToggleAnimeAccent,
                            )
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "主题配色",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ThemeMode.entries.forEach { option ->
                            OptionChip(
                                label = option.label,
                                selected = option == themeMode,
                                onClick = { onSelectThemeMode(option) },
                                modifier = Modifier.weight(1f),
                                preview = { ThemeSample(option) },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "阅读字号",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FontScaleMode.entries.forEach { option ->
                            OptionChip(
                                label = option.label,
                                selected = option == fontScaleMode,
                                onClick = { onSelectFontScaleMode(option) },
                                modifier = Modifier.weight(1f),
                                preview = {
                                    Text("白猫手帐", fontSize = (14f * option.scale).sp)
                                },
                            )
                        }
                    }
                }

                val stats = storageStats
                if (onOptimizeStorage != null && stats != null) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "图片存储瘦身",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MemoCompactInputShape,
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                val totalMb = String.format(Locale.getDefault(), "%.1f", stats.totalBytes / (1024f * 1024f))
                                Text(
                                    text = if (stats.fileCount == 0) {
                                        "当前暂无本地笔记图片附件"
                                    } else if (stats.oversizedCount > 0) {
                                        "共 ${stats.fileCount} 张图片（${totalMb} MB），其中 ${stats.oversizedCount} 张大图可安全压缩"
                                    } else {
                                        "共 ${stats.fileCount} 张图片（${totalMb} MB），体积状态良好"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                if (stats.oversizedCount > 0) {
                                    OutlinedButton(
                                        onClick = {
                                            isOptimizingStorage = true
                                            onOptimizeStorage(
                                                {
                                                    isOptimizingStorage = false
                                                    onInspectStorageStats?.invoke { refreshed ->
                                                        storageStats = refreshed
                                                    }
                                                },
                                                {
                                                    isOptimizingStorage = false
                                                },
                                            )
                                        },
                                        enabled = !isOptimizingStorage,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        if (isOptimizingStorage) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp,
                                            )
                                            Spacer(Modifier.size(6.dp))
                                            Text("正在压缩大图…")
                                        } else {
                                            Text("一键压缩历史大图")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("完成")
            }
        },
    )
}

@Composable
private fun BackgroundPresetChip(
    preset: BackgroundPreset,
    customImagePath: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var thumbBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(preset, customImagePath) {
        thumbBitmap = if (preset == BackgroundPreset.CUSTOM_IMAGE && customImagePath.isNotBlank()) {
            decodeThumbnailBitmap(customImagePath)
        } else {
            null
        }
    }

    Surface(
        modifier = modifier.selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        shape = MemoCompactInputShape,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainer),
                contentAlignment = Alignment.Center,
            ) {
                val resId = preset.drawableResOrNull()
                val loadedThumb = thumbBitmap
                when {
                    resId != null -> {
                        Image(
                            painter = painterResource(id = resId),
                            contentDescription = preset.label,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    preset == BackgroundPreset.CUSTOM_IMAGE && loadedThumb != null -> {
                        Image(
                            bitmap = loadedThumb,
                            contentDescription = preset.label,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    preset == BackgroundPreset.CUSTOM_IMAGE -> {
                        Icon(
                            imageVector = Icons.Outlined.PhotoLibrary,
                            contentDescription = preset.label,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    else -> {
                        Canvas(Modifier.fillMaxSize()) {
                            drawRect(Color(0xFFF6F4EF))
                            drawLine(
                                color = Color(0xFF8C867C),
                                start = Offset(size.width * 0.2f, size.height * 0.4f),
                                end = Offset(size.width * 0.8f, size.height * 0.4f),
                                strokeWidth = 1.dp.toPx(),
                            )
                            drawLine(
                                color = Color(0xFF8C867C),
                                start = Offset(size.width * 0.2f, size.height * 0.64f),
                                end = Offset(size.width * 0.62f, size.height * 0.64f),
                                strokeWidth = 1.dp.toPx(),
                            )
                        }
                    }
                }
            }
            Text(
                text = preset.label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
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
private fun OptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    preview: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier.selectable(selected, role = Role.RadioButton, onClick = onClick),
        shape = MemoCompactInputShape,
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.fillMaxWidth().heightIn(min = 32.dp), contentAlignment = Alignment.Center) { preview() }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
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
private fun ThemeSample(mode: ThemeMode) {
    Canvas(Modifier.fillMaxWidth(0.8f).height(26.dp)) {
        val paper = Color(0xFFF4F1EA)
        val ink = Color(0xFF34332F)
        val panels = if (mode == ThemeMode.SYSTEM) 2 else 1
        val width = size.width / panels
        repeat(panels) { index ->
            val dark = mode == ThemeMode.DARK || index == 1
            val x = index * width
            drawRect(if (dark) ink else paper, Offset(x, 0f), Size(width, size.height))
            val line = if (dark) paper else ink
            for (row in 1..2) {
                val y = size.height * row / 3
                drawLine(
                    line,
                    Offset(x + width * 0.14f, y),
                    Offset(x + width * (if (row == 1) 0.84f else 0.60f), y),
                    1.dp.toPx(),
                )
            }
        }
    }
}

private suspend fun decodeThumbnailBitmap(path: String): ImageBitmap? =
    withContext(Dispatchers.IO) {
        val file = File(path)
        if (!file.exists() || !file.isFile) return@withContext null
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val sampleSize = ImageTransformHelper.calculateInSampleSize(
                width = bounds.outWidth,
                height = bounds.outHeight,
                maxDimension = 240,
            )
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
        }.getOrNull()
    }
