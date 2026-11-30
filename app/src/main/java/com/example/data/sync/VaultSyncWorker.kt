package com.example.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.data.local.AetherDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.remote.SyncRepository
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/**
 * Periodic and on-demand WorkManager CoroutineWorker that reconciles
 * offline-queued encrypted Room mutations with user-isolated Firestore collections.
 */
class VaultSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val prefsRepo = PreferencesRepository(applicationContext)
        val prefs = prefsRepo.preferences.first()

        if (!prefs.backgroundSyncEnabled || prefs.offlineModeForced) {
            return@withContext Result.success(
                workDataOf(
                    KEY_SYNCED_COUNT to 0,
                    KEY_SKIP_REASON to if (prefs.offlineModeForced) "offline_forced" else "disabled"
                )
            )
        }

        val currentUser = try {
            Firebase.auth.currentUser
        } catch (_: IllegalStateException) {
            null
        }

        if (currentUser == null) {
            return@withContext Result.success(
                workDataOf(
                    KEY_SYNCED_COUNT to 0,
                    KEY_SKIP_REASON to "unauthenticated_or_preview"
                )
            )
        }

        return@withContext try {
            val dao = AetherDatabase.getInstance(applicationContext).aetherDao()
            val syncRepo = SyncRepository(applicationContext, dao)
            val synced = syncRepo.flushPendingSyncQueue()
            prefsRepo.setLastBackgroundSyncMillis(System.currentTimeMillis())
            Result.success(workDataOf(KEY_SYNCED_COUNT to synced))
        } catch (_: Exception) {
            if (runAttemptCount < 3) Result.retry() else Result.failure()
        }
    }

    companion object {
        const val KEY_SYNCED_COUNT = "synced_count"
        const val KEY_SKIP_REASON = "skip_reason"
    }
}
