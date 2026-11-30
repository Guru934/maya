package com.example.core.tools

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.NotificationManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.view.KeyEvent
import androidx.core.content.ContextCompat
import com.example.core.intent.ActionExecutionResult
import com.example.core.intent.AssistantAction
import com.example.core.intent.ToolCardAttachment
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Complete Android Device Control Tool Set for Maya.
 *
 * Follows Android's real capability boundaries strictly:
 * - Never fakes silent Wi-Fi, Bluetooth, mobile data, hotspot, or airplane mode toggles.
 *   Always reads real state, opens the right system panel/settings page, and tells the user
 *   what to tap in one simple sentence.
 * - Checks special & runtime permissions gracefully before touching protected APIs
 *   (WRITE_SETTINGS, ACCESS_NOTIFICATION_POLICY, ACCESS_FINE/COARSE_LOCATION, BLUETOOTH_CONNECT).
 * - Returns clear, honest result strings + rich ToolCardAttachment metadata (including Undo/Open).
 */
class DeviceControlTools(
    private val context: Context,
    private val canWriteSettings: () -> Boolean = { Settings.System.canWrite(context) },
    private val intentLauncher: (Intent) -> Unit? = { intent ->
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            Unit
        } catch (_: Exception) {
            null
        }
    }
) {
    @Volatile
    private var lastKnownTorchOn: Boolean = false

    // =========================================================================
    // 1. open_settings(page) — 19 Settings pages + Settings.Panel with fallback
    // =========================================================================
    fun openSettings(page: String): ActionExecutionResult {
        val key = normalizeSettingsPage(page)
        val (primaryIntents, label) = resolveSettingsIntents(key)
        for (intent in primaryIntents) {
            if (intentLauncher(intent) != null) {
                return ActionExecutionResult(
                    success = true,
                    message = "Opened $label.",
                    resolvedDetail = key,
                    toolCard = ToolCardAttachment(
                        iconKey = settingsIconKey(key),
                        title = label,
                        status = "Opened",
                        actionButtonLabel = "Open",
                        followUpAction = AssistantAction.OpenSettingsShortcut(key)
                    )
                )
            }
        }
        // Fallback to main Android Settings
        if (intentLauncher(Intent(Settings.ACTION_SETTINGS)) != null) {
            return ActionExecutionResult(
                success = true,
                message = "Opened main Settings because $label isn't directly available on this phone.",
                resolvedDetail = "settings",
                toolCard = ToolCardAttachment(
                    iconKey = "settings",
                    title = "Settings",
                    status = "Fallback opened",
                    actionButtonLabel = "Open",
                    followUpAction = AssistantAction.OpenSettingsShortcut("settings")
                )
            )
        }
        return ActionExecutionResult(
            success = false,
            message = "I couldn't open $label on this device."
        )
    }

    // =========================================================================
    // 2. get_connectivity_status
    // =========================================================================
    @SuppressLint("MissingPermission")
    fun getConnectivityStatus(): ActionExecutionResult {
        val wifiEnabled = isWifiEnabledSafe()
        val wifiSsid = readWifiSsidIfAllowed()
        val airplaneOn = isAirplaneModeOn()
        val btStatus = readBluetoothEnabledSafe()
        val (hasInternet, viaWifi, viaCellular) = readNetworkCapabilities()

        val wifiText = when {
            wifiEnabled == true && !wifiSsid.isNullOrBlank() -> "Wi-Fi is on ($wifiSsid)"
            wifiEnabled == true -> "Wi-Fi is on"
            wifiEnabled == false -> "Wi-Fi is off"
            else -> "Wi-Fi state unavailable"
        }
        val btText = when (btStatus) {
            true -> "Bluetooth is on"
            false -> "Bluetooth is off"
            null -> "Bluetooth needs Nearby Devices permission to check"
        }
        val dataText = when {
            airplaneOn -> "Airplane mode is on"
            viaCellular -> "Mobile data is active"
            else -> "Mobile data is off or standby"
        }
        val netText = if (hasInternet) {
            val transport = when {
                viaWifi -> "via Wi-Fi"
                viaCellular -> "via mobile data"
                else -> ""
            }
            "Internet is connected${if (transport.isNotBlank()) " $transport" else ""}"
        } else {
            "No internet connection"
        }

        val summary = "$wifiText, $btText, $dataText. $netText."
        val shortStatus = buildList {
            add("Wi-Fi: ${if (wifiEnabled == true) "On" else "Off"}")
            if (btStatus != null) add("BT: ${if (btStatus) "On" else "Off"}")
            if (airplaneOn) add("Airplane: On")
            add(if (hasInternet) "Online" else "Offline")
        }.joinToString(" · ")

        return ActionExecutionResult(
            success = true,
            message = summary,
            resolvedDetail = shortStatus,
            toolCard = ToolCardAttachment(
                iconKey = "wifi",
                title = "Connectivity",
                status = shortStatus,
                actionButtonLabel = "Wi-Fi Panel",
                followUpAction = AssistantAction.OpenSettingsShortcut("wifi")
            )
        )
    }

    // =========================================================================
    // 3. toggle_wifi & toggle_bluetooth (STRICT HONESTY RULE)
    // =========================================================================
    fun toggleWifi(enable: Boolean?): ActionExecutionResult {
        val currentOn = isWifiEnabledSafe()
        val panelIntent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            Intent(Settings.Panel.ACTION_WIFI)
        } else {
            Intent(Settings.ACTION_WIFI_SETTINGS)
        }
        val opened = intentLauncher(panelIntent) != null ||
            intentLauncher(Intent(Settings.ACTION_WIFI_SETTINGS)) != null

        val stateWord = when (currentOn) {
            true -> "Wi-Fi is on"
            false -> "Wi-Fi is off"
            null -> "I checked Wi-Fi"
        }
        val desiredAction = when (enable) {
            true -> "turn it on"
            false -> "turn it off"
            null -> if (currentOn == true) "turn it off" else "turn it on"
        }

        val msg = when {
            enable == true && currentOn == true ->
                "Wi-Fi is already on. I opened the Wi-Fi panel in case you want to switch networks."
            enable == false && currentOn == false ->
                "Wi-Fi is already off. I opened the Wi-Fi panel if you'd like to check it."
            opened ->
                "$stateWord. I opened the Wi-Fi panel, tap the switch to $desiredAction."
            else ->
                "$stateWord, and Android doesn't allow apps to switch Wi-Fi silently. Please open Quick Settings to $desiredAction."
        }

        return ActionExecutionResult(
            success = opened || (enable != null && enable == currentOn),
            message = msg,
            resolvedDetail = if (currentOn == true) "Wi-Fi On" else "Wi-Fi Off",
            toolCard = ToolCardAttachment(
                iconKey = "wifi",
                title = "Wi-Fi",
                status = "${if (currentOn == true) "On" else "Off"} · Tap switch in panel",
                actionButtonLabel = "Open Panel",
                followUpAction = AssistantAction.OpenSettingsShortcut("wifi")
            )
        )
    }

    @SuppressLint("MissingPermission")
    fun toggleBluetooth(enable: Boolean?): ActionExecutionResult {
        val hasBtPerm = hasBluetoothConnectPermission()
        val currentOn = if (hasBtPerm) readBluetoothEnabledSafe() else null
        val wantOn = enable ?: (currentOn != true)

        // When turning ON and permission is granted, use Android's official ACTION_REQUEST_ENABLE dialog
        if (wantOn && hasBtPerm && currentOn != true) {
            val enableIntent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
            if (intentLauncher(enableIntent) != null) {
                return ActionExecutionResult(
                    success = true,
                    message = "Bluetooth is off. Tap Allow on the Bluetooth prompt to turn it on.",
                    resolvedDetail = "Bluetooth Off",
                    toolCard = ToolCardAttachment(
                        iconKey = "bluetooth",
                        title = "Bluetooth",
                        status = "Off · Tap Allow on prompt",
                        actionButtonLabel = "Open Settings",
                        followUpAction = AssistantAction.OpenSettingsShortcut("bluetooth")
                    )
                )
            }
        }

        // Turning OFF, already in state, or missing BLUETOOTH_CONNECT: open Bluetooth Settings honestly
        val opened = intentLauncher(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) != null ||
            intentLauncher(Intent(Settings.ACTION_SETTINGS)) != null

        val stateWord = when (currentOn) {
            true -> "Bluetooth is on"
            false -> "Bluetooth is off"
            null -> "I can't read Bluetooth status without Nearby Devices permission"
        }
        val tapHint = if (wantOn) "turn it on" else "turn it off"
        val msg = when {
            enable == true && currentOn == true ->
                "Bluetooth is already on. I opened Bluetooth settings in case you want to pair a device."
            enable == false && currentOn == false ->
                "Bluetooth is already off."
            opened ->
                "$stateWord. I opened Bluetooth settings, tap the switch to $tapHint."
            else ->
                "I can't toggle Bluetooth directly. Please open Bluetooth in Quick Settings to $tapHint."
        }

        return ActionExecutionResult(
            success = opened || (enable != null && enable == currentOn),
            message = msg,
            resolvedDetail = when (currentOn) {
                true -> "Bluetooth On"
                false -> "Bluetooth Off"
                null -> "Bluetooth Settings"
            },
            needsBluetoothPermission = !hasBtPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S,
            toolCard = ToolCardAttachment(
                iconKey = "bluetooth",
                title = "Bluetooth",
                status = when (currentOn) {
                    true -> "On · Tap switch in settings"
                    false -> "Off · Tap switch in settings"
                    null -> "Opened settings"
                },
                actionButtonLabel = "Open Settings",
                followUpAction = AssistantAction.OpenSettingsShortcut("bluetooth")
            )
        )
    }

    // =========================================================================
    // 4. set_volume(direction | level | mute, stream: media/ring/alarm)
    // =========================================================================
    fun setVolume(
        direction: String,
        stream: String = "media",
        percent: Int? = null,
        autoOpenPermissionScreen: Boolean = true
    ): ActionExecutionResult {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return ActionExecutionResult(false, "Volume controls aren't available on this device.")

            val normalizedStream = stream.lowercase().trim()
            val (streamType, streamLabel) = when {
                normalizedStream.contains("ring") || normalizedStream.contains("call") ->
                    AudioManager.STREAM_RING to "Ring volume"
                normalizedStream.contains("alarm") ->
                    AudioManager.STREAM_ALARM to "Alarm volume"
                else ->
                    AudioManager.STREAM_MUSIC to "Media volume"
            }

            val max = audioManager.getStreamMaxVolume(streamType).coerceAtLeast(1)
            val prevVol = audioManager.getStreamVolume(streamType)
            val prevPct = ((prevVol * 100f) / max).roundToInt().coerceIn(0, 100)

            // Guard DND policy requirement if muting ring stream
            val dirLower = direction.lowercase().trim()
            if (streamType == AudioManager.STREAM_RING &&
                (dirLower == "mute" || percent == 0) &&
                !isNotificationPolicyGranted()
            ) {
                return buildDndPermissionNeededResult("mute ring volume", autoOpenPermissionScreen)
            }

            if (percent != null) {
                val clampedPct = percent.coerceIn(0, 100)
                val targetIndex = ((clampedPct * max) / 100f).roundToInt().coerceIn(0, max)
                audioManager.setStreamVolume(streamType, targetIndex, AudioManager.FLAG_SHOW_UI)
            } else {
                val adjustDir = when (dirLower) {
                    "down", "lower", "decrease" -> AudioManager.ADJUST_LOWER
                    "mute", "silent" -> AudioManager.ADJUST_MUTE
                    "unmute" -> AudioManager.ADJUST_UNMUTE
                    else -> AudioManager.ADJUST_RAISE
                }
                audioManager.adjustStreamVolume(streamType, adjustDir, AudioManager.FLAG_SHOW_UI)
            }

            val newVol = audioManager.getStreamVolume(streamType)
            val newPct = ((newVol * 100f) / max).roundToInt().coerceIn(0, 100)
            val msg = when {
                percent != null -> "$streamLabel set to $newPct%."
                dirLower == "mute" || dirLower == "silent" -> "$streamLabel muted ($newPct%)."
                dirLower == "unmute" -> "$streamLabel unmuted ($newPct%)."
                dirLower == "down" || dirLower == "lower" || dirLower == "decrease" ->
                    "$streamLabel turned down to $newPct%."
                else -> "$streamLabel turned up to $newPct%."
            }

            ActionExecutionResult(
                success = true,
                message = msg,
                resolvedDetail = "$newPct%",
                toolCard = ToolCardAttachment(
                    iconKey = "volume",
                    title = streamLabel,
                    status = "$newPct%",
                    progressFraction = newPct / 100f,
                    actionButtonLabel = "Undo",
                    followUpAction = AssistantAction.AdjustVolume(
                        direction = "set",
                        stream = normalizedStream.ifBlank { "media" },
                        percent = prevPct
                    )
                )
            )
        } catch (e: SecurityException) {
            buildDndPermissionNeededResult("change ring volume", autoOpenPermissionScreen)
        } catch (_: Exception) {
            ActionExecutionResult(false, "Couldn't adjust volume right now.")
        }
    }

    // =========================================================================
    // 5. get_battery_status (with <20% gentle suggestion)
    // =========================================================================
    fun getBatteryStatus(): ActionExecutionResult {
        return try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
            val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val pctFromIntent = batteryIntent?.let {
                val level = it.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val scale = it.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
                if (level >= 0 && scale > 0) (level * 100) / scale else -1
            } ?: -1
            val pct = when {
                pctFromIntent in 0..100 -> pctFromIntent
                bm != null -> bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                else -> -1
            }
            if (pct !in 0..100) {
                return ActionExecutionResult(false, "Couldn't read the battery level right now.")
            }

            val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val isCharging = status == BatteryManager.BATTERY_STATUS_CHARGING
            val isFull = status == BatteryManager.BATTERY_STATUS_FULL
            val stateLabel = when {
                isFull -> "fully charged"
                isCharging -> "charging"
                else -> "not charging"
            }

            val lowSuggestion = if (pct < 20 && !isCharging && !isFull) {
                " Battery is getting low — consider plugging in your charger or turning on Battery Saver."
            } else ""

            val message = "Battery is at $pct%, $stateLabel.$lowSuggestion"
            ActionExecutionResult(
                success = true,
                message = message,
                resolvedDetail = "$pct%, $stateLabel",
                toolCard = ToolCardAttachment(
                    iconKey = "battery",
                    title = "Battery",
                    status = "$pct% · ${stateLabel.replaceFirstChar { it.uppercase() }}",
                    progressFraction = pct / 100f,
                    actionButtonLabel = if (pct < 20 && !isCharging) "Battery Saver" else "Settings",
                    followUpAction = AssistantAction.OpenSettingsShortcut("battery")
                )
            )
        } catch (_: Exception) {
            ActionExecutionResult(false, "Couldn't read the battery level right now.")
        }
    }

    // =========================================================================
    // 6. flashlight(on/off/toggle)
    // =========================================================================
    fun flashlight(enabled: Boolean?, toggle: Boolean = false): ActionExecutionResult {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
                ?: return ActionExecutionResult(false, "Flashlight isn't available on this device.")
            val torchCameraId = cameraManager.cameraIdList.firstOrNull { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val isBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && isBack
            } ?: cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }

            if (torchCameraId == null) {
                return ActionExecutionResult(
                    success = false,
                    message = "This phone doesn't have a camera flashlight.",
                    toolCard = ToolCardAttachment(
                        iconKey = "flashlight",
                        title = "Flashlight",
                        status = "Not available on this device"
                    )
                )
            }

            val targetState = if (toggle || enabled == null) !lastKnownTorchOn else enabled
            cameraManager.setTorchMode(torchCameraId, targetState)
            lastKnownTorchOn = targetState

            ActionExecutionResult(
                success = true,
                message = if (targetState) "Flashlight turned on." else "Flashlight turned off.",
                resolvedDetail = if (targetState) "On" else "Off",
                toolCard = ToolCardAttachment(
                    iconKey = "flashlight",
                    title = "Flashlight",
                    status = if (targetState) "On" else "Off",
                    actionButtonLabel = if (targetState) "Turn Off" else "Turn On",
                    followUpAction = AssistantAction.ToggleFlashlight(enabled = !targetState)
                )
            )
        } catch (e: Exception) {
            ActionExecutionResult(
                success = false,
                message = "Couldn't change flashlight right now: ${e.localizedMessage ?: "camera busy"}."
            )
        }
    }

    // =========================================================================
    // 7. set_ringer_mode(normal | vibrate | silent) & do_not_disturb(on/off)
    // =========================================================================
    fun setRingerMode(mode: String, autoOpenPermissionScreen: Boolean = true): ActionExecutionResult {
        val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ActionExecutionResult(false, "Audio settings aren't available on this device.")

        val normalized = mode.lowercase().trim()
        val (targetMode, label) = when {
            normalized.contains("silent") || normalized.contains("mute") ->
                AudioManager.RINGER_MODE_SILENT to "Silent"
            normalized.contains("vibrate") ->
                AudioManager.RINGER_MODE_VIBRATE to "Vibrate"
            else ->
                AudioManager.RINGER_MODE_NORMAL to "Normal"
        }

        val prevMode = audioManager.ringerMode
        val prevModeKey = when (prevMode) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else -> "normal"
        }

        if (targetMode == AudioManager.RINGER_MODE_SILENT && !isNotificationPolicyGranted()) {
            return buildDndPermissionNeededResult("switch to Silent mode", autoOpenPermissionScreen)
        }

        return try {
            audioManager.ringerMode = targetMode
            ActionExecutionResult(
                success = true,
                message = "Ringer mode set to $label.",
                resolvedDetail = label,
                toolCard = ToolCardAttachment(
                    iconKey = "ringer",
                    title = "Ringer Mode",
                    status = label,
                    actionButtonLabel = "Undo",
                    followUpAction = AssistantAction.SetRingerMode(prevModeKey)
                )
            )
        } catch (_: SecurityException) {
            buildDndPermissionNeededResult("change ringer mode", autoOpenPermissionScreen)
        } catch (_: Exception) {
            ActionExecutionResult(false, "Couldn't change ringer mode right now.")
        }
    }

    fun setDoNotDisturb(enabled: Boolean, autoOpenPermissionScreen: Boolean = true): ActionExecutionResult {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return ActionExecutionResult(false, "Do Not Disturb isn't available on this device.")

        if (!nm.isNotificationPolicyAccessGranted) {
            return buildDndPermissionNeededResult(
                if (enabled) "turn on Do Not Disturb" else "turn off Do Not Disturb",
                autoOpenPermissionScreen
            )
        }

        return try {
            val filter = if (enabled) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            nm.setInterruptionFilter(filter)
            ActionExecutionResult(
                success = true,
                message = if (enabled) "Do Not Disturb turned on." else "Do Not Disturb turned off.",
                resolvedDetail = if (enabled) "On" else "Off",
                toolCard = ToolCardAttachment(
                    iconKey = "dnd",
                    title = "Do Not Disturb",
                    status = if (enabled) "On" else "Off",
                    actionButtonLabel = "Undo",
                    followUpAction = AssistantAction.SetDoNotDisturb(!enabled)
                )
            )
        } catch (_: SecurityException) {
            buildDndPermissionNeededResult("change Do Not Disturb", autoOpenPermissionScreen)
        } catch (_: Exception) {
            ActionExecutionResult(false, "Couldn't change Do Not Disturb right now.")
        }
    }

    // =========================================================================
    // 8. set_brightness(level or up/down)
    // =========================================================================
    fun setBrightness(
        direction: String = "",
        percent: Int? = null,
        autoOpenPermissionScreen: Boolean = true
    ): ActionExecutionResult {
        if (!canWriteSettings()) {
            if (autoOpenPermissionScreen) {
                openModifySystemSettingsScreen()
            }
            return ActionExecutionResult(
                success = false,
                message = if (autoOpenPermissionScreen) {
                    "Maya needs Modify System Settings permission to adjust screen brightness. I opened the permission screen — toggle it on and try again."
                } else {
                    "Maya needs Modify System Settings permission to adjust screen brightness. Allow it in Settings and try again."
                },
                needsWriteSettingsPermission = true,
                toolCard = ToolCardAttachment(
                    iconKey = "brightness",
                    title = "Brightness",
                    status = "Needs Modify System Settings",
                    actionButtonLabel = "Open Settings",
                    followUpAction = AssistantAction.OpenSettingsShortcut("write_settings")
                )
            )
        }

        return try {
            val resolver = context.contentResolver
            val prevRaw = Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS, 128)
                .coerceIn(0, 255)
            val prevPct = ((prevRaw * 100f) / 255f).roundToInt().coerceIn(0, 100)

            val targetPct = when {
                percent != null -> percent.coerceIn(5, 100)
                direction.equals("down", ignoreCase = true) ||
                    direction.equals("lower", ignoreCase = true) ||
                    direction.equals("decrease", ignoreCase = true) -> (prevPct - 20).coerceAtLeast(5)
                else -> (prevPct + 20).coerceAtMost(100)
            }
            val targetRaw = ((targetPct * 255f) / 100f).roundToInt().coerceIn(1, 255)

            Settings.System.putInt(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS, targetRaw)

            ActionExecutionResult(
                success = true,
                message = "Screen brightness set to $targetPct%.",
                resolvedDetail = "$targetPct%",
                toolCard = ToolCardAttachment(
                    iconKey = "brightness",
                    title = "Brightness",
                    status = "$targetPct%",
                    progressFraction = targetPct / 100f,
                    actionButtonLabel = "Undo",
                    followUpAction = AssistantAction.SetBrightness(percent = prevPct)
                )
            )
        } catch (_: SecurityException) {
            if (autoOpenPermissionScreen) openModifySystemSettingsScreen()
            ActionExecutionResult(
                success = false,
                message = "Please allow Modify System Settings so Maya can adjust screen brightness.",
                needsWriteSettingsPermission = true
            )
        } catch (_: Exception) {
            ActionExecutionResult(false, "Couldn't change screen brightness right now.")
        }
    }

    fun openModifySystemSettingsScreen(): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        return intentLauncher(intent) != null || intentLauncher(Intent(Settings.ACTION_DISPLAY_SETTINGS)) != null
    }

    fun openNotificationPolicyAccessScreen(): Boolean {
        return intentLauncher(Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS)) != null ||
            intentLauncher(Intent(Settings.ACTION_SOUND_SETTINGS)) != null
    }

    // =========================================================================
    // 9. media_control(play/pause/next/previous/stop)
    // =========================================================================
    fun mediaControl(command: String): ActionExecutionResult {
        return try {
            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                ?: return ActionExecutionResult(false, "Media controls aren't available on this device.")

            val normalized = command.lowercase().trim()
            val (keyCode, spokenLabel, cardStatus) = when (normalized) {
                "play", "resume" -> Triple(KeyEvent.KEYCODE_MEDIA_PLAY, "Resumed playback.", "Playing")
                "pause" -> Triple(KeyEvent.KEYCODE_MEDIA_PAUSE, "Paused playback.", "Paused")
                "next", "skip" -> Triple(KeyEvent.KEYCODE_MEDIA_NEXT, "Skipped to the next track.", "Next track")
                "previous", "prev", "back" -> Triple(KeyEvent.KEYCODE_MEDIA_PREVIOUS, "Went to the previous track.", "Previous track")
                "stop" -> Triple(KeyEvent.KEYCODE_MEDIA_STOP, "Stopped playback.", "Stopped")
                else -> Triple(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, "Toggled play/pause.", "Play / Pause")
            }

            val eventTime = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))

            ActionExecutionResult(
                success = true,
                message = spokenLabel,
                resolvedDetail = cardStatus,
                toolCard = ToolCardAttachment(
                    iconKey = "media",
                    title = "Media Control",
                    status = cardStatus,
                    actionButtonLabel = if (normalized == "pause") "Play" else "Pause",
                    followUpAction = AssistantAction.MediaControl(if (normalized == "pause") "play" else "pause")
                )
            )
        } catch (_: Exception) {
            ActionExecutionResult(false, "Couldn't send media command right now.")
        }
    }

    // =========================================================================
    // 10. get_device_info
    // =========================================================================
    fun getDeviceInfo(): ActionExecutionResult {
        return try {
            val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
            val model = Build.MODEL.orEmpty()
            val deviceName = if (model.startsWith(manufacturer, ignoreCase = true)) model else "$manufacturer $model".trim()
            val androidVersion = "Android ${Build.VERSION.RELEASE ?: Build.VERSION.SDK_INT}"

            val storageStat = runCatching { StatFs(Environment.getDataDirectory().path) }.getOrNull()
            val freeGb = storageStat?.let { it.availableBytes / (1024.0 * 1024.0 * 1024.0) }
            val totalGb = storageStat?.let { it.totalBytes / (1024.0 * 1024.0 * 1024.0) }
            val storageText = if (freeGb != null && totalGb != null && totalGb > 0) {
                String.format(Locale.US, "%.1f GB free of %.1f GB", freeGb, totalGb)
            } else "Storage unavailable"

            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            val ramText = if (am != null) {
                am.getMemoryInfo(memInfo)
                val availGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
                val totGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
                if (totGb > 0) String.format(Locale.US, "%.1f GB free of %.1f GB RAM", availGb, totGb)
                else "RAM unavailable"
            } else "RAM unavailable"

            val awakeMillis = SystemClock.uptimeMillis()
            val awakeHours = awakeMillis / 3_600_000L
            val awakeMins = (awakeMillis % 3_600_000L) / 60_000L
            val uptimeText = if (awakeHours > 0) "${awakeHours}h ${awakeMins}m awake since boot" else "${awakeMins}m awake since boot"

            val fullSummary = "$deviceName running $androidVersion. Storage: $storageText. Memory: $ramText. Uptime: $uptimeText."
            ActionExecutionResult(
                success = true,
                message = fullSummary,
                resolvedDetail = "$deviceName · $androidVersion",
                toolCard = ToolCardAttachment(
                    iconKey = "device",
                    title = deviceName.ifBlank { "This Phone" },
                    status = "$androidVersion · $storageText",
                    actionButtonLabel = "About Phone",
                    followUpAction = AssistantAction.OpenSettingsShortcut("about_phone")
                )
            )
        } catch (_: Exception) {
            ActionExecutionResult(false, "Couldn't read device information right now.")
        }
    }

    // =========================================================================
    // 11. share_text & copy_to_clipboard
    // =========================================================================
    fun shareText(text: String): ActionExecutionResult {
        val clean = text.trim()
        if (clean.isBlank()) return ActionExecutionResult(false, "There's nothing to share yet.")
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, clean)
        }
        val chooser = Intent.createChooser(sendIntent, "Share via")
        return if (intentLauncher(chooser) != null) {
            ActionExecutionResult(
                success = true,
                message = "Opened the share sheet.",
                toolCard = ToolCardAttachment(
                    iconKey = "share",
                    title = "Shared",
                    status = clean.take(64),
                    actionButtonLabel = "Share Again",
                    followUpAction = AssistantAction.ShareText(clean)
                )
            )
        } else {
            ActionExecutionResult(false, "No app available to share text.")
        }
    }

    fun copyToClipboard(text: String): ActionExecutionResult {
        val clean = text.trim()
        if (clean.isBlank()) return ActionExecutionResult(false, "There's nothing to copy yet.")
        return try {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                ?: return ActionExecutionResult(false, "Clipboard isn't available.")
            cm.setPrimaryClip(ClipData.newPlainText("Maya", clean))
            ActionExecutionResult(
                success = true,
                message = "Copied to clipboard.",
                resolvedDetail = clean,
                toolCard = ToolCardAttachment(
                    iconKey = "copy",
                    title = "Copied to Clipboard",
                    status = clean.take(64),
                    actionButtonLabel = "Share",
                    followUpAction = AssistantAction.ShareText(clean)
                )
            )
        } catch (_: Exception) {
            ActionExecutionResult(false, "Couldn't copy text to clipboard.")
        }
    }

    // =========================================================================
    // 12. open_camera(photo | selfie | video) & open_gallery
    // =========================================================================
    fun openCamera(mode: String = "photo"): ActionExecutionResult {
        val normalized = mode.lowercase().trim()
        val (intent, label) = when {
            normalized.contains("video") || normalized.contains("record") -> {
                Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA) to "Video Camera"
            }
            normalized.contains("selfie") || normalized.contains("front") -> {
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).apply {
                    putExtra("android.intent.extras.CAMERA_FACING", 1)
                    putExtra("android.intent.extras.LENS_FACING_FRONT", 1)
                    putExtra("android.intent.extra.USE_FRONT_CAMERA", true)
                } to "Selfie Camera"
            }
            else -> {
                Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA) to "Camera"
            }
        }
        return if (intentLauncher(intent) != null) {
            ActionExecutionResult(
                success = true,
                message = "Opened $label.",
                toolCard = ToolCardAttachment(
                    iconKey = "camera",
                    title = label,
                    status = "Ready",
                    actionButtonLabel = "Open",
                    followUpAction = AssistantAction.OpenCamera(normalized.ifBlank { "photo" })
                )
            )
        } else {
            ActionExecutionResult(false, "No camera app found on this device.")
        }
    }

    fun openGallery(): ActionExecutionResult {
        val photosLaunch = context.packageManager.getLaunchIntentForPackage("com.google.android.apps.photos")
        if (photosLaunch != null && intentLauncher(photosLaunch) != null) {
            return ActionExecutionResult(
                success = true,
                message = "Opened Photos gallery.",
                toolCard = ToolCardAttachment(
                    iconKey = "gallery",
                    title = "Gallery",
                    status = "Opened",
                    actionButtonLabel = "Open",
                    followUpAction = AssistantAction.OpenGallery
                )
            )
        }
        val galleryIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, "image/*")
        }
        val fallbackGallery = Intent(Intent.ACTION_VIEW).apply { type = "image/*" }
        return if (intentLauncher(galleryIntent) != null || intentLauncher(fallbackGallery) != null) {
            ActionExecutionResult(
                success = true,
                message = "Opened Gallery.",
                toolCard = ToolCardAttachment(
                    iconKey = "gallery",
                    title = "Gallery",
                    status = "Opened",
                    actionButtonLabel = "Open",
                    followUpAction = AssistantAction.OpenGallery
                )
            )
        } else {
            ActionExecutionResult(false, "No gallery app found on this device.")
        }
    }

    // =========================================================================
    // 13. where_am_i & share_location
    // =========================================================================
    fun hasLocationPermission(): Boolean {
        val fine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        val coarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED
        return fine || coarse
    }

    @SuppressLint("MissingPermission")
    fun whereAmI(): ActionExecutionResult {
        if (!hasLocationPermission()) {
            return ActionExecutionResult(
                success = false,
                message = "Allow Location permission so Maya can check where you are.",
                needsLocationPermission = true,
                toolCard = ToolCardAttachment(
                    iconKey = "location",
                    title = "Location",
                    status = "Permission needed"
                )
            )
        }
        val loc = readLastKnownLocation()
            ?: return ActionExecutionResult(
                success = false,
                message = "I couldn't get a GPS fix yet. Make sure Location is turned on and try again.",
                toolCard = ToolCardAttachment(
                    iconKey = "location",
                    title = "Location",
                    status = "No GPS fix yet",
                    actionButtonLabel = "Location Settings",
                    followUpAction = AssistantAction.OpenSettingsShortcut("location")
                )
            )

        val placeLabel = reverseGeocodeSafe(loc.latitude, loc.longitude)
        val coords = String.format(Locale.US, "%.5f, %.5f", loc.latitude, loc.longitude)
        val mapsLink = "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
        val spoken = if (placeLabel != null) {
            "You're near $placeLabel ($coords)."
        } else {
            "Your current coordinates are $coords."
        }
        return ActionExecutionResult(
            success = true,
            message = spoken,
            resolvedDetail = mapsLink,
            toolCard = ToolCardAttachment(
                iconKey = "location",
                title = "Current Location",
                status = placeLabel ?: coords,
                actionButtonLabel = "Open in Maps",
                followUpAction = AssistantAction.ShareLocation(channel = "maps")
            )
        )
    }

    @SuppressLint("MissingPermission")
    fun shareLocation(
        channel: String = "maps",
        recipient: String = "",
        onSendWhatsApp: ((String, String) -> ActionExecutionResult)? = null,
        onSendSms: ((String, String) -> ActionExecutionResult)? = null
    ): ActionExecutionResult {
        if (!hasLocationPermission()) {
            return ActionExecutionResult(
                success = false,
                message = "Allow Location permission so Maya can get your current location.",
                needsLocationPermission = true,
                toolCard = ToolCardAttachment(
                    iconKey = "location",
                    title = "Share Location",
                    status = "Permission needed"
                )
            )
        }
        val loc = readLastKnownLocation()
            ?: return ActionExecutionResult(
                success = false,
                message = "Couldn't get your current location right now. Check that Location is turned on.",
                toolCard = ToolCardAttachment(
                    iconKey = "location",
                    title = "Location",
                    status = "Location unavailable",
                    actionButtonLabel = "Location Settings",
                    followUpAction = AssistantAction.OpenSettingsShortcut("location")
                )
            )

        val placeLabel = reverseGeocodeSafe(loc.latitude, loc.longitude)
        val mapsUrl = "https://maps.google.com/?q=${loc.latitude},${loc.longitude}"
        val shareBody = if (placeLabel != null) {
            "Here's my current location ($placeLabel): $mapsUrl"
        } else {
            "Here's my current location: $mapsUrl"
        }

        val ch = channel.lowercase().trim()
        return when {
            ch == "whatsapp" && onSendWhatsApp != null -> {
                val res = onSendWhatsApp(recipient, shareBody)
                res.copy(
                    toolCard = ToolCardAttachment(
                        iconKey = "location",
                        title = "Share Location",
                        status = if (recipient.isNotBlank()) "WhatsApp · $recipient" else "WhatsApp",
                        actionButtonLabel = "Open Maps",
                        followUpAction = AssistantAction.ShareLocation(channel = "maps")
                    )
                )
            }
            ch == "sms" && onSendSms != null -> {
                val res = onSendSms(recipient, shareBody)
                res.copy(
                    toolCard = ToolCardAttachment(
                        iconKey = "location",
                        title = "Share Location",
                        status = if (recipient.isNotBlank()) "SMS · $recipient" else "SMS",
                        actionButtonLabel = "Open Maps",
                        followUpAction = AssistantAction.ShareLocation(channel = "maps")
                    )
                )
            }
            ch == "share" -> shareText(shareBody)
            else -> {
                val geoUri = Uri.parse("geo:${loc.latitude},${loc.longitude}?q=${loc.latitude},${loc.longitude}(My+Location)")
                val opened = intentLauncher(Intent(Intent.ACTION_VIEW, geoUri).setPackage("com.google.android.apps.maps")) != null ||
                    intentLauncher(Intent(Intent.ACTION_VIEW, geoUri)) != null ||
                    intentLauncher(Intent(Intent.ACTION_VIEW, Uri.parse(mapsUrl))) != null
                if (opened) {
                    ActionExecutionResult(
                        success = true,
                        message = "Opened your current location${if (placeLabel != null) " ($placeLabel)" else ""} in Maps.",
                        resolvedDetail = mapsUrl,
                        toolCard = ToolCardAttachment(
                            iconKey = "location",
                            title = "Location in Maps",
                            status = placeLabel ?: String.format(Locale.US, "%.4f, %.4f", loc.latitude, loc.longitude),
                            actionButtonLabel = "Share Link",
                            followUpAction = AssistantAction.ShareText(shareBody)
                        )
                    )
                } else {
                    ActionExecutionResult(false, "Couldn't open Maps on this device.")
                }
            }
        }
    }

    // =========================================================================
    // 14. launch_quick_actions (scan_qr, translate, upi_pay)
    // =========================================================================
    fun launchQuickAction(kind: String): ActionExecutionResult {
        val k = kind.lowercase().trim()
        return when {
            k.contains("qr") || k.contains("barcode") || k.contains("lens") -> launchQrScanner()
            k.contains("translate") -> launchTranslator()
            k.contains("upi") || k.contains("pay") || k.contains("gpay") -> launchUpiApp()
            else -> ActionExecutionResult(false, "I didn't recognize that quick action.")
        }
    }

    private fun launchQrScanner(): ActionExecutionResult {
        val lensLaunch = context.packageManager.getLaunchIntentForPackage("com.google.ar.lens")
        if (lensLaunch != null && intentLauncher(lensLaunch) != null) {
            return ActionExecutionResult(
                success = true,
                message = "Opened Google Lens to scan QR or barcode.",
                toolCard = ToolCardAttachment(
                    iconKey = "quick",
                    title = "QR & Barcode Scanner",
                    status = "Google Lens opened",
                    actionButtonLabel = "Open Again",
                    followUpAction = AssistantAction.LaunchQuickAction("scan_qr")
                )
            )
        }
        val camIntent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
        if (intentLauncher(camIntent) != null) {
            return ActionExecutionResult(
                success = true,
                message = "Google Lens isn't installed, so I opened Camera to scan the QR code.",
                toolCard = ToolCardAttachment(
                    iconKey = "quick",
                    title = "QR Scanner",
                    status = "Camera opened",
                    actionButtonLabel = "Get Lens",
                    followUpAction = AssistantAction.SearchPlayStore("Google Lens")
                )
            )
        }
        openPlayStore("Google Lens")
        return ActionExecutionResult(
            success = false,
            message = "No QR scanner app found. I opened Play Store for Google Lens.",
            toolCard = ToolCardAttachment(
                iconKey = "quick",
                title = "Google Lens",
                status = "Not installed",
                actionButtonLabel = "Play Store",
                followUpAction = AssistantAction.SearchPlayStore("Google Lens")
            )
        )
    }

    private fun launchTranslator(): ActionExecutionResult {
        val translatePkg = "com.google.android.apps.translate"
        val launch = context.packageManager.getLaunchIntentForPackage(translatePkg)
        if (launch != null && intentLauncher(launch) != null) {
            return ActionExecutionResult(
                success = true,
                message = "Opened Google Translate.",
                toolCard = ToolCardAttachment(
                    iconKey = "quick",
                    title = "Google Translate",
                    status = "Opened",
                    actionButtonLabel = "Open",
                    followUpAction = AssistantAction.LaunchQuickAction("translate")
                )
            )
        }
        openPlayStore("Google Translate")
        return ActionExecutionResult(
            success = false,
            message = "Google Translate isn't installed. I opened Play Store so you can install it.",
            toolCard = ToolCardAttachment(
                iconKey = "quick",
                title = "Google Translate",
                status = "Not installed · Play Store opened",
                actionButtonLabel = "Play Store",
                followUpAction = AssistantAction.SearchPlayStore("Google Translate")
            )
        )
    }

    private fun launchUpiApp(): ActionExecutionResult {
        val candidates = listOf(
            "com.google.android.apps.nbu.paisa.user" to "Google Pay",
            "com.google.android.apps.walletnfcrel" to "Google Wallet",
            "com.phonepe.app" to "PhonePe",
            "net.one97.paytm" to "Paytm",
            "in.org.npci.upiapp" to "BHIM UPI"
        )
        for ((pkg, name) in candidates) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null && intentLauncher(launch) != null) {
                return ActionExecutionResult(
                    success = true,
                    message = "Opened $name.",
                    toolCard = ToolCardAttachment(
                        iconKey = "quick",
                        title = name,
                        status = "UPI App opened",
                        actionButtonLabel = "Open",
                        followUpAction = AssistantAction.LaunchQuickAction("upi_pay")
                    )
                )
            }
        }
        openPlayStore("Google Pay")
        return ActionExecutionResult(
            success = false,
            message = "No Google Pay or UPI app is installed. I opened Play Store for Google Pay.",
            toolCard = ToolCardAttachment(
                iconKey = "quick",
                title = "Google Pay / UPI",
                status = "Not installed · Play Store opened",
                actionButtonLabel = "Play Store",
                followUpAction = AssistantAction.SearchPlayStore("Google Pay")
            )
        )
    }

    // =========================================================================
    // Helpers
    // =========================================================================
    private fun buildDndPermissionNeededResult(
        actionDesc: String,
        autoOpenPermissionScreen: Boolean = true
    ): ActionExecutionResult {
        if (autoOpenPermissionScreen) {
            openNotificationPolicyAccessScreen()
        }
        return ActionExecutionResult(
            success = false,
            message = if (autoOpenPermissionScreen) {
                "Maya needs Do Not Disturb access to $actionDesc. I opened the access screen — enable Maya and try again."
            } else {
                "Maya needs Do Not Disturb access to $actionDesc. Allow it in Settings and try again."
            },
            needsDndPolicyPermission = true,
            toolCard = ToolCardAttachment(
                iconKey = "dnd",
                title = "Do Not Disturb Access",
                status = "Permission needed",
                actionButtonLabel = "Open Settings",
                followUpAction = AssistantAction.OpenSettingsShortcut("dnd_access")
            )
        )
    }

    private fun isNotificationPolicyGranted(): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        return nm?.isNotificationPolicyAccessGranted == true
    }

    fun hasBluetoothConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else true
    }

    private fun isWifiEnabledSafe(): Boolean? {
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            wm?.isWifiEnabled
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun readWifiSsidIfAllowed(): String? {
        if (!hasLocationPermission()) return null
        return try {
            val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val raw = wm?.connectionInfo?.ssid?.trim()?.trim('"')
            if (raw.isNullOrBlank() || raw.equals("<unknown ssid>", ignoreCase = true)) null else raw
        } catch (_: Exception) {
            null
        }
    }

    @SuppressLint("MissingPermission")
    private fun readBluetoothEnabledSafe(): Boolean? {
        if (!hasBluetoothConnectPermission()) return null
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
            bm?.adapter?.isEnabled
        } catch (_: Exception) {
            null
        }
    }

    private fun isAirplaneModeOn(): Boolean {
        return try {
            Settings.Global.getInt(context.contentResolver, Settings.Global.AIRPLANE_MODE_ON, 0) != 0
        } catch (_: Exception) {
            false
        }
    }

    private fun readNetworkCapabilities(): Triple<Boolean, Boolean, Boolean> {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return Triple(false, false, false)
            val net = cm.activeNetwork ?: return Triple(false, false, false)
            val caps = cm.getNetworkCapabilities(net) ?: return Triple(false, false, false)
            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            val viaWifi = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
            val viaCell = caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
            Triple(hasInternet, viaWifi, viaCell)
        } catch (_: Exception) {
            Triple(false, false, false)
        }
    }

    @SuppressLint("MissingPermission")
    private fun readLastKnownLocation(): Location? {
        return try {
            val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
            val providers = listOf(
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.PASSIVE_PROVIDER
            )
            providers.mapNotNull { provider ->
                runCatching { lm.getLastKnownLocation(provider) }.getOrNull()
            }.maxByOrNull { it.time }
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun reverseGeocodeSafe(lat: Double, lng: Double): String? {
        return try {
            if (!Geocoder.isPresent()) return null
            val geocoder = Geocoder(context, Locale.getDefault())
            val list = geocoder.getFromLocation(lat, lng, 1)
            val addr = list?.firstOrNull() ?: return null
            listOfNotNull(addr.subLocality, addr.locality, addr.adminArea)
                .distinct()
                .joinToString(", ")
                .ifBlank { addr.getAddressLine(0) }
        } catch (_: Exception) {
            null
        }
    }

    private fun openPlayStore(query: String) {
        val encoded = Uri.encode(query)
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$encoded"))
            .setPackage("com.android.vending")
        if (intentLauncher(market) == null) {
            intentLauncher(
                Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/search?q=$encoded&c=apps"))
            )
        }
    }

    private fun normalizeSettingsPage(raw: String): String {
        val lower = raw.lowercase().trim()
        return when {
            lower == "write_settings" || lower == "modify_settings" -> "write_settings"
            lower == "dnd_access" || lower == "notification_policy" -> "dnd_access"
            lower.contains("wi-fi") || lower.contains("wifi") -> "wifi"
            lower.contains("bluetooth") || lower == "bt" -> "bluetooth"
            lower.contains("mobile") || lower.contains("cellular") || lower == "data" -> "mobile_data"
            lower.contains("hotspot") || lower.contains("tether") -> "hotspot"
            lower.contains("airplane") || lower.contains("flight") -> "airplane_mode"
            lower.contains("display") || lower.contains("brightness") || lower.contains("screen") -> "display"
            lower.contains("sound") || lower.contains("audio") || lower.contains("volume") -> "sound"
            lower.contains("battery") || lower.contains("power") -> "battery"
            lower.contains("storage") -> "storage"
            lower.contains("app") -> "apps"
            lower.contains("location") || lower.contains("gps") -> "location"
            lower.contains("notification") -> "notifications"
            lower.contains("accessibility") -> "accessibility"
            lower.contains("date") || lower.contains("time") -> "date_time"
            lower.contains("language") || lower.contains("locale") -> "language"
            lower.contains("security") || lower.contains("privacy") -> "security"
            lower.contains("developer") -> "developer"
            lower.contains("about") -> "about_phone"
            else -> "settings"
        }
    }

    private fun resolveSettingsIntents(key: String): Pair<List<Intent>, String> {
        return when (key) {
            "write_settings" -> listOf(
                Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}")),
                Intent(Settings.ACTION_DISPLAY_SETTINGS)
            ) to "Modify System Settings"

            "dnd_access" -> listOf(
                Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
                Intent(Settings.ACTION_SOUND_SETTINGS)
            ) to "Do Not Disturb Access"

            "wifi" -> buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Intent(Settings.Panel.ACTION_WIFI))
                }
                add(Intent(Settings.ACTION_WIFI_SETTINGS))
            } to "Wi-Fi Settings"

            "bluetooth" -> listOf(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) to "Bluetooth Settings"

            "mobile_data" -> buildList {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                }
                add(Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
                add(Intent(Settings.ACTION_WIRELESS_SETTINGS))
            } to "Mobile Data Settings"

            "hotspot" -> listOf(
                Intent().setClassName("com.android.settings", "com.android.settings.TetherSettings"),
                Intent(Settings.ACTION_WIRELESS_SETTINGS)
            ) to "Hotspot Settings"

            "airplane_mode" -> listOf(
                Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS),
                Intent(Settings.ACTION_WIRELESS_SETTINGS)
            ) to "Airplane Mode Settings"

            "display" -> listOf(Intent(Settings.ACTION_DISPLAY_SETTINGS)) to "Display Settings"

            "sound" -> buildList {
                add(Intent(Settings.ACTION_SOUND_SETTINGS))
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(Intent(Settings.Panel.ACTION_VOLUME))
                }
            } to "Sound Settings"

            "battery" -> listOf(
                Intent(Intent.ACTION_POWER_USAGE_SUMMARY),
                Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS)
            ) to "Battery Settings"

            "storage" -> listOf(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) to "Storage Settings"

            "apps" -> listOf(Intent(Settings.ACTION_APPLICATION_SETTINGS)) to "Apps Settings"

            "location" -> listOf(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) to "Location Settings"

            "notifications" -> listOf(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(
                    Settings.EXTRA_APP_PACKAGE,
                    context.packageName
                ),
                Intent(Settings.ACTION_SETTINGS)
            ) to "Notification Settings"

            "accessibility" -> listOf(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) to "Accessibility Settings"

            "date_time" -> listOf(Intent(Settings.ACTION_DATE_SETTINGS)) to "Date & Time Settings"

            "language" -> listOf(Intent(Settings.ACTION_LOCALE_SETTINGS)) to "Language Settings"

            "security" -> listOf(Intent(Settings.ACTION_SECURITY_SETTINGS)) to "Security Settings"

            "developer" -> listOf(Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS)) to "Developer Options"

            "about_phone" -> listOf(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS)) to "About Phone"

            else -> listOf(Intent(Settings.ACTION_SETTINGS)) to "Settings"
        }
    }

    private fun settingsIconKey(key: String): String = when (key) {
        "wifi", "mobile_data", "hotspot", "airplane_mode" -> "wifi"
        "bluetooth" -> "bluetooth"
        "battery" -> "battery"
        "display" -> "brightness"
        "sound" -> "volume"
        "location" -> "location"
        "about_phone" -> "device"
        else -> "settings"
    }
}
