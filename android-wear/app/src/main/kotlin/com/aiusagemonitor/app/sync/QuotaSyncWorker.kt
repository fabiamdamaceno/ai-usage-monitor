package com.aiusagemonitor.app.sync

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.aiusagemonitor.app.data.SnapshotRepository
import com.aiusagemonitor.app.widget.AiUsageGlanceWidget
import java.util.concurrent.TimeUnit

class QuotaSyncWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val repo = SnapshotRepository(applicationContext)
        val triggerRemote = inputData.getBoolean(KEY_TRIGGER_REMOTE, false)
        val payload = repo.syncFromDaemon(triggerRemoteRefresh = triggerRemote)
        AiUsageGlanceWidget().updateAll(applicationContext)
        WearSyncBridge.pushSnapshotToWatch(applicationContext, payload, onlyIfChanged = !triggerRemote)
        AutoSyncScheduler.scheduleNext(applicationContext)
        return Result.success()
    }

    companion object {
        private const val PERIODIC_WORK = "ai_usage_periodic_sync"
        private const val IMMEDIATE_WORK = "ai_usage_immediate_sync"
        const val KEY_TRIGGER_REMOTE = "trigger_remote"

        fun schedulePeriodic(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()
            val req = PeriodicWorkRequestBuilder<QuotaSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                req,
            )
        }

        fun enqueueImmediate(context: Context, triggerRemote: Boolean = true) {
            val data = androidx.work.workDataOf(KEY_TRIGGER_REMOTE to triggerRemote)
            val req = OneTimeWorkRequestBuilder<QuotaSyncWorker>()
                .setInputData(data)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(
                IMMEDIATE_WORK,
                ExistingWorkPolicy.REPLACE,
                req,
            )
        }
    }
}
