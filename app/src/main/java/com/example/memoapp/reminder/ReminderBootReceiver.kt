package com.example.memoapp.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.memoapp.data.AppDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 系统重启或时区/系统时间变更后自动重排所有未触发备忘录提醒，防止 AlarmManager 任务丢失。
 */
class ReminderBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_TIME_CHANGED &&
            action != Intent.ACTION_TIMEZONE_CHANGED
        ) {
            return
        }

        val appContext = context.applicationContext
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val scheduler = AndroidReminderScheduler(appContext)
                val notes = AppDatabase.getInstance(appContext).noteDao().getPendingReminderNotes()
                notes.forEach { note ->
                    scheduler.schedule(note)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
