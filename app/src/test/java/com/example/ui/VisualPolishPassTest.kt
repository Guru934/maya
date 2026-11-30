package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.core.intent.AssistantAction
import com.example.core.intent.RoutingLayer
import com.example.core.intent.ToolCardAttachment
import com.example.core.voice.LiveSessionUiState
import com.example.core.voice.VoiceUiState
import com.example.data.local.AccentColorOption
import com.example.data.local.AppThemeMode
import com.example.data.local.UserPrivacyPreferences
import com.example.ui.assistant.AssistantScreen
import com.example.ui.assistant.MayaLiveCallStage
import com.example.ui.assistant.formatChatGroupHeader
import com.example.ui.roadmap.RoadmapPrivacyScreen
import com.example.ui.state.AssistantProcessingState
import com.example.ui.state.DecryptedMessage
import com.example.ui.theme.AetherTheme
import com.example.ui.theme.AmoledBg
import com.example.ui.theme.LightBg
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.accentPaletteFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w430dp-h932dp")
class VisualPolishPassTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun themesAndAccents_renderLightDarkAmoledAndAllFiveAccentsWithHighContrast() {
        var amoledBg: Color? = null
        var lightBg: Color? = null
        var darkSecondaryContrast = 0.0
        var lightSecondaryContrast = 0.0
        var rosePrimary: Color? = null

        composeRule.setContent {
            AetherTheme(themeMode = AppThemeMode.AMOLED, accentColor = AccentColorOption.ROSE) {
                amoledBg = MaterialTheme.colorScheme.background
                rosePrimary = MaterialTheme.colorScheme.primary
            }
            AetherTheme(themeMode = AppThemeMode.DARK, accentColor = AccentColorOption.CYAN) {
                darkSecondaryContrast = contrastRatio(
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    MaterialTheme.colorScheme.surface
                )
            }
            AetherTheme(themeMode = AppThemeMode.LIGHT, accentColor = AccentColorOption.EMERALD) {
                lightBg = MaterialTheme.colorScheme.background
                lightSecondaryContrast = contrastRatio(
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    MaterialTheme.colorScheme.surface
                )
            }
        }
        composeRule.waitForIdle()

