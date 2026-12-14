package com.example.memoapp.ui.dialogs

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CameraAlt
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.data.ImageTransformHelper
import com.example.memoapp.ui.components.MemoCardShape
import com.example.memoapp.ui.components.MemoInputShape
import com.example.memoapp.ui.theme.LocalAnimeStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 拍照 / 相册 AI 识图建备忘录弹窗：
 * 选择现场拍照或相册图片，调用多模态 Vision 模型自动提取标题、正文、待办、标签与提醒，
 * 支持保存前核对编辑与一键附带原图附件。
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun VisionCaptureMemoSheet(
    aiSettings: AiSettings,
    onOpenSettings: () -> Unit,
    onExtractDraft: (Uri, String, (AiMemoDraft) -> Unit, (Throwable) -> Unit) -> Job,
    onSaveDraft: (AiMemoDraft, Uri?) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val animeStyle = LocalAnimeStyle.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var selectedUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var activeCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var savedCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraUriString by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingCameraFilePath by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedUri = remember(selectedUriString) { selectedUriString?.let(Uri::parse) }
    var previewBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    var hint by rememberSaveable { mutableStateOf("提取图片文字、待办清单并总结标题") }
    var attachOriginalImage by rememberSaveable { mutableStateOf(true) }
    var isAnalyzing by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var previewDraft by remember { mutableStateOf<AiMemoDraft?>(null) }

    fun deleteTempCameraFile(path: String?) {
        if (path.isNullOrBlank()) return
        runCatching {
            val cameraDir = File(context.cacheDir, "camera").canonicalFile
            val target = File(path).canonicalFile
            if (target.parentFile == cameraDir && target.isFile) {
                target.delete()
            }
        }
    }

    fun cleanupUnsavedTempCameraFiles() {
        val pendingPath = pendingCameraFilePath
        val activePath = activeCameraFilePath
        pendingCameraUriString = null
        pendingCameraFilePath = null
        activeCameraFilePath = null
        if (!pendingPath.isNullOrBlank() && pendingPath != savedCameraFilePath) {
            deleteTempCameraFile(pendingPath)
        }
        if (!activePath.isNullOrBlank() && activePath != pendingPath && activePath != savedCameraFilePath) {
            deleteTempCameraFile(activePath)
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val captured = pendingCameraUriString
        val capturedPath = pendingCameraFilePath
        pendingCameraUriString = null
        pendingCameraFilePath = null
        if (success && !captured.isNullOrBlank()) {
            val previousActivePath = activeCameraFilePath
            if (!previousActivePath.isNullOrBlank() &&
                previousActivePath != capturedPath &&
                previousActivePath != savedCameraFilePath
            ) {
                deleteTempCameraFile(previousActivePath)
            }
            activeCameraFilePath = capturedPath
            savedCameraFilePath = null
            selectedUriString = captured
            previewDraft = null
            errorMessage = null
        } else if (!capturedPath.isNullOrBlank()) {
            if (capturedPath != activeCameraFilePath && capturedPath != savedCameraFilePath) {
                deleteTempCameraFile(capturedPath)
            }
        }
    }

    val galleryLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent(),
    ) { uri ->
        if (uri != null) {
            val previousActivePath = activeCameraFilePath
            if (!previousActivePath.isNullOrBlank() && previousActivePath != savedCameraFilePath) {
                deleteTempCameraFile(previousActivePath)
            }
            activeCameraFilePath = null
            savedCameraFilePath = null
            selectedUriString = uri.toString()
            previewDraft = null
            errorMessage = null
        }
    }

    LaunchedEffect(selectedUri) {
        val uri = selectedUri
        if (uri == null) {
            previewBitmap = null
            return@LaunchedEffect
        }
        previewBitmap = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                val sampleSize = ImageTransformHelper.calculateInSampleSize(
                    width = bounds.outWidth,
                    height = bounds.outHeight,
                    maxDimension = 960,
                )
                val exifOrientation = runCatching {
                    context.contentResolver.openInputStream(uri)?.use { stream ->
                        ExifInterface(stream).getAttributeInt(
                            ExifInterface.TAG_ORIENTATION,
                            ExifInterface.ORIENTATION_NORMAL,
                        )
                    }
                }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                val raw = context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                } ?: return@runCatching null
                val transform = ImageTransformHelper.computeExifTransform(exifOrientation)
                val oriented = if (transform.rotationDegrees != 0f || transform.flipHorizontal) {
                    val matrix = Matrix().apply {
                        if (transform.flipHorizontal) postScale(-1f, 1f)
                        if (transform.rotationDegrees != 0f) postRotate(transform.rotationDegrees)
                    }
                    runCatching {
                        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
                    }.getOrNull()?.also { rotated ->
                        if (rotated !== raw) raw.recycle()
                    } ?: raw
                } else {
                    raw
                }
                oriented.asImageBitmap()
            }.getOrNull()
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeJob?.cancel()
            val activity = context.findActivity()
            val isPreservingStateForRecreation = activity != null && (
                activity.isChangingConfigurations ||
                    (!activity.isFinishing && !lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
                )
            if (!isPreservingStateForRecreation) {
                cleanupUnsavedTempCameraFiles()
            }
        }
    }

    fun launchCameraCapture() {
        val stalePendingPath = pendingCameraFilePath
        pendingCameraUriString = null
        pendingCameraFilePath = null
        if (!stalePendingPath.isNullOrBlank() &&
            stalePendingPath != activeCameraFilePath &&
            stalePendingPath != savedCameraFilePath
        ) {
            deleteTempCameraFile(stalePendingPath)
        }
        var createdPhotoFile: File? = null
        runCatching {
            val captureDir = File(context.cacheDir, "camera").apply { mkdirs() }
            val photoFile = File(captureDir, "vision_${System.currentTimeMillis()}.jpg")
            createdPhotoFile = photoFile
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile,
            )
            pendingCameraUriString = uri.toString()
            pendingCameraFilePath = photoFile.absolutePath
            cameraLauncher.launch(uri)
        }.onFailure { err ->
            pendingCameraUriString = null
            pendingCameraFilePath = null
            deleteTempCameraFile(createdPhotoFile?.absolutePath)
            errorMessage = err.message ?: "无法打开相机，请检查设备相机权限"
        }
    }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        focusedBorderColor = MaterialTheme.colorScheme.primary,
    )
    val hintPresets = remember {
        listOf(
            "提取文字、待办清单并总结标题",
            "整理施工现场/会议交底要点与待办",
            "提取题目重点与复习笔记",
        )
    }

    ModalBottomSheet(
        onDismissRequest = {
            activeJob?.cancel()
            cleanupUnsavedTempCameraFiles()
            onDismiss()
        },
        sheetState = sheetState,
        modifier = Modifier.statusBarsPadding(),
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { AiSheetHandle() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                    text = if (previewDraft == null) "白猫 AI · 拍照识图建笔记" else "核对识图结果",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                AiBadge(if (aiSettings.isVisionConfigured) "Vision 就绪" else "待配置")
                IconButton(onClick = onOpenSettings) {
                    Icon(Icons.Outlined.Settings, contentDescription = "AI 设置")
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            if (!aiSettings.isVisionConfigured) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MemoCardShape,
                    color = if (animeStyle.enabled) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "尚未配置 Vision 识图 API，可在设置中一键复用主模型密钥",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onOpenSettings) { Text("去配置") }
                    }
                }
            }

            val currentDraft = previewDraft
            if (currentDraft == null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedButton(
                        onClick = { launchCameraCapture() },
                        enabled = !isAnalyzing,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Outlined.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("拍照识图", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = { galleryLauncher.launch("image/*") },
                        enabled = !isAnalyzing,
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                    ) {
                        Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("从相册选图", maxLines = 1)
                    }
                }

                previewBitmap?.let { bmp ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MemoCardShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (animeStyle.enabled) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)
                            } else {
                                MaterialTheme.colorScheme.outlineVariant
                            },
                        ),
                    ) {
                        Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
                            Image(
                                bitmap = bmp,
                                contentDescription = "待识别图片预览",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(176.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                                contentScale = ContentScale.Crop,
                            )
                        }
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    hintPresets.forEach { preset ->
                        val selected = hint == preset
                        Surface(
                            modifier = Modifier.clickable { hint = preset },
                            shape = RoundedCornerShape(50),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                1.dp,
                                if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)
                                },
                            ),
                        ) {
                            Text(
                                text = preset,
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = hint,
                    onValueChange = { hint = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2,
                    shape = MemoInputShape,
                    label = { Text("识图指令（可选）") },
                    colors = fieldColors,
                )

                errorMessage?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                Button(
                    onClick = {
                        val uri = selectedUri ?: return@Button
                        if (!aiSettings.isVisionConfigured) {
                            onOpenSettings()
                            return@Button
                        }
                        errorMessage = null
                        isAnalyzing = true
                        activeJob?.cancel()
                        activeJob = onExtractDraft(
                            uri,
                            hint,
                            { generated ->
                                isAnalyzing = false
                                activeJob = null
                                previewDraft = generated
                            },
                            { err ->
                                isAnalyzing = false
                                activeJob = null
                                errorMessage = err.message ?: "识图分析失败，请检查配置"
                            },
                        )
                    },
                    enabled = selectedUri != null && !isAnalyzing,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    if (isAnalyzing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text("正在识图并整理成笔记…")
                    } else {
                        Text(if (selectedUri == null) "请先拍照或选图" else "开始 AI 识图")
                    }
                }
            } else {
                DraftPreviewCard(
                    draft = currentDraft,
                    onUpdateDraft = { previewDraft = it },
                    confirmLabel = "保存为备忘录",
                    onConfirm = {
                        val attachUri = if (attachOriginalImage) selectedUri else null
                        savedCameraFilePath = if (attachUri != null) activeCameraFilePath else null
                        onSaveDraft(currentDraft, attachUri)
                    },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "同时将原图作为附件保存",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Switch(
                        checked = attachOriginalImage,
                        onCheckedChange = { attachOriginalImage = it },
                    )
                }
                TextButton(
                    onClick = {
                        savedCameraFilePath = null
                        previewDraft = null
                    },
                    modifier = Modifier.align(Alignment.End),
                ) {
                    Text("重新识别")
                }
            }

            Spacer(Modifier.height(4.dp))
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
