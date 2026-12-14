package com.example.memoapp.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.exifinterface.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.UUID

data class ImageStorageStats(
    val fileCount: Int = 0,
    val totalBytes: Long = 0L,
    val oversizedCount: Int = 0,
    val oversizedBytes: Long = 0L,
)

data class ImageOptimizationResult(
    val compressedCount: Int = 0,
    val bytesSaved: Long = 0L,
    val totalBytesAfter: Long = 0L,
)

/**
 * 笔记图片本地存储抽象，统一管理应用私有目录下的图片复制与清理，
 * 同时便于在 JVM 单元测试中替换为内存桩实现。
 */
interface NoteImageStorage {
    suspend fun copyFromUri(noteId: Long, sourceUri: String): String
    suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String
    suspend fun deleteFile(uriString: String)
    suspend fun deleteFiles(uriStrings: List<String>)
    suspend fun imageExists(uriString: String): Boolean = readImageBytes(uriString) != null
    suspend fun readImageBytes(uriString: String): ByteArray? = null
    suspend fun saveImageBytes(noteId: Long, bytes: ByteArray): String = "file:///noop/note_${noteId}.image"
    suspend fun inspectStorageStats(): ImageStorageStats = ImageStorageStats()
    suspend fun optimizeOversizedImages(): ImageOptimizationResult = ImageOptimizationResult()
}

/**
 * 默认空实现，用于不涉及真实文件 IO 的测试或向后兼容场景。
 */
object NoOpNoteImageStorage : NoteImageStorage {
    override suspend fun copyFromUri(noteId: Long, sourceUri: String): String = sourceUri
    override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String = existingUri
    override suspend fun deleteFile(uriString: String) = Unit
    override suspend fun deleteFiles(uriStrings: List<String>) = Unit
}

/**
 * 基于应用私有目录 `files/note_images/` 的本地图片存储实现。
 * 所有文件读写都在 IO 线程池完成，并在删除前校验目录边界防止越界误删。
 */
