package com.example.core.tools

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class ParsedReminderSchedule(
    val triggerAtMillis: Long,
    val formattedTimeLabel: String,
    val repeatRule: String
)

data class ParsedNaturalReminder(
    val title: String,
    val schedule: ParsedReminderSchedule
)

/**
 * Deterministic bilingual (English, Hindi & Hinglish) natural-language date/time parser
 * for real scheduled reminders.
 *
 * Handles:
 * - Relative offsets: "in 20 minutes", "in 2 hours", "20 minute baad", "2 ghante baad"
 * - Times of day: "at 9pm", "9:30 am", "subah 7 baje", "sham 6 baje", "raat 9 baje", "dopahar 2 baje"
 * - Relative days: "today", "aaj", "tomorrow", "kal", "day after tomorrow", "parso"
 * - Recurring rules: "every Monday 10am", "daily 8am", "every weekday 9am", "har roz subah 7 baje"
 * - ISO-8601 strings from Gemini Live/Chat function calls ("2026-11-27T21:00" or "2026-11-27 21:00")
 */
object NaturalDateTimeParser {

    private val DAY_NAME_TO_CALENDAR = mapOf(
        "sunday" to Calendar.SUNDAY, "sun" to Calendar.SUNDAY, "ravivar" to Calendar.SUNDAY, "रविवार" to Calendar.SUNDAY,
        "monday" to Calendar.MONDAY, "mon" to Calendar.MONDAY, "somvar" to Calendar.MONDAY, "सोमवार" to Calendar.MONDAY,
        "tuesday" to Calendar.TUESDAY, "tue" to Calendar.TUESDAY, "mangalvar" to Calendar.TUESDAY, "मंगलवार" to Calendar.TUESDAY,
        "wednesday" to Calendar.WEDNESDAY, "wed" to Calendar.WEDNESDAY, "budhvar" to Calendar.WEDNESDAY, "बुधवार" to Calendar.WEDNESDAY,
        "thursday" to Calendar.THURSDAY, "thu" to Calendar.THURSDAY, "guruvar" to Calendar.THURSDAY, "गुरुवार" to Calendar.THURSDAY,
        "friday" to Calendar.FRIDAY, "fri" to Calendar.FRIDAY, "shukravar" to Calendar.FRIDAY, "शुक्रवार" to Calendar.FRIDAY,
        "saturday" to Calendar.SATURDAY, "sat" to Calendar.SATURDAY, "shanivar" to Calendar.SATURDAY, "शनिवार" to Calendar.SATURDAY
    )

    private val CALENDAR_TO_DAY_NAME = mapOf(
        Calendar.SUNDAY to "Sunday",
        Calendar.MONDAY to "Monday",
        Calendar.TUESDAY to "Tuesday",
        Calendar.WEDNESDAY to "Wednesday",
        Calendar.THURSDAY to "Thursday",
        Calendar.FRIDAY to "Friday",
        Calendar.SATURDAY to "Saturday"
    )

