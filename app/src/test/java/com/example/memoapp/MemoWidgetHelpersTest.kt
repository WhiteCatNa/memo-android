package com.example.memoapp

import android.content.ContentResolver
import android.content.Intent
import com.example.memoapp.data.NoteDao
import com.example.memoapp.data.NoteEntity
import com.example.memoapp.data.NoteImageEntity
import com.example.memoapp.data.NoteWithTodos
import com.example.memoapp.data.TagEntity
import com.example.memoapp.data.TodoItemEntity
import com.example.memoapp.widget.MemoOverviewWidgetProvider
import com.example.memoapp.widget.MemoWidgetActionReceiver
import com.example.memoapp.widget.MemoWidgetRefresher
import com.example.memoapp.widget.OverviewWidgetUpdateCoordinator
import com.example.memoapp.widget.WidgetToggleRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoWidgetHelpersTest {

    private fun testNoteWithTodos(
        note: NoteEntity,
        todos: List<TodoItemEntity> = emptyList(),
        images: List<NoteImageEntity> = emptyList(),
        tags: List<TagEntity> = emptyList(),
    ): NoteWithTodos = NoteWithTodos(
        note = note,
        todos = todos,
        images = images,
        tags = tags,
    )

    @Test
    fun buildOverviewWidgetItemsPrioritizesRemindersTodosAndPinnedNotes() {
        val notes = listOf(
            testNoteWithTodos(
                note = NoteEntity(
                    id = 1L,
                    title = "普通活跃笔记",
                    body = "正文",
                    isPinned = false,
                    updatedAt = 100L,
                ),
            ),
            testNoteWithTodos(
                note = NoteEntity(
                    id = 2L,
                    title = "置顶笔记",
                    body = "重要内容",
                    isPinned = true,
                    updatedAt = 50L,
                ),
            ),
            testNoteWithTodos(
                note = NoteEntity(
                    id = 3L,
                    title = "较晚提醒",
                    reminderAt = 2_000L,
                    reminderDone = false,
                    updatedAt = 200L,
                ),
            ),
            testNoteWithTodos(
                note = NoteEntity(
                    id = 4L,
                    title = "",
                    body = "无标题但有首行\n第二行",
                    reminderAt = 1_000L,
                    reminderDone = false,
                    updatedAt = 150L,
                ),
                todos = listOf(
                    TodoItemEntity(id = 11L, noteId = 4L, text = "已完成待办", isDone = true, position = 0),
                    TodoItemEntity(id = 12L, noteId = 4L, text = "买车票", isDone = false, position = 1),
                ),
            ),
        )

        val items = MemoOverviewWidgetProvider.buildOverviewWidgetItems(notes) { millis -> "T$millis" }
        assertEquals(5, items.size)

        // 前两条按提醒时间升序排列
        assertEquals(4L, items[0].noteId)
        assertEquals("无标题但有首行", items[0].title)
        assertEquals("提醒 T1000", items[0].meta)
        assertNull(items[0].todoId)

        assertEquals(3L, items[1].noteId)
        assertEquals("较晚提醒", items[1].title)
        assertEquals("提醒 T2000", items[1].meta)

        // 接着补充未完成待办
        assertEquals(4L, items[2].noteId)
        assertEquals("买车票", items[2].title)
        assertEquals(12L, items[2].todoId)
        assertEquals("备忘录", items[2].meta)

        // 剩余位置按置顶优先、更新时间降序补齐未出现过的活跃笔记
        assertEquals(2L, items[3].noteId)
        assertEquals("置顶笔记", items[3].title)
        assertEquals("置顶", items[3].meta)

        assertEquals(1L, items[4].noteId)
        assertEquals("普通活跃笔记", items[4].title)
        assertEquals("", items[4].meta)
    }

    @Test
    fun buildOverviewWidgetItemsExcludesTrashedAndArchivedNotesAndCapsRemindersAtThree() {
        val notes = listOf(
            testNoteWithTodos(
                note = NoteEntity(id = 1L, title = "已删除提醒", deletedAt = 999L, reminderAt = 100L, reminderDone = false),
                todos = listOf(TodoItemEntity(id = 1L, noteId = 1L, text = "废纸篓待办", isDone = false)),
            ),
            testNoteWithTodos(
                note = NoteEntity(id = 2L, title = "已归档提醒", isArchived = true, reminderAt = 200L, reminderDone = false),
            ),
            testNoteWithTodos(
                note = NoteEntity(id = 3L, title = "提醒1", reminderAt = 300L, reminderDone = false),
            ),
            testNoteWithTodos(
                note = NoteEntity(id = 4L, title = "提醒2", reminderAt = 400L, reminderDone = false),
            ),
            testNoteWithTodos(
                note = NoteEntity(id = 5L, title = "提醒3", reminderAt = 500L, reminderDone = false),
            ),
            testNoteWithTodos(
                note = NoteEntity(id = 6L, title = "提醒4", reminderAt = 600L, reminderDone = false),
            ),
        )

        val items = MemoOverviewWidgetProvider.buildOverviewWidgetItems(notes) { "F$it" }
        assertEquals(4, items.size)
        // 仅取前 3 条提醒，第 4 条作为普通活跃笔记补入
        assertEquals(listOf("提醒1", "提醒2", "提醒3", "提醒4"), items.map { it.title })
        assertTrue(items.take(3).all { it.meta.startsWith("提醒 ") })
        assertEquals("", items[3].meta)
    }

    @Test
    fun memoWidgetRefresherExposesDistinctQuickActionConstants() {
        val actions = listOf(
            MemoWidgetRefresher.ACTION_QUICK_NEW_NOTE,
            MemoWidgetRefresher.ACTION_QUICK_VOICE_MEMO,
            MemoWidgetRefresher.ACTION_QUICK_AI_WORKSPACE,
            MemoWidgetRefresher.ACTION_QUICK_VISION_MEMO,
        )
        assertEquals(4, actions.distinct().size)
        assertTrue(actions.all { it.startsWith("com.example.memoapp.action.") })
    }

    @Test
    fun widgetActionReceiverParsesToggleExtrasSafelyAgainstMalformedPayloads() {
        assertNull(
            MemoWidgetActionReceiver.parseToggleRequest(
                action = "com.example.other.UNEXPECTED",
                readTodoId = { 10L },
                readNoteId = { 1L },
            ),
        )
        assertNull(
            MemoWidgetActionReceiver.parseToggleRequest(
                action = MemoWidgetActionReceiver.ACTION_TOGGLE_TODO,
                readTodoId = { throw RuntimeException("simulated BadParcelableException") },
                readNoteId = { 1L },
            ),
        )
        assertNull(
            MemoWidgetActionReceiver.parseToggleRequest(
                action = MemoWidgetActionReceiver.ACTION_TOGGLE_TODO,
                readTodoId = { 0L },
                readNoteId = { 1L },
            ),
        )
        assertEquals(
            WidgetToggleRequest(todoId = 12L, noteId = 4L),
            MemoWidgetActionReceiver.parseToggleRequest(
                action = MemoWidgetActionReceiver.ACTION_TOGGLE_TODO,
                readTodoId = { 12L },
                readNoteId = { 4L },
            ),
        )
        assertEquals(
            WidgetToggleRequest(todoId = 12L, noteId = -1L),
            MemoWidgetActionReceiver.parseToggleRequest(
                action = MemoWidgetActionReceiver.ACTION_TOGGLE_TODO,
                readTodoId = { 12L },
                readNoteId = { throw RuntimeException("malformed noteId extra") },
            ),
        )
    }

    @Test
    fun widgetActionReceiverSerializesConcurrentDoubleTapsAndRollsBackPartialWrites() = runTest {
        val baseDao = FakeNoteDao()
        val activeNoteId = baseDao.insertNote(NoteEntity(title = "清单笔记", updatedAt = 100L))
        val todoId = baseDao.insertTodo(TodoItemEntity(noteId = activeNoteId, text = "示例待办", isDone = false, position = 0))
        val trashedNoteId = baseDao.insertNote(NoteEntity(title = "回收站笔记", deletedAt = 100L))
        val trashedTodoId = baseDao.insertTodo(TodoItemEntity(noteId = trashedNoteId, text = "已删待办", isDone = false))

        // 注入读取延迟，验证两次并发双击通过 Mutex 串行执行而不丢失第二次翻转
        val delayedDao = object : NoteDao by baseDao {
            override suspend fun getNoteWithTodos(noteId: Long): NoteWithTodos? {
                delay(50L)
                return baseDao.getNoteWithTodos(noteId)
            }
        }
        val testMutex = Mutex()
        var nowTick = 500L
        val results = listOf(
            async {
                MemoWidgetActionReceiver.toggleTodoIfActive(
                    dao = delayedDao,
                    todoId = todoId,
                    noteId = activeNoteId,
                    nowProvider = { ++nowTick },
                    mutex = testMutex,
                )
            },
            async {
                MemoWidgetActionReceiver.toggleTodoIfActive(
                    dao = delayedDao,
                    todoId = todoId,
                    noteId = activeNoteId,
                    nowProvider = { ++nowTick },
                    mutex = testMutex,
                )
            },
        ).awaitAll()

        assertEquals(listOf(true, true), results)
        // 连续两次翻转：false -> true -> false
        assertFalse(baseDao.getTodosForNote(activeNoteId).first().isDone)
        assertEquals(502L, baseDao.getNote(activeNoteId)?.updatedAt)

        // 回收站笔记的待办不允许被小组件修改
        assertFalse(
            MemoWidgetActionReceiver.toggleTodoIfActive(
                dao = baseDao,
                todoId = trashedTodoId,
                noteId = trashedNoteId,
                mutex = testMutex,
            ),
        )
        assertFalse(baseDao.getTodosForNote(trashedNoteId).first().isDone)

        // 事务内 touchNote 失败时，updateTodo 必须整体回滚，杜绝部分写入
        val failingTouchDao = object : NoteDao by baseDao {
            override suspend fun touchNote(noteId: Long, updatedAt: Long) {
                throw IllegalStateException("simulated touchNote failure")
            }
        }
        val failed = runCatching {
            MemoWidgetActionReceiver.toggleTodoIfActive(
                dao = failingTouchDao,
                todoId = todoId,
                noteId = activeNoteId,
                nowProvider = { 999L },
                mutex = testMutex,
            )
        }.isFailure
        assertTrue(failed)
        assertFalse(baseDao.getTodosForNote(activeNoteId).first().isDone)
        assertEquals(502L, baseDao.getNote(activeNoteId)?.updatedAt)
    }

    @Test
    fun overviewWidgetUpdateCoordinatorSerializesCoalescesAndTimesOutSafely() = runTest {
        val coordinator = OverviewWidgetUpdateCoordinator()
        val firstLoadStarted = CompletableDeferred<Unit>()
        val allowFirstLoadToFinish = CompletableDeferred<Unit>()
        var currentVersion = "v1"
        var loadCount = 0
        val applied = mutableListOf<Pair<List<Int>, String>>()

        val firstJob = async {
            coordinator.runSerializedUpdate(
                appWidgetIds = intArrayOf(1),
                loadData = {
                    loadCount++
                    val snap = currentVersion
                    firstLoadStarted.complete(Unit)
                    allowFirstLoadToFinish.await()
                    snap
                },
                applyUpdate = { ids, data ->
                    applied += ids.toList() to data
                },
            )
        }

        firstLoadStarted.await()
        currentVersion = "v2"

        // 在第一次刷新阻塞期间到达的两次并发刷新应排队并合并为一次最新快照，覆盖全部 widgetId
        val secondJob = async {
            coordinator.runSerializedUpdate(
                appWidgetIds = intArrayOf(1),
                loadData = {
                    loadCount++
                    currentVersion
                },
                applyUpdate = { ids, data ->
                    applied += ids.toList() to data
                },
            )
        }
        val thirdJob = async {
            coordinator.runSerializedUpdate(
                appWidgetIds = intArrayOf(2),
                loadData = {
                    loadCount++
                    currentVersion
                },
                applyUpdate = { ids, data ->
                    applied += ids.toList() to data
                },
            )
        }

        // 让 secondJob / thirdJob 挂起在互斥锁上
        delay(10L)
        allowFirstLoadToFinish.complete(Unit)

        assertTrue(firstJob.await())
        val burstOutcomes = listOf(secondJob.await(), thirdJob.await())
        assertEquals(1, burstOutcomes.count { it })
        assertEquals(2, loadCount)
        assertEquals(2, applied.size)
        assertEquals(listOf(1) to "v1", applied[0])
        assertEquals(setOf(1, 2), applied[1].first.toSet())
        assertEquals("v2", applied[1].second)

        // 验证超时保护会及时收敛并调用 finish()
        var finishCalls = 0
        MemoOverviewWidgetProvider.runWithBroadcastTimeout(
            timeoutMs = 200L,
            onFinish = { finishCalls++ },
        ) {
            delay(5_000L)
        }
        assertEquals(1, finishCalls)

        var actionFinishCalls = 0
        MemoWidgetActionReceiver.runWithBroadcastTimeout(
            timeoutMs = 200L,
            onFinish = { actionFinishCalls++ },
        ) {
            delay(5_000L)
        }
        assertEquals(1, actionFinishCalls)
    }

    @Test
    fun mainActivityGuardsHistoryReplayAndValidatesSharedImageUris() {
        // 1. Recents 历史恢复标记拦截
        assertTrue(MainActivity.shouldIgnoreIncomingIntentFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY))
        assertTrue(
            MainActivity.shouldIgnoreIncomingIntentFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY,
            ),
        )
        assertFalse(
            MainActivity.shouldIgnoreIncomingIntentFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP,
            ),
        )
        assertFalse(MainActivity.shouldIgnoreIncomingIntentFlags(0))

        // 2. 分享图片 URI scheme 与 authority 安全校验
        val selfPkg = "com.example.memoapp"
        val resolver: (String) -> String? = { authority ->
            when (authority) {
                "com.example.memoapp.fileprovider" -> selfPkg
                "com.example.memoapp.internalprovider" -> selfPkg
                "media" -> "com.android.providers.media.module"
                else -> null
            }
        }

        // 拒绝 file://、特殊设备路径、大写/其他 scheme、空白 authority、本应用 FileProvider 及其变体
        assertFalse(MainActivity.isAllowedSharedImageUriParts("file", "", selfPkg, resolver))
        assertFalse(MainActivity.isAllowedSharedImageUriParts("file", "localhost", selfPkg, resolver))
        assertFalse(MainActivity.isAllowedSharedImageUriParts("FILE", "media", selfPkg, resolver))
        assertFalse(MainActivity.isAllowedSharedImageUriParts("android.resource", selfPkg, selfPkg, resolver))
        assertFalse(MainActivity.isAllowedSharedImageUriParts(null, "media", selfPkg, resolver))
        assertFalse(MainActivity.isAllowedSharedImageUriParts(ContentResolver.SCHEME_CONTENT, null, selfPkg, resolver))
        assertFalse(MainActivity.isAllowedSharedImageUriParts(ContentResolver.SCHEME_CONTENT, "   ", selfPkg, resolver))
        assertFalse(
            MainActivity.isAllowedSharedImageUriParts(
                ContentResolver.SCHEME_CONTENT,
                "com.example.memoapp.fileprovider",
                selfPkg,
                resolver,
            ),
        )
        assertFalse(
            MainActivity.isAllowedSharedImageUriParts(
                ContentResolver.SCHEME_CONTENT,
                "0@com.example.memoapp.fileprovider",
                selfPkg,
                resolver,
            ),
        )
        assertFalse(
            MainActivity.isAllowedSharedImageUriParts(
                ContentResolver.SCHEME_CONTENT,
                "COM.EXAMPLE.MEMOAPP.FILEPROVIDER:80",
                selfPkg,
                resolver,
            ),
        )
        assertFalse(
            MainActivity.isAllowedSharedImageUriParts(
                ContentResolver.SCHEME_CONTENT,
                "com.example.memoapp.internalprovider",
                selfPkg,
                resolver,
            ),
        )

        // 允许合法第三方 content:// 提供者（含工作空间前缀与受 Android 11+ 包可见性隐藏的外部图库）
        assertTrue(MainActivity.isAllowedSharedImageUriParts(ContentResolver.SCHEME_CONTENT, "media", selfPkg, resolver))
        assertTrue(MainActivity.isAllowedSharedImageUriParts(ContentResolver.SCHEME_CONTENT, "10@media", selfPkg, resolver))
        assertTrue(
            MainActivity.isAllowedSharedImageUriParts(
                ContentResolver.SCHEME_CONTENT,
                "com.example.externalgallery.provider",
                selfPkg,
                resolver,
            ),
        )

        // 3. 分享图片收集到达 MAX_SHARED_IMAGES 或上限后提前中止遍历
        var consumedValid = 0
        val validSequence = sequence {
            for (i in 1..30) {
                consumedValid++
                yield("content://media/external/images/media/$i")
            }
        }
        val collected = MainActivity.collectAllowedSharedImages(validSequence) { true }
        assertEquals(MainActivity.MAX_SHARED_IMAGES, collected.size)
        assertEquals(MainActivity.MAX_SHARED_IMAGES, consumedValid)

        var consumedInvalid = 0
        val invalidSequence = sequence {
            for (i in 1..200) {
                consumedInvalid++
                yield("file:///tmp/fake_$i.jpg")
            }
        }
        val rejected = MainActivity.collectAllowedSharedImages(invalidSequence) { false }
        assertTrue(rejected.isEmpty())
        assertEquals(MainActivity.MAX_INSPECTED_SHARED_ITEMS, consumedInvalid)
    }
}
