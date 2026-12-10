package com.example.memoapp

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.memoapp.ai.AiConnectionTestResult
import com.example.memoapp.ai.AiMemoDraft
import com.example.memoapp.ai.AiMemoService
import com.example.memoapp.ai.AiSettings
import com.example.memoapp.ai.BatchTagSuggestion
import com.example.memoapp.ai.NoteAiAction
import com.example.memoapp.ai.NoteAiResult
import com.example.memoapp.ai.WorkspaceAiAction
import com.example.memoapp.ai.WorkspaceAiActionType
import com.example.memoapp.ai.WorkspaceChatMessage
import com.example.memoapp.ai.WorkspaceQaResult
import com.example.memoapp.data.AndroidMemoPreferences
import com.example.memoapp.data.AndroidNoteImageStorage
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.MemoRepository
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.reminder.ReminderScheduler
import com.example.memoapp.ui.MemoApp
import com.example.memoapp.ui.MemoViewModel
import com.example.memoapp.ui.screen.NoteEditorScreen
import com.example.memoapp.ui.theme.MemoAppTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MemoUiInstrumentedTest {
    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var baseContext: Context
    private lateinit var context: Context
    private lateinit var isolatedFilesDir: File
    private lateinit var testRunId: String
    private val touchedPrefNames = mutableSetOf<String>()
    private lateinit var database: AppDatabase
    private lateinit var imageStorage: AndroidNoteImageStorage
    private lateinit var preferences: AndroidMemoPreferences
    private lateinit var repository: MemoRepository
    private lateinit var viewModel: MemoViewModel

    @Before
    fun setUp() {
        baseContext = ApplicationProvider.getApplicationContext()
        testRunId = UUID.randomUUID().toString().replace("-", "").take(12)
        isolatedFilesDir = File(baseContext.cacheDir, "ui-test-files-$testRunId").apply { mkdirs() }
        context = object : ContextWrapper(baseContext) {
            override fun getApplicationContext(): Context = this
            override fun getFilesDir(): File = isolatedFilesDir
            override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
                val prefixed = "ui_test_${testRunId}_$name"
                touchedPrefNames += prefixed
                return super.getSharedPreferences(prefixed, mode)
            }
        }
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        imageStorage = AndroidNoteImageStorage(context)
        preferences = AndroidMemoPreferences(context)
        preferences.setSearchHistory(emptyList())
        repository = MemoRepository(
            dao = database.noteDao(),
            reminderScheduler = object : ReminderScheduler {
                override fun schedule(note: NoteEntity) = Unit
                override fun cancel(noteId: Long) = Unit
            },
            imageStorage = imageStorage,
        )
        viewModel = MemoViewModel(
            repository = repository,
            saveDebounceMs = 50L,
            preferences = preferences,
        )
    }

    @After
    fun tearDown() {
        database.close()
        isolatedFilesDir.deleteRecursively()
        touchedPrefNames.forEach { prefName ->
            baseContext.deleteSharedPreferences(prefName)
        }
    }

    @Test
    fun multiSelectBatchTrashAndUndoFlow() {
        runBlocking {
            val n1 = repository.createNote()
            repository.updateNoteContent(n1, "待办事项一", "正文一")
            val n2 = repository.createNote()
            repository.updateNoteContent(n2, "待办事项二", "正文二")

            composeRule.setContent {
                MemoAppTheme {
                    MemoApp(
                        viewModel = viewModel,
                        initialNoteId = null,
                        onRequestNotificationPermission = {},
                    )
                }
            }

            composeRule.onNodeWithText("待办事项一").assertIsDisplayed()
            composeRule.onNodeWithText("待办事项二").assertIsDisplayed()

            composeRule.onNodeWithContentDescription("更多选项").performClick()
            composeRule.onNodeWithText("批量选择").performClick()
            composeRule.onNodeWithText("全选").performClick()
            composeRule.onNodeWithText("已选 2 篇").assertIsDisplayed()

            composeRule.onNodeWithText("删除").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("已将 2 篇移入最近删除").assertIsDisplayed()

            composeRule.onNodeWithText("撤销").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("待办事项一").assertIsDisplayed()
            composeRule.onNodeWithText("待办事项二").assertIsDisplayed()
        }
    }

    @Test
    fun searchHighlightTodoSnippetAndHistoryFlow() {
        runBlocking {
            val noteId = repository.createNote()
            repository.updateNoteContent(noteId, "周末计划", "整理房间")
            repository.addTodo(noteId)
            val todo = database.noteDao().getTodosForNote(noteId).single()
            repository.updateTodo(todo, text = "购买手冲咖啡豆")

            composeRule.setContent {
                MemoAppTheme {
                    MemoApp(
                        viewModel = viewModel,
                        initialNoteId = null,
                        onRequestNotificationPermission = {},
                    )
                }
            }

            composeRule.onNodeWithTag("search_input").performTextInput("咖啡豆")
            composeRule.waitForIdle()
            composeRule.onNodeWithText("待办命中：购买手冲咖啡豆").assertIsDisplayed()

            composeRule.onNodeWithText("周末计划").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription("返回").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithContentDescription("清空搜索").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("咖啡豆").assertIsDisplayed()

            composeRule.onNodeWithText("清空").performClick()
            composeRule.waitForIdle()
            assertTrue(viewModel.searchHistory.value.isEmpty())
        }
    }

    @Test
    fun editorUndoRedoTodoBulkToggleAndCopyMarkdownFlow() {
        runBlocking {
            val noteId = repository.createNote()
            repository.updateNoteContent(noteId, "初始标题", "初始正文")
            var copiedText = ""
            lateinit var testSnackbarHostState: SnackbarHostState

            composeRule.setContent {
                MemoAppTheme {
                    val snackbarHostState = remember { SnackbarHostState() }
                    testSnackbarHostState = snackbarHostState
                    val scope = rememberCoroutineScope()
                    val clipboardManager = LocalClipboardManager.current
                    NoteEditorScreen(
                        viewModel = viewModel,
                        noteId = noteId,
                        isNewNote = false,
                        snackbarHostState = snackbarHostState,
                        onShowMessage = { msg, _, _ ->
                            if (msg == "已复制 Markdown") {
                                copiedText = clipboardManager.getText()?.text.orEmpty()
                            }
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        },
                        onOpenNote = {},
                        onBack = {},
                        onRequestNotificationPermission = {},
                    )
                }
            }

            composeRule.waitForIdle()
            composeRule.onNodeWithText("初始正文").assertIsDisplayed()
            composeRule.onNodeWithTag("editor_edit_button").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("撤销").assertDoesNotExist()
            composeRule.onNodeWithTag("editor_done_button").assertDoesNotExist()

            composeRule.onNodeWithTag("editor_edit_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("editor_done_button").assertIsDisplayed()
            composeRule.onNodeWithContentDescription("撤销").assertIsNotEnabled()

            composeRule.onNodeWithTag("editor_body_input").performTextReplacement("修改后的正文")
            composeRule.waitForIdle()
            composeRule.onNodeWithContentDescription("撤销").assertIsEnabled().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("初始正文").assertIsDisplayed()

            composeRule.onNodeWithContentDescription("重做").assertIsEnabled().performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("修改后的正文").assertIsDisplayed()

            composeRule.onAllNodesWithText("添加").onFirst().performClick()
            composeRule.onAllNodesWithText("添加").onFirst().performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("待办清单 · 0/2").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("待办清单 · 0/2").performScrollTo().assertIsDisplayed()

            composeRule.onNodeWithText("全部完成").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("待办清单 · 2/2").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("待办清单 · 2/2").performScrollTo().assertIsDisplayed()
            composeRule.runOnIdle { testSnackbarHostState.currentSnackbarData?.dismiss() }
            composeRule.waitForIdle()

            composeRule.onNodeWithText("全部重置").performScrollTo().performClick()
            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("待办清单 · 0/2").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("待办清单 · 0/2").performScrollTo().assertIsDisplayed()
            composeRule.runOnIdle { testSnackbarHostState.currentSnackbarData?.dismiss() }
            composeRule.waitForIdle()

            composeRule.onNodeWithContentDescription("更多操作").performClick()
            composeRule.onNodeWithText("复制为 Markdown").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithText("已复制 Markdown").assertIsDisplayed()
            assertTrue(copiedText.contains("# 初始标题"))
            assertTrue(copiedText.contains("修改后的正文"))

            composeRule.onNodeWithTag("editor_done_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("editor_edit_button").assertIsDisplayed()
            composeRule.onNodeWithText("修改后的正文").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("待办清单 · 0/2").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("全部完成").assertDoesNotExist()
        }
    }

    @Test
    fun realAndroidZipBackupAndRestoreWithImageFile() {
        runBlocking {
            val rawImageBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 42, 99)
            val tagId = repository.createTag("摄影")
            val noteId = repository.createNote()
            repository.updateNoteContent(noteId, "胶片样张", "包含真实本地图片文件")
            repository.replaceTagsForNote(noteId, listOf(tagId))
            repository.addTodo(noteId)
            val uri = imageStorage.saveImageBytes(noteId, rawImageBytes)
            repository.addImage(noteId, uri)

            val exportedZip = ByteArrayOutputStream().use { out ->
                val res = repository.exportBackupArchive(out)
                assertEquals(1, res.exportedNotes)
                assertEquals(1, res.exportedImages)
                out.toByteArray()
            }

            database.clearAllTables()
            File(context.filesDir, AndroidNoteImageStorage.IMAGE_DIR_NAME).deleteRecursively()

            val importResult = repository.importBackupStream(ByteArrayInputStream(exportedZip))
            assertEquals(1, importResult.importedNotes)
            assertEquals(1, importResult.restoredImages)

            val restored = database.noteDao().getAllNotesWithTodos().single()
            assertEquals("胶片样张", restored.note.title)
            assertEquals(listOf("摄影"), restored.tags.map { it.name })
            assertEquals(1, restored.images.size)
            val restoredBytes = imageStorage.readImageBytes(restored.images.single().uri)
            assertArrayEquals(rawImageBytes, restoredBytes)
        }
    }

    @Test
    fun aiVoiceMemoPreviewAndSaveFlow() {
        runBlocking {
            val futureReminder = System.currentTimeMillis() + 3_600_000L
            val fakeAiService = FakeTestAiService(futureReminder)
            val aiViewModel = MemoViewModel(
                repository = repository,
                saveDebounceMs = 50L,
                preferences = preferences,
                aiMemoService = fakeAiService,
            )

            composeRule.setContent {
                MemoAppTheme {
                    MemoApp(
                        viewModel = aiViewModel,
                        initialNoteId = null,
                        onRequestNotificationPermission = {},
                    )
                }
            }

            composeRule.onNodeWithTag("voice_ai_fab").performClick()
            composeRule.waitForIdle()

            composeRule.onNodeWithTag("ai_transcript_input").performTextInput("明天下午三点开例会并准备周报")
            composeRule.onNodeWithTag("ai_generate_button").performClick()

            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("保存为备忘录").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("项目例会待办").assertIsDisplayed()
            composeRule.onNodeWithText("准备周报").assertIsDisplayed()
            composeRule.onNodeWithText("# 工作").assertIsDisplayed()

            composeRule.onNodeWithTag("ai_confirm_save_button").performClick()

            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("编辑").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor_edit_button").assertIsDisplayed()
            composeRule.onNodeWithText("项目例会待办").assertIsDisplayed()

            val savedNotes = database.noteDao().getAllNotesWithTodos()
            assertEquals(1, savedNotes.size)
            val savedNoteId = savedNotes.single().note.id
            val fullSaved = requireNotNull(database.noteDao().observeNoteWithTodos(savedNoteId).first())
            assertEquals("项目例会待办", fullSaved.note.title)
            assertEquals(listOf("准备周报", "购买咖啡豆"), fullSaved.todos.map { it.text })
            assertEquals(listOf("工作"), fullSaved.tags.map { it.name })
            assertEquals(futureReminder, fullSaved.note.reminderAt)
        }
    }

    @Test
    fun noteAiAssistantAndWorkspaceQaFlow() {
        runBlocking {
            val noteId = repository.createNote()
            repository.updateNoteContent(noteId, "产品发布准备", "周五前需要完成发布说明与回滚演练")
            val aiViewModel = MemoViewModel(
                repository = repository,
                saveDebounceMs = 50L,
                preferences = preferences,
                aiMemoService = FakeTestAiService(System.currentTimeMillis() + 3_600_000L),
            )

            composeRule.setContent {
                MemoAppTheme {
                    MemoApp(
                        viewModel = aiViewModel,
                        initialNoteId = null,
                        onRequestNotificationPermission = {},
                    )
                }
            }

            composeRule.onNodeWithTag("list_ai_workspace_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("workspace_ai_question_input").performTextInput("发布前要准备什么")
            composeRule.onNodeWithTag("workspace_ai_ask_button").performClick()

            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("打开：产品发布准备").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("需要完成发布说明与回滚演练。").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText("打开：产品发布准备").performScrollTo().performClick()

            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("产品发布准备").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("editor_ai_button").performClick()
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("note_ai_action_EXTRACT_TODOS").performScrollTo().performClick()

            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("完成发布说明").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("note_ai_apply_todos").performScrollTo().performClick()

            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithText("待办清单 · 0/2").fetchSemanticsNodes().isNotEmpty()
            }
            val updated = requireNotNull(database.noteDao().observeNoteWithTodos(noteId).first())
            assertEquals(listOf("完成发布说明", "组织回滚演练"), updated.todos.map { it.text })
        }
    }

    @Test
    fun homeCommandBarExecutesTextInstructionAcrossNotes() {
        runBlocking {
            val noteId = repository.createNote()
            repository.updateNoteContent(noteId, "项目周报", "周五提交材料")
            val aiViewModel = MemoViewModel(
                repository = repository,
                saveDebounceMs = 50L,
                preferences = preferences,
                aiMemoService = FakeTestAiService(System.currentTimeMillis() + 3_600_000L),
            )

            composeRule.setContent {
                MemoAppTheme {
                    MemoApp(
                        viewModel = aiViewModel,
                        initialNoteId = null,
                        onRequestNotificationPermission = {},
                    )
                }
            }

            composeRule.onNodeWithTag("home_ai_command_input")
                .performTextInput("把项目周报里的周五改成周六")
            composeRule.onNodeWithTag("home_ai_command_send_button").performClick()

            composeRule.waitUntil(timeoutMillis = 3_000) {
                composeRule.onAllNodesWithTag("workspace_ai_execute_actions_button")
                    .fetchSemanticsNodes()
                    .isNotEmpty()
            }
            composeRule.onNodeWithTag("workspace_ai_execute_actions_button")
                .performScrollTo()
                .performClick()

            composeRule.waitUntil(timeoutMillis = 3_000) {
                runBlocking {
                    database.noteDao().observeNoteWithTodos(noteId).first()?.note?.body == "周六提交材料"
                }
            }
            val updated = requireNotNull(database.noteDao().observeNoteWithTodos(noteId).first())
            assertEquals("周六提交材料", updated.note.body)
        }
    }

    private class FakeTestAiService(
        private val futureReminder: Long,
    ) : AiMemoService {
        override suspend fun testDeepSeekConnection(settings: AiSettings): AiConnectionTestResult =
            AiConnectionTestResult(model = settings.deepSeekModel, latencyMs = 50L)

        override suspend fun transcribeAudio(audioFile: File, settings: AiSettings): String =
            "转写语音文本"

        override suspend fun generateMemoDraft(
            transcript: String,
            existingTagNames: List<String>,
            settings: AiSettings,
            nowMillis: Long,
        ): AiMemoDraft = AiMemoDraft(
            title = "项目例会待办",
            body = "整理内容：$transcript",
            todos = listOf("准备周报", "购买咖啡豆"),
            tagNames = listOf("工作"),
            reminderAt = futureReminder,
        )

        override suspend fun runNoteAction(
            action: NoteAiAction,
            title: String,
            body: String,
            existingTodos: List<String>,
            existingNoteTags: List<String>,
            allTagNames: List<String>,
            customPrompt: String,
            settings: AiSettings,
            nowMillis: Long,
            onStreamUpdate: ((String, Boolean) -> Unit)?,
        ): NoteAiResult = when (action) {
            NoteAiAction.EXTRACT_TODOS -> NoteAiResult(
                action = action,
                suggestedTodos = listOf("完成发布说明", "组织回滚演练"),
            )
            else -> NoteAiResult(action = action, text = "AI 处理结果")
        }

        override suspend fun askWorkspace(
            question: String,
            notes: List<NoteWithTodos>,
            settings: AiSettings,
            nowMillis: Long,
            history: List<WorkspaceChatMessage>,
            focusedNoteIds: Set<Long>,
            onStreamUpdate: ((String, Boolean) -> Unit)?,
        ): WorkspaceQaResult {
            val targetId = notes.firstOrNull()?.note?.id
            return if (question.contains("周五改成周六") && targetId != null) {
                WorkspaceQaResult(
                    answer = "已生成替换周报日期的操作计划。",
                    referencedNoteIds = listOf(targetId),
                    actions = listOf(
                        WorkspaceAiAction(
                            type = WorkspaceAiActionType.REPLACE_TEXT,
                            noteId = targetId,
                            findText = "周五",
                            replaceText = "周六",
                            summary = "将周五替换为周六",
                        ),
                    ),
                )
            } else {
                WorkspaceQaResult(
                    answer = "需要完成发布说明与回滚演练。",
                    referencedNoteIds = targetId?.let { listOf(it) } ?: emptyList(),
                )
            }
        }

        override suspend fun generateDailyBrief(
            notes: List<NoteWithTodos>,
            settings: AiSettings,
            nowMillis: Long,
        ): AiMemoDraft = AiMemoDraft(title = "今日简报", body = "今日关注")

        override suspend fun summarizeSelectedNotes(
            notes: List<NoteWithTodos>,
            allTagNames: List<String>,
            settings: AiSettings,
            nowMillis: Long,
        ): AiMemoDraft = AiMemoDraft(title = "汇总", body = "合并摘要")

        override suspend fun suggestBatchTags(
            notes: List<NoteWithTodos>,
            allTagNames: List<String>,
            settings: AiSettings,
        ): List<BatchTagSuggestion> = emptyList()

        override suspend fun analyzeImageBytes(
            imageBytes: ByteArray,
            mimeType: String,
            prompt: String,
            settings: AiSettings,
        ): String = "OCR 文本"
    }
}
