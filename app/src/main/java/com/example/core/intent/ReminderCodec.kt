package com.example.core.intent

import org.json.JSONObject

/**
 * Clean representation of a user reminder stored privately inside Maya's encrypted Vault
 * (`itemType = "reminder"`), so reminders automatically benefit from encryption, offline storage,
 * cloud sync, and backup without requiring a database schema migration.
 */
data class MayaReminder(
    val id: String,
    val title: String,
    val timeLabel: String,
    val repeatRule: String = "Once",
    val isDone: Boolean = false,
    val triggerAtMillis: Long = System.currentTimeMillis(),
    val createdAtMillis: Long = System.currentTimeMillis(),
    val syncedToCloud: Boolean = false
)

object ReminderCodec {
    const val ITEM_TYPE_REMINDER = "reminder"

    val REPEAT_OPTIONS = listOf("Once", "Daily", "Weekdays", "Weekly")

    fun encodeBody(timeLabel: String, repeatRule: String, isDone: Boolean): String {
        return JSONObject().apply {
            put("v", 1)
            put("time", timeLabel.trim().ifBlank { "Today" })
            put("repeat", repeatRule.trim().ifBlank { "Once" })
            put("done", isDone)
        }.toString()
    }

    fun decode(
        id: String,
        title: String,
        rawBody: String,
        updatedAtMillis: Long,
        syncedToCloud: Boolean
    ): MayaReminder {
        return try {
            val json = JSONObject(rawBody)
            MayaReminder(
                id = id,
                title = title.ifBlank { "Reminder" },
                timeLabel = json.optString("time", "Today").ifBlank { "Today" },
                repeatRule = json.optString("repeat", "Once").ifBlank { "Once" },
                isDone = json.optBoolean("done", false),
                createdAtMillis = updatedAtMillis,
                syncedToCloud = syncedToCloud
            )
        } catch (_: Exception) {
            MayaReminder(
                id = id,
                title = title.ifBlank { rawBody.take(60).ifBlank { "Reminder" } },
                timeLabel = rawBody.take(40).ifBlank { "Today" },
                repeatRule = "Once",
                isDone = false,
                createdAtMillis = updatedAtMillis,
                syncedToCloud = syncedToCloud
            )
        }
    }
}
