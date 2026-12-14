package com.example.memoapp.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.BackupAppearance
import com.example.memoapp.data.BackupExportResult
import com.example.memoapp.data.BackupImportResult
import com.example.memoapp.data.FontScaleMode
import com.example.memoapp.data.MemoBackupArchive
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.ThemeMode
import com.example.memoapp.data.suspendRunCatching
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * 备份导入导出（JSON / `.zip` 完整归档含壁纸恢复）与多模态识图图片预处理协调器。
 */
internal class MemoBackupAndMediaCoordinator(
    private val scope: CoroutineScope,
    private val repository: MemoRepository,
    private val aiMemoService: AiMemoService,
    private val getAiSettings: () -> AiSettings,
    private val getTags: () -> List<TagEntity>,
    private val getBackgroundSettings: () -> BackgroundSettings,
    private val getThemeMode: () -> ThemeMode,
    private val getFontScaleMode: () -> FontScaleMode,
    private val takeCurrentPendingDraft: () -> PendingNoteDraft?,
    private val applyRestoredTheme: (ThemeMode) -> Unit,
    private val applyRestoredFontScale: (FontScaleMode) -> Unit,
    private val applyRestoredBackground: (BackgroundSettings) -> Unit,
) {
    fun exportBackupJson(
        onSuccess: (String) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        val draft = takeCurrentPendingDraft()
        scope.launch {
            suspendRunCatching {
                if (draft != null) {
                    repository.updateNoteContent(draft.noteId, draft.title, draft.body)
                }
                withContext(Dispatchers.IO) {
                    repository.exportBackupJson()
                }
            }
                .onSuccess(onSuccess)
                .onFailure(onError)
        }
    }

    fun importBackupJson(
        json: String,
        onSuccess: (BackupImportResult) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        val draft = takeCurrentPendingDraft()
        scope.launch {
            suspendRunCatching {
                if (draft != null) {
                    repository.updateNoteContent(draft.noteId, draft.title, draft.body)
                }
                withContext(Dispatchers.IO) {
                    repository.importBackupJson(json)
                }
            }
                .onSuccess(onSuccess)
                .onFailure(onError)
        }
    }

    fun exportBackupArchive(
        openOutputStream: () -> OutputStream?,
        onSuccess: (BackupExportResult) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        val draft = takeCurrentPendingDraft()
        val bg = getBackgroundSettings()
        val theme = getThemeMode()
        val scale = getFontScaleMode()
        scope.launch {
            suspendRunCatching {
                if (draft != null) {
                    repository.updateNoteContent(draft.noteId, draft.title, draft.body)
                }
                withContext(Dispatchers.IO) {
                    val customWallpaperBytes = if (
                        bg.preset == BackgroundPreset.CUSTOM_IMAGE &&
                        bg.customImagePath.isNotBlank()
                    ) {
                        suspendRunCatching {
                            val file = File(bg.customImagePath)
                            if (file.isFile && file.length() in 1L..MemoBackupArchive.MAX_SINGLE_IMAGE_BYTES) {
                                file.readBytes()
                            } else {
                                null
                            }
                        }.getOrNull()
                    } else {
                        null
                    }
                    val backupAppearance = BackupAppearance(
                        themeMode = theme.name,
                        fontScaleMode = scale.name,
                        preset = bg.preset.name,
                        scrimAlpha = bg.scrimAlpha,
                        animeAccentEnabled = bg.animeAccentEnabled,
                        customAccentArgb = bg.customAccentArgb,
                        customSecondaryArgb = bg.customSecondaryArgb,
                        customWallpaperArchivePath = if (customWallpaperBytes != null) MemoBackupArchive.WALLPAPER_ENTRY else null,
                    )
                    val stream = openOutputStream() ?: error("无法写入目标文件")
                    stream.use { output ->
                        repository.exportBackupArchive(
                            output = output,
                            appearance = backupAppearance,
                            customWallpaperBytes = customWallpaperBytes,
                        )
                    }
                }
            }
                .onSuccess(onSuccess)
                .onFailure(onError)
        }
    }

    fun importBackupStream(
        openInputStream: () -> InputStream?,
        wallpaperSaver: (suspend (ByteArray) -> String)? = null,
        onSuccess: (BackupImportResult) -> Unit,
        onError: (Throwable) -> Unit,
    ) {
        val draft = takeCurrentPendingDraft()
        scope.launch {
            suspendRunCatching {
                if (draft != null) {
                    repository.updateNoteContent(draft.noteId, draft.title, draft.body)
                }
                withContext(Dispatchers.IO) {
                    val stream = openInputStream() ?: error("无法打开所选备份文件")
                    stream.use { input ->
                        repository.importBackupStream(input) { app, wallpaperBytes ->
                            val restoredTheme = ThemeMode.entries.firstOrNull { it.name == app.themeMode }
                            val restoredScale = FontScaleMode.entries.firstOrNull { it.name == app.fontScaleMode }
                            val restoredPreset = BackgroundPreset.entries.firstOrNull { it.name == app.preset }
                            val savedWallpaperPath = if (wallpaperBytes != null && wallpaperSaver != null) {
                                suspendRunCatching { wallpaperSaver(wallpaperBytes) }.getOrNull().orEmpty()
                            } else {
                                ""
                            }
                            withContext(Dispatchers.Main.immediate) {
                                if (restoredTheme != null) applyRestoredTheme(restoredTheme)
                                if (restoredScale != null) applyRestoredFontScale(restoredScale)
                                if (restoredPreset != null) {
                                    val currentBg = getBackgroundSettings()
                                    val finalPreset = if (
                                        restoredPreset == BackgroundPreset.CUSTOM_IMAGE &&
                                        savedWallpaperPath.isBlank()
                                    ) {
                                        BackgroundPreset.ANIME_SAKURA
                                    } else {
                                        restoredPreset
                                    }
                                    applyRestoredBackground(
                                        currentBg.copy(
                                            preset = finalPreset,
                                            customImagePath = savedWallpaperPath.ifBlank {
                                                if (finalPreset == BackgroundPreset.CUSTOM_IMAGE) {
                                                    currentBg.customImagePath
                                                } else {
                                                    ""
                                                }
                                            },
                                            scrimAlpha = app.scrimAlpha,
                                            animeAccentEnabled = app.animeAccentEnabled,
                                            customAccentArgb = app.customAccentArgb,
                                            customSecondaryArgb = app.customSecondaryArgb,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
            }
                .onSuccess(onSuccess)
                .onFailure(onError)
        }
    }

    fun extractMemoDraftFromImageUri(
        context: Context,
        imageUri: Uri,
        hint: String = "",
        onSuccess: (AiMemoDraft) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = getAiSettings()
        val existingTagNames = getTags().map { it.name }
        val appContext = context.applicationContext
        return launchAsync(
            block = {
                val rawBytes = withContext(Dispatchers.IO) {
                    appContext.contentResolver.openInputStream(imageUri)?.use { stream ->
                        readStreamBounded(stream, MAX_RAW_VISION_INPUT_BYTES)
                    }
                } ?: error("无法读取所选图片")
                val (preparedBytes, mimeType) = withContext(Dispatchers.Default) {
                    prepareImageForVision(rawBytes)
                }
                aiMemoService.extractMemoDraftFromImage(
                    imageBytes = preparedBytes,
                    mimeType = mimeType,
                    hint = hint,
                    existingTagNames = existingTagNames,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    fun analyzeNoteImageAi(
        imageUri: String,
        prompt: String = "",
        onSuccess: (String) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job {
        val currentSettings = getAiSettings()
        return launchAsync(
            block = {
                val rawBytes = withContext(Dispatchers.IO) {
                    repository.readNoteImageBytes(imageUri)
                } ?: error("无法读取该图片文件")
                val (preparedBytes, mimeType) = withContext(Dispatchers.Default) {
                    prepareImageForVision(rawBytes)
                }
                aiMemoService.analyzeImageBytes(
                    imageBytes = preparedBytes,
                    mimeType = mimeType,
                    prompt = prompt,
                    settings = currentSettings,
                )
            },
            onSuccess = onSuccess,
            onError = onError,
        )
    }

    private fun <T> launchAsync(
        block: suspend () -> T,
        onSuccess: (T) -> Unit,
        onError: (Throwable) -> Unit,
    ): Job = scope.launch {
        try {
            onSuccess(block())
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            onError(t)
        }
    }

    private fun prepareImageForVision(rawBytes: ByteArray): Pair<ByteArray, String> {
        val isPng = rawBytes.size >= 4 &&
            rawBytes[0] == 0x89.toByte() &&
            rawBytes[1] == 0x50.toByte() &&
            rawBytes[2] == 0x4E.toByte() &&
            rawBytes[3] == 0x47.toByte()
        val defaultMime = if (isPng) "image/png" else "image/jpeg"
        if (rawBytes.size <= MAX_DIRECT_VISION_BYTES) {
            return rawBytes to defaultMime
        }

        val compressed = runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sampleSize = 1
            val maxSide = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxSide / sampleSize > MAX_VISION_IMAGE_DIMENSION) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
                ?: return@runCatching null
            try {
                ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                    out.toByteArray()
                }
            } finally {
                bitmap.recycle()
            }
        }.getOrNull()

        return if (compressed != null && compressed.isNotEmpty()) {
            compressed to "image/jpeg"
        } else {
            rawBytes to defaultMime
        }
    }

    private fun readStreamBounded(stream: InputStream, maxBytes: Int): ByteArray {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            require(total <= maxBytes) { "图片体积超过 25MB 上限，请选择较小的图片" }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }

    companion object {
        private const val MAX_DIRECT_VISION_BYTES = 2 * 1024 * 1024
        private const val MAX_RAW_VISION_INPUT_BYTES = 25 * 1024 * 1024
        private const val MAX_VISION_IMAGE_DIMENSION = 1600
    }
}
