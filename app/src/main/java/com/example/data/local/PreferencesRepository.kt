package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.aetherDataStore: DataStore<Preferences> by preferencesDataStore(name = "aether_prefs")

enum class AssistantLanguage(
    val code: String,
    val shortChip: String,
    val displayName: String
) {
    ENGLISH("en", "EN", "English"),
    HINDI("hi", "हिं", "हिन्दी (Hindi)"),
    BILINGUAL("both", "EN/हिं", "Both (EN + हिन्दी)");

    companion object {
        fun fromCode(code: String?): AssistantLanguage =
            entries.firstOrNull { it.code == code } ?: BILINGUAL
    }
}

enum class AppThemeMode(
    val code: String,
    val label: String
) {
    SYSTEM("system", "System"),
    LIGHT("light", "Light"),
    DARK("dark", "Dark"),
    AMOLED("amoled", "AMOLED");

    companion object {
        fun fromCode(code: String?): AppThemeMode =
            entries.firstOrNull { it.code == code } ?: DARK
    }
}

enum class AccentColorOption(
    val code: String,
    val label: String
) {
    CYAN("cyan", "Ocean Cyan"),
    INDIGO("indigo", "Electric Indigo"),
    EMERALD("emerald", "Mint Emerald"),
    AMBER("amber", "Warm Amber"),
    ROSE("rose", "Coral Rose");

    companion object {
        fun fromCode(code: String?): AccentColorOption =
            entries.firstOrNull { it.code == code } ?: CYAN
    }
}

enum class LiveReplyPace(
    val code: String,
    val label: String,
    val subtitle: String,
    val silenceDurationMs: Int,
    val prefixPaddingMs: Int
) {
    PATIENT("patient", "Patient", "Waits longer during pauses", 1200, 260),
    NORMAL("normal", "Normal", "Balanced for natural pauses", 650, 180),
    FAST("fast", "Fast", "Replies right away", 380, 100);

    companion object {
        fun fromCode(code: String?): LiveReplyPace =
            entries.firstOrNull { it.code == code } ?: NORMAL
    }
}

data class UserPrivacyPreferences(
    val ttsEnabled: Boolean = true,
    val ttsSpeechRate: Float = 1.0f,
    val strictLocalPrivacy: Boolean = true,
    val offlineModeForced: Boolean = false,
    val syncPassphrase: String = "",
    val assistantLanguage: AssistantLanguage = AssistantLanguage.BILINGUAL,
    val biometricVaultLock: Boolean = false,
    val backgroundSyncEnabled: Boolean = true,
    val lastBackgroundSyncMillis: Long = 0L,
    val onboardingCompleted: Boolean = false,
    val preferredUserName: String = "",
    val dailyBriefingEnabled: Boolean = false,
    val dailyBriefingHour: Int = 8,
    val dailyBriefingMinute: Int = 0,
    val quietHoursEnabled: Boolean = false,
    val quietHoursStartHour: Int = 22,
    val quietHoursEndHour: Int = 7,
    val themeMode: AppThemeMode = AppThemeMode.DARK,
    val accentColor: AccentColorOption = AccentColorOption.CYAN,
    val liveReplyPace: LiveReplyPace = LiveReplyPace.NORMAL,
    val liveKeepScreenOn: Boolean = true,
    val talkNotificationEnabled: Boolean = false,
    val liveThinkHarderOnce: Boolean = false,
    val dailyUsageJson: String = "",
    val askedNotificationListenerAccess: Boolean = false
)

