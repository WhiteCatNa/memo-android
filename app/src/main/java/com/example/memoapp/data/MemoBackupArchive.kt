package com.example.memoapp.data

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.nio.file.Files
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ParsedBackupArchive(
    val document: MemoBackupDocument,
    val imageBytesByPath: Map<String, ByteArray>,
    val customWallpaperBytes: ByteArray? = null,
)

/**
 * 磁盘暂存版备份归档读取句柄：
 * - ZIP 中的图片与壁纸条目在流式校验时直接落盘到临时目录，避免在堆内存中同时缓存最高 200MB 二进制导致 OOM；
 * - 调用方通过 [use] 按需逐张读取非重复笔记引用的图片，关闭后自动清理全部临时文件。
 */
class StagedBackupArchive internal constructor(
    val document: MemoBackupDocument,
    private val stagingDir: File?,
    private val imageFilesByPath: Map<String, File>,
    private val customWallpaperFile: File? = null,
) : Closeable {
    val imagePaths: Set<String>
        get() = imageFilesByPath.keys

    fun readImageBytes(archivePath: String): ByteArray? {
        val file = imageFilesByPath[archivePath] ?: return null
        if (!file.isFile) return null
        return file.readBytes()
    }

    fun readCustomWallpaperBytes(): ByteArray? {
        val file = customWallpaperFile ?: return null
        if (!file.isFile) return null
        val bytes = file.readBytes()
        return bytes.takeIf { it.isNotEmpty() }
    }

    internal fun toParsedBackupArchive(): ParsedBackupArchive {
        val imageBytes = linkedMapOf<String, ByteArray>()
        imageFilesByPath.forEach { (path, file) ->
            if (file.isFile) {
                imageBytes[path] = file.readBytes()
            }
        }
        return ParsedBackupArchive(
            document = document,
            imageBytesByPath = imageBytes,
            customWallpaperBytes = readCustomWallpaperBytes(),
        )
    }

    override fun close() {
        stagingDir?.let { dir ->
            runCatching { dir.deleteRecursively() }
        }
    }
}

/**
 * 完整备份归档读写器：
 * - 导出为包含 `backup.json`、`images/` 与可选 `wallpaper/custom.jpg` 的标准 ZIP 归档；
 * - 导入时自动探测流头魔数，同时兼容新版 `.zip` 完整备份与旧版纯 `.json` 备份；
 * - 严格校验压缩包条目路径（防止 Zip Slip）及解压字节上限（防止 Zip 炸弹）。
 */
object MemoBackupArchive {
    const val MANIFEST_ENTRY = "backup.json"
    const val IMAGES_PREFIX = "images/"
    const val WALLPAPER_ENTRY = "wallpaper/custom.jpg"
    const val MAX_SINGLE_IMAGE_BYTES = 20 * 1024 * 1024
    const val MAX_TOTAL_UNCOMPRESSED_BYTES = 200 * 1024 * 1024
    const val MAX_ARCHIVE_ENTRIES = 2000

    suspend fun writeArchive(
        output: OutputStream,
        document: MemoBackupDocument,
        customWallpaperBytes: ByteArray? = null,
        imageBytesProvider: suspend (String) -> ByteArray?,
    ) {
        val uniqueArchivePaths = document.notes
            .flatMap { it.images }
            .map { it.archivePath }
            .distinct()

        ZipOutputStream(output).use { zipOut ->
            zipOut.putNextEntry(ZipEntry(MANIFEST_ENTRY))
            zipOut.write(MemoBackupCodec.encode(document).toByteArray(Charsets.UTF_8))
            zipOut.closeEntry()

            for (archivePath in uniqueArchivePaths) {
                require(isValidImageArchivePath(archivePath)) { "无效的归档图片路径：$archivePath" }
                val bytes = imageBytesProvider(archivePath) ?: continue
                zipOut.putNextEntry(ZipEntry(archivePath))
                zipOut.write(bytes)
                zipOut.closeEntry()
            }
            if (customWallpaperBytes != null && customWallpaperBytes.isNotEmpty()) {
                zipOut.putNextEntry(ZipEntry(WALLPAPER_ENTRY))
                zipOut.write(customWallpaperBytes)
                zipOut.closeEntry()
            }
            zipOut.finish()
        }
    }

