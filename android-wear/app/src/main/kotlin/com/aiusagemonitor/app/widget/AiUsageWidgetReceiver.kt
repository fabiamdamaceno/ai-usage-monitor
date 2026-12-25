package com.aiusagemonitor.app.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import com.aiusagemonitor.app.sync.AutoSyncScheduler
import com.aiusagemonitor.app.sync.QuotaSyncWorker

class AiUsageWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = AiUsageGlanceWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        QuotaSyncWorker.schedulePeriodic(context.applicationContext)
        AutoSyncScheduler.scheduleNext(context.applicationContext)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        // Without a widget there may be nothing left to refresh between the worker's runs
        AutoSyncScheduler.scheduleNext(context.applicationContext)
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        super.onUpdate(context, appWidgetManager, appWidgetIds)
        AutoSyncScheduler.scheduleNext(context.applicationContext)
    }
}
