package com.example.ui.assistant

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryAlert
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BatteryFull
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.intent.MayaReminder
import com.example.core.system.BatteryChargeSource
import com.example.core.system.BatteryStatus
import com.example.core.system.BatteryStatusMonitor
import com.example.core.tools.DeviceClockTool
import com.example.data.remote.WorkspaceCalendarEvent
import com.example.ui.theme.MayaDesignTokens
import kotlinx.coroutines.delay

/**
 * Compact live-updating "Today" card shown on Maya's empty Home stage.
 * Automatically listens to Android system battery broadcasts for real-time
 * battery level, charging state, and low-battery alerts, and collapses once
 * the conversation starts.
 */
@Composable
fun HomeTodayCard(
    nextReminder: MayaReminder?,
    nextCalendarEvent: WorkspaceCalendarEvent?,
    onTapTimeOrDate: () -> Unit,
    onTapBattery: () -> Unit,
    onTapReminder: () -> Unit,
    onTapCalendar: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var tickMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(30_000L)
            tickMillis = System.currentTimeMillis()
        }
    }

    val clock = remember(tickMillis) { DeviceClockTool.getCurrentDateTime(tickMillis) }
    val batteryFlow = remember(context) { BatteryStatusMonitor.observe(context) }
    val initialBattery = remember(context) { BatteryStatusMonitor.readCurrent(context) }
    val batteryInfo by batteryFlow.collectAsStateWithLifecycle(initialValue = initialBattery)

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(MayaDesignTokens.CardRadiusLarge),
        modifier = modifier
            .widthIn(max = 520.dp)
            .fillMaxWidth()
            .border(
                1.dp,
                if (batteryInfo.isLowBattery) {
                    MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
                },
                RoundedCornerShape(MayaDesignTokens.CardRadiusLarge)
            )
            .testTag("home_today_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = MayaDesignTokens.Space16, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space8)
        ) {
            // Row 1: Live Time & Date on left, Live Battery Status & Charging State pill on right
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .minimumInteractiveComponentSize()
                        .semantics {
                            contentDescription = "Current time ${clock.timeFormatted}, ${clock.dayOfWeek}, ${clock.dateFormatted}. Tap to ask Maya."
                        }
                        .clickable(role = Role.Button, onClick = onTapTimeOrDate)
                        .padding(vertical = 4.dp)
                        .testTag("today_card_clock")
                ) {
                    Text(
                        text = clock.timeFormatted,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${clock.dayOfWeek}, ${clock.dateFormatted}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (batteryInfo.isAvailable) {
                    Spacer(modifier = Modifier.width(MayaDesignTokens.Space8))
                    BatteryStatusPill(
                        batteryInfo = batteryInfo,
                        onClick = onTapBattery
                    )
                }
            }

            // Live Low-Battery Alert banner (auto-appears on low/critical battery, auto-clears on charge)
            AnimatedVisibility(
                visible = batteryInfo.isLowBattery,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                LowBatteryAlertBanner(
                    batteryInfo = batteryInfo,
                    onClick = onTapBattery
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

            // Row 2: Next reminder (>= 48dp touch target)
            val reminderText = if (nextReminder != null) {
                "${nextReminder.title} · ${nextReminder.timeLabel}"
            } else {
                "No upcoming reminders · Tap to add"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .minimumInteractiveComponentSize()
                    .semantics { contentDescription = "Next reminder: $reminderText" }
                    .clickable(role = Role.Button, onClick = onTapReminder)
                    .padding(vertical = 6.dp)
                    .testTag("today_card_reminder"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.NotificationsActive,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = reminderText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (nextReminder != null) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }

            // Row 3: Next calendar event (shown if Google Calendar is connected with an event)
            if (nextCalendarEvent != null) {
                val calText = buildString {
                    append(nextCalendarEvent.summary)
                    if (nextCalendarEvent.startTime.isNotBlank()) {
                        append(" · ${nextCalendarEvent.startTime}")
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .minimumInteractiveComponentSize()
                        .semantics { contentDescription = "Next calendar event: $calText" }
                        .clickable(role = Role.Button, onClick = onTapCalendar)
                        .padding(vertical = 6.dp)
                        .testTag("today_card_calendar"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarToday,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = calText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun BatteryStatusPill(
    batteryInfo: BatteryStatus,
    onClick: () -> Unit
) {
    val stateLabel = when {
        batteryInfo.isFull -> stringResource(R.string.battery_status_full)
        batteryInfo.isCharging -> when (batteryInfo.chargeSource) {
            BatteryChargeSource.AC -> stringResource(R.string.battery_status_charging_ac)
            BatteryChargeSource.USB -> stringResource(R.string.battery_status_charging_usb)
            BatteryChargeSource.WIRELESS -> stringResource(R.string.battery_status_charging_wireless)
            else -> stringResource(R.string.battery_status_charging)
        }
        batteryInfo.isLowBattery -> stringResource(R.string.battery_status_low)
        else -> stringResource(R.string.battery_status_on_battery)
    }

    val containerColor = when {
        batteryInfo.isLowBattery -> MaterialTheme.colorScheme.errorContainer
        batteryInfo.isCharging -> MaterialTheme.colorScheme.primaryContainer
        else -> MaterialTheme.colorScheme.surfaceVariant
    }

    val iconTint = when {
        batteryInfo.isLowBattery -> MaterialTheme.colorScheme.error
        batteryInfo.isCharging -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.primary
    }

    val primaryTextColor = when {
        batteryInfo.isLowBattery -> MaterialTheme.colorScheme.onErrorContainer
        batteryInfo.isCharging -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }

    val secondaryTextColor = when {
        batteryInfo.isLowBattery -> MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.85f)
        batteryInfo.isCharging -> MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    val icon = when {
        batteryInfo.isLowBattery -> Icons.Rounded.BatteryAlert
        batteryInfo.isCharging -> Icons.Rounded.BatteryChargingFull
        batteryInfo.percent >= 90 -> Icons.Rounded.BatteryFull
        else -> Icons.Rounded.BatteryStd
    }

    val percentText = if (batteryInfo.percent in 0..100) "${batteryInfo.percent}%" else "--%"
    val batteryA11y = buildString {
        if (batteryInfo.percent in 0..100) {
            append("Battery ${batteryInfo.percent} percent, $stateLabel.")
        } else {
            append("Battery status: $stateLabel.")
        }
        append(" Tap for details.")
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
        modifier = Modifier
            .clip(RoundedCornerShape(MayaDesignTokens.CardRadius))
            .then(
                if (batteryInfo.isLowBattery) {
                    Modifier.border(
                        1.dp,
                        MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                        RoundedCornerShape(MayaDesignTokens.CardRadius)
                    )
                } else {
                    Modifier
                }
            )
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) { contentDescription = batteryA11y }
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("today_card_battery")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(20.dp)
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = percentText,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = primaryTextColor,
                    maxLines = 1,
                    softWrap = false
                )
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Medium,
                    color = secondaryTextColor,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("today_card_battery_state")
                )
            }
        }
    }
}

@Composable
private fun LowBatteryAlertBanner(
    batteryInfo: BatteryStatus,
    onClick: () -> Unit
) {
    val title = when {
        batteryInfo.isCriticalBattery && batteryInfo.percent in 0..100 ->
            stringResource(R.string.battery_critical_alert_title, batteryInfo.percent)
        batteryInfo.percent in 0..100 ->
            stringResource(R.string.battery_low_alert_title, batteryInfo.percent)
        else -> stringResource(R.string.battery_low_alert_generic_title)
    }
    val subtitle = if (batteryInfo.isCriticalBattery) {
        stringResource(R.string.battery_critical_alert_subtitle)
    } else {
        stringResource(R.string.battery_low_alert_subtitle)
    }

    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MayaDesignTokens.CardRadius))
            .border(
                1.dp,
                MaterialTheme.colorScheme.error.copy(alpha = 0.45f),
                RoundedCornerShape(MayaDesignTokens.CardRadius)
            )
            .minimumInteractiveComponentSize()
            .semantics(mergeDescendants = true) {
                liveRegion = LiveRegionMode.Polite
                contentDescription = "$title. $subtitle"
            }
            .clickable(role = Role.Button, onClick = onClick)
            .testTag("today_card_low_battery_alert")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.BatteryAlert,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(20.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
