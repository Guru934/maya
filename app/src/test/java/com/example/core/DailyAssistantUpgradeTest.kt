package com.example.core

import android.content.Context
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.errors.FriendlyErrorAction
import com.example.core.errors.FriendlyErrorClassifier
import com.example.core.errors.FriendlyErrorKind
import com.example.core.intent.AssistantAction
import com.example.core.intent.DeviceContact
import com.example.core.intent.MayaReminder
import com.example.core.reminders.DailyBriefingScheduler
import com.example.core.reminders.QuietHoursHelper
import com.example.core.voice.MayaLiveVoice
import com.example.core.voice.VoiceUiState
import com.example.data.local.AetherDatabase
import com.example.data.local.AssistantLanguage
import com.example.data.local.ChatSessionEntity
import com.example.data.local.LocalMessageEntity
import com.example.data.local.ScheduledReminderEntity
import com.example.data.local.UserPrivacyPreferences
import com.example.data.remote.WorkspaceCalendarEvent
import com.example.ui.assistant.AssistantScreen
import com.example.ui.assistant.ChatHistoryDrawerContent
import com.example.ui.assistant.HomeTodayCard
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.roadmap.RoadmapPrivacyScreen
import com.example.ui.state.AssistantProcessingState
import com.example.ui.state.ChatSessionSummary
import com.example.ui.state.ContactNotFoundPrompt
import com.example.ui.state.ContactPickerPrompt
import com.example.ui.state.ReminderFollowUpPrompt
import com.example.ui.theme.AetherTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Calendar

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w411dp-h891dp")
class DailyAssistantUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var db: AetherDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AetherDatabase::class.java)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun messageConfirmationPrompts_readDraftTextBackForSmsAndWhatsApp() {
        val sms = AssistantAction.SendSms(
            target = "Rohit Sharma",
            message = "I will reach in 15 minutes",
            resolvedPhone = "+919876543210"
        )
        val wa = AssistantAction.WhatsAppMessage(
            target = "Mom",
            message = "Reached safely",
            resolvedPhone = "+919811112222"
        )

        val smsPromptEn = sms.confirmationPrompt(preferHindi = false)
        val waPromptEn = wa.confirmationPrompt(preferHindi = false)
        val waPromptHi = wa.confirmationPrompt(preferHindi = true)

