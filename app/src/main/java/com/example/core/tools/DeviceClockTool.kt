package com.example.core.tools

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class DateTimeSnapshot(
    val epochMillis: Long,
    val timeFormatted: String,
    val dateFormatted: String,
    val dayOfWeek: String,
    val iso8601: String,
    val timeZoneId: String,
    val timeZoneDisplay: String,
    val spokenEnglish: String,
    val spokenHindi: String,
    val modelContextLine: String
)

/**
 * Authoritative on-device clock reader for Maya.
 * Always reads real system time and timezone — never guesses from the LLM.
 */
object DeviceClockTool {

    fun getCurrentDateTime(
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): DateTimeSnapshot {
        val date = Date(nowMillis)
        val enLocale = Locale.US
        val hiLocale = Locale("hi", "IN")

        fun fmt(pattern: String, locale: Locale): String =
            SimpleDateFormat(pattern, locale).apply { this.timeZone = timeZone }.format(date)

        val timeFormatted = fmt("h:mm a", enLocale)
        val dateFormatted = fmt("MMMM d, yyyy", enLocale)
        val dayOfWeek = fmt("EEEE", enLocale)
        val iso8601 = fmt("yyyy-MM-dd'T'HH:mm:ssXXX", enLocale)
        val tzShort = timeZone.getDisplayName(timeZone.inDaylightTime(date), TimeZone.SHORT, enLocale)
        val tzDisplay = "${timeZone.id} ($tzShort)"

        val hiDay = fmt("EEEE", hiLocale)
        val hiDate = fmt("d MMMM yyyy", hiLocale)
        val hiTime = fmt("h:mm a", enLocale)

        val spokenEnglish = "It's $timeFormatted on $dayOfWeek, $dateFormatted ($tzShort)."
        val spokenHindi = "अभी $hiTime बजे हैं। आज $hiDay, $hiDate है।"
        val modelContextLine =
            "Current device date & time: $dayOfWeek, $dateFormatted, $timeFormatted ($tzDisplay, ISO: $iso8601). Use this exact clock to resolve relative dates like today, tomorrow, next Monday, or in 2 hours."

        return DateTimeSnapshot(
            epochMillis = nowMillis,
            timeFormatted = timeFormatted,
            dateFormatted = dateFormatted,
            dayOfWeek = dayOfWeek,
            iso8601 = iso8601,
            timeZoneId = timeZone.id,
            timeZoneDisplay = tzDisplay,
            spokenEnglish = spokenEnglish,
            spokenHindi = spokenHindi,
            modelContextLine = modelContextLine
        )
    }

    fun formatDateTimeLabel(
        triggerAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val nowCal = java.util.Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        val targetCal = java.util.Calendar.getInstance(timeZone).apply { timeInMillis = triggerAtMillis }
        val timePart = SimpleDateFormat("h:mm a", Locale.US).apply {
            this.timeZone = timeZone
        }.format(Date(triggerAtMillis))

        val sameYear = nowCal.get(java.util.Calendar.YEAR) == targetCal.get(java.util.Calendar.YEAR)
        val dayDiff = if (sameYear) {
            targetCal.get(java.util.Calendar.DAY_OF_YEAR) - nowCal.get(java.util.Calendar.DAY_OF_YEAR)
        } else {
            999
        }
        return when (dayDiff) {
            0 -> "Today, $timePart"
            1 -> "Tomorrow, $timePart"
            else -> {
                val datePart = SimpleDateFormat("EEE, MMM d", Locale.US).apply {
                    this.timeZone = timeZone
                }.format(Date(triggerAtMillis))
                "$datePart, $timePart"
            }
        }
    }
}
