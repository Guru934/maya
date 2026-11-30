package com.example.core

import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Looper
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.example.core.system.BatteryChargeSource
import com.example.core.system.BatteryStatus
import com.example.core.system.BatteryStatusMonitor
import com.example.ui.assistant.HomeTodayCard
import com.example.ui.theme.AetherTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp")
class BatteryStatusMonitorTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun batteryStatusMonitor_parsesPercentageChargingSourcesAndLowAlerts() {
        val acCharging = BatteryStatusMonitor.parseBatteryChangedIntent(
            Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 64)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
                putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC)
            }
        )
        assertEquals(64, acCharging.percent)
        assertTrue(acCharging.isCharging)
        assertEquals(BatteryChargeSource.AC, acCharging.chargeSource)
        assertFalse(acCharging.isLowBattery)

        val usbLowClearedByCharging = BatteryStatusMonitor.reduceBroadcast(
            previous = BatteryStatus(percent = 12, isCharging = false, isSystemBatteryLow = true),
            intent = Intent(Intent.ACTION_POWER_CONNECTED)
        )
        assertTrue(usbLowClearedByCharging.isCharging)
        assertFalse(usbLowClearedByCharging.isLowBattery)

        val lowBroadcast = BatteryStatusMonitor.reduceBroadcast(
            previous = BatteryStatus(percent = 25, isCharging = false, isSystemBatteryLow = false),
            intent = Intent(Intent.ACTION_BATTERY_LOW)
        )
        assertTrue(lowBroadcast.isLowBattery)

        val okayBroadcast = BatteryStatusMonitor.reduceBroadcast(
            previous = lowBroadcast,
            intent = Intent(Intent.ACTION_BATTERY_OKAY)
        )
        assertFalse(okayBroadcast.isLowBattery)

        val critical = BatteryStatusMonitor.parseBatteryChangedIntent(
            Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 8)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
                putExtra(BatteryManager.EXTRA_PLUGGED, 0)
            }
        )
        assertTrue(critical.isLowBattery)
        assertTrue(critical.isCriticalBattery)
    }

    @Test
    fun batteryStatusMonitor_liveFlowReactsToSystemBroadcastsAndUnregistersCleanly() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val collected = mutableListOf<BatteryStatus>()
        val job = launch {
            BatteryStatusMonitor.observe(context).collect { collected.add(it) }
        }
        testScheduler.runCurrent()

        context.sendBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 15)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
                putExtra(BatteryManager.EXTRA_PLUGGED, 0)
            }
        )
        shadowOf(Looper.getMainLooper()).idle()
        testScheduler.runCurrent()

        assertTrue(collected.any { it.percent == 15 && it.isLowBattery && !it.isCharging })

        context.sendBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 16)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
                putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_USB)
            }
        )
        shadowOf(Looper.getMainLooper()).idle()
        testScheduler.runCurrent()

        val last = collected.last()
        assertEquals(16, last.percent)
        assertTrue(last.isCharging)
        assertEquals(BatteryChargeSource.USB, last.chargeSource)
        assertFalse(last.isLowBattery)

        job.cancel()
        testScheduler.runCurrent()
    }

    @Test
    fun homeTodayCard_liveSystemBroadcastShowsChargingAndLowBatteryAlerts() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var batteryTappedCount = 0

        // Seed sticky battery at 76% discharging before rendering
        context.sendStickyBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 76)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
                putExtra(BatteryManager.EXTRA_PLUGGED, 0)
            }
        )
        shadowOf(Looper.getMainLooper()).idle()

        composeRule.setContent {
            val baseDensity = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density = baseDensity.density, fontScale = 1.3f)
            ) {
                AetherTheme {
                    Box(modifier = Modifier.width(360.dp)) {
                        HomeTodayCard(
                            nextReminder = null,
                            nextCalendarEvent = null,
                            onTapTimeOrDate = {},
                            onTapBattery = { batteryTappedCount++ },
                            onTapReminder = {},
                            onTapCalendar = {}
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("today_card_battery")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithText("76%", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("On battery", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("today_card_low_battery_alert").assertDoesNotExist()

        // 1) Simulate battery dropping to 14% discharging -> low-battery alert appears live
        context.sendBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 14)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
                putExtra(BatteryManager.EXTRA_PLUGGED, 0)
            }
        )
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("14%", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("today_card_low_battery_alert")
            .assertIsDisplayed()
            .assertHeightIsAtLeast(48.dp)
            .performClick()
        composeRule.onNodeWithText("Low battery · 14%", useUnmergedTree = true).assertIsDisplayed()
        assertEquals(1, batteryTappedCount)

        // 2) Simulate plugging into AC charger -> alert clears & charging state shows live
        context.sendBroadcast(
            Intent(Intent.ACTION_BATTERY_CHANGED).apply {
                putExtra(BatteryManager.EXTRA_LEVEL, 15)
                putExtra(BatteryManager.EXTRA_SCALE, 100)
                putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
                putExtra(BatteryManager.EXTRA_PLUGGED, BatteryManager.BATTERY_PLUGGED_AC)
            }
        )
        shadowOf(Looper.getMainLooper()).idle()
        composeRule.waitForIdle()

        composeRule.onNodeWithText("15%", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("Charging · AC", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("today_card_low_battery_alert").assertDoesNotExist()
    }
}