        assertTrue(smsPromptEn.contains("Rohit Sharma"))
        assertTrue(smsPromptEn.contains("I will reach in 15 minutes"))
        assertTrue(waPromptEn.contains("Mom"))
        assertTrue(waPromptEn.contains("Reached safely"))
        assertTrue(waPromptHi.contains("Reached safely"))
    }

    @Test
    fun quietHoursHelper_handlesOvernightSameDayAndDisabledWindows() {
        // Overnight 22:00 to 07:00
        assertTrue(QuietHoursHelper.isQuietTimeNow(enabled = true, startHour = 22, endHour = 7, currentHour = 22))
        assertTrue(QuietHoursHelper.isQuietTimeNow(enabled = true, startHour = 22, endHour = 7, currentHour = 2))
        assertFalse(QuietHoursHelper.isQuietTimeNow(enabled = true, startHour = 22, endHour = 7, currentHour = 7))
        assertFalse(QuietHoursHelper.isQuietTimeNow(enabled = true, startHour = 22, endHour = 7, currentHour = 14))

        // Same-day 13:00 to 15:00
        assertTrue(QuietHoursHelper.isQuietTimeNow(enabled = true, startHour = 13, endHour = 15, currentHour = 13))
        assertTrue(QuietHoursHelper.isQuietTimeNow(enabled = true, startHour = 13, endHour = 15, currentHour = 14))
        assertFalse(QuietHoursHelper.isQuietTimeNow(enabled = true, startHour = 13, endHour = 15, currentHour = 15))

        // Disabled
        assertFalse(QuietHoursHelper.isQuietTimeNow(enabled = false, startHour = 22, endHour = 7, currentHour = 23))

        assertEquals("10:00 PM", QuietHoursHelper.formatHour(22))
        assertEquals("7:00 AM", QuietHoursHelper.formatHour(7))
        assertEquals("12:00 AM", QuietHoursHelper.formatHour(0))
        assertEquals("12:00 PM", QuietHoursHelper.formatHour(12))
    }

    @Test
    fun friendlyErrorClassifier_mapsAllCommonFailuresCleanly() {
        val offline = FriendlyErrorClassifier.classify(UnknownHostException("no host"), isOnline = false, retryPrompt = "hi")
        assertEquals(FriendlyErrorKind.NO_INTERNET, offline.kind)
        assertEquals(FriendlyErrorAction.RETRY, offline.action)

        val slow = FriendlyErrorClassifier.classify(SocketTimeoutException("timed out"), isOnline = true)
        assertEquals(FriendlyErrorKind.SLOW_NETWORK, slow.kind)

        val quota = FriendlyErrorClassifier.classify(RuntimeException("HTTP 429 RESOURCE_EXHAUSTED"), isOnline = true)
        assertEquals(FriendlyErrorKind.DAILY_LIMIT_REACHED, quota.kind)

        val busy = FriendlyErrorClassifier.classify(RuntimeException("HTTP 503 Service Unavailable"), isOnline = true)
        assertEquals(FriendlyErrorKind.MODEL_BUSY, busy.kind)

        val denied = FriendlyErrorClassifier.classify(SecurityException("Permission denied"), isOnline = true)
        assertEquals(FriendlyErrorKind.PERMISSION_DENIED, denied.kind)
        assertEquals(FriendlyErrorAction.OPEN_PERMISSIONS, denied.action)
        assertEquals("Fix", denied.actionLabel)

        assertTrue(FriendlyErrorClassifier.isRetryableLiveDrop(IOException("socket closed")))
        assertFalse(FriendlyErrorClassifier.isRetryableLiveDrop(IllegalArgumentException("bad arg")))
    }

    @Test
    fun dailyBriefingScheduler_computesNextTriggerTodayOrTomorrow() {
        val scheduler = DailyBriefingScheduler(context)
        val morningNow = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 26, 6, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val todayTrigger = scheduler.computeNextTriggerMillis(hour = 8, minute = 0, nowMillis = morningNow)
        val todayCal = Calendar.getInstance().apply { timeInMillis = todayTrigger }
        assertEquals(26, todayCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, todayCal.get(Calendar.HOUR_OF_DAY))

        val eveningNow = Calendar.getInstance().apply {
            set(2026, Calendar.NOVEMBER, 26, 20, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val tomorrowTrigger = scheduler.computeNextTriggerMillis(hour = 8, minute = 0, nowMillis = eveningNow)
        val tomorrowCal = Calendar.getInstance().apply { timeInMillis = tomorrowTrigger }
        assertEquals(27, tomorrowCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, tomorrowCal.get(Calendar.HOUR_OF_DAY))
    }

    @Test
    fun roomDao_chatSessionsAndReminderSnoozeCount_workEndToEnd() = runBlocking {
        val dao = db.aetherDao()
        val uid = "user_1"
        dao.upsertChatSession(
            ChatSessionEntity(
                id = "s1",
                userId = uid,
                title = "Cricket score",
                isPinned = false,
                createdAtMillis = 100L,
                updatedAtMillis = 100L
            )
        )
        dao.upsertChatSession(
            ChatSessionEntity(
                id = "s2",
                userId = uid,
                title = "Trip plan",
                isPinned = true,
                createdAtMillis = 50L,
                updatedAtMillis = 50L
            )
        )
        dao.upsertMessage(
            LocalMessageEntity(
                id = "m1",
                userId = uid,
                sessionId = "s1",
                role = "user",
                encryptedContent = "enc",
                iv = "iv1",
                routingLayer = "LOCAL",
                actionType = "NONE",
                sourceDevice = "Phone",
                createdAtMillis = 100L,
                syncedToCloud = false
            )
        )

        val sessions = dao.observeChatSessions(uid).first()
        // Pinned session must come first even with older timestamp
        assertEquals(listOf("s2", "s1"), sessions.map { it.id })

        dao.renameChatSession("s1", uid, "IPL Match", 200L)
        assertEquals("IPL Match", dao.getChatSessionById("s1", uid)?.title)

        assertEquals(1, dao.observeMessagesForSession(uid, "s1").first().size)
        assertEquals(0, dao.observeMessagesForSession(uid, "s2").first().size)

        // Reminder snooze count tracking
        dao.upsertScheduledReminder(
            ScheduledReminderEntity(
                id = "rem1",
                userId = uid,
                title = "Take medicine",
                timeLabel = "9:00 PM",
                triggerAtMillis = 1000L,
                repeatRule = "Once",
                isDone = false,
                snoozeCount = 0,
                createdAtMillis = 100L
            )
        )
        dao.recordReminderSnooze("rem1", 2000L, "9:10 PM")
        dao.recordReminderSnooze("rem1", 3000L, "9:20 PM")
        dao.recordReminderSnooze("rem1", 4000L, "9:30 PM")
        assertEquals(3, dao.getScheduledReminderById("rem1")?.snoozeCount)

        dao.rescheduleReminderResetSnooze("rem1", 8000L, "12:30 PM")
        assertEquals(0, dao.getScheduledReminderById("rem1")?.snoozeCount)

        dao.deleteAllChatSessions(uid)
        assertTrue(dao.observeChatSessions(uid).first().isEmpty())
    }

    @Test
    fun onboardingScreen_walksThrough3StepsAndSavesNameAndLanguage() {
        var savedName = ""
        var savedLang: AssistantLanguage? = null
        var ranSample = false

        composeRule.setContent {
            AetherTheme {
                OnboardingScreen(
                    initialName = "",
                    initialLanguage = AssistantLanguage.BILINGUAL,
                    onComplete = { name, lang, sample ->
                        savedName = name
                        savedLang = lang
                        ranSample = sample
                    }
                )
            }
        }

        composeRule.onNodeWithTag("onboarding_name_input").performTextInput("Guru")
        composeRule.onNodeWithTag("onboarding_lang_hi").performClick()
        composeRule.onNodeWithTag("onboarding_next_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_step_2").assertExists()
        composeRule.onNodeWithTag("onboarding_permissions_later_button").performClick()
        composeRule.waitForIdle()

        composeRule.onNodeWithTag("onboarding_step_3").assertExists()
        composeRule.onNodeWithTag("onboarding_try_sample_button").performClick()
        composeRule.waitForIdle()

        assertEquals("Guru", savedName)
        assertEquals(AssistantLanguage.HINDI, savedLang)
        assertTrue(ranSample)
    }

    @Test
    fun homeTodayCard_displaysReminderAndCalendarAndInvokesTapCallbacks() {
        var clockTapped = false
        var reminderTapped = false
        var calendarTapped = false

        composeRule.setContent {
            AetherTheme {
                HomeTodayCard(
                    nextReminder = MayaReminder(
                        id = "r1",
                        title = "Call doctor",
                        timeLabel = "5:00 PM",
                        repeatRule = "Once",
                        isDone = false
                    ),
                    nextCalendarEvent = WorkspaceCalendarEvent(
                        id = "e1",
                        summary = "Design Review",
                        startTime = "3:30 PM",
                        location = ""
                    ),
                    onTapTimeOrDate = { clockTapped = true },
                    onTapBattery = {},
                    onTapReminder = { reminderTapped = true },
                    onTapCalendar = { calendarTapped = true }
                )
            }
        }

        composeRule.onNodeWithTag("home_today_card").assertExists()
        composeRule.onNodeWithText("Call doctor · 5:00 PM").assertExists()
        composeRule.onNodeWithText("Design Review · 3:30 PM").assertExists()
        composeRule.onNodeWithTag("today_card_clock").performClick()
        composeRule.onNodeWithTag("today_card_reminder").performClick()
        composeRule.onNodeWithTag("today_card_calendar").performClick()
        composeRule.waitForIdle()

        assertTrue(clockTapped)
        assertTrue(reminderTapped)
        assertTrue(calendarTapped)
    }

    @Test
    fun chatHistoryDrawer_supportsNewChatSelectSearchAndClearAll() {
        var newChatClicked = false
        var selectedId = ""
        var clearAllConfirmed = false
        var searchInput = ""

        composeRule.setContent {
            AetherTheme {
                ChatHistoryDrawerContent(
                    sessions = listOf(
                        ChatSessionSummary(id = "s1", title = "Morning Briefing", isPinned = true),
                        ChatSessionSummary(id = "s2", title = "Grocery List", isPinned = false)
                    ),
                    activeSessionId = "s1",
                    searchQuery = "",
                    onSearchQueryChange = { searchInput = it },
                    onNewChat = { newChatClicked = true },
                    onSelectSession = { selectedId = it },
                    onRenameSession = { _, _ -> },
                    onTogglePinSession = {},
                    onDeleteSession = {},
                    onClearAllChats = { clearAllConfirmed = true }
                )
            }
        }

        composeRule.onNodeWithTag("drawer_new_chat_button").performClick()
        composeRule.onNodeWithTag("chat_session_row_s2").performClick()
        composeRule.onNodeWithTag("drawer_search_input").performTextInput("Grocery")
        composeRule.onNodeWithTag("drawer_clear_all_button").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("confirm_clear_all_chats_button").performClick()
        composeRule.waitForIdle()

        assertTrue(newChatClicked)
        assertEquals("s2", selectedId)
        assertEquals("Grocery", searchInput)
        assertTrue(clearAllConfirmed)
    }

    @Test
    fun assistantScreen_rendersFriendlyErrorRetryAndContactPicker() {
        var pickedContact: DeviceContact? = null
        var retried = false

        composeRule.setContent {
            AetherTheme {
                AssistantScreen(
                    messages = emptyList(),
                    voiceState = VoiceUiState(),
                    processingState = AssistantProcessingState.Error(
                        message = "Network is slow",
                        friendlyError = FriendlyErrorClassifier.classify(SocketTimeoutException("timeout"))
                    ),
                    preferences = UserPrivacyPreferences(),
                    statusBanner = null,
                    contactPickerPrompt = ContactPickerPrompt(
                        action = AssistantAction.CallContact("Rohit"),
                        query = "Rohit",
                        matches = listOf(
                            DeviceContact("Rohit Sharma", "+919800000001"),
                            DeviceContact("Rohit Bhaiya", "+919800000002")
                        )
                    ),
                    onPickDisambiguatedContact = { pickedContact = it },
                    onRetryFailedCommand = { retried = true },
                    onStartVoice = {},
                    onStopVoice = {},
                    onSendCommand = { _, _ -> },
                    onExecuteAction = {},
                    onToggleTts = {},
                    onDismissBanner = {}
                )
            }
        }

        composeRule.onNodeWithTag("friendly_error_retry_button").performClick()
        composeRule.onNodeWithTag("contact_pick_1").performClick()
        composeRule.waitForIdle()

        assertTrue(retried)
        assertEquals("Rohit Bhaiya", pickedContact?.name)
    }

    @Test
    fun assistantScreen_rendersContactNotFoundAndSnoozeFollowUp() {
        var enteredPhone = ""
        var rescheduledId = ""

        composeRule.setContent {
            AetherTheme {
                AssistantScreen(
                    messages = emptyList(),
                    voiceState = VoiceUiState(),
                    processingState = AssistantProcessingState.Idle,
                    preferences = UserPrivacyPreferences(),
                    statusBanner = null,
                    contactNotFoundPrompt = ContactNotFoundPrompt(
                        action = AssistantAction.CallContact("UnknownPerson"),
                        query = "UnknownPerson"
                    ),
                    reminderFollowUpPrompt = ReminderFollowUpPrompt(
                        reminderId = "rem_99",
                        title = "Pay bill",
                        snoozeCount = 3
                    ),
                    onEnterContactPhoneNumber = { enteredPhone = it },
                    onRescheduleFollowUpReminder = { rescheduledId = it },
                    onStartVoice = {},
                    onStopVoice = {},
                    onSendCommand = { _, _ -> },
                    onExecuteAction = {},
                    onToggleTts = {},
                    onDismissBanner = {}
                )
            }
        }

        composeRule.onNodeWithTag("contact_not_found_number_input").performTextInput("9876543210")
        composeRule.onNodeWithTag("contact_not_found_submit_number").performClick()
        composeRule.onNodeWithTag("followup_reschedule_button").performClick()
        composeRule.waitForIdle()

        assertEquals("9876543210", enteredPhone)
        assertEquals("rem_99", rescheduledId)
    }

    @Test
    fun settingsScreen_hidesBiometricWhenNoHardwareAndExposesVoicePreviewMemoryAndAssistant() {
        var previewedVoice: MayaLiveVoice? = null
        var memoryOpened = false
        var assistantSettingsOpened = false

        composeRule.setContent {
            AetherTheme {
                RoadmapPrivacyScreen(
                    userEmail = "guru@example.com",
                    isPreviewMode = false,
                    preferences = UserPrivacyPreferences(),
                    showBiometricOption = false,
                    onPreviewVoice = { previewedVoice = it },
                    onOpenMemory = { memoryOpened = true },
                    onOpenDefaultAssistantSettings = { assistantSettingsOpened = true },
                    onToggleLocalPrivacy = {},
                    onToggleOfflineMode = {},
                    onToggleTts = {},
                    onUpdateSyncPassphrase = {},
                    onFlushOfflineQueue = {},
                    onSignOut = {}
                )
            }
        }

        composeRule.onNodeWithTag("preview_voice_${MayaLiveVoice.KORE.id}").performClick()
        composeRule.onNodeWithTag("speech_rate_slider").assertExists()

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_open_memory"))
        composeRule.onNodeWithTag("settings_open_memory").performClick()

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_default_assistant"))
        composeRule.onNodeWithTag("settings_default_assistant").performClick()

        composeRule.onNodeWithTag("settings_lazy_column")
            .performScrollToNode(hasTestTag("settings_open_vault"))
        composeRule.onNodeWithTag("switch_biometric_lock").assertDoesNotExist()

        composeRule.waitForIdle()
        assertEquals(MayaLiveVoice.KORE, previewedVoice)
        assertTrue(memoryOpened)
        assertTrue(assistantSettingsOpened)
    }
}