        assertEquals(AmoledBg, amoledBg)
        assertEquals(LightBg, lightBg)
        assertEquals(accentPaletteFor(AccentColorOption.ROSE).darkPrimary, rosePrimary)
        // Ensure sunlight-readable high contrast for secondary text in both Dark and Light
        assertTrue("Dark secondary text contrast should be >= 7.0 (was $darkSecondaryContrast)", darkSecondaryContrast >= 7.0)
        assertTrue("Light secondary text contrast should be >= 7.0 (was $lightSecondaryContrast)", lightSecondaryContrast >= 7.0)
        assertEquals(4, AppThemeMode.entries.size)
        assertEquals(5, AccentColorOption.entries.size)
    }

    @Test
    fun settingsAppearanceCard_switchesThemesAndAllFiveAccentsWith48dpTargets() {
        var pickedTheme: AppThemeMode? = null
        var pickedAccent: AccentColorOption? = null

        composeRule.setContent {
            AetherTheme(themeMode = AppThemeMode.DARK, accentColor = AccentColorOption.CYAN) {
                RoadmapPrivacyScreen(
                    userEmail = "maya@example.com",
                    preferences = UserPrivacyPreferences(
                        themeMode = AppThemeMode.DARK,
                        accentColor = AccentColorOption.CYAN
                    ),
                    onToggleLocalPrivacy = {},
                    onToggleOfflineMode = {},
                    onToggleTts = {},
                    onUpdateSyncPassphrase = {},
                    onFlushOfflineQueue = {},
                    onSignOut = {},
                    onSelectThemeMode = { pickedTheme = it },
                    onSelectAccentColor = { pickedAccent = it }
                )
            }
        }

        // Verify all 4 theme options exist and meet 48dp min touch target
        AppThemeMode.entries.forEach { mode ->
            composeRule.onNodeWithTag("settings_theme_${mode.code}")
                .assertIsDisplayed()
                .assertHeightIsAtLeast(48.dp)
        }
        composeRule.onNodeWithTag("settings_theme_amoled").performClick()
        assertEquals(AppThemeMode.AMOLED, pickedTheme)

        // Verify all 5 accent swatches exist and meet 48dp min touch target
        AccentColorOption.entries.forEach { accent ->
            composeRule.onNodeWithTag("settings_accent_${accent.code}")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(48.dp)
                .assertHeightIsAtLeast(48.dp)
        }
        composeRule.onNodeWithTag("settings_accent_emerald").performClick()
        assertEquals(AccentColorOption.EMERALD, pickedAccent)
    }

    @Test
    fun smallPhone360dpWithKeyboardOpen_rendersHomeChatInputAndActionCardCleanly() {
        val now = System.currentTimeMillis()
        val earlier = now - 30 * 60_000L
        var actionTapped = false

        composeRule.setContent {
            AetherTheme(themeMode = AppThemeMode.DARK, accentColor = AccentColorOption.INDIGO) {
                // Exact 360dp small-phone width with soft keyboard open reducing available height to 360dp
                Box(
                    modifier = Modifier
                        .width(360.dp)
                        .height(360.dp)
                ) {
                    AssistantScreen(
                        messages = listOf(
                            DecryptedMessage(
                                id = "m1",
                                role = "user",
                                text = "Turn on flashlight",
                                routingLayer = RoutingLayer.LOCAL_INTENT,
                                actionType = "NONE",
                                sourceDevice = "",
                                createdAtMillis = earlier,
                                syncedToCloud = true
                            ),
                            DecryptedMessage(
                                id = "m2",
                                role = "assistant",
                                text = "Flashlight is on.",
                                routingLayer = RoutingLayer.LOCAL_INTENT,
                                actionType = "FLASHLIGHT",
                                sourceDevice = "",
                                createdAtMillis = now,
                                syncedToCloud = true,
                                action = AssistantAction.ToggleFlashlight(enabled = false),
                                toolCard = ToolCardAttachment(
                                    title = "Flashlight",
                                    status = "On right now",
                                    iconKey = "flashlight",
                                    actionButtonLabel = "Turn off",
                                    followUpAction = AssistantAction.ToggleFlashlight(enabled = false)
                                )
                            )
                        ),
                        voiceState = VoiceUiState(),
                        processingState = AssistantProcessingState.ThinkingGemini(),
                        preferences = UserPrivacyPreferences(),
                        statusBanner = null,
                        onStartVoice = {},
                        onStopVoice = {},
                        onSendCommand = { _, _ -> },
                        onExecuteAction = { actionTapped = true },
                        onToggleTts = {},
                        onDismissBanner = {}
                    )
                }
            }
        }

        // Animated background, 48dp top controls, input bar, mic orb, typing dots & unified action card
        composeRule.onNodeWithTag("animated_maya_background").assertIsDisplayed()
        composeRule.onNodeWithTag("open_history_drawer_button")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("open_tools_sheet_button")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("command_input_field").assertIsDisplayed()
        composeRule.onNodeWithTag("stop_generating_button")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("maya_typing_indicator").assertIsDisplayed()
        composeRule.onNodeWithTag("execute_action_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        assertTrue(actionTapped)
    }

    @Test
    fun largePhone430dpWithKeyboardOpen_rendersGroupedChatAndTimeHeadersCleanly() {
        val now = System.currentTimeMillis()
        val earlier = now - 30 * 60_000L

        composeRule.setContent {
            AetherTheme(themeMode = AppThemeMode.AMOLED, accentColor = AccentColorOption.CYAN) {
                // Large phone 430dp width with keyboard open reducing available height to 520dp
                Box(
                    modifier = Modifier
                        .width(430.dp)
                        .height(520.dp)
                ) {
                    AssistantScreen(
                        messages = listOf(
                            DecryptedMessage(
                                id = "m1",
                                role = "user",
                                text = "What time is it?",
                                routingLayer = RoutingLayer.LOCAL_INTENT,
                                actionType = "NONE",
                                sourceDevice = "",
                                createdAtMillis = earlier,
                                syncedToCloud = true
                            ),
                            DecryptedMessage(
                                id = "m2",
                                role = "assistant",
                                text = "It is 9:30 AM.",
                                routingLayer = RoutingLayer.LOCAL_INTENT,
                                actionType = "NONE",
                                sourceDevice = "",
                                createdAtMillis = now,
                                syncedToCloud = true
                            )
                        ),
                        voiceState = VoiceUiState(),
                        processingState = AssistantProcessingState.Idle,
                        preferences = UserPrivacyPreferences(),
                        statusBanner = null,
                        onStartVoice = {},
                        onStopVoice = {},
                        onSendCommand = { _, _ -> },
                        onExecuteAction = {},
                        onToggleTts = {},
                        onDismissBanner = {}
                    )
                }
            }
        }

        composeRule.onNodeWithTag("chat_time_group_0").assertIsDisplayed()
        composeRule.onNodeWithTag("chat_time_group_1").assertIsDisplayed()
        composeRule.onNodeWithText("What time is it?").assertIsDisplayed()
        composeRule.onNodeWithText("It is 9:30 AM.").assertIsDisplayed()
        composeRule.onNodeWithTag("command_input_field").assertIsDisplayed()
        composeRule.onNodeWithTag("voice_orb_button")
            .assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp)
            .assertHeightIsAtLeast(48.dp)
    }

    @Test
    fun largeSystemFontScale360dp_rendersGreetingWithoutCrashOrHiddenControls() {
        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.4f)
            ) {
                AetherTheme(themeMode = AppThemeMode.LIGHT, accentColor = AccentColorOption.AMBER) {
                    Box(
                        modifier = Modifier
                            .width(360.dp)
                            .height(640.dp)
                    ) {
                        AssistantScreen(
                            messages = emptyList(),
                            voiceState = VoiceUiState(),
                            processingState = AssistantProcessingState.Idle,
                            preferences = UserPrivacyPreferences(),
                            statusBanner = null,
                            userDisplayName = "Aarav",
                            onStartVoice = {},
                            onStopVoice = {},
                            onSendCommand = { _, _ -> },
                            onExecuteAction = {},
                            onToggleTts = {},
                            onDismissBanner = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("home_today_card").assertIsDisplayed()
        composeRule.onNodeWithTag("home_greeting_title").assertIsDisplayed()
        composeRule.onNodeWithTag("command_input_field").assertIsDisplayed()
        composeRule.onNodeWithTag("lang_pill_en")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription("Maya is online").assertIsDisplayed()
    }

    @Test
    fun liveVoiceStage_rendersVolumeReactiveGlowingOrbAndAccessibleControls() {
        composeRule.setContent {
            AetherTheme(themeMode = AppThemeMode.AMOLED, accentColor = AccentColorOption.CYAN) {
                MayaLiveCallStage(
                    liveState = LiveSessionUiState(
                        isLive = true,
                        audioLevel = 0.85f,
                        isMayaSpeaking = true,
                        userCaption = "What's the weather?",
                        mayaCaption = "It's sunny and 27 degrees."
                    ),
                    isHindiUi = false,
                    onToggleMute = {},
                    onEndLive = {},
                    onOpenTools = {}
                )
            }
        }

        composeRule.onNodeWithTag("live_voice_orb").assertIsDisplayed()
        composeRule.onNodeWithTag("live_captions_box").assertIsDisplayed()
        composeRule.onNodeWithTag("live_mute_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("end_live_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("live_voice_picker_button")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("It's sunny and 27 degrees.").assertIsDisplayed()
    }

    @Test
    fun chatTimeGroupHeader_formatsTodayAndYesterdayCleanly() {
        val now = System.currentTimeMillis()
        val yesterday = now - 24 * 60 * 60_000L
        assertTrue(formatChatGroupHeader(now, now).startsWith("Today ·"))
        assertTrue(formatChatGroupHeader(yesterday, now).startsWith("Yesterday ·"))
        assertEquals(ObsidianBg, Color(0xFF070B14))
    }

    private fun contrastRatio(foreground: Color, background: Color): Double {
        val l1 = maxOf(foreground.luminance(), background.luminance()).toDouble()
        val l2 = minOf(foreground.luminance(), background.luminance()).toDouble()
        return (l1 + 0.05) / (l2 + 0.05)
    }
}
