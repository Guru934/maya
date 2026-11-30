package com.example.data.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import com.example.data.local.PreferencesRepository
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
class VaultSyncWorkerTest {

    private lateinit var context: Context
    private lateinit var prefsRepo: PreferencesRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (FirebaseApp.getApps(context).isEmpty()) {
            FirebaseApp.initializeApp(
                context,
                FirebaseOptions.Builder()
                    .setApplicationId("com.aistudio.aether.kqmzvx")
                    .setProjectId("demo-no-project")
                    .setApiKey("fake-api-key-for-test")
                    .build()
            )
        }
        prefsRepo = PreferencesRepository(context)
    }

    @Test
    fun doWork_whenUnauthenticatedOrPreview_succeedsSafelyWithZeroSynced() = runBlocking {
        prefsRepo.setBackgroundSyncEnabled(true)
        prefsRepo.setOfflineModeForced(false)

        val worker = TestListenableWorkerBuilder<VaultSyncWorker>(context).build()
        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(0, result.outputData.getInt(VaultSyncWorker.KEY_SYNCED_COUNT, -1))
        assertEquals(
            "unauthenticated_or_preview",
            result.outputData.getString(VaultSyncWorker.KEY_SKIP_REASON)
        )
    }

    @Test
    fun doWork_whenBackgroundSyncDisabled_reportsDisabled() = runBlocking {
        prefsRepo.setBackgroundSyncEnabled(false)
        prefsRepo.setOfflineModeForced(false)

        val worker = TestListenableWorkerBuilder<VaultSyncWorker>(context).build()
        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(0, result.outputData.getInt(VaultSyncWorker.KEY_SYNCED_COUNT, -1))
        assertEquals("disabled", result.outputData.getString(VaultSyncWorker.KEY_SKIP_REASON))
    }

    @Test
    fun doWork_whenOfflineModeForced_reportsOfflineForced() = runBlocking {
        prefsRepo.setBackgroundSyncEnabled(true)
        prefsRepo.setOfflineModeForced(true)

        val worker = TestListenableWorkerBuilder<VaultSyncWorker>(context).build()
        val result = worker.doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        assertEquals(0, result.outputData.getInt(VaultSyncWorker.KEY_SYNCED_COUNT, -1))
        assertEquals("offline_forced", result.outputData.getString(VaultSyncWorker.KEY_SKIP_REASON))
    }
}