    fun readArchiveOrJson(input: InputStream): ParsedBackupArchive =
        readArchiveOrJsonStaged(input).use { staged ->
            staged.toParsedBackupArchive()
        }

    fun readArchiveOrJsonStaged(
        input: InputStream,
        tempDir: File? = null,
    ): StagedBackupArchive {
        val pushback = PushbackInputStream(input, 4)
        val header = ByteArray(4)
        var headerLen = 0
        while (headerLen < 4) {
            val read = pushback.read(header, headerLen, 4 - headerLen)
            if (read <= 0) break
            headerLen += read
        }
        if (headerLen > 0) {
            pushback.unread(header, 0, headerLen)
        }

        return if (isZipHeader(header, headerLen)) {
            readZipArchiveStaged(pushback, tempDir)
        } else {
            val jsonBytes = readBoundedBytes(
                stream = pushback,
                maxBytes = MemoBackupCodec.MAX_BACKUP_BYTES,
                exceedMessage = "备份文件超过 20MB 上限，无法导入",
            )
            val document = MemoBackupCodec.decode(jsonBytes.toString(Charsets.UTF_8))
            StagedBackupArchive(
                document = document,
                stagingDir = null,
                imageFilesByPath = emptyMap(),
                customWallpaperFile = null,
            )
        }
    }

    private fun readZipArchiveStaged(
        input: InputStream,
        tempDir: File?,
    ): StagedBackupArchive {
        val stagingDir = createStagingDirectory(tempDir)
        var manifestFile: File? = null
        val stagedImageFiles = linkedMapOf<String, File>()
        var customWallpaperFile: File? = null
        var entryCount = 0
        var totalBytes = 0L
        var stagedFileSeq = 0

        try {
            ZipInputStream(input).use { zipIn ->
                while (true) {
                    val entry = zipIn.nextEntry ?: break
                    entryCount++
                    require(entryCount <= MAX_ARCHIVE_ENTRIES) { "备份归档条目数量超过上限（$MAX_ARCHIVE_ENTRIES）" }

                    val name = entry.name
                    if (entry.isDirectory) {
                        require(isValidDirectoryPath(name)) { "备份归档包含非法目录路径：$name" }
                        // 目录条目在标准 ZIP 中不得携带有效负载；直接调用 closeEntry() 会无上限解压并丢弃流数据，易遭目录型 Zip 炸弹攻击
                        if (zipIn.read() != -1) {
                            throw IllegalArgumentException("备份归档目录条目包含非法数据：$name")
                        }
                        zipIn.closeEntry()
                        continue
                    }

                    when {
                        name == MANIFEST_ENTRY -> {
                            require(manifestFile == null) { "备份归档包含重复的清单文件：$MANIFEST_ENTRY" }
                            val remainingBudget = (MAX_TOTAL_UNCOMPRESSED_BYTES.toLong() - totalBytes)
                                .coerceAtLeast(0L)
                                .coerceAtMost(MemoBackupCodec.MAX_BACKUP_BYTES.toLong())
                            val target = File(stagingDir, "manifest.json")
                            val written = copyBoundedToFile(
                                stream = zipIn,
                                targetFile = target,
                                maxBytes = remainingBudget,
                                exceedMessage = "备份清单文件超过 20MB 或总解压上限，无法导入",
                            )
                            totalBytes += written
                            manifestFile = target
                        }
                        name == WALLPAPER_ENTRY -> {
                            val remainingBudget = (MAX_TOTAL_UNCOMPRESSED_BYTES.toLong() - totalBytes)
                                .coerceAtLeast(0L)
                                .coerceAtMost(MAX_SINGLE_IMAGE_BYTES.toLong())
                            val target = File(stagingDir, "wallpaper.bin")
                            val written = copyBoundedToFile(
                                stream = zipIn,
                                targetFile = target,
                                maxBytes = remainingBudget,
                                exceedMessage = "备份归档壁纸体积或总解压体积超过安全上限，已中止导入",
                            )
                            totalBytes += written
                            if (written > 0L) {
                                customWallpaperFile = target
                            } else {
                                runCatching { target.delete() }
                            }
                        }
                        isValidImageArchivePath(name) -> {
                            val remainingBudget = (MAX_TOTAL_UNCOMPRESSED_BYTES.toLong() - totalBytes)
                                .coerceAtLeast(0L)
                                .coerceAtMost(MAX_SINGLE_IMAGE_BYTES.toLong())
                            val target = stagedImageFiles[name] ?: File(stagingDir, "img_${stagedFileSeq++}.bin")
                            val written = copyBoundedToFile(
                                stream = zipIn,
                                targetFile = target,
                                maxBytes = remainingBudget,
                                exceedMessage = "备份归档图片体积或总解压体积超过安全上限，已中止导入",
                            )
                            totalBytes += written
                            stagedImageFiles[name] = target
                        }
                        else -> throw IllegalArgumentException("备份归档包含非法或不受支持的路径：$name")
                    }
                    zipIn.closeEntry()
                }
            }

            val resolvedManifest = manifestFile
                ?: throw IllegalArgumentException("备份归档缺少必要清单文件：$MANIFEST_ENTRY")
            val json = resolvedManifest.readBytes().toString(Charsets.UTF_8)
            runCatching { resolvedManifest.delete() }
            val document = MemoBackupCodec.decode(json)

            val referencedPaths = document.notes
                .flatMap { it.images }
                .map { it.archivePath }
                .toSet()
            val retainedImageFiles = linkedMapOf<String, File>()
            stagedImageFiles.forEach { (path, file) ->
                if (path in referencedPaths) {
                    retainedImageFiles[path] = file
                } else {
                    runCatching { file.delete() }
                }
            }

            return StagedBackupArchive(
                document = document,
                stagingDir = stagingDir,
                imageFilesByPath = retainedImageFiles,
                customWallpaperFile = customWallpaperFile,
            )
        } catch (t: Throwable) {
            deleteRecursivelyQuietly(stagingDir)
            throw t
        }
    }

