package com.example.ui.roadmap

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Assistant
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudSync
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.reminders.QuietHoursHelper
import com.example.core.voice.MayaLiveVoice
import com.example.data.local.AccentColorOption
import com.example.data.local.AppThemeMode
import com.example.data.local.AssistantLanguage
import com.example.data.local.LiveReplyPace
import com.example.data.local.UserPrivacyPreferences
import com.example.ui.theme.MayaDesignTokens
import com.example.ui.theme.accentPaletteFor
import java.util.Locale

@Composable
fun RoadmapPrivacyScreen(
    userEmail: String?,
    isPreviewMode: Boolean = false,
    preferences: UserPrivacyPreferences,
    encryptionFingerprint: String = "",
    hardwareKeystoreReady: Boolean = true,
    pendingSyncCount: Int = 0,
    selectedLiveVoice: MayaLiveVoice = MayaLiveVoice.AOEDE,
    workspaceConnected: Boolean = false,
    deviceContactsCount: Int = 0,
    vaultItemsCount: Int = 0,
    memoriesCount: Int = 0,
    isVaultUnlocked: Boolean = true,
    backgroundSyncStateLabel: String = "Active",
    onSelectLiveVoice: (MayaLiveVoice) -> Unit = {},
    onOpenWorkspace: () -> Unit = {},
    onOpenVault: () -> Unit = {},
    onOpenImageStudio: () -> Unit = {},
    onOpenMapsExplorer: () -> Unit = {},
    onUnlockVaultRequested: (() -> Unit) -> Unit = { it() },
    onLockVaultNow: () -> Unit = {},
    onSelectLanguage: (AssistantLanguage) -> Unit = {},
    onToggleLocalPrivacy: (Boolean) -> Unit,
    onToggleOfflineMode: (Boolean) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onToggleBiometricLock: (Boolean) -> Unit = {},
    onToggleBackgroundSync: (Boolean) -> Unit = {},
    onUpdateSyncPassphrase: (String) -> Unit,
    onFlushOfflineQueue: () -> Unit,
    onSignOut: () -> Unit,
    showBiometricOption: Boolean = true,
    onPreviewVoice: (MayaLiveVoice) -> Unit = {},
    onSpeechRateChange: (Float) -> Unit = {},
    onUpdateDailyBriefing: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    onUpdateQuietHours: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    onOpenMemory: () -> Unit = {},
    onOpenDefaultAssistantSettings: () -> Unit = {},
    onSelectThemeMode: (AppThemeMode) -> Unit = {},
    onSelectAccentColor: (AccentColorOption) -> Unit = {},
    onSelectLiveReplyPace: (LiveReplyPace) -> Unit = {},
    onToggleTalkNotification: (Boolean) -> Unit = {},
    onToggleLiveThinkHarderOnce: (Boolean) -> Unit = {},
    onOpenDiagnostics: () -> Unit = {}
) {
    var passphraseDraft by remember { mutableStateOf(preferences.syncPassphrase) }
    var advancedExpanded by remember { mutableStateOf(false) }
    val vaultRequiresUnlock = preferences.biometricVaultLock && !isVaultUnlocked

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .testTag("settings_lazy_column"),
            contentPadding = PaddingValues(horizontal = MayaDesignTokens.Space16, vertical = MayaDesignTokens.Space16),
            verticalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space16)
        ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space4)) {
                Text(
                    text = stringResource(R.string.settings_title),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = when {
                        isPreviewMode -> "Using Maya without an account · Saved on this device"
                        !userEmail.isNullOrBlank() -> userEmail
                        else -> "Private & encrypted"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // 0. Appearance: Theme Picker (System / Light / Dark / AMOLED) & 5 Accent Colors
        item {
            SettingsGroupCard(
                icon = Icons.Rounded.Palette,
                title = stringResource(R.string.appearance_section_title)
            ) {
                Text(
                    text = stringResource(R.string.theme_picker_label),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(MayaDesignTokens.Space8))
                val themeRows = AppThemeMode.entries.chunked(2)
                Column(verticalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space8)) {
                    themeRows.forEach { rowModes ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space8)
                        ) {
                            rowModes.forEach { mode ->
                                val isSelected = preferences.themeMode == mode
                                val modeIcon = when (mode) {
                                    AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                    AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                                    AppThemeMode.DARK -> Icons.Rounded.DarkMode
                                    AppThemeMode.AMOLED -> Icons.Rounded.Contrast
                                }
                                Surface(
                                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                                    shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(MayaDesignTokens.CardRadius))
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                            shape = RoundedCornerShape(MayaDesignTokens.CardRadius)
                                        )
                                        .minimumInteractiveComponentSize()
                                        .semantics {
                                            selected = isSelected
                                            contentDescription = "${mode.label} theme"
                                        }
                                        .clickable(role = Role.RadioButton) { onSelectThemeMode(mode) }
                                        .testTag("settings_theme_${mode.code}")
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = modeIcon,
                                            contentDescription = null,
                                            tint = if (isSelected) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(MayaDesignTokens.Space8))
                                        Text(
                                            text = mode.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                            else MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(MayaDesignTokens.Space16))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.height(MayaDesignTokens.Space16))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.accent_picker_label),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = preferences.accentColor.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_accent_picker"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    AccentColorOption.entries.forEach { accent ->
                        val isSelected = preferences.accentColor == accent
                        val swatchColor = accentPaletteFor(accent).swatchPreview
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .minimumInteractiveComponentSize()
                                .semantics {
                                    selected = isSelected
                                    contentDescription = "Accent color: ${accent.label}"
                                }
                                .clickable(role = Role.RadioButton) { onSelectAccentColor(accent) }
                                .testTag("settings_accent_${accent.code}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(if (isSelected) 42.dp else 36.dp)
                                    .clip(CircleShape)
                                    .then(
                                        if (isSelected) {
                                            Modifier.border(
                                                2.5.dp,
                                                MaterialTheme.colorScheme.onSurface,
                                                CircleShape
                                            )
                                        } else {
                                            Modifier.border(
                                                1.dp,
                                                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                                                CircleShape
                                            )
                                        }
                                    )
                                    .padding(3.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                            ) {
                                if (isSelected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = Color(0xFF041421),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 1. Voice (clean vertical list with Preview button + speaking speed slider)
        item {
            SettingsGroupCard(
                icon = Icons.Rounded.GraphicEq,
                title = "Voice"
            ) {
                Text(
                    text = "Maya's voice",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    MayaLiveVoice.entries.forEach { voice ->
                        val selected = voice == selectedLiveVoice
                        Surface(
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    1.dp,
                                    if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                                    RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectLiveVoice(voice) }
                                .minimumInteractiveComponentSize()
                                .testTag("settings_voice_${voice.id}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                    contentDescription = if (selected) "Selected" else "Not selected",
                                    tint = if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = voice.label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onPreviewVoice(voice) },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("preview_voice_${voice.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Preview ${voice.label}",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.height(12.dp))

                // Speaking speed slider (0.6x - 1.8x)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.voice_speed_label),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = String.format(Locale.US, "%.1fx", preferences.ttsSpeechRate),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Slider(
                    value = preferences.ttsSpeechRate,
                    onValueChange = onSpeechRateChange,
                    valueRange = 0.6f..1.8f,
                    steps = 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("speech_rate_slider")
                )

                Spacer(modifier = Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.height(12.dp))

                // How quickly Maya replies (Live voice VAD pace: Patient / Normal / Fast)
                Text(
                    text = stringResource(R.string.live_reply_pace_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = preferences.liveReplyPace.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("settings_live_pace_row"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LiveReplyPace.entries.forEach { pace ->
                        val isSelected = preferences.liveReplyPace == pace
                        Surface(
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .minimumInteractiveComponentSize()
                                .semantics {
                                    selected = isSelected
                                    contentDescription = "${pace.label}: ${pace.subtitle}"
                                }
                                .clickable(role = Role.RadioButton) { onSelectLiveReplyPace(pace) }
                                .testTag("settings_live_pace_${pace.code}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = pace.label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                    else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.height(12.dp))
                SettingSwitchRow(
                    title = stringResource(R.string.toggle_voice_reply),
                    subtitle = "Read Maya's replies aloud automatically",
                    checked = preferences.ttsEnabled,
                    onCheckedChange = onToggleTts,
                    testTag = "switch_tts"
                )

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.height(12.dp))
                SettingSwitchRow(
                    title = stringResource(R.string.talk_notification_title),
                    subtitle = stringResource(R.string.talk_notification_subtitle),
                    checked = preferences.talkNotificationEnabled,
                    onCheckedChange = onToggleTalkNotification,
                    testTag = "settings_talk_notification_toggle"
                )

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.height(12.dp))
                SettingSwitchRow(
                    title = stringResource(R.string.live_think_harder_title),
                    subtitle = stringResource(R.string.live_think_harder_subtitle),
                    checked = preferences.liveThinkHarderOnce,
                    onCheckedChange = onToggleLiveThinkHarderOnce,
                    testTag = "settings_live_think_harder_toggle"
                )
            }
        }

        // 2. Language
        item {
            SettingsGroupCard(
                icon = Icons.Rounded.Translate,
                title = stringResource(R.string.language_section_title)
            ) {
                Text(
                    text = stringResource(R.string.language_section_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(AssistantLanguage.entries) { lang ->
                        val selected = preferences.assistantLanguage == lang
                        val label = when (lang) {
                            AssistantLanguage.ENGLISH -> stringResource(R.string.lang_english)
                            AssistantLanguage.HINDI -> stringResource(R.string.lang_hindi)
                            AssistantLanguage.BILINGUAL -> stringResource(R.string.lang_bilingual)
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectLanguage(lang) },
                            label = { Text(label, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("settings_lang_${lang.code}")
                        )
                    }
                }
            }
        }

        // 2b. Daily Briefing & Sleep-Time Quiet Hours
        item {
            SettingsGroupCard(
                icon = Icons.Rounded.NightsStay,
                title = "Daily Routine & Quiet Hours"
            ) {
                SettingSwitchRow(
                    title = stringResource(R.string.daily_briefing_title),
                    subtitle = stringResource(R.string.daily_briefing_subtitle),
                    checked = preferences.dailyBriefingEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateDailyBriefing(
                            enabled,
                            preferences.dailyBriefingHour,
                            preferences.dailyBriefingMinute
                        )
                    },
                    testTag = "switch_daily_briefing"
                )
                AnimatedVisibility(visible = preferences.dailyBriefingEnabled) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Briefing time",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        HourStepperPill(
                            hour24 = preferences.dailyBriefingHour,
                            onDecrement = {
                                val next = (preferences.dailyBriefingHour + 23) % 24
                                onUpdateDailyBriefing(true, next, preferences.dailyBriefingMinute)
                            },
                            onIncrement = {
                                val next = (preferences.dailyBriefingHour + 1) % 24
                                onUpdateDailyBriefing(true, next, preferences.dailyBriefingMinute)
                            },
                            nextTag = "briefing_hour_next"
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.height(12.dp))

                SettingSwitchRow(
                    title = stringResource(R.string.quiet_hours_title),
                    subtitle = stringResource(R.string.quiet_hours_subtitle),
                    checked = preferences.quietHoursEnabled,
                    onCheckedChange = { enabled ->
                        onUpdateQuietHours(
                            enabled,
                            preferences.quietHoursStartHour,
                            preferences.quietHoursEndHour
                        )
                    },
                    testTag = "switch_quiet_hours"
                )
                AnimatedVisibility(visible = preferences.quietHoursEnabled) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Start",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HourStepperPill(
                                hour24 = preferences.quietHoursStartHour,
                                onDecrement = {
                                    val next = (preferences.quietHoursStartHour + 23) % 24
                                    onUpdateQuietHours(true, next, preferences.quietHoursEndHour)
                                },
                                onIncrement = {
                                    val next = (preferences.quietHoursStartHour + 1) % 24
                                    onUpdateQuietHours(true, next, preferences.quietHoursEndHour)
                                },
                                nextTag = "quiet_start_next"
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "End",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            HourStepperPill(
                                hour24 = preferences.quietHoursEndHour,
                                onDecrement = {
                                    val next = (preferences.quietHoursEndHour + 23) % 24
                                    onUpdateQuietHours(true, preferences.quietHoursStartHour, next)
                                },
                                onIncrement = {
                                    val next = (preferences.quietHoursEndHour + 1) % 24
                                    onUpdateQuietHours(true, preferences.quietHoursStartHour, next)
                                },
                                nextTag = "quiet_end_next"
                            )
                        }
                    }
                }
            }
        }

        // 2c. Memory quick link (opens My Stuff -> Memories)
        item {
            SettingsActionCard(
                icon = Icons.Rounded.Psychology,
                title = stringResource(R.string.memory_quick_link_title),
                subtitle = "${stringResource(R.string.memory_quick_link_subtitle)} · $memoriesCount saved",
                onClick = onOpenMemory,
                testTag = "settings_open_memory"
            )
        }

        // 2d. Default Digital Assistant row
        item {
            SettingsActionCard(
                icon = Icons.Rounded.Assistant,
                title = stringResource(R.string.default_assistant_title),
                subtitle = stringResource(R.string.default_assistant_subtitle),
                onClick = onOpenDefaultAssistantSettings,
                testTag = "settings_default_assistant"
            )
        }

        // 3. Accounts & Google (Workspace)
        item {
            SettingsActionCard(
                icon = Icons.Rounded.AccountCircle,
                title = stringResource(R.string.workspace_title),
                subtitle = buildString {
                    append(if (workspaceConnected) "Connected · Calendar, Gmail & Drive" else "Connect Calendar, Gmail, Tasks & Drive")
                    if (deviceContactsCount > 0) append(" · $deviceContactsCount contacts")
                },
                statusText = if (workspaceConnected) "Connected" else null,
                onClick = onOpenWorkspace,
                testTag = "settings_open_workspace"
            )
        }

        // 4. Privacy & Backup
        item {
            SettingsGroupCard(
                icon = Icons.Rounded.Security,
                title = stringResource(R.string.vault_title)
            ) {
                // Vault & Backup row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable {
                            if (vaultRequiresUnlock) {
                                onUnlockVaultRequested { onOpenVault() }
                            } else {
                                onOpenVault()
                            }
                        }
                        .padding(vertical = 6.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("settings_open_vault"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (vaultRequiresUnlock) Icons.Rounded.Fingerprint else Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Vault & Backup",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (vaultRequiresUnlock) {
                                "Locked · Tap to unlock with biometrics"
                            } else {
                                "Private & encrypted · $vaultItemsCount saved, $memoriesCount memories"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                        contentDescription = "Open Vault & Backup",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Biometric Lock Switch (hidden if device lacks biometric hardware)
                if (showBiometricOption) {
                    Spacer(modifier = Modifier.height(10.dp))
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    Spacer(modifier = Modifier.height(12.dp))

                    SettingSwitchRow(
                        title = stringResource(R.string.biometric_lock_label),
                        subtitle = stringResource(R.string.biometric_lock_subtitle),
                        checked = preferences.biometricVaultLock,
                        onCheckedChange = onToggleBiometricLock,
                        testTag = "switch_biometric_lock"
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                Spacer(modifier = Modifier.height(14.dp))

                // Sync Passphrase
                Text(
                    text = "Sync passphrase",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                if (vaultRequiresUnlock) {
                    Text(
                        text = "Unlock with biometrics to view or change your sync passphrase.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = { onUnlockVaultRequested {} },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("unlock_biometric_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Fingerprint,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.biometric_unlock_button))
                    }
                } else {
                    Text(
                        text = "Optional passphrase to keep your backups private across devices.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = passphraseDraft,
                        onValueChange = { passphraseDraft = it },
                        label = { Text("Sync passphrase (optional)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("e2ee_passphrase_input")
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = { onUpdateSyncPassphrase(passphraseDraft) },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .minimumInteractiveComponentSize()
                                .testTag("update_e2ee_key_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Key,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Save passphrase",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (preferences.biometricVaultLock) {
                            OutlinedButton(
                                onClick = onLockVaultNow,
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("lock_vault_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LockOpen,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.biometric_lock_now),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

                // Collapsed "Advanced" Section
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { advancedExpanded = !advancedExpanded }
                        .padding(top = 12.dp, bottom = 4.dp)
                        .minimumInteractiveComponentSize()
                        .testTag("settings_advanced_toggle"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Advanced",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Icon(
                        imageVector = if (advancedExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (advancedExpanded) "Collapse advanced settings" else "Expand advanced settings",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }

                AnimatedVisibility(visible = advancedExpanded) {
                    Column(
                        modifier = Modifier.padding(top = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        SettingSwitchRow(
                            title = stringResource(R.string.local_privacy_label),
                            subtitle = "Handle calls, apps, alarms, and messages directly on your phone.",
                            checked = preferences.strictLocalPrivacy,
                            onCheckedChange = onToggleLocalPrivacy,
                            testTag = "switch_local_privacy"
                        )
                        SettingSwitchRow(
                            title = stringResource(R.string.offline_mode_label),
                            subtitle = "Stay offline and keep everything on this device.",
                            checked = preferences.offlineModeForced,
                            onCheckedChange = onToggleOfflineMode,
                            testTag = "switch_offline_mode"
                        )
                        if (!isPreviewMode) {
                            SettingSwitchRow(
                                title = stringResource(R.string.background_sync_label),
                                subtitle = stringResource(R.string.background_sync_subtitle),
                                checked = preferences.backgroundSyncEnabled,
                                onCheckedChange = onToggleBackgroundSync,
                                testTag = "switch_background_sync"
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (pendingSyncCount > 0) {
                                            "${stringResource(R.string.sync_pending_queue)}: $pendingSyncCount"
                                        } else {
                                            "Synced"
                                        },
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = if (pendingSyncCount > 0) "Waiting to sync your latest changes"
                                        else "All your items are up to date",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                OutlinedButton(
                                    onClick = onFlushOfflineQueue,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("sync_now_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CloudSync,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(stringResource(R.string.sync_now))
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Image Studio
        item {
            SettingsActionCard(
                icon = Icons.Rounded.Brush,
                title = stringResource(R.string.image_studio_title),
                subtitle = stringResource(R.string.image_studio_subtitle),
                onClick = onOpenImageStudio,
                testTag = "settings_open_image_studio"
            )
        }

        // 6. Maps
        item {
            SettingsActionCard(
                icon = Icons.Rounded.Map,
                title = stringResource(R.string.maps_explorer_title),
                subtitle = stringResource(R.string.maps_explorer_subtitle),
                onClick = onOpenMapsExplorer,
                testTag = "settings_open_maps_explorer"
            )
        }

        // 6b. Diagnostics (Test models, Daily Usage Guard, Last 20 requests)
        item {
            SettingsActionCard(
                icon = Icons.Rounded.Speed,
                title = stringResource(R.string.diagnostics_title),
                subtitle = stringResource(R.string.diagnostics_settings_subtitle),
                onClick = onOpenDiagnostics,
                testTag = "settings_open_diagnostics_row"
            )
        }

        // 7. About
        item {
            SettingsGroupCard(
                icon = Icons.Rounded.Info,
                title = "About"
            ) {
                Text(
                    text = "Maya · Version 1.0",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Your private bilingual voice assistant for calls, reminders, notes, and everyday tasks.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Quiet Sign out / Exit preview text button at very bottom
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 20.dp),
                contentAlignment = Alignment.Center
            ) {
                TextButton(
                    onClick = onSignOut,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("sign_out_button")
                ) {
                    Text(
                        text = if (isPreviewMode) stringResource(R.string.exit_test_preview)
                        else stringResource(R.string.sign_out),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        }
    }
}

@Composable
private fun SettingsGroupCard(
    icon: ImageVector,
    title: String,
    content: @Composable () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                RoundedCornerShape(20.dp)
            )
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Spacer(modifier = Modifier.height(12.dp))
            content()
        }
    }
}

@Composable
private fun SettingsActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    statusText: String? = null,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!statusText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

@Composable
private fun HourStepperPill(
    hour24: Int,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    nextTag: String
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(MayaDesignTokens.CardRadius)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            TextButton(
                onClick = onDecrement,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .semantics { contentDescription = "Decrease hour" }
            ) {
                Text("-", style = MaterialTheme.typography.titleMedium)
            }
            Text(
                text = QuietHoursHelper.formatHour(hour24),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            TextButton(
                onClick = onIncrement,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .semantics { contentDescription = "Increase hour" }
                    .testTag(nextTag)
            ) {
                Text("+", style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}
