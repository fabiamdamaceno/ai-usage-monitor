package com.aiusagemonitor.app.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import com.aiusagemonitor.app.data.AppPrefs
import com.aiusagemonitor.app.data.SnapshotRepository
import com.aiusagemonitor.app.notifications.QuotaNotifier
import com.aiusagemonitor.app.widget.AiUsageGlanceWidget
import com.aiusagemonitor.app.widget.AiUsageWidgetReceiver
import com.aiusagemonitor.shared.domain.BackgroundSyncPlan
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Refreshes the widget and the watch between the runs of the 15-minute worker.
 * [BackgroundSyncPlan] decides which alarms are worth it.
 */
object AutoSyncScheduler {
    const val ACTION_AUTO_SYNC = "com.aiusagemonitor.app.ACTION_AUTO_SYNC"
    private const val REQ_WHILE_AWAKE = 7701
    private const val REQ_WAKING = 7702

    fun scheduleNext(context: Context) {
        val prefs = AppPrefs(context)
        val widgets = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, AiUsageWidgetReceiver::class.java))
        val plan = BackgroundSyncPlan.of(
            hasServer = prefs.daemonUrl.isNotBlank(),
            hasWidget = widgets.isNotEmpty(),
            hasWatch = prefs.hasWatch,
            intervalMins = prefs.autoSyncIntervalMins,
            failuresInARow = prefs.syncFailures,
        )
        setAlarm(context, REQ_WHILE_AWAKE, plan.whileAwakeMins, wakes = false)
        setAlarm(context, REQ_WAKING, plan.wakingMins, wakes = true)
    }

    private fun setAlarm(context: Context, requestCode: Int, mins: Int?, wakes: Boolean) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context,
            requestCode,
            Intent(context, AutoSyncAlarmReceiver::class.java).setAction(ACTION_AUTO_SYNC),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        if (mins == null) {
            am.cancel(pi)
            return
        }
        val triggerAt = SystemClock.elapsedRealtime() + mins * 60_000L
        if (wakes) {
            am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
        } else {
            am.set(AlarmManager.ELAPSED_REALTIME, triggerAt, pi)
        }
    }

    fun hasNetwork(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }
}

class AutoSyncAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val appCtx = context.applicationContext
        val action = intent?.action ?: return

        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            QuotaNotifier.ensureChannels(appCtx)
            QuotaSyncWorker.schedulePeriodic(appCtx)
            AutoSyncScheduler.scheduleNext(appCtx)
            return
        }

        if (action != AutoSyncScheduler.ACTION_AUTO_SYNC) return

        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                if (AutoSyncScheduler.hasNetwork(appCtx)) {
                    val repo = SnapshotRepository(appCtx)
                    if (repo.prefs.daemonUrl.isNotBlank()) {
                        val payload = repo.syncFromDaemon(triggerRemoteRefresh = false)
                        AiUsageGlanceWidget.refresh(appCtx)
                        WearSyncBridge.pushSnapshotToWatch(appCtx, payload, onlyIfChanged = true)
                    }
                } else {
                    // Still refresh widget clock/staleness badge when offline
                    AiUsageGlanceWidget.refresh(appCtx)
                }
            } catch (_: Throwable) {
                // Keep alarm chain alive even on transient errors
            } finally {
                AutoSyncScheduler.scheduleNext(appCtx)
                pending.finish()
            }
        }
    }
}
