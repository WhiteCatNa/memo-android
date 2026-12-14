package com.example.memoapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.BadParcelableException
import android.view.View
import android.widget.RemoteViews
import com.example.memoapp.R
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.NoteWithTodos
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal data class OverviewWidgetItem(
    val noteId: Long,
    val title: String,
    val meta: String,
    val todoId: Long? = null,
    val todoDone: Boolean = false,
)

/**
 * 串行合并桌面小组件刷新请求，避免并发刷新导致旧快照覆盖新状态或高频全库重复扫描。
 */
internal class OverviewWidgetUpdateCoordinator(
    private val mutex: Mutex = Mutex(),
) {
    private val stateLock = Any()
    private val pendingWidgetIds = LinkedHashSet<Int>()
    private var requestedGeneration = 0L
    private var completedGeneration = 0L

    suspend fun <T> runSerializedUpdate(
        appWidgetIds: IntArray,
        loadData: suspend () -> T,
        applyUpdate: suspend (IntArray, T) -> Unit,
    ): Boolean {
        if (appWidgetIds.isEmpty()) return false
        val myGeneration = synchronized(stateLock) {
            appWidgetIds.forEach { pendingWidgetIds.add(it) }
            ++requestedGeneration
        }
        return mutex.withLock {
            val snapshot = synchronized(stateLock) {
                if (completedGeneration >= myGeneration) {
                    null
                } else {
                    val mergedIds = LinkedHashSet<Int>(pendingWidgetIds.size + appWidgetIds.size).apply {
                        addAll(pendingWidgetIds)
                        appWidgetIds.forEach { add(it) }
                    }.toIntArray()
                    pendingWidgetIds.clear()
                    requestedGeneration to mergedIds
                }
            } ?: return@withLock false

            val (targetGeneration, idsToUpdate) = snapshot
            try {
                val data = loadData()
                applyUpdate(idsToUpdate, data)
                synchronized(stateLock) {
                    if (targetGeneration > completedGeneration) {
                        completedGeneration = targetGeneration
                    }
                }
                true
            } catch (t: Throwable) {
                synchronized(stateLock) {
                    idsToUpdate.forEach { pendingWidgetIds.add(it) }
                }
                throw t
            }
        }
    }
}

/**
 * 桌面「素笺 · 今日待办与提醒」小组件（4x2 可缩放）：
 * 优先展示未触发提醒与未完成待办，支持直接在桌面点选待办完成状态并一键跳转对应笔记。
 */
