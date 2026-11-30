package com.example.core.intent

import com.example.core.media.YouTubeSearchCardAttachment

enum class RoutingLayer(val label: String) {
    LOCAL_INTENT("LOCAL_INTENT"),
    GEMINI_CLOUD("GEMINI_CLOUD"),
    OFFLINE_CACHE("OFFLINE_CACHE")
}

sealed interface AssistantAction {
    val actionType: String
    val summary: String

    /**
     * Risky outbound actions (calling someone, sending SMS/WhatsApp/email) require a brief
     * user confirmation before executing ("Call Rahul now?").
     */
    val isRiskyAction: Boolean
        get() = false

    fun confirmationPrompt(preferHindi: Boolean): String = if (preferHindi) {
        "क्या मैं $summary करूँ?"
    } else {
        "$summary now?"
    }

    data class CallContact(
        val target: String,
        val resolvedPhone: String? = null
    ) : AssistantAction {
        override val actionType: String = "CALL_CONTACT"
        override val summary: String = "Call $target"
        override val isRiskyAction: Boolean = true
        override fun confirmationPrompt(preferHindi: Boolean): String =
            if (preferHindi) "क्या अभी $target को कॉल लगाऊँ?" else "Call $target now?"
    }

    data class SendSms(
        val target: String,
        val message: String,
        val resolvedPhone: String? = null
    ) : AssistantAction {
        override val actionType: String = "SEND_SMS"
        override val summary: String = "Text $target"
        override val isRiskyAction: Boolean = true
        override fun confirmationPrompt(preferHindi: Boolean): String {
            val draft = message.trim()
            return if (draft.isNotBlank()) {
                if (preferHindi) {
                    "$target को यह SMS भेजें: \"$draft\" — अभी भेजें?"
                } else {
                    "Send SMS to $target: \"$draft\" — send now?"
                }
            } else {
                if (preferHindi) "क्या $target को SMS भेजने के लिए खोलूँ?" else "Send SMS to $target now?"
            }
        }
    }

    data class WhatsAppMessage(
        val target: String,
        val message: String,
        val isCall: Boolean = false,
        val resolvedPhone: String? = null
    ) : AssistantAction {
        override val actionType: String = if (isCall) "WHATSAPP_CALL" else "WHATSAPP_MESSAGE"
        override val summary: String =
            if (isCall) "WhatsApp call $target" else "WhatsApp $target"
        override val isRiskyAction: Boolean = true
        override fun confirmationPrompt(preferHindi: Boolean): String {
            val draft = message.trim()
            return if (isCall) {
                if (preferHindi) "क्या $target को व्हाट्सएप कॉल लगाऊँ?" else "WhatsApp call $target now?"
            } else if (draft.isNotBlank()) {
                if (preferHindi) {
                    "$target को यह व्हाट्सएप मैसेज भेजें: \"$draft\" — अभी भेजें?"
                } else {
                    "Send WhatsApp to $target: \"$draft\" — send now?"
                }
            } else {
                if (preferHindi) "क्या $target को व्हाट्सएप मैसेज भेजने के लिए खोलूँ?" else "Send WhatsApp message to $target now?"
            }
        }
    }

    data class OpenApp(
        val appName: String
    ) : AssistantAction {
        override val actionType: String = "OPEN_APP"
        override val summary: String = "Open $appName"
    }

