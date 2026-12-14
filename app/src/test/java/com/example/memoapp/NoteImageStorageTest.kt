package com.example.memoapp

import com.example.memoapp.data.AndroidNoteImageStorage
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files

class NoteImageStorageTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun resolveManagedFileFromPathBlocksTraversalSiblingPrefixAndSymlinkEscape() {
        val imageDir = tempFolder.newFolder("note_images")
        val inside = File(imageDir, "note_1.image").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val outside = File(tempFolder.root, "secret.db").apply { writeBytes(byteArrayOf(9, 8, 7)) }
        val siblingPrefixDir = tempFolder.newFolder("note_images_evil")
        val siblingFile = File(siblingPrefixDir, "evil.image").apply { writeBytes(byteArrayOf(4, 5, 6)) }

        val resolved = AndroidNoteImageStorage.resolveManagedFileFromPath(imageDir, inside.absolutePath)
        assertNotNull(resolved)
        assertEquals(inside.canonicalPath, resolved?.path)
        assertNull(AndroidNoteImageStorage.resolveManagedFileFromPath(imageDir, ""))
        assertNull(AndroidNoteImageStorage.resolveManagedFileFromPath(imageDir, "   "))
        assertNull(AndroidNoteImageStorage.resolveManagedFileFromPath(imageDir, outside.absolutePath))
        assertNull(
            AndroidNoteImageStorage.resolveManagedFileFromPath(
                imageDir,
                File(imageDir, "../secret.db").path,
            ),
        )
        assertNull(AndroidNoteImageStorage.resolveManagedFileFromPath(imageDir, siblingFile.absolutePath))

        val symlink = File(imageDir, "escape_link.image")
        Files.createSymbolicLink(symlink.toPath(), outside.toPath())
        assertNull(AndroidNoteImageStorage.resolveManagedFileFromPath(imageDir, symlink.absolutePath))
    }

    @Test
    fun copyManagedSourceFileCopiesValidFileAndRejectsTraversalOrOversizedSource() {
        val imageDir = tempFolder.newFolder("note_images")
        val payload = ByteArray(128) { (it % 251).toByte() }
        val source = File(imageDir, "note_1_orig.image").apply { writeBytes(payload) }

        val copied = AndroidNoteImageStorage.copyManagedSourceFile(
            imageDir = imageDir,
            targetNoteId = 2L,
            sourceFile = source,
            maxBytes = 256L,
        )
        assertTrue(copied.exists())
        assertArrayEquals(payload, copied.readBytes())

        val outside = File(tempFolder.root, "outside.image").apply { writeBytes(payload) }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidNoteImageStorage.copyManagedSourceFile(
                imageDir = imageDir,
                targetNoteId = 3L,
                sourceFile = File(imageDir, "../outside.image"),
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidNoteImageStorage.copyManagedSourceFile(
                imageDir = imageDir,
                targetNoteId = 3L,
                sourceFile = outside,
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidNoteImageStorage.copyManagedSourceFile(
                imageDir = imageDir,
                targetNoteId = 3L,
                sourceFile = File(imageDir, "missing.image"),
            )
        }

        // 超出字节上限时抛出异常并清理目标半成品文件
        val beforeCount = imageDir.listFiles()?.size ?: 0
        assertThrows(IllegalArgumentException::class.java) {
            AndroidNoteImageStorage.copyManagedSourceFile(
                imageDir = imageDir,
                targetNoteId = 4L,
                sourceFile = source,
                maxBytes = 64L,
            )
        }
        assertEquals(beforeCount, imageDir.listFiles()?.size ?: 0)
    }

    @Test
    fun copyStreamWithLimitEnforcesExactBoundary() {
        val exact = ByteArray(1024) { 7 }
        val outExact = ByteArrayOutputStream()
        val copiedLen = AndroidNoteImageStorage.copyStreamWithLimit(
            input = ByteArrayInputStream(exact),
            output = outExact,
            maxBytes = 1024L,
        )
        assertEquals(1024L, copiedLen)
        assertArrayEquals(exact, outExact.toByteArray())

        val oversized = ByteArray(1025) { 7 }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidNoteImageStorage.copyStreamWithLimit(
                input = ByteArrayInputStream(oversized),
                output = ByteArrayOutputStream(),
                maxBytes = 1024L,
            )
        }
    }

    @Test
    fun validateImageBytesForSaveRejectsEmptyOversizedAndInvalidImageHeaders() {
        AndroidNoteImageStorage.validateImageBytesForSave(
            bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()),
            maxBytes = 1024,
            decodeBounds = { 800 to 600 },
        )

        assertThrows(IllegalArgumentException::class.java) {
            AndroidNoteImageStorage.validateImageBytesForSave(
                bytes = byteArrayOf(),
                maxBytes = 1024,
                decodeBounds = { 800 to 600 },
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidNoteImageStorage.validateImageBytesForSave(
                bytes = ByteArray(1025),
                maxBytes = 1024,
                decodeBounds = { 800 to 600 },
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidNoteImageStorage.validateImageBytesForSave(
                bytes = "not-an-image".toByteArray(),
                maxBytes = 1024,
                decodeBounds = { -1 to -1 },
            )
        }
        assertThrows(IllegalArgumentException::class.java) {
            AndroidNoteImageStorage.validateImageBytesForSave(
                bytes = "bad-height".toByteArray(),
                maxBytes = 1024,
                decodeBounds = { 100 to 0 },
            )
        }
    }

    @Test
    fun finalizeCompressedTempFilePreservesOriginalWhenCompressReturnsFalse() {
        val dir = tempFolder.newFolder("compress_test")
        val originalBytes = ByteArray(1000) { 1 }
        val target = File(dir, "note_1.image").apply { writeBytes(originalBytes) }
        val partialBadTemp = File(dir, "note_1.image.tmp").apply { writeBytes(ByteArray(200) { 9 }) }

        // compress() 返回 false 时即使临时文件更小也绝不能覆盖原图
        val savedOnFail = AndroidNoteImageStorage.finalizeCompressedTempFile(
            target = target,
            tempFile = partialBadTemp,
            beforeSize = originalBytes.size.toLong(),
            compressedOk = false,
        )
        assertEquals(0L, savedOnFail)
        assertFalse(partialBadTemp.exists())
        assertArrayEquals(originalBytes, target.readBytes())

        // compress() 返回 true 且产物体积未减小：不覆盖原图并删除临时文件
        val biggerTemp = File(dir, "note_1.image.tmp").apply { writeBytes(ByteArray(1200) { 2 }) }
        val savedWhenBigger = AndroidNoteImageStorage.finalizeCompressedTempFile(
            target = target,
            tempFile = biggerTemp,
            beforeSize = originalBytes.size.toLong(),
            compressedOk = true,
        )
        assertEquals(0L, savedWhenBigger)
        assertFalse(biggerTemp.exists())
        assertArrayEquals(originalBytes, target.readBytes())

        // compress() 返回 true 且产物体积更小：安全替换并返回节省字节数
        val smallerBytes = ByteArray(400) { 3 }
        val smallerTemp = File(dir, "note_1.image.tmp").apply { writeBytes(smallerBytes) }
        val saved = AndroidNoteImageStorage.finalizeCompressedTempFile(
            target = target,
            tempFile = smallerTemp,
            beforeSize = originalBytes.size.toLong(),
            compressedOk = true,
        )
        assertEquals(600L, saved)
        assertFalse(smallerTemp.exists())
        assertArrayEquals(smallerBytes, target.readBytes())
    }
}
