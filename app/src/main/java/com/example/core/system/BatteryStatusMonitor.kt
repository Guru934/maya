package com.example.core.system

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

enum class BatteryChargeSource {
    NONE,
    AC,
    USB,
    WIRELESS,
    DOCK,
    UNKNOWN
}

data class BatteryStatus(
    val percent: Int = -1,
    val isCharging: Boolean = false,
    val isFull: Boolean = false,
    val chargeSource: BatteryChargeSource = BatteryChargeSource.NONE,
    val isSystemBatteryLow: Boolean = false
) {
    val isAvailable: Boolean
        get() = percent in 0..100 || isSystemBatteryLow

    val isCriticalBattery: Boolean
        get() = !isCharging && percent in 0..CRITICAL_BATTERY_THRESHOLD

    val isLowBattery: Boolean
        get() = !isCharging && (isSystemBatteryLow || percent in 0..LOW_BATTERY_THRESHOLD)

    companion object {
        const val LOW_BATTERY_THRESHOLD = 20
        const val CRITICAL_BATTERY_THRESHOLD = 10
    }
}

/**
 * Real Android system BroadcastReceiver listener for battery percentage,
 * charging state, power source, and low-battery alerts.
 */
object BatteryStatusMonitor {

    fun observe(context: Context): Flow<BatteryStatus> = callbackFlow {
        val appContext = context.applicationContext
        var latest = readCurrent(appContext)
        trySend(latest)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                latest = reduceBroadcast(latest, intent, appContext)
                trySend(latest)
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_POWER_CONNECTED)
            addAction(Intent.ACTION_POWER_DISCONNECTED)
            addAction(Intent.ACTION_BATTERY_LOW)
            addAction(Intent.ACTION_BATTERY_OKAY)
        }

        val stickyIntent = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.getOrNull()

        if (stickyIntent != null) {
            latest = reduceBroadcast(latest, stickyIntent, appContext)
            trySend(latest)
        }

        awaitClose {
            runCatching { appContext.unregisterReceiver(receiver) }
        }
    }.distinctUntilChanged()

    fun readCurrent(context: Context): BatteryStatus {
        val sticky = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        return parseBatteryChangedIntent(
            intent = sticky,
            previous = BatteryStatus(),
            fallbackContext = context
        )
    }

    internal fun reduceBroadcast(
        previous: BatteryStatus,
        intent: Intent,
        fallbackContext: Context? = null
    ): BatteryStatus {
        return when (intent.action) {
            Intent.ACTION_BATTERY_CHANGED -> parseBatteryChangedIntent(
                intent = intent,
                previous = previous,
                fallbackContext = fallbackContext
            )

            Intent.ACTION_POWER_CONNECTED -> {
                val refreshed = fallbackContext?.let { readStickyOrNull(it) }
                if (refreshed != null) {
                    parseBatteryChangedIntent(refreshed, previous, fallbackContext).copy(
                        isCharging = true,
                        isSystemBatteryLow = false
                    )
                } else {
                    previous.copy(
                        isCharging = true,
                        isSystemBatteryLow = false
                    )
                }
            }

            Intent.ACTION_POWER_DISCONNECTED -> {
                val refreshed = fallbackContext?.let { readStickyOrNull(it) }
                if (refreshed != null) {
                    parseBatteryChangedIntent(refreshed, previous, fallbackContext).copy(
                        isCharging = false,
                        isFull = false,
                        chargeSource = BatteryChargeSource.NONE
                    )
                } else {
                    previous.copy(
                        isCharging = false,
                        isFull = false,
                        chargeSource = BatteryChargeSource.NONE
                    )
                }
            }

            Intent.ACTION_BATTERY_LOW -> previous.copy(
                isSystemBatteryLow = true
            )

            Intent.ACTION_BATTERY_OKAY -> previous.copy(
                isSystemBatteryLow = false
            )

            else -> previous
        }
    }

    internal fun parseBatteryChangedIntent(
        intent: Intent?,
        previous: BatteryStatus = BatteryStatus(),
        fallbackContext: Context? = null
    ): BatteryStatus {
        val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
        val rawPercent = when {
            level >= 0 && scale > 0 -> ((level * 100f) / scale).toInt().coerceIn(0, 100)
            fallbackContext != null -> readBatteryManagerCapacity(fallbackContext)
            else -> previous.percent
        }

        val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0

        val isFull = status == BatteryManager.BATTERY_STATUS_FULL
        val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            isFull ||
            plugged != 0

        val chargeSource = when {
            !isCharging -> BatteryChargeSource.NONE
            (plugged and BatteryManager.BATTERY_PLUGGED_AC) != 0 -> BatteryChargeSource.AC
            (plugged and BatteryManager.BATTERY_PLUGGED_USB) != 0 -> BatteryChargeSource.USB
            (plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0 -> BatteryChargeSource.WIRELESS
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                (plugged and BatteryManager.BATTERY_PLUGGED_DOCK) != 0 -> BatteryChargeSource.DOCK
            else -> BatteryChargeSource.UNKNOWN
        }

        val extraLow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            intent?.hasExtra(BatteryManager.EXTRA_BATTERY_LOW) == true
        ) {
            intent.getBooleanExtra(BatteryManager.EXTRA_BATTERY_LOW, false)
        } else {
            when {
                isCharging -> false
                rawPercent > BatteryStatus.LOW_BATTERY_THRESHOLD -> false
                else -> previous.isSystemBatteryLow
            }
        }

        return BatteryStatus(
            percent = rawPercent,
            isCharging = isCharging,
            isFull = isFull,
            chargeSource = chargeSource,
            isSystemBatteryLow = extraLow
        )
    }

    private fun readStickyOrNull(context: Context): Intent? = runCatching {
        context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
    }.getOrNull()

    private fun readBatteryManagerCapacity(context: Context): Int = runCatching {
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val cap = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        if (cap in 0..100) cap else -1
    }.getOrDefault(-1)
}
