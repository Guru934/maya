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
import com.example.data.local.AetherDatabase
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Fires Maya's optional daily morning briefing notification (date + reminders summary).
 * Tapping the notification opens Maya and speaks the full briefing (including weather & calendar).
 */
class DailyBriefingReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != DailyBriefingScheduler.ACTION_DAILY_BRIEFING) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val prefs = PreferencesRepository(context).preferences.first()
                if (!prefs.dailyBriefingEnabled) return@launch

                val scheduler = DailyBriefingScheduler(context)
                // Automatically reschedule for tomorrow at the same chosen time
                scheduler.schedule(prefs.dailyBriefingHour, prefs.dailyBriefingMinute)

                // Respect sleep-time quiet hours
                if (QuietHoursHelper.isQuietTimeNow(prefs)) {
                    Log.i(TAG, "Skipping daily briefing notification during quiet hours")
                    return@launch
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val granted = ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!granted) return@launch
                }

                scheduler.ensureNotificationChannel()
                val activeReminders = AetherDatabase.getInstance(context)
                    .aetherDao()
                    .getAllActiveRemindersAcrossUsers()
                val clock = DeviceClockTool.getCurrentDateTime()

                val summaryText = buildString {
                    append("${clock.dayOfWeek}, ${clock.dateFormatted}.")
                    if (activeReminders.isEmpty()) {
                        append(" No pending reminders — tap to hear weather & calendar.")
                    } else {
                        val preview = activeReminders.take(2).joinToString(", ") { it.title }
                        append(" ${activeReminders.size} reminder(s): $preview. Tap for Maya to read your full briefing.")
                    }
                }

                val openIntent = Intent(context, MainActivity::class.java).apply {
                    action = DailyBriefingScheduler.ACTION_SPEAK_BRIEFING
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                }
                val contentPending = PendingIntent.getActivity(
                    context,
                    DailyBriefingScheduler.NOTIFICATION_ID + 1,
                    openIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val notification = NotificationCompat.Builder(context, DailyBriefingScheduler.CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("Good morning from Maya")
                    .setContentText(summaryText)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(summaryText))
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setAutoCancel(true)
                    .setContentIntent(contentPending)
                    .build()

                val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                manager?.notify(DailyBriefingScheduler.NOTIFICATION_ID, notification)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to post daily briefing notification", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "MayaBriefingReceiver"
    }
}
