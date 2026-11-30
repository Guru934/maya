package com.example.data.sync

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.concurrent.TimeUnit

enum class BackgroundSyncState(val label: String) {
    IDLE("Scheduled (Idle)"),
    QUEUED("Waiting for Network"),
    RUNNING("Syncing in Background…"),
    SUCCEEDED("Up to Date"),
    DISABLED("Paused")
}

object SyncWorkScheduler {
    private const val PERIODIC_WORK_NAME = "aether_periodic_vault_sync"
    private const val IMMEDIATE_WORK_NAME = "aether_immediate_vault_sync"

    private fun connectedConstraints(): Constraints = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .setRequiresBatteryNotLow(true)
        .build()

    fun schedulePeriodicSync(context: Context) {
        val request = PeriodicWorkRequestBuilder<VaultSyncWorker>(15, TimeUnit.MINUTES)
            .setConstraints(connectedConstraints())
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancelPeriodicSync(context: Context) {
        val wm = WorkManager.getInstance(context.applicationContext)
        wm.cancelUniqueWork(PERIODIC_WORK_NAME)
        wm.cancelUniqueWork(IMMEDIATE_WORK_NAME)
    }

    fun enqueueImmediateSync(context: Context) {
        val request = OneTimeWorkRequestBuilder<VaultSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .build()

        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            IMMEDIATE_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun observeSyncState(context: Context): Flow<BackgroundSyncState> {
        return WorkManager.getInstance(context.applicationContext)
            .getWorkInfosForUniqueWorkFlow(PERIODIC_WORK_NAME)
            .map { infos ->
                val info = infos.firstOrNull() ?: return@map BackgroundSyncState.DISABLED
                when (info.state) {
                    WorkInfo.State.RUNNING -> BackgroundSyncState.RUNNING
                    WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> BackgroundSyncState.QUEUED
                    WorkInfo.State.SUCCEEDED -> BackgroundSyncState.SUCCEEDED
                    WorkInfo.State.CANCELLED -> BackgroundSyncState.DISABLED
                    WorkInfo.State.FAILED -> BackgroundSyncState.IDLE
                }
            }
    }
}
