package com.aiusagemonitor.app.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.aiusagemonitor.app.R
import com.aiusagemonitor.app.data.AppLocale
import com.aiusagemonitor.app.data.AppPrefs
import com.aiusagemonitor.app.ui.MainActivity
import com.aiusagemonitor.shared.domain.PaceEngine
import com.aiusagemonitor.shared.domain.RenewalRule
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.model.PaceStatus
import com.aiusagemonitor.shared.model.ProviderQuotaSnapshot
import com.aiusagemonitor.shared.model.QuotaWindow
import com.aiusagemonitor.shared.model.SyncState
import kotlin.math.roundToInt

/**
 * Low-noise, high-signal notifications for Android (mirrored to the watch by Wear OS):
 * 1. Reset completed (5h / 7d) — ON by default
 * 2. Critical (<= 15% with time left) & Exhausted (0%) — ON by default (1x per cycle)
 * 3. Fast burn below ideal pace (<= 50%) — OFF by default (opt-in)
 */
object QuotaNotifier {
    const val CHANNEL_RESET = "ai_usage_reset"
    const val CHANNEL_ALERTS = "ai_usage_alerts"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val res = AppLocale.localizedContext(context)
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val resetCh = NotificationChannel(
            CHANNEL_RESET,
            res.getString(R.string.notif_channel_reset_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = res.getString(R.string.notif_channel_reset_desc)
        }

        val alertCh = NotificationChannel(
            CHANNEL_ALERTS,
            res.getString(R.string.notif_channel_alerts_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = res.getString(R.string.notif_channel_alerts_desc)
        }

        nm.createNotificationChannel(resetCh)
        nm.createNotificationChannel(alertCh)
    }

    fun hasPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun evaluateAndNotify(
        context: Context,
        previous: ClientStatePayload?,
        current: ClientStatePayload,
    ) {
        if (!hasPermission(context)) return
        val snap = current.snapshot
        if (snap.syncState != SyncState.FRESH && snap.syncState != SyncState.AGING) return

        ensureChannels(context)
        val prefs = AppPrefs(context)
        val res = AppLocale.localizedContext(context, prefs.language)
        val now = System.currentTimeMillis() / 1000L

        val prevByProvider = previous?.snapshot?.providers.orEmpty().associateBy { it.id }

        fun postOnce(kind: String, prov: ProviderQuotaSnapshot, win: QuotaWindow, channelId: String, title: String, body: String) {
            val key = "${prov.id}:${win.id}:$kind"
            if (prefs.claimNotification(key, win.resetsAt, now)) {
                post(context, channelId, notifId = key.hashCode(), title, body)
            }
        }

        for (prov in snap.providers) {
            if (prov.stale) continue
            val prevWindows = prevByProvider[prov.id]?.primaryBucketWindows.orEmpty().associateBy { it.id }

            for (win in prov.primaryBucketWindows) {
                val left = "${win.remainingPercent.roundToInt()}%"
                val countdown = PaceEngine.formatCountdown(PaceEngine.liveSecondsUntilReset(win, now))

                if (prefs.notifyOnReset && prevWindows[win.id]?.let { RenewalRule.shouldAnnounce(it, win, prov) } == true) {
                    val label = if (win.id == "7d") res.getString(R.string.notif_window_7d) else win.id
                    postOnce(
                        "reset",
                        prov,
                        win,
                        CHANNEL_RESET,
                        res.getString(R.string.notif_reset_title, prov.shortName, label),
                        res.getString(R.string.notif_reset_body, left),
                    )
                }
                if (!RenewalRule.shouldWarn(win, prov)) continue
                when (win.paceStatus) {
                    PaceStatus.EXHAUSTED -> if (prefs.notifyOnCriticalOrExhausted) {
                        postOnce(
                            "exhausted",
                            prov,
                            win,
                            CHANNEL_ALERTS,
                            res.getString(R.string.notif_exhausted_title, prov.shortName, win.id),
                            res.getString(R.string.notif_exhausted_body, countdown),
                        )
                    }
                    PaceStatus.CRITICAL -> if (prefs.notifyOnCriticalOrExhausted) {
                        postOnce(
                            "critical",
                            prov,
                            win,
                            CHANNEL_ALERTS,
                            res.getString(R.string.notif_critical_title, prov.shortName, left, win.id),
                            res.getString(R.string.notif_critical_body, countdown),
                        )
                    }
                    PaceStatus.WARN -> if (prefs.notifyOnFastBurn && win.remainingPercent <= 50.0) {
                        postOnce(
                            "fastburn",
                            prov,
                            win,
                            CHANNEL_RESET,
                            res.getString(R.string.notif_fastburn_title, prov.shortName, win.id),
                            res.getString(R.string.notif_fastburn_body, left, countdown),
                        )
                    }
                    PaceStatus.OK, PaceStatus.UNKNOWN -> Unit
                }
            }
        }
    }

    fun sendTestNotification(context: Context): Boolean {
        if (!hasPermission(context)) return false
        ensureChannels(context)
        val res = AppLocale.localizedContext(context)
        post(
            context = context,
            channelId = CHANNEL_RESET,
            notifId = 9001,
            title = res.getString(R.string.notif_test_title),
            body = res.getString(R.string.notif_test_body),
        )
        return true
    }

    private fun post(
        context: Context,
        channelId: String,
        notifId: Int,
        title: String,
        body: String,
    ) {
        val tapIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            notifId,
            tapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(
                if (channelId == CHANNEL_ALERTS) NotificationCompat.PRIORITY_HIGH
                else NotificationCompat.PRIORITY_DEFAULT
            )

        runCatching {
            NotificationManagerCompat.from(context).notify(notifId, builder.build())
        }
    }
}
