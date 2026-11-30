package com.example.core.reminders

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class FiredReminderEvent(
    val reminderId: String,
    val title: String,
    val firedAtMillis: Long = System.currentTimeMillis()
)

data class SnoozeFollowUpEvent(
    val reminderId: String,
    val title: String,
    val snoozeCount: Int,
    val triggeredAtMillis: Long = System.currentTimeMillis()
)

/**
 * In-process event bus used by [ReminderAlarmReceiver] to alert the open Maya UI
 * so Maya speaks fired reminders aloud and prompts smart follow-ups after repeated snoozes.
 */
object ReminderEventBus {
    private val _firedEvents = MutableSharedFlow<FiredReminderEvent>(extraBufferCapacity = 8)
    val firedEvents: SharedFlow<FiredReminderEvent> = _firedEvents.asSharedFlow()

    private val _snoozeFollowUpEvents = MutableSharedFlow<SnoozeFollowUpEvent>(extraBufferCapacity = 8)
    val snoozeFollowUpEvents: SharedFlow<SnoozeFollowUpEvent> = _snoozeFollowUpEvents.asSharedFlow()

    fun emitFired(reminderId: String, title: String) {
        _firedEvents.tryEmit(FiredReminderEvent(reminderId = reminderId, title = title))
    }

    fun emitSnoozeFollowUp(reminderId: String, title: String, snoozeCount: Int) {
        _snoozeFollowUpEvents.tryEmit(
            SnoozeFollowUpEvent(
                reminderId = reminderId,
                title = title,
                snoozeCount = snoozeCount
            )
        )
    }
}
