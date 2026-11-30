package com.example.core.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.data.local.AetherDatabase
import com.example.data.local.PreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Reschedules all pending Maya reminders and daily briefing after phone reboot or app update.
 */
class ReminderBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val dao = AetherDatabase.getInstance(context).aetherDao()
                val active = dao.getAllActiveRemindersAcrossUsers()
                val scheduler = ReminderScheduler(context)
                scheduler.rescheduleAll(active)

                val prefs = PreferencesRepository(context).preferences.first()
                if (prefs.dailyBriefingEnabled) {
                    DailyBriefingScheduler(context).schedule(
                        hour = prefs.dailyBriefingHour,
                        minute = prefs.dailyBriefingMinute
                    )
                }
                Log.i(TAG, "Rescheduled ${active.size} active reminder(s) after $action")
            } catch (e: Exception) {
                Log.e(TAG, "Failed to reschedule reminders after $action", e)
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private const val TAG = "MayaReminderBoot"
    }
}
