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
import com.aiusagemonitor.app.data.AppPrefs
import com.aiusagemonitor.app.ui.MainActivity
import com.aiusagemonitor.shared.domain.PaceEngine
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
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val resetCh = NotificationChannel(
            CHANNEL_RESET,
            "Renovação de franquia (5h e 7d)",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Avisa quando uma janela de 5h ou 7d é renovada."
        }

        val alertCh = NotificationChannel(
            CHANNEL_ALERTS,
            "Limite crítico e esgotado",
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "Avisa quando uma franquia chega ao nível crítico (≤15%) ou esgota (0%)."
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
        val now = System.currentTimeMillis() / 1000L

        val prevByProvider = previous?.snapshot?.providers.orEmpty().associateBy { it.id }

        fun postOnce(kind: String, prov: ProviderQuotaSnapshot, win: QuotaWindow, channelId: String, title: String, body: String) {
            // The same reset is reported a few seconds apart on each read, so round it
            val cycle = (win.resetsAt / 300L) * 300L
            val key = "${prov.id}:${win.id}:$kind"
            if (prefs.claimNotification(key, cycle, now)) {
                post(context, channelId, notifId = key.hashCode(), title, body)
            }
        }

        for (prov in snap.providers) {
            if (prov.stale) continue
            val prevWindows = prevByProvider[prov.id]?.primaryBucketWindows.orEmpty().associateBy { it.id }

            for (win in prov.primaryBucketWindows) {
                val left = "${win.remainingPercent.roundToInt()}%"
                val renews = "renova em ${PaceEngine.formatCountdown(PaceEngine.liveSecondsUntilReset(win, now))}"

                if (prefs.notifyOnReset && prevWindows[win.id]?.let { wasRenewed(it, win) } == true) {
                    val label = if (win.id == "7d") "7 dias" else win.id
                    postOnce("reset", prov, win, CHANNEL_RESET, "${prov.shortName} · $label renovada", "$left disponíveis para uso.")
                }
                when (win.paceStatus) {
                    PaceStatus.EXHAUSTED -> if (prefs.notifyOnCriticalOrExhausted) {
                        postOnce("exhausted", prov, win, CHANNEL_ALERTS, "${prov.shortName} · Franquia ${win.id} esgotada", "0% restante · $renews.")
                    }
                    PaceStatus.CRITICAL -> if (prefs.notifyOnCriticalOrExhausted) {
                        postOnce("critical", prov, win, CHANNEL_ALERTS, "${prov.shortName} · $left restantes (${win.id})", "Limite próximo · $renews.")
                    }
                    PaceStatus.WARN -> if (prefs.notifyOnFastBurn && win.remainingPercent <= 50.0) {
                        postOnce("fastburn", prov, win, CHANNEL_RESET, "${prov.shortName} · Ritmo acelerado (${win.id})", "$left restantes · $renews.")
                    }
                    PaceStatus.OK, PaceStatus.UNKNOWN -> Unit
                }
            }
        }
    }

    /** A later reset time after real use, or a big jump back up, means a new cycle began. */
    private fun wasRenewed(before: QuotaWindow, after: QuotaWindow): Boolean {
        val gained = after.remainingPercent - before.remainingPercent
        val newCycle = after.resetsAt > before.resetsAt + 180L && (before.remainingPercent < 95.0 || gained > 10.0)
        val jumpedUp = before.remainingPercent <= 80.0 && gained >= 25.0
        return newCycle || jumpedUp
    }

    fun sendTestNotification(context: Context): Boolean {
        if (!hasPermission(context)) return false
        ensureChannels(context)
        post(
            context = context,
            channelId = CHANNEL_RESET,
            notifId = 9001,
            title = "AI Usage Monitor · Notificações ativas",
            body = "Você será avisado quando 5h/7d renovarem ou quando chegar ao limite crítico.",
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
