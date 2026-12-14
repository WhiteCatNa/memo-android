package com.example.memoapp.widget

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.room.withTransaction
import com.example.memoapp.data.AppDatabase
import com.example.memoapp.data.NoteDao
import com.example.memoapp.data.TodoItemEntity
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

internal data class WidgetToggleRequest(
    val todoId: Long,
    val noteId: Long,
)

/**
 * 内部非导出广播接收器（android:exported="false"）：
 * 仅接收本应用小组件 PendingIntent 发出的待办勾选动作，阻止第三方应用伪造广播篡改待办，
 * 并通过串行互斥锁、数据库事务与超时保护避免丢失点击、部分写入和广播 ANR。
 */
class MemoWidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val request = parseToggleRequest(
            action = intent.action,
            readTodoId = { intent.getLongExtra(EXTRA_TODO_ID, -1L) },
            readNoteId = { intent.getLongExtra(EXTRA_NOTE_ID, -1L) },
        ) ?: return

        val appContext = context.applicationContext
        val pendingResult: PendingResult? = goAsync()
        var launched = false
        try {
            actionScope.launch {
                runWithBroadcastTimeout(
                    timeoutMs = BROADCAST_TIMEOUT_MS,
                    onFinish = { pendingResult?.finish() },
                ) {
                    val database = AppDatabase.getInstance(appContext)
                    val dao = database.noteDao()
                    toggleTodoIfActive(
                        dao = dao,
                        todoId = request.todoId,
                        noteId = request.noteId,
                        transactionRunner = { block -> database.withTransaction { block() } },
                    )
                    MemoWidgetRefresher.refreshAll(appContext)
                }
            }
            launched = true
        } finally {
            if (!launched) {
                pendingResult?.finish()
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_TODO = "com.example.memoapp.widget.ACTION_TOGGLE_TODO"
        const val EXTRA_TODO_ID = "extra_todo_id"
        const val EXTRA_NOTE_ID = "extra_note_id"

        internal const val BROADCAST_TIMEOUT_MS = 8_000L

        private val actionScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        private val toggleMutex = Mutex()

        internal fun parseToggleRequest(
            action: String?,
            readTodoId: () -> Long,
            readNoteId: () -> Long,
        ): WidgetToggleRequest? {
            if (action != ACTION_TOGGLE_TODO) return null
            val todoId = runCatching { readTodoId() }.getOrDefault(-1L)
            if (todoId <= 0L) return null
            val noteId = runCatching { readNoteId() }.getOrDefault(-1L)
            return WidgetToggleRequest(todoId = todoId, noteId = noteId)
        }

        internal suspend fun toggleTodoIfActive(
            dao: NoteDao,
            todoId: Long,
            noteId: Long = -1L,
            nowProvider: () -> Long = { System.currentTimeMillis() },
            transactionRunner: suspend (suspend () -> Unit) -> Unit = { block -> dao.runInTransaction(block) },
            mutex: Mutex = toggleMutex,
        ): Boolean {
            if (todoId <= 0L) return false
            return mutex.withLock {
                var toggled = false
                transactionRunner {
                    val target = findActiveTodo(dao = dao, todoId = todoId, noteId = noteId)
                    if (target != null) {
                        val now = nowProvider()
                        dao.updateTodo(target.copy(isDone = !target.isDone, updatedAt = now))
                        dao.touchNote(target.noteId, now)
                        toggled = true
                    }
                }
                toggled
            }
        }

        internal suspend fun runWithBroadcastTimeout(
            timeoutMs: Long = BROADCAST_TIMEOUT_MS,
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
                // 小组件快捷勾选异常兜底
            } finally {
                withContext(NonCancellable) {
                    onFinish()
                }
            }
        }

        private suspend fun findActiveTodo(
            dao: NoteDao,
            todoId: Long,
            noteId: Long,
        ): TodoItemEntity? {
            if (noteId > 0L) {
                val noteWithTodos = dao.getNoteWithTodos(noteId) ?: return null
                if (noteWithTodos.note.isTrashed || noteWithTodos.note.isArchived) return null
                return noteWithTodos.todos.firstOrNull { it.id == todoId }
            }
            return dao.observeNotes(query = "", filterType = 0, tagId = null)
                .first()
                .asSequence()
                .filter { !it.note.isTrashed && !it.note.isArchived }
                .flatMap { it.todos.asSequence() }
                .firstOrNull { it.id == todoId }
        }
    }
}