class MemoOverviewWidgetProvider : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        // 明确拒绝直接投递至导出 Provider 的内部勾选动作（该动作已迁移至非导出 MemoWidgetActionReceiver）
        if (intent.action == MemoWidgetActionReceiver.ACTION_TOGGLE_TODO) return
        try {
            super.onReceive(context, intent)
        } catch (_: BadParcelableException) {
            // 防御外部伪造畸形 Parcelable Extra 导致进程崩溃
        } catch (_: RuntimeException) {
            // 防御外部畸形 Bundle/Extra 类型不匹配异常
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val appContext = context.applicationContext
        val idsCopy = appWidgetIds.copyOf()
        val pendingResult: PendingResult? = goAsync()
        var launched = false
        try {
            widgetScope.launch {
                runWithBroadcastTimeout(
                    timeoutMs = WIDGET_BROADCAST_TIMEOUT_MS,
                    onFinish = { pendingResult?.finish() },
                ) {
                    updateCoordinator.runSerializedUpdate(
                        appWidgetIds = idsCopy,
                        loadData = { loadTopItems(appContext) },
                        applyUpdate = { targetIds, items ->
                            targetIds.forEach { widgetId ->
                                val views = buildRemoteViews(appContext, items)
                                appWidgetManager.updateAppWidget(widgetId, views)
                            }
                        },
                    )
                }
            }
            launched = true
        } finally {
            if (!launched) {
                pendingResult?.finish()
            }
        }
    }

    private suspend fun loadTopItems(appContext: Context): List<OverviewWidgetItem> {
        val dao = AppDatabase.getInstance(appContext).noteDao()
        val activeNotes = dao.observeNotes(query = "", filterType = 0, tagId = null)
            .first()
            .map { entry ->
                NoteWithTodos(
                    note = entry.note,
                    todos = entry.todos,
                    images = entry.images,
                    tags = entry.tags,
                )
            }
        val timeFmt = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault())
        return buildOverviewWidgetItems(activeNotes) { millis ->
            timeFmt.format(Date(millis))
        }
    }

    private fun buildRemoteViews(
        appContext: Context,
        items: List<OverviewWidgetItem>,
    ): RemoteViews {
        val views = RemoteViews(appContext.packageName, R.layout.widget_memo_overview)
        views.setOnClickPendingIntent(
            R.id.widget_btn_new,
            MemoWidgetRefresher.launchActionPendingIntent(appContext, 4101, MemoWidgetRefresher.ACTION_QUICK_NEW_NOTE),
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_voice,
            MemoWidgetRefresher.launchActionPendingIntent(appContext, 4102, MemoWidgetRefresher.ACTION_QUICK_VOICE_MEMO),
        )
        views.setViewVisibility(R.id.widget_empty_text, if (items.isEmpty()) View.VISIBLE else View.GONE)

        val rowIds = intArrayOf(
            R.id.widget_row_0, R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3, R.id.widget_row_4,
        )
        val checkIds = intArrayOf(
            R.id.widget_check_0, R.id.widget_check_1, R.id.widget_check_2, R.id.widget_check_3, R.id.widget_check_4,
        )
        val textIds = intArrayOf(
            R.id.widget_text_0, R.id.widget_text_1, R.id.widget_text_2, R.id.widget_text_3, R.id.widget_text_4,
        )
        val metaIds = intArrayOf(
            R.id.widget_meta_0, R.id.widget_meta_1, R.id.widget_meta_2, R.id.widget_meta_3, R.id.widget_meta_4,
        )

        for (i in 0 until MAX_ROWS) {
            val item = items.getOrNull(i)
            if (item == null) {
                views.setViewVisibility(rowIds[i], View.GONE)
            } else {
                views.setViewVisibility(rowIds[i], View.VISIBLE)
                views.setTextViewText(textIds[i], item.title)
                views.setTextViewText(metaIds[i], item.meta)
                views.setOnClickPendingIntent(
                    rowIds[i],
                    MemoWidgetRefresher.openNotePendingIntent(appContext, 4200 + i, item.noteId),
                )
                if (item.todoId != null) {
                    views.setTextViewText(checkIds[i], if (item.todoDone) "✓" else "○")
                    val toggleIntent = Intent(appContext, MemoWidgetActionReceiver::class.java).apply {
                        action = MemoWidgetActionReceiver.ACTION_TOGGLE_TODO
                        putExtra(MemoWidgetActionReceiver.EXTRA_TODO_ID, item.todoId)
                        putExtra(MemoWidgetActionReceiver.EXTRA_NOTE_ID, item.noteId)
                    }
                    val togglePending = PendingIntent.getBroadcast(
                        appContext,
                        4300 + i,
                        toggleIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setOnClickPendingIntent(checkIds[i], togglePending)
                } else {
                    views.setTextViewText(checkIds[i], "•")
                    views.setOnClickPendingIntent(
                        checkIds[i],
                        MemoWidgetRefresher.openNotePendingIntent(appContext, 4400 + i, item.noteId),
                    )
                }
            }
        }
        return views
    }

    companion object {
        private const val MAX_ROWS = 5
        internal const val WIDGET_BROADCAST_TIMEOUT_MS = 8_000L

        private val widgetScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val updateCoordinator = OverviewWidgetUpdateCoordinator()

        internal suspend fun runWithBroadcastTimeout(
            timeoutMs: Long = WIDGET_BROADCAST_TIMEOUT_MS,
            onFinish: () -> Unit,
            block: suspend () -> Unit,
        ) {
            try {
                withTimeout(timeoutMs) {
                    block()
                }
            } catch (_: TimeoutCancellationException) {
                // 超出广播安全窗口时及时结束，避免触发 Broadcast ANR
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Exception) {
                // 小组件后台刷新兜底，避免数据库或 IPC 瞬态异常触发进程崩溃
            } finally {
                withContext(NonCancellable) {
                    onFinish()
                }
            }
        }

        /**
         * 纯 Kotlin 规划桌面小组件展示条目：优先未触发提醒，其次未完成待办，最后置顶与近期活跃笔记。
         */
        internal fun buildOverviewWidgetItems(
            allNotes: List<NoteWithTodos>,
            formatReminderTime: (Long) -> String,
        ): List<OverviewWidgetItem> {
            val activeNotes = allNotes.filter { !it.note.isTrashed && !it.note.isArchived }
            val items = mutableListOf<OverviewWidgetItem>()

            activeNotes
                .filter { it.note.reminderAt != null && !it.note.reminderDone }
                .sortedBy { it.note.reminderAt }
                .take(3)
                .forEach { entry ->
                    val title = entry.note.title.ifBlank {
                        entry.note.body.lineSequence().firstOrNull().orEmpty().ifBlank { "提醒备忘录" }
                    }
                    val whenStr = entry.note.reminderAt?.let(formatReminderTime).orEmpty()
                    items += OverviewWidgetItem(
                        noteId = entry.note.id,
                        title = title,
                        meta = "提醒 $whenStr",
                    )
                }

            if (items.size < MAX_ROWS) {
                val pendingTodos = activeNotes.flatMap { entry ->
                    val noteTitle = entry.note.title.ifBlank { "备忘录" }
                    entry.todos
                        .sortedWith(compareBy({ it.position }, { it.id }))
                        .filter { !it.isDone && it.text.isNotBlank() }
                        .map { todo ->
                            OverviewWidgetItem(
                                noteId = entry.note.id,
                                title = todo.text.trim(),
                                meta = noteTitle.take(8),
                                todoId = todo.id,
                                todoDone = todo.isDone,
                            )
                        }
                }
                pendingTodos.take(MAX_ROWS - items.size).forEach { items += it }
            }

            if (items.size < MAX_ROWS) {
                val usedIds = items.map { it.noteId }.toSet()
                activeNotes
                    .filter { it.note.id !in usedIds }
                    .sortedWith(
                        compareByDescending<NoteWithTodos> { it.note.isPinned }
                            .thenByDescending { it.note.updatedAt },
                    )
                    .take(MAX_ROWS - items.size)
                    .forEach { entry ->
                        val title = entry.note.title.ifBlank {
                            entry.note.body.lineSequence().firstOrNull().orEmpty().ifBlank { "无标题笔记" }
                        }
                        items += OverviewWidgetItem(
                            noteId = entry.note.id,
                            title = title,
                            meta = if (entry.note.isPinned) "置顶" else "",
                        )
                    }
            }
            return items.take(MAX_ROWS)
        }
    }
}