class AndroidNoteImageStorage(
    context: Context,
) : NoteImageStorage {
    private val appContext = context.applicationContext
    private val imageDir: File
        get() = File(appContext.filesDir, IMAGE_DIR_NAME).apply { mkdirs() }

    override suspend fun copyFromUri(noteId: Long, sourceUri: String): String =
        withContext(Dispatchers.IO) {
            val parsedUri = Uri.parse(sourceUri)
            // 使用时间戳 + UUID 短码避免同毫秒连续导入图片时覆盖旧文件
            val uniqueSuffix = UUID.randomUUID().toString().substring(0, 8)
            val target = File(imageDir, "note_${noteId}_${System.currentTimeMillis()}_$uniqueSuffix.image")
            try {
                appContext.contentResolver.openInputStream(parsedUri).use { input ->
                    requireNotNull(input) { "无法打开所选图片" }
                    target.outputStream().use { output ->
                        copyStreamWithLimit(
                            input = input,
                            output = output,
                            maxBytes = MAX_IMPORT_IMAGE_BYTES,
                        )
                    }
                }
                if (target.length() <= 0L) {
                    throw IllegalArgumentException("所选图片内容为空")
                }
                if (target.length() > AUTO_COMPRESS_NEW_IMPORT_BYTES) {
                    compressImageFileInPlace(target)
                }
                Uri.fromFile(target).toString()
            } catch (t: Throwable) {
                if (target.exists()) {
                    target.delete()
                }
                throw t
            }
        }

    override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String =
        withContext(Dispatchers.IO) {
            val trimmedUri = existingUri.trim()
            val parsed = runCatching { Uri.parse(trimmedUri) }.getOrNull()
            if (parsed?.scheme.equals("file", ignoreCase = true)) {
                val sourceFile = resolveManagedFile(trimmedUri)
                    ?: throw IllegalArgumentException("禁止复制非受管目录的图片文件")
                val target = copyManagedSourceFile(
                    imageDir = imageDir,
                    targetNoteId = targetNoteId,
                    sourceFile = sourceFile,
                    maxBytes = MAX_IMPORT_IMAGE_BYTES,
                )
                return@withContext Uri.fromFile(target).toString()
            }
            // 非 file 协议（如 android.resource://）保留原 URI
            existingUri
        }

    override suspend fun deleteFile(uriString: String) {
        withContext(Dispatchers.IO) {
            deleteSingleInternal(uriString)
        }
    }

    override suspend fun deleteFiles(uriStrings: List<String>) {
        if (uriStrings.isEmpty()) return
        withContext(Dispatchers.IO) {
            uriStrings.forEach { deleteSingleInternal(it) }
        }
    }

    override suspend fun imageExists(uriString: String): Boolean =
        withContext(Dispatchers.IO) {
            val target = resolveManagedFile(uriString) ?: return@withContext false
            target.exists() && target.isFile && target.length() in 1L..MemoBackupCodec.MAX_BACKUP_BYTES
        }

    override suspend fun readImageBytes(uriString: String): ByteArray? =
        withContext(Dispatchers.IO) {
            val target = resolveManagedFile(uriString) ?: return@withContext null
            if (!target.exists() || !target.isFile) return@withContext null
            val size = target.length()
            if (size <= 0L || size > MemoBackupCodec.MAX_BACKUP_BYTES) return@withContext null
            runCatching { target.readBytes() }.getOrNull()
        }

    override suspend fun saveImageBytes(noteId: Long, bytes: ByteArray): String =
        withContext(Dispatchers.IO) {
            validateImageBytesForSave(bytes) { data ->
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
                bounds.outWidth to bounds.outHeight
            }
            val uniqueSuffix = UUID.randomUUID().toString().substring(0, 8)
            val target = File(imageDir, "note_${noteId}_${System.currentTimeMillis()}_$uniqueSuffix.image")
            try {
                target.writeBytes(bytes)
                Uri.fromFile(target).toString()
            } catch (t: Throwable) {
                if (target.exists()) {
                    target.delete()
                }
                throw t
            }
        }

    override suspend fun inspectStorageStats(): ImageStorageStats =
        withContext(Dispatchers.IO) {
            val files = imageDir.listFiles()?.filter { it.isFile && it.name.endsWith(".image") }.orEmpty()
            var totalBytes = 0L
            var oversizedCount = 0
            var oversizedBytes = 0L
            files.forEach { file ->
                val len = file.length().coerceAtLeast(0L)
                totalBytes += len
                if (len > OVERSIZED_THRESHOLD_BYTES) {
                    oversizedCount++
                    oversizedBytes += len
                }
            }
            ImageStorageStats(
                fileCount = files.size,
                totalBytes = totalBytes,
                oversizedCount = oversizedCount,
                oversizedBytes = oversizedBytes,
            )
        }

    override suspend fun optimizeOversizedImages(): ImageOptimizationResult =
        withContext(Dispatchers.IO) {
            val files = imageDir.listFiles()?.filter { it.isFile && it.name.endsWith(".image") }.orEmpty()
            var compressedCount = 0
            var bytesSaved = 0L
            var totalAfter = 0L
            files.forEach { file ->
                val before = file.length().coerceAtLeast(0L)
                if (before > OVERSIZED_THRESHOLD_BYTES) {
                    val saved = compressImageFileInPlace(file)
                    if (saved > 0L) {
                        compressedCount++
                        bytesSaved += saved
                    }
                }
                totalAfter += file.length().coerceAtLeast(0L)
            }
            ImageOptimizationResult(
                compressedCount = compressedCount,
                bytesSaved = bytesSaved,
                totalBytesAfter = totalAfter,
            )
        }

    private fun compressImageFileInPlace(target: File): Long {
        val before = target.length()
        if (before <= 0L) return 0L
        val tempFile = File(target.parentFile, "${target.name}.tmp")
        var bitmap: Bitmap? = null
        var rotated: Bitmap? = null
        return try {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(target.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return 0L

            val sampleSize = ImageTransformHelper.calculateInSampleSize(
                width = bounds.outWidth,
                height = bounds.outHeight,
                maxDimension = MAX_OPTIMIZED_DIMENSION,
            )
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            bitmap = BitmapFactory.decodeFile(target.absolutePath, decodeOpts) ?: return 0L

            val exifOrientation = runCatching {
                ExifInterface(target.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL,
                )
            }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
            val transform = ImageTransformHelper.computeExifTransform(exifOrientation)

            val outputBitmap = if (transform.rotationDegrees != 0f || transform.flipHorizontal) {
                val matrix = Matrix().apply {
                    if (transform.flipHorizontal) postScale(-1f, 1f)
                    if (transform.rotationDegrees != 0f) postRotate(transform.rotationDegrees)
                }
                Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
                    rotated = it
                }
            } else {
                bitmap
            }

            val compressedOk = tempFile.outputStream().use { out ->
                outputBitmap.compress(Bitmap.CompressFormat.JPEG, OPTIMIZED_JPEG_QUALITY, out)
            }
            finalizeCompressedTempFile(
                target = target,
                tempFile = tempFile,
                beforeSize = before,
                compressedOk = compressedOk,
            )
        } catch (_: Throwable) {
            tempFile.delete()
            0L
        } finally {
            if (rotated != null && rotated !== bitmap) rotated?.recycle()
            bitmap?.recycle()
            if (tempFile.exists()) tempFile.delete()
        }
    }

    private fun resolveManagedFile(uriString: String): File? {
        val trimmed = uriString.trim()
        val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return null
        if (!uri.scheme.equals("file", ignoreCase = true)) return null
        if (!uri.authority.isNullOrEmpty()) return null
        val path = uri.path ?: return null
        return resolveManagedFileFromPath(imageDir, path)
    }

    private fun deleteSingleInternal(uriString: String) {
        val target = resolveManagedFile(uriString) ?: return
        if (target.exists()) {
            target.delete()
        }
    }

    companion object {
        const val IMAGE_DIR_NAME = "note_images"
        const val OVERSIZED_THRESHOLD_BYTES = 1_500_000L
        const val MAX_IMPORT_IMAGE_BYTES = 25L * 1024L * 1024L
        private const val AUTO_COMPRESS_NEW_IMPORT_BYTES = 2_000_000L
        private const val MAX_OPTIMIZED_DIMENSION = 1920
        private const val OPTIMIZED_JPEG_QUALITY = 85

        internal fun resolveManagedFileFromPath(imageDir: File, rawPath: String): File? {
            if (rawPath.isBlank()) return null
            val target = File(rawPath)
            // 安全校验：仅允许访问应用私有 note_images 目录下的文件（canonicalPath 同时防 .. 与符号链接越界）
            val canonicalDir = runCatching { imageDir.canonicalPath }.getOrNull() ?: return null
            val canonicalTarget = runCatching { target.canonicalPath }.getOrNull() ?: return null
            val dirPrefix = if (canonicalDir.endsWith(File.separator)) {
                canonicalDir
            } else {
                canonicalDir + File.separator
            }
            if (!canonicalTarget.startsWith(dirPrefix)) return null
            return File(canonicalTarget)
        }

        internal fun copyStreamWithLimit(
            input: InputStream,
            output: OutputStream,
            maxBytes: Long = MAX_IMPORT_IMAGE_BYTES,
            exceedMessage: String = "图片超过 25MB 上限，无法导入",
        ): Long {
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            var total = 0L
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException(exceedMessage)
                }
                output.write(buffer, 0, read)
            }
            output.flush()
            return total
        }

        internal fun copyManagedSourceFile(
            imageDir: File,
            targetNoteId: Long,
            sourceFile: File,
            maxBytes: Long = MAX_IMPORT_IMAGE_BYTES,
        ): File {
            val verifiedSource = resolveManagedFileFromPath(imageDir, sourceFile.path)
                ?: throw IllegalArgumentException("禁止复制非受管目录的图片文件")
            if (!verifiedSource.exists() || !verifiedSource.isFile) {
                throw IllegalArgumentException("源图片文件不存在")
            }
            val uniqueSuffix = UUID.randomUUID().toString().substring(0, 8)
            val target = File(
                imageDir,
                "note_${targetNoteId}_${System.currentTimeMillis()}_$uniqueSuffix.image",
            )
            try {
                verifiedSource.inputStream().use { input ->
                    target.outputStream().use { output ->
                        copyStreamWithLimit(
                            input = input,
                            output = output,
                            maxBytes = maxBytes,
                        )
                    }
                }
                return target
            } catch (t: Throwable) {
                if (target.exists()) {
                    target.delete()
                }
                throw t
            }
        }

        internal fun validateImageBytesForSave(
            bytes: ByteArray,
            maxBytes: Int = MemoBackupCodec.MAX_BACKUP_BYTES,
            decodeBounds: (ByteArray) -> Pair<Int, Int>,
        ) {
            require(bytes.isNotEmpty()) { "图片数据为空" }
            require(bytes.size <= maxBytes) { "图片超过 20MB 上限" }
            val (width, height) = decodeBounds(bytes)
            require(width > 0 && height > 0) { "图片格式损坏或不受支持" }
        }

        internal fun finalizeCompressedTempFile(
            target: File,
            tempFile: File,
            beforeSize: Long,
            compressedOk: Boolean,
        ): Long {
            if (!compressedOk) {
                tempFile.delete()
                return 0L
            }
            val after = tempFile.length()
            return if (after in 1 until beforeSize) {
                if (tempFile.renameTo(target)) {
                    beforeSize - after
                } else {
                    tempFile.copyTo(target, overwrite = true)
                    tempFile.delete()
                    (beforeSize - target.length()).coerceAtLeast(0L)
                }
            } else {
                tempFile.delete()
                0L
            }
        }
    }
}
