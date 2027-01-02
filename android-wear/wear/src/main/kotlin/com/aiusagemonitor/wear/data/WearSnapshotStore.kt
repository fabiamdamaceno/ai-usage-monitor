package com.aiusagemonitor.wear.data

import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import com.aiusagemonitor.shared.model.ClientStatePayload
import com.aiusagemonitor.shared.model.SyncState
import com.aiusagemonitor.shared.network.ApiResult
import com.aiusagemonitor.shared.network.DaemonApiClient
import com.aiusagemonitor.shared.sync.WearPaths
import com.aiusagemonitor.wear.complications.Claude5hComplicationService
import com.aiusagemonitor.wear.complications.Claude7dComplicationService
import com.aiusagemonitor.wear.complications.Codex5hComplicationService
import com.aiusagemonitor.wear.complications.Codex7dComplicationService
import com.aiusagemonitor.wear.complications.Gemini5hComplicationService
import com.aiusagemonitor.wear.complications.Gemini7dComplicationService
import com.aiusagemonitor.wear.tile.AiUsageTileService
import com.google.android.gms.wearable.Wearable
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

class WearSnapshotStore(
    private val context: Context,
    private val api: DaemonApiClient = DaemonApiClient(),
) {
    val prefs = WearPrefs(context)
    private val cacheFile: File get() = File(context.filesDir, "wear_state.json")

    fun loadCached(): ClientStatePayload? {
        if (!cacheFile.exists()) return null
        return runCatching { api.decodePayload(cacheFile.readText()) }.getOrNull()
    }

    fun saveRawJson(rawJson: String): ClientStatePayload? {
        val parsed = runCatching { api.decodePayload(rawJson) }.getOrNull() ?: return null
        savePayload(parsed)
        return parsed
    }

    fun savePayload(payload: ClientStatePayload) {
        runCatching {
            val tmp = File(context.filesDir, "wear_state.json.tmp")
            tmp.writeText(api.encodePayload(payload))
            tmp.renameTo(cacheFile)
            savedCount.update { it + 1 }
        }
    }

    fun notifyUpdated() {
        savedCount.update { it + 1 }
    }

    /**
     * Gets a new reading through the phone, which reaches the private network; without a phone
     * nearby, tries the server directly. Returns false (keeping the last reading) if both fail.
     */
    suspend fun sync(): Boolean = syncThroughPhone() || syncDirectly()

    private suspend fun syncThroughPhone(): Boolean = runCatching {
        val before = updates.value
        val nodes = Wearable.getNodeClient(context).connectedNodes.await()
        val phone = nodes.firstOrNull { it.isNearby } ?: nodes.firstOrNull() ?: return false
        Wearable.getMessageClient(context).sendMessage(phone.id, WearPaths.SYNC_REQUEST, null).await()
        withTimeout(PHONE_SYNC_TIMEOUT_MS) { updates.first { it != before } }
        loadCached()?.snapshot?.syncState.let { it != SyncState.OFFLINE && it != SyncState.AUTH_EXPIRED }
    }.getOrDefault(false)

    private suspend fun syncDirectly(): Boolean {
        if (prefs.daemonUrl.isBlank()) return false
        val res = api.fetchSnapshot(prefs.daemonUrl, prefs.bearerToken)
        if (res !is ApiResult.Ok) return false
        savePayload(res.data)
        requestAllSurfacesRefresh(context)
        return true
    }

    companion object {
        private const val PHONE_SYNC_TIMEOUT_MS = 20_000L

        private val savedCount = MutableStateFlow(0L)

        /** Changes whenever a new reading is stored, whoever stored it. */
        val updates: StateFlow<Long> = savedCount
        fun requestAllSurfacesRefresh(context: Context) {
            val services = listOf(
                Codex5hComplicationService::class.java,
                Codex7dComplicationService::class.java,
                Gemini5hComplicationService::class.java,
                Gemini7dComplicationService::class.java,
                Claude5hComplicationService::class.java,
                Claude7dComplicationService::class.java,
            )
            for (svc in services) {
                runCatching {
                    ComplicationDataSourceUpdateRequester
                        .create(context, ComponentName(context, svc))
                        .requestUpdateAll()
                }
            }
            runCatching {
                TileService.getUpdater(context).requestUpdate(AiUsageTileService::class.java)
            }
        }
    }
}
