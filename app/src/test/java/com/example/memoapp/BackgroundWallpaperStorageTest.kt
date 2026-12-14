package com.example.memoapp

import com.example.memoapp.data.BackgroundPreset
import com.example.memoapp.data.BackgroundSettings
import com.example.memoapp.data.InMemoryMemoPreferences
import com.example.memoapp.data.MemoBackupArchive
import com.example.memoapp.data.MemoBackupCodec
import com.example.memoapp.data.MemoBackupDocument
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.reminder.ReminderScheduler
import com.example.memoapp.ui.MemoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class BackgroundWallpaperStorageTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun backgroundSettingsValidatePresetActiveStateAndScrimBounds() {
        val defaultBg = BackgroundSettings(preset = BackgroundPreset.DEFAULT)
        assertFalse(defaultBg.hasActiveWallpaper)

        val customBlank = BackgroundSettings(preset = BackgroundPreset.CUSTOM_IMAGE, customImagePath = "   ")
        assertFalse(customBlank.hasActiveWallpaper)

        val customValid = BackgroundSettings(preset = BackgroundPreset.CUSTOM_IMAGE, customImagePath = "/isolated/bg_1.jpg")
        assertTrue(customValid.hasActiveWallpaper)

        val prefs = InMemoryMemoPreferences()
        prefs.setBackgroundSettings(BackgroundSettings(preset = BackgroundPreset.ANIME_SAKURA, scrimAlpha = 0.01f))
        assertEquals(BackgroundSettings.MIN_SCRIM_ALPHA, prefs.getBackgroundSettings().scrimAlpha, 0.0001f)

        prefs.setBackgroundSettings(BackgroundSettings(preset = BackgroundPreset.ANIME_SAKURA, scrimAlpha = 0.99f))
        assertEquals(BackgroundSettings.MAX_SCRIM_ALPHA, prefs.getBackgroundSettings().scrimAlpha, 0.0001f)
    }

    @Test
    fun archiveRejectsTraversalAndOversizedWallpaperEntries() {
        val manifest = MemoBackupCodec.encode(
            MemoBackupDocument(exportedAt = 1L, tags = emptyList(), notes = emptyList()),
        ).toByteArray(Charsets.UTF_8)

        val badWallpaperPaths = listOf(
            "wallpaper/../evil.jpg",
            "wallpaper/nested/custom.jpg",
            "wallpaper/custom.png",
        )
        badWallpaperPaths.forEach { badPath ->
            val bytes = ByteArrayOutputStream().use { out ->
                ZipOutputStream(out).use { zip ->
                    zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                    zip.write(manifest)
                    zip.closeEntry()
                    zip.putNextEntry(ZipEntry(badPath))
                    zip.write(byteArrayOf(1, 2, 3))
                    zip.closeEntry()
                }
                out.toByteArray()
            }
            assertThrows("应拒绝非法壁纸路径：$badPath", IllegalArgumentException::class.java) {
                MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(bytes))
            }
        }

        val oversizedWallpaper = ByteArray(MemoBackupArchive.MAX_SINGLE_IMAGE_BYTES + 1)
        val oversizedZip = ByteArrayOutputStream().use { out ->
            ZipOutputStream(out).use { zip ->
                zip.putNextEntry(ZipEntry(MemoBackupArchive.MANIFEST_ENTRY))
                zip.write(manifest)
                zip.closeEntry()
                zip.putNextEntry(ZipEntry(MemoBackupArchive.WALLPAPER_ENTRY))
                zip.write(oversizedWallpaper)
                zip.closeEntry()
            }
            out.toByteArray()
        }
        assertThrows(IllegalArgumentException::class.java) {
            MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(oversizedZip))
        }
    }

    @Test
    fun exportAndImportBackupArchivePreservesCustomWallpaperAndFallsBackWhenSaverFails() = runTest(testDispatcher) {
        val isolatedBgDir = tempFolder.newFolder("backgrounds")
        val wallpaperFile = File(isolatedBgDir, "bg_current.jpg").apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4))
        }
        val sourceDao = FakeNoteDao()
        val sourceRepo = MemoRepository(
            dao = sourceDao,
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
        )
        val sourceVm = MemoViewModel(repository = sourceRepo, preferences = InMemoryMemoPreferences())
        sourceVm.setCustomBackgroundPath(wallpaperFile.absolutePath, customAccentArgb = 0xFF336699.toInt())

        val archiveOut = ByteArrayOutputStream()
        val exportLatch = CountDownLatch(1)
        var exportErr: Throwable? = null
        sourceVm.exportBackupArchive(
            openOutputStream = { archiveOut },
            onSuccess = { exportLatch.countDown() },
            onError = {
                exportErr = it
                exportLatch.countDown()
            },
        )
        val deadlineExport = System.currentTimeMillis() + 5_000L
        while (exportLatch.count > 0 && System.currentTimeMillis() < deadlineExport) {
            advanceUntilIdle()
            Thread.sleep(10)
        }
        assertTrue(exportLatch.await(100, TimeUnit.MILLISECONDS))
        assertNull(exportErr)

        val archiveBytes = archiveOut.toByteArray()
        val parsed = MemoBackupArchive.readArchiveOrJson(ByteArrayInputStream(archiveBytes))
        assertArrayEquals(wallpaperFile.readBytes(), parsed.customWallpaperBytes)
        assertEquals(MemoBackupArchive.WALLPAPER_ENTRY, parsed.document.appearance?.customWallpaperArchivePath)

        // 1. 导入成功时还原自定义壁纸到隔离目录，不影响原文件
        val restoreDir = tempFolder.newFolder("restored_backgrounds")
        val targetRepo = MemoRepository(
            dao = FakeNoteDao(),
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
        )
        val targetVm = MemoViewModel(repository = targetRepo, preferences = InMemoryMemoPreferences())
        val importLatch = CountDownLatch(1)
        var importErr: Throwable? = null
        targetVm.importBackupStream(
            openInputStream = { ByteArrayInputStream(archiveBytes) },
            wallpaperSaver = { bytes ->
                val outFile = File(restoreDir, "bg_restored.jpg")
                outFile.writeBytes(bytes)
                outFile.absolutePath
            },
            onSuccess = { importLatch.countDown() },
            onError = {
                importErr = it
                importLatch.countDown()
            },
        )
        val deadlineImport = System.currentTimeMillis() + 5_000L
        while (importLatch.count > 0 && System.currentTimeMillis() < deadlineImport) {
            advanceUntilIdle()
            Thread.sleep(10)
        }
        assertTrue(importLatch.await(100, TimeUnit.MILLISECONDS))
        assertNull(importErr)
        assertEquals(BackgroundPreset.CUSTOM_IMAGE, targetVm.backgroundSettings.value.preset)
        assertEquals(File(restoreDir, "bg_restored.jpg").absolutePath, targetVm.backgroundSettings.value.customImagePath)
        assertEquals(0xFF336699.toInt(), targetVm.backgroundSettings.value.customAccentArgb)

        // 2. 壁纸保存器失败时安全降级为 ANIME_SAKURA，且不覆盖外部目录
        val fallbackVm = MemoViewModel(repository = targetRepo, preferences = InMemoryMemoPreferences())
        val fallbackLatch = CountDownLatch(1)
        fallbackVm.importBackupStream(
            openInputStream = { ByteArrayInputStream(archiveBytes) },
            wallpaperSaver = { throw IllegalStateException("磁盘空间不足") },
            onSuccess = { fallbackLatch.countDown() },
            onError = { fallbackLatch.countDown() },
        )
        val deadlineFallback = System.currentTimeMillis() + 5_000L
        while (fallbackLatch.count > 0 && System.currentTimeMillis() < deadlineFallback) {
            advanceUntilIdle()
            Thread.sleep(10)
        }
        assertTrue(fallbackLatch.await(100, TimeUnit.MILLISECONDS))
        assertEquals(BackgroundPreset.ANIME_SAKURA, fallbackVm.backgroundSettings.value.preset)
        assertEquals("", fallbackVm.backgroundSettings.value.customImagePath)
    }
}