    data class SetAlarm(
        val hour: Int,
        val minute: Int,
        val label: String = "Maya Alarm"
    ) : AssistantAction {
        override val actionType: String = "SET_ALARM"
        override val summary: String = "Alarm %02d:%02d".format(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
    }

    data class SetTimer(
        val seconds: Int,
        val label: String = "Maya Timer"
    ) : AssistantAction {
        override val actionType: String = "SET_TIMER"
        override val summary: String = if (seconds >= 60) {
            "Timer ${seconds / 60}m ${seconds % 60}s".replace(" 0s", "")
        } else {
            "Timer ${seconds}s"
        }
    }

    data class NavigateMaps(
        val destination: String
    ) : AssistantAction {
        override val actionType: String = "NAVIGATE_MAPS"
        override val summary: String = "Navigate to $destination"
    }

    data class SearchPlayStore(
        val query: String
    ) : AssistantAction {
        override val actionType: String = "SEARCH_PLAY_STORE"
        override val summary: String = "Play Store: $query"
    }

    data class SearchYouTube(
        val query: String
    ) : AssistantAction {
        override val actionType: String = "SEARCH_YOUTUBE"
        override val summary: String = "YouTube: $query"
    }

    data class WebSearch(
        val query: String,
        val url: String? = null
    ) : AssistantAction {
        override val actionType: String = "WEB_SEARCH"
        override val summary: String = if (url != null) "Open $url" else "Search: $query"
    }

    data class SaveKeepNote(
        val title: String,
        val body: String
    ) : AssistantAction {
        override val actionType: String = "KEEP_NOTE"
        override val summary: String = "Save Note: $title"
    }

    data class CreateCalendarEvent(
        val title: String,
        val whenDescription: String
    ) : AssistantAction {
        override val actionType: String = "CALENDAR"
        override val summary: String = "Calendar: $title"
    }

    data class ComposeGmail(
        val recipient: String,
        val subject: String,
        val body: String
    ) : AssistantAction {
        override val actionType: String = "GMAIL"
        override val summary: String = "Email $recipient"
        override val isRiskyAction: Boolean = true
        override fun confirmationPrompt(preferHindi: Boolean): String =
            if (preferHindi) "क्या $recipient को ईमेल भेजने के लिए खोलूँ?" else "Send email to $recipient now?"
    }

    data class SearchVault(
        val query: String
    ) : AssistantAction {
        override val actionType: String = "SEARCH_VAULT"
        override val summary: String = "Search My Stuff: $query"
    }

    data object ReadWorkspaceSummary : AssistantAction {
        override val actionType: String = "WORKSPACE_SUMMARY"
        override val summary: String = "Google Workspace Briefing"
    }

    // --- Part A: Authoritative Device Time & Date ---
    data object GetCurrentDateTime : AssistantAction {
        override val actionType: String = "GET_DATETIME"
        override val summary: String = "Current Time & Date"
    }

    // --- Part B: Real Scheduled Reminders ---
    data class CreateReminder(
        val text: String,
        val datetimeText: String,
        val repeat: String = "Once"
    ) : AssistantAction {
        override val actionType: String = "CREATE_REMINDER"
        override val summary: String = "Reminder: $text"
    }

    data class ListReminders(
        val filterDay: String = "" // "", "today", "tomorrow"
    ) : AssistantAction {
        override val actionType: String = "LIST_REMINDERS"
        override val summary: String = when (filterDay.lowercase()) {
            "tomorrow" -> "Tomorrow's Reminders"
            "today" -> "Today's Reminders"
            else -> "Active Reminders"
        }
    }

    data class DeleteReminder(
        val query: String
    ) : AssistantAction {
        override val actionType: String = "DELETE_REMINDER"
        override val summary: String = "Delete Reminder: $query"
    }

    data class SnoozeReminder(
        val query: String,
        val minutes: Int = 10
    ) : AssistantAction {
        override val actionType: String = "SNOOZE_REMINDER"
        override val summary: String = "Snooze Reminder (${minutes}m)"
    }

    // --- Part C: Working Personal Memory ---
    data class RememberFact(
        val fact: String,
        val category: String = "personal"
    ) : AssistantAction {
        override val actionType: String = "REMEMBER_FACT"
        override val summary: String = "Saved to memory"
    }

    data class RecallMemory(
        val query: String
    ) : AssistantAction {
        override val actionType: String = "RECALL_MEMORY"
        override val summary: String = "Memory Recall"
    }

    data class ForgetMemory(
        val query: String
    ) : AssistantAction {
        override val actionType: String = "FORGET_MEMORY"
        override val summary: String = "Forgot Memory"
    }

    // --- Part D: Daily Briefing & Image Generation ---
    data object BriefMe : AssistantAction {
        override val actionType: String = "BRIEF_ME"
        override val summary: String = "Daily Briefing"
    }

    data class GenerateImage(
        val prompt: String
    ) : AssistantAction {
        override val actionType: String = "GENERATE_IMAGE"
        override val summary: String = "Create Image"
    }

    // --- Part F & Complete Device Control Tool Set ---
    data class ToggleFlashlight(
        val enabled: Boolean?,
        val toggle: Boolean = false
    ) : AssistantAction {
        override val actionType: String = "FLASHLIGHT"
        override val summary: String = when {
            toggle || enabled == null -> "Toggle Flashlight"
            enabled -> "Flashlight On"
            else -> "Flashlight Off"
        }
    }

    data class AdjustVolume(
        val direction: String = "up", // "up", "down", "mute", "unmute", "set"
        val stream: String = "media", // "media", "ring", "alarm"
        val percent: Int? = null
    ) : AssistantAction {
        override val actionType: String = "VOLUME"
        override val summary: String = when {
            percent != null -> "${stream.replaceFirstChar { it.uppercase() }} Volume ${percent.coerceIn(0, 100)}%"
            direction.equals("down", ignoreCase = true) -> "${stream.replaceFirstChar { it.uppercase() }} Volume Down"
            direction.equals("mute", ignoreCase = true) -> "${stream.replaceFirstChar { it.uppercase() }} Volume Muted"
            direction.equals("unmute", ignoreCase = true) -> "${stream.replaceFirstChar { it.uppercase() }} Volume Unmuted"
            else -> "${stream.replaceFirstChar { it.uppercase() }} Volume Up"
        }
    }

    data class OpenSettingsShortcut(
        val setting: String // wifi, bluetooth, mobile_data, hotspot, airplane_mode, display, sound, battery, storage, apps, location, notifications, accessibility, date_time, language, security, developer, about_phone, settings
    ) : AssistantAction {
        override val actionType: String = "SETTINGS_SHORTCUT"
        override val summary: String = when (setting.lowercase().trim()) {
            "wifi", "wi-fi" -> "Wi-Fi Panel"
            "bluetooth", "bt" -> "Bluetooth Settings"
            "mobile_data", "mobile data", "cellular", "data" -> "Mobile Data Settings"
            "hotspot", "tethering" -> "Hotspot Settings"
            "airplane", "airplane_mode", "airplane mode", "flight", "flight_mode" -> "Airplane Mode Settings"
            "display", "screen" -> "Display Settings"
            "sound", "audio", "volume" -> "Sound Settings"
            "battery", "power" -> "Battery Settings"
            "storage" -> "Storage Settings"
            "apps", "applications" -> "Apps Settings"
            "location", "gps" -> "Location Settings"
            "notifications", "notification" -> "Notification Settings"
            "accessibility" -> "Accessibility Settings"
            "date_time", "date and time", "date", "time" -> "Date & Time Settings"
            "language", "languages", "locale" -> "Language Settings"
            "security", "privacy" -> "Security Settings"
            "developer", "developer_options", "developer options" -> "Developer Options"
            "about", "about_phone", "about phone" -> "About Phone"
            else -> "Settings"
        }
    }

    data object GetConnectivityStatus : AssistantAction {
        override val actionType: String = "CONNECTIVITY_STATUS"
        override val summary: String = "Connectivity Status"
    }

    data class ToggleWifi(
        val enable: Boolean? = null
    ) : AssistantAction {
        override val actionType: String = "TOGGLE_WIFI"
        override val summary: String = when (enable) {
            true -> "Turn On Wi-Fi"
            false -> "Turn Off Wi-Fi"
            null -> "Wi-Fi Panel"
        }
    }

    data class ToggleBluetooth(
        val enable: Boolean? = null
    ) : AssistantAction {
        override val actionType: String = "TOGGLE_BLUETOOTH"
        override val summary: String = when (enable) {
            true -> "Turn On Bluetooth"
            false -> "Turn Off Bluetooth"
            null -> "Bluetooth Settings"
        }
    }

    data object ReadBatteryLevel : AssistantAction {
        override val actionType: String = "BATTERY_LEVEL"
        override val summary: String = "Battery Status"
    }

    data class SetRingerMode(
        val mode: String // "normal", "vibrate", "silent"
    ) : AssistantAction {
        override val actionType: String = "RINGER_MODE"
        override val summary: String = when (mode.lowercase()) {
            "vibrate" -> "Vibrate Mode"
            "silent" -> "Silent Mode"
            else -> "Normal Ringer"
        }
    }

    data class SetDoNotDisturb(
        val enabled: Boolean
    ) : AssistantAction {
        override val actionType: String = "DO_NOT_DISTURB"
        override val summary: String = if (enabled) "Do Not Disturb On" else "Do Not Disturb Off"
    }

    data class SetBrightness(
        val direction: String = "", // "up", "down", or "" when percent is given
        val percent: Int? = null
    ) : AssistantAction {
        override val actionType: String = "BRIGHTNESS"
        override val summary: String = when {
            percent != null -> "Brightness ${percent.coerceIn(0, 100)}%"
            direction.equals("down", ignoreCase = true) -> "Brightness Down"
            else -> "Brightness Up"
        }
    }

    data class MediaControl(
        val command: String // "play", "pause", "play_pause", "next", "previous", "stop", "seek_forward", "seek_backward"
    ) : AssistantAction {
        override val actionType: String = "MEDIA_CONTROL"
        override val summary: String = when (command.lowercase()) {
            "play", "resume" -> "Play Media"
            "pause" -> "Pause Media"
            "next", "skip" -> "Next Track"
            "previous", "prev", "back" -> "Previous Track"
            "stop" -> "Stop Media"
            "seek_forward", "forward", "forward_10", "fast_forward" -> "Forward 10s"
            "seek_backward", "rewind", "back_10", "backward" -> "Rewind 10s"
            else -> "Play / Pause"
        }
    }

    data class PlayMusic(
        val query: String,
        val app: String = "auto", // "ytmusic", "youtube", "auto"
        val focus: String = "auto" // "song", "artist", "album", "playlist", "auto"
    ) : AssistantAction {
        override val actionType: String = "PLAY_MUSIC"
        override val summary: String = if (query.isBlank()) "Open YouTube Music" else "Play: $query"
    }

    data class PlayYouTube(
        val query: String,
        val openSubscriptions: Boolean = false,
        val searchOnly: Boolean = false
    ) : AssistantAction {
        override val actionType: String = "PLAY_YOUTUBE"
        override val summary: String = when {
            openSubscriptions -> "YouTube Subscriptions"
            searchOnly -> "YouTube Search: $query"
            query.isBlank() -> "Open YouTube"
            else -> "YouTube: $query"
        }
    }

    data object WhatsPlaying : AssistantAction {
        override val actionType: String = "WHATS_PLAYING"
        override val summary: String = "What's Playing"
    }

    data class OpenYouTubeVideo(
        val videoId: String,
        val title: String,
        val channel: String,
        val preferWatchUrlInApp: Boolean = false
    ) : AssistantAction {
        override val actionType: String = "OPEN_YOUTUBE_VIDEO"
        override val summary: String = "Watch: $title"
    }

    data object OpenNotificationListenerSettings : AssistantAction {
        override val actionType: String = "OPEN_NOTIFICATION_LISTENER_SETTINGS"
        override val summary: String = "Allow Media Access"
    }

    data class OpenPlayStoreApp(
        val packageName: String,
        val appLabel: String
    ) : AssistantAction {
        override val actionType: String = "OPEN_PLAY_STORE_APP"
        override val summary: String = "Install $appLabel"
    }

    data object GetDeviceInfo : AssistantAction {
        override val actionType: String = "DEVICE_INFO"
        override val summary: String = "Device Info"
    }

    data class ShareText(
        val text: String,
        val shareLastAnswer: Boolean = false
    ) : AssistantAction {
        override val actionType: String = "SHARE_TEXT"
        override val summary: String = if (shareLastAnswer) "Share Last Answer" else "Share Text"
    }

    data class CopyToClipboard(
        val text: String,
        val copyLastAnswer: Boolean = false
    ) : AssistantAction {
        override val actionType: String = "COPY_CLIPBOARD"
        override val summary: String = if (copyLastAnswer) "Copy Last Answer" else "Copied to Clipboard"
    }

    data class OpenCamera(
        val mode: String = "photo" // "photo", "selfie", "video"
    ) : AssistantAction {
        override val actionType: String = "OPEN_CAMERA"
        override val summary: String = when (mode.lowercase()) {
            "selfie", "front" -> "Open Selfie Camera"
            "video" -> "Open Video Camera"
            else -> "Open Camera"
        }
    }

    data object OpenGallery : AssistantAction {
        override val actionType: String = "OPEN_GALLERY"
        override val summary: String = "Open Gallery"
    }

    data object WhereAmI : AssistantAction {
        override val actionType: String = "WHERE_AM_I"
        override val summary: String = "Current Location"
    }

    data class ShareLocation(
        val channel: String = "maps", // "maps", "whatsapp", "sms", "share"
        val recipient: String = ""
    ) : AssistantAction {
        override val actionType: String = "SHARE_LOCATION"
        override val summary: String = when {
            recipient.isNotBlank() -> "Share Location with $recipient"
            channel.equals("maps", ignoreCase = true) -> "Open Location in Maps"
            else -> "Share My Location"
        }
        override val isRiskyAction: Boolean
            get() = channel.lowercase() in setOf("whatsapp", "sms") || recipient.isNotBlank()

        override fun confirmationPrompt(preferHindi: Boolean): String {
            val targetLabel = recipient.ifBlank { channel.replaceFirstChar { it.uppercase() } }
            return if (preferHindi) {
                "क्या मैं आपकी लोकेशन $targetLabel के साथ शेयर करूँ?"
            } else {
                "Share your current location with $targetLabel now?"
            }
        }
    }

    data class LaunchQuickAction(
        val kind: String // "scan_qr", "translate", "upi_pay"
    ) : AssistantAction {
        override val actionType: String = "QUICK_ACTION"
        override val summary: String = when (kind.lowercase()) {
            "scan_qr", "qr", "barcode", "lens" -> "Scan QR / Barcode"
            "translate" -> "Translate"
            "upi_pay", "upi", "gpay", "google_pay" -> "Open Google Pay / UPI"
            else -> "Quick Action"
        }
    }

    data class CalculateOrConvert(
        val expression: String
    ) : AssistantAction {
        override val actionType: String = "CALCULATE"
        override val summary: String = "Calculator"
    }

    data class WebSearchSummary(
        val query: String
    ) : AssistantAction {
        override val actionType: String = "WEB_SEARCH_SUMMARY"
        override val summary: String = "Web Answer: $query"
    }

    data object None : AssistantAction {
        override val actionType: String = "NONE"
        override val summary: String = ""
    }
}

data class ToolCardAttachment(
    val iconKey: String,
    val title: String,
    val status: String,
    val progressFraction: Float? = null,
    val actionButtonLabel: String? = null,
    val followUpAction: AssistantAction? = null,
    val secondaryButtonLabel: String? = null,
    val secondaryAction: AssistantAction? = null
)

data class LocalIntentMatch(
    val action: AssistantAction,
    val reply: String,
    val confidence: Float
)

data class ActionExecutionResult(
    val success: Boolean,
    val message: String,
    val resolvedDetail: String? = null,
    val needsContactsPermission: Boolean = false,
    val needsNotificationPermission: Boolean = false,
    val needsExactAlarmPermission: Boolean = false,
    val needsLocationPermission: Boolean = false,
    val needsBluetoothPermission: Boolean = false,
    val needsWriteSettingsPermission: Boolean = false,
    val needsDndPolicyPermission: Boolean = false,
    val needsNotificationListenerPermission: Boolean = false,
    val savedMemoryText: String? = null,
    val toolCard: ToolCardAttachment? = null,
    val youtubeCard: YouTubeSearchCardAttachment? = null
)
