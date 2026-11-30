package com.example.ui

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.intent.AssistantAction
import com.example.core.intent.DeviceActionExecutor
import com.example.core.intent.LocalIntentRouter
import com.example.core.voice.GeminiLiveVoiceManager
import com.example.core.voice.MayaLiveVoice
import com.example.core.voice.VoiceEngine
import com.example.data.local.AetherDatabase
import com.example.data.local.AssistantLanguage
import com.example.data.local.PreferencesRepository
import com.example.data.remote.ChatbotRole
import com.example.data.remote.GeminiAssistantRepository
import com.example.data.remote.GeminiChatMode
import com.example.data.remote.GoogleWorkspaceRepository
import com.example.data.remote.StudioAspectRatio
import com.example.ui.state.ImageStudioUiState
import com.example.ui.viewmodel.AetherViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
class PreviewViewModelTest {

    private lateinit var context: Context
    private lateinit var db: AetherDatabase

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
        db = Room.inMemoryDatabaseBuilder(context, AetherDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun viewModel_previewMode_persistsEncryptedNotesLocallyWithoutFirestore() = runBlocking {
        val vm = createPreviewViewModel()

        vm.addEncryptedNote("Preview Sprint", "Explore UI with testuser@example.com", "keep_note")
        val items = withTimeout(5000L) {
            vm.vaultItems.first { list -> list.any { it.titlePreview == "Preview Sprint" } }
        }
        assertEquals(1, items.size)
        assertEquals("Explore UI with testuser@example.com", items.first().body)
        assertEquals(false, items.first().syncedToCloud)
    }

    @Test
    fun viewModel_setAssistantLanguage_updatesPreferenceFlow() = runBlocking {
        val vm = createPreviewViewModel()

        vm.setAssistantLanguage(AssistantLanguage.HINDI)
        val updatedHi = withTimeout(5000L) {
            vm.preferences.first { it.assistantLanguage == AssistantLanguage.HINDI }
        }
        assertEquals(AssistantLanguage.HINDI, updatedHi.assistantLanguage)

        vm.setAssistantLanguage(AssistantLanguage.BILINGUAL)
        val updatedBoth = withTimeout(5000L) {
            vm.preferences.first { it.assistantLanguage == AssistantLanguage.BILINGUAL }
        }
        assertEquals(AssistantLanguage.BILINGUAL, updatedBoth.assistantLanguage)
    }

    @Test
    fun localIntentRouter_supportsEnglishHindiAndHinglishCommands() {
        val router = LocalIntentRouter()

        val hiOpen = router.route("WhatsApp खोलो", AssistantLanguage.BILINGUAL)
        assertNotNull(hiOpen)
        assertTrue(hiOpen!!.action is AssistantAction.OpenApp)
        assertTrue(LocalIntentRouter.shouldReplyInHindi("WhatsApp खोलो", AssistantLanguage.BILINGUAL))

        val hiYoutube = router.route("यूट्यूब पर लो-फाई म्यूजिक चलाओ", AssistantLanguage.HINDI)
        assertNotNull(hiYoutube)
        assertTrue(hiYoutube!!.action is AssistantAction.PlayYouTube)
        assertEquals("लो-फाई म्यूजिक", (hiYoutube.action as AssistantAction.PlayYouTube).query)

        val enCallForcedHi = router.route("Hey Maya call Rahul Sharma", AssistantLanguage.HINDI)
        assertNotNull(enCallForcedHi)
        assertTrue(enCallForcedHi!!.action is AssistantAction.CallContact)
        assertEquals("Rahul Sharma", (enCallForcedHi.action as AssistantAction.CallContact).target)
        assertTrue(enCallForcedHi.reply.any { it in '\u0900'..'\u097F' })

        val enCallEnglishOnly = router.route("Call Priya", AssistantLanguage.ENGLISH)
        assertNotNull(enCallEnglishOnly)
        assertTrue(enCallEnglishOnly!!.reply.none { it in '\u0900'..'\u097F' })

        val alarm = router.route("Maya set an alarm for 6:30 am", AssistantLanguage.ENGLISH)
        assertNotNull(alarm)
        assertTrue(alarm!!.action is AssistantAction.SetAlarm)
        assertEquals(6, (alarm.action as AssistantAction.SetAlarm).hour)
        assertEquals(30, (alarm.action as AssistantAction.SetAlarm).minute)

        val timer = router.route("Set a timer for 5 minutes", AssistantLanguage.ENGLISH)
        assertNotNull(timer)
        assertTrue(timer!!.action is AssistantAction.SetTimer)
        assertEquals(300, (timer.action as AssistantAction.SetTimer).seconds)

        val sms = router.route("Send SMS to Vikram saying Running 10 mins late", AssistantLanguage.ENGLISH)
        assertNotNull(sms)
        assertTrue(sms!!.action is AssistantAction.SendSms)
        assertEquals("Vikram", (sms.action as AssistantAction.SendSms).target)

        val nav = router.route("Navigate to Indira Gandhi Airport", AssistantLanguage.ENGLISH)
        assertNotNull(nav)
        assertTrue(nav!!.action is AssistantAction.NavigateMaps)
    }

    @Test
    fun viewModel_biometricLockAndBackgroundSync_updateStateFlows() = runBlocking {
        var callbackState: Boolean? = null
        val vm = AetherViewModel(
            currentUserId = "preview_test_user",
            userDisplayName = "Test User",
            userEmail = "testuser@example.com",
            deviceId = "preview_device",
            isPreviewMode = true,
            isOnlineProvider = { false },
            syncRepository = null,
            dao = db.aetherDao(),
            preferencesRepository = PreferencesRepository(context),
            geminiRepository = GeminiAssistantRepository(),
            workspaceRepository = GoogleWorkspaceRepository(),
            voiceEngine = VoiceEngine(context),
            actionExecutor = DeviceActionExecutor(context),
            localIntentRouter = LocalIntentRouter(),
            onBackgroundSyncChanged = { callbackState = it }
        )

        vm.toggleBiometricVaultLock(true)
        val locked = withTimeout(5000L) {
            vm.isVaultUnlocked.first { !it }
        }
        assertEquals(false, locked)

        vm.markVaultUnlocked()
        val unlocked = withTimeout(5000L) {
            vm.isVaultUnlocked.first { it }
        }
        assertEquals(true, unlocked)

        vm.lockVaultNow()
        val relocked = withTimeout(5000L) {
            vm.isVaultUnlocked.first { !it }
        }
        assertEquals(false, relocked)

        vm.toggleBackgroundSync(false)
        val syncDisabled = withTimeout(5000L) {
            vm.preferences.first { !it.backgroundSyncEnabled }
        }
        withTimeout(5000L) {
            vm.statusBanner.first { it?.contains("Background sync paused") == true }
        }
        assertEquals(false, syncDisabled.backgroundSyncEnabled)
        assertEquals(false, callbackState)
    }

    @Test
    fun viewModel_exportAndRestoreEncryptedSnapshot_recoversDeletedNotesAndMemories() = runBlocking {
        val vm = createPreviewViewModel()

        vm.addEncryptedNote("Travel Plan", "Book train tickets for Delhi on Friday", "keep_note")
        vm.addEncryptedMemory("Prefers morning coffee at 8 AM", "preference", 4)

        val initialItems = withTimeout(5000L) {
            vm.vaultItems.first { list -> list.any { it.titlePreview == "Travel Plan" } }
        }
        val initialMemories = withTimeout(5000L) {
            vm.memories.first { list -> list.any { it.text.contains("morning coffee") } }
        }

        val snapshotJson = vm.buildEncryptedSnapshotJson()
        assertTrue(snapshotJson.contains("maya_backup_v2"))

        vm.deleteVaultItem(initialItems.first().id)
        vm.deleteMemory(initialMemories.first().id)

        withTimeout(5000L) { vm.vaultItems.first { it.isEmpty() } }
        withTimeout(5000L) { vm.memories.first { it.isEmpty() } }

        val msg = vm.applyRestoredSnapshotJson(snapshotJson)
        assertTrue(msg.contains("Restored 1 item(s) and 1 memory item(s)"))

        val restoredItems = withTimeout(5000L) {
            vm.vaultItems.first { list -> list.any { it.titlePreview == "Travel Plan" } }
        }
        val restoredMemories = withTimeout(5000L) {
            vm.memories.first { list -> list.any { it.text.contains("morning coffee") } }
        }
        assertEquals("Book train tickets for Delhi on Friday", restoredItems.first().body)
        assertEquals("Prefers morning coffee at 8 AM", restoredMemories.first().text)
    }

    @Test
    fun viewModel_chatModesRolesStudioAndMaps_updateStatesCorrectly() {
        val vm = createPreviewViewModel()

        vm.setChatMode(GeminiChatMode.GENERAL)
        assertEquals("gemini-3.8-flash", vm.chatMode.value.modelName)

        vm.setChatMode(GeminiChatMode.DEEP_REASONING)
        assertEquals("gemini-4-argon", vm.chatMode.value.modelName)

        vm.setChatMode(GeminiChatMode.FAST_LITE)
        assertEquals("gemini-3.5-flash-lite", vm.chatMode.value.modelName)

        vm.setChatMode(GeminiChatMode.SEARCH_GROUNDED)
        assertEquals("gemini-3.8-flash", vm.chatMode.value.modelName)
        assertTrue(vm.chatMode.value.usesGoogleSearch)

        vm.setChatMode(GeminiChatMode.MAPS_GROUNDED)
        assertEquals("gemini-3.8-flash", vm.chatMode.value.modelName)
        assertTrue(vm.chatMode.value.usesGoogleMaps)

        vm.setChatbotRole(ChatbotRole.ARCHITECT)
        assertEquals(ChatbotRole.ARCHITECT, vm.chatbotRole.value)

        vm.updateExplorerLocation(28.6139, 77.2090, hasDeviceLocation = true)
        assertEquals(28.6139, vm.mapsExplorerState.value.centerLat, 0.0001)
        assertEquals(77.2090, vm.mapsExplorerState.value.centerLng, 0.0001)
        assertTrue(vm.mapsExplorerState.value.hasDeviceLocation)

        vm.generateOrEditStudioImage("   ", null, StudioAspectRatio.SQUARE)
        assertTrue(vm.imageStudioState.value is ImageStudioUiState.Error)
        vm.clearImageStudioState()
        assertTrue(vm.imageStudioState.value is ImageStudioUiState.Idle)
    }

    @Test
    fun viewModel_autoRoutesImagePrompt_persistsModelTagAndClearsChatSafely() = runBlocking {
        val vm = createPreviewViewModel()
        vm.addEncryptedNote("Keep Safe", "Must survive clear chat", "keep_note")
        withTimeout(5000L) {
            vm.vaultItems.first { list -> list.any { it.titlePreview == "Keep Safe" } }
        }

        vm.submitCommand("Generate an image of a luminous cyberpunk temple")

        val navEvent = withTimeout(5000L) {
            vm.pendingNavEvent.first { it != null }
        }
        assertTrue(navEvent is com.example.ui.state.AssistantNavEvent.OpenImageStudio)
        assertEquals("a luminous cyberpunk temple", vm.pendingStudioPrompt.value)

        // Create a fresh ViewModel on the same Room DB (simulating app restart) to verify modelTag persists!
        val restartedVm = createPreviewViewModel()
        val persistedMessages = withTimeout(5000L) {
            restartedVm.messages.first { list -> list.any { it.role == "assistant" } }
        }
        val assistantMsg = persistedMessages.last { it.role == "assistant" }
        assertEquals(GeminiAssistantRepository.MODEL_IMAGE_NANO_BANANA, assistantMsg.modelTag)

        // Clearing conversation wipes chat messages without touching Vault notes
        restartedVm.clearConversation()
        withTimeout(5000L) {
            restartedVm.messages.first { it.isEmpty() }
        }
        val vaultAfterClear = withTimeout(5000L) {
            restartedVm.vaultItems.first { list -> list.any { it.titlePreview == "Keep Safe" } }
        }
        assertEquals(1, vaultAfterClear.size)
    }

    @Test
    fun geminiLiveVoiceManager_mapsAllLiveToolCallsAndSelectsVoice() {
        val callAction = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "call_contact",
            args = mapOf("contact_name" to JsonPrimitive("Rahul Verma"))
        )
        assertTrue(callAction is AssistantAction.CallContact)
        assertEquals("Rahul Verma", (callAction as AssistantAction.CallContact).target)

        val openAppAction = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "open_app",
            args = mapOf("app_name" to JsonPrimitive("Instagram"))
        )
        assertTrue(openAppAction is AssistantAction.OpenApp)
        assertEquals("Instagram", (openAppAction as AssistantAction.OpenApp).appName)

