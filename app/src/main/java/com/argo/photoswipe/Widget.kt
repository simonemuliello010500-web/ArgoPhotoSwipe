package com.argo.photoswipe

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** Widget della home: valutate oggi / obiettivo. Legge solo i dati locali. */
class TodayWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val rv = build(context)
        for (id in ids) manager.updateAppWidget(id, rv)
    }

    companion object {
        private fun build(context: Context): RemoteViews {
            val s = StatsStore(context)
            val done = s.todayCount()
            val goal = s.goal
            val rv = RemoteViews(context.packageName, R.layout.widget_today)
            rv.setTextViewText(R.id.widget_count, "$done / $goal")
            rv.setProgressBar(R.id.widget_bar, goal, done.coerceAtMost(goal), false)
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            rv.setOnClickPendingIntent(R.id.widget_root, open)
            return rv
        }

        fun refresh(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, TodayWidget::class.java))
            if (ids.isEmpty()) return
            val rv = build(context)
            for (id in ids) mgr.updateAppWidget(id, rv)
        }
    }
}
