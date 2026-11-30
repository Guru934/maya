package com.example.core

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.BatteryManager
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.example.core.intent.AssistantAction
import com.example.core.intent.LocalIntentRouter
import com.example.core.tools.DeviceControlTools
import com.example.core.voice.GeminiLiveVoiceManager
import com.example.data.local.AssistantLanguage
import com.example.data.remote.ChatbotRole
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DeviceControlToolsTest {

    private lateinit var context: Context
    private val router = LocalIntentRouter()

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
    }

    // =========================================================================
    // 1. Required Hindi / Hinglish Voice & Chat Command Routing
    // =========================================================================

    @Test
    fun localIntentRouter_routesRequiredHindiHinglishDeviceControlPhrases() {
        val wifiOff = router.route("wifi band karo", AssistantLanguage.BILINGUAL)
        assertNotNull("Expected match for 'wifi band karo'", wifiOff)
        assertEquals(AssistantAction.ToggleWifi(enable = false), wifiOff!!.action)

        val volUp = router.route("volume badha do", AssistantLanguage.BILINGUAL)
        assertNotNull("Expected match for 'volume badha do'", volUp)
        assertEquals(
            AssistantAction.AdjustVolume(direction = "up", stream = "media", percent = null),
            volUp!!.action
        )

        val battery = router.route("battery kitni hai", AssistantLanguage.BILINGUAL)
        assertNotNull("Expected match for 'battery kitni hai'", battery)
        assertEquals(AssistantAction.ReadBatteryLevel, battery!!.action)

        val torchOn = router.route("torch chalu karo", AssistantLanguage.BILINGUAL)
        assertNotNull("Expected match for 'torch chalu karo'", torchOn)
        assertEquals(
            AssistantAction.ToggleFlashlight(enabled = true, toggle = false),
            torchOn!!.action
        )

        val btSettings = router.route("bluetooth settings kholo", AssistantLanguage.BILINGUAL)
        assertNotNull("Expected match for 'bluetooth settings kholo'", btSettings)
        assertEquals(AssistantAction.OpenSettingsShortcut("bluetooth"), btSettings!!.action)
    }

    @Test
    fun localIntentRouter_routesAll14DeviceControlToolsEnglishAndHinglish() {
        // 1. open_settings
        assertEquals(
            AssistantAction.OpenSettingsShortcut("developer"),
            router.route("open developer options", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.OpenSettingsShortcut("airplane_mode"),
            router.route("airplane mode settings kholo", AssistantLanguage.BILINGUAL)?.action
        )

        // 2. get_connectivity_status
        assertEquals(
            AssistantAction.GetConnectivityStatus,
            router.route("check my connectivity status", AssistantLanguage.ENGLISH)?.action
        )

        // 3. toggle_wifi & toggle_bluetooth
        assertEquals(
            AssistantAction.ToggleWifi(enable = true),
            router.route("turn on wifi", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.ToggleBluetooth(enable = false),
            router.route("bluetooth band karo", AssistantLanguage.BILINGUAL)?.action
        )

        // 4. set_volume (exact %, stream, mute)
        assertEquals(
            AssistantAction.AdjustVolume(direction = "set", stream = "media", percent = 60),
            router.route("set volume to 60%", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.AdjustVolume(direction = "set", stream = "ring", percent = 80),
            router.route("ring volume 80%", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.AdjustVolume(direction = "mute", stream = "media", percent = null),
            router.route("mute volume", AssistantLanguage.ENGLISH)?.action
        )

        // 5. get_battery_status
        assertEquals(
            AssistantAction.ReadBatteryLevel,
            router.route("what's my battery percentage?", AssistantLanguage.ENGLISH)?.action
        )

        // 6. flashlight
        assertEquals(
            AssistantAction.ToggleFlashlight(enabled = false, toggle = false),
            router.route("turn off flashlight", AssistantLanguage.ENGLISH)?.action
        )

        // 7. set_ringer_mode & do_not_disturb
        assertEquals(
            AssistantAction.SetRingerMode("vibrate"),
            router.route("put phone on vibrate mode", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.SetDoNotDisturb(true),
            router.route("turn on do not disturb", AssistantLanguage.ENGLISH)?.action
        )

        // 8. set_brightness
        assertEquals(
            AssistantAction.SetBrightness(direction = "", percent = 70),
            router.route("set brightness to 70%", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.SetBrightness(direction = "up", percent = null),
            router.route("brightness badha do", AssistantLanguage.BILINGUAL)?.action
        )

        // 9. media_control
        assertEquals(
            AssistantAction.MediaControl("pause"),
            router.route("pause music", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.MediaControl("next"),
            router.route("next song", AssistantLanguage.ENGLISH)?.action
        )

        // 10. get_device_info
        assertEquals(
            AssistantAction.GetDeviceInfo,
            router.route("show my phone info", AssistantLanguage.ENGLISH)?.action
        )

        // 11. copy_to_clipboard & share_text
        val copyAction = router.route("copy last answer", AssistantLanguage.ENGLISH)?.action
        assertTrue(copyAction is AssistantAction.CopyToClipboard && copyAction.copyLastAnswer)

        val shareAction = router.route("share last answer", AssistantLanguage.ENGLISH)?.action
        assertTrue(shareAction is AssistantAction.ShareText && shareAction.shareLastAnswer)

        // 12. open_camera & open_gallery
        assertEquals(
            AssistantAction.OpenCamera("selfie"),
            router.route("take a selfie", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.OpenGallery,
            router.route("open gallery", AssistantLanguage.ENGLISH)?.action
        )

        // 13. where_am_i & share_location
        assertEquals(
            AssistantAction.WhereAmI,
            router.route("where am i", AssistantLanguage.ENGLISH)?.action
        )
        val shareLoc = router.route("share my location with Mom on whatsapp", AssistantLanguage.ENGLISH)?.action
        assertTrue("Expected ShareLocation action, got $shareLoc", shareLoc is AssistantAction.ShareLocation)
        assertTrue("Sharing location with a contact must require confirmation", shareLoc!!.isRiskyAction)

        // 14. launch_quick_actions
        assertEquals(
            AssistantAction.LaunchQuickAction("scan_qr"),
            router.route("scan a qr code", AssistantLanguage.ENGLISH)?.action
        )
        assertEquals(
            AssistantAction.LaunchQuickAction("upi_pay"),
            router.route("open google pay", AssistantLanguage.ENGLISH)?.action
        )
    }

    // =========================================================================
    // 2. DeviceControlTools Execution & Honesty Rule Verification
    // =========================================================================

    @Test
    fun openSettings_launchesCorrectIntentsAndFallsBackToMainSettings() {
        val launched = mutableListOf<Intent>()
        val tools = DeviceControlTools(context) { intent ->
            launched += intent
            Unit
        }

        val wifi = tools.openSettings("wifi")
        assertTrue(wifi.success)
        assertTrue(wifi.message.contains("Wi-Fi", ignoreCase = true))
        assertEquals(Settings.Panel.ACTION_WIFI, launched.last().action)

        val bt = tools.openSettings("bluetooth")
        assertTrue(bt.success)
        assertEquals(Settings.ACTION_BLUETOOTH_SETTINGS, launched.last().action)

        val dev = tools.openSettings("developer")
        assertTrue(dev.success)
        assertEquals(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS, launched.last().action)

        val about = tools.openSettings("about_phone")
        assertTrue(about.success)
        assertEquals(Settings.ACTION_DEVICE_INFO_SETTINGS, launched.last().action)

        // Verify fallback when primary intent fails
        val fallbackLaunched = mutableListOf<Intent>()
        val fallbackTools = DeviceControlTools(context) { intent ->
            fallbackLaunched += intent
            if (intent.action == Settings.ACTION_SETTINGS) Unit else null
        }
        val fallbackRes = fallbackTools.openSettings("hotspot")
        assertTrue(fallbackRes.success)
        assertTrue(fallbackRes.message.contains("main Settings", ignoreCase = true))
        assertEquals(Settings.ACTION_SETTINGS, fallbackLaunched.last().action)
    }

    @Test
    fun getConnectivityStatus_reportsRealWifiBluetoothDataAndInternetSummary() {
        val tools = DeviceControlTools(context) { Unit }
        val result = tools.getConnectivityStatus()

        assertTrue(result.success)
        assertTrue(result.message.contains("Wi-Fi", ignoreCase = true))
        assertTrue(result.message.contains("Bluetooth", ignoreCase = true))
        assertTrue(
            result.message.contains("Mobile data", ignoreCase = true) ||
                result.message.contains("Airplane mode", ignoreCase = true)
        )
        assertNotNull(result.toolCard)
        assertEquals("Connectivity", result.toolCard!!.title)
    }

    @Test
    fun toggleWifiAndBluetooth_followAndroidHonestyRuleNeverFakingSilentToggles() {
        val launched = mutableListOf<Intent>()
        val tools = DeviceControlTools(context) { intent ->
            launched += intent
            Unit
        }

        val wifiRes = tools.toggleWifi(enable = false)
        assertTrue(wifiRes.success)
        assertEquals(Settings.Panel.ACTION_WIFI, launched.last().action)
        assertFalse(
            "Must never pretend Wi-Fi was turned off silently",
            wifiRes.message.contains("turned off Wi-Fi", ignoreCase = true)
        )
        assertTrue(
            "Must honestly report state and tell user what to tap",
            wifiRes.message.contains("Wi-Fi", ignoreCase = true) &&
                wifiRes.message.contains("panel", ignoreCase = true)
        )

        // Grant BLUETOOTH_CONNECT and verify Bluetooth turn-on uses ACTION_REQUEST_ENABLE when BT is off
        val app = ApplicationProvider.getApplicationContext<Application>()
        Shadows.shadowOf(app).grantPermissions(android.Manifest.permission.BLUETOOTH_CONNECT)

        val btOnRes = tools.toggleBluetooth(enable = true)
        assertTrue(btOnRes.success)
        assertTrue(
            "Expected ACTION_REQUEST_ENABLE or ACTION_BLUETOOTH_SETTINGS, got ${launched.last().action}",
            launched.last().action == BluetoothAdapter.ACTION_REQUEST_ENABLE ||
                launched.last().action == Settings.ACTION_BLUETOOTH_SETTINGS
        )
        assertFalse(
            "Must never claim silent Bluetooth toggle",
            btOnRes.message.contains("turned on Bluetooth silently", ignoreCase = true)
        )
    }

    @Test
    fun setVolume_adjustsMediaAndAlarmVolumeAndProvidesUndoCard() {
        val tools = DeviceControlTools(context) { Unit }

        val mediaRes = tools.setVolume(direction = "set", stream = "media", percent = 60)
        assertTrue(mediaRes.success)
        assertTrue(mediaRes.message.contains("Media volume", ignoreCase = true))
        assertNotNull(mediaRes.toolCard)
        assertEquals("Undo", mediaRes.toolCard!!.actionButtonLabel)
        assertNotNull(mediaRes.toolCard!!.progressFraction)
        assertTrue(mediaRes.toolCard!!.followUpAction is AssistantAction.AdjustVolume)

        val alarmRes = tools.setVolume(direction = "up", stream = "alarm")
        assertTrue(alarmRes.success)
        assertTrue(alarmRes.message.contains("Alarm volume", ignoreCase = true))
    }

    @Test
    fun getBatteryStatus_reportsPercentageAndAddsGentleLowBatterySuggestion() {
        val tools = DeviceControlTools(context) { Unit }

        // Sticky broadcast with 14% discharging -> must trigger gentle suggestion
        val lowIntent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_LEVEL, 14)
            putExtra(BatteryManager.EXTRA_SCALE, 100)
            putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_DISCHARGING)
        }
        @Suppress("DEPRECATION")
        context.sendStickyBroadcast(lowIntent)

        val lowRes = tools.getBatteryStatus()
        assertTrue(lowRes.success)
        assertTrue(lowRes.message.contains("14%"))
        assertTrue(lowRes.message.contains("not charging", ignoreCase = true))
        assertTrue(
            "Expected gentle low-battery suggestion below 20%",
            lowRes.message.contains("charger", ignoreCase = true) ||
                lowRes.message.contains("Battery Saver", ignoreCase = true)
        )
        assertEquals("Battery Saver", lowRes.toolCard?.actionButtonLabel)

        // Sticky broadcast with 62% charging -> no low-battery warning
        val chargingIntent = Intent(Intent.ACTION_BATTERY_CHANGED).apply {
            putExtra(BatteryManager.EXTRA_LEVEL, 62)
            putExtra(BatteryManager.EXTRA_SCALE, 100)
            putExtra(BatteryManager.EXTRA_STATUS, BatteryManager.BATTERY_STATUS_CHARGING)
        }
        @Suppress("DEPRECATION")
        context.sendStickyBroadcast(chargingIntent)

        val chargingRes = tools.getBatteryStatus()
        assertTrue(chargingRes.success)
        assertTrue(chargingRes.message.contains("62%"))
        assertTrue(chargingRes.message.contains("charging", ignoreCase = true))
        assertFalse(chargingRes.message.contains("getting low", ignoreCase = true))
    }

    @Test
    fun flashlight_handlesPhoneWithoutFlashGracefully() {
        val tools = DeviceControlTools(context) { Unit }
        val res = tools.flashlight(enabled = true)
        // Robolectric default CameraManager has no cameras with flash
        assertFalse(res.success)
        assertTrue(res.message.contains("flashlight", ignoreCase = true))
        assertEquals("Flashlight", res.toolCard?.title)
    }

    @Test
    fun ringerSilentAndDoNotDisturb_explainAndOpenPermissionWhenPolicyAccessMissing() {
        val launched = mutableListOf<Intent>()
        val tools = DeviceControlTools(context) { intent ->
            launched += intent
            Unit
        }

        val silentRes = tools.setRingerMode("silent", autoOpenPermissionScreen = true)
        assertFalse(silentRes.success)
        assertTrue(silentRes.needsDndPolicyPermission)
        assertTrue(silentRes.message.contains("Do Not Disturb access", ignoreCase = true))
        assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, launched.last().action)

        val dndRes = tools.setDoNotDisturb(enabled = true, autoOpenPermissionScreen = true)
        assertFalse(dndRes.success)
        assertTrue(dndRes.needsDndPolicyPermission)
        assertEquals(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS, launched.last().action)

        // Vibrate mode works without DND policy access
        val vibrateRes = tools.setRingerMode("vibrate")
        assertTrue(vibrateRes.success)
        assertTrue(vibrateRes.message.contains("Vibrate", ignoreCase = true))
    }

    @Test
    fun setBrightness_withoutWriteSettingsPermissionExplainsAndDoesNotCrash() {
        val launched = mutableListOf<Intent>()
        val deniedTools = DeviceControlTools(
            context = context,
            canWriteSettings = { false },
            intentLauncher = { intent ->
                launched += intent
                Unit
            }
        )

        val deniedRes = deniedTools.setBrightness(percent = 70, autoOpenPermissionScreen = true)
        assertFalse(deniedRes.success)
        assertTrue(deniedRes.needsWriteSettingsPermission)
        assertTrue(deniedRes.message.contains("Modify System Settings", ignoreCase = true))
        assertEquals(Settings.ACTION_MANAGE_WRITE_SETTINGS, launched.last().action)

        val grantedTools = DeviceControlTools(
            context = context,
            canWriteSettings = { true },
            intentLauncher = { Unit }
        )
        val grantedRes = grantedTools.setBrightness(percent = 70)
        assertTrue(grantedRes.success)
        assertTrue(grantedRes.message.contains("70%"))
        assertEquals("Undo", grantedRes.toolCard?.actionButtonLabel)
    }

    @Test
    fun mediaControl_dispatchesMediaKeysAndReturnsToggleCard() {
        val tools = DeviceControlTools(context) { Unit }

        val pauseRes = tools.mediaControl("pause")
        assertTrue(pauseRes.success)
        assertTrue(pauseRes.message.contains("Paused", ignoreCase = true))
        assertEquals("Play", pauseRes.toolCard?.actionButtonLabel)

        val nextRes = tools.mediaControl("next")
        assertTrue(nextRes.success)
        assertTrue(nextRes.message.contains("next track", ignoreCase = true))
    }

    @Test
    fun getDeviceInfo_reportsModelAndroidVersionStorageRamAndUptime() {
        val tools = DeviceControlTools(context) { Unit }
        val res = tools.getDeviceInfo()

        assertTrue(res.success)
        assertTrue(res.message.contains("Android", ignoreCase = true))
        assertTrue(res.message.contains("Storage:", ignoreCase = true))
        assertTrue(res.message.contains("Memory:", ignoreCase = true))
        assertTrue(res.message.contains("Uptime:", ignoreCase = true))
        assertEquals("About Phone", res.toolCard?.actionButtonLabel)
    }

    @Test
    fun copyToClipboardAndShareText_workEndToEnd() {
        val launched = mutableListOf<Intent>()
        val tools = DeviceControlTools(context) { intent ->
            launched += intent
            Unit
        }

        val copyRes = tools.copyToClipboard("Maya reminder summary")
        assertTrue(copyRes.success)
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals("Maya reminder summary", cm.primaryClip?.getItemAt(0)?.text?.toString())

        val shareRes = tools.shareText("Hello from Maya")
        assertTrue(shareRes.success)
        assertEquals(Intent.ACTION_CHOOSER, launched.last().action)
    }

    @Test
    fun openCameraAndGallery_launchCorrectSystemIntents() {
        val launched = mutableListOf<Intent>()
        val tools = DeviceControlTools(context) { intent ->
            launched += intent
            Unit
        }

        val selfie = tools.openCamera("selfie")
        assertTrue(selfie.success)
        assertEquals(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA, launched.last().action)
        assertTrue(launched.last().getBooleanExtra("android.intent.extra.USE_FRONT_CAMERA", false))

        val video = tools.openCamera("video")
        assertTrue(video.success)
        assertEquals(MediaStore.INTENT_ACTION_VIDEO_CAMERA, launched.last().action)

        val gallery = tools.openGallery()
        assertTrue(gallery.success)
        assertEquals(Intent.ACTION_VIEW, launched.last().action)
    }

    @Test
    fun whereAmIAndShareLocation_requestLocationPermissionFirst() {
        val tools = DeviceControlTools(context) { Unit }

        val where = tools.whereAmI()
        assertFalse(where.success)
        assertTrue(where.needsLocationPermission)
        assertTrue(where.message.contains("Location permission", ignoreCase = true))

        val shareLoc = tools.shareLocation(channel = "maps")
        assertFalse(shareLoc.success)
        assertTrue(shareLoc.needsLocationPermission)
    }

    @Test
    fun launchQuickAction_fallsBackToPlayStoreWhenTargetAppsMissing() {
        val launched = mutableListOf<Intent>()
        val tools = DeviceControlTools(context) { intent ->
            launched += intent
            Unit
        }

        val translate = tools.launchQuickAction("translate")
        assertFalse(translate.success)
        assertTrue(translate.message.contains("Play Store", ignoreCase = true))
        assertTrue(launched.last().dataString?.contains("Google%20Translate") == true)

        val upi = tools.launchQuickAction("upi_pay")
        assertFalse(upi.success)
        assertTrue(upi.message.contains("Play Store", ignoreCase = true))
        assertTrue(launched.last().dataString?.contains("Google%20Pay") == true)
    }

    // =========================================================================
    // 3. Gemini Live Parity & Honesty Rule Instruction
    // =========================================================================

    @Test
    fun geminiLiveVoiceManager_mapsAll14DeviceControlToolsAndIncludesHonestyRule() {
        assertEquals(
            AssistantAction.OpenSettingsShortcut("wifi"),
            GeminiLiveVoiceManager.mapFunctionCallToAction("open_settings", mapOf("page" to JsonPrimitive("wifi")))
        )
        assertEquals(
            AssistantAction.GetConnectivityStatus,
            GeminiLiveVoiceManager.mapFunctionCallToAction("get_connectivity_status", emptyMap())
        )
        assertEquals(
            AssistantAction.ToggleWifi(false),
            GeminiLiveVoiceManager.mapFunctionCallToAction("toggle_wifi", mapOf("enable" to JsonPrimitive(false)))
        )
        assertEquals(
            AssistantAction.ToggleBluetooth(true),
            GeminiLiveVoiceManager.mapFunctionCallToAction("toggle_bluetooth", mapOf("enable" to JsonPrimitive(true)))
        )
        assertEquals(
            AssistantAction.AdjustVolume(direction = "set", stream = "ring", percent = 55),
            GeminiLiveVoiceManager.mapFunctionCallToAction(
                "set_volume",
                mapOf("stream" to JsonPrimitive("ring"), "level" to JsonPrimitive(55))
            )
        )
        assertEquals(
            AssistantAction.ReadBatteryLevel,
            GeminiLiveVoiceManager.mapFunctionCallToAction("get_battery_status", emptyMap())
        )
        assertEquals(
            AssistantAction.ToggleFlashlight(enabled = true, toggle = false),
            GeminiLiveVoiceManager.mapFunctionCallToAction("flashlight", mapOf("mode" to JsonPrimitive("on")))
        )
        assertEquals(
            AssistantAction.SetRingerMode("vibrate"),
            GeminiLiveVoiceManager.mapFunctionCallToAction("set_ringer_mode", mapOf("mode" to JsonPrimitive("vibrate")))
        )
        assertEquals(
            AssistantAction.SetDoNotDisturb(true),
            GeminiLiveVoiceManager.mapFunctionCallToAction("do_not_disturb", mapOf("enabled" to JsonPrimitive(true)))
        )
        assertEquals(
            AssistantAction.SetBrightness(direction = "", percent = 80),
            GeminiLiveVoiceManager.mapFunctionCallToAction("set_brightness", mapOf("level" to JsonPrimitive(80)))
        )
        assertEquals(
            AssistantAction.MediaControl("next"),
            GeminiLiveVoiceManager.mapFunctionCallToAction("media_control", mapOf("command" to JsonPrimitive("next")))
        )
        assertEquals(
            AssistantAction.GetDeviceInfo,
            GeminiLiveVoiceManager.mapFunctionCallToAction("get_device_info", emptyMap())
        )
        assertEquals(
            AssistantAction.ShareText(text = "", shareLastAnswer = true),
            GeminiLiveVoiceManager.mapFunctionCallToAction("share_text", mapOf("last_answer" to JsonPrimitive(true)))
        )
        assertEquals(
            AssistantAction.CopyToClipboard(text = "hello", copyLastAnswer = false),
            GeminiLiveVoiceManager.mapFunctionCallToAction("copy_to_clipboard", mapOf("text" to JsonPrimitive("hello")))
        )
        assertEquals(
            AssistantAction.OpenCamera("video"),
            GeminiLiveVoiceManager.mapFunctionCallToAction("open_camera", mapOf("mode" to JsonPrimitive("video")))
        )
        assertEquals(
            AssistantAction.OpenGallery,
            GeminiLiveVoiceManager.mapFunctionCallToAction("open_gallery", emptyMap())
        )
        assertEquals(
            AssistantAction.WhereAmI,
            GeminiLiveVoiceManager.mapFunctionCallToAction("where_am_i", emptyMap())
        )
        assertEquals(
            AssistantAction.ShareLocation(channel = "whatsapp", recipient = "Mom"),
            GeminiLiveVoiceManager.mapFunctionCallToAction(
                "share_location",
                mapOf("channel" to JsonPrimitive("whatsapp"), "recipient" to JsonPrimitive("Mom"))
            )
        )
        assertEquals(
            AssistantAction.LaunchQuickAction("scan_qr"),
            GeminiLiveVoiceManager.mapFunctionCallToAction("launch_quick_actions", mapOf("action" to JsonPrimitive("scan_qr")))
        )

        val livePrompt = GeminiLiveVoiceManager.buildLiveSystemInstruction(
            language = AssistantLanguage.BILINGUAL,
            role = ChatbotRole.entries.first(),
            contactNames = emptyList(),
            installedApps = emptyList(),
            memoryContext = emptyList(),
            workspaceContext = ""
        )
        assertTrue(
            "Live system instruction must enforce the Android Honesty Rule",
            livePrompt.contains("I can't do that directly, but here's the fastest way", ignoreCase = true)
        )
    }
}
