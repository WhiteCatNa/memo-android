package com.example.memoapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.memoapp.R
import com.example.memoapp.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private data class OverviewWidgetItem(
    val noteId: Long,
    val title: String,
    val meta: String,
    val todoId: Long? = null,
    val todoDone: Boolean = false,
)

/**
 * 桌面「素笺 · 今日待办与提醒」小组件（4x2 可缩放）：
 * 优先展示未触发提醒与未完成待办，支持直接在桌面点选待办完成状态并一键跳转对应笔记。
 */
class MemoOverviewWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        if (appWidgetIds.isEmpty()) return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val items = loadTopItems(context)
                appWidgetIds.forEach { widgetId ->
                    val views = buildRemoteViews(context, items)
                    appWidgetManager.updateAppWidget(widgetId, views)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_TOGGLE_TODO) {
            val todoId = intent.getLongExtra(EXTRA_TODO_ID, -1L)
            if (todoId > 0L) {
                val pendingResult = goAsync()
                CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                    try {
                        val dao = AppDatabase.getInstance(context.applicationContext).noteDao()
                        val target = dao.getAllNotesWithTodos()
                            .flatMap { it.todos }
                            .firstOrNull { it.id == todoId }
                        if (target != null) {
                            val now = System.currentTimeMillis()
                            dao.updateTodo(target.copy(isDone = !target.isDone, updatedAt = now))
                            dao.touchNote(target.noteId, now)
                        }
                        MemoWidgetRefresher.refreshAll(context)
                    } finally {
                        pendingResult.finish()
                    }
                }
            }
            return
        }
        super.onReceive(context, intent)
    }

    private suspend fun loadTopItems(context: Context): List<OverviewWidgetItem> {
        val dao = AppDatabase.getInstance(context.applicationContext).noteDao()
        val activeNotes = dao.getAllNotesWithTodos()
            .filter { !it.note.isTrashed && !it.note.isArchived }

        val timeFmt = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault())
        val items = mutableListOf<OverviewWidgetItem>()

        // 1. 先展示未触发的提醒条目
        activeNotes
            .filter { it.note.reminderAt != null && !it.note.reminderDone }
            .sortedBy { it.note.reminderAt }
            .take(3)
            .forEach { entry ->
                val title = entry.note.title.ifBlank {
                    entry.note.body.lineSequence().firstOrNull().orEmpty().ifBlank { "提醒备忘录" }
                }
                val whenStr = entry.note.reminderAt?.let { timeFmt.format(Date(it)) }.orEmpty()
                items += OverviewWidgetItem(
                    noteId = entry.note.id,
                    title = title,
                    meta = "提醒 $whenStr",
                )
            }

        // 2. 补充未完成待办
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

        // 3. 若不足则补近期活跃笔记
        if (items.size < MAX_ROWS) {
            val usedIds = items.map { it.noteId }.toSet()
            activeNotes
                .filter { it.note.id !in usedIds }
                .sortedWith(compareByDescending<com.example.memoapp.data.NoteWithTodos> { it.note.isPinned }.thenByDescending { it.note.updatedAt })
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

    private fun buildRemoteViews(
        context: Context,
        items: List<OverviewWidgetItem>,
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_memo_overview)
        views.setOnClickPendingIntent(
            R.id.widget_btn_new,
            MemoWidgetRefresher.launchActionPendingIntent(context, 4101, MemoWidgetRefresher.ACTION_QUICK_NEW_NOTE),
        )
        views.setOnClickPendingIntent(
            R.id.widget_btn_voice,
            MemoWidgetRefresher.launchActionPendingIntent(context, 4102, MemoWidgetRefresher.ACTION_QUICK_VOICE_MEMO),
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
                    MemoWidgetRefresher.openNotePendingIntent(context, 4200 + i, item.noteId),
                )
                if (item.todoId != null) {
                    views.setTextViewText(checkIds[i], if (item.todoDone) "✓" else "○")
                    val toggleIntent = Intent(context, MemoOverviewWidgetProvider::class.java).apply {
                        action = ACTION_TOGGLE_TODO
                        putExtra(EXTRA_TODO_ID, item.todoId)
                    }
                    val togglePending = PendingIntent.getBroadcast(
                        context,
                        4300 + i,
                        toggleIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                    )
                    views.setOnClickPendingIntent(checkIds[i], togglePending)
                } else {
                    views.setTextViewText(checkIds[i], "•")
                    views.setOnClickPendingIntent(
                        checkIds[i],
                        MemoWidgetRefresher.openNotePendingIntent(context, 4400 + i, item.noteId),
                    )
                }
            }
        }
        return views
    }

    companion object {
        private const val MAX_ROWS = 5
        private const val ACTION_TOGGLE_TODO = "com.example.memoapp.widget.ACTION_TOGGLE_TODO"
        private const val EXTRA_TODO_ID = "extra_todo_id"
    }
}