class PreferencesRepository(private val context: Context) {
    private val ttsKey = booleanPreferencesKey("tts_enabled")
    private val ttsSpeedKey = floatPreferencesKey("tts_speech_rate")
    private val localPrivacyKey = booleanPreferencesKey("strict_local_privacy")
    private val offlineModeKey = booleanPreferencesKey("offline_mode_forced")
    private val passphraseKey = stringPreferencesKey("e2ee_sync_passphrase")
    private val languageKey = stringPreferencesKey("assistant_language")
    private val biometricLockKey = booleanPreferencesKey("biometric_vault_lock")
    private val backgroundSyncKey = booleanPreferencesKey("background_sync_enabled")
    private val lastSyncMillisKey = longPreferencesKey("last_background_sync_millis")
    private val onboardingCompletedKey = booleanPreferencesKey("onboarding_completed")
    private val preferredUserNameKey = stringPreferencesKey("preferred_user_name")
    private val dailyBriefingEnabledKey = booleanPreferencesKey("daily_briefing_enabled")
    private val dailyBriefingHourKey = intPreferencesKey("daily_briefing_hour")
    private val dailyBriefingMinuteKey = intPreferencesKey("daily_briefing_minute")
    private val quietHoursEnabledKey = booleanPreferencesKey("quiet_hours_enabled")
    private val quietHoursStartKey = intPreferencesKey("quiet_hours_start_hour")
    private val quietHoursEndKey = intPreferencesKey("quiet_hours_end_hour")
    private val themeModeKey = stringPreferencesKey("app_theme_mode")
    private val accentColorKey = stringPreferencesKey("app_accent_color")
    private val liveReplyPaceKey = stringPreferencesKey("live_reply_pace")
    private val liveKeepScreenOnKey = booleanPreferencesKey("live_keep_screen_on")
    private val talkNotificationEnabledKey = booleanPreferencesKey("talk_notification_enabled")
    private val liveThinkHarderOnceKey = booleanPreferencesKey("live_think_harder_once")
    private val dailyUsageJsonKey = stringPreferencesKey("daily_model_usage_json")
    private val askedNotificationListenerAccessKey = booleanPreferencesKey("asked_notification_listener_access")

    val preferences: Flow<UserPrivacyPreferences> = context.aetherDataStore.data.map { prefs ->
        UserPrivacyPreferences(
            ttsEnabled = prefs[ttsKey] ?: true,
            ttsSpeechRate = (prefs[ttsSpeedKey] ?: 1.0f).coerceIn(0.6f, 1.8f),
            strictLocalPrivacy = prefs[localPrivacyKey] ?: true,
            offlineModeForced = prefs[offlineModeKey] ?: false,
            syncPassphrase = prefs[passphraseKey] ?: "",
            assistantLanguage = AssistantLanguage.fromCode(prefs[languageKey]),
            biometricVaultLock = prefs[biometricLockKey] ?: false,
            backgroundSyncEnabled = prefs[backgroundSyncKey] ?: true,
            lastBackgroundSyncMillis = prefs[lastSyncMillisKey] ?: 0L,
            onboardingCompleted = prefs[onboardingCompletedKey] ?: false,
            preferredUserName = prefs[preferredUserNameKey] ?: "",
            dailyBriefingEnabled = prefs[dailyBriefingEnabledKey] ?: false,
            dailyBriefingHour = (prefs[dailyBriefingHourKey] ?: 8).coerceIn(0, 23),
            dailyBriefingMinute = (prefs[dailyBriefingMinuteKey] ?: 0).coerceIn(0, 59),
            quietHoursEnabled = prefs[quietHoursEnabledKey] ?: false,
            quietHoursStartHour = (prefs[quietHoursStartKey] ?: 22).coerceIn(0, 23),
            quietHoursEndHour = (prefs[quietHoursEndKey] ?: 7).coerceIn(0, 23),
            themeMode = AppThemeMode.fromCode(prefs[themeModeKey]),
            accentColor = AccentColorOption.fromCode(prefs[accentColorKey]),
            liveReplyPace = LiveReplyPace.fromCode(prefs[liveReplyPaceKey]),
            liveKeepScreenOn = prefs[liveKeepScreenOnKey] ?: true,
            talkNotificationEnabled = prefs[talkNotificationEnabledKey] ?: false,
            liveThinkHarderOnce = prefs[liveThinkHarderOnceKey] ?: false,
            dailyUsageJson = prefs[dailyUsageJsonKey] ?: "",
            askedNotificationListenerAccess = prefs[askedNotificationListenerAccessKey] ?: false
        )
    }

