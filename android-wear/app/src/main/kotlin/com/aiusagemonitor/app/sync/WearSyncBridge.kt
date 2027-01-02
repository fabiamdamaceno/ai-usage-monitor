package com.aiusagemonitor.app.sync

import android.content.Context
import com.aiusagemonitor.app.data.AppPrefs
import com.aiusagemonitor.shared.domain.AppLanguage
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.network.DaemonApiClient
import com.aiusagemonitor.shared.sync.WearPaths
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlin.math.roundToInt
import kotlinx.coroutines.tasks.await

/**
 * Pushes the latest quota snapshot, language, and direct-LTE daemon credentials from the phone
 * to the paired watch over the Wearable Data Layer API.
 * Fails silently when no watch is paired/connected so phone UX is never blocked.
 */
object WearSyncBridge {
    /** Unchanged readings are re-sent at this interval, just before the watch would show them as stale. */
    private const val KEEP_ALIVE_MS = 7 * 60_000L

    /**
     * Each push wakes the watch and redraws every complication and the tile, so background syncs
     * (`onlyIfChanged`) skip readings the watch already has.
     */
    suspend fun pushSnapshotToWatch(context: Context, payload: ClientStatePayload, onlyIfChanged: Boolean = false) {
        val prefs = AppPrefs(context)
        val lang = prefs.language
        val digest = visibleDigest(payload, lang)
        val now = System.currentTimeMillis()
        val (lastDigest, lastAt) = prefs.lastWatchPush
        // A clock set back would make the last push look like the future: send again
        if (onlyIfChanged && lastDigest == digest && now - lastAt in 0 until KEEP_ALIVE_MS) return
        runCatching {
            prefs.hasWatch = Wearable.getNodeClient(context).connectedNodes.await().isNotEmpty()
            // The chart series are most of the payload and the watch does not draw them
            val forWatch = payload.copy(sparkline5h = emptyList(), daily7d = emptyList(), cycleSeries = emptyMap())
            val req = PutDataMapRequest.create(WearPaths.SNAPSHOT).apply {
                dataMap.putString(WearPaths.KEY_PAYLOAD_JSON, DaemonApiClient().encodePayload(forWatch))
                dataMap.putString(WearPaths.KEY_LANGUAGE, lang.code)
                dataMap.putLong(WearPaths.KEY_PUSHED_AT, now)
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(req).await()
            prefs.lastWatchPush = digest to now
        }
    }

    private fun visibleDigest(payload: ClientStatePayload, lang: AppLanguage): Int =
        payload.snapshot.providers.map { p ->
            listOf(p.id, p.stale, p.primaryBucketWindows.map { it.remainingPercent.roundToInt() to it.paceStatus })
        }.plus(payload.snapshot.syncState).plus(lang.code).hashCode()

    suspend fun pushConfigToWatch(
        context: Context,
        daemonUrl: String,
        bearerToken: String,
        language: AppLanguage = AppPrefs(context).language,
    ) {
        runCatching {
            val req = PutDataMapRequest.create(WearPaths.CONFIG).apply {
                dataMap.putString(WearPaths.KEY_DAEMON_URL, daemonUrl.trim())
                dataMap.putString(WearPaths.KEY_BEARER_TOKEN, bearerToken.trim())
                dataMap.putString(WearPaths.KEY_LANGUAGE, language.code)
                dataMap.putLong("updated_at", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(req).await()
        }
    }

    suspend fun pushLanguageToWatch(context: Context, language: AppLanguage) {
        val prefs = AppPrefs(context)
        pushConfigToWatch(context, prefs.daemonUrl, prefs.bearerToken, language)
    }
}
