package com.example.ui.capabilities

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R

enum class CapabilityCategory(val label: String) {
    ALL("All"),
    MUSIC_VIDEO("Music & Video"),
    DEVICE_CONTROL("Device Control"),
    CONNECTIVITY("Connectivity & Settings"),
    CALLS_APPS("Calls & Apps"),
    REMINDERS_MEMORY("Reminders & Memory"),
    SEARCH_CREATIVE("Search & Creative")
}

data class MayaCapabilityItem(
    val id: String,
    val category: CapabilityCategory,
    val title: String,
    val description: String,
    val englishExample: String,
    val hindiExample: String,
    val tryCommand: String,
    val icon: ImageVector
)

private val MAYA_CAPABILITIES: List<MayaCapabilityItem> = listOf(
    // Music & Video
    MayaCapabilityItem(
        id = "yt_music_play",
        category = CapabilityCategory.MUSIC_VIDEO,
        title = "YouTube Music Playback",
        description = "Play songs, artists, playlists, or your Liked Songs directly in YouTube Music.",
        englishExample = "Play Kesariya on YT Music",
        hindiExample = "Arijit Singh ke gaane chalao",
        tryCommand = "Play Kesariya on YT Music",
        icon = Icons.AutoMirrored.Rounded.QueueMusic
    ),
    MayaCapabilityItem(
        id = "youtube_video_play",
        category = CapabilityCategory.MUSIC_VIDEO,
        title = "YouTube Videos & Subscriptions",
        description = "Find the best matching YouTube video and play it directly, browse next results, or open subscriptions.",
        englishExample = "Play lofi on YouTube",
        hindiExample = "YouTube pe coding music chalao",
        tryCommand = "Play lofi on YouTube",
        icon = Icons.Rounded.PlayCircle
    ),
    MayaCapabilityItem(
        id = "media_controls",
        category = CapabilityCategory.MUSIC_VIDEO,
        title = "Universal Playback Controls",
        description = "Pause, resume, skip, rewind 10s, or stop across YT Music, YouTube, Spotify, and JioSaavn.",
        englishExample = "Next song / Pause / Forward 10 seconds",
        hindiExample = "Gaana roko / Agla gaana / Gaana chalao",
        tryCommand = "Next song",
        icon = Icons.Rounded.MusicNote
    ),
    MayaCapabilityItem(
        id = "whats_playing",
        category = CapabilityCategory.MUSIC_VIDEO,
        title = "What's Playing?",
        description = "Ask Maya for the current track title and artist playing on your phone.",
        englishExample = "What's playing?",
        hindiExample = "Kaunsa gaana chal raha hai?",
        tryCommand = "What's playing?",
        icon = Icons.Rounded.MusicNote
    ),

    // Device Control
    MayaCapabilityItem(
        id = "volume",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Volume Control",
        description = "Adjust media, ring, or alarm volume up, down, mute, or to an exact percent.",
        englishExample = "Set volume to 60%",
        hindiExample = "Volume badha do",
        tryCommand = "Volume badha do",
        icon = Icons.AutoMirrored.Rounded.VolumeUp
    ),
    MayaCapabilityItem(
        id = "battery",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Battery Status",
        description = "Check battery percentage, charging status, and low-battery tips.",
        englishExample = "What's my battery level?",
        hindiExample = "Battery kitni hai?",
        tryCommand = "Battery kitni hai?",
        icon = Icons.Rounded.BatteryStd
    ),
    MayaCapabilityItem(
        id = "flashlight",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Flashlight / Torch",
        description = "Turn your phone's rear flashlight on, off, or toggle it.",
        englishExample = "Turn on the flashlight",
        hindiExample = "Torch chalu karo",
        tryCommand = "Torch chalu karo",
        icon = Icons.Rounded.FlashlightOn
    ),
    MayaCapabilityItem(
        id = "brightness",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Screen Brightness",
        description = "Raise, lower, or set screen brightness to an exact percentage.",
        englishExample = "Set brightness to 70%",
        hindiExample = "Brightness kam karo",
        tryCommand = "Brightness up",
        icon = Icons.Rounded.Brightness6
    ),
    MayaCapabilityItem(
        id = "ringer",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Ringer Mode",
        description = "Switch your phone between Normal, Vibrate, and Silent modes.",
        englishExample = "Put my phone on vibrate",
        hindiExample = "Phone silent karo",
        tryCommand = "Vibrate mode",
        icon = Icons.Rounded.Vibration
    ),
    MayaCapabilityItem(
        id = "dnd",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Do Not Disturb",
        description = "Silence interruptions when you need focus or sleep.",
        englishExample = "Turn on Do Not Disturb",
        hindiExample = "DND chalu karo",
        tryCommand = "Turn on Do Not Disturb",
        icon = Icons.Rounded.DoNotDisturbOn
    ),
    MayaCapabilityItem(
        id = "media",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Music & Media Controls",
        description = "Play, pause, skip, or go back in whatever music app is playing.",
        englishExample = "Next song",
        hindiExample = "Gaana roko / Agla gaana",
        tryCommand = "Pause music",
        icon = Icons.Rounded.MusicNote
    ),
    MayaCapabilityItem(
        id = "device_info",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Phone Info & Storage",
        description = "Check phone model, Android version, free storage, RAM, and uptime.",
        englishExample = "Show my phone info",
        hindiExample = "Storage kitni hai?",
        tryCommand = "Show my phone info",
        icon = Icons.Rounded.PhoneAndroid
    ),
    MayaCapabilityItem(
        id = "camera",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Camera & Selfie",
        description = "Open your camera for photos, selfies, or video recording.",
        englishExample = "Take a selfie",
        hindiExample = "Camera kholo / Selfie lo",
        tryCommand = "Open camera",
        icon = Icons.Rounded.PhotoCamera
    ),
    MayaCapabilityItem(
        id = "gallery",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Photos & Gallery",
        description = "Jump straight to your Photos or Gallery app.",
        englishExample = "Open my gallery",
        hindiExample = "Gallery kholo",
        tryCommand = "Open gallery",
        icon = Icons.Rounded.PhotoLibrary
    ),
    MayaCapabilityItem(
        id = "location",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Where Am I & Share Location",
        description = "Check your current location, open it in Maps, or share it after you confirm.",
        englishExample = "Where am I?",
        hindiExample = "Main kahan hoon?",
        tryCommand = "Where am I?",
        icon = Icons.Rounded.MyLocation
    ),
    MayaCapabilityItem(
        id = "quick_actions",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "QR Scan, Translate & UPI Pay",
        description = "Launch Google Lens / Camera QR scanner, Google Translate, or Google Pay / UPI.",
        englishExample = "Scan a QR code",
        hindiExample = "QR code scan karo / GPay kholo",
        tryCommand = "Scan a QR code",
        icon = Icons.Rounded.QrCodeScanner
    ),
    MayaCapabilityItem(
        id = "share_copy",
        category = CapabilityCategory.DEVICE_CONTROL,
        title = "Share & Copy",
        description = "Copy Maya's last reply to your clipboard or share any text with other apps.",
        englishExample = "Copy last answer",
        hindiExample = "Last answer share karo",
        tryCommand = "Copy last answer",
        icon = Icons.Rounded.ContentCopy
    ),

    // Connectivity & Settings
    MayaCapabilityItem(
        id = "wifi",
        category = CapabilityCategory.CONNECTIVITY,
        title = "Wi-Fi Panel",
        description = "Checks if Wi-Fi is on or off and opens the Android Wi-Fi switch panel.",
        englishExample = "Turn off Wi-Fi",
        hindiExample = "WiFi band karo",
        tryCommand = "WiFi band karo",
        icon = Icons.Rounded.Wifi
    ),
    MayaCapabilityItem(
        id = "bluetooth",
        category = CapabilityCategory.CONNECTIVITY,
        title = "Bluetooth Helper",
        description = "Checks Bluetooth status, shows the system enable prompt, or opens Bluetooth settings.",
        englishExample = "Open Bluetooth settings",
        hindiExample = "Bluetooth settings kholo",
        tryCommand = "Bluetooth settings kholo",
        icon = Icons.Rounded.Bluetooth
    ),
    MayaCapabilityItem(
        id = "connectivity",
        category = CapabilityCategory.CONNECTIVITY,
        title = "Connectivity Status",
        description = "Reports Wi-Fi, Bluetooth, mobile data, airplane mode, and internet status.",
        englishExample = "Check connectivity status",
        hindiExample = "Internet connected hai kya?",
        tryCommand = "Check connectivity status",
        icon = Icons.Rounded.Wifi
    ),
    MayaCapabilityItem(
        id = "settings_pages",
        category = CapabilityCategory.CONNECTIVITY,
        title = "Any Android Settings Page",
        description = "Jump directly to Display, Sound, Battery, Storage, Hotspot, Airplane Mode, Language, Security, and more.",
        englishExample = "Open battery settings",
        hindiExample = "Display settings kholo",
        tryCommand = "Open display settings",
        icon = Icons.Rounded.Settings
    ),

    // Calls & Apps
    MayaCapabilityItem(
        id = "calls",
        category = CapabilityCategory.CALLS_APPS,
        title = "Phone Calls & WhatsApp",
        description = "Call or message any saved contact by name — Maya confirms first before calling.",
        englishExample = "Call Mom",
        hindiExample = "Papa ko call karo",
        tryCommand = "Call someone",
        icon = Icons.Rounded.Call
    ),
    MayaCapabilityItem(
        id = "sms",
        category = CapabilityCategory.CALLS_APPS,
        title = "Text Messages (SMS)",
        description = "Pre-fill an SMS message to any saved contact.",
        englishExample = "Text Rahul saying I am on my way",
        hindiExample = "Rahul ko WhatsApp message bhejo",
        tryCommand = "WhatsApp Mom saying Hi",
        icon = Icons.Rounded.Sms
    ),
    MayaCapabilityItem(
        id = "open_apps",
        category = CapabilityCategory.CALLS_APPS,
        title = "Open Any App",
        description = "Launch WhatsApp, YouTube, Instagram, Spotify, Gmail, or any installed app.",
        englishExample = "Open WhatsApp",
        hindiExample = "YouTube kholo",
        tryCommand = "Open WhatsApp",
        icon = Icons.Rounded.Apps
    ),
    MayaCapabilityItem(
        id = "alarms_timers",
        category = CapabilityCategory.CALLS_APPS,
        title = "Alarms & Timers",
        description = "Set Clock alarms and countdown timers hands-free.",
        englishExample = "Set alarm for 6am",
        hindiExample = "5 minute ka timer lagao",
        tryCommand = "Set alarm for 6am",
        icon = Icons.Rounded.Alarm
    ),

    // Reminders & Memory
    MayaCapabilityItem(
        id = "reminders",
        category = CapabilityCategory.REMINDERS_MEMORY,
        title = "Real Scheduled Reminders",
        description = "Schedule exact notification reminders with repeat rules, Done, and Snooze.",
        englishExample = "Remind me to take medicine at 9pm",
        hindiExample = "Kal subah 7 baje yaad dilana",
        tryCommand = "Remind me in 10 minutes to stretch",
        icon = Icons.Rounded.NotificationsActive
    ),
    MayaCapabilityItem(
        id = "memory",
        category = CapabilityCategory.REMINDERS_MEMORY,
        title = "Personal Memory",
        description = "Tell Maya facts about you so she remembers naturally (never saves passwords or OTPs).",
        englishExample = "Remember my exam is on 5 December",
        hindiExample = "Mere baare mein kya pata hai?",
        tryCommand = "What do you know about me?",
        icon = Icons.Rounded.Psychology
    ),
    MayaCapabilityItem(
        id = "notes",
        category = CapabilityCategory.REMINDERS_MEMORY,
        title = "Private Notes",
        description = "Save encrypted notes quickly and search them anytime in My Stuff.",
        englishExample = "Save a note: buy groceries",
        hindiExample = "Note save karo: milk aur bread",
        tryCommand = "Save a note",
        icon = Icons.Rounded.Description
    ),
    MayaCapabilityItem(
        id = "time_briefing",
        category = CapabilityCategory.REMINDERS_MEMORY,
        title = "Time, Date & Daily Briefing",
        description = "Read the exact device clock or get today's weather, reminders, and schedule in one go.",
        englishExample = "Brief me / What time is it?",
        hindiExample = "Kitne baje hain? / Aaj ka briefing",
        tryCommand = "What time is it?",
        icon = Icons.Rounded.WbSunny
    ),

    // Search & Creative
    MayaCapabilityItem(
        id = "web_search",
        category = CapabilityCategory.SEARCH_CREATIVE,
        title = "Live Web Answers",
        description = "Get short spoken summaries for live news, cricket scores, and weather.",
        englishExample = "Search latest cricket score",
        hindiExample = "Aaj ka mausam batao",
        tryCommand = "Search latest cricket score",
        icon = Icons.Rounded.Public
    ),
    MayaCapabilityItem(
        id = "calculator",
        category = CapabilityCategory.SEARCH_CREATIVE,
        title = "Calculator & Unit Converter",
        description = "Instant offline math, percentages, and unit conversions.",
        englishExample = "15% of 2400 / 10 km to miles",
        hindiExample = "500 + 350",
        tryCommand = "15% of 2400",
        icon = Icons.Rounded.Calculate
    ),
    MayaCapabilityItem(
        id = "maps_nav",
        category = CapabilityCategory.SEARCH_CREATIVE,
        title = "Maps & Nearby Places",
        description = "Start turn-by-turn navigation or discover great places around you.",
        englishExample = "Navigate to nearest coffee shop",
        hindiExample = "Paas ka hospital dikhao",
        tryCommand = "Navigate to nearest metro station",
        icon = Icons.Rounded.Map
    ),
    MayaCapabilityItem(
        id = "image_studio",
        category = CapabilityCategory.SEARCH_CREATIVE,
        title = "Image Studio & Photo Vision",
        description = "Create images from a description or attach a photo to ask Maya about it.",
        englishExample = "Generate an image of a calm sunset over hills",
        hindiExample = "Ek sundar pahad ki photo banao",
        tryCommand = "Generate an image of a peaceful mountain sunrise",
        icon = Icons.Rounded.Brush
    )
)

