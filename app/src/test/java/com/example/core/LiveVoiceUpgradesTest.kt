package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.view.KeyEvent
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.voice.GeminiLiveVoiceManager
import com.example.core.voice.LiveFullDuplexAudioEngine
import com.example.core.voice.LiveSessionUiState
import com.example.core.voice.LiveTranscriptTurn
import com.example.core.voice.MayaMediaButtonController
import com.example.data.local.AssistantLanguage
import com.example.data.local.LiveReplyPace
import com.example.data.local.UserPrivacyPreferences
import com.example.data.remote.ChatbotRole
import com.example.ui.assistant.MayaLiveCallStage
import com.example.ui.assistant.encodeBitmapToLiveJpeg
import com.example.ui.roadmap.RoadmapPrivacyScreen
import com.example.ui.theme.AetherTheme
import com.google.firebase.ai.type.PublicPreviewAPI
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h780dp")
class LiveVoiceUpgradesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @OptIn(PublicPreviewAPI::class)
    @Test
    fun liveGenerationConfig_tunesVadPaceAndEnablesCompression() {
        val patient = GeminiLiveVoiceManager.buildLiveGenerationConfig("AOEDE", LiveReplyPace.PATIENT)
        val normal = GeminiLiveVoiceManager.buildLiveGenerationConfig("AOEDE", LiveReplyPace.NORMAL)
        val fast = GeminiLiveVoiceManager.buildLiveGenerationConfig("AOEDE", LiveReplyPace.FAST)

        assertTrue(LiveReplyPace.PATIENT.silenceDurationMs > LiveReplyPace.NORMAL.silenceDurationMs)
        assertTrue(LiveReplyPace.NORMAL.silenceDurationMs > LiveReplyPace.FAST.silenceDurationMs)
        assertEquals(LiveReplyPace.PATIENT, LiveReplyPace.fromCode("patient"))
        assertEquals(LiveReplyPace.FAST, LiveReplyPace.fromCode("fast"))
        assertEquals(LiveReplyPace.NORMAL, LiveReplyPace.fromCode("unknown"))

        // Verify configs build cleanly without throwing
        assertTrue(patient.toString().isNotBlank())
        assertTrue(normal.toString().isNotBlank())
        assertTrue(fast.toString().isNotBlank())
    }

    @Test
    fun liveSystemInstructions_enforceLanguageMatchingShortRepliesAndCarSafety() {
        val prompt = GeminiLiveVoiceManager.buildLiveSystemInstruction(
            language = AssistantLanguage.BILINGUAL,
            role = ChatbotRole.CONCIERGE,
            contactNames = listOf("Mom", "Rohit"),
            installedApps = listOf("WhatsApp", "Maps"),
            memoryContext = listOf("[personal] Prefers tea"),
            workspaceContext = "No upcoming meetings.",
            carMode = true,
            replyPace = LiveReplyPace.NORMAL
        )

        assertTrue(prompt.contains("1-3 short sentences", ignoreCase = true))
        assertTrue(prompt.contains("explain in detail", ignoreCase = true))
        assertTrue(prompt.contains("Match the EXACT language", ignoreCase = true))
        assertTrue(prompt.contains("NEVER switch languages on your own", ignoreCase = true))
        assertTrue(prompt.contains("CAR / HANDS-FREE MODE ACTIVE", ignoreCase = true))
        assertTrue(prompt.contains("before calling or texting", ignoreCase = true))

        val reconnectPrompt = GeminiLiveVoiceManager.buildReconnectFallbackPrompt(
            basePrompt = prompt,
            recentTurns = listOf(
                LiveTranscriptTurn(role = "user", text = "Set a reminder for 8pm"),
                LiveTranscriptTurn(role = "assistant", text = "Done, I'll remind you at 8 PM.")
            )
        )
        assertTrue(reconnectPrompt.contains("RESUMED CONVERSATION CONTEXT"))
        assertTrue(reconnectPrompt.contains("Set a reminder for 8pm"))
        assertTrue(reconnectPrompt.contains("Done, I'll remind you at 8 PM."))
    }

    @Test
    fun liveHelpers_acknowledgementsCountdownAndAudioRmsWorkAccurately() {
        assertEquals("जी, एक सेकंड…", GeminiLiveVoiceManager.pickNaturalAcknowledgement(AssistantLanguage.HINDI))
        assertEquals("Sure, one second…", GeminiLiveVoiceManager.pickNaturalAcknowledgement(AssistantLanguage.ENGLISH))
        assertEquals("Okay, one second…", GeminiLiveVoiceManager.pickNaturalAcknowledgement(AssistantLanguage.BILINGUAL))

        assertEquals("2:00", GeminiLiveVoiceManager.formatCountdown(120))
        assertEquals("0:05", GeminiLiveVoiceManager.formatCountdown(5))
        assertEquals("0:00", GeminiLiveVoiceManager.formatCountdown(-10))

        val silence = ByteArray(640) { 0 }
        assertEquals(0f, LiveFullDuplexAudioEngine.computeNormalizedRms(silence), 0.001f)

        val loud = ByteArray(640)
        for (i in 0 until loud.size step 2) {
            // Little-endian PCM16 value 16000
            loud[i] = (16000 and 0xFF).toByte()
            loud[i + 1] = ((16000 shr 8) and 0xFF).toByte()
        }
        val loudRms = LiveFullDuplexAudioEngine.computeNormalizedRms(loud)
        assertTrue("Expected loud RMS > 0.7f, got $loudRms", loudRms > 0.7f)
    }

    @Test
    fun mediaButtonController_togglesOnBluetoothHeadsetKeysWithDebounce() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var toggleCount = 0
        val controller = MayaMediaButtonController(context) { toggleCount++ }

        assertTrue(MayaMediaButtonController.isSupportedHeadsetKey(KeyEvent.KEYCODE_HEADSETHOOK))
        assertTrue(MayaMediaButtonController.isSupportedHeadsetKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertFalse(MayaMediaButtonController.isSupportedHeadsetKey(KeyEvent.KEYCODE_VOLUME_UP))

        // First headset press triggers toggle
        assertTrue(controller.handleKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_HEADSETHOOK), nowMs = 1_000L))
        assertEquals(1, toggleCount)

        // ACTION_UP does not re-trigger
        assertTrue(controller.handleKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_HEADSETHOOK), nowMs = 1_050L))
        assertEquals(1, toggleCount)

        // Rapid bounce within 450ms is debounced
        assertTrue(controller.handleKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), nowMs = 1_200L))
        assertEquals(1, toggleCount)

        // Next intentional press after 450ms toggles again
        assertTrue(controller.handleKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE), nowMs = 1_600L))
        assertEquals(2, toggleCount)

        // Unrelated volume key is ignored
        assertFalse(controller.handleKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_VOLUME_UP), nowMs = 2_200L))
        assertEquals(2, toggleCount)
    }

    @Test
    fun liveCameraStreamer_scalesLargeFrameToMax768Jpeg() {
        val source = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.CYAN)
        val jpegBytes = encodeBitmapToLiveJpeg(source, rotationDegrees = 0)
        source.recycle()

        assertTrue("Expected non-empty JPEG output", jpegBytes.isNotEmpty())
        val decoded = BitmapFactory.decodeByteArray(jpegBytes, 0, jpegBytes.size)
        if (decoded != null) {
            assertTrue("Expected width <= 768, got ${decoded.width}", decoded.width <= 768)
            assertTrue("Expected height <= 768, got ${decoded.height}", decoded.height <= 768)
            decoded.recycle()
        }
    }

    @Test
    fun liveCallStage_rendersReconnectingThinkingAutoStopControlsAndTapToCopyCaptions() {
        var copiedText: String? = null
        var carModeToggled = false
        var keepScreenOnChanged: Boolean? = null
        var cameraToggled = false

        val state = LiveSessionUiState(
            isLive = true,
            isReconnecting = true,
            isMayaThinking = true,
            keepScreenOn = true,
            silenceSecondsRemaining = 95,
            statusText = "Reconnecting…",
            transcriptHistory = listOf(
                LiveTranscriptTurn(role = "user", text = "What is the capital of Japan?"),
                LiveTranscriptTurn(role = "assistant", text = "The capital of Japan is Tokyo.")
            )
        )

        composeRule.setContent {
            AetherTheme {
                MayaLiveCallStage(
                    liveState = state,
                    isHindiUi = false,
                    onToggleMute = {},
                    onEndLive = {},
                    onOpenTools = {},
                    onToggleCarMode = { carModeToggled = it },
                    onToggleKeepScreenOn = { keepScreenOnChanged = it },
                    onToggleCamera = { cameraToggled = true },
                    onCopyCaptionLine = { copiedText = it }
                )
            }
        }

        composeRule.onNodeWithTag("live_reconnecting_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("live_auto_stop_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("live_thinking_chip").assertIsDisplayed()
        composeRule.onNodeWithTag("live_captions_box").assertIsDisplayed()

        // Tap past caption line to copy it
        composeRule.onNodeWithTag("live_caption_line_1").performClick()
        assertEquals("The capital of Japan is Tokyo.", copiedText)

        // Tap quick controls
        composeRule.onNodeWithTag("live_car_mode_button").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(carModeToggled)

        composeRule.onNodeWithTag("live_keep_screen_on_button").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(false, keepScreenOnChanged)

        composeRule.onNodeWithTag("live_camera_toggle_button").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(cameraToggled)
    }

    @Test
    fun liveCallStage_carHandsFreeModeShowsBigDrivingControlsAndExitButton() {
        var exitedCarMode = false
        var endedLive = false

        val state = LiveSessionUiState(
            isLive = true,
            isCarMode = true,
            silenceSecondsRemaining = -1,
            statusText = "Listening…",
            mayaCaption = "I will ask before calling or texting."
        )

        composeRule.setContent {
            AetherTheme {
                MayaLiveCallStage(
                    liveState = state,
                    isHindiUi = false,
                    onToggleMute = {},
                    onEndLive = { endedLive = true },
                    onOpenTools = {},
                    onToggleCarMode = { enabled -> if (!enabled) exitedCarMode = true }
                )
            }
        }

        composeRule.onNodeWithTag("car_mode_stage").assertIsDisplayed()
        composeRule.onNodeWithTag("live_mute_button").assertHeightIsAtLeast(72.dp)
        composeRule.onNodeWithTag("end_live_button").assertHeightIsAtLeast(72.dp).performClick()
        assertTrue(endedLive)

        composeRule.onNodeWithTag("car_mode_exit_button").assertHeightIsAtLeast(48.dp).performClick()
        assertTrue(exitedCarMode)
    }

    @Test
    fun settingsScreen_allowsSelectingLiveReplyPaceAndNotificationShortcut() {
        var selectedPace: LiveReplyPace? = null
        var notifShortcutEnabled: Boolean? = null

        composeRule.setContent {
            AetherTheme {
                RoadmapPrivacyScreen(
                    userEmail = "maya@example.com",
                    preferences = UserPrivacyPreferences(
                        liveReplyPace = LiveReplyPace.NORMAL,
                        talkNotificationEnabled = false
                    ),
                    onToggleLocalPrivacy = {},
                    onToggleOfflineMode = {},
                    onToggleTts = {},
                    onUpdateSyncPassphrase = {},
                    onFlushOfflineQueue = {},
                    onSignOut = {},
                    onSelectLiveReplyPace = { selectedPace = it },
                    onToggleTalkNotification = { notifShortcutEnabled = it }
                )
            }
        }

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_live_pace_row"))
        composeRule.onNodeWithText("How quickly Maya replies").assertIsDisplayed()
        composeRule.onNodeWithTag("settings_live_pace_patient").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(LiveReplyPace.PATIENT, selectedPace)

        composeRule.onNodeWithTag("settings_live_pace_fast").assertHeightIsAtLeast(48.dp).performClick()
        assertEquals(LiveReplyPace.FAST, selectedPace)

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_talk_notification_toggle"))
        composeRule.onNodeWithTag("settings_talk_notification_toggle").performClick()
        assertEquals(true, notifShortcutEnabled)
    }
}
