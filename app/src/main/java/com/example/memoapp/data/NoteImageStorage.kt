package com.example.memoapp.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

/**
 * 笔记图片本地存储抽象，统一管理应用私有目录下的图片复制与清理，
 * 同时便于在 JVM 单元测试中替换为内存桩实现。
 */
interface NoteImageStorage {
    suspend fun copyFromUri(noteId: Long, sourceUri: String): String
    suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String
    suspend fun deleteFile(uriString: String)
    suspend fun deleteFiles(uriStrings: List<String>)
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
                        input.copyTo(output)
                    }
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
            val parsed = runCatching { Uri.parse(existingUri) }.getOrNull()
            if (parsed?.scheme == "file" && !parsed.path.isNullOrBlank()) {
                val sourceFile = File(parsed.path!!)
                if (sourceFile.exists()) {
                    val uniqueSuffix = UUID.randomUUID().toString().substring(0, 8)
                    val target = File(
                        imageDir,
                        "note_${targetNoteId}_${System.currentTimeMillis()}_$uniqueSuffix.image",
                    )
                    sourceFile.copyTo(target, overwrite = false)
                    return@withContext Uri.fromFile(target).toString()
                }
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

    private fun deleteSingleInternal(uriString: String) {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return
        if (uri.scheme != "file") return
        val path = uri.path ?: return
        val target = File(path)
        // 安全校验：仅允许删除应用私有 note_images 目录下的文件
        val canonicalDir = runCatching { imageDir.canonicalPath }.getOrNull() ?: return
        val canonicalTarget = runCatching { target.canonicalPath }.getOrNull() ?: return
        if (canonicalTarget.startsWith(canonicalDir + File.separator) && target.exists()) {
            target.delete()
        }
    }

    companion object {
        const val IMAGE_DIR_NAME = "note_images"
    }
}
