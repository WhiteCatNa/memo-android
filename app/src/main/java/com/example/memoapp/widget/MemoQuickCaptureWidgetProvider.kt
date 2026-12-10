package com.example.memoapp.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.widget.RemoteViews
import com.example.memoapp.R

/**
 * 桌面「素笺 · 一键速记」极简捷径条（4x1）：
 * 一键直达新建、AI 语音速记、拍照/相册识图、全局素笺 AI。
 */
class MemoQuickCaptureWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        appWidgetIds.forEach { widgetId ->
            val views = RemoteViews(context.packageName, R.layout.widget_memo_quick_capture)
            views.setOnClickPendingIntent(
                R.id.widget_quick_new,
                MemoWidgetRefresher.launchActionPendingIntent(context, 4501, MemoWidgetRefresher.ACTION_QUICK_NEW_NOTE),
            )
            views.setOnClickPendingIntent(
                R.id.widget_quick_voice,
                MemoWidgetRefresher.launchActionPendingIntent(context, 4502, MemoWidgetRefresher.ACTION_QUICK_VOICE_MEMO),
            )
            views.setOnClickPendingIntent(
                R.id.widget_quick_vision,
                MemoWidgetRefresher.launchActionPendingIntent(context, 4503, MemoWidgetRefresher.ACTION_QUICK_VISION_MEMO),
            )
            views.setOnClickPendingIntent(
                R.id.widget_quick_ai,
                MemoWidgetRefresher.launchActionPendingIntent(context, 4504, MemoWidgetRefresher.ACTION_QUICK_AI_WORKSPACE),
            )
            appWidgetManager.updateAppWidget(widgetId, views)
        }
    }
}
