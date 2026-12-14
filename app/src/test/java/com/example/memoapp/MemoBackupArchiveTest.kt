package com.example.memoapp

import com.example.memoapp.data.BackupAppearance
import com.example.memoapp.data.BackupImage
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Files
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

    @Test
    fun readArchiveRejectsDuplicateManifestAndZipSlipDirectoryEntry() {
        val rawTwoEntries = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                val manifest = MemoBackupCodec.encode(
                    MemoBackupDocument(exportedAt = 1L, tags = emptyList(), notes = emptyList()),
                ).toByteArray(Charsets.UTF_8)
                zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                zip.write(manifest)
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("backup.jso1"))
                zip.write(manifest)
                zip.closeEntry()
            }
            out.toByteArray()
        }
        // 将第二个条目的文件名原地替换为 backup.json，构造含重复清单条目的原始 ZIP 流
        val needle = "backup.jso1".toByteArray(Charsets.UTF_8)
        val replacement = MemoBackupArchive.MANIFEST_ENTRY.toByteArray(Charsets.UTF_8)
        val dupManifestBytes = rawTwoEntries.copyOf()
        for (i in 0..(dupManifestBytes.size - needle.size)) {
            var matched = true
            for (j in needle.indices) {
                if (dupManifestBytes[i + j] != needle[j]) {
                    matched = false
                    break
                }
            }
            if (matched) {
                replacement.copyInto(dupManifestBytes, destinationOffset = i)
            }
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(dupManifestBytes))
        }

        val badDirBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("../../evil/"))
                zip.closeEntry()
            }
            out.toByteArray()
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(badDirBytes))
        }
    }

    @Test
    fun importBackupRollsBackOrphanImagesOnMidImportFailureAndSkipsArchivedReminders() = runTest {
        val now = 1_760_000_000_000L
        val scheduled = mutableListOf<NoteEntity>()
        val recordingScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) {
                scheduled += note
            }

            override fun cancel(noteId: Long) = Unit
        }

        // 1. 验证归档笔记不调度提醒，已过期重复提醒自动推进到未来并调度
        val dao = FakeNoteDao()
        val repo = MemoRepository(dao, recordingScheduler, InMemoryImageStorage())
        val doc = MemoBackupDocument(
            exportedAt = now,
            tags = emptyList(),
            notes = listOf(
                BackupNote(
                    title = "归档未来提醒",
                    body = "不应调度",
                    isPinned = false,
                    isArchived = true,
                    deletedAt = null,
                    createdAt = 10L,
                    updatedAt = 20L,
                    reminderAt = now + 3_600_000L,
                    reminderDone = false,
                    tagNames = emptyList(),
                    todos = emptyList(),
                ),
                BackupNote(
                    title = "过期每日重复提醒",
                    body = "恢复后应自动顺延到未来",
                    isPinned = false,
                    isArchived = false,
                    deletedAt = null,
                    createdAt = 30L,
                    updatedAt = 40L,
                    reminderAt = now - 86_400_000L,
                    reminderDone = false,
                    tagNames = emptyList(),
                    todos = emptyList(),
                    reminderRepeat = ReminderRepeatRule.DAILY.name,
                ),
            ),
        )
        val json = MemoBackupCodec.encode(doc)
        val importRes = repo.importBackupStream(ByteArrayInputStream(json.toByteArray(Charsets.UTF_8)), now = now)
        assertEquals(2, importRes.importedNotes)
        assertEquals(1, scheduled.size)
        assertEquals("过期每日重复提醒", scheduled.single().title)
        assertTrue(scheduled.single().reminderAt!! > now)

        // 2. 验证中途导入失败时自动清理已落盘的孤儿图片且不调度幽灵提醒
        val failingStorage = InMemoryImageStorage()
        val rollbackScheduled = mutableListOf<NoteEntity>()
        val rollbackScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) {
                rollbackScheduled += note
            }

            override fun cancel(noteId: Long) = Unit
        }
        val failingDao = FakeNoteDao()
        val existingId = failingDao.insertNote(NoteEntity(title = "原有笔记", body = "不能丢"))
        val failingRepo = MemoRepository(
            dao = failingDao,
            reminderScheduler = rollbackScheduler,
            imageStorage = failingStorage,
            transactionRunner = { block ->
                block()
                throw IllegalStateException("模拟事务提交失败")
            },
        )
        val imgZip = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                val manifest = MemoBackupCodec.encode(
                    MemoBackupDocument(
                        exportedAt = now,
                        tags = emptyList(),
                        notes = listOf(
                            BackupNote(
                                title = "含图新笔记",
                                body = "正文",
                                isPinned = false,
                                isArchived = false,
                                deletedAt = null,
                                createdAt = 100L,
                                updatedAt = 200L,
                                reminderAt = now + 7_200_000L,
                                reminderDone = false,
                                tagNames = emptyList(),
                                todos = emptyList(),
                                images = listOf(
                                    com.example.memoapp.data.BackupImage(
                                        archivePath = "images/n1.image",
                                        position = 0,
                                        createdAt = 100L,
                                    ),
                                ),
                            ),
                        ),
                    ),
                )
                zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                zip.write(manifest.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("images/n1.image"))
                zip.write(byteArrayOf(1, 2, 3, 4))
                zip.closeEntry()
            }
            out.toByteArray()
        }
        val failed = runCatching {
            failingRepo.importBackupStream(ByteArrayInputStream(imgZip), now = now)
        }.isFailure
        assertTrue(failed)
        assertTrue("孤儿图片应在事务失败后被清理", failingStorage.files.isEmpty())
        assertTrue("事务失败后不得调度任何提醒", rollbackScheduled.isEmpty())
        assertEquals("原有笔记", failingDao.getNote(existingId)?.title)
    }

    @Test
    fun readArchiveRejectsBackslashAbsoluteControlCharAndUnsupportedPaths() {
        val manifest = MemoBackupCodec.encode(
            MemoBackupDocument(exportedAt = 1L, tags = emptyList(), notes = emptyList()),
        ).toByteArray(Charsets.UTF_8)
        val suspiciousPaths = listOf(
            "images\\evil.image",
            "images\\..\\evil.image",
            "/images/evil.image",
            "images/bad\u0000name.image",
            "images/sub/nested.image",
            "extra/unexpected.txt",
        )
        suspiciousPaths.forEach { badPath ->
            val zipBytes = ByteArrayOutputStream().use { out ->
                ZipOutputStream(out).use { zip ->
                    zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                    zip.write(manifest)
                    zip.closeEntry()
                    zip.putNextEntry(ZipEntry(badPath))
                    zip.write(byteArrayOf(1, 2))
                    zip.closeEntry()
                }
                out.toByteArray()
            }
            assertThrows("应拒绝非法归档路径：$badPath", IllegalArgumentException::class.java) {
                MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(zipBytes))
            }
        }
    }

    @Test
    fun readArchiveEnforcesMaxArchiveEntriesLimit() {
        val manifest = MemoBackupCodec.encode(
            MemoBackupDocument(exportedAt = 1L, tags = emptyList(), notes = emptyList()),
        ).toByteArray(Charsets.UTF_8)
        val zipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                zip.write(manifest)
                zip.closeEntry()
                for (i in 1..MemoBackupArchive.MAX_ARCHIVE_ENTRIES) {
                    zip.putNextEntry(ZipEntry("images/img_$i.image"))
                    zip.closeEntry()
                }
            }
            out.toByteArray()
        }
        val ex = assertThrows(IllegalArgumentException::class.java) {
            MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(zipBytes))
        }
        assertTrue(ex.message?.contains("上限") == true)
    }

    @Test
    fun readArchiveRejectsNonEmptyDirectoryEntryPayloadAndAcceptsEmptyStandardDirs() {
        val payloadBomb = ByteArray(1024 * 1024) // 1MB 零字节高压缩比目录载荷
        val bombZipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("images/"))
                zip.write(payloadBomb)
                zip.closeEntry()
            }
            out.toByteArray()
        }
        val dirBombEx = assertThrows(IllegalArgumentException::class.java) {
            MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(bombZipBytes))
        }
        assertTrue(dirBombEx.message?.contains("目录条目") == true)

        val wallpaperBombZip = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("wallpaper/"))
                zip.write(byteArrayOf(42))
                zip.closeEntry()
            }
            out.toByteArray()
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(wallpaperBombZip))
        }

        // 合法空目录条目（images/ 与 wallpaper/）应正常通过
        val validEmptyDirZip = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry("images/"))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("wallpaper/"))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                zip.write(
                    MemoBackupCodec.encode(
                        MemoBackupDocument(exportedAt = 123L, tags = emptyList(), notes = emptyList()),
                    ).toByteArray(Charsets.UTF_8),
                )
                zip.closeEntry()
            }
            out.toByteArray()
        }
        val parsed = MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(validEmptyDirZip))
        assertEquals(123L, parsed.document.exportedAt)
        assertTrue(parsed.imageBytesByPath.isEmpty())
    }

    @Test
    fun readArchiveStagedStreamsToDiskPrunesUnreferencedImagesAndCleansTempDir() {
        val tempRoot = Files.createTempDirectory("memo_archive_stage_test_").toFile()
        try {
            val usedBytes = byteArrayOf(1, 2, 3, 4, 5)
            val unreferencedBytes = ByteArray(256 * 1024) { 7 }
            val manifest = MemoBackupCodec.encode(
                MemoBackupDocument(
                    exportedAt = 200L,
                    tags = emptyList(),
                    notes = listOf(
                        BackupNote(
                            title = "引用图片笔记",
                            body = "正文",
                            isPinned = false,
                            isArchived = false,
                            deletedAt = null,
                            createdAt = 10L,
                            updatedAt = 20L,
                            reminderAt = null,
                            reminderDone = false,
                            tagNames = emptyList(),
                            todos = emptyList(),
                            images = listOf(
                                BackupImage(archivePath = "images/used.image", position = 0, createdAt = 10L),
                            ),
                        ),
                    ),
                ),
            ).toByteArray(Charsets.UTF_8)

            val zipBytes = ByteArrayOutputStream().use { out ->
                ZipOutputStream(out).use { zip ->
                    zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                    zip.write(manifest)
                    zip.closeEntry()
                    zip.putNextEntry(ZipEntry("images/used.image"))
                    zip.write(usedBytes)
                    zip.closeEntry()
                    zip.putNextEntry(ZipEntry("images/unused_decoy.image"))
                    zip.write(unreferencedBytes)
                    zip.closeEntry()
                }
                out.toByteArray()
            }

            MemoBackupArchive.readArchiveOrJsonStaged(
                input = ByteArrayInputStream(zipBytes),
                tempDir = tempRoot,
            ).use { staged ->
                assertEquals(setOf("images/used.image"), staged.imagePaths)
                assertArrayEquals(usedBytes, staged.readImageBytes("images/used.image"))
                assertNull(staged.readImageBytes("images/unused_decoy.image"))
            }
            assertTrue("关闭 StagedBackupArchive 后临时目录应已清空", tempRoot.listFiles().orEmpty().isEmpty())

            // 缺少 manifest 的大条目归档应在磁盘流式校验失败后立即清理临时目录
            val missingManifestZip = ByteArrayOutputStream().use { out ->
                ZipOutputStream(out).use { zip ->
                    repeat(3) { idx ->
                        zip.putNextEntry(ZipEntry("images/orphan_$idx.image"))
                        zip.write(ByteArray(128 * 1024))
                        zip.closeEntry()
                    }
                }
                out.toByteArray()
            }
            assertThrows(IllegalArgumentException::class.java) {
                MemoBackupArchive.readArchiveOrJsonStaged(
                    input = ByteArrayInputStream(missingManifestZip),
                    tempDir = tempRoot,
                )
            }
            assertTrue("解析失败后暂存临时目录不得泄漏", tempRoot.listFiles().orEmpty().isEmpty())
        } finally {
            tempRoot.deleteRecursively()
        }
    }

    @Test
    fun importBackupStreamRollsBackOnImageSaveFailureAndRecoversOnRetry() = runTest {
        val now = 1_760_000_000_000L
        val imgA = byteArrayOf(10, 20, 30, 40)
        val imgB = byteArrayOf(50, 60, 70, 80)
        val zipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                val manifest = MemoBackupCodec.encode(
                    MemoBackupDocument(
                        exportedAt = now,
                        tags = emptyList(),
                        notes = listOf(
                            BackupNote(
                                title = "双图笔记",
                                body = "假数据正文",
                                isPinned = false,
                                isArchived = false,
                                deletedAt = null,
                                createdAt = 100L,
                                updatedAt = 200L,
                                reminderAt = now + 3_600_000L,
                                reminderDone = false,
                                tagNames = emptyList(),
                                todos = emptyList(),
                                images = listOf(
                                    BackupImage(archivePath = "images/a.image", position = 0, createdAt = 100L),
                                    BackupImage(archivePath = "images/b.image", position = 1, createdAt = 101L),
                                ),
                            ),
                        ),
                    ),
                )
                zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                zip.write(manifest.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("images/a.image"))
                zip.write(imgA)
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("images/b.image"))
                zip.write(imgB)
                zip.closeEntry()
            }
            out.toByteArray()
        }

        val dao = FakeNoteDao()
        val scheduled = mutableListOf<NoteEntity>()
        val scheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) {
                scheduled += note
            }
            override fun cancel(noteId: Long) = Unit
        }
        var failOnSecondImage = true
        var saveAttempts = 0
        val delegateStorage = InMemoryImageStorage()
        val flakyStorage = object : NoteImageStorage by delegateStorage {
            override suspend fun saveImageBytes(noteId: Long, bytes: ByteArray): String {
                saveAttempts++
                if (failOnSecondImage && saveAttempts == 2) {
                    throw IOException("模拟 ENOSPC 磁盘空间不足")
                }
                return delegateStorage.saveImageBytes(noteId, bytes)
            }
        }
        val repo = MemoRepository(dao, scheduler, flakyStorage)

        val firstAttempt = runCatching {
            repo.importBackupStream(ByteArrayInputStream(zipBytes), now = now)
        }
        assertTrue("图片写入失败必须抛出以触发事务回滚", firstAttempt.isFailure)
        assertTrue(firstAttempt.exceptionOrNull() is IOException)
        assertTrue("事务回滚后不得残留缺图笔记", dao.getAllNotesWithTodos().isEmpty())
        assertTrue("已写入的第一张图片应在回滚时被清理", delegateStorage.files.isEmpty())
        assertTrue("回滚后不得调度提醒", scheduled.isEmpty())

        // 磁盘空间释放后重试导入，笔记与两张图片均可完整恢复
        failOnSecondImage = false
        val retryResult = repo.importBackupStream(ByteArrayInputStream(zipBytes), now = now)
        assertEquals(1, retryResult.importedNotes)
        assertEquals(0, retryResult.skippedDuplicates)
        assertEquals(2, retryResult.restoredImages)
        val restored = dao.getAllNotesWithTodos().single()
        assertEquals(listOf(0, 1), restored.images.map { it.position })
        assertArrayEquals(imgA, delegateStorage.files[restored.images[0].uri])
        assertArrayEquals(imgB, delegateStorage.files[restored.images[1].uri])
        assertEquals(1, scheduled.size)
    }

    @Test
    fun importBackupStreamCompactsImagePositionsWhenArchiveEntriesAreMissingOrEmpty() = runTest {
        val now = 1_760_000_000_000L
        val zipBytes = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                val manifest = MemoBackupCodec.encode(
                    MemoBackupDocument(
                        exportedAt = now,
                        tags = emptyList(),
                        notes = listOf(
                            BackupNote(
                                title = "跳号图片恢复",
                                body = "正文",
                                isPinned = false,
                                isArchived = false,
                                deletedAt = null,
                                createdAt = 10L,
                                updatedAt = 20L,
                                reminderAt = null,
                                reminderDone = false,
                                tagNames = emptyList(),
                                todos = emptyList(),
                                images = listOf(
                                    BackupImage(archivePath = "images/missing.image", position = 0, createdAt = 10L),
                                    BackupImage(archivePath = "images/valid1.image", position = 1, createdAt = 11L),
                                    BackupImage(archivePath = "images/empty.image", position = 2, createdAt = 12L),
                                    BackupImage(archivePath = "images/valid2.image", position = 3, createdAt = 13L),
                                ),
                            ),
                        ),
                    ),
                )
                zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                zip.write(manifest.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("images/valid1.image"))
                zip.write(byteArrayOf(1, 2, 3))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("images/empty.image"))
                zip.closeEntry()
                zip.putNextEntry(ZipEntry("images/valid2.image"))
                zip.write(byteArrayOf(4, 5, 6))
                zip.closeEntry()
            }
            out.toByteArray()
        }

        val dao = FakeNoteDao()
        val repo = MemoRepository(dao, NoOpScheduler(), InMemoryImageStorage())
        val res = repo.importBackupStream(ByteArrayInputStream(zipBytes), now = now)
        assertEquals(2, res.restoredImages)
        assertEquals(listOf(0, 1), dao.getAllNotesWithTodos().single().images.map { it.position })
    }

    @Test
    fun importBackupStreamIsolatesPostCommitReminderAppearanceAndDataChangedFailures() = runTest {
        val now = 1_760_000_000_000L
        val doc = MemoBackupDocument(
            exportedAt = now,
            tags = emptyList(),
            notes = listOf(
                BackupNote(
                    title = "提醒笔记1",
                    body = "正文1",
                    isPinned = false,
                    isArchived = false,
                    deletedAt = null,
                    createdAt = 10L,
                    updatedAt = 11L,
                    reminderAt = now + 3_600_000L,
                    reminderDone = false,
                    tagNames = emptyList(),
                    todos = emptyList(),
                ),
                BackupNote(
                    title = "提醒笔记2",
                    body = "正文2",
                    isPinned = false,
                    isArchived = false,
                    deletedAt = null,
                    createdAt = 20L,
                    updatedAt = 21L,
                    reminderAt = now + 7_200_000L,
                    reminderDone = false,
                    tagNames = emptyList(),
                    todos = emptyList(),
                ),
                BackupNote(
                    title = "提醒笔记3",
                    body = "正文3",
                    isPinned = false,
                    isArchived = false,
                    deletedAt = null,
                    createdAt = 30L,
                    updatedAt = 31L,
                    reminderAt = now + 10_800_000L,
                    reminderDone = false,
                    tagNames = emptyList(),
                    todos = emptyList(),
                ),
            ),
            appearance = BackupAppearance(
                themeMode = "DARK",
                fontScaleMode = "NORMAL",
                preset = "DEFAULT",
                scrimAlpha = 0.3f,
                animeAccentEnabled = true,
            ),
        )
        val jsonBytes = MemoBackupCodec.encode(doc).toByteArray(Charsets.UTF_8)

        val scheduledTitles = mutableListOf<String>()
        val flakyScheduler = object : ReminderScheduler {
            override fun schedule(note: NoteEntity) {
                if (note.title == "提醒笔记1") {
                    throw SecurityException("模拟单条闹钟权限受限")
                }
                scheduledTitles += note.title
            }
            override fun cancel(noteId: Long) = Unit
        }
        var dataChangedCalls = 0
        var appearanceCalls = 0
        val dao = FakeNoteDao()
        val repo = MemoRepository(
            dao = dao,
            reminderScheduler = flakyScheduler,
            imageStorage = InMemoryImageStorage(),
            onDataChanged = {
                dataChangedCalls++
                throw IllegalStateException("模拟小组件刷新异常")
            },
        )

        val result = repo.importBackupStream(
            input = ByteArrayInputStream(jsonBytes),
            now = now,
            onRestoreAppearance = { _, _ ->
                appearanceCalls++
                throw IOException("模拟壁纸恢复写入失败")
            },
        )

        assertEquals(3, result.importedNotes)
        assertFalse("外观恢复抛错时 restoredAppearanceApplied 应返回 false", result.restoredAppearanceApplied)
        assertEquals(listOf("提醒笔记2", "提醒笔记3"), scheduledTitles)
        assertEquals(1, appearanceCalls)
        assertEquals(1, dataChangedCalls)
        assertEquals(3, dao.getAllNotesWithTodos().size)
    }
}
