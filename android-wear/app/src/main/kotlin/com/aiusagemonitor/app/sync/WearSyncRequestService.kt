package com.aiusagemonitor.app.sync

import com.aiusagemonitor.app.data.SnapshotRepository
import com.aiusagemonitor.app.widget.AiUsageGlanceWidget
import com.aiusagemonitor.shared.sync.WearPaths
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.runBlocking

/** Runs a full sync when the watch's Sync button is tapped and sends the result back to it. */
class WearSyncRequestService : WearableListenerService() {
    // Called on a background thread that keeps the service alive until it returns
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WearPaths.SYNC_REQUEST) return
        runBlocking {
            val payload = SnapshotRepository(applicationContext).syncFromDaemon(triggerRemoteRefresh = true)
            WearSyncBridge.pushSnapshotToWatch(applicationContext, payload)
            AiUsageGlanceWidget.refresh(applicationContext)
            AutoSyncScheduler.scheduleNext(applicationContext)
        }
    }
}
