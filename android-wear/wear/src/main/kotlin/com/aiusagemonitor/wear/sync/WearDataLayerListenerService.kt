package com.aiusagemonitor.wear.sync

import com.aiusagemonitor.shared.sync.WearPaths
import com.aiusagemonitor.wear.data.WearSnapshotStore
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService

/**
 * Receives quota snapshots & Tailscale/LTE config pushed from the paired phone
 * over Wearable Data Layer API (Bluetooth / Wi-Fi / Cloud Node), then refreshes Complications & Tile.
 */
class WearDataLayerListenerService : WearableListenerService() {

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        val store = WearSnapshotStore(applicationContext)
        var updated = false

        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED) continue
            val path = event.dataItem.uri.path ?: continue
            val map = DataMapItem.fromDataItem(event.dataItem).dataMap

            when (path) {
                WearPaths.SNAPSHOT -> {
                    val rawJson = map.getString(WearPaths.KEY_PAYLOAD_JSON)
                    if (!rawJson.isNullOrBlank()) {
                        store.saveRawJson(rawJson)
                        updated = true
                    }
                }
                WearPaths.CONFIG -> {
                    map.getString(WearPaths.KEY_DAEMON_URL)?.let { store.prefs.daemonUrl = it }
                    map.getString(WearPaths.KEY_BEARER_TOKEN)?.let { store.prefs.bearerToken = it }
                }
            }
        }

        if (updated) {
            WearSnapshotStore.requestAllSurfacesRefresh(applicationContext)
        }
    }
}
