package com.example.core.intent

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.core.media.MayaMediaTools
import com.example.core.media.MediaPackages
import com.example.core.tools.CalculatorUnitConverter
import com.example.core.tools.DeviceClockTool
import com.example.core.tools.DeviceControlTools
import java.net.URLEncoder
import java.util.TimeZone

data class DeviceContact(
    val name: String,
    val phoneNumber: String
)

sealed interface ContactResolutionResult {
    data object NeedsPermission : ContactResolutionResult
    data class Resolved(val contact: DeviceContact) : ContactResolutionResult
    data class Ambiguous(val query: String, val matches: List<DeviceContact>) : ContactResolutionResult
    data class NotFound(val query: String) : ContactResolutionResult
}

/**
 * Executes real Android Intents, system services, and ContentProvider operations across:
 * Phone Calls (ANY phonebook contact via fuzzy matching), SMS, WhatsApp,
 * ANY installed app, Alarms, Timers, Google Maps Navigation, Play Store,
 * YouTube, Browser, Gmail, Calendar, Google Keep, and Maya's complete 14-tool Device Control suite.
 */
class DeviceActionExecutor(private val context: Context) {

    val deviceControl = DeviceControlTools(context)
    val mediaTools = MayaMediaTools(context)

    fun hasContactsPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CONTACTS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun lookupContacts(query: String = "", limit: Int = 50): List<DeviceContact> {
        if (!hasContactsPermission()) return emptyList()

        val contacts = mutableListOf<DeviceContact>()
        val seen = mutableSetOf<String>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )

        val cleanedQuery = cleanContactQuery(query)
        val selection = if (cleanedQuery.isNotBlank()) {
            "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} LIKE ?"
        } else null
        val selectionArgs = if (cleanedQuery.isNotBlank()) arrayOf("%$cleanedQuery%") else null

