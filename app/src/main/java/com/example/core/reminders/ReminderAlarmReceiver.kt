package com.example.core.reminders

import android.Manifest
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.core.tools.DeviceClockTool
import com.example.core.tools.NaturalDateTimeParser
import com.example.data.local.AetherDatabase
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Handles firing scheduled Maya reminders and notification action buttons (Done & Snooze 10 min).
 */
class ReminderAlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        val reminderId = intent.getStringExtra(EXTRA_REMINDER_ID).orEmpty()
        if (reminderId.isBlank()) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AetherDatabase.getInstance(context).aetherDao()
                val prefs = runCatching { PreferencesRepository(context).preferences.first() }.getOrNull()
                val scheduler = ReminderScheduler(context)
                val notifId = ReminderScheduler.notificationIdFor(reminderId)
                val notifManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager

                when (action) {
                    ACTION_FIRE -> {
                        val entity = dao.getScheduledReminderById(reminderId)
                        val title = entity?.title?.takeIf { it.isNotBlank() }
                            ?: intent.getStringExtra(EXTRA_REMINDER_TITLE).orEmpty().ifBlank { "Reminder" }
                        val repeatRule = entity?.repeatRule
                            ?: intent.getStringExtra(EXTRA_REMINDER_REPEAT).orEmpty().ifBlank { "Once" }

                        if (entity != null && entity.isDone) return@launch

                        val isQuiet = prefs != null && QuietHoursHelper.isQuietTimeNow(prefs)
                        if (!isQuiet) {
                            // Show Android notification with Done & Snooze buttons
                            showReminderNotification(context, reminderId, title, notifId)

                            // Notify open Maya app so Maya speaks the reminder aloud
                            ReminderEventBus.emitFired(reminderId, title)
                        } else {
                            Log.i(TAG, "Muted reminder notification during sleep-time quiet hours: $title")
                        }

                        // If repeating, schedule next occurrence automatically
                        if (entity != null) {
                            val nextTrigger = NaturalDateTimeParser.computeNextRepeatMillis(
                                currentTriggerMillis = maxOf(entity.triggerAtMillis, System.currentTimeMillis()),
                                repeatRule = repeatRule
                            )
                            if (nextTrigger != null) {
                                val nextLabel = DeviceClockTool.formatDateTimeLabel(nextTrigger)
                                dao.updateReminderSchedule(entity.id, nextTrigger, nextLabel)
                                scheduler.schedule(
                                    entity.copy(
                                        triggerAtMillis = nextTrigger,
                                        timeLabel = nextLabel,
                                        isDone = false
                                    )
                                )
                            }
                        }
                    }

                    ACTION_DONE -> {
                        dao.updateReminderDone(reminderId, true)
                        scheduler.cancel(reminderId)
                        notifManager?.cancel(notifId)
                    }

                    ACTION_SNOOZE -> {
                        val snoozeMinutes = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, DEFAULT_SNOOZE_MINUTES)
                        val newTrigger = System.currentTimeMillis() + snoozeMinutes * 60_000L
                        val newLabel = DeviceClockTool.formatDateTimeLabel(newTrigger)
                        dao.recordReminderSnooze(reminderId, newTrigger, newLabel)
                        val updated = dao.getScheduledReminderById(reminderId)
                        if (updated != null) {
                            scheduler.schedule(updated)
                            if (updated.snoozeCount >= SMART_SNOOZE_THRESHOLD) {
                                ReminderEventBus.emitSnoozeFollowUp(
                                    reminderId = updated.id,
                                    title = updated.title,
                                    snoozeCount = updated.snoozeCount
                                )
                                val isQuiet = prefs != null && QuietHoursHelper.isQuietTimeNow(prefs)
                                if (!isQuiet) {
                                    showSnoozeFollowUpNotification(
                                        context = context,
                                        reminderId = updated.id,
                                        title = updated.title,
                                        snoozeCount = updated.snoozeCount,
                                        notifId = notifId + 50
                                    )
                                }
                            }
                        }
                        notifManager?.cancel(notifId)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error handling reminder broadcast ($action)", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    private fun showReminderNotification(
        context: Context,
        reminderId: String,
        title: String,
        notifId: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val scheduler = ReminderScheduler(context)
        scheduler.ensureNotificationChannel()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId + 1,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_DONE
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val donePending = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozeIntent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_SNOOZE
            putExtra(EXTRA_REMINDER_ID, reminderId)
            putExtra(EXTRA_SNOOZE_MINUTES, DEFAULT_SNOOZE_MINUTES)
        }
        val snoozePending = PendingIntent.getBroadcast(
            context,
            notifId + 3,
            snoozeIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val talkIntent = Intent(context, MainActivity::class.java).apply {
            action = com.example.service.MayaHandsFreeService.ACTION_START_LIVE_FROM_NOTIFICATION
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val talkPending = PendingIntent.getActivity(
            context,
            notifId + 4,
            talkIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Maya Reminder")
            .setContentText(title)
            .setStyle(NotificationCompat.BigTextStyle().bigText(title))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, "Done", donePending)
            .addAction(0, "Snooze 10m", snoozePending)
            .addAction(0, "Talk to Maya", talkPending)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(notifId, notification)
    }

    private fun showSnoozeFollowUpNotification(
        context: Context,
        reminderId: String,
        title: String,
        snoozeCount: Int,
        notifId: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return
        }

        val scheduler = ReminderScheduler(context)
        scheduler.ensureNotificationChannel()

        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            context,
            notifId + 1,
            openAppIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val doneIntent = Intent(context, ReminderAlarmReceiver::class.java).apply {
            action = ACTION_DONE
            putExtra(EXTRA_REMINDER_ID, reminderId)
        }
        val donePending = PendingIntent.getBroadcast(
            context,
            notifId + 2,
            doneIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val body = "You snoozed \"$title\" $snoozeCount times. Tap to reschedule or mark done."
        val notification = NotificationCompat.Builder(context, ReminderScheduler.CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Reschedule this reminder?")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(openPending)
            .addAction(0, "Delete / Done", donePending)
            .build()

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        manager?.notify(notifId, notification)
    }

    companion object {
        private const val TAG = "MayaReminderReceiver"
        const val ACTION_FIRE = "com.example.maya.ACTION_REMINDER_FIRE"
        const val ACTION_DONE = "com.example.maya.ACTION_REMINDER_DONE"
        const val ACTION_SNOOZE = "com.example.maya.ACTION_REMINDER_SNOOZE"
        const val EXTRA_REMINDER_ID = "extra_reminder_id"
        const val EXTRA_REMINDER_TITLE = "extra_reminder_title"
        const val EXTRA_REMINDER_REPEAT = "extra_reminder_repeat"
        const val EXTRA_SNOOZE_MINUTES = "extra_snooze_minutes"
        const val DEFAULT_SNOOZE_MINUTES = 10
        const val SMART_SNOOZE_THRESHOLD = 3
    }
}
