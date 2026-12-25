package com.aiusagemonitor.app.sync

import android.content.Context
import android.os.SystemClock
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.network.DaemonApiClient
import com.aiusagemonitor.shared.sync.WearPaths
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import kotlin.math.roundToInt
import kotlinx.coroutines.tasks.await

/**
 * Pushes the latest quota snapshot & direct-LTE daemon credentials from the phone
 * to the paired watch over the Wearable Data Layer API.
 * Fails silently when no watch is paired/connected so phone UX is never blocked.
 */
object WearSyncBridge {
    /** Unchanged readings are re-sent at this interval, well before the watch would show them as stale. */
    private const val KEEP_ALIVE_MS = 5 * 60_000L

    @Volatile private var lastPushed: Pair<Int, Long>? = null

    /**
     * Each push wakes the watch and redraws every complication and the tile, so background syncs
     * (`onlyIfChanged`) skip readings the watch already has.
     */
    suspend fun pushSnapshotToWatch(context: Context, payload: ClientStatePayload, onlyIfChanged: Boolean = false) {
        val digest = visibleDigest(payload)
        val nowMs = SystemClock.elapsedRealtime()
        val last = lastPushed
        if (onlyIfChanged && last != null && last.first == digest && nowMs - last.second < KEEP_ALIVE_MS) return
        runCatching {
            val encoded = DaemonApiClient().encodePayload(payload)
            val req = PutDataMapRequest.create(WearPaths.SNAPSHOT).apply {
                dataMap.putString(WearPaths.KEY_PAYLOAD_JSON, encoded)
                dataMap.putLong(WearPaths.KEY_PUSHED_AT, System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(req).await()
            lastPushed = digest to nowMs
        }
    }

    private fun visibleDigest(payload: ClientStatePayload): Int =
        payload.snapshot.providers.map { p ->
            listOf(p.id, p.stale, p.primaryBucketWindows.map { it.remainingPercent.roundToInt() to it.paceStatus })
        }.plus(payload.snapshot.syncState).hashCode()

    suspend fun pushConfigToWatch(context: Context, daemonUrl: String, bearerToken: String) {
        runCatching {
            val req = PutDataMapRequest.create(WearPaths.CONFIG).apply {
                dataMap.putString(WearPaths.KEY_DAEMON_URL, daemonUrl.trim())
                dataMap.putString(WearPaths.KEY_BEARER_TOKEN, bearerToken.trim())
                dataMap.putLong("updated_at", System.currentTimeMillis())
            }.asPutDataRequest().setUrgent()
            Wearable.getDataClient(context).putDataItem(req).await()
        }
    }
}
