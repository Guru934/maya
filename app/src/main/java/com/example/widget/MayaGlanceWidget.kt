package com.example.widget

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.Button
import androidx.glance.ButtonDefaults
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.example.MainActivity
import com.example.core.tools.DeviceClockTool
import com.example.data.local.AetherDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Compact Home Screen widget built with Jetpack Glance:
 * shows today's date, battery level, next reminder, and a "Talk to Maya" button.
 */
class MayaGlanceWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = withContext(Dispatchers.IO) {
            val clock = DeviceClockTool.getCurrentDateTime()
            val batteryPercent = readBatteryPercent(context)
            val nextReminder = runCatching {
                AetherDatabase.getInstance(context)
                    .aetherDao()
                    .getAllActiveRemindersAcrossUsers()
                    .firstOrNull()
            }.getOrNull()

            WidgetTodaySnapshot(
                dateLabel = "${clock.dayOfWeek.take(3)}, ${clock.dateFormatted.substringBefore(",")}",
                batteryLabel = if (batteryPercent >= 0) "$batteryPercent% battery" else "",
                nextReminderLine = if (nextReminder != null) {
                    "Next: ${nextReminder.title} (${nextReminder.timeLabel})"
                } else {
                    "No upcoming reminders"
                }
            )
        }

        val talkIntent = Intent(context, MainActivity::class.java).apply {
            action = ACTION_START_LIVE
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openAppIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }

        provideContent {
            GlanceTheme {
                MayaWidgetContent(
                    snapshot = snapshot,
                    talkIntent = talkIntent,
                    openAppIntent = openAppIntent
                )
            }
        }
    }

    private fun readBatteryPercent(context: Context): Int {
        return runCatching {
            val sticky = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = sticky?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = sticky?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (level >= 0 && scale > 0) (level * 100) / scale else -1
        }.getOrDefault(-1)
    }

    companion object {
        const val ACTION_START_LIVE = "com.example.maya.ACTION_START_LIVE"
    }
}

private data class WidgetTodaySnapshot(
    val dateLabel: String,
    val batteryLabel: String,
    val nextReminderLine: String
)

@Composable
private fun MayaWidgetContent(
    snapshot: WidgetTodaySnapshot,
    talkIntent: Intent,
    openAppIntent: Intent
) {
    val bgNavy = ColorProvider(Color(0xFF0B1120))
    val cardBorder = ColorProvider(Color(0xFF152238))
    val cyanAccent = ColorProvider(Color(0xFF22D3EE))
    val textPrimary = ColorProvider(Color(0xFFF1F5F9))
    val textSecondary = ColorProvider(Color(0xFF94A3B8))
    val onCyan = ColorProvider(Color(0xFF04131C))

    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .background(bgNavy)
            .cornerRadius(20.dp)
            .padding(14.dp)
            .clickable(actionStartActivity(openAppIntent)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Maya",
                style = TextStyle(
                    color = cyanAccent,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
            Text(
                text = listOf(snapshot.dateLabel, snapshot.batteryLabel)
                    .filter { it.isNotBlank() }
                    .joinToString(" • "),
                style = TextStyle(
                    color = textSecondary,
                    fontSize = 12.sp
                ),
                maxLines = 1
            )
        }

        Spacer(modifier = GlanceModifier.height(6.dp))

        Text(
            text = snapshot.nextReminderLine,
            style = TextStyle(
                color = textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium
            ),
            maxLines = 1,
            modifier = GlanceModifier
                .fillMaxWidth()
                .background(cardBorder)
                .cornerRadius(10.dp)
                .padding(horizontal = 10.dp, vertical = 6.dp)
        )

        Spacer(modifier = GlanceModifier.height(10.dp))

        Button(
            text = "Talk to Maya",
            onClick = actionStartActivity(talkIntent),
            colors = ButtonDefaults.buttonColors(
                backgroundColor = cyanAccent,
                contentColor = onCyan
            ),
            modifier = GlanceModifier
                .fillMaxWidth()
                .height(38.dp)
        )
    }
}

class MayaGlanceWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = MayaGlanceWidget()
}