    fun parseSchedule(
        rawDateTime: String,
        explicitRepeat: String = "",
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): ParsedReminderSchedule {
        val text = rawDateTime.trim()
        val lower = text.lowercase(Locale.US)
        val repeatRule = normalizeRepeatRule(explicitRepeat.ifBlank { inferRepeatRule(lower) })

        // 1. ISO-8601 or YYYY-MM-DD HH:mm
        parseIsoDateTime(text, timeZone)?.let { isoMillis ->
            val safeMillis = if (isoMillis <= nowMillis) nowMillis + 60_000L else isoMillis
            return ParsedReminderSchedule(
                triggerAtMillis = safeMillis,
                formattedTimeLabel = DeviceClockTool.formatDateTimeLabel(safeMillis, nowMillis, timeZone),
                repeatRule = repeatRule
            )
        }

        // 2. Relative duration: "in 20 minutes", "in 2 hours", "20 minute baad", "1 ghante mein"
        val relativeEn = Regex(
            """\b(?:in|after)\s+(\d+)\s*(hours?|hrs?|h|minutes?|mins?|m|seconds?|secs?)\b""",
            RegexOption.IGNORE_CASE
        ).find(text)
        val relativeHi = Regex(
            """\b(\d+)\s*(घंटे|घंटा|ghante|ghanta|hours?|hrs?|मिनट|minute|minutes?|mins?)\s*(?:बाद|में|baad|mein|me)\b""",
            RegexOption.IGNORE_CASE
        ).find(text)

        val relMatch = relativeEn ?: relativeHi
        if (relMatch != null) {
            val amount = relMatch.groupValues[1].toLongOrNull()?.coerceAtLeast(1L) ?: 10L
            val unit = relMatch.groupValues[2].lowercase(Locale.US)
            val deltaMillis = when {
                unit.startsWith("h") || unit.startsWith("घंट") || unit.startsWith("ghant") -> amount * 3_600_000L
                unit.startsWith("s") -> amount * 1_000L
                else -> amount * 60_000L
            }
            val trigger = nowMillis + deltaMillis
            return ParsedReminderSchedule(
                triggerAtMillis = trigger,
                formattedTimeLabel = DeviceClockTool.formatDateTimeLabel(trigger, nowMillis, timeZone),
                repeatRule = repeatRule
            )
        }

        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        var dayExplicitlySet = false
        when {
            lower.contains("day after tomorrow") || lower.contains("parso") || lower.contains("परसों") -> {
                cal.add(Calendar.DAY_OF_YEAR, 2)
                dayExplicitlySet = true
            }
            lower.contains("tomorrow") || Regex("""\bkal\b""").containsMatchIn(lower) || lower.contains("कल") -> {
                cal.add(Calendar.DAY_OF_YEAR, 1)
                dayExplicitlySet = true
            }
            lower.contains("today") || Regex("""\baaj\b""").containsMatchIn(lower) || lower.contains("आज") -> {
                dayExplicitlySet = true
            }
        }

        // Day of week detection (e.g., "every Monday 10am", "next Friday 3pm", "somvar")
        var requestedDayOfWeek: Int? = null
        for ((key, calDay) in DAY_NAME_TO_CALENDAR) {
            if (Regex("""(?<!\p{L})${Regex.escape(key)}(?!\p{L})""", RegexOption.IGNORE_CASE).containsMatchIn(lower)) {
                requestedDayOfWeek = calDay
                break
            }
        }

        // Time of day extraction
        val parsedTime = extractHourMinute(lower)
        val hour = parsedTime?.first ?: when {
            lower.contains("morning") || lower.contains("subah") || lower.contains("सुबह") -> 8
            lower.contains("afternoon") || lower.contains("dopahar") || lower.contains("दोपहर") -> 14
            lower.contains("evening") || lower.contains("sham") || lower.contains("shaam") || lower.contains("शाम") -> 18
            lower.contains("night") || lower.contains("raat") || lower.contains("रात") -> 21
            else -> {
                // Default 1 hour from now if no time specified at all
                val fallback = nowMillis + 3_600_000L
                return ParsedReminderSchedule(
                    triggerAtMillis = fallback,
                    formattedTimeLabel = DeviceClockTool.formatDateTimeLabel(fallback, nowMillis, timeZone),
                    repeatRule = repeatRule
                )
            }
        }
        val minute = parsedTime?.second ?: 0

        cal.set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
        cal.set(Calendar.MINUTE, minute.coerceIn(0, 59))

        if (requestedDayOfWeek != null) {
            val currentDow = cal.get(Calendar.DAY_OF_WEEK)
            var daysUntil = (requestedDayOfWeek - currentDow + 7) % 7
            if (daysUntil == 0 && (lower.contains("next ") || cal.timeInMillis <= nowMillis)) {
                daysUntil = 7
            }
            cal.add(Calendar.DAY_OF_YEAR, daysUntil)
        } else if (!dayExplicitlySet && cal.timeInMillis <= nowMillis) {
            // If user said "9pm" and it's already past 9pm today, schedule for tomorrow 9pm
            cal.add(Calendar.DAY_OF_YEAR, 1)
        } else if (dayExplicitlySet && cal.timeInMillis <= nowMillis) {
            // Even if "today" was said, don't schedule in the past
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        val finalRepeat = if (requestedDayOfWeek != null && (lower.contains("every ") || lower.contains("har ") || lower.contains("हर "))) {
            "Weekly (${CALENDAR_TO_DAY_NAME[requestedDayOfWeek]})"
        } else {
            repeatRule
        }

        return ParsedReminderSchedule(
            triggerAtMillis = cal.timeInMillis,
            formattedTimeLabel = DeviceClockTool.formatDateTimeLabel(cal.timeInMillis, nowMillis, timeZone),
            repeatRule = finalRepeat
        )
    }

    /**
     * Parses a full natural-language utterance like:
     * - "remind me to take medicine at 9pm"
     * - "kal subah 7 baje yaad dilana medicine lena hai"
     * - "in 20 minutes remind me to call mom"
     * - "every Monday 10am standup meeting"
     */
    fun parseNaturalUtterance(
        utterance: String,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): ParsedNaturalReminder? {
        val raw = utterance.trim()
        if (raw.isBlank()) return null

        val lower = raw.lowercase(Locale.US)
        val isListQuery = lower.contains("dikhao") ||
            lower.contains("batao") ||
            lower.contains("दिखाओ") ||
            lower.contains("बताओ") ||
            lower.startsWith("show ") ||
            lower.startsWith("list ") ||
            lower.startsWith("check ") ||
            lower.startsWith("read ") ||
            lower.startsWith("what are ")
        if (isListQuery) return null

        val hasReminderCue = lower.contains("remind") ||
            lower.contains("reminder") ||
            lower.contains("yaad dilana") ||
            lower.contains("yaad dila") ||
            lower.contains("याद दिला") ||
            lower.contains("रिमाइंडर")
        if (!hasReminderCue) return null

        val schedule = parseSchedule(rawDateTime = raw, nowMillis = nowMillis, timeZone = timeZone)

        // Strip reminder boilerplate and time/schedule phrases to extract clean task title
        var title = raw
            .replace(Regex("""^(?:hey\s+maya|ok\s+maya|maya|please)[\s,]+""", RegexOption.IGNORE_CASE), "")
            .replace(Regex("""\b(?:in|after)\s+\d+\s*(?:hours?|hrs?|minutes?|mins?|seconds?|secs?)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b\d+\s*(?:घंटे|घंटा|ghante|ghanta|मिनट|minute|minutes?|mins?)\s*(?:बाद|में|baad|mein|me)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b(?:please\s+)?(?:remind\s+me(?:\s+to|\s+about|\s+for)?|set\s+(?:a\s+)?reminder(?:\s+to|\s+for)?|add\s+(?:a\s+)?reminder(?:\s+to|\s+for)?)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""(?:मुझे\s+|mujhe\s+)?(?:याद\s+दिलाना|याद\s+दिला\s+देना|याद\s+दिलाओ|रिमाइंडर\s+लगाओ|yaad\s+dilana|yaad\s+dila\s+dena|yaad\s+dilao|reminder\s+laga(?:o|na))(?:\s+(?:ki|कि|to))?""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b(?:every\s+(?:day|weekday|week|monday|tuesday|wednesday|thursday|friday|saturday|sunday|mon|tue|wed|thu|fri|sat|sun)|daily|weekly|weekdays|har\s+roz|rozana|हर\s+रोज़?|रोज़ाना)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b(?:at|on|by|for)?\s*\d{1,2}(?::\d{2})?\s*(?:a\.?m\.?|p\.?m\.?|baje|बजे)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b(?:day\s+after\s+tomorrow|tomorrow|today|next\s+\w+|kal|aaj|parso|subah|shaam|sham|raat|dopahar|morning|afternoon|evening|night|कल|आज|परसों|सुबह|शाम|रात|दोपहर)\b""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\b(?:at|on|by|to|for|ki|ka|ke|ko)\s*$""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""^(?:to|about|for|that|ki|कि|का|की|के)\s+""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim(' ', ',', '.', ':', '-', '"', '\'')

        if (title.length < 2) {
            title = "Reminder"
        }
        title = title.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }

        return ParsedNaturalReminder(title = title, schedule = schedule)
    }

    fun computeNextRepeatMillis(
        currentTriggerMillis: Long,
        repeatRule: String,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val rule = repeatRule.trim().lowercase(Locale.US)
        if (rule.isBlank() || rule == "once" || rule == "none") return null
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = currentTriggerMillis }
        when {
            rule.startsWith("daily") || rule.contains("every day") -> cal.add(Calendar.DAY_OF_YEAR, 1)
            rule.startsWith("weekday") -> {
                do {
                    cal.add(Calendar.DAY_OF_YEAR, 1)
                } while (cal.get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || cal.get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY)
            }
            rule.startsWith("weekly") -> cal.add(Calendar.WEEK_OF_YEAR, 1)
            rule.startsWith("monthly") -> cal.add(Calendar.MONTH, 1)
            else -> return null
        }
        return cal.timeInMillis
    }

    private fun extractHourMinute(lower: String): Pair<Int, Int>? {
        val isMorningHint = lower.contains("subah") || lower.contains("morning") || lower.contains("सुबह")
        val isEveningHint = lower.contains("sham") || lower.contains("shaam") || lower.contains("evening") || lower.contains("शाम") ||
            lower.contains("raat") || lower.contains("night") || lower.contains("रात") ||
            lower.contains("dopahar") || lower.contains("afternoon") || lower.contains("दोपहर")

        // Matches "9pm", "9:30 pm", "7 baje", "7:15 बजे", "at 18:30"
        val explicitAmPmOrBaje = Regex(
            """\b(\d{1,2})(?::(\d{2}))?\s*(a\.?m\.?|p\.?m\.?|baje|बजे)\b""",
            RegexOption.IGNORE_CASE
        ).find(lower)
        if (explicitAmPmOrBaje != null) {
            var h = explicitAmPmOrBaje.groupValues[1].toIntOrNull() ?: return null
            val m = explicitAmPmOrBaje.groupValues[2].toIntOrNull() ?: 0
            val suffix = explicitAmPmOrBaje.groupValues[3].replace(".", "").lowercase(Locale.US)
            when {
                suffix == "pm" && h in 1..11 -> h += 12
                suffix == "am" && h == 12 -> h = 0
                suffix == "baje" || suffix == "बजे" -> {
                    if (isEveningHint && h in 1..11) h += 12
                    else if (isMorningHint && h == 12) h = 0
                }
            }
            return h.coerceIn(0, 23) to m.coerceIn(0, 59)
        }

        // Matches "at 21:00" or "at 8:30"
        val colonTime = Regex("""\b(\d{1,2}):(\d{2})\b""").find(lower)
        if (colonTime != null) {
            var h = colonTime.groupValues[1].toIntOrNull() ?: return null
            val m = colonTime.groupValues[2].toIntOrNull() ?: 0
            if (isEveningHint && h in 1..11) h += 12
            return h.coerceIn(0, 23) to m.coerceIn(0, 59)
        }

        // Matches "at 9"
        val atHour = Regex("""\bat\s+(\d{1,2})\b""").find(lower)
        if (atHour != null) {
            var h = atHour.groupValues[1].toIntOrNull() ?: return null
            if (isEveningHint && h in 1..11) h += 12
            return h.coerceIn(0, 23) to 0
        }

        return null
    }

    private fun parseIsoDateTime(text: String, timeZone: TimeZone): Long? {
        val patterns = listOf(
            "yyyy-MM-dd'T'HH:mm:ssXXX",
            "yyyy-MM-dd'T'HH:mm:ss",
            "yyyy-MM-dd'T'HH:mm",
            "yyyy-MM-dd HH:mm:ss",
            "yyyy-MM-dd HH:mm"
        )
        for (pattern in patterns) {
            try {
                val sdf = SimpleDateFormat(pattern, Locale.US).apply {
                    this.timeZone = timeZone
                    isLenient = false
                }
                val parsed = sdf.parse(text.trim())
                if (parsed != null) return parsed.time
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun inferRepeatRule(lower: String): String = when {
        lower.contains("every day") || lower.contains("daily") || lower.contains("har roz") || lower.contains("rozana") || lower.contains("हर रोज") -> "Daily"
        lower.contains("weekday") -> "Weekdays"
        lower.contains("every week") || lower.contains("weekly") -> "Weekly"
        lower.contains("every month") || lower.contains("monthly") -> "Monthly"
        lower.contains("every ") -> {
            val matchedDay = DAY_NAME_TO_CALENDAR.entries.firstOrNull { (k, _) ->
                lower.contains("every $k")
            }?.value
            if (matchedDay != null) "Weekly (${CALENDAR_TO_DAY_NAME[matchedDay]})" else "Once"
        }
        else -> "Once"
    }

    fun normalizeRepeatRule(raw: String): String {
        val r = raw.trim()
        if (r.isBlank() || r.equals("none", ignoreCase = true) || r.equals("once", ignoreCase = true)) {
            return "Once"
        }
        val lower = r.lowercase(Locale.US)
        return when {
            lower == "daily" || lower == "every day" -> "Daily"
            lower.startsWith("weekday") -> "Weekdays"
            lower == "weekly" || lower == "every week" -> "Weekly"
            lower == "monthly" || lower == "every month" -> "Monthly"
            else -> r.replaceFirstChar { it.uppercase() }
        }
    }
}
