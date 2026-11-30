package com.example.core

import android.app.AlarmManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.intent.AssistantAction
import com.example.core.intent.DeviceActionExecutor
import com.example.core.intent.LocalIntentRouter
import com.example.core.reminders.ReminderScheduler
import com.example.core.tools.CalculatorUnitConverter
import com.example.core.tools.DeviceClockTool
import com.example.core.tools.NaturalDateTimeParser
import com.example.core.tools.SensitiveDataFilter
import com.example.core.voice.GeminiLiveVoiceManager
import com.example.core.voice.VoiceEngine
import com.example.data.local.AetherDatabase
import com.example.data.local.AssistantLanguage
import com.example.data.local.PreferencesRepository
import com.example.data.remote.GeminiAssistantRepository
import com.example.data.remote.GoogleWorkspaceRepository
import com.example.ui.viewmodel.AetherViewModel
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode
import java.util.Calendar
import java.util.TimeZone

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.INSTRUMENTATION_TEST)
class MayaIntelligenceTest {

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

    // =========================================================================
    // A) TIME & DATE (get_current_datetime)
    // =========================================================================

    @Test
    fun deviceClockTool_formatsExactTimeDateAndTimezoneDeterministically() {
        val ist = TimeZone.getTimeZone("Asia/Kolkata")
        val fixedCal = Calendar.getInstance(ist).apply {
            set(2026, Calendar.MAY, 12, 14, 35, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val snap = DeviceClockTool.getCurrentDateTime(
            nowMillis = fixedCal.timeInMillis,
            timeZone = ist
        )

        assertEquals("2:35 PM", snap.timeFormatted)
        assertEquals("May 12, 2026", snap.dateFormatted)
        assertEquals("Tuesday", snap.dayOfWeek)
        assertEquals("Asia/Kolkata", snap.timeZoneId)
        assertTrue(snap.spokenEnglish.contains("2:35 PM"))
        assertTrue(snap.spokenEnglish.contains("Tuesday"))
        assertTrue(snap.spokenEnglish.contains("May 12, 2026"))
        assertTrue(snap.spokenHindi.contains("2:35 PM"))
        assertTrue(snap.modelContextLine.contains("May 12, 2026"))
        assertTrue(snap.modelContextLine.contains("Asia/Kolkata"))
    }

    @Test
    fun localIntentRouter_routesEnglishHindiAndHinglishTimeDateQueries() {
        val router = LocalIntentRouter()
        val queries = listOf(
            "what time is it",
            "what's today's date",
            "what day is it today?",
            "kitne baje hain",
            "aaj kya tarika hai",
            "अभी कितने बजे हैं"
        )
        queries.forEach { q ->
            val match = router.route(q, AssistantLanguage.BILINGUAL)
            assertNotNull("Expected GetCurrentDateTime match for: $q", match)
            assertTrue(
                "Expected GetCurrentDateTime action for: $q but got ${match!!.action}",
                match.action is AssistantAction.GetCurrentDateTime
            )
        }
    }

    @Test
    fun viewModel_getCurrentDateTime_answersUsingDeviceClock(): Unit = runBlocking {
        val vm = createViewModel()
        val expectedYear = Calendar.getInstance().get(Calendar.YEAR).toString()

        vm.submitCommand("what time is it")

        val msgs = withTimeout(5000L) {
            vm.messages.first { list -> list.any { it.role == "assistant" } }
        }
        val reply = msgs.last { it.role == "assistant" }.text
        assertTrue("Expected real device year $expectedYear in reply: $reply", reply.contains(expectedYear))
        assertTrue("Expected AM/PM time in reply: $reply", reply.contains("AM") || reply.contains("PM"))
    }

    // =========================================================================
    // B) REAL REMINDERS (Parsing, Room Persistence, AlarmManager Scheduling)
    // =========================================================================

    @Test
    fun naturalDateTimeParser_parsesEnglishHindiHinglishAndRecurringReminders() {
        val tz = TimeZone.getTimeZone("Asia/Kolkata")
        // Fixed base: Wednesday, Nov 25, 2026 at 10:00 AM IST
        val baseCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.NOVEMBER, 25, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val now = baseCal.timeInMillis

        // 1. "remind me to take medicine at 9pm" -> same day 21:00
        val med = NaturalDateTimeParser.parseNaturalUtterance("remind me to take medicine at 9pm", now, tz)
        assertNotNull(med)
        assertTrue(med!!.title.lowercase().contains("medicine"))
        val medCal = Calendar.getInstance(tz).apply { timeInMillis = med.schedule.triggerAtMillis }
        assertEquals(21, medCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, medCal.get(Calendar.MINUTE))
        assertEquals(25, medCal.get(Calendar.DAY_OF_MONTH))

        // 2. "kal subah 7 baje yaad dilana medicine lena hai" -> Nov 26 at 07:00
        val kal = NaturalDateTimeParser.parseNaturalUtterance("kal subah 7 baje yaad dilana medicine lena hai", now, tz)
        assertNotNull(kal)
        val kalCal = Calendar.getInstance(tz).apply { timeInMillis = kal!!.schedule.triggerAtMillis }
        assertEquals(26, kalCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(7, kalCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, kalCal.get(Calendar.MINUTE))

        // 3. "in 20 minutes remind me to call mom" -> now + 20 mins
        val rel = NaturalDateTimeParser.parseNaturalUtterance("in 20 minutes remind me to call mom", now, tz)
        assertNotNull(rel)
        assertTrue(rel!!.title.lowercase().contains("call mom"))
        assertEquals(now + 20 * 60_000L, rel.schedule.triggerAtMillis)

        // 4. "remind me every Monday 10am standup" -> next Monday (Nov 30) 10:00, Weekly (Monday)
        val mon = NaturalDateTimeParser.parseNaturalUtterance("remind me every Monday 10am standup", now, tz)
        assertNotNull(mon)
        val monCal = Calendar.getInstance(tz).apply { timeInMillis = mon!!.schedule.triggerAtMillis }
        assertEquals(Calendar.MONDAY, monCal.get(Calendar.DAY_OF_WEEK))
        assertEquals(10, monCal.get(Calendar.HOUR_OF_DAY))
        assertEquals("Weekly (Monday)", mon!!.schedule.repeatRule)

        // 5. Repeat advancement: Friday -> Monday for Weekdays rule
        val friCal = Calendar.getInstance(tz).apply {
            set(2026, Calendar.NOVEMBER, 27, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nextWeekday = NaturalDateTimeParser.computeNextRepeatMillis(friCal.timeInMillis, "Weekdays", tz)
        assertNotNull(nextWeekday)
        val nextCal = Calendar.getInstance(tz).apply { timeInMillis = nextWeekday!! }
        assertEquals(Calendar.MONDAY, nextCal.get(Calendar.DAY_OF_WEEK))
    }

    @Test
    fun viewModel_realReminders_createListSnoozeDeleteAndScheduleAlarmManager(): Unit = runBlocking {
        val vm = createViewModel()
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val shadowAlarmManager = Shadows.shadowOf(alarmManager)

        // Create via natural speech
        vm.submitCommand("remind me to take medicine at 9pm")
        val createdList = withTimeout(5000L) {
            vm.reminders.first { list -> list.any { it.title.contains("medicine", ignoreCase = true) } }
        }
        assertEquals(1, createdList.size)
        val initialTrigger = createdList.first().triggerAtMillis
        assertTrue(
            "Expected AlarmManager to have scheduled an alarm",
            shadowAlarmManager.scheduledAlarms.isNotEmpty()
        )

        // List reminders
        vm.submitCommand("list my reminders")
        val listMsgs = withTimeout(5000L) {
            vm.messages.first { msgs ->
                msgs.count { it.role == "assistant" } >= 2
            }
        }
        assertTrue(listMsgs.last { it.role == "assistant" }.text.contains("medicine", ignoreCase = true))

        // Snooze reminder
        vm.submitCommand("snooze medicine reminder for 15 minutes")
        val snoozedList = withTimeout(5000L) {
            vm.reminders.first { list ->
                val item = list.firstOrNull()
                item != null && item.triggerAtMillis != initialTrigger
            }
        }
        assertTrue(snoozedList.first().triggerAtMillis > System.currentTimeMillis() + 10 * 60_000L)

        // Delete reminder
        vm.submitCommand("delete medicine reminder")
        withTimeout(5000L) {
            vm.reminders.first { it.isEmpty() }
        }
    }

    // =========================================================================
    // C) MEMORY THAT ACTUALLY WORKS + SENSITIVE DATA PROTECTION
    // =========================================================================

    @Test
    fun sensitiveDataFilter_blocksPasswordsOtpsPinsAndCards_allowsSafeFacts() {
        assertTrue(SensitiveDataFilter.inspect("my password is superSecret99").isSensitive)
        assertTrue(SensitiveDataFilter.inspect("my OTP is 482910").isSensitive)
        assertTrue(SensitiveDataFilter.inspect("my ATM pin is 4589").isSensitive)
        assertTrue(SensitiveDataFilter.inspect("my card number is 4532 1488 0343 6467").isSensitive)
        assertTrue(SensitiveDataFilter.inspect("my CVV is 842").isSensitive)

        assertFalse(SensitiveDataFilter.inspect("My exam is on May 12").isSensitive)
        assertFalse(SensitiveDataFilter.inspect("My sister's name is Ananya").isSensitive)
        assertFalse(SensitiveDataFilter.inspect("I prefer masala chai in the morning").isSensitive)
    }

    @Test
    fun viewModel_memoryLifecycle_savesRecallsForgetsAndRejectsSecrets(): Unit = runBlocking {
        val vm = createViewModel()

        // 1. Save a lasting personal fact & verify "Saved to memory" card metadata
        vm.submitCommand("remember that my math exam is on May 12")
        val savedMems = withTimeout(5000L) {
            vm.memories.first { list -> list.any { it.text.contains("math exam", ignoreCase = true) } }
        }
        assertEquals(1, savedMems.size)

        val msgsAfterSave = withTimeout(5000L) {
            vm.messages.first { msgs -> msgs.any { it.role == "assistant" && !it.savedMemoryText.isNullOrBlank() } }
        }
        val savedCardMsg = msgsAfterSave.last { it.role == "assistant" }
        assertTrue(savedCardMsg.savedMemoryText!!.contains("math exam", ignoreCase = true))

        // 2. Reject sensitive secret (OTP & password MUST NOT be stored!)
        vm.submitCommand("remember my OTP is 482910")
        withTimeout(5000L) {
            vm.messages.first { msgs -> msgs.count { it.role == "assistant" } >= 2 }
        }
        vm.submitCommand("remember my password is mySecret123")
        withTimeout(5000L) {
            vm.messages.first { msgs -> msgs.count { it.role == "assistant" } >= 3 }
        }
        // Still only the 1 safe memory in DB!
        val memsAfterBlocked = db.aetherDao().observeMemories("test_maya_user").first()
        assertEquals(1, memsAfterBlocked.size)

        // 3. Recall specific memory ("what did I tell you about my exam?")
        vm.submitCommand("what did I tell you about my exam?")
        val msgsAfterRecall = withTimeout(5000L) {
            vm.messages.first { msgs -> msgs.count { it.role == "assistant" } >= 4 }
        }
        val recallReply = msgsAfterRecall.last { it.role == "assistant" }.text
        assertTrue("Expected recalled exam date in reply: $recallReply", recallReply.contains("May 12"))

        // 4. Recall general ("what do you know about me?")
        vm.submitCommand("what do you know about me?")
        val msgsAfterAllRecall = withTimeout(5000L) {
            vm.messages.first { msgs -> msgs.count { it.role == "assistant" } >= 5 }
        }
        assertTrue(msgsAfterAllRecall.last { it.role == "assistant" }.text.contains("math exam", ignoreCase = true))

        // 5. Forget memory
        vm.submitCommand("forget about my math exam")
        withTimeout(5000L) {
            vm.memories.first { it.isEmpty() }
        }
    }

    // =========================================================================
    // D/E/F) RISKY CONFIRMATION, CALCULATOR/UNITS, LIVE TRANSCRIPT & TOOL PARITY
    // =========================================================================

    @Test
    fun viewModel_riskyAction_asksBriefConfirmationBeforeExecuting(): Unit = runBlocking {
        val vm = createViewModel()

        // Without Contacts permission, Maya asks for Contacts permission FIRST (before "Call Rahul now?")
        vm.submitCommand("call Rahul")
        val pendingPerm = withTimeout(5000L) {
            vm.pendingPermissionAction.first { it != null }
        }
        assertTrue(pendingPerm is AssistantAction.CallContact)
        assertEquals("Rahul", (pendingPerm as AssistantAction.CallContact).target)
        vm.dismissPendingPermissionAction()

        // With a resolved phone number, Maya asks brief single confirmation and "no" cancels cleanly
        vm.submitCommand("call 9876543210")
        val pending = withTimeout(5000L) {
            vm.pendingConfirmationAction.first { it != null }
        }
        assertTrue(pending is AssistantAction.CallContact)
        assertEquals("9876543210", (pending as AssistantAction.CallContact).target)

        val msgs = withTimeout(5000L) {
            vm.messages.first { list -> list.any { it.role == "assistant" && it.text.contains("Call 9876543210 now?") } }
        }
        assertTrue(msgs.any { it.text.contains("Call 9876543210 now?") })

        // Saying "no" cancels cleanly
        vm.submitCommand("no")
        withTimeout(5000L) {
            vm.pendingConfirmationAction.first { it == null }
        }
        assertNull(vm.pendingConfirmationAction.value)
    }

    @Test
    fun calculatorAndUnitConverter_evaluatesMathAndUnitsAccurately() {
        val mult = CalculatorUnitConverter.evaluate("25 * 48")
        assertTrue(mult.success)
        assertTrue(mult.formattedAnswer.replace(",", "").contains("1200"))

        val pct = CalculatorUnitConverter.evaluate("15% of 2400")
        assertTrue(pct.success)
        assertTrue(pct.formattedAnswer.contains("360"))

        val kmToMi = CalculatorUnitConverter.evaluate("10 km to miles")
        assertTrue(kmToMi.success)
        assertTrue(kmToMi.formattedAnswer.contains("6.21"))

        val temp = CalculatorUnitConverter.evaluate("100 C to F")
        assertTrue(temp.success)
        assertTrue(temp.formattedAnswer.contains("212"))
    }

    @Test
    fun geminiLiveVoiceManager_mapsAllUpgradedToolsAndRecordsTranscript() {
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("get_current_datetime", emptyMap())
                is AssistantAction.GetCurrentDateTime
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction(
                "create_reminder",
                mapOf("text" to JsonPrimitive("Take medicine"), "datetime" to JsonPrimitive("9pm"), "repeat" to JsonPrimitive("Daily"))
            ) is AssistantAction.CreateReminder
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("list_reminders", emptyMap())
                is AssistantAction.ListReminders
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("delete_reminder", mapOf("query" to JsonPrimitive("medicine")))
                is AssistantAction.DeleteReminder
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("snooze_reminder", mapOf("query" to JsonPrimitive("medicine"), "minutes" to JsonPrimitive(15)))
                is AssistantAction.SnoozeReminder
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("remember_fact", mapOf("text" to JsonPrimitive("My birthday is Aug 14")))
                is AssistantAction.RememberFact
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("recall_memory", mapOf("query" to JsonPrimitive("birthday")))
                is AssistantAction.RecallMemory
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("forget_memory", mapOf("query" to JsonPrimitive("birthday")))
                is AssistantAction.ForgetMemory
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("brief_me", emptyMap())
                is AssistantAction.BriefMe
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("create_calendar_event", mapOf("title" to JsonPrimitive("Sync"), "when_description" to JsonPrimitive("Tomorrow 10am")))
                is AssistantAction.CreateCalendarEvent
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("send_gmail", mapOf("recipient" to JsonPrimitive("a@b.com"), "subject" to JsonPrimitive("Hi"), "body" to JsonPrimitive("Hello")))
                is AssistantAction.ComposeGmail
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("workspace_briefing", emptyMap())
                is AssistantAction.ReadWorkspaceSummary
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("search_vault", mapOf("query" to JsonPrimitive("groceries")))
                is AssistantAction.SearchVault
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("generate_image", mapOf("prompt" to JsonPrimitive("sunset over mountains")))
                is AssistantAction.GenerateImage
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("toggle_flashlight", mapOf("enabled" to JsonPrimitive(true)))
                is AssistantAction.ToggleFlashlight
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("adjust_volume", mapOf("direction" to JsonPrimitive("up")))
                is AssistantAction.AdjustVolume
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("open_settings_shortcut", mapOf("setting" to JsonPrimitive("wifi")))
                is AssistantAction.OpenSettingsShortcut
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("read_battery_level", emptyMap())
                is AssistantAction.ReadBatteryLevel
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("share_text", mapOf("text" to JsonPrimitive("Hello world")))
                is AssistantAction.ShareText
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("copy_to_clipboard", mapOf("text" to JsonPrimitive("Hello world")))
                is AssistantAction.CopyToClipboard
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("calculate_or_convert", mapOf("expression" to JsonPrimitive("12 * 12")))
                is AssistantAction.CalculateOrConvert
        )
        assertTrue(
            GeminiLiveVoiceManager.mapFunctionCallToAction("web_search_summary", mapOf("query" to JsonPrimitive("weather in Delhi")))
                is AssistantAction.WebSearchSummary
        )

        // Live transcript accumulation
        val liveManager = GeminiLiveVoiceManager()
        liveManager.recordTranscriptChunk(userText = "Hey Maya", mayaText = "")
        liveManager.recordTranscriptChunk(userText = "what time is it?", mayaText = "")
        liveManager.recordTranscriptChunk(userText = "", mayaText = "It is 3:15 PM.")
        val turns = liveManager.snapshotTranscript()
        assertEquals(2, turns.size)
        assertEquals("user", turns[0].role)
        assertTrue(turns[0].text.contains("what time is it"))
        assertEquals("assistant", turns[1].role)
        assertEquals("It is 3:15 PM.", turns[1].text)
    }

    @Test
    fun allTwelveEndToEndCommands_workCleanly(): Unit = runBlocking {
        val router = LocalIntentRouter()
        val vm = createViewModel()
        val expectedYear = Calendar.getInstance().get(Calendar.YEAR).toString()

        var assistantCount = 0
        suspend fun sendAndWaitReply(input: String): String {
            val targetCount = ++assistantCount
            vm.submitCommand(input)
            val msgs = withTimeout(5000L) {
                vm.messages.first { list -> list.count { it.role == "assistant" } >= targetCount }
            }
            return msgs.last { it.role == "assistant" }.text
        }

        // 1. "what time is it"
        val reply1 = sendAndWaitReply("what time is it")
        assertTrue("1) what time is it failed: $reply1", reply1.contains(expectedYear) && (reply1.contains("AM") || reply1.contains("PM")))

        // 2. "set a reminder for 9pm" -> defaults title cleanly to "Reminder" (not "9pm")
        val reply2 = sendAndWaitReply("set a reminder for 9pm")
        assertTrue("2) set a reminder for 9pm reply: $reply2", reply2.isNotBlank())
        val remAfter2 = withTimeout(5000L) { vm.reminders.first { it.size >= 1 } }
        assertEquals("2) set a reminder for 9pm title", "Reminder", remAfter2.first().title)

        // 3. "remind me in 10 minutes" -> creates a second reminder ~10 min from now, titled "Reminder"
        val before3 = System.currentTimeMillis()
        val reply3 = sendAndWaitReply("remind me in 10 minutes")
        assertTrue("3) remind me in 10 minutes reply: $reply3", reply3.isNotBlank())
        val remAfter3 = withTimeout(5000L) { vm.reminders.first { it.size >= 2 } }
        val tenMinRem = remAfter3.firstOrNull {
            it.triggerAtMillis in (before3 + 8 * 60_000L)..(before3 + 12 * 60_000L)
        }
        assertNotNull("3) remind me in 10 minutes trigger not ~10m: $remAfter3", tenMinRem)
        assertEquals("3) remind me in 10 minutes title", "Reminder", tenMinRem!!.title)

        // 4. "remember my exam is on 5 December"
        val reply4 = sendAndWaitReply("remember my exam is on 5 December")
        assertTrue("4) remember reply: $reply4", reply4.isNotBlank())
        val memAfter4 = withTimeout(5000L) {
            vm.memories.first { list -> list.any { it.text.contains("5 December", ignoreCase = true) } }
        }
        assertTrue("4) memory should store exam date", memAfter4.any { it.text.contains("exam", ignoreCase = true) })

        // 5. "what do you know about me"
        val reply5 = sendAndWaitReply("what do you know about me")
        assertTrue("5) what do you know about me should recall exam: $reply5", reply5.contains("5 December", ignoreCase = true))

        // 6. "open WhatsApp"
        val openWaRoute = router.route("open WhatsApp", AssistantLanguage.BILINGUAL)
        assertNotNull("6) open WhatsApp should match router", openWaRoute)
        assertTrue(openWaRoute!!.action is AssistantAction.OpenApp)
        assertEquals("WhatsApp", (openWaRoute.action as AssistantAction.OpenApp).appName)
        val reply6 = sendAndWaitReply("open WhatsApp")
        assertTrue("6) open WhatsApp should respond cleanly", reply6.isNotBlank())

        // 7. "call Rahul" -> checks Contacts permission FIRST (single-question flow), then numeric/resolved call confirms & executes
        val reply7Perm = sendAndWaitReply("call Rahul")
        assertTrue(
            "7a) call Rahul without Contacts permission should request permission first: $reply7Perm",
            reply7Perm.contains("Contacts", ignoreCase = true) || reply7Perm.contains("permission", ignoreCase = true)
        )
        assertTrue("7a) pendingPermissionAction should be CallContact", vm.pendingPermissionAction.value is AssistantAction.CallContact)
        vm.dismissPendingPermissionAction()

        val reply7Prompt = sendAndWaitReply("call 9876543210")
        assertTrue("7b) resolved call should ask confirmation: $reply7Prompt", reply7Prompt.contains("Call 9876543210 now?"))
        assertTrue("7b) pending confirmation should be CallContact", vm.pendingConfirmationAction.value is AssistantAction.CallContact)
        val reply7Done = sendAndWaitReply("yes")
        withTimeout(5000L) { vm.pendingConfirmationAction.first { it == null } }
        assertTrue("7b) call confirmation should execute and reply", reply7Done.isNotBlank())

        // 8. "set alarm for 6am"
        val alarmRoute = router.route("set alarm for 6am", AssistantLanguage.BILINGUAL)
        assertNotNull("8) set alarm for 6am should route", alarmRoute)
        assertTrue(alarmRoute!!.action is AssistantAction.SetAlarm)
        assertEquals(6, (alarmRoute.action as AssistantAction.SetAlarm).hour)
        assertEquals(0, (alarmRoute.action as AssistantAction.SetAlarm).minute)
        val reply8 = sendAndWaitReply("set alarm for 6am")
        assertTrue("8) set alarm should reply cleanly", reply8.isNotBlank())

        // 9. "search latest cricket score"
        val searchRoute = router.route("search latest cricket score", AssistantLanguage.BILINGUAL)
        assertNotNull("9) search latest cricket score should route", searchRoute)
        assertTrue(searchRoute!!.action is AssistantAction.WebSearchSummary)
        assertEquals("latest cricket score", (searchRoute.action as AssistantAction.WebSearchSummary).query)
        val reply9 = sendAndWaitReply("search latest cricket score")
        assertTrue("9) search should reply clearly", reply9.isNotBlank())

        // 10. "save a note" -> prompts for content, then saves next message cleanly
        val reply10Prompt = sendAndWaitReply("save a note")
        assertTrue(
            "10) bare save a note should ask what to write: $reply10Prompt",
            reply10Prompt.contains("note", ignoreCase = true)
        )
        val reply10Saved = sendAndWaitReply("Buy groceries and milk")
        assertTrue("10) saving note should confirm: $reply10Saved", reply10Saved.contains("Saved", ignoreCase = true))
        val savedNotes = withTimeout(5000L) {
            vm.notes.first { list -> list.any { it.body.contains("Buy groceries and milk") } }
        }
        assertEquals(1, savedNotes.size)

        // 11. "kal ka reminder dikhao" -> filters tomorrow's reminders & replies in Hindi
        val kalRoute = router.route("kal ka reminder dikhao", AssistantLanguage.BILINGUAL)
        assertNotNull("11) kal ka reminder dikhao should route", kalRoute)
        assertTrue("11) should route to ListReminders", kalRoute!!.action is AssistantAction.ListReminders)
        assertEquals("tomorrow", (kalRoute.action as AssistantAction.ListReminders).filterDay)

        sendAndWaitReply("kal subah 8 baje dentist jaana yaad dilana")
        withTimeout(5000L) {
            vm.reminders.first { list -> list.any { it.title.contains("dentist", ignoreCase = true) } }
        }
        val reply11 = sendAndWaitReply("kal ka reminder dikhao")
        assertTrue("11) kal ka reminder dikhao should list dentist reminder: $reply11", reply11.contains("dentist", ignoreCase = true))
        assertTrue("11) kal ka reminder dikhao should reply in Hindi: $reply11", reply11.any { it in '\u0900'..'\u097F' })

        // 12. "brief me"
        val reply12 = sendAndWaitReply("brief me")
        assertTrue("12) brief me should include today's date/year: $reply12", reply12.contains(expectedYear))
        assertTrue("12) brief me should include reminders: $reply12", reply12.contains("reminder", ignoreCase = true))
    }

    private fun createViewModel(): AetherViewModel = AetherViewModel(
        currentUserId = "test_maya_user",
        userDisplayName = "Guru",
        userEmail = "guru@example.com",
        deviceId = "test_device",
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
        reminderScheduler = ReminderScheduler(context)
    )
}
