package com.example.core.intent

import com.example.core.tools.CalculatorUnitConverter
import com.example.core.tools.DeviceClockTool
import com.example.core.tools.NaturalDateTimeParser
import com.example.data.local.AssistantLanguage

/**
 * Instant On-Device Intent Router for Maya.
 *
 * Handles unmistakable direct commands (English, Hindi & Hinglish) with 0ms latency
 * (works even offline!), while passing open-ended conversation or complex multi-step
 * requests to Maya's Gemini 3.8 Flash universal brain.
 */
class LocalIntentRouter {

    fun route(
        input: String,
        language: AssistantLanguage = AssistantLanguage.BILINGUAL
    ): LocalIntentMatch? {
        val raw = stripWakePrefix(input.trim())
        if (raw.isBlank()) return null
        val lower = raw.lowercase()
        val preferHindi = shouldReplyInHindi(raw, language)
        val style = detectReplyStyle(raw, language)

        fun msg(en: String, hi: String): String = if (preferHindi) hi else en
        fun triMsg(en: String, hinglish: String, hi: String): String = when (style) {
            LocalReplyStyle.ENGLISH -> en
            LocalReplyStyle.HINGLISH -> hinglish
            LocalReplyStyle.HINDI -> hi
        }

        // 0. Instant 0ms Local Greetings (EN / Hinglish / Hindi — zero model calls!)
        matchGreetingReply(raw, style)?.let { greetingReply ->
            return LocalIntentMatch(
                action = AssistantAction.None,
                reply = greetingReply,
                confidence = 0.99f
            )
        }

        // 0.5 Instant 0ms "What can you do?" / Help (EN / Hinglish / Hindi — zero model calls!)
        if (isWhatCanYouDoQuery(lower, raw)) {
            return LocalIntentMatch(
                action = AssistantAction.None,
                reply = triMsg(
                    en = "I can check the time, date, and battery, control volume and flashlight, open apps or settings, set alarms, timers, and reminders, call or message contacts, save notes, and answer questions.",
                    hinglish = "Main time, date aur battery bata sakti hoon, volume aur flashlight control kar sakti hoon, apps ya settings khol sakti hoon, alarms, timers aur reminders set kar sakti hoon, calls ya messages kar sakti hoon, aur aapke sawalon ke jawab de sakti hoon.",
                    hi = "मैं समय, तारीख़ और बैटरी बता सकती हूँ, आवाज़ और टॉर्च कंट्रोल कर सकती हूँ, ऐप या सेटिंग्स खोल सकती हूँ, अलार्म, टाइमर और रिमाइंडर सेट कर सकती हूँ, कॉल या मैसेज कर सकती हूँ और आपके सवालों के जवाब दे सकती हूँ।"
                ),
                confidence = 0.99f
            )
        }

        // 0A. Time & Date (ALWAYS read from authoritative device clock — never guess!)
        if (isDateTimeQuery(lower, raw)) {
            val snap = DeviceClockTool.getCurrentDateTime()
            return LocalIntentMatch(
                action = AssistantAction.GetCurrentDateTime,
                reply = triMsg(
                    en = snap.spokenEnglish,
                    hinglish = "Abhi ${snap.timeFormatted} baje hain, aur aaj ${snap.dayOfWeek}, ${snap.dateFormatted} hai.",
                    hi = snap.spokenHindi
                ),
                confidence = 0.99f
            )
        }

        // 0B. "Brief me" / daily briefing
        if (lower in setOf(
                "brief me", "give me my briefing", "morning briefing", "daily briefing",
                "my briefing", "today's briefing", "todays briefing", "brief me on my day",
                "मेरा ब्रीफिंग", "मेरा ब्रीफिंग दो", "आज का ब्रीफिंग", "aaj ka briefing"
            )
        ) {
            return LocalIntentMatch(
                action = AssistantAction.BriefMe,
                reply = msg("Putting together your briefing now.", "आपका आज का सारांश तैयार कर रही हूँ।"),
                confidence = 0.98f
            )
        }

        // 0C. Real Reminders: List, Delete, Snooze, Create (EN + HI/Hinglish)
        val listRemindersEn = Regex(
            """^(?:(?:list|show|what\s+are|read|check)\s+(?:my\s+|all\s+)?(?:(today(?:'s)?|tomorrow(?:'s)?)\s+)?reminders?(?:\s+(?:for\s+)?(today|tomorrow))?|(today(?:'s)?|tomorrow(?:'s)?)\s+reminders?)[\?\.\s]*$""",
            RegexOption.IGNORE_CASE
        ).find(raw)
        val listRemindersHi = Regex(
            """^(?:(?:(mere|aaj|kal|मेरे|आज|कल)\s+)?(?:ka|ke|ki|का|के|की)?\s*)?(?:reminders?|रिमाइंडर)\s+(?:dikhao|batao|dekho|kya\s+hai|दिखाओ|बताओ|देखो|क्या\s+है)[\?\.\s]*$""",
            RegexOption.IGNORE_CASE
        ).find(raw)
        if (listRemindersEn != null || listRemindersHi != null) {
            val dayToken = listOfNotNull(
                listRemindersEn?.groupValues?.getOrNull(1),
                listRemindersEn?.groupValues?.getOrNull(2),
                listRemindersEn?.groupValues?.getOrNull(3),
                listRemindersHi?.groupValues?.getOrNull(1)
            ).firstOrNull { it.isNotBlank() }?.lowercase().orEmpty()
            val filterDay = when {
                dayToken.startsWith("tomorrow") || dayToken == "kal" || dayToken == "कल" -> "tomorrow"
                dayToken.startsWith("today") || dayToken == "aaj" || dayToken == "आज" -> "today"
                else -> ""
            }
            return LocalIntentMatch(
                action = AssistantAction.ListReminders(filterDay = filterDay),
                reply = msg(
                    when (filterDay) {
                        "tomorrow" -> "Checking your reminders for tomorrow."
                        "today" -> "Checking your reminders for today."
                        else -> "Checking your reminders."
                    },
                    when (filterDay) {
                        "tomorrow" -> "कल के रिमाइंडर देख रही हूँ।"
                        "today" -> "आज के रिमाइंडर देख रही हूँ।"
                        else -> "आपके रिमाइंडर देख रही हूँ।"
                    }
                ),
                confidence = 0.96f
            )
        }
        Regex(
            """^(?:delete|remove|cancel)\s+(?:the\s+|my\s+)?(?:reminder(?:\s+(?:for|about|to))?\s+(.+)|(.+?)\s+reminder)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val query = (match.groupValues[1].ifBlank { match.groupValues[2] }).trim()
            if (query.isNotBlank()) {
                return LocalIntentMatch(
                    action = AssistantAction.DeleteReminder(query),
                    reply = msg("Removing reminder matching \"$query\".", "\"$query\" वाला रिमाइंडर हटा रही हूँ।"),
                    confidence = 0.95f
                )
            }
        }
        Regex(
            """^snooze\s+(?:the\s+|my\s+)?(?:reminder\s+)?(?:(.+?)\s+)?(?:for\s+)?(\d+)?\s*(?:mins?|minutes?)?$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            if (lower.startsWith("snooze")) {
                val query = match.groupValues[1]
                    .replace(Regex("""\breminder\b""", RegexOption.IGNORE_CASE), "")
                    .trim()
                val mins = match.groupValues[2].toIntOrNull()?.coerceIn(1, 180) ?: 10
                return LocalIntentMatch(
                    action = AssistantAction.SnoozeReminder(query = query, minutes = mins),
                    reply = msg("Snoozing reminder by $mins minutes.", "रिमाइंडर $mins मिनट के लिए स्नूज़ कर रही हूँ।"),
                    confidence = 0.94f
                )
            }
        }
        if (lower !in setOf("set a reminder", "add a reminder", "create a reminder")) {
            NaturalDateTimeParser.parseNaturalUtterance(raw)?.let { parsed ->
                return LocalIntentMatch(
                    action = AssistantAction.CreateReminder(
                        text = parsed.title,
                        datetimeText = raw,
                        repeat = parsed.schedule.repeatRule
                    ),
                    reply = msg(
                        "Reminder set: ${parsed.title} (${parsed.schedule.formattedTimeLabel}).",
                        "रिमाइंडर सेट हो गया: ${parsed.title} (${parsed.schedule.formattedTimeLabel})।"
                    ),
                    confidence = 0.95f
                )
            }
        }

        // 0D. Memory: Remember, Recall, Forget (EN + HI/Hinglish)
        if (Regex("""^(?:what\s+do\s+you\s+(?:know|remember)\s+about\s+me\??|what\s+did\s+i\s+tell\s+you(?:\s+about\s+(.+))?\??|what\s+do\s+you\s+remember(?:\s+about\s+(.+))?\??|mere\s+baare\s+mein\s+kya\s+pata\s+hai\??|मेरे\s+बारे\s+में\s+क्या\s+पता\s+है\??)$""", RegexOption.IGNORE_CASE)
                .find(raw) != null
        ) {
            val match = Regex("""(?:about|regarding)\s+(.+?)[\?\.]*$""", RegexOption.IGNORE_CASE).find(raw)
            val topic = match?.groupValues?.get(1)?.trim().orEmpty()
            return LocalIntentMatch(
                action = AssistantAction.RecallMemory(query = if (topic.equals("me", true)) "" else topic),
                reply = msg("Checking what I remember.", "अपनी याददाश्त देख रही हूँ।"),
                confidence = 0.96f
            )
        }
        Regex("""^(?:please\s+)?(?:forget(?:\s+that|\s+about|\s+my)?|bhool\s+jao(?:\s+ki)?|भूल\s+जाओ(?:\s+कि)?)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val query = match.groupValues[1].trim()
                if (query.length >= 2) {
                    return LocalIntentMatch(
                        action = AssistantAction.ForgetMemory(query),
                        reply = msg("Forgetting memories matching \"$query\".", "\"$query\" से जुड़ी याद हटा रही हूँ।"),
                        confidence = 0.95f
                    )
                }
            }
        Regex("""^(?:please\s+)?(?:remember(?:\s+that)?|yaad\s+rakhna(?:\s+ki)?|याद\s+रखना(?:\s+कि)?|याद\s+रखो(?:\s+कि)?)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val fact = match.groupValues[1].trim()
                if (fact.length >= 4 && !fact.equals("something", ignoreCase = true)) {
                    return LocalIntentMatch(
                        action = AssistantAction.RememberFact(fact = fact, category = "personal"),
                        reply = msg("Got it, I'll remember that.", "ठीक है, मैंने यह याद रख लिया।"),
                        confidence = 0.95f
                    )
                }
            }

        // 0E. Complete 14-Tool Device Control Suite (EN + Hindi/Hinglish — runs BEFORE generic OpenApp)
        // 1. Toggle Flashlight (on / off / toggle)
        Regex(
            """^(?:turn\s+)?(on|off)\s+(?:the\s+)?(?:flashlight|torch)$|^(?:turn\s+)?(?:the\s+)?(?:flashlight|torch)\s+(on|off)$|^(toggle)\s+(?:the\s+)?(?:flashlight|torch)$|^(?:flashlight|torch)\s+(toggle|jalao|chalu\s+karo|chalu\s+kar\s+do|on\s+karo|band\s+karo|band\s+kar\s+do|off\s+karo)$|^(?:टॉर्च|फ्लैशलाइट)\s+(जलाओ|चालू\s+करो|बंद\s+करो)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val token = (1..5).mapNotNull { match.groupValues.getOrNull(it)?.takeIf { s -> s.isNotBlank() } }
                .firstOrNull().orEmpty().lowercase()
            if (token == "toggle") {
                return LocalIntentMatch(
                    action = AssistantAction.ToggleFlashlight(enabled = null, toggle = true),
                    reply = msg("Toggling flashlight.", "टॉर्च टॉगल कर रही हूँ।"),
                    confidence = 0.97f
                )
            }
            val enable = token in setOf("on", "jalao", "chalu karo", "chalu kar do", "on karo", "जलाओ", "चालू करो")
            return LocalIntentMatch(
                action = AssistantAction.ToggleFlashlight(enabled = enable, toggle = false),
                reply = msg(
                    if (enable) "Turning flashlight on." else "Turning flashlight off.",
                    if (enable) "टॉर्च चालू कर रही हूँ।" else "टॉर्च बंद कर रही हूँ।"
                ),
                confidence = 0.97f
            )
        }

        // 2. Connectivity Status
        if (Regex(
                """^(?:(?:check|what(?:'s|\s+is)|show)\s+(?:my\s+)?)?(?:connectivity|network|internet|wi-?fi\s+and\s+bluetooth)\s*(?:status)?\??$|^am\s+i\s+(?:online|connected(?:\s+to\s+(?:the\s+)?internet|\s+to\s+wi-?fi)?)\??$|^is\s+(?:wi-?fi|bluetooth|internet)\s+(?:on|connected)\??$|^(?:wifi|wi-fi|internet|network)\s+(?:status|chalu\s+hai\s+kya|connected\s+hai\s+kya)\??$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.GetConnectivityStatus,
                reply = msg("Checking your connectivity status.", "कनेक्टिविटी स्टेटस देख रही हूँ।"),
                confidence = 0.96f
            )
        }

        // 3. Toggle Wi-Fi & Bluetooth (Honesty Rule — opens panel/settings & reports state)
        Regex(
            """^(?:turn\s+|switch\s+)?(on|off)\s+(?:the\s+)?(?:wi-?fi|wifi)$|^(?:turn\s+|switch\s+)?(?:the\s+)?(?:wi-?fi|wifi)\s+(on|off)$|^(toggle)\s+(?:wi-?fi|wifi)$|^(?:wi-?fi|wifi)\s+(on\s+karo|off\s+karo|chalu\s+karo|chalu\s+kar\s+do|band\s+karo|band\s+kar\s+do)$|^(?:वाई-?फ़ाई|वाइफाई)\s+(चालू\s+करो|बंद\s+करो)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val tok = (1..5).mapNotNull { match.groupValues.getOrNull(it)?.takeIf { s -> s.isNotBlank() } }
                .firstOrNull().orEmpty().lowercase()
            val enable = when (tok) {
                "on", "on karo", "chalu karo", "chalu kar do", "चालू करो" -> true
                "off", "off karo", "band karo", "band kar do", "बंद करो" -> false
                else -> null
            }
            return LocalIntentMatch(
                action = AssistantAction.ToggleWifi(enable),
                reply = msg("Checking Wi-Fi and opening the Wi-Fi panel.", "वाई-फ़ाई पैनल खोल रही हूँ।"),
                confidence = 0.97f
            )
        }
        Regex(
            """^(?:turn\s+|switch\s+)?(on|off)\s+(?:the\s+)?bluetooth$|^(?:turn\s+|switch\s+)?(?:the\s+)?bluetooth\s+(on|off)$|^(toggle)\s+bluetooth$|^bluetooth\s+(on\s+karo|off\s+karo|chalu\s+karo|chalu\s+kar\s+do|band\s+karo|band\s+kar\s+do)$|^ब्लूटूथ\s+(चालू\s+करो|बंद\s+करो)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val tok = (1..5).mapNotNull { match.groupValues.getOrNull(it)?.takeIf { s -> s.isNotBlank() } }
                .firstOrNull().orEmpty().lowercase()
            val enable = when (tok) {
                "on", "on karo", "chalu karo", "chalu kar do", "चालू करो" -> true
                "off", "off karo", "band karo", "band kar do", "बंद करो" -> false
                else -> null
            }
            return LocalIntentMatch(
                action = AssistantAction.ToggleBluetooth(enable),
                reply = msg("Checking Bluetooth.", "ब्लूटूथ देख रही हूँ।"),
                confidence = 0.97f
            )
        }

        // 4. Open Settings (all 19 Android settings pages — EN + Hindi/Hinglish)
        matchSettingsPageRoute(raw)?.let { page ->
            val action = AssistantAction.OpenSettingsShortcut(page)
            return LocalIntentMatch(
                action = action,
                reply = msg("Opening ${action.summary}.", "${action.summary} खोल रही हूँ।"),
                confidence = 0.97f
            )
        }

        // 5. Volume Control (media / ring / alarm; up / down / mute / unmute / exact %)
        matchVolumeRoute(raw)?.let { volAction ->
            return LocalIntentMatch(
                action = volAction,
                reply = msg("Adjusting ${volAction.summary.lowercase()}.", "आवाज़ एडजस्ट कर रही हूँ।"),
                confidence = 0.97f
            )
        }

        // 6. Battery Status
        if (Regex(
                """^(?:what(?:'?s|\s+is)\s+(?:my\s+|the\s+)?battery(?:\s+(?:level|percentage|status))?\??|how\s+much\s+battery(?:\s+is\s+left|\s+do\s+i\s+have)?\??|(?:my\s+)?battery(?:\s+(?:level|status|percentage|kitni\s+hai|kitna\s+hai|check\s+karo))?\??|check\s+(?:my\s+)?battery\??|kitni\s+battery\s+hai\??|बैटरी\s+कितनी\s+है\??)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.ReadBatteryLevel,
                reply = triMsg(
                    en = "Checking your battery status.",
                    hinglish = "Aapki battery check kar rahi hoon.",
                    hi = "बैटरी स्टेटस देख रही हूँ।"
                ),
                confidence = 0.97f
            )
        }

        // 7. Ringer Mode & Do Not Disturb
        Regex(
            """^(?:set\s+(?:phone|ringer)\s+(?:to\s+)?|put\s+(?:my\s+)?phone\s+(?:on|in)\s+|switch\s+to\s+)?(silent|vibrate|normal)(?:\s+mode)?$|^(?:phone\s+)?(silent|vibrate|normal)\s+(?:mode\s+)?(?:pe\s+|par\s+)?(?:karo|kar\s+do|laga\s+do)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val mode = (match.groupValues[1].ifBlank { match.groupValues[2] }).lowercase()
            return LocalIntentMatch(
                action = AssistantAction.SetRingerMode(mode),
                reply = msg("Changing ringer mode to $mode.", "रिंगर मोड $mode कर रही हूँ।"),
                confidence = 0.96f
            )
        }
        Regex(
            """^(?:turn\s+|switch\s+)?(on|off)\s+(?:do\s+not\s+disturb|dnd)$|^(?:turn\s+|switch\s+)?(?:do\s+not\s+disturb|dnd)\s+(on|off)$|^(?:do\s+not\s+disturb|dnd)\s+(chalu\s+karo|band\s+karo|on\s+karo|off\s+karo)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val tok = (1..3).mapNotNull { match.groupValues.getOrNull(it)?.takeIf { s -> s.isNotBlank() } }
                .firstOrNull().orEmpty().lowercase()
            val enable = tok in setOf("on", "chalu karo", "on karo")
            return LocalIntentMatch(
                action = AssistantAction.SetDoNotDisturb(enable),
                reply = msg(
                    if (enable) "Turning on Do Not Disturb." else "Turning off Do Not Disturb.",
                    if (enable) "डू नॉट डिस्टर्ब चालू कर रही हूँ।" else "डू नॉट डिस्टर्ब बंद कर रही हूँ।"
                ),
                confidence = 0.97f
            )
        }

        // 8. Brightness Control (exact % or up/down)
        Regex(
            """^(?:set\s+)?(?:screen\s+)?brightness\s+(?:to\s+)?(\d{1,3})\s*%?$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val pct = match.groupValues[1].toIntOrNull()?.coerceIn(5, 100) ?: 50
            return LocalIntentMatch(
                action = AssistantAction.SetBrightness(direction = "", percent = pct),
                reply = msg("Setting brightness to $pct%.", "ब्राइटनेस $pct% कर रही हूँ।"),
                confidence = 0.97f
            )
        }
        if (Regex(
                """^(?:(?:increase|turn\s+up|raise|boost)\s+(?:the\s+)?(?:screen\s+)?brightness|(?:screen\s+)?brightness\s+(?:up|higher|badhao|badha\s+do|zyada\s+karo))$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.SetBrightness(direction = "up"),
                reply = msg("Increasing screen brightness.", "ब्राइटनेस बढ़ा रही हूँ।"),
                confidence = 0.97f
            )
        }
        if (Regex(
                """^(?:(?:decrease|turn\s+down|lower|dim|reduce)\s+(?:the\s+)?(?:screen\s+)?brightness|(?:screen\s+)?brightness\s+(?:down|lower|kam\s+karo|kam\s+kar\s+do))$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.SetBrightness(direction = "down"),
                reply = msg("Lowering screen brightness.", "ब्राइटनेस कम कर रही हूँ।"),
                confidence = 0.97f
            )
        }

        // 9. Media Control (play/pause/next/previous/stop/seek ±10s) & "What's playing?"
        if (isWhatsPlayingQuery(raw)) {
            return LocalIntentMatch(
                action = AssistantAction.WhatsPlaying,
                reply = triMsg(
                    en = "Checking what's playing right now.",
                    hinglish = "Abhi kaunsa gaana chal raha hai, dekh rahi hoon.",
                    hi = "अभी कौन सा गाना चल रहा है, देख रही हूँ।"
                ),
                confidence = 0.97f
            )
        }
        matchMediaControlRoute(raw)?.let { cmd ->
            return LocalIntentMatch(
                action = AssistantAction.MediaControl(cmd),
                reply = triMsg(
                    en = when (cmd) {
                        "pause" -> "Pausing playback."
                        "play" -> "Resuming playback."
                        "next" -> "Skipping to the next song."
                        "previous" -> "Going to the previous song."
                        "stop" -> "Stopping the music."
                        "seek_forward" -> "Skipping forward 10 seconds."
                        "seek_backward" -> "Rewinding 10 seconds."
                        else -> "Sending media command."
                    },
                    hinglish = when (cmd) {
                        "pause" -> "Gaana rok rahi hoon."
                        "play" -> "Gaana chala rahi hoon."
                        "next" -> "Agla gaana chala rahi hoon."
                        "previous" -> "Pichla gaana chala rahi hoon."
                        "stop" -> "Music band kar rahi hoon."
                        "seek_forward" -> "10 second aage badha rahi hoon."
                        "seek_backward" -> "10 second peeche kar rahi hoon."
                        else -> "Media control kar rahi hoon."
                    },
                    hi = when (cmd) {
                        "pause" -> "गाना रोक रही हूँ।"
                        "play" -> "गाना चला रही हूँ।"
                        "next" -> "अगला गाना चला रही हूँ।"
                        "previous" -> "पिछला गाना चला रही हूँ।"
                        "stop" -> "म्यूज़िक बंद कर रही हूँ।"
                        "seek_forward" -> "10 सेकंड आगे बढ़ा रही हूँ।"
                        "seek_backward" -> "10 सेकंड पीछे कर रही हूँ।"
                        else -> "मीडिया कंट्रोल कर रही हूँ।"
                    }
                ),
                confidence = 0.97f
            )
        }

        // 10. Device Info
        if (Regex(
                """^(?:(?:show|get|what(?:'s|\s+is))\s+(?:my\s+)?)?(?:device|phone)\s+(?:info|information|details|specs|storage|ram)\??$|^(?:how\s+much\s+)?(?:free\s+)?(?:storage|ram|memory)\s+(?:do\s+i\s+have|is\s+left|is\s+free)\??$|^(?:phone\s+info|storage\s+kitni\s+hai|ram\s+kitni\s+hai)\??$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.GetDeviceInfo,
                reply = msg("Checking your phone details.", "फ़ोन की जानकारी देख रही हूँ।"),
                confidence = 0.96f
            )
        }

        // 11. Share & Copy (supports explicit text OR Maya's last answer)
        if (Regex(
                """^share\s+(?:your\s+|maya(?:'s)?\s+|the\s+)?(?:last\s+)?(?:answer|reply|response|message|that)$|^last\s+(?:answer|reply)\s+share\s+karo$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.ShareText(text = "", shareLastAnswer = true),
                reply = msg("Sharing my last answer.", "मेरा पिछला जवाब शेयर कर रही हूँ।"),
                confidence = 0.96f
            )
        }
        if (Regex(
                """^copy\s+(?:your\s+|maya(?:'s)?\s+|the\s+)?(?:last\s+)?(?:answer|reply|response|message|that)$|^last\s+(?:answer|reply)\s+copy\s+karo$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.CopyToClipboard(text = "", copyLastAnswer = true),
                reply = msg("Copying my last answer.", "मेरा पिछला जवाब कॉपी कर रही हूँ।"),
                confidence = 0.96f
            )
        }
        Regex("""^(?:share(?:\s+text)?)\s*[:\-]?\s*(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val shareBody = match.groupValues[1].trim().trim('"')
                if (shareBody.isNotBlank() &&
                    !shareBody.contains("location", ignoreCase = true)
                ) {
                    return LocalIntentMatch(
                        action = AssistantAction.ShareText(shareBody),
                        reply = msg("Opening share options.", "शेयर करने के विकल्प खोल रही हूँ।"),
                        confidence = 0.92f
                    )
                }
            }
        Regex("""^(?:copy(?:\s+to\s+clipboard)?)\s*[:\-]?\s*(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val copyBody = match.groupValues[1].trim().trim('"')
                if (copyBody.isNotBlank()) {
                    return LocalIntentMatch(
                        action = AssistantAction.CopyToClipboard(copyBody),
                        reply = msg("Copied to your clipboard.", "क्लिपबोर्ड पर कॉपी कर दिया।"),
                        confidence = 0.93f
                    )
                }
            }

        // 12. Camera (photo / selfie / video) & Gallery
        if (Regex(
                """^(?:open\s+(?:the\s+)?(?:selfie|front)\s+camera|take\s+(?:a\s+)?selfie|selfie\s+(?:lo|kholo|camera\s+kholo))$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.OpenCamera("selfie"),
                reply = msg("Opening the selfie camera.", "सेल्फी कैमरा खोल रही हूँ।"),
                confidence = 0.97f
            )
        }
        if (Regex(
                """^(?:open\s+(?:the\s+)?video\s+camera|record\s+(?:a\s+)?video|start\s+video\s+recording|video\s+(?:camera\s+kholo|record\s+karo))$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.OpenCamera("video"),
                reply = msg("Opening the video camera.", "वीडियो कैमरा खोल रही हूँ।"),
                confidence = 0.97f
            )
        }
        if (Regex(
                """^(?:open\s+(?:the\s+)?camera|take\s+(?:a\s+)?(?:photo|picture)|camera\s+kholo|photo\s+lo|कैमरा\s+खोलो)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.OpenCamera("photo"),
                reply = msg("Opening the camera.", "कैमरा खोल रही हूँ।"),
                confidence = 0.97f
            )
        }
        if (Regex(
                """^(?:open\s+(?:my\s+|the\s+)?(?:gallery|photos)|(?:gallery|photos)\s+kholo|गैलरी\s+खोलो)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.OpenGallery,
                reply = msg("Opening your gallery.", "गैलरी खोल रही हूँ।"),
                confidence = 0.97f
            )
        }

        // 13. Where Am I & Share Location
        if (Regex(
                """^(?:where\s+am\s+i\??|what(?:'s|\s+is)\s+my\s+(?:current\s+)?location\??|my\s+location\??|main\s+kahan\s+hoon\??|meri\s+location\s+kya\s+hai\??|मैं\s+कहाँ\s+हूँ\??)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.WhereAmI,
                reply = msg("Checking your current location.", "आपकी लोकेशन देख रही हूँ।"),
                confidence = 0.96f
            )
        }
        matchShareLocationRoute(raw)?.let { locAction ->
            return LocalIntentMatch(
                action = locAction,
                reply = msg("Getting your location to share.", "आपकी लोकेशन निकाल रही हूँ।"),
                confidence = 0.96f
            )
        }

        // 14. Quick Actions (Scan QR/barcode, Translate, Google Pay / UPI)
        if (Regex(
                """^(?:scan\s+(?:a\s+)?(?:qr(?:\s+code)?|barcode)|open\s+(?:qr\s+scanner|google\s+lens)|qr\s+(?:code\s+)?scan\s+karo)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.LaunchQuickAction("scan_qr"),
                reply = msg("Opening QR scanner.", "क्यूआर स्कैनर खोल रही हूँ।"),
                confidence = 0.97f
            )
        }
        if (Regex(
                """^(?:open\s+(?:google\s+)?translate|open\s+translator|translate\s+app\s+kholo|translator\s+kholo)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.LaunchQuickAction("translate"),
                reply = msg("Opening Google Translate.", "गूगल ट्रांसलेट खोल रही हूँ।"),
                confidence = 0.97f
            )
        }
        if (Regex(
                """^(?:(?:open\s+)?(?:google\s+pay|gpay|upi(?:\s+app)?)|pay\s+(?:with|via|using)\s+(?:upi|gpay|google\s+pay)|upi\s+(?:payment|pay|kholo)|gpay\s+kholo)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.LaunchQuickAction("upi_pay"),
                reply = msg("Opening your UPI payment app.", "यूपीआई पेमेंट ऐप खोल रही हूँ।"),
                confidence = 0.97f
            )
        }
        // Fast on-device Calculator & Unit Converter
        if (looksLikeCalculationOrConversion(raw)) {
            val calc = CalculatorUnitConverter.evaluate(raw)
            if (calc.success) {
                return LocalIntentMatch(
                    action = AssistantAction.CalculateOrConvert(raw),
                    reply = calc.formattedAnswer,
                    confidence = 0.96f
                )
            }
        }

        // 1. WhatsApp Call (EN + HI/Hinglish)
        Regex("""^(?:whatsapp\s+call|call\s+on\s+whatsapp)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val target = match.groupValues[1].trim()
                return LocalIntentMatch(
                    action = AssistantAction.WhatsAppMessage(target = target, message = "", isCall = true),
                    reply = msg(
                        "Starting a WhatsApp call to $target.",
                        "$target को व्हाट्सएप कॉल लगा रही हूँ।"
                    ),
                    confidence = 0.96f
                )
            }

        // 2. WhatsApp Message (EN + HI/Hinglish)
        Regex(
            """^(?:send\s+)?whatsapp\s+(?:message\s+)?(?:to\s+)?([^:]+?)(?:\s+(?:saying|message|text)\s+|:\s*)(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val target = match.groupValues[1].trim()
            val body = match.groupValues[2].trim()
            return LocalIntentMatch(
                action = AssistantAction.WhatsAppMessage(target = target, message = body, isCall = false),
                reply = msg(
                    "Opening WhatsApp to message $target: \"$body\"",
                    "$target को व्हाट्सएप संदेश भेज रही हूँ: \"$body\""
                ),
                confidence = 0.95f
            )
        }
        Regex("""^(?:message|text)\s+(.+?)\s+on\s+whatsapp(?:\s+(?:saying|:)\s*(.+))?$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val target = match.groupValues[1].trim()
                val body = match.groupValues[2].trim()
                return LocalIntentMatch(
                    action = AssistantAction.WhatsAppMessage(target = target, message = body, isCall = false),
                    reply = msg(
                        "Opening WhatsApp chat for $target.",
                        "$target की व्हाट्सएप चैट खोल रही हूँ।"
                    ),
                    confidence = 0.93f
                )
            }
        Regex("""^(.+?)\s+(?:को\s+व्हाट्सएप\s+(?:मैसेज\s+)?(?:करो|भेजो)|ko\s+whatsapp\s+(?:message\s+)?(?:karo|bhejo))\s*[:\-]?\s*(.*)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val target = match.groupValues[1].trim()
                val body = match.groupValues[2].trim()
                return LocalIntentMatch(
                    action = AssistantAction.WhatsAppMessage(target = target, message = body, isCall = false),
                    reply = msg(
                        "Opening WhatsApp chat for $target.",
                        "$target के लिए व्हाट्सएप चैट खोल रही हूँ।"
                    ),
                    confidence = 0.94f
                )
            }

        // 3. SMS Text Message ("text Rahul saying I'm outside", "send sms to Priya: hi")
        Regex(
            """^(?:send\s+)?(?:sms|text(?:\s+message)?)\s+(?:to\s+)?(.+?)(?:\s+(?:saying|that)\s+|:\s*)(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val target = match.groupValues[1].trim()
            val body = match.groupValues[2].trim()
            if (!target.contains("whatsapp", ignoreCase = true)) {
                return LocalIntentMatch(
                    action = AssistantAction.SendSms(target = target, message = body),
                    reply = msg(
                        "Opening SMS to $target: \"$body\"",
                        "$target को SMS खोल रही हूँ: \"$body\""
                    ),
                    confidence = 0.94f
                )
            }
        }

        // 4. Phone Call ANY contact or number ("call Rahul", "dial 9876543210", "पापा को कॉल करो")
        Regex("""^(?:call|dial|phone|ring)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val target = match.groupValues[1].trim()
                if (!target.contains("whatsapp", ignoreCase = true) && !target.startsWith("me ", ignoreCase = true)) {
                    return LocalIntentMatch(
                        action = AssistantAction.CallContact(target = target),
                        reply = msg(
                            "Calling $target from your contacts.",
                            "आपके कॉन्टैक्ट्स में $target को कॉल लगा रही हूँ।"
                        ),
                        confidence = 0.94f
                    )
                }
            }
        Regex("""^(.+?)\s+(?:को\s+(?:कॉल|फोन)\s+(?:करो|लगाओ)|ko\s+(?:call|phone)\s+(?:karo|lagao))$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val target = match.groupValues[1].trim()
                return LocalIntentMatch(
                    action = AssistantAction.CallContact(target = target),
                    reply = msg(
                        "Calling $target from your contacts.",
                        "आपके कॉन्टैक्ट्स में $target को कॉल लगा रही हूँ।"
                    ),
                    confidence = 0.94f
                )
            }

        // 5. Set Alarm ("set alarm for 7:30 am", "wake me up at 6 am")
        Regex(
            """^(?:set\s+(?:an?\s+)?alarm\s+(?:for|at)\s+|wake\s+me\s+up\s+at\s+)(\d{1,2})(?::(\d{2}))?\s*(am|pm)?(?:\s+(?:for|called|named)\s+(.+))?$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            var hour = match.groupValues[1].toIntOrNull() ?: 7
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            val amPm = match.groupValues[3].lowercase()
            val label = match.groupValues[4].trim().ifBlank { "Maya Alarm" }
            if (amPm == "pm" && hour in 1..11) hour += 12
            if (amPm == "am" && hour == 12) hour = 0
            return LocalIntentMatch(
                action = AssistantAction.SetAlarm(hour = hour, minute = minute, label = label),
                reply = msg(
                    "Setting an alarm for %02d:%02d.".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59)),
                    "%02d:%02d का अलार्म सेट कर रही हूँ।".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
                ),
                confidence = 0.95f
            )
        }

        // 6. Set Timer ("set timer for 5 minutes", "start a 30 second timer")
        Regex(
            """^(?:set|start)\s+(?:a\s+)?(?:(\d+)\s*(hours?|hrs?|minutes?|mins?|seconds?|secs?)\s+timer|timer\s+(?:for\s+)?(\d+)\s*(hours?|hrs?|minutes?|mins?|seconds?|secs?))$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { match ->
            val value = (match.groupValues[1].ifBlank { match.groupValues[3] }).toIntOrNull() ?: 1
            val unit = (match.groupValues[2].ifBlank { match.groupValues[4] }).lowercase()
            val seconds = when {
                unit.startsWith("h") -> value * 3600
                unit.startsWith("m") -> value * 60
                else -> value
            }
            return LocalIntentMatch(
                action = AssistantAction.SetTimer(seconds = seconds),
                reply = msg(
                    "Starting a timer for $value $unit.",
                    "$value $unit का टाइमर शुरू कर रही हूँ।"
                ),
                confidence = 0.95f
            )
        }

        // 7. Google Maps Navigation
        Regex("""^(?:navigate|directions|route)\s+to\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val dest = match.groupValues[1].trim()
                return LocalIntentMatch(
                    action = AssistantAction.NavigateMaps(dest),
                    reply = msg(
                        "Starting Google Maps navigation to $dest.",
                        "$dest के लिए Google Maps नेविगेशन शुरू कर रही हूँ।"
                    ),
                    confidence = 0.95f
                )
            }

        // 8. Search Play Store
        Regex("""^(?:search|find)\s+(?:on\s+)?(?:google\s+)?play\s*store\s+(?:for\s+)?(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val query = match.groupValues[1].trim()
                return LocalIntentMatch(
                    action = AssistantAction.SearchPlayStore(query),
                    reply = msg(
                        "Searching Google Play Store for \"$query\".",
                        "गूगल प्ले स्टोर पर \"$query\" खोज रही हूँ।"
                    ),
                    confidence = 0.96f
                )
            }

        // 9. YouTube Music & YouTube Video Playback (EN + HI/Hinglish)
        matchYouTubeAndMusicRoute(raw, style)?.let { mediaMatch ->
            return mediaMatch
        }

        // 10. Open ANY installed app (EN + HI/Hinglish)
        Regex("""^(?:open|launch|start)\s+(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val target = match.groupValues[1].trim()
                if (target.startsWith("http://") || target.startsWith("https://") || target.contains(".com")) {
                    val url = if (target.startsWith("http")) target else "https://$target"
                    return LocalIntentMatch(
                        action = AssistantAction.WebSearch(query = target, url = url),
                        reply = msg(
                            "Opening $url in your browser.",
                            "ब्राउज़र में $url खोल रही हूँ।"
                        ),
                        confidence = 0.92f
                    )
                }
                return LocalIntentMatch(
                    action = AssistantAction.OpenApp(target),
                    reply = msg(
                        "Opening $target.",
                        "$target खोल रही हूँ।"
                    ),
                    confidence = 0.95f
                )
            }
        Regex("""^(.+?)\s+(?:खोलो|ऐप\s+खोलो|kholo)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val target = match.groupValues[1].trim()
                return LocalIntentMatch(
                    action = AssistantAction.OpenApp(target),
                    reply = msg(
                        "Opening $target.",
                        "$target खोल रही हूँ।"
                    ),
                    confidence = 0.95f
                )
            }

        // 11. Save Note to Keep / My Stuff
        Regex("""^(?:save|create|add|take)\s+(?:a\s+)?(?:keep\s+)?note(?:\s+(?:to\s+keep|in\s+keep))?\s*[:\-]?\s*(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val body = match.groupValues[1].trim()
                val title = body.split(Regex("[.\n]")).firstOrNull()?.take(48)?.ifBlank { "Quick Note" } ?: "Quick Note"
                return LocalIntentMatch(
                    action = AssistantAction.SaveKeepNote(title = title, body = body),
                    reply = msg(
                        "Saved note \"$title\".",
                        "आपका नोट \"$title\" सेव कर दिया गया है।"
                    ),
                    confidence = 0.93f
                )
            }
        Regex("""^(?:नोट\s+(?:सेव\s+करो|लिखो)|note\s+save\s+karo)\s*[:\-]?\s*(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val body = match.groupValues[1].trim()
                val title = body.split(Regex("[.\n]")).firstOrNull()?.take(48)?.ifBlank { "Quick Note" } ?: "Quick Note"
                return LocalIntentMatch(
                    action = AssistantAction.SaveKeepNote(title = title, body = body),
                    reply = msg(
                        "Saved note \"$title\".",
                        "आपका नोट \"$title\" सेव कर दिया गया है।"
                    ),
                    confidence = 0.93f
                )
            }

        // 12. Search Saved Notes / Vault
        Regex("""^(?:search|find)\s+(?:my\s+)?(?:saved\s+(?:items|notes)|vault|memories)\s+(?:for\s+)?(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val query = match.groupValues[1].trim()
                return LocalIntentMatch(
                    action = AssistantAction.SearchVault(query),
                    reply = msg(
                        "Searching your saved items for \"$query\".",
                        "आपके सेव किए गए आइटम में \"$query\" खोज रही हूँ।"
                    ),
                    confidence = 0.95f
                )
            }

        // 13. Web Search with spoken summary ("search latest cricket score", "search the web for ...", "google ...")
        Regex("""^(?:browse|google|search\s+(?:the\s+)?(?:web|internet|google)\s+(?:for\s+)?|search\s+(?:for\s+)?)(.+)$""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val query = match.groupValues[1].trim()
                if (query.isNotBlank()) {
                    return LocalIntentMatch(
                        action = AssistantAction.WebSearchSummary(query),
                        reply = msg(
                            "Searching the web for \"$query\".",
                            "वेब पर \"$query\" खोज रही हूँ।"
                        ),
                        confidence = 0.91f
                    )
                }
            }

        // 14. Quick Workspace Briefing
        if (lower in listOf("workspace briefing", "sync workspace", "check my calendar and email")) {
            return LocalIntentMatch(
                action = AssistantAction.ReadWorkspaceSummary,
                reply = msg(
                    "Fetching your Google Calendar, Gmail, and Tasks summary.",
                    "आपके Google कैलेंडर, Gmail और Tasks का सारांश ला रही हूँ।"
                ),
                confidence = 0.90f
            )
        }

        return null
    }

    private fun matchGreetingReply(raw: String, style: LocalReplyStyle): String? {
        val cleaned = raw.trim().trimEnd('!', '.', '?', ',')
        val lower = cleaned.lowercase()

        // "How are you" / "kaise ho" / "कैसे हो"
        val isHowAreYou = Regex(
            """^(?:(?:hi|hello|hey|namaste|namaskar)\s+)?(?:how\s+are\s+you(?:\s+doing)?|how(?:'?s|\s+is)\s+it\s+going|what(?:'?s|\s+is)\s+up|wassup|sup|kaise\s+ho(?:\s+aap|\s+tum)?|kaisi\s+ho(?:\s+aap|\s+tum)?|kya\s+haal(?:\s+hai|\s+chaal)?|aap\s+kaise\s+ho|tum\s+kaisi\s+ho|कैसे\s+हो|कैसी\s+हो|क्या\s+हाल\s+है|आप\s+कैसे\s+हैं)$""",
            RegexOption.IGNORE_CASE
        ).matches(cleaned)
        if (isHowAreYou) {
            return when (style) {
                LocalReplyStyle.ENGLISH -> "I'm doing great, thanks for asking! How can I help you today?"
                LocalReplyStyle.HINGLISH -> "Main bilkul theek hoon, shukriya! Bataiye main aapki kya madad kar sakti hoon?"
                LocalReplyStyle.HINDI -> "मैं बिल्कुल ठीक हूँ, पूछने के लिए धन्यवाद! बताइए मैं आपकी क्या मदद कर सकती हूँ?"
            }
        }

        // Good morning / afternoon / evening / night
        if (Regex("""^(?:good\s+(?:morning|afternoon|evening|night)|subh\s+prabhat|shubh\s+prabhat|shubh\s+ratri|सुप्रभात|शुभ\s+प्रभात|शुभ\s+रात्रि)(?:\s+maya)?$""", RegexOption.IGNORE_CASE).matches(cleaned)) {
            val isNight = lower.contains("night") || lower.contains("ratri") || lower.contains("रात्रि")
            val isMorning = lower.contains("morning") || lower.contains("prabhat") || lower.contains("सुप्रभात") || lower.contains("प्रभात")
            val isEvening = lower.contains("evening")
            return when (style) {
                LocalReplyStyle.ENGLISH -> when {
                    isNight -> "Good night! Let me know if you want to set an alarm for tomorrow."
                    isMorning -> "Good morning! How can I help start your day?"
                    isEvening -> "Good evening! How can I help you?"
                    else -> "Good afternoon! What can I do for you?"
                }
                LocalReplyStyle.HINGLISH -> when {
                    isNight -> "Shubh ratri! Kal subah ka alarm lagana ho toh bataiyega."
                    isMorning -> "Good morning! Aaj main aapki kya madad kar sakti hoon?"
                    else -> "Namaste! Bataiye main aapki kya madad kar sakti hoon?"
                }
                LocalReplyStyle.HINDI -> when {
                    isNight -> "शुभ रात्रि! अगर कल सुबह का अलार्म लगाना हो तो बताइएगा।"
                    isMorning -> "सुप्रभात! आज मैं आपकी क्या मदद कर सकती हूँ?"
                    else -> "नमस्ते! बताइए मैं आपकी क्या मदद कर सकती हूँ?"
                }
            }
        }

        // Simple greetings: hi, hello, hey, namaste, namaskar, heyy, hlo, नमस्ते, हेलो, हाय
        val isSimpleGreeting = Regex(
            """^(?:hi+|hello+|hey+|helo+|hlo|yo|namaste|namaskar|pranam|salaam|salam|नमस्ते|नमस्कार|प्रणाम|हेलो|हैलो|हाय)(?:\s+(?:maya|there|माया))?$""",
            RegexOption.IGNORE_CASE
        ).matches(cleaned)
        if (isSimpleGreeting) {
            val isNamasteHinglish = lower.startsWith("namaste") || lower.startsWith("namaskar") || lower.startsWith("pranam") || lower.startsWith("sala")
            val effectiveStyle = if (isNamasteHinglish && style == LocalReplyStyle.ENGLISH) LocalReplyStyle.HINGLISH else style
            return when (effectiveStyle) {
                LocalReplyStyle.ENGLISH -> "Hi! I'm Maya. How can I help you?"
                LocalReplyStyle.HINGLISH -> "Namaste! Main Maya hoon. Bataiye main aapki kya madad kar sakti hoon?"
                LocalReplyStyle.HINDI -> "नमस्ते! मैं माया हूँ। बताइए मैं आपकी क्या मदद कर सकती हूँ?"
            }
        }

        // Quick thanks / bye
        if (Regex("""^(?:thanks|thank\s+you|thx|shukriya|dhanyavaad|dhanyawad|धन्यवाद|शुक्रिया)(?:\s+maya)?$""", RegexOption.IGNORE_CASE).matches(cleaned)) {
            return when (style) {
                LocalReplyStyle.ENGLISH -> "You're welcome! Anytime."
                LocalReplyStyle.HINGLISH -> "Welcome! Jab bhi zaroorat ho bataiyega."
                LocalReplyStyle.HINDI -> "आपका स्वागत है! कभी भी पूछ सकते हैं।"
            }
        }

        return null
    }

    private fun isWhatCanYouDoQuery(lower: String, raw: String): Boolean {
        val cleaned = raw.trim().trimEnd('?', '.', '!')
        val enPattern = Regex(
            """^(?:what\s+can\s+you\s+do(?:\s+for\s+me)?|what\s+all\s+can\s+you\s+do|what\s+are\s+your\s+(?:features|capabilities|skills)|how\s+can\s+you\s+help(?:\s+me)?|help|who\s+are\s+you)$""",
            RegexOption.IGNORE_CASE
        )
        val hiPattern = Regex(
            """^(?:(?:tum|aap)\s+kya(?:\s+kya)?\s+kar\s+sakti\s+ho|(?:tum|aap)\s+meri\s+kya\s+madad\s+kar\s+sakti\s+ho|maya\s+kya\s+kar\s+sakti\s+hai|(?:तुम|आप)\s+क्या(?:\s+क्या)?\s+कर\s+सकती\s+हो|माया\s+क्या\s+कर\s+सकती\s+है|आप\s+कौन\s+हैं|तुम\s+कौन\s+हो)$""",
            RegexOption.IGNORE_CASE
        )
        return enPattern.matches(cleaned) || hiPattern.matches(cleaned) || lower == "what can you do"
    }

    private fun isDateTimeQuery(lower: String, raw: String): Boolean {
        val enPattern = Regex(
            """^(?:what(?:'?s|\s+is)\s+(?:the\s+)?(?:current\s+)?(?:time|date|day(?:\s+of\s+the\s+week)?)(?:\s+(?:today|now|right\s+now|is\s+it))?|what\s+(?:time|day|date)\s+is\s+it(?:\s+today|\s+now)?|what(?:'?s|\s+is)\s+today(?:'?s)?\s+(?:date|day)|tell\s+me\s+(?:the\s+)?(?:time|date|day)|current\s+(?:time|date|day)|today(?:'?s)?\s+(?:date|day)|time|date|day)[\?\.\s]*$""",
            RegexOption.IGNORE_CASE
        )
        val hiPattern = Regex(
            """^(?:(?:abhi\s+)?kitne\s+baje(?:\s+hain|\s+h)?|(?:abhi\s+)?kya\s+time(?:\s+hua\s+hai)?|time\s+kya\s+hua(?:\s+hai)?|abhi\s+kya\s+time\s+hai|aaj\s+kya\s+(?:tarik|tarikh|tarika|date|din)\s+hai|aaj\s+kaun\s+sa\s+din\s+hai|(?:अभी\s+)?कितने\s+बजे(?:\s+हैं)?|(?:अभी\s+)?क्या\s+(?:टाइम|समय)\s+है|आज\s+क्या\s+तारीख\s+है|आज\s+कौन\s+सा\s+दिन\s+है)[\?\.\s]*$""",
            RegexOption.IGNORE_CASE
        )
        return enPattern.matches(lower) || hiPattern.matches(raw.trim())
    }

    private fun looksLikeCalculationOrConversion(raw: String): Boolean {
        val lower = raw.lowercase()
        if (lower.startsWith("convert ") || Regex("""\d+\s*°?\s*[a-zA-Z]+\s+(?:to|in|into)\s+°?\s*[a-zA-Z]+""").containsMatchIn(lower)) {
            return true
        }
        if (Regex("""\d+(?:\.\d+)?\s*(?:%|percent)\s+of\s+\d+""", RegexOption.IGNORE_CASE).containsMatchIn(lower)) {
            return true
        }
        if (Regex("""^(?:calculate|compute|what\s+is|what's|how\s+much\s+is|solve)?\s*[\d(][\d\s+\-*/^().×÷−]+$""", RegexOption.IGNORE_CASE).matches(raw.trim(' ', '?'))) {
            return raw.any { it in "+-*/^×÷−" }
        }
        return false
    }

    private fun matchSettingsPageRoute(raw: String): String? {
        val en = Regex(
            """^(?:open\s+)?(wi-?fi|wifi|bluetooth|mobile\s+data|cellular|hotspot|tethering|airplane\s+mode|flight\s+mode|display|sound|audio|battery|storage|apps|applications|location|notifications?|accessibility|date\s+and\s+time|date\s*&\s*time|language|languages|security|privacy|developer\s+options|about\s+phone)\s*(?:settings|panel)?$|^open\s+(?:phone\s+)?settings$""",
            RegexOption.IGNORE_CASE
        ).find(raw)
        val hi = Regex(
            """^(wi-?fi|wifi|bluetooth|mobile\s+data|hotspot|airplane\s+mode|display|sound|battery|storage|apps|location|notifications?|accessibility|date\s+and\s+time|language|security|developer\s+options|about\s+phone|phone|ब्लूटूथ|वाई-?फ़ाई|बैटरी|स्टोरेज|लोकेशन)\s+(?:settings?|सेटिंग्स?)\s+(?:kholo|खोलो)$|^सेटिंग्स?\s+खोलो$|^settings?\s+kholo$""",
            RegexOption.IGNORE_CASE
        ).find(raw)
        val rawPage = when {
            en != null -> en.groupValues.getOrNull(1).orEmpty().ifBlank { "settings" }
            hi != null -> hi.groupValues.getOrNull(1).orEmpty().ifBlank { "settings" }
            else -> return null
        }.lowercase().trim()

        // Avoid hijacking "battery" alone (which should read battery level, not open settings)
        if (raw.equals("battery", ignoreCase = true) || raw.equals("storage", ignoreCase = true)) {
            return null
        }

        return when {
            rawPage.contains("wi-fi") || rawPage.contains("wifi") || rawPage.contains("वाई") -> "wifi"
            rawPage.contains("bluetooth") || rawPage.contains("ब्लूटूथ") -> "bluetooth"
            rawPage.contains("mobile") || rawPage.contains("cellular") -> "mobile_data"
            rawPage.contains("hotspot") || rawPage.contains("tether") -> "hotspot"
            rawPage.contains("airplane") || rawPage.contains("flight") -> "airplane_mode"
            rawPage.contains("display") -> "display"
            rawPage.contains("sound") || rawPage.contains("audio") -> "sound"
            rawPage.contains("battery") || rawPage.contains("बैटरी") -> "battery"
            rawPage.contains("storage") || rawPage.contains("स्टोरेज") -> "storage"
            rawPage.contains("app") -> "apps"
            rawPage.contains("location") || rawPage.contains("लोकेशन") -> "location"
            rawPage.contains("notification") -> "notifications"
            rawPage.contains("accessibility") -> "accessibility"
            rawPage.contains("date") -> "date_time"
            rawPage.contains("language") -> "language"
            rawPage.contains("security") || rawPage.contains("privacy") -> "security"
            rawPage.contains("developer") -> "developer"
            rawPage.contains("about") -> "about_phone"
            else -> "settings"
        }
    }

    private fun matchVolumeRoute(raw: String): AssistantAction.AdjustVolume? {
        val stream = when {
            Regex("""\b(ring|ringer|ringtone|call)\b""", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> "ring"
            Regex("""\balarm\b""", RegexOption.IGNORE_CASE).containsMatchIn(raw) -> "alarm"
            else -> "media"
        }
        // Exact percent: "set volume to 60%", "ring volume 80%", "alarm volume to 50%"
        Regex(
            """^(?:set\s+)?(?:(?:media|ring|ringer|ringtone|alarm)\s+)?(?:volume|awaz)\s+(?:to\s+|at\s+)?(\d{1,3})\s*%?$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { m ->
            val pct = m.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: return null
            return AssistantAction.AdjustVolume(direction = "set", stream = stream, percent = pct)
        }
        // Up: English + Hindi/Hinglish ("volume badha do", "awaz badhao", "volume up a bit")
        if (Regex(
                """^(?:(?:media|ring|ringer|alarm)\s+)?volume\s+(?:up|higher|badhao|badha\s+do|tez\s+karo|zyada\s+karo)(?:\s+(?:a\s+bit|a\s+little|slightly|thoda))?$|^(?:turn\s+up|increase|raise)\s+(?:the\s+)?(?:(?:media|ring|ringer|alarm)\s+)?volume(?:\s+(?:a\s+bit|a\s+little|slightly))?$|^(?:turn|set)\s+(?:the\s+)?(?:(?:media|ring|ringer|alarm)\s+)?volume\s+up(?:\s+(?:a\s+bit|a\s+little))?$|^(?:thoda\s+)?(?:awaz|volume|आवाज़)\s+(?:thoda\s+)?(?:badhao|badha\s+do|बढ़ाओ|बढ़ा\s+दो)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return AssistantAction.AdjustVolume(direction = "up", stream = stream)
        }
        // Down: English + Hindi/Hinglish ("volume down a bit", "volume kam karo", "thoda volume kam karo")
        if (Regex(
                """^(?:(?:media|ring|ringer|alarm)\s+)?volume\s+(?:down|lower|kam\s+karo|kam\s+kar\s+do|dheere\s+karo)(?:\s+(?:a\s+bit|a\s+little|slightly|thoda))?$|^(?:turn\s+down|decrease|lower)\s+(?:the\s+)?(?:(?:media|ring|ringer|alarm)\s+)?volume(?:\s+(?:a\s+bit|a\s+little|slightly))?$|^(?:turn|set)\s+(?:the\s+)?(?:(?:media|ring|ringer|alarm)\s+)?volume\s+down(?:\s+(?:a\s+bit|a\s+little))?$|^(?:thoda\s+)?(?:awaz|volume|आवाज़)\s+(?:thoda\s+)?(?:kam\s+karo|kam\s+kar\s+do|कम\s+करो)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return AssistantAction.AdjustVolume(direction = "down", stream = stream)
        }
        // Mute / Unmute
        if (Regex(
                """^(?:mute\s+(?:the\s+)?(?:(?:media|ring|ringer|alarm)\s+)?(?:volume|audio|sound)|(?:(?:media|ring|ringer|alarm)\s+)?volume\s+(?:mute|mute\s+karo|band\s+karo)|silence\s+media|आवाज़\s+बंद\s+करो)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return AssistantAction.AdjustVolume(direction = "mute", stream = stream)
        }
        if (Regex(
                """^(?:unmute\s+(?:the\s+)?(?:(?:media|ring|ringer|alarm)\s+)?(?:volume|audio|sound)|(?:(?:media|ring|ringer|alarm)\s+)?volume\s+unmute)$""",
                RegexOption.IGNORE_CASE
            ).matches(raw)
        ) {
            return AssistantAction.AdjustVolume(direction = "unmute", stream = stream)
        }
        return null
    }

    private fun isWhatsPlayingQuery(raw: String): Boolean {
        val cleaned = raw.trim().trimEnd('?', '.', '!')
        return Regex(
            """^(?:what(?:'?s|\s+is)\s+(?:currently\s+)?playing(?:\s+(?:right\s+now|now))?|what\s+(?:song|track|music)\s+is\s+(?:this|playing)(?:\s+now)?|which\s+(?:song|track)\s+is\s+(?:this|playing)|now\s+playing|kaun\s*sa\s+gaana\s+chal\s+raha\s+hai|abhi\s+kya\s+(?:baj|chal)\s+raha\s+hai|कौन\s*सा\s+गाना\s+चल\s+रहा\s+है|अभी\s+क्या\s+बज\s+रहा\s+है)$""",
            RegexOption.IGNORE_CASE
        ).matches(cleaned)
    }

    private fun matchMediaControlRoute(raw: String): String? {
        val lower = raw.lowercase().trim().trimEnd('.', '!', '?')
        return when {
            lower in setOf(
                "pause", "pause music", "pause the music", "pause song", "pause the song",
                "pause audio", "pause playback", "pause video",
                "gaana roko", "gana roko", "music roko", "गाना रोको", "म्यूज़िक रोको"
            ) -> "pause"

            lower in setOf(
                "play", "play music", "resume", "resume music", "resume the music",
                "resume song", "resume playback", "continue playing",
                "gaana chalao", "gana chalao", "music chalao", "गाना चलाओ", "म्यूज़िक चलाओ"
            ) -> "play"

            lower in setOf(
                "next", "next song", "next track", "skip", "skip song", "skip track",
                "skip this song", "play next", "next music",
                "agla gaana", "agla gana", "next gaana", "अगला गाना"
            ) -> "next"

            lower in setOf(
                "previous", "previous song", "previous track", "prev", "prev track",
                "last song", "go back a song", "play previous",
                "pichla gaana", "pichhla gaana", "pichla gana", "पिछला गाना"
            ) -> "previous"

            lower in setOf(
                "stop music", "stop the music", "stop song", "stop the song",
                "stop audio", "stop playback", "stop playing",
                "gaana band karo", "gana band karo", "music band karo", "गाना बंद करो", "म्यूज़िक बंद करो"
            ) -> "stop"

            Regex(
                """^(?:seek\s+forward|skip\s+forward|fast\s+forward|forward)(?:\s+(?:by\s+)?\d+\s*(?:s|sec|secs|seconds?))?$|^10\s*(?:s|sec|seconds?)\s+(?:forward|aage(?:\s+karo|\s+badhao)?)$|^aage\s+badhao$""",
                RegexOption.IGNORE_CASE
            ).matches(lower) -> "seek_forward"

            Regex(
                """^(?:seek\s+back(?:ward)?|skip\s+back(?:ward)?|rewind|go\s+back)(?:\s+(?:by\s+)?\d+\s*(?:s|sec|secs|seconds?))?$|^10\s*(?:s|sec|seconds?)\s+(?:back|rewind|peeche(?:\s+karo)?)$|^peeche\s+karo$""",
                RegexOption.IGNORE_CASE
            ).matches(lower) -> "seek_backward"

            else -> null
        }
    }

    private fun matchYouTubeAndMusicRoute(raw: String, style: LocalReplyStyle): LocalIntentMatch? {
        fun triMsg(en: String, hinglish: String, hi: String): String = when (style) {
            LocalReplyStyle.ENGLISH -> en
            LocalReplyStyle.HINGLISH -> hinglish
            LocalReplyStyle.HINDI -> hi
        }
        val cleaned = raw.trim().trimEnd('.', '!', '?')

        // 1. Open YouTube Subscriptions
        if (Regex(
                """^(?:open|show|check)\s+(?:my\s+)?(?:youtube|yt)\s+subscriptions?$|^my\s+(?:youtube|yt)\s+subscriptions?$|^(?:youtube|yt)\s+subscriptions?\s+(?:kholo|dikhao|खोलो|दिखाओ)$""",
                RegexOption.IGNORE_CASE
            ).matches(cleaned)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.PlayYouTube(query = "", openSubscriptions = true),
                reply = triMsg(
                    en = "Opening your YouTube subscriptions.",
                    hinglish = "Aapke YouTube subscriptions khol rahi hoon.",
                    hi = "आपके यूट्यूब सब्सक्रिप्शन खोल रही हूँ।"
                ),
                confidence = 0.98f
            )
        }

        // 2. Open YT Music directly ("YT Music kholo", "open YT Music", "open YouTube Music")
        if (Regex(
                """^(?:open|launch|start)\s+(?:yt|youtube)\s+music$|^(?:yt|youtube)\s+music\s+(?:kholo|खोलो|open\s+karo)$""",
                RegexOption.IGNORE_CASE
            ).matches(cleaned)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.PlayMusic(query = "", app = "ytmusic"),
                reply = triMsg(
                    en = "Opening YouTube Music.",
                    hinglish = "YouTube Music khol rahi hoon.",
                    hi = "यूट्यूब म्यूज़िक खोल रही हूँ।"
                ),
                confidence = 0.98f
            )
        }

        // 3. Explicit YouTube Music play ("play Kesariya on YT Music", "YT Music pe Kesariya chalao")
        Regex(
            """^(?:play|listen\s+to)\s+(.+?)\s+(?:on|in)\s+(?:yt|youtube)\s+music$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            val focus = detectMusicFocusHint(q)
            return LocalIntentMatch(
                action = AssistantAction.PlayMusic(query = q, app = "ytmusic", focus = focus),
                reply = triMsg(
                    en = "Playing \"$q\" on YouTube Music.",
                    hinglish = "YouTube Music par \"$q\" chala rahi hoon.",
                    hi = "यूट्यूब म्यूज़िक पर \"$q\" चला रही हूँ।"
                ),
                confidence = 0.98f
            )
        }
        Regex(
            """^(?:yt|youtube)\s+music\s+(?:pe|par)\s+(.+?)(?:\s+(?:chalao|play\s+karo|चलाओ))?$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            val focus = detectMusicFocusHint(q)
            return LocalIntentMatch(
                action = AssistantAction.PlayMusic(query = q, app = "ytmusic", focus = focus),
                reply = triMsg(
                    en = "Playing \"$q\" on YouTube Music.",
                    hinglish = "YouTube Music par \"$q\" chala rahi hoon.",
                    hi = "यूट्यूब म्यूज़िक पर \"$q\" चला रही हूँ।"
                ),
                confidence = 0.97f
            )
        }

        // 4. Liked songs ("play my liked songs", "mere liked songs chalao")
        if (Regex(
                """^(?:play\s+(?:my\s+)?liked\s+(?:songs|music|playlist)|(?:mere\s+)?liked\s+(?:songs|music)\s+chalao)$""",
                RegexOption.IGNORE_CASE
            ).matches(cleaned)
        ) {
            return LocalIntentMatch(
                action = AssistantAction.PlayMusic(query = "liked songs", app = "ytmusic", focus = "playlist"),
                reply = triMsg(
                    en = "Playing your Liked Songs on YouTube Music.",
                    hinglish = "YouTube Music par aapke Liked Songs chala rahi hoon.",
                    hi = "यूट्यूब म्यूज़िक पर आपके पसंदीदा गाने चला रही हूँ।"
                ),
                confidence = 0.98f
            )
        }

        // 5. Explicit YouTube Search ("search YouTube for [topic]", "find on YouTube [topic]")
        Regex(
            """^(?:search|find)\s+(?:on\s+)?(?:youtube|yt)\s+(?:for\s+)?(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            return LocalIntentMatch(
                action = AssistantAction.PlayYouTube(query = q, searchOnly = true),
                reply = triMsg(
                    en = "Searching YouTube for \"$q\".",
                    hinglish = "YouTube par \"$q\" search kar rahi hoon.",
                    hi = "यूट्यूब पर \"$q\" खोज रही हूँ।"
                ),
                confidence = 0.97f
            )
        }
        Regex(
            """^(?:search|find)\s+(.+?)\s+on\s+(?:youtube|yt)$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            return LocalIntentMatch(
                action = AssistantAction.PlayYouTube(query = q, searchOnly = true),
                reply = triMsg(
                    en = "Searching YouTube for \"$q\".",
                    hinglish = "YouTube par \"$q\" search kar rahi hoon.",
                    hi = "यूट्यूब पर \"$q\" खोज रही हूँ।"
                ),
                confidence = 0.96f
            )
        }

        // 6. Explicit YouTube Video Playback ("play lofi on YouTube", "play on YouTube lofi", "YouTube pe [video] chalao")
        Regex(
            """^(?:play|watch)\s+(.+?)\s+(?:on|in)\s+(?:youtube|yt)$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            return LocalIntentMatch(
                action = AssistantAction.PlayYouTube(query = q),
                reply = triMsg(
                    en = "Finding and playing \"$q\" on YouTube.",
                    hinglish = "YouTube par \"$q\" chala rahi hoon.",
                    hi = "यूट्यूब पर \"$q\" चला रही हूँ।"
                ),
                confidence = 0.98f
            )
        }
        Regex(
            """^(?:play|watch)\s+(?:on\s+)?(?:youtube|yt)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            return LocalIntentMatch(
                action = AssistantAction.PlayYouTube(query = q),
                reply = triMsg(
                    en = "Finding and playing \"$q\" on YouTube.",
                    hinglish = "YouTube par \"$q\" chala rahi hoon.",
                    hi = "यूट्यूब पर \"$q\" चला रही हूँ।"
                ),
                confidence = 0.97f
            )
        }
        Regex(
            """^(?:यूट्यूब\s+पर|youtube\s+(?:pe|par))\s+(.+?)(?:\s+(?:खोजो|चलाओ|search\s+karo|chalao|dikhao))?$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            val isSearch = cleaned.lowercase().contains("search") || cleaned.contains("खोजो")
            return LocalIntentMatch(
                action = AssistantAction.PlayYouTube(query = q, searchOnly = isSearch),
                reply = triMsg(
                    en = if (isSearch) "Searching YouTube for \"$q\"." else "Finding and playing \"$q\" on YouTube.",
                    hinglish = if (isSearch) "YouTube par \"$q\" search kar rahi hoon." else "YouTube par \"$q\" chala rahi hoon.",
                    hi = if (isSearch) "यूट्यूब पर \"$q\" खोज रही हूँ।" else "यूट्यूब पर \"$q\" चला रही हूँ।"
                ),
                confidence = 0.97f
            )
        }

        // 7. Artist / Hinglish Music Playback ("Arijit Singh ke gaane chalao", "Arijit Singh ke gaane", "अरिजीत सिंह के गाने चलाओ")
        Regex(
            """^(.+?)\s+(?:ke|ka|ki)\s+(?:gaane|gane|gaana|gana|songs?)(?:\s+(?:chalao|lagao|bajao|play\s+karo))?$|^(.+?)\s+(?:के|का|की)\s+(?:गाने|गाना)(?:\s+(?:चलाओ|लगाओ|बजाओ))?$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val artist = (m.groupValues[1].ifBlank { m.groupValues[2] }).trim()
            if (artist.isNotBlank() && !artist.equals("agla", true) && !artist.equals("pichla", true)) {
                return LocalIntentMatch(
                    action = AssistantAction.PlayMusic(query = artist, app = "ytmusic", focus = "artist"),
                    reply = triMsg(
                        en = "Playing songs by $artist on YouTube Music.",
                        hinglish = "$artist ke gaane YouTube Music par chala rahi hoon.",
                        hi = "$artist के गाने यूट्यूब म्यूज़िक पर चला रही हूँ।"
                    ),
                    confidence = 0.97f
                )
            }
        }

        // 8. Playlist / Album / Artist / Song natural play ("play a lofi playlist", "play songs by Arijit Singh", "play Kesariya")
        Regex(
            """^play\s+(?:some\s+)?(?:songs?\s+by\s+|music\s+by\s+)(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val artist = m.groupValues[1].trim()
            return LocalIntentMatch(
                action = AssistantAction.PlayMusic(query = artist, app = "ytmusic", focus = "artist"),
                reply = triMsg(
                    en = "Playing songs by $artist on YouTube Music.",
                    hinglish = "$artist ke gaane chala rahi hoon.",
                    hi = "$artist के गाने चला रही हूँ।"
                ),
                confidence = 0.96f
            )
        }
        Regex(
            """^play\s+(?:a\s+|an\s+|the\s+|my\s+)?(.+?\s+playlist)$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val playlist = m.groupValues[1].trim()
            return LocalIntentMatch(
                action = AssistantAction.PlayMusic(query = playlist, app = "ytmusic", focus = "playlist"),
                reply = triMsg(
                    en = "Playing $playlist on YouTube Music.",
                    hinglish = "YouTube Music par $playlist chala rahi hoon.",
                    hi = "यूट्यूब म्यूज़िक पर $playlist चला रही हूँ।"
                ),
                confidence = 0.96f
            )
        }
        Regex(
            """^play\s+(?:the\s+)?(?:song|track|album)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            val focus = if (cleaned.lowercase().contains("album")) "album" else "song"
            return LocalIntentMatch(
                action = AssistantAction.PlayMusic(query = q, app = "auto", focus = focus),
                reply = triMsg(
                    en = "Playing \"$q\".",
                    hinglish = "\"$q\" chala rahi hoon.",
                    hi = "\"$q\" चला रही हूँ।"
                ),
                confidence = 0.95f
            )
        }
        // Generic "play <song/artist>" (guard against "play store" or "play a game")
        Regex(
            """^play\s+(.+)$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            val qLower = q.lowercase()
            if (q.isNotBlank() &&
                !qLower.startsWith("store") &&
                !qLower.contains("a game") &&
                !qLower.contains("chess") &&
                !qLower.contains("trivia") &&
                !qLower.contains("quiz")
            ) {
                val focus = detectMusicFocusHint(q)
                return LocalIntentMatch(
                    action = AssistantAction.PlayMusic(query = q, app = "auto", focus = focus),
                    reply = triMsg(
                        en = "Playing \"$q\".",
                        hinglish = "\"$q\" chala rahi hoon.",
                        hi = "\"$q\" चला रही हूँ।"
                    ),
                    confidence = 0.93f
                )
            }
        }
        // Hinglish "<song> gaana chalao" / "<song> chalao"
        Regex(
            """^(.+?)\s+(?:gaana|gana|song)\s+(?:chalao|lagao|bajao|play\s+karo)$""",
            RegexOption.IGNORE_CASE
        ).find(cleaned)?.let { m ->
            val q = m.groupValues[1].trim()
            if (q.isNotBlank() && q.lowercase() !in setOf("agla", "pichla", "pichhla", "next", "previous")) {
                return LocalIntentMatch(
                    action = AssistantAction.PlayMusic(query = q, app = "ytmusic", focus = "song"),
                    reply = triMsg(
                        en = "Playing \"$q\" on YouTube Music.",
                        hinglish = "YouTube Music par \"$q\" chala rahi hoon.",
                        hi = "यूट्यूब म्यूज़िक पर \"$q\" चला रही हूँ।"
                    ),
                    confidence = 0.95f
                )
            }
        }
        return null
    }

    private fun detectMusicFocusHint(query: String): String {
        val q = query.lowercase().trim()
        return when {
            q.contains("playlist") || q.contains("liked songs") || q.contains("mix") -> "playlist"
            q.contains("album") -> "album"
            q.contains("songs by") || q.endsWith(" songs") || q.contains("ke gaane") -> "artist"
            else -> "song"
        }
    }

    private fun matchShareLocationRoute(raw: String): AssistantAction.ShareLocation? {
        // "share my location with Rahul on whatsapp" / "send my location to Mom via sms"
        Regex(
            """^(?:share|send)\s+(?:my\s+)?(?:current\s+)?location\s+(?:with|to)\s+(.+?)\s+(?:on|via)\s+(whatsapp|sms|text)$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { m ->
            val recipient = m.groupValues[1].trim()
            val ch = if (m.groupValues[2].equals("whatsapp", true)) "whatsapp" else "sms"
            return AssistantAction.ShareLocation(channel = ch, recipient = recipient)
        }
        // "share my location on whatsapp to Rahul"
        Regex(
            """^(?:share|send)\s+(?:my\s+)?(?:current\s+)?location\s+(?:on|via)\s+(whatsapp|sms|text)(?:\s+(?:to|with)\s+(.+))?$""",
            RegexOption.IGNORE_CASE
        ).find(raw)?.let { m ->
            val ch = if (m.groupValues[1].equals("whatsapp", true)) "whatsapp" else "sms"
            val recipient = m.groupValues[2].trim()
            return AssistantAction.ShareLocation(channel = ch, recipient = recipient)
        }
        // "open my location in maps" / "show my location on maps"
        if (Regex("""^(?:open|show)\s+(?:my\s+)?(?:current\s+)?location\s+(?:in|on)\s+(?:google\s+)?maps$""", RegexOption.IGNORE_CASE).matches(raw)) {
            return AssistantAction.ShareLocation(channel = "maps")
        }
        // Generic "share my location" / "meri location share karo"
        if (Regex("""^(?:share|send)\s+(?:my\s+)?(?:current\s+)?location$|^(?:meri\s+)?location\s+share\s+karo$""", RegexOption.IGNORE_CASE).matches(raw)) {
            return AssistantAction.ShareLocation(channel = "share")
        }
        return null
    }

    companion object {
        private val WAKE_PREFIX_REGEX = Regex(
            """^(?:hey\s+maya|ok\s+maya|hi\s+maya|hello\s+maya|maya|हे\s+माया|माया)[\s,:\-]*""",
            RegexOption.IGNORE_CASE
        )
        private val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")
        private val HINGLISH_HINT_REGEX = Regex(
            """\b(karo|bhejo|kholo|lagao|chalao|likho|dhundo|batao|mera|meri|ko|pe|par|baje|tarikh|tarika|kitne|kitni|kal|aaj|subah|raat|yaad|bhool|badha|badhao|kam|band|chalu|kahan|gaana|roko|agla|namaste|namaskar|kaise|kaisi|haal|tum|aap|kya|sakti|shukriya|dhanyavaad|dhanyawad|hai|hain|hoon)\b""",
            RegexOption.IGNORE_CASE
        )
        private val SMART_MODE_PHRASE_REGEX = Regex(
            """\b(?:think\s+carefully|deep\s+answer|deep\s+think|think\s+harder|dhyan\s+se\s+socho|detail\s+mein\s+socho)\b""",
            RegexOption.IGNORE_CASE
        )
        private val DEVICE_ACTION_INTENT_REGEX = Regex(
            """^(?:please\s+|can\s+you\s+|could\s+you\s+)?(?:play|watch|call|dial|text|sms|whatsapp|send\s+(?:a\s+|an\s+)?(?:message|text|sms|whatsapp|email|mail)|email|open|launch|start|turn\s+(?:on|off)|switch\s+(?:on|off)|toggle|set\s+(?:an?\s+|the\s+|my\s+)?(?:alarm|timer|reminder|volume|brightness|ringer|dnd)|create\s+(?:an?\s+)?(?:reminder|alarm|event|meeting|note|image|picture)|schedule\s+(?:a\s+)?(?:meeting|event|call)|remind\s+me|remember\s+(?:that|my)|forget\s+(?:that|my|about)|navigate\s+to|directions\s+to|take\s+(?:a\s+)?(?:photo|picture|selfie|video)|record\s+(?:a\s+)?video|share\s+(?:my\s+|this\s+|last\s+)|copy\s+(?:that|this|last)|mute|unmute|pause|resume|skip|rewind|forward|snooze|delete\s+(?:my\s+)?reminder|scan\s+qr|draw\s+|generate\s+(?:an?\s+)?(?:image|picture|photo|art))\b|\b(?:on\s+whatsapp|via\s+sms|on\s+youtube|on\s+yt\s+music|yt\s+music|what(?:'?s|\s+is)\s+playing|yaad\s+dilana|yaad\s+rakhna|bhool\s+jao|kholo|lagao|bhejo|chalao|roko|gaana|gaane|brief\s+me|where\s+am\s+i|my\s+calendar|my\s+emails|my\s+gmail|my\s+reminders|my\s+notes|my\s+location)\b""",
            RegexOption.IGNORE_CASE
        )

        fun stripWakePrefix(input: String): String {
            val trimmed = input.trim()
            // Preserve standalone greetings like "hi maya" or "hello maya" so greeting matcher fires
            if (Regex("""^(?:hi+|hello+|hey+|namaste|namaskar|हे|हाय|हेलो|नमस्ते)\s+(?:maya|माया)[\!\.\?\s]*$""", RegexOption.IGNORE_CASE).matches(trimmed)) {
                return trimmed
            }
            val stripped = WAKE_PREFIX_REGEX.replaceFirst(trimmed, "").trim()
            return if (stripped.isNotBlank()) stripped else trimmed
        }

        fun detectReplyStyle(input: String, language: AssistantLanguage): LocalReplyStyle {
            return when (language) {
                AssistantLanguage.HINDI -> LocalReplyStyle.HINDI
                AssistantLanguage.ENGLISH -> LocalReplyStyle.ENGLISH
                AssistantLanguage.BILINGUAL -> when {
                    DEVANAGARI_REGEX.containsMatchIn(input) -> LocalReplyStyle.HINDI
                    HINGLISH_HINT_REGEX.containsMatchIn(input) -> LocalReplyStyle.HINGLISH
                    else -> LocalReplyStyle.ENGLISH
                }
            }
        }

        fun shouldReplyInHindi(input: String, language: AssistantLanguage): Boolean {
            return when (language) {
                AssistantLanguage.HINDI -> true
                AssistantLanguage.ENGLISH -> false
                AssistantLanguage.BILINGUAL -> {
                    DEVANAGARI_REGEX.containsMatchIn(input) || HINGLISH_HINT_REGEX.containsMatchIn(input)
                }
            }
        }

        /** True when user asks for Smart Mode ("think carefully", "deep answer", etc.). */
        fun detectSmartModePhrase(input: String): Boolean =
            SMART_MODE_PHRASE_REGEX.containsMatchIn(input)

        /** Strips leading Smart Mode trigger phrases so the model sees the clean question. */
        fun stripSmartModePrefix(input: String): String {
            val stripped = Regex(
                """^(?:please\s+)?(?:think\s+carefully|give\s+(?:me\s+)?a\s+deep\s+answer|deep\s+answer|think\s+harder|dhyan\s+se\s+socho)[\s,:\-]*""",
                RegexOption.IGNORE_CASE
            ).replaceFirst(input.trim(), "").trim()
            return if (stripped.isNotBlank()) stripped else input.trim()
        }

        /**
         * Returns true when a prompt likely requests a phone/tool action that requires
         * structured JSON action planning rather than fast token-by-token text streaming.
         */
        fun looksLikeDeviceActionIntent(input: String): Boolean =
            DEVICE_ACTION_INTENT_REGEX.containsMatchIn(input)
    }
}

enum class LocalReplyStyle {
    ENGLISH,
    HINGLISH,
    HINDI
}
