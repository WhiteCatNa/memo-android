package com.example.memoapp

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import android.os.SystemClock
import android.view.MotionEvent
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

@RunWith(AndroidJUnit4::class)
class UiScreenshotTest {
    @Test
    fun captureHandwritingLayout() {
        val app = InstrumentationRegistry
            .getInstrumentation()
            .targetContext
            .applicationContext as MemoApplication

        runBlocking {
            app.database.clearAllTables()
            app.repository.createNote().also { noteId ->
                val tagId = app.repository.createTag("灵感", "✨")
                app.repository.updateNoteContent(
                    noteId = noteId,
                    title = "今日灵感",
                    body = "把零散想法写下来，晚一点再慢慢整理。\n手写体配上淡淡背景，会更像一本随身备忘录。",
                )
                app.repository.setPinned(noteId, true)
                app.repository.replaceTagsForNote(noteId, listOf(tagId))
                app.repository.addImage(
                    noteId = noteId,
                    uri = "android.resource://${app.packageName}/drawable/memo_background",
                )
                app.repository.addTodo(noteId)
            }
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            Thread.sleep(1_000)
            scenario.onActivity { activity ->
                saveActivityScreenshot(activity, "handwriting-layout-view.png")
            }
            tap(520f, 430f)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            Thread.sleep(500)
            scenario.onActivity { activity ->
                saveActivityScreenshot(activity, "editor-layout-view.png")
            }
            tap(72f, 88f)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            Thread.sleep(500)
            tap(72f, 88f)
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
            Thread.sleep(500)
            scenario.onActivity { activity ->
                saveActivityScreenshot(activity, "drawer-layout-view.png")
            }
        }
    }

    private fun tap(x: Float, y: Float) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        instrumentation.sendPointerSync(
            MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0),
        )
        instrumentation.sendPointerSync(
            MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0),
        )
    }

    private fun saveActivityScreenshot(activity: Activity, fileName: String) {
        val view = activity.window.decorView.rootView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))

        val outputDir = File(
            activity.getExternalFilesDir(Environment.DIRECTORY_PICTURES),
            "screenshots",
        ).apply { mkdirs() }

        FileOutputStream(File(outputDir, fileName)).use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
    }
}