    suspend fun setTtsEnabled(enabled: Boolean) {
        context.aetherDataStore.edit { it[ttsKey] = enabled }
    }

    suspend fun setTtsSpeechRate(rate: Float) {
        context.aetherDataStore.edit { it[ttsSpeedKey] = rate.coerceIn(0.6f, 1.8f) }
    }

    suspend fun setStrictLocalPrivacy(enabled: Boolean) {
        context.aetherDataStore.edit { it[localPrivacyKey] = enabled }
    }

    suspend fun setOfflineModeForced(enabled: Boolean) {
        context.aetherDataStore.edit { it[offlineModeKey] = enabled }
    }

    suspend fun setSyncPassphrase(passphrase: String) {
        context.aetherDataStore.edit { it[passphraseKey] = passphrase }
    }

    suspend fun setAssistantLanguage(language: AssistantLanguage) {
        context.aetherDataStore.edit { it[languageKey] = language.code }
    }

    suspend fun setBiometricVaultLock(enabled: Boolean) {
        context.aetherDataStore.edit { it[biometricLockKey] = enabled }
    }

    suspend fun setBackgroundSyncEnabled(enabled: Boolean) {
        context.aetherDataStore.edit { it[backgroundSyncKey] = enabled }
    }

    suspend fun setLastBackgroundSyncMillis(timestampMillis: Long) {
        context.aetherDataStore.edit { it[lastSyncMillisKey] = timestampMillis }
    }

    suspend fun setOnboardingCompleted(completed: Boolean) {
        context.aetherDataStore.edit { it[onboardingCompletedKey] = completed }
    }

    suspend fun setPreferredUserName(name: String) {
        context.aetherDataStore.edit { it[preferredUserNameKey] = name.trim() }
    }

    suspend fun setDailyBriefing(enabled: Boolean, hour: Int? = null, minute: Int? = null) {
        context.aetherDataStore.edit { prefs ->
            prefs[dailyBriefingEnabledKey] = enabled
            if (hour != null) prefs[dailyBriefingHourKey] = hour.coerceIn(0, 23)
            if (minute != null) prefs[dailyBriefingMinuteKey] = minute.coerceIn(0, 59)
        }
    }

    suspend fun setQuietHours(enabled: Boolean, startHour: Int? = null, endHour: Int? = null) {
        context.aetherDataStore.edit { prefs ->
            prefs[quietHoursEnabledKey] = enabled
            if (startHour != null) prefs[quietHoursStartKey] = startHour.coerceIn(0, 23)
            if (endHour != null) prefs[quietHoursEndKey] = endHour.coerceIn(0, 23)
        }
    }

    suspend fun setThemeMode(mode: AppThemeMode) {
        context.aetherDataStore.edit { it[themeModeKey] = mode.code }
    }

    suspend fun setAccentColor(accent: AccentColorOption) {
        context.aetherDataStore.edit { it[accentColorKey] = accent.code }
    }

    suspend fun setLiveReplyPace(pace: LiveReplyPace) {
        context.aetherDataStore.edit { it[liveReplyPaceKey] = pace.code }
    }

    suspend fun setLiveKeepScreenOn(enabled: Boolean) {
        context.aetherDataStore.edit { it[liveKeepScreenOnKey] = enabled }
    }

    suspend fun setTalkNotificationEnabled(enabled: Boolean) {
        context.aetherDataStore.edit { it[talkNotificationEnabledKey] = enabled }
    }

    suspend fun setLiveThinkHarderOnce(enabled: Boolean) {
        context.aetherDataStore.edit { it[liveThinkHarderOnceKey] = enabled }
    }

    suspend fun setDailyUsageJson(json: String) {
        context.aetherDataStore.edit { it[dailyUsageJsonKey] = json }
    }

    suspend fun setAskedNotificationListenerAccess(asked: Boolean) {
        context.aetherDataStore.edit { it[askedNotificationListenerAccessKey] = asked }
    }
}
