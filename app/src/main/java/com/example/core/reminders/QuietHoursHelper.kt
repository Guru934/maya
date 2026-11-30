package com.example.core.reminders

import com.example.data.local.UserPrivacyPreferences
import java.util.Calendar
import java.util.Locale

/**
 * Sleep-time quiet hours helper.
 * Supports overnight windows (e.g. 22:00 to 07:00) and same-day windows (e.g. 13:00 to 15:00).
 */
object QuietHoursHelper {

    fun isQuietTimeNow(
        enabled: Boolean,
        startHour: Int,
        endHour: Int,
        currentHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Boolean {
        if (!enabled) return false
        val start = startHour.coerceIn(0, 23)
        val end = endHour.coerceIn(0, 23)
        val now = currentHour.coerceIn(0, 23)
        if (start == end) return false
        return if (start < end) {
            now in start until end
        } else {
            now >= start || now < end
        }
    }

    fun isQuietTimeNow(
        prefs: UserPrivacyPreferences,
        currentHour: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
    ): Boolean = isQuietTimeNow(
        enabled = prefs.quietHoursEnabled,
        startHour = prefs.quietHoursStartHour,
        endHour = prefs.quietHoursEndHour,
        currentHour = currentHour
    )

    fun formatHour(hour24: Int, minute: Int = 0): String {
        val h = hour24.coerceIn(0, 23)
        val m = minute.coerceIn(0, 59)
        val amPm = if (h < 12) "AM" else "PM"
        val h12 = when {
            h == 0 -> 12
            h > 12 -> h - 12
            else -> h
        }
        return if (m == 0) "$h12:00 $amPm" else String.format(Locale.US, "%d:%02d %s", h12, m, amPm)
    }
}
