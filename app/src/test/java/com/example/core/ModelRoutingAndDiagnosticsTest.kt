package com.example.core

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.example.core.errors.FriendlyErrorClassifier
import com.example.core.errors.FriendlyErrorKind
import com.example.core.intent.AssistantAction
import com.example.core.intent.LocalIntentRouter
import com.example.core.intent.LocalReplyStyle
import com.example.core.voice.GeminiLiveVoiceManager
import com.example.core.voice.VoiceUiState
import com.example.data.local.AssistantLanguage
import com.example.data.local.UserPrivacyPreferences
import com.example.data.remote.ChatStreamEvent
import com.example.data.remote.ChatbotRole
import com.example.data.remote.DiagnosticRequestLog
import com.example.data.remote.GeminiAssistantRepository
import com.example.data.remote.MayaDiagnosticsStore
import com.example.data.remote.MayaModelConfig
import com.example.data.remote.ModelHealthTestResult
import com.example.ui.assistant.AssistantScreen
import com.example.ui.diagnostics.DiagnosticsScreen
import com.example.ui.roadmap.RoadmapPrivacyScreen
import com.example.ui.state.AssistantProcessingState
import com.example.ui.theme.AetherTheme
import com.google.firebase.ai.type.ThinkingLevel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.UnknownHostException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ModelRoutingAndDiagnosticsTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val router = LocalIntentRouter()

    @Test
    fun benchmarkAndVerifyAllSevenRequiredUserPrompts() = runBlocking {
        // 1. "hi" — instant local, 0 model calls
        val t1 = System.nanoTime()
        val hiMatch = router.route("hi", AssistantLanguage.BILINGUAL)
        val hiMs = (System.nanoTime() - t1) / 1_000_000.0
        assertNotNull("Expected 'hi' to be handled locally", hiMatch)
        assertEquals(AssistantAction.None, hiMatch!!.action)
        assertTrue(hiMatch.reply.contains("Maya", ignoreCase = true))

        // 2. "hello" — instant local, 0 model calls
        val t2 = System.nanoTime()
        val helloMatch = router.route("hello", AssistantLanguage.BILINGUAL)
        val helloMs = (System.nanoTime() - t2) / 1_000_000.0
        assertNotNull("Expected 'hello' to be handled locally", helloMatch)
        assertEquals(AssistantAction.None, helloMatch!!.action)

        // 3. "whats the time" (no apostrophe!) — instant local clock
        val t3 = System.nanoTime()
        val timeMatch = router.route("whats the time", AssistantLanguage.BILINGUAL)
        val timeMs = (System.nanoTime() - t3) / 1_000_000.0
        assertNotNull("Expected 'whats the time' to be handled locally", timeMatch)
        assertEquals(AssistantAction.GetCurrentDateTime, timeMatch!!.action)

        // 4. "what's today's date" — instant local clock
        val t4 = System.nanoTime()
        val dateMatch = router.route("what's today's date", AssistantLanguage.BILINGUAL)
        val dateMs = (System.nanoTime() - t4) / 1_000_000.0
        assertNotNull("Expected \"what's today's date\" to be handled locally", dateMatch)
        assertEquals(AssistantAction.GetCurrentDateTime, dateMatch!!.action)

        // 5. "battery kitni hai" — instant local battery check in Hinglish
        val t5 = System.nanoTime()
        val battMatch = router.route("battery kitni hai", AssistantLanguage.BILINGUAL)
        val battMs = (System.nanoTime() - t5) / 1_000_000.0
        assertNotNull("Expected 'battery kitni hai' to be handled locally", battMatch)
        assertEquals(AssistantAction.ReadBatteryLevel, battMatch!!.action)
        assertEquals(LocalReplyStyle.HINGLISH, LocalIntentRouter.detectReplyStyle("battery kitni hai", AssistantLanguage.BILINGUAL))

        // 6. "explain photosynthesis" — passes through to fast streaming text model (gemini-3.5-flash-lite)
        assertNull(router.route("explain photosynthesis", AssistantLanguage.BILINGUAL))
        assertFalse(LocalIntentRouter.looksLikeDeviceActionIntent("explain photosynthesis"))

        val diagnostics = MayaDiagnosticsStore()
        val attemptedModels = mutableListOf<String>()
        var capturedSysPrompt = ""
        var capturedHistorySize = -1
        val repo = GeminiAssistantRepository(
            attemptTimeoutMs = 10_000L,
            streamAttemptOverride = { modelId, sysPrompt, userPrompt, history ->
                attemptedModels.add(modelId)
                capturedSysPrompt = sysPrompt
                capturedHistorySize = history.size
                listOf("Photosynthesis is ", "how plants convert sunlight, water, and CO2 into glucose and oxygen.")
            }
        )

        val twentyMemories = (1..20).map { "Memory #$it" }
        val twentyMessages = (1..20).map { "user" to "Past message #$it" }
        val t6 = System.nanoTime()
        val photoEvents = repo.streamTextChatWithFallback(
            userPrompt = "explain photosynthesis",
            historyPairs = twentyMessages,
            role = ChatbotRole.CONCIERGE,
            memoryContext = twentyMemories,
            workspaceContext = "",
            language = AssistantLanguage.BILINGUAL,
            orderedModels = diagnostics.selectOrderedTextModels(smartMode = false).models,
            smartMode = false,
            diagnosticsStore = diagnostics
        ).toList()
        val photoMs = (System.nanoTime() - t6) / 1_000_000.0

        assertEquals(listOf(MayaModelConfig.TEXT_PRIMARY_MODEL), attemptedModels)
        assertEquals(MayaModelConfig.MAX_HISTORY_MESSAGES_IN_PROMPT, capturedHistorySize)
        assertTrue(capturedSysPrompt.contains("Memory #5"))
        assertFalse("Prompt must cap memories to 5", capturedSysPrompt.contains("Memory #6"))
        val photoComplete = photoEvents.filterIsInstance<ChatStreamEvent.Complete>().single()
        assertEquals(MayaModelConfig.TEXT_PRIMARY_MODEL, photoComplete.modelUsed)
        assertTrue(photoComplete.finalText.contains("sunlight"))

        // 7. Long question — routes to fast streaming primary (or Smart mode when requested)
        val longQuestion = "I am preparing for a software engineering interview next week and want to understand " +
            "how B-trees compare to LSM-trees in modern databases, specifically regarding write amplification, " +
            "read latency, compaction overhead, and when an application should prefer one storage engine over the other."
        assertNull(router.route(longQuestion, AssistantLanguage.BILINGUAL))
        assertFalse(LocalIntentRouter.looksLikeDeviceActionIntent(longQuestion))

        val t7 = System.nanoTime()
        val longEvents = repo.streamTextChatWithFallback(
            userPrompt = longQuestion,
            historyPairs = emptyList(),
            role = ChatbotRole.CONCIERGE,
            memoryContext = emptyList(),
            workspaceContext = "",
            language = AssistantLanguage.BILINGUAL,
            orderedModels = diagnostics.selectOrderedTextModels(smartMode = false).models,
            smartMode = false,
            diagnosticsStore = diagnostics
        ).toList()
        val longMs = (System.nanoTime() - t7) / 1_000_000.0
        val longComplete = longEvents.filterIsInstance<ChatStreamEvent.Complete>().single()
        assertEquals(MayaModelConfig.TEXT_PRIMARY_MODEL, longComplete.modelUsed)

        println(
            "MAYA_ROUTING_TIMINGS | hi=%.2fms | hello=%.2fms | whats_the_time=%.2fms | todays_date=%.2fms | battery_kitni_hai=%.2fms | explain_photosynthesis_pipeline=%.2fms | long_question_pipeline=%.2fms"
                .format(hiMs, helloMs, timeMs, dateMs, battMs, photoMs, longMs)
        )
    }

    @Test
    fun localFirstHandlesMultilingualGreetingsCapabilitiesAndAllDeviceCommands() {
        // Multilingual greetings
        val namaste = router.route("namaste", AssistantLanguage.BILINGUAL)
        assertNotNull(namaste)
        assertTrue(namaste!!.reply.contains("Namaste", ignoreCase = true))

        val hindiNamaste = router.route("नमस्ते", AssistantLanguage.BILINGUAL)
        assertNotNull(hindiNamaste)
        assertTrue(hindiNamaste!!.reply.contains("नमस्ते"))

        val kaiseHo = router.route("kaise ho", AssistantLanguage.BILINGUAL)
        assertNotNull(kaiseHo)
        assertTrue(kaiseHo!!.reply.contains("theek", ignoreCase = true))

        val howAreYou = router.route("how are you?", AssistantLanguage.BILINGUAL)
        assertNotNull(howAreYou)
        assertTrue(howAreYou!!.reply.contains("great", ignoreCase = true))

        // "what can you do" in EN / Hinglish / Hindi
        assertNotNull(router.route("what can you do", AssistantLanguage.BILINGUAL))
        val hinglishHelp = router.route("tum kya kar sakti ho", AssistantLanguage.BILINGUAL)
        assertNotNull(hinglishHelp)
        assertTrue(hinglishHelp!!.reply.contains("battery", ignoreCase = true))
        val hindiHelp = router.route("तुम क्या कर सकती हो", AssistantLanguage.BILINGUAL)
        assertNotNull(hindiHelp)
        assertTrue(hindiHelp!!.reply.contains("बैटरी"))

        // Core local device commands
        assertTrue(router.route("volume up")?.action is AssistantAction.AdjustVolume)
        assertTrue(router.route("turn on flashlight")?.action is AssistantAction.ToggleFlashlight)
        assertTrue(router.route("open whatsapp")?.action is AssistantAction.OpenApp)
        assertTrue(router.route("open wifi settings")?.action is AssistantAction.OpenSettingsShortcut)
        assertTrue(router.route("set alarm for 7 am")?.action is AssistantAction.SetAlarm)
        assertTrue(router.route("set timer for 5 minutes")?.action is AssistantAction.SetTimer)
        assertTrue(router.route("show my reminders")?.action is AssistantAction.ListReminders)
    }

    @Test
    fun fallbackChainHandles429TimeoutAndCompactsPromptForBackup2WithinMaxTwoRetries() = runBlocking {
        val diagnostics = MayaDiagnosticsStore()
        val attempts = mutableListOf<String>()
        var backup2PromptLength = 0

        val repo = GeminiAssistantRepository(
            attemptTimeoutMs = 150L, // Fast deterministic timeout in unit test
            streamAttemptOverride = { modelId, sysPrompt, userPrompt, history ->
                attempts.add(modelId)
                when (modelId) {
                    MayaModelConfig.TEXT_PRIMARY_MODEL ->
                        throw RuntimeException("HTTP 429 RESOURCE_EXHAUSTED quota exceeded")
                    MayaModelConfig.TEXT_FALLBACK_1_MODEL -> {
                        delay(500L) // Exceeds 150ms attempt timeout
                        listOf("too late")
                    }
                    MayaModelConfig.TEXT_FALLBACK_2_MODEL -> {
                        backup2PromptLength = sysPrompt.length + userPrompt.length + history.sumOf { it.second.length }
                        listOf("Backup 2 ", "replied cleanly.")
                    }
                    else -> error("Unexpected model $modelId")
                }
            }
        )

        val giantPrompt = "Explain quantum field theory in depth. ".repeat(1_500) // ~58,500 chars
        val giantHistory = (1..10).map { "user" to "Long history turn ".repeat(100) }

        val events = repo.streamTextChatWithFallback(
            userPrompt = giantPrompt,
            historyPairs = giantHistory,
            role = ChatbotRole.CONCIERGE,
            memoryContext = listOf("User loves physics"),
            workspaceContext = "",
            language = AssistantLanguage.ENGLISH,
            orderedModels = MayaModelConfig.DEFAULT_TEXT_CHAIN,
            smartMode = false,
            diagnosticsStore = diagnostics
        ).toList()

        // Primary + 2 silent fallbacks = 3 attempts total
        assertEquals(
            listOf(
                MayaModelConfig.TEXT_PRIMARY_MODEL,
                MayaModelConfig.TEXT_FALLBACK_1_MODEL,
                MayaModelConfig.TEXT_FALLBACK_2_MODEL
            ),
            attempts
        )
        // Backup 2 prompt strictly compacted <= ~12K tokens (~36,000 chars)
        assertTrue(
            "Expected Backup 2 prompt <= 36000 chars, got $backup2PromptLength",
            backup2PromptLength <= MayaModelConfig.MAX_COMPACT_FALLBACK_PROMPT_CHARS
        )
        // Switching events emitted so typing dots stay alive
        assertEquals(2, events.filterIsInstance<ChatStreamEvent.SwitchingModel>().size)
        val complete = events.filterIsInstance<ChatStreamEvent.Complete>().single()
        assertEquals(MayaModelConfig.TEXT_FALLBACK_2_MODEL, complete.modelUsed)
        assertTrue(
            complete.switchedNotice.orEmpty().contains("Daily limit reached for the main model", ignoreCase = true)
        )
        // All 3 attempts logged in Diagnostics
        assertEquals(3, diagnostics.logs.value.size)
        assertTrue(diagnostics.logs.value[0].success)
        assertEquals("TIMEOUT", diagnostics.logs.value[1].errorCode)
        assertEquals("429", diagnostics.logs.value[2].errorCode)
    }

    @Test
    fun smartModeDailyLimitUsageGuardAndRollingTwentyLogsWork() {
        var currentDay = "2026-11-28"
        var persistedJson = ""
        val store = MayaDiagnosticsStore(
            dateProvider = { currentDay },
            onPersistDailyUsage = { persistedJson = it }
        )

        // Smart Mode phrase detection & thinking level safety (NEVER MINIMAL on gemini-3.8-flash!)
        assertTrue(LocalIntentRouter.detectSmartModePhrase("think carefully about this puzzle"))
        assertTrue(LocalIntentRouter.detectSmartModePhrase("deep answer: compare Rust and Go"))
        assertEquals(ThinkingLevel.LOW, MayaModelConfig.fastestThinkingLevelFor(MayaModelConfig.TEXT_SMART_MODEL))
        assertEquals(ThinkingLevel.MINIMAL, MayaModelConfig.fastestThinkingLevelFor(MayaModelConfig.TEXT_PRIMARY_MODEL))
        assertEquals(ThinkingLevel.MINIMAL, MayaModelConfig.fastestThinkingLevelFor(MayaModelConfig.TEXT_FALLBACK_1_MODEL))
        assertEquals(ThinkingLevel.MINIMAL, MayaModelConfig.fastestThinkingLevelFor(MayaModelConfig.TEXT_FALLBACK_2_MODEL))

        // Record 15 Smart Mode requests -> triggers 15/20 warning
        repeat(15) {
            store.recordRequest("Smart", MayaModelConfig.TEXT_SMART_MODEL, 600L, true, promptPreview = "q$it")
        }
        assertEquals(15, store.smartModeUsedToday())
        assertTrue(store.isSmartModeWarning())
        assertFalse(store.isSmartModeLimitReached())
        val smartAllowed = store.selectOrderedTextModels(smartMode = true)
        assertEquals(MayaModelConfig.TEXT_SMART_MODEL, smartAllowed.models.first())
        assertFalse(smartAllowed.smartModeBlockedByLimit)

        // Record 5 more -> reaches 20/20 limit -> automatically falls back to fast text chain
        repeat(5) {
            store.recordRequest("Smart", MayaModelConfig.TEXT_SMART_MODEL, 600L, true, promptPreview = "q${15 + it}")
        }
        assertEquals(20, store.smartModeUsedToday())
        assertTrue(store.isSmartModeLimitReached())
        val smartBlocked = store.selectOrderedTextModels(smartMode = true)
        assertTrue(smartBlocked.smartModeBlockedByLimit)
        assertEquals(MayaModelConfig.TEXT_PRIMARY_MODEL, smartBlocked.models.first())

        // Usage Guard: when primary model has <10% quota left (451/500 used), auto-prefer Backup 1
        val quotaPrimary = MayaModelConfig.dailyQuotaFor(MayaModelConfig.TEXT_PRIMARY_MODEL)
        val triggerCount = (quotaPrimary * 0.91).toInt() + 1
        repeat(triggerCount) {
            store.recordRequest("Text", MayaModelConfig.TEXT_PRIMARY_MODEL, 250L, true, promptPreview = "p$it")
        }
        assertTrue(store.isLowQuota(MayaModelConfig.TEXT_PRIMARY_MODEL))
        val guarded = store.selectOrderedTextModels(smartMode = false)
        assertTrue(guarded.switchedDueToLowQuota)
        assertEquals(MayaModelConfig.TEXT_FALLBACK_1_MODEL, guarded.models.first())

        // Rolling 20-request cap enforced
        assertEquals(MayaDiagnosticsStore.MAX_LOGS, store.logs.value.size)

        // Persisted usage hydrates cleanly for same day
        val restoredStore = MayaDiagnosticsStore(dateProvider = { currentDay })
        restoredStore.loadPersistedUsage(persistedJson)
        assertEquals(20, restoredStore.smartModeUsedToday())

        // Next calendar day auto-resets daily counters
        currentDay = "2026-11-29"
        assertEquals(0, store.smartModeUsedToday())
        assertFalse(store.isLowQuota(MayaModelConfig.TEXT_PRIMARY_MODEL))
    }

    @Test
    fun friendlyErrorsNeverSaySomethingWentWrongAndTestModelsReportsResults() = runBlocking {
        val noNet = FriendlyErrorClassifier.classify(UnknownHostException("offline"), isOnline = false)
        assertEquals(FriendlyErrorKind.NO_INTERNET, noNet.kind)
        assertEquals("No internet", noNet.title)

        val quota = FriendlyErrorClassifier.classify(RuntimeException("HTTP 429 RESOURCE_EXHAUSTED"))
        assertEquals(FriendlyErrorKind.DAILY_LIMIT_REACHED, quota.kind)
        assertTrue(quota.title.contains("Daily limit", ignoreCase = true))

        val notFound = FriendlyErrorClassifier.classify(RuntimeException("404 model not found"))
        assertEquals(FriendlyErrorKind.MODEL_NOT_AVAILABLE, notFound.kind)
        assertEquals("Model not available", notFound.title)

        val perm = FriendlyErrorClassifier.classify(SecurityException("permission denied"))
        assertEquals(FriendlyErrorKind.PERMISSION_DENIED, perm.kind)
        assertEquals("Permission missing", perm.title)

        val generic = FriendlyErrorClassifier.classify(RuntimeException("unexpected socket EOF"))
        assertFalse(generic.title.contains("Something went wrong", ignoreCase = true))
        assertFalse(generic.message.contains("Something went wrong", ignoreCase = true))

        // Live Think Harder system prompt & model config verification
        val thinkPrompt = GeminiLiveVoiceManager.buildLiveSystemInstruction(
            language = AssistantLanguage.ENGLISH,
            role = ChatbotRole.CONCIERGE,
            contactNames = emptyList(),
            installedApps = emptyList(),
            memoryContext = emptyList(),
            workspaceContext = "",
            thinkHarderOnce = true
        )
        assertTrue(thinkPrompt.contains("THINK HARDER MODE (THIS SESSION ONLY)"))
        assertEquals(MayaModelConfig.LIVE_PRIMARY_MODEL, GeminiLiveVoiceManager.MODEL_LIVE_PRIMARY)
        assertEquals(MayaModelConfig.LIVE_FALLBACK_MODEL, GeminiLiveVoiceManager.MODEL_LIVE_FALLBACK)

        // Diagnostics "Test models" health check
        val diagnostics = MayaDiagnosticsStore()
        val repo = GeminiAssistantRepository(
            healthTestOverride = { modelId ->
                if (modelId == MayaModelConfig.TEXT_FALLBACK_1_MODEL) {
                    throw RuntimeException("503 Service Unavailable")
                }
                "Hi!"
            }
        )
        val results = repo.testAllConfiguredModels(diagnostics)
        assertEquals(MayaModelConfig.DIAGNOSTIC_TEXT_TEST_MODELS.size, results.size)
        assertTrue(results.first { it.modelId == MayaModelConfig.TEXT_PRIMARY_MODEL }.passed)
        val failed = results.first { it.modelId == MayaModelConfig.TEXT_FALLBACK_1_MODEL }
        assertFalse(failed.passed)
        assertEquals("503", failed.errorCode)
        assertEquals(4, diagnostics.logs.value.size)
    }

    @Test
    fun composeUiShowsSmartModeButtonLiveThinkHarderToggleAndDiagnosticsScreen() {
        var smartModeToggled = false
        composeRule.setContent {
            AetherTheme {
                AssistantScreen(
                    messages = emptyList(),
                    voiceState = VoiceUiState(),
                    processingState = AssistantProcessingState.Idle,
                    preferences = UserPrivacyPreferences(),
                    statusBanner = null,
                    smartModeEnabled = true,
                    smartModeUsedToday = 15,
                    onToggleSmartMode = { smartModeToggled = true },
                    onStartVoice = {},
                    onStopVoice = {},
                    onSendCommand = { _, _ -> },
                    onExecuteAction = {},
                    onToggleTts = {},
                    onDismissBanner = {}
                )
            }
        }
        composeRule.onNodeWithTag("smart_mode_toggle_button").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("smart_mode_active_pill").assertIsDisplayed()
        assertTrue(smartModeToggled)
    }

    @Test
    fun diagnosticsScreenRendersTestModelsUsageAndLastRequests() {
        var tested = false
        val store = MayaDiagnosticsStore()
        store.recordRequest("Local", MayaDiagnosticsStore.LOCAL_ROUTER_ID, 1L, true, promptPreview = "hi", countTowardsQuota = false)
        store.recordRequest("Text", MayaModelConfig.TEXT_PRIMARY_MODEL, 420L, false, "429", "Quota exceeded", "explain photosynthesis")

        composeRule.setContent {
            AetherTheme {
                DiagnosticsScreen(
                    logs = store.logs.value,
                    usageSnapshots = store.usageSnapshots.value,
                    testResults = listOf(
                        ModelHealthTestResult(
                            modelId = MayaModelConfig.TEXT_PRIMARY_MODEL,
                            label = MayaModelConfig.labelFor(MayaModelConfig.TEXT_PRIMARY_MODEL),
                            passed = true,
                            latencyMs = 310L
                        )
                    ),
                    isTestingModels = false,
                    onTestModels = { tested = true },
                    onClearLogs = {},
                    onNavigateBack = {}
                )
            }
        }

        composeRule.onNodeWithTag("diagnostics_test_models_button").assertIsDisplayed().performClick()
        assertTrue(tested)
        composeRule.onNodeWithTag("diagnostics_test_results_list").assertIsDisplayed()
        composeRule.onNodeWithTag("diagnostics_lazy_column")
            .performScrollToNode(hasTestTag("diagnostics_usage_list"))
        composeRule.onNodeWithTag("diagnostics_usage_list").assertIsDisplayed()
    }

    @Test
    fun settingsScreenExposesThinkHarderToggleAndDiagnosticsRow() {
        var thinkHarderValue: Boolean? = null
        var openedDiagnostics = false

        composeRule.setContent {
            AetherTheme {
                RoadmapPrivacyScreen(
                    userEmail = "maya@example.com",
                    preferences = UserPrivacyPreferences(liveThinkHarderOnce = false),
                    onToggleLocalPrivacy = {},
                    onToggleOfflineMode = {},
                    onToggleTts = {},
                    onUpdateSyncPassphrase = {},
                    onFlushOfflineQueue = {},
                    onSignOut = {},
                    onToggleLiveThinkHarderOnce = { thinkHarderValue = it },
                    onOpenDiagnostics = { openedDiagnostics = true }
                )
            }
        }

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_live_think_harder_toggle"))
        composeRule.onNodeWithTag("settings_live_think_harder_toggle")
            .assertIsDisplayed()
            .performClick()
        assertEquals(true, thinkHarderValue)

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_open_diagnostics_row"))
        composeRule.onNodeWithTag("settings_open_diagnostics_row")
            .assertIsDisplayed()
            .performClick()
        assertTrue(openedDiagnostics)
    }
}
