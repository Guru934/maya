package com.example.core.reminders

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.local.ScheduledReminderEntity

data class ReminderScheduleStatus(
    val scheduled: Boolean,
    val usedExactAlarm: Boolean,
    val needsNotificationPermission: Boolean,
    val needsExactAlarmPermission: Boolean = false
)

/**
 * Schedules and cancels real Android AlarmManager reminders for Maya.
 * Uses exact alarms (`setExactAndAllowWhileIdle`) when permitted and automatically falls back
 * to `setAndAllowWhileIdle` if exact alarm permission is denied by the user/OS.
 */
class ReminderScheduler(private val context: Context) {

    fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Maya Reminders",
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = "Scheduled reminders from Maya"
                    enableVibration(true)
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun canUseExactAlarms(): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return false
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun schedule(reminder: ScheduledReminderEntity): ReminderScheduleStatus {
        ensureNotificationChannel()
        val needsExact = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !canUseExactAlarms()
        if (reminder.isDone) {
            cancel(reminder.id)
            return ReminderScheduleStatus(
                scheduled = false,
                usedExactAlarm = false,
                needsNotificationPermission = !hasNotificationPermission(),
                needsExactAlarmPermission = false
            )
        }

        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            ?: return ReminderScheduleStatus(
                scheduled = false,
                usedExactAlarm = false,
                needsNotificationPermission = !hasNotificationPermission(),
                needsExactAlarmPermission = needsExact
            )

        val pendingIntent = buildFirePendingIntent(reminder.id, reminder.title, reminder.repeatRule)
        val triggerAt = reminder.triggerAtMillis.coerceAtLeast(System.currentTimeMillis() + 5_000L)

        val exactAllowed = canUseExactAlarms()
        var usedExact = false
        try {
            if (exactAllowed) {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
                usedExact = true
            } else {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
        } catch (se: SecurityException) {
            Log.w(TAG, "Exact alarm denied by system, falling back to inexact alarm", se)
            runCatching {
                alarmManager.setAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerAt,
                    pendingIntent
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to schedule reminder alarm", e)
            return ReminderScheduleStatus(
                scheduled = false,
                usedExactAlarm = false,
                needsNotificationPermission = !hasNotificationPermission(),
                needsExactAlarmPermission = needsExact
            )
        }

        return ReminderScheduleStatus(
            scheduled = true,
            usedExactAlarm = usedExact,
            needsNotificationPermission = !hasNotificationPermission(),
            needsExactAlarmPermission = needsExact || !usedExact
        )
    }

    fun cancel(reminderId: String) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = buildFirePendingIntent(reminderId, "", "Once")
        runCatching { alarmManager.cancel(pi) }
        val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        runCatching { notifManager?.cancel(notificationIdFor(reminderId)) }
    }

    fun rescheduleAll(reminders: List<ScheduledReminderEntity>) {
        ensureNotificationChannel()
        reminders.filter { !it.isDone }.forEach { schedule(it) }
    }

    private fun buildFirePendingIntent(
        reminderId: String,
        title: String,
        repeatRule: String
    ): PendingIntent {
        val intent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ReminderAlarmReceiver.ACTION_FIRE
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_ID, reminderId)
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_TITLE, title)
            putExtra(ReminderAlarmReceiver.EXTRA_REMINDER_REPEAT, repeatRule)
        }
        return PendingIntent.getBroadcast(
            context,
            notificationIdFor(reminderId),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val TAG = "MayaReminderScheduler"
        const val CHANNEL_ID = "maya_reminders"

        fun notificationIdFor(reminderId: String): Int =
            (reminderId.hashCode() and 0x7fffffff).coerceAtLeast(1000)
    }
}
