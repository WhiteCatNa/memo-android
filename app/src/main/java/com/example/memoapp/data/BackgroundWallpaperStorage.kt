package com.example.memoapp.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 相册自定义背景壁纸安全导入工具：
 * 自动读取 EXIF 旋转信息、下采样至合理尺寸并清理旧壁纸文件。
 */
object BackgroundWallpaperStorage {
    private const val WALLPAPER_DIR_NAME = "backgrounds"
    private const val MAX_WALLPAPER_DIM = 1600
    private const val JPEG_QUALITY = 86

    suspend fun importWallpaperFromUri(
        context: Context,
        sourceUri: Uri,
    ): String = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        appContext.contentResolver.openInputStream(sourceUri).use { stream ->
            requireNotNull(stream) { "无法读取所选壁纸图片" }
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val sampleSize = ImageTransformHelper.calculateInSampleSize(
            width = boundsOpts.outWidth,
            height = boundsOpts.outHeight,
            maxDimension = MAX_WALLPAPER_DIM,
        )

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = appContext.contentResolver.openInputStream(sourceUri).use { stream ->
            requireNotNull(stream) { "无法解码所选壁纸图片" }
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: error("图片格式不受支持")

        val exifOrientation = runCatching {
            appContext.contentResolver.openInputStream(sourceUri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL

        val transform = ImageTransformHelper.computeExifTransform(exifOrientation)
        val oriented = if (transform.rotationDegrees != 0f || transform.flipHorizontal) {
            val matrix = Matrix().apply {
                if (transform.flipHorizontal) postScale(-1f, 1f)
                if (transform.rotationDegrees != 0f) postRotate(transform.rotationDegrees)
            }
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }

        val dir = File(appContext.filesDir, WALLPAPER_DIR_NAME).apply { mkdirs() }
        val target = File(dir, "bg_${System.currentTimeMillis()}.jpg")
        try {
            target.outputStream().use { out ->
                oriented.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)
            }
        } finally {
            oriented.recycle()
        }

        // 仅保留最新一张自定义背景，防止私有目录冗余膨胀
        dir.listFiles()?.forEach { old ->
            if (old.isFile && old.absolutePath != target.absolutePath) {
                old.delete()
            }
        }
        target.absolutePath
    }

    /**
     * 将备份归档中的自定义壁纸字节还原到私有目录 `files/backgrounds/`，供导入 `.zip` 备份时无缝恢复。
     */
    suspend fun saveWallpaperBytes(
        context: Context,
        bytes: ByteArray,
    ): String = withContext(Dispatchers.IO) {
        val dir = File(context.applicationContext.filesDir, WALLPAPER_DIR_NAME).apply { mkdirs() }
        val target = File(dir, "bg_${System.currentTimeMillis()}.jpg")
        target.writeBytes(bytes)
        dir.listFiles()?.forEach { old ->
            if (old.isFile && old.absolutePath != target.absolutePath) {
                old.delete()
            }
        }
        target.absolutePath
    }
}
