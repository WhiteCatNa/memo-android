package com.example.memoapp

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Environment
import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.example.memoapp.ai.AiSettingsStore
import com.example.memoapp.ui.MemoApp
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.MemoViewModelFactory
import com.example.memoapp.ui.theme.MemoAppTheme
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class UiScreenshotTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test
    fun captureMinimalLayoutAndVerifyPrimaryNavigation() {
        val app = InstrumentationRegistry.getInstrumentation()
            .targetContext.applicationContext as MemoApplication
        AiSettingsStore(app).clear()
        runBlocking {
            app.database.clearAllTables()
            val noteId = app.repository.createNote()
            val tagId = app.repository.createTag("灵感", "✨")
            app.repository.updateNoteContent(
                noteId, "今日灵感", "把零散想法写下来，晚一点再慢慢整理。\n留白让思绪更清晰。",
            )
            app.repository.setPinned(noteId, true)
            app.repository.replaceTagsForNote(noteId, listOf(tagId))
            app.repository.addTodo(noteId)
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            waitForText("今日灵感")
            scenario.onActivity { saveActivityScreenshot(it, "minimal-list.png") }
            compose.onNodeWithText("今日灵感").performClick()
            compose.onNodeWithContentDescription("正文").assertIsDisplayed()
            compose.onNodeWithContentDescription("AI 助手").performClick()
            waitForText("服务基础地址")
            compose.onNodeWithText("服务基础地址").assertIsDisplayed()
            compose.onNodeWithContentDescription("关闭 AI 助手").performClick()
            compose.waitForIdle()
            scenario.onActivity { saveActivityScreenshot(it, "minimal-editor.png") }

            scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
            waitForText("全部笔记")
            compose.onNodeWithContentDescription("搜索笔记").performTextInput("不存在的关键词")
            waitForText("没有找到相关笔记")
            compose.onNodeWithContentDescription("清空搜索").performClick()
            waitForText("今日灵感")
            compose.onNodeWithContentDescription("打开分类").performClick()
            compose.onNodeWithText("我的标签").assertIsDisplayed()
            scenario.onActivity { saveActivityScreenshot(it, "minimal-drawer.png") }
            compose.onNodeWithText("已归档").performClick()
            waitForText("从一个想法开始")

            scenario.onActivity { activity ->
                val viewModel = ViewModelProvider(
                    activity, MemoViewModelFactory(app),
                )[MemoViewModel::class.java]
                viewModel.setFilter(com.example.memoapp.data.NoteFilter.All)
                activity.setContent {
                    MemoAppTheme(darkTheme = true) {
                        MemoApp(viewModel, initialNoteId = null, onRequestNotificationPermission = {})
                    }
                }
            }
            waitForText("今日灵感")
            scenario.onActivity { saveActivityScreenshot(it, "minimal-list-dark.png") }
        }
    }

    private fun waitForText(text: String) {
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
        compose.waitForIdle()
    }

    private fun saveActivityScreenshot(activity: Activity, fileName: String) {
        val view = activity.window.decorView.rootView
        val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        val outputDir = File(
            activity.getExternalFilesDir(Environment.DIRECTORY_PICTURES), "screenshots",
        ).apply { mkdirs() }
        FileOutputStream(File(outputDir, fileName)).use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
        }
        bitmap.recycle()
    }
}
