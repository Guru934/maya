package com.example.ui

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.test.core.app.ApplicationProvider
import com.example.core.intent.MayaReminder
import com.example.core.intent.RoutingLayer
import com.example.core.voice.LiveActionLogItem
import com.example.core.voice.LiveSessionUiState
import com.example.core.voice.MayaLiveVoice
import com.example.core.voice.VoiceUiState
import com.example.data.local.AssistantLanguage
import com.example.data.local.UserPrivacyPreferences
import com.example.data.remote.ChatbotRole
import com.example.data.remote.DriveSnapshotFile
import com.example.data.remote.GeminiChatMode
import com.example.data.remote.StudioAspectRatio
import com.example.ui.assistant.AssistantScreen
import com.example.ui.auth.AuthScreen
import com.example.ui.maps.MapsExplorerScreen
import com.example.ui.mystuff.MyStuffScreen
import com.example.ui.roadmap.RoadmapPrivacyScreen
import com.example.ui.state.AssistantProcessingState
import com.example.ui.state.DecryptedMemory
import com.example.ui.state.DecryptedMessage
import com.example.ui.state.DecryptedVaultItem
import com.example.ui.state.GroundingAttachment
import com.example.ui.state.ImageStudioUiState
import com.example.ui.state.MapPinItem
import com.example.ui.state.MapsExplorerUiState
import com.example.ui.state.MapsPlaceLink
import com.example.ui.state.WebSourceLink
import com.example.ui.studio.ImageStudioScreen
import com.example.ui.theme.AetherTheme
import com.example.ui.vault.VaultMemoryScreen
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class PreviewModeTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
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
    }

    @Test
    fun authScreen_continueAsTestUserButton_triggersPreviewCallback() {
        var previewTriggered = false
        composeRule.setContent {
            AetherTheme {
                AuthScreen(
                    onAuthSuccess = {},
                    onContinueAsTestUser = { previewTriggered = true }
                )
            }
        }

        composeRule.onNodeWithText("Try without signing in").assertExists()
        composeRule.onNodeWithText("Sign in with Google").assertExists()
        composeRule.onNodeWithTag("continue_as_test_user_button")
            .performScrollTo()
            .performClick()
        composeRule.waitForIdle()
        assertTrue(previewTriggered)
    }

    @Test
    fun assistantScreen_greetingChipsAndLanguageSwitcher_workCleanly() {
        val selected = mutableListOf<AssistantLanguage>()
        val sentChips = mutableListOf<String>()
        composeRule.setContent {
            AetherTheme {
                AssistantScreen(
                    messages = emptyList(),
                    voiceState = VoiceUiState(),
                    processingState = AssistantProcessingState.Idle,
                    preferences = UserPrivacyPreferences(assistantLanguage = AssistantLanguage.BILINGUAL),
                    statusBanner = null,
                    isPreviewMode = true,
                    userDisplayName = "Guru Sharma",
                    onStartVoice = {},
                    onStopVoice = {},
                    onSendCommand = { cmd, _ -> sentChips += cmd },
                    onExecuteAction = {},
                    onToggleTts = {},
                    onSelectLanguage = { selected += it },
                    onDismissBanner = {}
                )
            }
        }

        composeRule.onNodeWithTag("home_greeting_title").assertExists()
        composeRule.onNodeWithTag("voice_orb_button").assertExists()
        composeRule.onNodeWithTag("command_input_field").assertExists()
        composeRule.onNodeWithTag("chip_set_reminder").performClick()
        composeRule.onNodeWithTag("chip_whats_on_my_day").performClick()
        composeRule.onNodeWithTag("chip_remember_something").performClick()
        composeRule.onNodeWithTag("chip_call_someone").performClick()

        composeRule.onNodeWithTag("lang_pill_hi").performClick()
        composeRule.onNodeWithTag("lang_pill_en").performClick()
        composeRule.onNodeWithTag("lang_pill_both").performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf("Set a reminder", "What's on my day?", "Remember something", "Call someone"),
            sentChips
        )
        assertEquals(
            listOf(AssistantLanguage.HINDI, AssistantLanguage.ENGLISH, AssistantLanguage.BILINGUAL),
            selected
        )
    }

    @Test
    fun assistantScreen_alwaysVisibleInputBar_sendsTypedCommand() {
        var sentCommand = ""
        composeRule.setContent {
            AetherTheme {
                AssistantScreen(
                    messages = emptyList(),
                    voiceState = VoiceUiState(),
                    processingState = AssistantProcessingState.Idle,
                    preferences = UserPrivacyPreferences(),
                    statusBanner = null,
                    isPreviewMode = true,
                    onStartVoice = {},
                    onStopVoice = {},
                    onSendCommand = { cmd, _ -> sentCommand = cmd },
                    onExecuteAction = {},
                    onToggleTts = {},
                    onDismissBanner = {}
                )
            }
        }

        composeRule.onNodeWithTag("command_input_field").performTextInput("Tell me a joke")
        composeRule.onNodeWithTag("send_command_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Tell me a joke", sentCommand)
    }

    @Test
    fun settingsScreen_cleanGroupsNoRoadmap_opensHubsSelectsHindiAndExpandsAdvanced() {
        var workspaceOpened = false
        var vaultOpened = false
        var pickedLanguage: AssistantLanguage? = null

        composeRule.setContent {
            AetherTheme {
                RoadmapPrivacyScreen(
                    userEmail = "testuser@example.com",
                    isPreviewMode = true,
                    preferences = UserPrivacyPreferences(),
                    encryptionFingerprint = "TEST-FP",
                    hardwareKeystoreReady = false,
                    pendingSyncCount = 0,
                    workspaceConnected = false,
                    deviceContactsCount = 3,
                    vaultItemsCount = 2,
                    memoriesCount = 1,
                    onOpenWorkspace = { workspaceOpened = true },
                    onOpenVault = { vaultOpened = true },
                    onSelectLanguage = { pickedLanguage = it },
                    onToggleLocalPrivacy = {},
                    onToggleOfflineMode = {},
                    onToggleTts = {},
                    onUpdateSyncPassphrase = {},
                    onFlushOfflineQueue = {},
                    onSignOut = {}
                )
            }
        }

        // Roadmap & Phase cards are completely removed
        composeRule.onNodeWithText("Architecture & Implementation Roadmap").assertDoesNotExist()

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_lang_hi"))
        composeRule.onNodeWithTag("settings_lang_hi").performClick()

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_open_workspace"))
        composeRule.onNodeWithTag("settings_open_workspace").performClick()

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_open_vault"))
        composeRule.onNodeWithTag("settings_open_vault").performClick()

        // Advanced switches are collapsed by default until toggled open
        composeRule.onNodeWithTag("switch_offline_mode").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_advanced_toggle"))
        composeRule.onNodeWithTag("settings_advanced_toggle").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("switch_offline_mode").assertExists()

        assertTrue(workspaceOpened)
        assertTrue(vaultOpened)
        assertEquals(AssistantLanguage.HINDI, pickedLanguage)
    }

    @Test
    fun settingsScreen_biometricLock_sealsPassphraseUntilUnlocked() {
        var unlockPromptTriggered = false

        composeRule.setContent {
            AetherTheme {
                RoadmapPrivacyScreen(
                    userEmail = "testuser@example.com",
                    isPreviewMode = true,
                    preferences = UserPrivacyPreferences(biometricVaultLock = true),
                    encryptionFingerprint = "TEST-FP",
                    hardwareKeystoreReady = false,
                    pendingSyncCount = 0,
                    isVaultUnlocked = false,
                    onUnlockVaultRequested = { unlockPromptTriggered = true },
                    onToggleLocalPrivacy = {},
                    onToggleOfflineMode = {},
                    onToggleTts = {},
                    onUpdateSyncPassphrase = {},
                    onFlushOfflineQueue = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithTag("e2ee_passphrase_input").assertDoesNotExist()
        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("unlock_biometric_button"))
        composeRule.onNodeWithTag("unlock_biometric_button").performClick()
        composeRule.waitForIdle()

        assertTrue(unlockPromptTriggered)
    }

    @Test
    fun myStuffScreen_switchesBetweenRemindersNotesAndMemories() {
        var deletedMemoryId = ""
        composeRule.setContent {
            AetherTheme {
                MyStuffScreen(
                    reminders = listOf(
                        MayaReminder(
                            id = "r1",
                            title = "Take vitamins",
                            timeLabel = "8:00 AM",
                            repeatRule = "Daily",
                            isDone = false
                        )
                    ),
                    notes = listOf(
                        DecryptedVaultItem(
                            id = "n1",
                            itemType = "keep_note",
                            titlePreview = "Packing list",
                            body = "Charger, passport, headphones",
                            workspaceSynced = false,
                            sourceDevice = "Phone",
                            updatedAtMillis = 1000L,
                            syncedToCloud = true
                        )
                    ),
                    memories = listOf(
                        DecryptedMemory(
                            id = "m1",
                            category = "personal",
                            text = "Prefers dark roast coffee",
                            sourceDevice = "Phone",
                            importance = 4,
                            updatedAtMillis = 1000L,
                            syncedToCloud = true
                        )
                    ),
                    searchQuery = "",
                    onSearchQueryChange = {},
                    onAddReminder = { _, _, _ -> },
                    onToggleReminderDone = {},
                    onDeleteReminder = {},
                    onAddNote = { _, _ -> },
                    onDeleteNote = {},
                    onAddMemory = {},
                    onDeleteMemory = { deletedMemoryId = it }
                )
            }
        }

        composeRule.onNodeWithText("Take vitamins").assertExists()
        composeRule.onNodeWithTag("my_stuff_tab_notes").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Packing list").assertExists()
        composeRule.onNodeWithTag("my_stuff_tab_memories").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Prefers dark roast coffee").assertExists()
        composeRule.onNodeWithTag("delete_memory_m1").performClick()
        composeRule.waitForIdle()
        assertEquals("m1", deletedMemoryId)
    }

    @Test
    fun vaultScreen_driveBackupAndRestore_triggerCallbacks() {
        var driveBackupClicked = false
        var restoredFileId: String? = null

        composeRule.setContent {
            AetherTheme {
                VaultMemoryScreen(
                    searchQuery = "",
                    vaultItems = emptyList(),
                    memories = emptyList(),
                    connectedDevices = emptyList(),
                    pendingSyncCount = 0,
                    hasDriveAccess = true,
                    driveSnapshots = listOf(
                        DriveSnapshotFile(
                            id = "drive_1",
                            name = "aether_vault_snapshot_20261116.json",
                            modifiedTime = "2026-11-16T14:55:00Z",
                            sizeBytes = 1024L
                        )
                    ),
                    onSearchQueryChange = {},
                    onAddVaultNote = { _, _ -> },
                    onAddMemory = {},
                    onDeleteVaultItem = {},
                    onDeleteMemory = {},
                    onBackupToDrive = { driveBackupClicked = true },
                    onRestoreFromDrive = { restoredFileId = it }
                )
            }
        }

        composeRule.onNodeWithTag("vault_lazy_column")
            .performScrollToIndex(3)
        composeRule.onNodeWithTag("backup_to_drive_button")
            .performClick()
        composeRule.onNodeWithTag("restore_drive_snapshot_drive_1")
            .performClick()
        composeRule.waitForIdle()

        assertTrue(driveBackupClicked)
        assertEquals("drive_1", restoredFileId)
    }

    @Test
    fun assistantScreen_modesRolesAndGrounding_renderAndSwitchCleanly() {
        val selectedModes = mutableListOf<GeminiChatMode>()
        var roleCycled = false
        var studioOpened = false
        var mapsOpened = false

        val groundedMsg = DecryptedMessage(
            id = "m1",
            role = "assistant",
            text = "Top specialty coffee spots nearby.",
            routingLayer = RoutingLayer.GEMINI_CLOUD,
            actionType = "NONE",
            modelTag = "gemini-3.8-flash",
            grounding = GroundingAttachment(
                webSources = listOf(WebSourceLink("Specialty Coffee Guide", "https://example.com/coffee")),
                mapsPlaces = listOf(MapsPlaceLink("Blue Tokai Coffee", "https://maps.google.com/?cid=123", "places/123"))
            ),
            sourceDevice = "Preview",
            createdAtMillis = 1000L,
            syncedToCloud = false
        )

        composeRule.setContent {
            AetherTheme {
                AssistantScreen(
                    messages = listOf(groundedMsg),
                    voiceState = VoiceUiState(),
                    processingState = AssistantProcessingState.Idle,
                    preferences = UserPrivacyPreferences(),
                    statusBanner = null,
                    isPreviewMode = true,
                    chatMode = GeminiChatMode.GENERAL,
                    chatbotRole = ChatbotRole.CONCIERGE,
                    onSelectChatMode = { selectedModes += it },
                    onSelectChatbotRole = { roleCycled = true },
                    onOpenImageStudio = { studioOpened = true },
                    onOpenMapsExplorer = { mapsOpened = true },
                    onStartVoice = {},
                    onStopVoice = {},
                    onSendCommand = { _, _ -> },
                    onExecuteAction = {},
                    onToggleTts = {},
                    onSelectLanguage = {},
                    onDismissBanner = {}
                )
            }
        }

        // Grounding chips render directly in the clean conversation stream
        composeRule.onNodeWithText("Specialty Coffee Guide").assertExists()
        composeRule.onNodeWithText("Blue Tokai Coffee").assertExists()

        // Open Maya Tools bottom sheet to select modes, role, Image Studio & Maps Explorer
        composeRule.onNodeWithTag("open_tools_sheet_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_mode_strip").performScrollToNode(hasTestTag("chat_mode_smart"))
        composeRule.onNodeWithTag("chat_mode_smart").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_tools_sheet_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_mode_strip").performScrollToNode(hasTestTag("chat_mode_search"))
        composeRule.onNodeWithTag("chat_mode_search").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_tools_sheet_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chatbot_role_chip").performClick()
        composeRule.onNodeWithTag("open_image_studio_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("open_tools_sheet_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("open_maps_explorer_button").performClick()
        composeRule.waitForIdle()

        assertEquals(
            listOf(
                GeminiChatMode.DEEP_REASONING,
                GeminiChatMode.SEARCH_GROUNDED
            ),
            selectedModes
        )
        assertTrue(roleCycled)
        assertTrue(studioOpened)
        assertTrue(mapsOpened)
    }

    @Test
    fun imageStudioScreen_generatePrompt_invokesCallback() {
        var submittedPrompt = ""
        composeRule.setContent {
            AetherTheme {
                ImageStudioScreen(
                    uiState = ImageStudioUiState.Idle,
                    onGenerateOrEdit = { p, _, _ -> submittedPrompt = p },
                    onNavigateBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("image_studio_prompt_input")
            .performTextInput("Cyberpunk library in neon rain")
        composeRule.onNodeWithTag("image_studio_generate_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Cyberpunk library in neon rain", submittedPrompt)
    }

    @Test
    fun mapsExplorerScreen_searchAndPlaces_renderAndTriggerCallback() {
        var searchedQuery = ""
        composeRule.setContent {
            AetherTheme {
                MapsExplorerScreen(
                    uiState = MapsExplorerUiState(
                        answerText = "Found 1 open coffee roastery nearby.",
                        pins = listOf(MapPinItem("Third Wave Coffee", "https://maps.google.com/?cid=456", "places/456", 28.61, 77.20))
                    ),
                    onUpdateLocation = { _, _, _ -> },
                    onSearchNearby = { searchedQuery = it },
                    onNavigateBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("maps_search_input").performTextInput("Coffee nearby")
        composeRule.onNodeWithTag("maps_ask_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Coffee nearby", searchedQuery)
        composeRule.onNodeWithTag("maps_explorer_list")
            .performScrollToNode(hasText("Third Wave Coffee"))
        composeRule.onNodeWithText("Third Wave Coffee").assertExists()
    }

    @Test
    fun assistantScreen_markdownCopySpeakStopAndClearChat_workCorrectly() {
        var spokenText = ""
        var stopGenClicked = false
        var clearConfirmed = false
        var noticeText = ""

        val markdownMsg = DecryptedMessage(
            id = "md_1",
            role = "assistant",
            text = "## Plan\n- **Step 1**: Verify E2EE\n```kotlin\nval ready = true\n```",
            routingLayer = RoutingLayer.GEMINI_CLOUD,
            actionType = "NONE",
            modelTag = "gemini-4-argon",
            sourceDevice = "Preview",
            createdAtMillis = 2000L,
            syncedToCloud = false
        )

        composeRule.setContent {
            AetherTheme {
                AssistantScreen(
                    messages = listOf(markdownMsg),
                    voiceState = VoiceUiState(),
                    processingState = AssistantProcessingState.StreamingChat("Streaming partial...", "gemini-4-argon"),
                    preferences = UserPrivacyPreferences(),
                    statusBanner = null,
                    isPreviewMode = true,
                    onStartVoice = {},
                    onStopVoice = {},
                    onSendCommand = { _, _ -> },
                    onExecuteAction = {},
                    onToggleTts = {},
                    onStopGeneration = { stopGenClicked = true },
                    onSpeakMessage = { spokenText = it },
                    onClearConversation = { clearConfirmed = true },
                    onShowNotice = { noticeText = it },
                    onDismissBanner = {}
                )
            }
        }

        composeRule.onNodeWithText("Plan").assertExists()
        composeRule.onNodeWithText("val ready = true").assertExists()
        composeRule.onNodeWithTag("copy_msg_md_1").performClick()
        composeRule.onNodeWithTag("speak_msg_md_1").performClick()
        composeRule.onNodeWithTag("stop_generating_button").performClick()
        composeRule.onNodeWithTag("open_tools_sheet_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("clear_chat_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_clear_chat_button").performClick()
        composeRule.waitForIdle()

        assertTrue(noticeText.contains("Copied"))
        assertTrue(spokenText.contains("Step 1"))
        assertTrue(stopGenClicked)
        assertTrue(clearConfirmed)
    }

    @Test
    fun assistantScreen_liveVoiceStage_rendersLiveControlsActionsAndVoicePicker() {
        var muteToggled = false
        var liveEnded = false
        var pickedVoice: MayaLiveVoice? = null

        composeRule.setContent {
            AetherTheme {
                AssistantScreen(
                    messages = emptyList(),
                    voiceState = VoiceUiState(),
                    liveState = LiveSessionUiState(
                        isLive = true,
                        activeModelName = "gemini-3.1-flash-live-preview",
                        selectedVoice = MayaLiveVoice.AOEDE,
                        userCaption = "Open Instagram for me",
                        mayaCaption = "Opening Instagram now.",
                        recentActions = listOf(
                            LiveActionLogItem(
                                summary = "Open Instagram",
                                detail = "Opened Instagram",
                                success = true
                            )
                        )
                    ),
                    processingState = AssistantProcessingState.Idle,
                    preferences = UserPrivacyPreferences(),
                    statusBanner = null,
                    isPreviewMode = true,
                    onToggleLiveMute = { muteToggled = true },
                    onStopLiveVoice = { liveEnded = true },
                    onSelectLiveVoice = { pickedVoice = it },
                    onStartVoice = {},
                    onStopVoice = {},
                    onSendCommand = { _, _ -> },
                    onExecuteAction = {},
                    onToggleTts = {},
                    onDismissBanner = {}
                )
            }
        }

        composeRule.onNodeWithTag("live_voice_orb").assertExists()
        composeRule.onNodeWithTag("live_captions_box").assertExists()
        composeRule.onNodeWithText("Open Instagram for me").assertExists()
        composeRule.onNodeWithText("Opening Instagram now.").assertExists()
        composeRule.onNodeWithText("Open Instagram").assertExists()
        composeRule.onNodeWithTag("live_mute_button").performClick()
        composeRule.onNodeWithTag("live_voice_picker_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("live_voice_KORE").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("end_live_button").performClick()
        composeRule.waitForIdle()

        assertTrue(muteToggled)
        assertTrue(liveEnded)
        assertEquals(MayaLiveVoice.KORE, pickedVoice)
    }
}