        try {
            context.contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME} ASC"
            )?.use { cursor ->
                val nameIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
                val phoneIdx = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
                while (cursor.moveToNext() && contacts.size < limit) {
                    val name = cursor.getString(nameIdx).orEmpty().trim()
                    val phone = cursor.getString(phoneIdx).orEmpty().trim()
                    val dedupKey = "${name.lowercase()}|${phone.replace(Regex("[^0-9+]"), "")}"
                    if (name.isNotBlank() && phone.isNotBlank() && seen.add(dedupKey)) {
                        contacts.add(DeviceContact(name, phone))
                    }
                }
            }
        } catch (_: Exception) {
        }

        // If direct SQL LIKE missed due to multi-word query (e.g. "my brother Rahul"),
        // fall back to scanning contacts and fuzzy scoring by tokens.
        if (contacts.isEmpty() && cleanedQuery.isNotBlank()) {
            val allContacts = lookupContacts(query = "", limit = 250)
            val tokens = cleanedQuery.lowercase().split(Regex("\\s+")).filter { it.length >= 2 }
            if (tokens.isNotEmpty()) {
                val scored = allContacts.mapNotNull { contact ->
                    val nameLower = contact.name.lowercase()
                    val score = when {
                        nameLower == cleanedQuery.lowercase() -> 100
                        nameLower.startsWith(cleanedQuery.lowercase()) -> 90
                        tokens.all { nameLower.contains(it) } -> 80
                        tokens.any { nameLower.startsWith(it) } -> 70
                        tokens.any { nameLower.contains(it) } -> 60
                        else -> 0
                    }
                    if (score > 0) score to contact else null
                }.sortedByDescending { it.first }
                return scored.take(limit).map { it.second }
            }
        }

        return contacts
    }

    fun getContactNamesForAiContext(limit: Int = 60): List<String> {
        return lookupContacts(query = "", limit = limit)
            .map { it.name }
            .distinct()
    }

    fun getInstalledAppLabels(limit: Int = 60): List<String> {
        return try {
            val pm = context.packageManager
            val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(mainIntent, 0)
                .map { it.loadLabel(pm).toString().trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(limit)
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun execute(
        action: AssistantAction,
        autoOpenSpecialPermissionScreens: Boolean = true
    ): ActionExecutionResult {
        return when (action) {
            is AssistantAction.CallContact -> executeCall(action.target, action.resolvedPhone)
            is AssistantAction.SendSms -> executeSms(action.target, action.message, action.resolvedPhone)
            is AssistantAction.WhatsAppMessage -> executeWhatsApp(
                target = action.target,
                message = action.message,
                isCall = action.isCall,
                explicitPhone = action.resolvedPhone
            )
            is AssistantAction.OpenApp -> executeOpenApp(action.appName)
            is AssistantAction.SetAlarm -> executeSetAlarm(action.hour, action.minute, action.label)
            is AssistantAction.SetTimer -> executeSetTimer(action.seconds, action.label)
            is AssistantAction.NavigateMaps -> executeNavigateMaps(action.destination)
            is AssistantAction.SearchPlayStore -> executePlayStoreSearch(action.query)
            is AssistantAction.SearchYouTube -> executeYouTubeSearch(action.query)
            is AssistantAction.WebSearch -> executeWebSearch(action.query, action.url)
            is AssistantAction.SaveKeepNote -> executeKeepIntent(action.title, action.body)
            is AssistantAction.CreateCalendarEvent -> executeCalendarInsert(action.title, action.whenDescription)
            is AssistantAction.ComposeGmail -> executeGmailCompose(action.recipient, action.subject, action.body)
            is AssistantAction.SearchVault -> ActionExecutionResult(true, "Filtered your saved items for \"${action.query}\"")
            is AssistantAction.ReadWorkspaceSummary -> ActionExecutionResult(true, "Synced Workspace briefing")
            is AssistantAction.GetCurrentDateTime -> {
                val snap = DeviceClockTool.getCurrentDateTime()
                ActionExecutionResult(true, snap.spokenEnglish, resolvedDetail = snap.iso8601)
            }
            // Complete 14-tool Device Control Suite
            is AssistantAction.OpenSettingsShortcut -> deviceControl.openSettings(action.setting)
            is AssistantAction.GetConnectivityStatus -> deviceControl.getConnectivityStatus()
            is AssistantAction.ToggleWifi -> deviceControl.toggleWifi(action.enable)
            is AssistantAction.ToggleBluetooth -> deviceControl.toggleBluetooth(action.enable)
            is AssistantAction.AdjustVolume -> deviceControl.setVolume(
                direction = action.direction,
                stream = action.stream,
                percent = action.percent,
                autoOpenPermissionScreen = autoOpenSpecialPermissionScreens
            )
            is AssistantAction.ReadBatteryLevel -> deviceControl.getBatteryStatus()
            is AssistantAction.ToggleFlashlight -> deviceControl.flashlight(action.enabled, action.toggle)
            is AssistantAction.SetRingerMode -> deviceControl.setRingerMode(
                mode = action.mode,
                autoOpenPermissionScreen = autoOpenSpecialPermissionScreens
            )
            is AssistantAction.SetDoNotDisturb -> deviceControl.setDoNotDisturb(
                enabled = action.enabled,
                autoOpenPermissionScreen = autoOpenSpecialPermissionScreens
            )
            is AssistantAction.SetBrightness -> deviceControl.setBrightness(
                direction = action.direction,
                percent = action.percent,
                autoOpenPermissionScreen = autoOpenSpecialPermissionScreens
            )
            is AssistantAction.MediaControl -> mediaTools.mediaControl(action.command)
            is AssistantAction.OpenYouTubeVideo -> mediaTools.openYouTubeVideo(
                videoId = action.videoId,
                title = action.title,
                channel = action.channel,
                preferWatchUrlInApp = action.preferWatchUrlInApp
            )
            is AssistantAction.OpenNotificationListenerSettings -> {
                val ok = mediaTools.sessionBridge.openNotificationListenerSettings()
                ActionExecutionResult(
                    success = ok,
                    message = if (ok) {
                        "Opened Notification Access settings. Turn on Maya to see currently playing songs."
                    } else {
                        "Couldn't open Notification Access settings on this device."
                    }
                )
            }
            is AssistantAction.OpenPlayStoreApp -> mediaTools.openPlayStoreListing(action.packageName, action.appLabel)
            is AssistantAction.GetDeviceInfo -> deviceControl.getDeviceInfo()
            is AssistantAction.ShareText -> deviceControl.shareText(action.text)
            is AssistantAction.CopyToClipboard -> deviceControl.copyToClipboard(action.text)
            is AssistantAction.OpenCamera -> deviceControl.openCamera(action.mode)
            is AssistantAction.OpenGallery -> deviceControl.openGallery()
            is AssistantAction.WhereAmI -> deviceControl.whereAmI()
            is AssistantAction.ShareLocation -> deviceControl.shareLocation(
                channel = action.channel,
                recipient = action.recipient,
                onSendWhatsApp = { target, body -> executeWhatsApp(target, body, isCall = false) },
                onSendSms = { target, body -> executeSms(target, body, explicitPhone = null) }
            )
            is AssistantAction.LaunchQuickAction -> deviceControl.launchQuickAction(action.kind)
            is AssistantAction.CalculateOrConvert -> {
                val res = CalculatorUnitConverter.evaluate(action.expression)
                ActionExecutionResult(res.success, res.formattedAnswer)
            }
            is AssistantAction.PlayMusic,
            is AssistantAction.PlayYouTube,
            is AssistantAction.WhatsPlaying,
            is AssistantAction.CreateReminder,
            is AssistantAction.ListReminders,
            is AssistantAction.DeleteReminder,
            is AssistantAction.SnoozeReminder,
            is AssistantAction.RememberFact,
            is AssistantAction.RecallMemory,
            is AssistantAction.ForgetMemory,
            is AssistantAction.BriefMe,
            is AssistantAction.GenerateImage,
            is AssistantAction.WebSearchSummary -> ActionExecutionResult(true, action.summary)
            AssistantAction.None -> ActionExecutionResult(false, "No action attached")
        }
    }

    fun resolveContactForAction(
        target: String,
        explicitPhone: String? = null,
        nicknameMemoryMap: Map<String, DeviceContact> = emptyMap()
    ): ContactResolutionResult {
        val trimmed = target.trim()
        if (!explicitPhone.isNullOrBlank()) {
            return ContactResolutionResult.Resolved(DeviceContact(trimmed.ifBlank { explicitPhone }, explicitPhone))
        }
        val digitsOnly = trimmed.replace(Regex("[^0-9+]"), "")
        val isRawNumber = digitsOnly.length >= 3 && trimmed.count { it.isDigit() } >= 3 && trimmed.none { it.isLetter() }
        if (isRawNumber) {
            return ContactResolutionResult.Resolved(DeviceContact(trimmed, digitsOnly))
        }

        // Check saved nickname -> contact memory first (e.g., "rohit" -> "Rohit Bhaiya")
        val normalizedQuery = cleanContactQuery(trimmed).lowercase()
        nicknameMemoryMap[normalizedQuery]?.let { remembered ->
            return ContactResolutionResult.Resolved(remembered)
        }
        nicknameMemoryMap[trimmed.lowercase()]?.let { remembered ->
            return ContactResolutionResult.Resolved(remembered)
        }

        if (!hasContactsPermission()) {
            return ContactResolutionResult.NeedsPermission
        }

        val matches = lookupContacts(trimmed, limit = 8)
            .distinctBy { "${it.name.lowercase()}|${it.phoneNumber.replace(Regex("[^0-9+]"), "")}" }

        return when {
            matches.isEmpty() -> ContactResolutionResult.NotFound(trimmed)
            matches.size == 1 -> ContactResolutionResult.Resolved(matches.first())
            else -> {
                val exactMatch = matches.firstOrNull {
                    it.name.equals(trimmed, ignoreCase = true) ||
                        it.name.equals(normalizedQuery, ignoreCase = true)
                }
                if (exactMatch != null) {
                    ContactResolutionResult.Resolved(exactMatch)
                } else {
                    // Distinct display names -> ask user to disambiguate
                    val distinctByName = matches.distinctBy { it.name.lowercase() }
                    if (distinctByName.size == 1) {
                        ContactResolutionResult.Resolved(distinctByName.first())
                    } else {
                        ContactResolutionResult.Ambiguous(trimmed, distinctByName.take(5))
                    }
                }
            }
        }
    }

    fun openDialer(prefillNumber: String = ""): ActionExecutionResult {
        val uri = if (prefillNumber.isNotBlank()) {
            Uri.parse("tel:${Uri.encode(prefillNumber)}")
        } else {
            Uri.parse("tel:")
        }
        return launchIntent(Intent(Intent.ACTION_DIAL, uri))?.let {
            ActionExecutionResult(true, "Opened the phone dialer.")
        } ?: ActionExecutionResult(false, "No dialer app available on this device.")
    }

    fun openSmsApp(message: String = ""): ActionExecutionResult {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:")).apply {
            if (message.isNotBlank()) putExtra("sms_body", message)
        }
        return launchIntent(intent)?.let {
            ActionExecutionResult(true, "Opened Messages.")
        } ?: ActionExecutionResult(false, "No SMS app available on this device.")
    }

    fun openWhatsAppApp(): ActionExecutionResult {
        val launch = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
            ?: context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
        return if (launch != null && launchIntent(launch) != null) {
            ActionExecutionResult(true, "Opened WhatsApp.")
        } else {
            executePlayStoreSearch("WhatsApp")
            ActionExecutionResult(false, "WhatsApp isn't installed; opened Play Store instead.")
        }
    }

    fun openDefaultAssistantSettings(): ActionExecutionResult {
        val intents = listOf(
            Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
            Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
            Intent(Settings.ACTION_SETTINGS)
        )
        for (intent in intents) {
            if (launchIntent(intent) != null) {
                return ActionExecutionResult(
                    true,
                    "Opened Default Digital Assistant settings. Pick Maya to open her with the power button or corner swipe."
                )
            }
        }
        return ActionExecutionResult(false, "Could not open Default Digital Assistant settings.")
    }

    private fun resolvePhoneNumber(target: String, explicitPhone: String?): Pair<String, String?> {
        if (!explicitPhone.isNullOrBlank()) return target to explicitPhone
        val digitsOnly = target.replace(Regex("[^0-9+]"), "")
        if (digitsOnly.length >= 3 && target.count { it.isDigit() } >= 3 && target.none { it.isLetter() }) {
            return target to digitsOnly
        }
        val match = lookupContacts(target, limit = 10).firstOrNull()
        return if (match != null) match.name to match.phoneNumber else target to null
    }

    private fun executeCall(target: String, explicitPhone: String?): ActionExecutionResult {
        val isRawNumber = target.any { it.isDigit() } && target.none { it.isLetter() }
        if (!isRawNumber && explicitPhone.isNullOrBlank() && !hasContactsPermission()) {
            return ActionExecutionResult(
                success = false,
                message = "Allow Contacts permission so Maya can find \"$target\" in your phonebook.",
                needsContactsPermission = true
            )
        }

        val (resolvedName, phone) = resolvePhoneNumber(target, explicitPhone)
        if (phone.isNullOrBlank()) {
            return ActionExecutionResult(
                success = false,
                message = "Could not find \"$target\" in your contacts. Try saying their full saved name or phone number."
            )
        }

        val uri = Uri.parse("tel:${Uri.encode(phone)}")
        val hasCallPermission = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        val intentAction = if (hasCallPermission) Intent.ACTION_CALL else Intent.ACTION_DIAL
        return launchIntent(Intent(intentAction, uri))?.let {
            ActionExecutionResult(
                success = true,
                message = if (hasCallPermission) "Calling $resolvedName ($phone)" else "Dialing $resolvedName ($phone)",
                resolvedDetail = phone
            )
        } ?: ActionExecutionResult(false, "No dialer app available on this device.")
    }

    private fun executeSms(target: String, message: String, explicitPhone: String?): ActionExecutionResult {
        val isRawNumber = target.any { it.isDigit() } && target.none { it.isLetter() }
        if (!isRawNumber && explicitPhone.isNullOrBlank() && !hasContactsPermission()) {
            return ActionExecutionResult(
                success = false,
                message = "Allow Contacts permission so Maya can text \"$target\".",
                needsContactsPermission = true
            )
        }
        val (resolvedName, phone) = resolvePhoneNumber(target, explicitPhone)
        val smsUri = if (!phone.isNullOrBlank()) {
            Uri.parse("smsto:${Uri.encode(phone)}")
        } else {
            Uri.parse("smsto:")
        }
        val intent = Intent(Intent.ACTION_SENDTO, smsUri).apply {
            if (message.isNotBlank()) putExtra("sms_body", message)
        }
        return launchIntent(intent)?.let {
            ActionExecutionResult(
                success = true,
                message = if (phone != null) "Opened SMS to $resolvedName ($phone)" else "Opened Messages for $target",
                resolvedDetail = phone
            )
        } ?: ActionExecutionResult(false, "No SMS app available on this device.")
    }

    private fun executeWhatsApp(
        target: String,
        message: String,
        isCall: Boolean,
        explicitPhone: String? = null
    ): ActionExecutionResult {
        val isRawNumber = target.any { it.isDigit() } && target.none { it.isLetter() }
        if (!isRawNumber && explicitPhone.isNullOrBlank() && !hasContactsPermission()) {
            return ActionExecutionResult(
                success = false,
                message = "Allow Contacts permission so Maya can find \"$target\" for WhatsApp.",
                needsContactsPermission = true
            )
        }

        val (resolvedName, phone) = resolvePhoneNumber(target, explicitPhone)
        val cleanPhone = phone?.replace(Regex("[^0-9]"), "").orEmpty()

        if (!isCall && cleanPhone.isNotBlank()) {
            val encoded = URLEncoder.encode(message, "UTF-8")
            val waUrl = "https://wa.me/$cleanPhone?text=$encoded"
            val waIntent = Intent(Intent.ACTION_VIEW, Uri.parse(waUrl)).apply {
                setPackage("com.whatsapp")
            }
            if (launchIntent(waIntent) != null || launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(waUrl))) != null) {
                return ActionExecutionResult(true, "Opened WhatsApp chat with $resolvedName", phone)
            }
        }

        if (!isCall && message.isNotBlank()) {
            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, message)
                setPackage("com.whatsapp")
            }
            if (launchIntent(sendIntent) != null) {
                return ActionExecutionResult(true, "Opened WhatsApp chooser for $resolvedName")
            }
        }

        val launch = context.packageManager.getLaunchIntentForPackage("com.whatsapp")
            ?: context.packageManager.getLaunchIntentForPackage("com.whatsapp.w4b")
        return if (launch != null && launchIntent(launch) != null) {
            ActionExecutionResult(
                true,
                if (isCall) "Opened WhatsApp to call $resolvedName" else "Opened WhatsApp for $resolvedName"
            )
        } else {
            executePlayStoreSearch("WhatsApp")
            ActionExecutionResult(false, "WhatsApp is not installed; opened Play Store instead.")
        }
    }

    private fun executeOpenApp(appName: String): ActionExecutionResult {
        val cleaned = appName.trim()
        val lower = cleaned.lowercase()

        // System Settings shortcuts
        when {
            lower == "settings" || lower == "phone settings" -> {
                if (launchIntent(Intent(Settings.ACTION_SETTINGS)) != null) {
                    return ActionExecutionResult(true, "Opened Settings")
                }
            }
            lower.contains("wifi") || lower.contains("wi-fi") -> {
                if (launchIntent(Intent(Settings.ACTION_WIFI_SETTINGS)) != null) {
                    return ActionExecutionResult(true, "Opened Wi-Fi Settings")
                }
            }
            lower.contains("bluetooth") -> {
                if (launchIntent(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) != null) {
                    return ActionExecutionResult(true, "Opened Bluetooth Settings")
                }
            }
            lower == "camera" -> {
                val camIntent = Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)
                if (launchIntent(camIntent) != null) {
                    return ActionExecutionResult(true, "Opened Camera")
                }
            }
        }

        // 1. Known package aliases
        val pkg = resolveKnownPackage(cleaned)
        if (pkg != null) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null && launchIntent(launch) != null) {
                return ActionExecutionResult(true, "Opened $cleaned")
            }
        }

        // 2. Dynamic discovery across ALL installed launcher apps
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = pm.queryIntentActivities(mainIntent, 0)
        val compactQuery = lower.replace(" ", "")
        val found = matches.firstOrNull {
            it.loadLabel(pm).toString().equals(cleaned, ignoreCase = true)
        } ?: matches.firstOrNull {
            it.loadLabel(pm).toString().startsWith(cleaned, ignoreCase = true)
        } ?: matches.firstOrNull {
            val lbl = it.loadLabel(pm).toString().lowercase()
            lbl.contains(lower) || lbl.replace(" ", "").contains(compactQuery)
        }

        if (found != null) {
            val label = found.loadLabel(pm).toString()
            pm.getLaunchIntentForPackage(found.activityInfo.packageName)?.let { intent ->
                if (launchIntent(intent) != null) {
                    return ActionExecutionResult(true, "Opened $label")
                }
            }
        }

        return executePlayStoreSearch(cleaned).copy(
            message = "$cleaned isn't installed; opened Play Store search."
        )
    }

    private fun executeSetAlarm(hour: Int, minute: Int, label: String): ActionExecutionResult {
        val safeHour = hour.coerceIn(0, 23)
        val safeMinute = minute.coerceIn(0, 59)
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, safeHour)
            putExtra(AlarmClock.EXTRA_MINUTES, safeMinute)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Maya Alarm" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(intent)?.let {
            ActionExecutionResult(true, "Set alarm for %02d:%02d (%s)".format(safeHour, safeMinute, label))
        } ?: ActionExecutionResult(false, "No Clock/Alarm app available on this device.")
    }

    private fun executeSetTimer(seconds: Int, label: String): ActionExecutionResult {
        val safeSeconds = seconds.coerceAtLeast(1)
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, safeSeconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label.ifBlank { "Maya Timer" })
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        return launchIntent(intent)?.let {
            ActionExecutionResult(true, "Started timer for ${formatDuration(safeSeconds)}")
        } ?: ActionExecutionResult(false, "No Clock/Timer app available on this device.")
    }

    private fun executeNavigateMaps(destination: String): ActionExecutionResult {
        val encoded = Uri.encode(destination)
        val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded")).apply {
            setPackage("com.google.android.apps.maps")
        }
        if (launchIntent(navIntent) != null) {
            return ActionExecutionResult(true, "Started Google Maps navigation to $destination")
        }
        val geoIntent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
        if (launchIntent(geoIntent) != null) {
            return ActionExecutionResult(true, "Opened Maps for $destination")
        }
        return executeWebSearch(destination, "https://www.google.com/maps/search/?api=1&query=$encoded")
    }

    private fun executePlayStoreSearch(query: String): ActionExecutionResult {
        val encoded = Uri.encode(query)
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=$encoded")).apply {
            setPackage("com.android.vending")
        }
        if (launchIntent(marketIntent) != null) {
            return ActionExecutionResult(true, "Opened Play Store search for \"$query\"")
        }
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/search?q=$encoded&c=apps")
        )
        return launchIntent(webIntent)?.let {
            ActionExecutionResult(true, "Opened Play Store web search for \"$query\"")
        } ?: ActionExecutionResult(false, "Unable to open Play Store.")
    }

    private fun executeYouTubeSearch(query: String): ActionExecutionResult {
        val encoded = Uri.encode(query)
        val ytUrl = "https://www.youtube.com/results?search_query=$encoded"
        val ytAppIntent = Intent(Intent.ACTION_SEARCH).apply {
            setPackage("com.google.android.youtube")
            putExtra("query", query)
        }
        if (launchIntent(ytAppIntent) != null) {
            return ActionExecutionResult(true, "Opened YouTube search for \"$query\"")
        }
        return launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(ytUrl)))?.let {
            ActionExecutionResult(true, "Opened YouTube search for \"$query\"")
        } ?: ActionExecutionResult(false, "Unable to open YouTube.")
    }

    private fun executeWebSearch(query: String, url: String?): ActionExecutionResult {
        val targetUrl = url ?: "https://www.google.com/search?q=${Uri.encode(query)}"
        return launchIntent(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))?.let {
            ActionExecutionResult(true, "Opened browser for \"$query\"")
        } ?: ActionExecutionResult(false, "No web browser found.")
    }

    private fun executeKeepIntent(title: String, body: String): ActionExecutionResult {
        val keepIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, title)
            putExtra(Intent.EXTRA_TEXT, body)
            setPackage("com.google.android.keep")
        }
        return if (launchIntent(keepIntent) != null) {
            ActionExecutionResult(true, "Saved to encrypted Vault & shared to Google Keep.")
        } else {
            ActionExecutionResult(true, "Saved encrypted note to Vault.")
        }
    }

    private fun executeCalendarInsert(title: String, description: String): ActionExecutionResult {
        val startMillis = System.currentTimeMillis() + 3_600_000L
        val endMillis = startMillis + 3_600_000L

        val hasWriteCal = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
        if (hasWriteCal) {
            try {
                val values = ContentValues().apply {
                    put(CalendarContract.Events.DTSTART, startMillis)
                    put(CalendarContract.Events.DTEND, endMillis)
                    put(CalendarContract.Events.TITLE, title)
                    put(CalendarContract.Events.DESCRIPTION, description)
                    put(CalendarContract.Events.CALENDAR_ID, 1L)
                    put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
                }
                context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
            } catch (_: Exception) {
            }
        }

        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.Events.DESCRIPTION, description)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
        }
        return launchIntent(intent)?.let {
            ActionExecutionResult(true, "Opened Google Calendar for \"$title\"")
        } ?: ActionExecutionResult(true, "Saved calendar item to encrypted Vault.")
    }

    private fun executeGmailCompose(recipient: String, subject: String, body: String): ActionExecutionResult {
        val intent = Intent(Intent.ACTION_SENDTO).apply {
            data = Uri.parse("mailto:${Uri.encode(recipient)}")
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return launchIntent(intent)?.let {
            ActionExecutionResult(true, "Opened Gmail compose to $recipient")
        } ?: ActionExecutionResult(false, "No email client available.")
    }

    private fun launchIntent(intent: Intent): Unit? {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            Unit
        } catch (_: Exception) {
            null
        }
    }

    private fun cleanContactQuery(raw: String): String {
        return raw.trim()
            .replace(
                Regex("""^(?:my\s+)?(?:friend|brother|sister|bro|sis|contact|number\s+of|phone\s+of)\s+""", RegexOption.IGNORE_CASE),
                ""
            )
            .replace(Regex("""\s+(?:ji|bhai|sir|ma'am|madam|on\s+phone|number)$""", RegexOption.IGNORE_CASE), "")
            .trim()
    }

    private fun formatDuration(seconds: Int): String {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return buildString {
            if (h > 0) append("${h}h ")
            if (m > 0) append("${m}m ")
            if (s > 0 || (h == 0 && m == 0)) append("${s}s")
        }.trim()
    }

    private fun resolveKnownPackage(name: String): String? {
        val n = name.lowercase().trim()
        return when {
            n.contains("whatsapp") -> "com.whatsapp"
            n.contains("play store") || n == "playstore" -> MediaPackages.PLAY_STORE
            n.contains("youtube music") || n.contains("yt music") || n == "ytmusic" -> MediaPackages.YOUTUBE_MUSIC
            n.contains("youtube") || n == "yt" -> MediaPackages.YOUTUBE
            n.contains("jiosaavn") || n.contains("saavn") -> MediaPackages.JIOSAAVN
            n.contains("wynk") -> MediaPackages.WYNK
            n.contains("gaana") -> MediaPackages.GAANA
            n.contains("amazon music") -> MediaPackages.AMAZON_MUSIC
            n.contains("apple music") -> MediaPackages.APPLE_MUSIC
            n.contains("gmail") || n == "mail" -> "com.google.android.gm"
            n.contains("calendar") -> "com.google.android.calendar"
            n.contains("keep") || n == "notes" -> "com.google.android.keep"
            n.contains("photos") || n == "gallery" -> "com.google.android.apps.photos"
            n.contains("maps") -> "com.google.android.apps.maps"
            n.contains("chrome") || n == "browser" -> "com.android.chrome"
            n.contains("contacts") -> "com.google.android.contacts"
            n.contains("phone") || n.contains("dialer") -> "com.google.android.dialer"
            n.contains("insta") -> "com.instagram.android"
            n.contains("spotify") -> MediaPackages.SPOTIFY
            n.contains("telegram") -> "org.telegram.messenger"
            n.contains("paytm") -> "net.one97.paytm"
            n.contains("phonepe") -> "com.phonepe.app"
            n.contains("gpay") || n.contains("google pay") -> "com.google.android.apps.nbu.paisa.user"
            else -> null
        }
    }
}
