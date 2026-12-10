package com.example.memoapp

import com.example.memoapp.data.BackupAppearance
import com.example.memoapp.data.BackupNote
import com.example.memoapp.data.MemoBackupArchive
import com.example.memoapp.data.MemoBackupCodec
import com.example.memoapp.data.MemoBackupDocument
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteImageStorage
import com.example.memoapp.data.ReminderRepeatRule
import com.example.memoapp.reminder.ReminderScheduler
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class MemoBackupArchiveTest {
    private class InMemoryImageStorage : NoteImageStorage {
        private var seq = 1
        val files = linkedMapOf<String, ByteArray>()

        override suspend fun copyFromUri(noteId: Long, sourceUri: String): String = sourceUri

        override suspend fun duplicateForNote(targetNoteId: Long, existingUri: String): String {
            val bytes = files[existingUri] ?: return existingUri
            return saveImageBytes(targetNoteId, bytes)
        }

        override suspend fun deleteFile(uriString: String) {
            files.remove(uriString)
        }

        override suspend fun deleteFiles(uriStrings: List<String>) {
            uriStrings.forEach { files.remove(it) }
        }

        override suspend fun readImageBytes(uriString: String): ByteArray? = files[uriString]

        override suspend fun saveImageBytes(noteId: Long, bytes: ByteArray): String {
            val uri = "file:///app/note_images/note_${noteId}_${seq++}.image"
            files[uri] = bytes.copyOf()
            return uri
        }
    }

    private class NoOpScheduler : ReminderScheduler {
        override fun schedule(note: NoteEntity) = Unit
        override fun cancel(noteId: Long) = Unit
    }

    @Test
    fun exportAndImportZipArchivePreservesNotesTagsTodosAndImageBinaries() = runTest {
        val sourceDao = FakeNoteDao()
        val sourceStorage = InMemoryImageStorage()
        val sourceRepo = MemoRepository(sourceDao, NoOpScheduler(), sourceStorage)

        val imageBytesA = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3, 4, 5)
        val imageBytesB = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 9, 8, 7)

        val tagId = sourceRepo.createTag("旅行")
        val noteId = sourceRepo.createNote()
        sourceRepo.updateNoteContent(noteId, "京都行程", "清水寺与伏见稻荷")
        sourceRepo.replaceTagsForNote(noteId, listOf(tagId))
        sourceRepo.addTodo(noteId)
        val savedUriA = sourceStorage.saveImageBytes(noteId, imageBytesA)
        val savedUriB = sourceStorage.saveImageBytes(noteId, imageBytesB)
        sourceRepo.addImage(noteId, savedUriA)
        sourceRepo.addImage(noteId, savedUriB)

        val archiveBytes = ByteArrayOutputStream().use { out ->
            val exportRes = sourceRepo.exportBackupArchive(
                output = out,
                exportedAt = 1_760_000_000_000L,
                appearance = BackupAppearance(
                    themeMode = "LIGHT",
                    fontScaleMode = "NORMAL",
                    preset = "CUSTOM_IMAGE",
                    scrimAlpha = 0.36f,
                    animeAccentEnabled = true,
                    customWallpaperArchivePath = MemoBackupArchive.WALLPAPER_ENTRY,
                ),
                customWallpaperBytes = byteArrayOf(11, 22, 33, 44),
            )
            assertEquals(1, exportRes.exportedNotes)
            assertEquals(2, exportRes.exportedImages)
            assertEquals(1, exportRes.exportedTags)
            out.toByteArray()
        }

        val targetDao = FakeNoteDao()
        val targetStorage = InMemoryImageStorage()
        val targetRepo = MemoRepository(targetDao, NoOpScheduler(), targetStorage)

        var restoredWallpaperBytes: ByteArray? = null
        var restoredPreset: String? = null
        val firstImport = targetRepo.importBackupStream(
            input = ByteArrayInputStream(archiveBytes),
            onRestoreAppearance = { app, wallpaperBytes ->
                restoredPreset = app.preset
                restoredWallpaperBytes = wallpaperBytes
            },
        )
        assertEquals(1, firstImport.importedNotes)
        assertEquals(2, firstImport.restoredImages)
        assertEquals(1, firstImport.createdTags)
        assertEquals(0, firstImport.skippedDuplicates)
        assertTrue(firstImport.restoredAppearanceApplied)
        assertEquals("CUSTOM_IMAGE", restoredPreset)
        assertArrayEquals(byteArrayOf(11, 22, 33, 44), restoredWallpaperBytes)

        val importedNote = targetDao.getAllNotesWithTodos().single()
        assertEquals("京都行程", importedNote.note.title)
        assertEquals(listOf("旅行"), importedNote.tags.map { it.name })
        assertEquals(2, importedNote.images.size)
        assertArrayEquals(imageBytesA, targetStorage.files[importedNote.images[0].uri])
        assertArrayEquals(imageBytesB, targetStorage.files[importedNote.images[1].uri])

        // 重复导入同一 ZIP 时应跳过笔记，不产生重复图片文件
        val secondImport = targetRepo.importBackupStream(ByteArrayInputStream(archiveBytes))
        assertEquals(0, secondImport.importedNotes)
        assertEquals(0, secondImport.restoredImages)
        assertEquals(1, secondImport.skippedDuplicates)
        assertEquals(2, targetStorage.files.size)
    }

    @Test
    fun importBackupStreamAcceptsLegacyV1Json() = runTest {
        val v1Json = MemoBackupCodec.encode(
            MemoBackupDocument(
                schemaVersion = 1,
                exportedAt = 1_760_000_000_000L,
                tags = emptyList(),
                notes = listOf(
                    BackupNote(
                        title = "旧版 JSON 笔记",
                        body = "无图片字段兼容导入",
                        isPinned = false,
                        isArchived = false,
                        deletedAt = null,
                        createdAt = 100L,
                        updatedAt = 200L,
                        reminderAt = null,
                        reminderDone = false,
                        tagNames = emptyList(),
                        todos = emptyList(),
                    ),
                ),
            ),
        )

        val dao = FakeNoteDao()
        val repo = MemoRepository(dao, NoOpScheduler(), InMemoryImageStorage())
        val result = repo.importBackupStream(ByteArrayInputStream(v1Json.toByteArray(Charsets.UTF_8)))
        assertEquals(1, result.importedNotes)
        assertEquals(0, result.restoredImages)
        assertEquals("旧版 JSON 笔记", dao.getAllNotesWithTodos().single().note.title)
    }

    @Test
    fun readArchiveRejectsZipSlipAndMissingManifest() {
        val zipSlipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("images/../../evil.txt"))
                zip.write("bad".toByteArray())
                zip.closeEntry()
            }
            out.toByteArray()
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(zipSlipBytes))
        }

        val missingManifestBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("images/ok.image"))
                zip.write(byteArrayOf(1, 2, 3))
                zip.closeEntry()
            }
            out.toByteArray()
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(missingManifestBytes))
        }
    }

    @Test
    fun readArchiveEnforcesSingleImageByteLimit() {
        val oversized = ByteArray(MemoBackupArchive.MAX_SINGLE_IMAGE_BYTES + 1)
        val zipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                zip.write(
                    MemoBackupCodec.encode(
                        MemoBackupDocument(exportedAt = 1L, tags = emptyList(), notes = emptyList()),
                    ).toByteArray(Charsets.UTF_8),
                )
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("images/huge.image"))
                zip.write(oversized)
                zip.closeEntry()
            }
            out.toByteArray()
        }
        val ex = assertThrows(IllegalArgumentException::class.java) {
            MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(zipBytes))
        }
        assertTrue(ex.message?.contains("上限") == true)
    }
}