@Composable
fun CapabilitiesScreen(
    onTryCommand: (String) -> Unit,
    onNavigateBack: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(CapabilityCategory.ALL) }

    val filtered = remember(searchQuery, selectedCategory) {
        val q = searchQuery.trim().lowercase()
        MAYA_CAPABILITIES.filter { item ->
            val matchesCategory = selectedCategory == CapabilityCategory.ALL || item.category == selectedCategory
            val matchesQuery = q.isBlank() ||
                item.title.lowercase().contains(q) ||
                item.description.lowercase().contains(q) ||
                item.englishExample.lowercase().contains(q) ||
                item.hindiExample.lowercase().contains(q) ||
                item.category.label.lowercase().contains(q)
            matchesCategory && matchesQuery
        }
    }

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("capabilities_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.back_action)
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.capabilities_title),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = stringResource(R.string.capabilities_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = {
                    Text(
                        text = stringResource(R.string.capabilities_search_hint),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                leadingIcon = {
                    Icon(Icons.Rounded.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (searchQuery.isNotBlank()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
                    .testTag("capabilities_search_field")
            )

            // Category chips (LazyRow — safe on every screen width)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(vertical = 6.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("capabilities_category_row")
            ) {
                items(CapabilityCategory.entries) { cat ->
                    FilterChip(
                        selected = cat == selectedCategory,
                        onClick = { selectedCategory = cat },
                        label = { Text(cat.label, style = MaterialTheme.typography.labelMedium) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("capability_cat_${cat.name.lowercase()}")
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Commands list
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("capabilities_list"),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 24.dp)
            ) {
                if (filtered.isEmpty()) {
                    item {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "No matching commands found",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Try searching for volume, battery, wifi, reminder, or torch.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filtered, key = { it.id }) { item ->
                        CapabilityCard(
                            item = item,
                            onTry = { onTryCommand(item.tryCommand) }
                        )
                    }
                }

                // Helpful honesty note about Android security boundaries
                item(key = "android_honesty_note") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "How phone toggles work",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "For your security, Android does not let apps silently flip Wi-Fi, Bluetooth, mobile data, hotspot, or airplane mode. Maya checks their status and opens the exact panel so you can tap the switch right away.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapabilityCard(
    item: MayaCapabilityItem,
    onTry: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                RoundedCornerShape(18.dp)
            )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Bilingual examples + Try it button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "EN: \"${item.englishExample}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "HI: \"${item.hindiExample}\"",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Button(
                    onClick = onTry,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("try_capability_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = stringResource(R.string.capabilities_try_it),
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