    private fun isZipHeader(header: ByteArray, length: Int): Boolean {
        if (length < 4) return false
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF
        return b0 == 0x50 && b1 == 0x4B && ((b2 == 0x03 && b3 == 0x04) || (b2 == 0x05 && b3 == 0x06))
    }

    private fun isValidDirectoryPath(name: String): Boolean =
        name == IMAGES_PREFIX || name == "wallpaper/"

    private fun isValidImageArchivePath(name: String): Boolean {
        if (!name.startsWith(IMAGES_PREFIX)) return false
        val fileName = name.removePrefix(IMAGES_PREFIX)
        if (fileName.isEmpty() || fileName == "." || fileName == "..") return false
        if (fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) return false
        return fileName.none { it.code < 0x20 }
    }

    private fun createStagingDirectory(parentDir: File?): File =
        if (parentDir != null) {
            parentDir.mkdirs()
            Files.createTempDirectory(parentDir.toPath(), "memo_backup_stage_").toFile()
        } else {
            Files.createTempDirectory("memo_backup_stage_").toFile()
        }

    private fun deleteRecursivelyQuietly(dir: File) {
        runCatching { dir.deleteRecursively() }
    }

    private fun copyBoundedToFile(
        stream: InputStream,
        targetFile: File,
        maxBytes: Long,
        exceedMessage: String,
    ): Long {
        val buffer = ByteArray(8192)
        var total = 0L
        FileOutputStream(targetFile).use { out ->
            while (true) {
                val read = stream.read(buffer)
                if (read <= 0) break
                total += read
                if (total > maxBytes) {
                    throw IllegalArgumentException(exceedMessage)
                }
                out.write(buffer, 0, read)
            }
            out.flush()
        }
        return total
    }

    private fun readBoundedBytes(
        stream: InputStream,
        maxBytes: Int,
        exceedMessage: String,
    ): ByteArray {
        val buffer = ByteArray(8192)
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val read = stream.read(buffer)
            if (read <= 0) break
            total += read
            if (total > maxBytes) {
                throw IllegalArgumentException(exceedMessage)
            }
            out.write(buffer, 0, read)
        }
        return out.toByteArray()
    }
}
