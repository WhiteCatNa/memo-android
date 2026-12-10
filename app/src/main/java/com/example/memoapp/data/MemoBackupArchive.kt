package com.example.memoapp.data

import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.PushbackInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

data class ParsedBackupArchive(
    val document: MemoBackupDocument,
    val imageBytesByPath: Map<String, ByteArray>,
    val customWallpaperBytes: ByteArray? = null,
)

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

    fun readArchiveOrJson(input: InputStream): ParsedBackupArchive {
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
            readZipArchive(pushback)
        } else {
            val jsonBytes = readBoundedBytes(
                stream = pushback,
                maxBytes = MemoBackupCodec.MAX_BACKUP_BYTES,
                exceedMessage = "备份文件超过 20MB 上限，无法导入",
            )
            val document = MemoBackupCodec.decode(jsonBytes.toString(Charsets.UTF_8))
            ParsedBackupArchive(document = document, imageBytesByPath = emptyMap())
        }
    }

    private fun readZipArchive(input: InputStream): ParsedBackupArchive {
        var manifestJson: String? = null
        val imageBytes = linkedMapOf<String, ByteArray>()
        var customWallpaperBytes: ByteArray? = null
        var entryCount = 0
        var totalBytes = 0L

        ZipInputStream(input).use { zipIn ->
            while (true) {
                val entry = zipIn.nextEntry ?: break
                entryCount++
                require(entryCount <= MAX_ARCHIVE_ENTRIES) { "备份归档条目数量超过上限（$MAX_ARCHIVE_ENTRIES）" }

                if (entry.isDirectory) {
                    zipIn.closeEntry()
                    continue
                }

                val name = entry.name
                when {
                    name == MANIFEST_ENTRY -> {
                        val bytes = readBoundedBytes(
                            stream = zipIn,
                            maxBytes = MemoBackupCodec.MAX_BACKUP_BYTES,
                            exceedMessage = "备份清单文件超过 20MB 上限，无法导入",
                        )
                        totalBytes += bytes.size
                        require(totalBytes <= MAX_TOTAL_UNCOMPRESSED_BYTES) {
                            "备份归档总解压体积超过 200MB 上限，已中止导入"
                        }
                        manifestJson = bytes.toString(Charsets.UTF_8)
                    }
                    name == WALLPAPER_ENTRY -> {
                        val remainingBudget = (MAX_TOTAL_UNCOMPRESSED_BYTES - totalBytes).toInt()
                            .coerceAtMost(MAX_SINGLE_IMAGE_BYTES)
                        val bytes = readBoundedBytes(
                            stream = zipIn,
                            maxBytes = remainingBudget,
                            exceedMessage = "备份归档壁纸体积或总解压体积超过安全上限，已中止导入",
                        )
                        totalBytes += bytes.size
                        customWallpaperBytes = bytes
                    }
                    isValidImageArchivePath(name) -> {
                        val remainingBudget = (MAX_TOTAL_UNCOMPRESSED_BYTES - totalBytes).toInt()
                            .coerceAtMost(MAX_SINGLE_IMAGE_BYTES)
                        val bytes = readBoundedBytes(
                            stream = zipIn,
                            maxBytes = remainingBudget,
                            exceedMessage = "备份归档图片体积或总解压体积超过安全上限，已中止导入",
                        )
                        totalBytes += bytes.size
                        imageBytes[name] = bytes
                    }
                    else -> throw IllegalArgumentException("备份归档包含非法或不受支持的路径：$name")
                }
                zipIn.closeEntry()
            }
        }

        val json = manifestJson ?: throw IllegalArgumentException("备份归档缺少必要清单文件：$MANIFEST_ENTRY")
        val document = MemoBackupCodec.decode(json)
        return ParsedBackupArchive(
            document = document,
            imageBytesByPath = imageBytes,
            customWallpaperBytes = customWallpaperBytes,
        )
    }

    private fun isZipHeader(header: ByteArray, length: Int): Boolean {
        if (length < 4) return false
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF
        return b0 == 0x50 && b1 == 0x4B && ((b2 == 0x03 && b3 == 0x04) || (b2 == 0x05 && b3 == 0x06))
    }

    private fun isValidImageArchivePath(name: String): Boolean {
        if (!name.startsWith(IMAGES_PREFIX)) return false
        val fileName = name.removePrefix(IMAGES_PREFIX)
        if (fileName.isEmpty() || fileName == "." || fileName == "..") return false
        if (fileName.contains('/') || fileName.contains('\\') || fileName.contains("..")) return false
        return fileName.none { it.code < 0x20 }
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
