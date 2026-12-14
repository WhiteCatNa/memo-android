package com.example.memoapp.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.example.memoapp.MainActivity

/**
 * 桌面小组件统一刷新与快捷动作路由工具。
 */
object MemoWidgetRefresher {
    const val ACTION_QUICK_NEW_NOTE = "com.example.memoapp.action.QUICK_NEW_NOTE"
    const val ACTION_QUICK_VOICE_MEMO = "com.example.memoapp.action.QUICK_VOICE_MEMO"
    const val ACTION_QUICK_AI_WORKSPACE = "com.example.memoapp.action.QUICK_AI_WORKSPACE"
    const val ACTION_QUICK_VISION_MEMO = "com.example.memoapp.action.QUICK_VISION_MEMO"

    fun refreshAll(context: Context) {
        runCatching {
            val appContext = context.applicationContext
            val manager = AppWidgetManager.getInstance(appContext) ?: return
            val overviewIds = manager.getAppWidgetIds(
                ComponentName(appContext, MemoOverviewWidgetProvider::class.java),
            )
            if (overviewIds.isNotEmpty()) {
                val intent = Intent(appContext, MemoOverviewWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, overviewIds)
                }
                appContext.sendBroadcast(intent)
            }

            val quickIds = manager.getAppWidgetIds(
                ComponentName(appContext, MemoQuickCaptureWidgetProvider::class.java),
            )
            if (quickIds.isNotEmpty()) {
                val intent = Intent(appContext, MemoQuickCaptureWidgetProvider::class.java).apply {
                    action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
                    putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, quickIds)
                }
                appContext.sendBroadcast(intent)
            }
        }
    }

    internal fun launchActionPendingIntent(
        context: Context,
        requestCode: Int,
        action: String,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            this.action = action
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    internal fun openNotePendingIntent(
        context: Context,
        requestCode: Int,
        noteId: Long,
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(MainActivity.EXTRA_NOTE_ID, noteId)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }
}
