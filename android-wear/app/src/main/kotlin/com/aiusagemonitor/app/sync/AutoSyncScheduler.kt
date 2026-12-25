package com.aiusagemonitor.app.sync

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.SystemClock
import androidx.glance.appwidget.updateAll
import com.aiusagemonitor.app.data.AppPrefs
import com.aiusagemonitor.app.data.SnapshotRepository
import com.aiusagemonitor.app.widget.AiUsageGlanceWidget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Lightweight automatic background widget & watch refresher using AlarmManager.setAndAllowWhileIdle.
 * Breaks past WorkManager's 15-minute floor so the widget updates automatically every 2 minutes
 * without requiring manual taps or a persistent foreground service notification.
 */
object AutoSyncScheduler {
    const val ACTION_AUTO_SYNC = "com.aiusagemonitor.app.ACTION_AUTO_SYNC"
    private const val REQ_CODE = 7701

    fun scheduleNext(context: Context) {
        val prefs = AppPrefs(context)
        val mins = prefs.autoSyncIntervalMins.coerceIn(1, 60)
        val intervalMs = mins * 60_000L

        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AutoSyncAlarmReceiver::class.java).apply {
            action = ACTION_AUTO_SYNC
        }
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val triggerAt = SystemClock.elapsedRealtime() + intervalMs
        am.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME_WAKEUP, triggerAt, pi)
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
                        AiUsageGlanceWidget().updateAll(appCtx)
                        WearSyncBridge.pushSnapshotToWatch(appCtx, payload, onlyIfChanged = true)
                    }
                } else {
                    // Still refresh widget clock/staleness badge when offline
                    AiUsageGlanceWidget().updateAll(appCtx)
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