        val waAction = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "send_whatsapp",
            args = mapOf(
                "contact_name" to JsonPrimitive("Priya"),
                "message" to JsonPrimitive("On my way"),
                "is_call" to JsonPrimitive(false)
            )
        )
        assertTrue(waAction is AssistantAction.WhatsAppMessage)
        assertEquals("Priya", (waAction as AssistantAction.WhatsAppMessage).target)
        assertEquals("On my way", waAction.message)

        val smsAction = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "send_sms",
            args = mapOf(
                "contact_name" to JsonPrimitive("Vikram"),
                "message" to JsonPrimitive("Call me back")
            )
        )
        assertTrue(smsAction is AssistantAction.SendSms)
        assertEquals("Vikram", (smsAction as AssistantAction.SendSms).target)

        val alarmAction = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "set_alarm",
            args = mapOf(
                "hour" to JsonPrimitive(6),
                "minute" to JsonPrimitive(45),
                "label" to JsonPrimitive("Workout")
            )
        )
        assertTrue(alarmAction is AssistantAction.SetAlarm)
        assertEquals(6, (alarmAction as AssistantAction.SetAlarm).hour)
        assertEquals(45, alarmAction.minute)

        val timerAction = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "set_timer",
            args = mapOf("seconds" to JsonPrimitive(180), "label" to JsonPrimitive("Tea"))
        )
        assertTrue(timerAction is AssistantAction.SetTimer)
        assertEquals(180, (timerAction as AssistantAction.SetTimer).seconds)

        val navAction = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "navigate_maps",
            args = mapOf("destination" to JsonPrimitive("Connaught Place"))
        )
        assertTrue(navAction is AssistantAction.NavigateMaps)
        assertEquals("Connaught Place", (navAction as AssistantAction.NavigateMaps).destination)

        val noteAction = GeminiLiveVoiceManager.mapFunctionCallToAction(
            name = "save_note",
            args = mapOf("title" to JsonPrimitive("Groceries"), "body" to JsonPrimitive("Buy milk and eggs"))
        )
        assertTrue(noteAction is AssistantAction.SaveKeepNote)
        assertEquals("Groceries", (noteAction as AssistantAction.SaveKeepNote).title)

        val vm = createPreviewViewModel()
        vm.selectLiveVoice(MayaLiveVoice.KORE)
        assertEquals(MayaLiveVoice.KORE, vm.liveState.value.selectedVoice)
    }

    @Test
    fun viewModel_remindersCrudAndSuggestionChips_workEndToEnd(): Unit = runBlocking {
        val vm = createPreviewViewModel()

        vm.addReminder("Pay electricity bill", "Tomorrow 10:00 AM", "Monthly")
        val added = withTimeout(5000L) {
            vm.reminders.first { list -> list.any { it.title == "Pay electricity bill" } }
        }
        assertEquals(1, added.size)
        assertEquals("Tomorrow 10:00 AM", added.first().timeLabel)
        assertEquals(false, added.first().isDone)
        // Reminders should not clutter the Notes tab
        assertEquals(0, vm.notes.value.size)

        // "What's on my day?" chip summarizes real reminders
        vm.submitCommand("What's on my day?")
        val summaryMsg = withTimeout(5000L) {
            vm.messages.first { msgs -> msgs.any { it.role == "assistant" && it.text.contains("Pay electricity bill") } }
        }
        assertTrue(summaryMsg.any { it.text.contains("Pay electricity bill") })

        // Toggle done & delete reminder
        vm.toggleReminderDone(added.first())
        val doneList = withTimeout(5000L) {
            vm.reminders.first { list -> list.firstOrNull()?.isDone == true }
        }
        assertTrue(doneList.first().isDone)

        vm.deleteReminder(doneList.first().id)
        withTimeout(5000L) {
            vm.reminders.first { it.isEmpty() }
        }
    }

    private fun createPreviewViewModel(): AetherViewModel = AetherViewModel(
        currentUserId = "preview_test_user",
        userDisplayName = "Test User",
        userEmail = "testuser@example.com",
        deviceId = "preview_device",
        isPreviewMode = true,
        isOnlineProvider = { false },
        syncRepository = null,
        dao = db.aetherDao(),
        preferencesRepository = PreferencesRepository(context),
        geminiRepository = GeminiAssistantRepository(),
        workspaceRepository = GoogleWorkspaceRepository(),
        voiceEngine = VoiceEngine(context),
        actionExecutor = DeviceActionExecutor(context),
        localIntentRouter = LocalIntentRouter()
    )
}
