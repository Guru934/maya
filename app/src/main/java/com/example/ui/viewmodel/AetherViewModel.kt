package com.example.ui.viewmodel

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.core.intent.ActionExecutionResult
import com.example.core.intent.AssistantAction
import com.example.core.intent.DeviceActionExecutor
import com.example.core.intent.DeviceContact
import com.example.core.intent.LocalIntentRouter
import com.example.core.intent.MayaReminder
import com.example.core.intent.ReminderCodec
import com.example.core.intent.RoutingLayer
import com.example.core.intent.SmartAutoRoute
import com.example.core.intent.SmartAutoRouter
import com.example.core.intent.ToolCardAttachment
import com.example.core.media.NowPlayingState
import com.example.core.media.YouTubeSearchCardAttachment
import com.example.core.media.YouTubeVideoItem
import com.example.core.security.ChatMessageCodec
import com.example.core.security.CryptoVault
import com.example.core.security.SnapshotRestoreResult
import com.example.core.security.VaultArchiveSerializer
import com.example.core.voice.GeminiLiveVoiceManager
import com.example.core.voice.LiveSessionUiState
import com.example.core.voice.MayaLiveVoice
import com.example.core.voice.VoiceEngine
import com.example.core.voice.VoiceUiState
import android.os.Build
import com.example.core.errors.FriendlyErrorClassifier
import com.example.core.intent.ContactResolutionResult
import com.example.core.reminders.QuietHoursHelper
import com.example.core.reminders.ReminderAlarmReceiver
import com.example.core.reminders.ReminderEventBus
import com.example.core.reminders.ReminderScheduler
import com.example.core.tools.DeviceClockTool
import com.example.core.tools.NaturalDateTimeParser
import com.example.core.tools.SensitiveDataFilter
import com.example.core.voice.LiveTranscriptTurn
import com.example.data.local.AetherDao
import com.example.data.local.AssistantLanguage
import com.example.data.local.ChatSessionEntity
import com.example.data.local.LiveReplyPace
import com.example.data.local.LocalMemoryEntity
import com.example.data.local.LocalMessageEntity
import com.example.data.local.LocalVaultEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.ScheduledReminderEntity
import com.example.data.local.UserPrivacyPreferences
import com.example.service.HandsFreeCommand
import com.example.service.HandsFreeControlBus
import com.example.data.remote.ChatStreamEvent
import com.example.data.remote.ChatbotRole
import com.example.data.remote.ConnectedDeviceDoc
import com.example.data.remote.DiagnosticRequestLog
import com.example.data.remote.GeminiAssistantRepository
import com.example.data.remote.GeminiChatMode
import com.example.data.remote.GoogleWorkspaceRepository
import com.example.data.remote.MayaDiagnosticsStore
import com.example.data.remote.MayaModelConfig
import com.example.data.remote.ModelHealthTestResult
import com.example.data.remote.ModelUsageSnapshot
import com.example.data.remote.StudioAspectRatio
import com.example.data.remote.SyncRepository
import com.example.data.remote.WorkspaceSnapshot
import com.example.ui.state.AssistantNavEvent
import com.example.ui.state.AssistantProcessingState
import com.example.ui.state.ChatSessionSummary
import com.example.ui.state.ContactNotFoundPrompt
import com.example.ui.state.ContactPickerPrompt
import com.example.ui.state.DecryptedMemory
import com.example.ui.state.DecryptedMessage
import com.example.ui.state.DecryptedVaultItem
import com.example.ui.state.GroundingAttachment
import com.example.ui.state.ImageStudioUiState
import com.example.ui.state.MapPinItem
import com.example.ui.state.MapsExplorerUiState
import com.example.ui.state.ReminderFollowUpPrompt
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class AetherViewModel(
    private val currentUserId: String,
    private val userDisplayName: String,
    private val userEmail: String?,
    private val deviceId: String,
    private val isPreviewMode: Boolean = false,
    private val isOnlineProvider: () -> Boolean,
    private val syncRepository: SyncRepository?,
    private val dao: AetherDao,
    private val preferencesRepository: PreferencesRepository,
    private val geminiRepository: GeminiAssistantRepository,
    private val workspaceRepository: GoogleWorkspaceRepository,
    private val voiceEngine: VoiceEngine,
    private val actionExecutor: DeviceActionExecutor,
    private val localIntentRouter: LocalIntentRouter,
    private val liveVoiceManager: GeminiLiveVoiceManager = GeminiLiveVoiceManager(),
    private val reminderScheduler: ReminderScheduler? = null,
    private val onBackgroundSyncChanged: (Boolean) -> Unit = {},
    private val onScheduleImmediateSync: () -> Unit = {},
    private val onDailyBriefingChanged: (Boolean, Int, Int) -> Unit = { _, _, _ -> },
    private val onHandsFreeServiceChanged: (Boolean) -> Unit = {},
    private val onQuickTalkNotificationChanged: (Boolean) -> Unit = {}
) : ViewModel() {

    private val _isVaultSessionUnlocked = MutableStateFlow(false)

    private val _processingState = MutableStateFlow<AssistantProcessingState>(AssistantProcessingState.Idle)
    val processingState: StateFlow<AssistantProcessingState> = _processingState.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _vaultSearchQuery = MutableStateFlow("")
    val vaultSearchQuery: StateFlow<String> = _vaultSearchQuery.asStateFlow()

    private val _workspaceSnapshot = MutableStateFlow(WorkspaceSnapshot())
    val workspaceSnapshot: StateFlow<WorkspaceSnapshot> = _workspaceSnapshot.asStateFlow()

    private val _workspaceAccessToken = MutableStateFlow<String?>(null)
    val workspaceAccessToken: StateFlow<String?> = _workspaceAccessToken.asStateFlow()

    private val _deviceContacts = MutableStateFlow<List<DeviceContact>>(emptyList())
    val deviceContacts: StateFlow<List<DeviceContact>> = _deviceContacts.asStateFlow()

    private val _isDriveBackupBusy = MutableStateFlow(false)
    val isDriveBackupBusy: StateFlow<Boolean> = _isDriveBackupBusy.asStateFlow()

    private val _chatMode = MutableStateFlow(GeminiChatMode.GENERAL)
    val chatMode: StateFlow<GeminiChatMode> = _chatMode.asStateFlow()

    private val _chatbotRole = MutableStateFlow(ChatbotRole.CONCIERGE)
    val chatbotRole: StateFlow<ChatbotRole> = _chatbotRole.asStateFlow()

    private val _imageStudioState = MutableStateFlow<ImageStudioUiState>(ImageStudioUiState.Idle)
    val imageStudioState: StateFlow<ImageStudioUiState> = _imageStudioState.asStateFlow()

    private val _mapsExplorerState = MutableStateFlow(MapsExplorerUiState())
    val mapsExplorerState: StateFlow<MapsExplorerUiState> = _mapsExplorerState.asStateFlow()

    private val _pendingNavEvent = MutableStateFlow<AssistantNavEvent?>(null)
    val pendingNavEvent: StateFlow<AssistantNavEvent?> = _pendingNavEvent.asStateFlow()

    private val _pendingStudioPrompt = MutableStateFlow("")
    val pendingStudioPrompt: StateFlow<String> = _pendingStudioPrompt.asStateFlow()

    val diagnosticsStore: MayaDiagnosticsStore = MayaDiagnosticsStore(
        onPersistDailyUsage = { json ->
            viewModelScope.launch {
                preferencesRepository.setDailyUsageJson(json)
            }
        }
    )

    val diagnosticsLogs: StateFlow<List<DiagnosticRequestLog>> = diagnosticsStore.logs
    val modelUsageSnapshots: StateFlow<List<ModelUsageSnapshot>> = diagnosticsStore.usageSnapshots

    private val _smartModeEnabled = MutableStateFlow(false)
    val smartModeEnabled: StateFlow<Boolean> = _smartModeEnabled.asStateFlow()

    val smartModeUsedToday: StateFlow<Int> = diagnosticsStore.dailyCounts
        .map { it[MayaModelConfig.TEXT_SMART_MODEL] ?: 0 }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    private val _modelTestResults = MutableStateFlow<List<ModelHealthTestResult>>(emptyList())
    val modelTestResults: StateFlow<List<ModelHealthTestResult>> = _modelTestResults.asStateFlow()

    private val _isTestingModels = MutableStateFlow(false)
    val isTestingModels: StateFlow<Boolean> = _isTestingModels.asStateFlow()

    private var dailyUsageHydrated = false

    private val _pendingPermissionAction = MutableStateFlow<AssistantAction?>(null)
    val pendingPermissionAction: StateFlow<AssistantAction?> = _pendingPermissionAction.asStateFlow()

    private val _pendingConfirmationAction = MutableStateFlow<AssistantAction?>(null)
    val pendingConfirmationAction: StateFlow<AssistantAction?> = _pendingConfirmationAction.asStateFlow()

    private val _needsNotificationPermission = MutableStateFlow(false)
    val needsNotificationPermission: StateFlow<Boolean> = _needsNotificationPermission.asStateFlow()

    private val _needsExactAlarmPermission = MutableStateFlow(false)
    val needsExactAlarmPermission: StateFlow<Boolean> = _needsExactAlarmPermission.asStateFlow()

    private val _pendingLocationAction = MutableStateFlow<AssistantAction?>(null)
    val pendingLocationAction: StateFlow<AssistantAction?> = _pendingLocationAction.asStateFlow()

    private val _needsBluetoothPermission = MutableStateFlow(false)
    val needsBluetoothPermission: StateFlow<Boolean> = _needsBluetoothPermission.asStateFlow()

    private val _needsWriteSettingsPermission = MutableStateFlow(false)
    val needsWriteSettingsPermission: StateFlow<Boolean> = _needsWriteSettingsPermission.asStateFlow()

    private val _needsDndPolicyPermission = MutableStateFlow(false)
    val needsDndPolicyPermission: StateFlow<Boolean> = _needsDndPolicyPermission.asStateFlow()

    private val _contactPickerPrompt = MutableStateFlow<ContactPickerPrompt?>(null)
    val contactPickerPrompt: StateFlow<ContactPickerPrompt?> = _contactPickerPrompt.asStateFlow()

    private val _contactNotFoundPrompt = MutableStateFlow<ContactNotFoundPrompt?>(null)
    val contactNotFoundPrompt: StateFlow<ContactNotFoundPrompt?> = _contactNotFoundPrompt.asStateFlow()

    private val _reminderFollowUpPrompt = MutableStateFlow<ReminderFollowUpPrompt?>(null)
    val reminderFollowUpPrompt: StateFlow<ReminderFollowUpPrompt?> = _reminderFollowUpPrompt.asStateFlow()

    private val _activeSessionId = MutableStateFlow(DEFAULT_SESSION_ID)
    val activeSessionId: StateFlow<String> = _activeSessionId.asStateFlow()

    private val _chatSearchQuery = MutableStateFlow("")
    val chatSearchQuery: StateFlow<String> = _chatSearchQuery.asStateFlow()

    private var exactAlarmPromptShownThisSession = false
    private var awaitingNoteContent = false
    private var lastFailedPrompt: String? = null
    private var lastFailedPhoto: Bitmap? = null

    private var activeCommandJob: Job? = null

    private val _lastActions = MutableStateFlow<Map<String, AssistantAction>>(emptyMap())
    private val _toolCardByMsgId = MutableStateFlow<Map<String, ToolCardAttachment>>(emptyMap())
    private val _youtubeCardByMsgId = MutableStateFlow<Map<String, YouTubeSearchCardAttachment>>(emptyMap())
    private val _savedMemoryByMsgId = MutableStateFlow<Map<String, String>>(emptyMap())
    private val _groundingByMsgId = MutableStateFlow<Map<String, GroundingAttachment>>(emptyMap())
    private val _modelTagByMsgId = MutableStateFlow<Map<String, String>>(emptyMap())

    val voiceState: StateFlow<VoiceUiState> = voiceEngine.state
    val liveState: StateFlow<LiveSessionUiState> = liveVoiceManager.state
    val nowPlaying: StateFlow<NowPlayingState> = actionExecutor.mediaTools.sessionBridge.nowPlaying

    val preferences: StateFlow<UserPrivacyPreferences> = preferencesRepository.preferences
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = UserPrivacyPreferences()
        )

    val isVaultUnlocked: StateFlow<Boolean> = combine(
        preferences,
        _isVaultSessionUnlocked
    ) { prefs, sessionUnlocked ->
        !prefs.biometricVaultLock || sessionUnlocked
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = true
    )

    private val cryptoVaultFlow: StateFlow<CryptoVault> = preferencesRepository.preferences
        .map { prefs -> CryptoVault(currentUserId, prefs.syncPassphrase) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.Eagerly,
            initialValue = CryptoVault(currentUserId)
        )

    val encryptionFingerprint: StateFlow<String> = cryptoVaultFlow
        .map { it.keyFingerprint }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = CryptoVault(currentUserId).keyFingerprint
        )

    val hardwareKeystoreReady: Boolean = CryptoVault.ensureHardwareKeystoreReady()

    // Real-time Firestore observation synced into Room; disabled in Debug Preview mode (unauthenticated)
    private val cloudSyncTrigger = if (isPreviewMode || syncRepository == null) {
        emptyFlow()
    } else {
        syncRepository.observeMemories(currentUserId)
            .catch { err ->
                val fsErr = generateSequence(err) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && err is CancellationException) throw err
                Log.w(TAG, "Firestore memories listener offline/error", fsErr ?: err)
            }
    }

    private val cloudVaultTrigger = if (isPreviewMode || syncRepository == null) {
        emptyFlow()
    } else {
        syncRepository.observeVaultItems(currentUserId)
            .catch { err ->
                val fsErr = generateSequence(err) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && err is CancellationException) throw err
                Log.w(TAG, "Firestore vault listener offline/error", fsErr ?: err)
            }
    }

    private val cloudConvTrigger = if (isPreviewMode || syncRepository == null) {
        emptyFlow()
    } else {
        syncRepository.observeConversations(currentUserId)
            .catch { err ->
                val fsErr = generateSequence(err) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (fsErr == null && err is CancellationException) throw err
                Log.w(TAG, "Firestore conversations listener offline/error", fsErr ?: err)
            }
    }

    val connectedDevices: StateFlow<List<ConnectedDeviceDoc>> =
        if (isPreviewMode || syncRepository == null) {
            flowOf(
                listOf(
                    ConnectedDeviceDoc(
                        id = deviceId,
                        userId = currentUserId,
                        deviceName = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} (Preview)",
                        platform = "android",
                        appVersion = "1.0-debug",
                        e2eeReady = hardwareKeystoreReady
                    )
                )
            ).stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = emptyList()
            )
        } else {
            syncRepository.observeConnectedDevices(currentUserId)
                .catch { err ->
                    val fsErr = generateSequence(err) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (fsErr == null && err is CancellationException) throw err
                    Log.w(TAG, "Connected devices stream error", fsErr ?: err)
                    emit(emptyList())
                }
                .stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                    initialValue = emptyList()
                )
        }

    val pendingSyncCount: StateFlow<Int> = dao.observePendingSync(currentUserId)
        .map { it.size }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = 0
        )

    val effectiveDisplayName: StateFlow<String> = preferences
        .map { prefs -> prefs.preferredUserName.ifBlank { userDisplayName } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = userDisplayName
        )

    val chatSessions: StateFlow<List<ChatSessionSummary>> = combine(
        dao.observeChatSessions(currentUserId),
        _chatSearchQuery
    ) { entities, query ->
        val q = query.trim().lowercase()
        entities.map { entity ->
            ChatSessionSummary(
                id = entity.id,
                title = entity.title,
                isPinned = entity.isPinned,
                updatedAtMillis = entity.updatedAtMillis
            )
        }.filter { session ->
            q.isBlank() || session.title.lowercase().contains(q)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = emptyList()
    )

    val messages: StateFlow<List<DecryptedMessage>> = combine(
        _activeSessionId.flatMapLatest { sid -> dao.observeMessagesForSession(currentUserId, sid) },
        cryptoVaultFlow,
        combine(_lastActions, _toolCardByMsgId, _youtubeCardByMsgId) { a, t, y -> Triple(a, t, y) },
        _groundingByMsgId,
        combine(_modelTagByMsgId, _savedMemoryByMsgId) { m, s -> m to s }
    ) { entities, vault, actionAndCards, groundingMap, extras ->
        val (actionMap, cardMap, ytCardMap) = actionAndCards
        val (modelMap, savedMemMap) = extras
        entities.map { entity ->
            val decryptedRaw = vault.decrypt(entity.encryptedContent, entity.iv)
            val decoded = ChatMessageCodec.decode(decryptedRaw)
            DecryptedMessage(
                id = entity.id,
                role = entity.role,
                text = decoded.text,
                routingLayer = when (entity.routingLayer) {
                    "gemini_cloud" -> RoutingLayer.GEMINI_CLOUD
                    "offline_cache" -> RoutingLayer.OFFLINE_CACHE
                    else -> RoutingLayer.LOCAL_INTENT
                },
                actionType = entity.actionType,
                action = actionMap[entity.id] ?: AssistantAction.None,
                toolCard = cardMap[entity.id],
                youtubeCard = ytCardMap[entity.id],
                savedMemoryText = savedMemMap[entity.id],
                modelTag = modelMap[entity.id].orEmpty().ifBlank { decoded.modelTag },
                grounding = groundingMap[entity.id] ?: decoded.grounding,
                sourceDevice = entity.sourceDevice,
                createdAtMillis = entity.createdAtMillis,
                syncedToCloud = entity.syncedToCloud
            )
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = emptyList()
    )

    val memories: StateFlow<List<DecryptedMemory>> = combine(
        dao.observeMemories(currentUserId),
        cryptoVaultFlow,
        _vaultSearchQuery
    ) { entities, vault, query ->
        val q = query.trim().lowercase()
        entities.map { entity ->
            DecryptedMemory(
                id = entity.id,
                category = entity.category,
                text = vault.decrypt(entity.encryptedPayload, entity.iv),
                sourceDevice = entity.sourceDevice,
                importance = entity.importance,
                updatedAtMillis = entity.updatedAtMillis,
                syncedToCloud = entity.syncedToCloud
            )
        }.filter { mem ->
            q.isBlank() || mem.text.lowercase().contains(q) || mem.category.lowercase().contains(q)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = emptyList()
    )

    val vaultItems: StateFlow<List<DecryptedVaultItem>> = combine(
        dao.observeVaultItems(currentUserId),
        cryptoVaultFlow,
        _vaultSearchQuery
    ) { entities, vault, query ->
        val q = query.trim().lowercase()
        entities.map { entity ->
            val raw = vault.decrypt(entity.encryptedPayload, entity.iv)
            val lines = raw.split("\n", limit = 2)
            val title = entity.titlePreview.ifBlank { lines.firstOrNull().orEmpty().take(60) }
            val body = if (lines.size > 1) lines[1] else raw
            DecryptedVaultItem(
                id = entity.id,
                itemType = entity.itemType,
                titlePreview = title,
                body = body,
                workspaceSynced = entity.workspaceSynced,
                sourceDevice = entity.sourceDevice,
                updatedAtMillis = entity.updatedAtMillis,
                syncedToCloud = entity.syncedToCloud
            )
        }.filter { item ->
            q.isBlank() ||
                item.titlePreview.lowercase().contains(q) ||
                item.body.lowercase().contains(q) ||
                item.itemType.lowercase().contains(q)
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
        initialValue = emptyList()
    )

    val reminders: StateFlow<List<MayaReminder>> = dao.observeScheduledReminders(currentUserId)
        .map { entities ->
            entities.map { entity ->
                MayaReminder(
                    id = entity.id,
                    title = entity.title,
                    timeLabel = entity.timeLabel,
                    repeatRule = entity.repeatRule,
                    isDone = entity.isDone,
                    triggerAtMillis = entity.triggerAtMillis,
                    createdAtMillis = entity.createdAtMillis,
                    syncedToCloud = entity.syncedToCloud
                )
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    val notes: StateFlow<List<DecryptedVaultItem>> = vaultItems
        .map { list -> list.filter { it.itemType != ReminderCodec.ITEM_TYPE_REMINDER } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = emptyList()
        )

    init {
        if (!isPreviewMode && syncRepository != null) {
            viewModelScope.launch { cloudSyncTrigger.collect {} }
            viewModelScope.launch { cloudVaultTrigger.collect {} }
            viewModelScope.launch { cloudConvTrigger.collect {} }

            viewModelScope.launch {
                val prefs = preferences.value
                val vault = cryptoVaultFlow.value
                syncRepository.upsertUserProfile(
                    displayName = userDisplayName,
                    email = userEmail,
                    preferredVoiceTts = prefs.ttsEnabled,
                    localPrivacyMode = prefs.strictLocalPrivacy,
                    offlineSyncEnabled = true,
                    encryptionKeyFingerprint = vault.keyFingerprint
                )
                syncRepository.registerDevice(deviceId = deviceId, e2eeReady = hardwareKeystoreReady)
                syncRepository.flushPendingSyncQueue()
            }
        }
        refreshDeviceContacts()
        actionExecutor.mediaTools.sessionBridge.startObserving()

        // Sync user's speaking speed, Live reply pace, keep-screen-on, notification shortcut, and daily usage
        viewModelScope.launch {
            preferences.collect { prefs ->
                voiceEngine.setSpeechRate(prefs.ttsSpeechRate)
                liveVoiceManager.setReplyPace(prefs.liveReplyPace)
                liveVoiceManager.setKeepScreenOn(prefs.liveKeepScreenOn)
                onQuickTalkNotificationChanged(prefs.talkNotificationEnabled)
                if (!dailyUsageHydrated && prefs.dailyUsageJson.isNotBlank()) {
                    dailyUsageHydrated = true
                    diagnosticsStore.loadPersistedUsage(prefs.dailyUsageJson)
                }
            }
        }

        // Pre-warm Gemini Live model/tools in the background for faster first reply
        prewarmLiveVoice()

        // When a scheduled reminder fires while Maya is open, speak it aloud (or announce inside active Live/Car call)
        viewModelScope.launch {
            ReminderEventBus.firedEvents.collect { event ->
                _statusBanner.value = "Reminder: ${event.title}"
                val prefs = preferences.value
                if (liveVoiceManager.state.value.isLive) {
                    liveVoiceManager.announceIncomingReminder(event.title)
                } else {
                    val spoken = if (prefs.assistantLanguage == AssistantLanguage.HINDI) {
                        "रिमाइंडर: ${event.title}"
                    } else {
                        "Reminder: ${event.title}"
                    }
                    speakIfAllowed(spoken, prefs.assistantLanguage)
                }
            }
        }

        // Handle notification action buttons from MayaHandsFreeService (Stop / Mute / Start Live / Car Mode)
        viewModelScope.launch {
            HandsFreeControlBus.commands.collect { command ->
                when (command) {
                    HandsFreeCommand.STOP_LIVE -> stopLiveVoiceSession()
                    HandsFreeCommand.TOGGLE_MUTE -> toggleLiveMute()
                    HandsFreeCommand.START_LIVE -> startLiveVoiceSession(carMode = false)
                    HandsFreeCommand.START_CAR_MODE -> startLiveVoiceSession(carMode = true)
                }
            }
        }

        // Smart reminder follow-up when a reminder is snoozed 3+ times from notification
        viewModelScope.launch {
            ReminderEventBus.snoozeFollowUpEvents.collect { event ->
                _reminderFollowUpPrompt.value = ReminderFollowUpPrompt(
                    reminderId = event.reminderId,
                    title = event.title,
                    snoozeCount = event.snoozeCount
                )
            }
        }
    }

    private fun speakIfAllowed(text: String, language: AssistantLanguage) {
        if (text.isBlank()) return
        val prefs = preferences.value
        if (!prefs.ttsEnabled) return
        if (QuietHoursHelper.isQuietTimeNow(prefs)) return
        voiceEngine.speak(text, language)
    }

    fun refreshDeviceContacts() {
        _deviceContacts.value = actionExecutor.lookupContacts()
    }

    fun prewarmLiveVoice() {
        val prefs = preferences.value
        if (!prefs.offlineModeForced && isOnlineProvider()) {
            liveVoiceManager.prewarm(
                language = prefs.assistantLanguage,
                replyPace = prefs.liveReplyPace
            )
        }
    }

    fun startLiveVoiceSession(carMode: Boolean = false) {
        val prefs = preferences.value
        val offline = prefs.offlineModeForced || !isOnlineProvider()
        voiceEngine.stopListening()
        voiceEngine.stopSpeaking()

        if (offline) {
            _statusBanner.value = "Offline — using quick on-device voice instead."
            startVoiceCommand()
            return
        }

        if (carMode) {
            onHandsFreeServiceChanged(true)
        }

        viewModelScope.launch {
            val (allMemories, contactNames, installedApps, wsContext) = coroutineScope {
                val memDef = async(Dispatchers.IO) { loadAllDecryptedMemories() }
                val contactsDef = async(Dispatchers.IO) { actionExecutor.getContactNamesForAiContext() }
                val appsDef = async(Dispatchers.IO) { actionExecutor.getInstalledAppLabels() }
                val wsDef = async(Dispatchers.IO) { buildWorkspaceSummaryText() }
                Quad(memDef.await(), contactsDef.await(), appsDef.await(), wsDef.await())
            }
            val rankedMemories = SensitiveDataFilter.rankRelevantMemories(
                query = "",
                memories = allMemories,
                limit = MayaModelConfig.MAX_MEMORIES_IN_PROMPT
            ).map { "[${it.category}] ${it.text}" }
            val useThinkHarder = prefs.liveThinkHarderOnce

            liveVoiceManager.startSession(
                language = prefs.assistantLanguage,
                role = _chatbotRole.value,
                contactNames = contactNames,
                installedApps = installedApps,
                memoryContext = rankedMemories,
                workspaceContext = wsContext,
                replyPace = prefs.liveReplyPace,
                carMode = carMode,
                keepScreenOn = prefs.liveKeepScreenOn,
                thinkHarderOnce = useThinkHarder,
                diagnosticsStore = diagnosticsStore,
                onConsumeThinkHarderOnce = {
                    setLiveThinkHarderOnce(enabled = false, showNotice = false)
                },
                onExecuteAction = { action -> executeLiveToolAction(action) },
                onSessionEnded = { turns ->
                    onHandsFreeServiceChanged(false)
                    persistLiveCallTranscript(turns)
                },
                onSpeakAcknowledgement = { ack, lang ->
                    if (!QuietHoursHelper.isQuietTimeNow(preferences.value)) {
                        voiceEngine.speak(ack, lang)
                    }
                },
                onAutoStopped = { notice ->
                    onHandsFreeServiceChanged(false)
                    _statusBanner.value = notice
                }
            )
        }
    }

    private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

    fun toggleSmartMode() {
        val next = !_smartModeEnabled.value
        val used = diagnosticsStore.smartModeUsedToday()
        if (next && used >= MayaModelConfig.SMART_MODE_DAILY_LIMIT) {
            _smartModeEnabled.value = false
            _statusBanner.value = "Daily Smart mode limit reached ($used/${MayaModelConfig.SMART_MODE_DAILY_LIMIT}). Resets tomorrow."
            return
        }
        _smartModeEnabled.value = next
        _statusBanner.value = if (next) {
            if (used >= MayaModelConfig.SMART_MODE_WARN_AT) {
                "Smart mode ON (Gemini 3.8 Flash) · Warning: $used of ${MayaModelConfig.SMART_MODE_DAILY_LIMIT} used today."
            } else {
                "Smart mode ON for your next hard question ($used/${MayaModelConfig.SMART_MODE_DAILY_LIMIT} today)."
            }
        } else {
            "Smart mode OFF · Back to fast mode."
        }
    }

    fun setLiveThinkHarderOnce(enabled: Boolean, showNotice: Boolean = true) {
        viewModelScope.launch {
            preferencesRepository.setLiveThinkHarderOnce(enabled)
        }
        if (showNotice) {
            _statusBanner.value = if (enabled) {
                "Think harder (slower) enabled for your next Live voice call only."
            } else {
                "Think harder (slower) turned off."
            }
        }
    }

    fun runModelDiagnosticsTest() {
        if (_isTestingModels.value) return
        viewModelScope.launch {
            _isTestingModels.value = true
            try {
                if (!isOnlineProvider()) {
                    _modelTestResults.value = MayaModelConfig.DIAGNOSTIC_TEXT_TEST_MODELS.map { id ->
                        ModelHealthTestResult(
                            modelId = id,
                            label = MayaModelConfig.labelFor(id),
                            passed = false,
                            latencyMs = 0L,
                            errorCode = "NO_INTERNET",
                            errorMessage = "No internet connection"
                        )
                    }
                    return@launch
                }
                _modelTestResults.value = geminiRepository.testAllConfiguredModels(diagnosticsStore)
            } finally {
                _isTestingModels.value = false
            }
        }
    }

    fun clearDiagnosticsLogs() {
        diagnosticsStore.clearLogs()
    }

    fun stopLiveVoiceSession() {
        liveVoiceManager.stopSession()
        onHandsFreeServiceChanged(false)
    }

    fun toggleLiveMute() {
        liveVoiceManager.toggleMute()
    }

    fun setLiveCarMode(enabled: Boolean) {
        liveVoiceManager.setCarMode(enabled)
        onHandsFreeServiceChanged(enabled)
        if (enabled) {
            _statusBanner.value = "Car / Hands-free mode on — Maya stays ready even with the screen off."
        }
    }

    fun toggleLiveKeepScreenOn(enabled: Boolean) {
        liveVoiceManager.setKeepScreenOn(enabled)
        viewModelScope.launch {
            preferencesRepository.setLiveKeepScreenOn(enabled)
        }
    }

    fun setLiveReplyPace(pace: LiveReplyPace) {
        liveVoiceManager.setReplyPace(pace)
        viewModelScope.launch {
            preferencesRepository.setLiveReplyPace(pace)
        }
        _statusBanner.value = "Maya reply pace set to ${pace.label}"
    }

    fun setTalkNotificationEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setTalkNotificationEnabled(enabled)
        }
        onQuickTalkNotificationChanged(enabled)
        _statusBanner.value = if (enabled) {
            "\"Talk to Maya\" shortcut added to your notification shade."
        } else {
            "Notification shade shortcut hidden."
        }
    }

    fun setLiveCameraStreaming(enabled: Boolean) {
        liveVoiceManager.setCameraStreaming(enabled)
    }

    fun sendLiveVideoFrame(jpegBytes: ByteArray) {
        liveVoiceManager.sendVideoFrame(jpegBytes)
    }

    fun toggleLiveFromHeadsetButton() {
        val current = liveVoiceManager.state.value
        if (current.isLive || current.isConnecting || current.isReconnecting) {
            stopLiveVoiceSession()
        } else {
            startLiveVoiceSession(carMode = false)
        }
    }

    fun selectLiveVoice(voice: MayaLiveVoice) {
        liveVoiceManager.selectVoice(voice)
        _statusBanner.value = "Maya voice set to ${voice.label}"
    }

    fun clearLiveError() {
        liveVoiceManager.clearError()
    }

    private fun persistLiveCallTranscript(turns: List<LiveTranscriptTurn>) {
        if (turns.isEmpty()) return
        viewModelScope.launch {
            val vault = cryptoVaultFlow.value
            val offlineOnly = isPreviewMode || preferences.value.offlineModeForced || !isOnlineProvider()
            val activeModel = liveVoiceManager.state.value.activeModelName
                .ifBlank { GeminiLiveVoiceManager.MODEL_LIVE_PRIMARY }

            turns.forEach { turn ->
                val clean = turn.text.trim()
                if (clean.isBlank()) return@forEach
                if (turn.role == "user") {
                    val env = vault.encrypt(clean)
                    persistConversationTurn(
                        role = "user",
                        routingLayer = "gemini_cloud",
                        actionType = "NONE",
                        encryptedContent = env.ciphertextBase64,
                        iv = env.ivBase64,
                        offlineOnly = offlineOnly
                    )
                } else {
                    saveAssistantReply(
                        text = clean,
                        routingLayer = RoutingLayer.GEMINI_CLOUD,
                        action = AssistantAction.None,
                        offlineOnly = offlineOnly,
                        modelTag = activeModel
                    )
                }
            }
        }
    }

    private fun executeLiveToolAction(action: AssistantAction): ActionExecutionResult {
        val offlineOnly = isPreviewMode || preferences.value.offlineModeForced || !isOnlineProvider()
        val exec = runBlocking(Dispatchers.IO) {
            // Disambiguate & check Contacts permission for Call/SMS/WhatsApp inside Live voice too
            val contactPair = extractContactActionTarget(action)
            if (contactPair != null) {
                val (target, explicitPhone) = contactPair
                val nicknames = loadContactNicknameMap()
                when (val resolution = actionExecutor.resolveContactForAction(target, explicitPhone, nicknames)) {
                    ContactResolutionResult.NeedsPermission -> {
                        _pendingPermissionAction.value = action
                        return@runBlocking ActionExecutionResult(
                            success = false,
                            message = "I need Contacts permission to look up $target. Please tap Allow on your screen.",
                            needsContactsPermission = true
                        )
                    }
                    is ContactResolutionResult.Ambiguous -> {
                        _contactPickerPrompt.value = ContactPickerPrompt(action, resolution.query, resolution.matches)
                        val names = resolution.matches.joinToString(", ") { it.name }
                        return@runBlocking ActionExecutionResult(
                            success = false,
                            message = "Multiple contacts match ${resolution.query}: $names. Ask the user 'Which ${resolution.query}?' and call again with their full name."
                        )
                    }
                    is ContactResolutionResult.NotFound -> {
                        _contactNotFoundPrompt.value = ContactNotFoundPrompt(action, resolution.query)
                        return@runBlocking ActionExecutionResult(
                            success = false,
                            message = "I couldn't find ${resolution.query} in your contacts. Ask if they want to say the phone number or open the dialer."
                        )
                    }
                    is ContactResolutionResult.Resolved -> {
                        val updatedAction = applyResolvedContactToAction(action, resolution.contact)
                        return@runBlocking executeUnifiedAction(
                            action = updatedAction,
                            offlineOnly = offlineOnly,
                            isLiveCall = true
                        )
                    }
                }
            }
            executeUnifiedAction(action = action, offlineOnly = offlineOnly, isLiveCall = true)
        }
        handleExecutionPermissionFlags(action, exec)
        viewModelScope.launch {
            val activeModel = liveVoiceManager.state.value.activeModelName
                .ifBlank { GeminiLiveVoiceManager.MODEL_LIVE_PRIMARY }
            saveAssistantReply(
                text = exec.message.ifBlank { action.summary },
                routingLayer = RoutingLayer.GEMINI_CLOUD,
                action = action,
                offlineOnly = offlineOnly,
                modelTag = activeModel,
                savedMemoryText = exec.savedMemoryText,
                toolCard = exec.toolCard,
                youtubeCard = exec.youtubeCard
            )
        }
        return exec
    }

    fun startVoiceCommand() {
        if (liveVoiceManager.state.value.isLive || liveVoiceManager.state.value.isConnecting) {
            liveVoiceManager.stopSession()
        }
        val prefs = preferences.value
        val preferOffline = prefs.offlineModeForced || !isOnlineProvider()
        voiceEngine.startListening(
            language = prefs.assistantLanguage,
            preferOffline = preferOffline
        ) { transcript ->
            submitCommand(transcript)
        }
    }

    fun buildSystemVoiceRecognizerIntent(): Intent {
        return voiceEngine.buildRecognizerIntent(preferences.value.assistantLanguage)
    }

    fun consumeVoiceFallback() {
        voiceEngine.consumeFallbackFlag()
    }

    fun onNotificationPermissionResult(granted: Boolean) {
        _needsNotificationPermission.value = false
        if (!granted) {
            _statusBanner.value = "Notifications are turned off. Enable notifications in Settings so Maya can alert you when reminders go off."
        }
    }

    fun onExactAlarmPromptHandled() {
        _needsExactAlarmPermission.value = false
        exactAlarmPromptShownThisSession = true
    }

    fun onLocationPermissionResult(granted: Boolean) {
        val pending = _pendingLocationAction.value
        _pendingLocationAction.value = null
        if (granted && pending != null) {
            val prefs = preferences.value
            val offlineActive = prefs.offlineModeForced || !isOnlineProvider()
            viewModelScope.launch {
                val (exec, grounding) = executeUnifiedActionWithGrounding(
                    action = pending,
                    offlineOnly = offlineActive,
                    isLiveCall = false
                )
                handleExecutionPermissionFlags(pending, exec)
                saveAssistantReply(
                    text = exec.message,
                    routingLayer = RoutingLayer.LOCAL_INTENT,
                    action = pending,
                    offlineOnly = offlineActive,
                    grounding = grounding,
                    toolCard = exec.toolCard
                )
                speakIfAllowed(exec.message, prefs.assistantLanguage)
            }
        } else if (!granted) {
            _statusBanner.value = "Location permission wasn't granted. Allow it anytime to check where you are or share your location."
        }
    }

    fun onBluetoothPermissionResult(granted: Boolean) {
        _needsBluetoothPermission.value = false
        if (granted) {
            _statusBanner.value = "Nearby Devices enabled — Maya can now check Bluetooth status."
        }
    }

    fun onWriteSettingsPromptHandled(openSettings: Boolean) {
        _needsWriteSettingsPermission.value = false
        if (openSettings) {
            actionExecutor.deviceControl.openModifySystemSettingsScreen()
        }
    }

    fun onDndPolicyPromptHandled(openSettings: Boolean) {
        _needsDndPolicyPermission.value = false
        if (openSettings) {
            actionExecutor.deviceControl.openNotificationPolicyAccessScreen()
        }
    }

    private fun handleExecutionPermissionFlags(action: AssistantAction, exec: ActionExecutionResult) {
        if (exec.needsContactsPermission) {
            _pendingPermissionAction.value = action
        }
        if (exec.needsNotificationPermission) {
            _needsNotificationPermission.value = true
        }
        if (exec.needsExactAlarmPermission) {
            maybeTriggerExactAlarmPrompt(true)
        }
        if (exec.needsLocationPermission) {
            _pendingLocationAction.value = action
        }
        if (exec.needsBluetoothPermission) {
            _needsBluetoothPermission.value = true
        }
        if (exec.needsWriteSettingsPermission) {
            _needsWriteSettingsPermission.value = true
        }
        if (exec.needsDndPolicyPermission) {
            _needsDndPolicyPermission.value = true
        }
    }

    private fun maybeTriggerExactAlarmPrompt(needed: Boolean) {
        if (needed && !exactAlarmPromptShownThisSession) {
            exactAlarmPromptShownThisSession = true
            _needsExactAlarmPermission.value = true
        }
    }

    fun confirmPendingRiskyAction() {
        val pending = _pendingConfirmationAction.value ?: return
        _pendingConfirmationAction.value = null
        val prefs = preferences.value
        val offlineActive = prefs.offlineModeForced || !isOnlineProvider()
        viewModelScope.launch {
            val (exec, grounding) = executeUnifiedActionWithGrounding(
                action = pending,
                offlineOnly = offlineActive,
                isLiveCall = false
            )
            handleExecutionPermissionFlags(pending, exec)
            saveAssistantReply(
                text = exec.message.ifBlank { "${pending.summary} done." },
                routingLayer = RoutingLayer.LOCAL_INTENT,
                action = pending,
                offlineOnly = offlineActive,
                grounding = grounding,
                savedMemoryText = exec.savedMemoryText,
                toolCard = exec.toolCard
            )
            speakIfAllowed(exec.message, prefs.assistantLanguage)
        }
    }

    fun cancelPendingRiskyAction() {
        if (_pendingConfirmationAction.value == null) return
        _pendingConfirmationAction.value = null
        val prefs = preferences.value
        val offlineActive = prefs.offlineModeForced || !isOnlineProvider()
        val msg = if (prefs.assistantLanguage == AssistantLanguage.HINDI) {
            "ठीक है, रद्द कर दिया।"
        } else {
            "Okay, cancelled."
        }
        viewModelScope.launch {
            saveAssistantReply(
                text = msg,
                routingLayer = RoutingLayer.LOCAL_INTENT,
                action = AssistantAction.None,
                offlineOnly = offlineActive
            )
            speakIfAllowed(msg, prefs.assistantLanguage)
        }
    }

    fun onContactsPermissionResult(granted: Boolean) {
        val pending = _pendingPermissionAction.value
        _pendingPermissionAction.value = null
        if (granted) {
            refreshDeviceContacts()
            if (pending != null) {
                val prefs = preferences.value
                val offlineActive = prefs.offlineModeForced || !isOnlineProvider()
                viewModelScope.launch {
                    prepareRiskyActionForUser(
                        action = pending,
                        sourceText = pending.summary,
                        offlineActive = offlineActive,
                        routingLayer = RoutingLayer.LOCAL_INTENT
                    )
                }
            } else {
                _statusBanner.value = "Contacts connected — Maya can now call or message anyone in your phonebook."
            }
        } else {
            _statusBanner.value = "Contacts permission was not granted. Allow Contacts access to call or message saved contacts by name."
        }
    }

    fun onContactDisambiguationPicked(contact: DeviceContact) {
        val prompt = _contactPickerPrompt.value ?: return
        _contactPickerPrompt.value = null
        val prefs = preferences.value
        val offlineActive = prefs.offlineModeForced || !isOnlineProvider()
        val replyHindi = prefs.assistantLanguage == AssistantLanguage.HINDI
        val updatedAction = applyResolvedContactToAction(prompt.action, contact)
        val normalizedNick = prompt.query.trim().lowercase()
        viewModelScope.launch {
            if (normalizedNick.isNotBlank() && !normalizedNick.equals(contact.name, ignoreCase = true)) {
                val memoryFact = "$normalizedNick -> ${contact.name} | ${contact.phoneNumber}"
                persistNewMemoryNow(
                    fact = memoryFact,
                    category = CATEGORY_CONTACT_NICKNAME,
                    importance = 4,
                    offlineOnly = offlineActive
                )
            }
            _pendingConfirmationAction.value = updatedAction
            val confirmPrompt = updatedAction.confirmationPrompt(replyHindi)
            saveAssistantReply(
                text = confirmPrompt,
                routingLayer = RoutingLayer.LOCAL_INTENT,
                action = AssistantAction.None,
                offlineOnly = offlineActive,
                savedMemoryText = "Remembered \"${prompt.query}\" as ${contact.name}"
            )
            speakIfAllowed(confirmPrompt, prefs.assistantLanguage)
        }
    }

    fun dismissContactPicker() {
        _contactPickerPrompt.value = null
    }

    fun onContactNotFoundNumberEntered(phoneNumber: String) {
        val prompt = _contactNotFoundPrompt.value ?: return
        val cleaned = phoneNumber.trim()
        if (cleaned.isBlank()) return
        _contactNotFoundPrompt.value = null
        val prefs = preferences.value
        val offlineActive = prefs.offlineModeForced || !isOnlineProvider()
        val replyHindi = prefs.assistantLanguage == AssistantLanguage.HINDI
        val contact = DeviceContact(name = cleaned, phoneNumber = cleaned)
        val updatedAction = applyResolvedContactToAction(prompt.action, contact)
        _pendingConfirmationAction.value = updatedAction
        val confirmPrompt = updatedAction.confirmationPrompt(replyHindi)
        viewModelScope.launch {
            saveAssistantReply(
                text = confirmPrompt,
                routingLayer = RoutingLayer.LOCAL_INTENT,
                action = AssistantAction.None,
                offlineOnly = offlineActive
            )
            speakIfAllowed(confirmPrompt, prefs.assistantLanguage)
        }
    }

    fun onContactNotFoundOpenApp() {
        val prompt = _contactNotFoundPrompt.value ?: return
        _contactNotFoundPrompt.value = null
        val result = when (prompt.action) {
            is AssistantAction.SendSms -> actionExecutor.openSmsApp(prompt.action.message)
            is AssistantAction.WhatsAppMessage -> actionExecutor.openWhatsAppApp()
            else -> actionExecutor.openDialer()
        }
        _statusBanner.value = result.message
    }

    fun dismissContactNotFound() {
        _contactNotFoundPrompt.value = null
    }

    fun dismissPendingPermissionAction() {
        _pendingPermissionAction.value = null
    }

    private fun extractContactActionTarget(action: AssistantAction): Pair<String, String?>? = when (action) {
        is AssistantAction.CallContact -> action.target to action.resolvedPhone
        is AssistantAction.SendSms -> action.target to action.resolvedPhone
        is AssistantAction.WhatsAppMessage -> action.target to action.resolvedPhone
        else -> null
    }

    private fun applyResolvedContactToAction(
        action: AssistantAction,
        contact: DeviceContact
    ): AssistantAction = when (action) {
        is AssistantAction.CallContact -> action.copy(target = contact.name, resolvedPhone = contact.phoneNumber)
        is AssistantAction.SendSms -> action.copy(target = contact.name, resolvedPhone = contact.phoneNumber)
        is AssistantAction.WhatsAppMessage -> action.copy(target = contact.name, resolvedPhone = contact.phoneNumber)
        else -> action
    }

    private suspend fun loadContactNicknameMap(): Map<String, DeviceContact> {
        val all = loadAllDecryptedMemories()
        val map = mutableMapOf<String, DeviceContact>()
        all.filter { it.category == CATEGORY_CONTACT_NICKNAME }.forEach { mem ->
            val parts = mem.text.split("->")
            if (parts.size == 2) {
                val key = parts[0].trim().lowercase()
                val right = parts[1].trim()
                val nameAndPhone = right.split("|")
                val name = nameAndPhone.getOrNull(0)?.trim().orEmpty()
                val phone = nameAndPhone.getOrNull(1)?.trim().orEmpty()
                if (key.isNotBlank() && name.isNotBlank() && phone.isNotBlank()) {
                    map[key] = DeviceContact(name, phone)
                }
            }
        }
        return map
    }

    /**
     * Checks Contacts permission and resolves ambiguities BEFORE asking the user
     * for final confirmation ("Call X now?" or reading back SMS/WhatsApp draft).
     */
    private suspend fun prepareRiskyActionForUser(
        action: AssistantAction,
        sourceText: String,
        offlineActive: Boolean,
        routingLayer: RoutingLayer,
        modelTag: String = "",
        savedMemoryText: String? = null
    ) {
        val prefs = preferences.value
        val replyHindi = LocalIntentRouter.shouldReplyInHindi(sourceText, prefs.assistantLanguage)
        val contactPair = extractContactActionTarget(action)

        if (contactPair != null) {
            val (target, explicitPhone) = contactPair
            val nicknames = loadContactNicknameMap()
            when (val resolution = actionExecutor.resolveContactForAction(target, explicitPhone, nicknames)) {
                ContactResolutionResult.NeedsPermission -> {
                    _pendingPermissionAction.value = action
                    val msg = if (replyHindi) {
                        "\"$target\" को ढूँढने के लिए पहले कॉन्टैक्ट्स की अनुमति दें।"
                    } else {
                        "Allow Contacts permission first so Maya can find \"$target\"."
                    }
                    saveAssistantReply(
                        text = msg,
                        routingLayer = routingLayer,
                        action = AssistantAction.None,
                        offlineOnly = offlineActive,
                        modelTag = modelTag,
                        savedMemoryText = savedMemoryText
                    )
                    speakIfAllowed(msg, prefs.assistantLanguage)
                    return
                }
                is ContactResolutionResult.Ambiguous -> {
                    _contactPickerPrompt.value = ContactPickerPrompt(action, resolution.query, resolution.matches)
                    val msg = if (replyHindi) {
                        "कौन से ${resolution.query}? नीचे चुनें:"
                    } else {
                        "Which ${resolution.query}? Pick one below:"
                    }
                    saveAssistantReply(
                        text = msg,
                        routingLayer = routingLayer,
                        action = AssistantAction.None,
                        offlineOnly = offlineActive,
                        modelTag = modelTag,
                        savedMemoryText = savedMemoryText
                    )
                    speakIfAllowed(msg, prefs.assistantLanguage)
                    return
                }
                is ContactResolutionResult.NotFound -> {
                    _contactNotFoundPrompt.value = ContactNotFoundPrompt(action, resolution.query)
                    val msg = if (replyHindi) {
                        "कॉन्टैक्ट्स में \"${resolution.query}\" नहीं मिला। आप नंबर डाल सकते हैं या डायलर खोल सकते हैं।"
                    } else {
                        "I couldn't find \"${resolution.query}\" in your contacts. You can enter a phone number or open the app."
                    }
                    saveAssistantReply(
                        text = msg,
                        routingLayer = routingLayer,
                        action = AssistantAction.None,
                        offlineOnly = offlineActive,
                        modelTag = modelTag,
                        savedMemoryText = savedMemoryText
                    )
                    speakIfAllowed(msg, prefs.assistantLanguage)
                    return
                }
                is ContactResolutionResult.Resolved -> {
                    val resolvedAction = applyResolvedContactToAction(action, resolution.contact)
                    _pendingConfirmationAction.value = resolvedAction
                    val confirmPrompt = resolvedAction.confirmationPrompt(replyHindi)
                    saveAssistantReply(
                        text = confirmPrompt,
                        routingLayer = routingLayer,
                        action = AssistantAction.None,
                        offlineOnly = offlineActive,
                        modelTag = modelTag,
                        savedMemoryText = savedMemoryText
                    )
                    speakIfAllowed(confirmPrompt, prefs.assistantLanguage)
                    return
                }
            }
        }

        // Non-contact risky action (e.g., ComposeGmail, ShareLocation)
        _pendingConfirmationAction.value = action
        val confirmPrompt = action.confirmationPrompt(replyHindi)
        saveAssistantReply(
            text = confirmPrompt,
            routingLayer = routingLayer,
            action = AssistantAction.None,
            offlineOnly = offlineActive,
            modelTag = modelTag,
            savedMemoryText = savedMemoryText
        )
        speakIfAllowed(confirmPrompt, prefs.assistantLanguage)
    }

    fun stopVoiceCommand() {
        voiceEngine.stopListening()
    }

    fun clearVoiceError() {
        voiceEngine.clearError()
    }

    fun clearStatusBanner() {
        _statusBanner.value = null
    }

    fun updateVaultSearch(query: String) {
        _vaultSearchQuery.value = query
    }

    fun submitCommand(rawInput: String, attachedPhoto: Bitmap? = null) {
        val text = rawInput.trim()
        if (text.isBlank() && attachedPhoto == null) return

        val prefs = preferences.value
        val offlineActive = prefs.offlineModeForced || !isOnlineProvider()
        val vault = cryptoVaultFlow.value

        activeCommandJob?.cancel()
        voiceEngine.stopSpeaking()
        activeCommandJob = viewModelScope.launch {
            val userEnvelope = vault.encrypt(if (text.isBlank()) "[Photo attached for analysis]" else text)
            persistConversationTurn(
                role = "user",
                routingLayer = if (offlineActive) "offline_cache" else "local_intent",
                actionType = "NONE",
                encryptedContent = userEnvelope.ciphertextBase64,
                iv = userEnvelope.ivBase64,
                offlineOnly = offlineActive
            )

            // 0. Check pending risky-action confirmation ("Call Rahul now?" -> "yes" / "no")
            val pendingConfirm = _pendingConfirmationAction.value
            if (pendingConfirm != null && attachedPhoto == null) {
                val normalized = text.lowercase().trim(' ', '.', '!', '?', ',')
                val isYes = normalized in setOf(
                    "yes", "yeah", "yep", "yup", "ok", "okay", "sure", "confirm", "do it", "go ahead",
                    "call", "call now", "send", "send it", "haan", "ha", "han", "ji", "karo", "kar do",
                    "लगाओ", "हाँ", "हां", "ठीक है", "भेजो", "जी"
                )
                val isNo = normalized in setOf(
                    "no", "nope", "cancel", "stop", "don't", "dont", "never mind", "nevermind",
                    "nahi", "na", "mat", "mat karo", "rehne do", "नहीं", "रद्द", "मत करो"
                )
                _pendingConfirmationAction.value = null
                if (isYes) {
                    val (exec, grounding) = executeUnifiedActionWithGrounding(
                        action = pendingConfirm,
                        offlineOnly = offlineActive,
                        isLiveCall = false
                    )
                    handleExecutionPermissionFlags(pendingConfirm, exec)
                    saveAssistantReply(
                        text = exec.message.ifBlank { "${pendingConfirm.summary} done." },
                        routingLayer = RoutingLayer.LOCAL_INTENT,
                        action = pendingConfirm,
                        offlineOnly = offlineActive,
                        grounding = grounding,
                        savedMemoryText = exec.savedMemoryText,
                        toolCard = exec.toolCard
                    )
                    _processingState.value = AssistantProcessingState.Idle
                    speakIfAllowed(exec.message, prefs.assistantLanguage)
                    return@launch
                } else if (isNo) {
                    val cancelMsg = if (LocalIntentRouter.shouldReplyInHindi(text, prefs.assistantLanguage)) {
                        "ठीक है, मैंने इसे रद्द कर दिया।"
                    } else {
                        "Okay, cancelled."
                    }
                    saveAssistantReply(
                        text = cancelMsg,
                        routingLayer = RoutingLayer.LOCAL_INTENT,
                        action = AssistantAction.None,
                        offlineOnly = offlineActive
                    )
                    _processingState.value = AssistantProcessingState.Idle
                    speakIfAllowed(cancelMsg, prefs.assistantLanguage)
                    return@launch
                }
            }

            // 0B. Check if Maya just asked "What would you like me to write in your note?"
            if (awaitingNoteContent && attachedPhoto == null) {
                awaitingNoteContent = false
                val normalized = text.lowercase().trim(' ', '.', '!', '?', ',')
                if (normalized in setOf("cancel", "no", "never mind", "nevermind", "नहीं", "रद्द")) {
                    val cancelMsg = if (LocalIntentRouter.shouldReplyInHindi(text, prefs.assistantLanguage)) {
                        "ठीक है, नोट रद्द कर दिया।"
                    } else {
                        "Okay, cancelled."
                    }
                    saveAssistantReply(
                        text = cancelMsg,
                        routingLayer = RoutingLayer.LOCAL_INTENT,
                        action = AssistantAction.None,
                        offlineOnly = offlineActive
                    )
                    _processingState.value = AssistantProcessingState.Idle
                    return@launch
                }
                val title = text.split(Regex("[.\n]")).firstOrNull()?.take(48)?.ifBlank { "Quick Note" } ?: "Quick Note"
                val noteAction = AssistantAction.SaveKeepNote(title = title, body = text)
                val (exec, _) = executeUnifiedActionWithGrounding(
                    action = noteAction,
                    offlineOnly = offlineActive,
                    isLiveCall = false,
                    preferHindiOverride = LocalIntentRouter.shouldReplyInHindi(text, prefs.assistantLanguage)
                )
                val reply = if (LocalIntentRouter.shouldReplyInHindi(text, prefs.assistantLanguage)) {
                    "आपका नोट \"$title\" सेव कर दिया गया है।"
                } else {
                    "Saved your note: \"$title\"."
                }
                saveAssistantReply(
                    text = reply,
                    routingLayer = RoutingLayer.LOCAL_INTENT,
                    action = noteAction,
                    offlineOnly = offlineActive
                )
                _processingState.value = AssistantProcessingState.Idle
                speakIfAllowed(reply, prefs.assistantLanguage)
                return@launch
            }

            // 1. Multimodal Photo Analysis via Gemini 3.8 Flash
            if (attachedPhoto != null) {
                if (offlineActive) {
                    saveAssistantReply(
                        text = "Offline mode is active. Photo saved to your draft; reconnect to analyze with Maya Vision.",
                        routingLayer = RoutingLayer.OFFLINE_CACHE,
                        action = AssistantAction.None,
                        offlineOnly = true
                    )
                    return@launch
                }
                analyzePhotoWithGemini(text, attachedPhoto)
                return@launch
            }

            // 1.5 Instant Built-In Maya Flows (Suggestion Chips & "What's on my day?")
            val instantHandled = tryHandleBuiltInMayaFlow(
                text = text,
                language = prefs.assistantLanguage,
                offlineActive = offlineActive,
                ttsEnabled = prefs.ttsEnabled
            )
            if (instantHandled) {
                _processingState.value = AssistantProcessingState.Idle
                return@launch
            }

            // 2. LOCAL FIRST, MODEL LAST — Always check on-device router first (0ms, zero AI call!)
            val activeMode = _chatMode.value
            val localStartMs = System.currentTimeMillis()
            val localMatch = localIntentRouter.route(text, prefs.assistantLanguage)
            if (localMatch != null) {
                if (localMatch.action == AssistantAction.None) {
                    // Instant local reply (greetings, "what can you do", thanks) — zero DB/model wait
                    val elapsedMs = System.currentTimeMillis() - localStartMs
                    diagnosticsStore.recordRequest(
                        path = "Local",
                        modelId = MayaDiagnosticsStore.LOCAL_ROUTER_ID,
                        latencyMs = elapsedMs,
                        success = true,
                        promptPreview = text,
                        countTowardsQuota = false
                    )
                    saveAssistantReply(
                        text = localMatch.reply,
                        routingLayer = RoutingLayer.LOCAL_INTENT,
                        action = AssistantAction.None,
                        offlineOnly = offlineActive
                    )
                    _processingState.value = AssistantProcessingState.Idle
                    speakIfAllowed(localMatch.reply, prefs.assistantLanguage)
                    return@launch
                }

                if (localMatch.action.isRiskyAction) {
                    prepareRiskyActionForUser(
                        action = localMatch.action,
                        sourceText = text,
                        offlineActive = offlineActive,
                        routingLayer = RoutingLayer.LOCAL_INTENT
                    )
                    _processingState.value = AssistantProcessingState.Idle
                    return@launch
                }

                val replyHindi = LocalIntentRouter.shouldReplyInHindi(text, prefs.assistantLanguage)
                val (exec, grounding) = executeUnifiedActionWithGrounding(
                    action = localMatch.action,
                    offlineOnly = offlineActive,
                    isLiveCall = false,
                    preferHindiOverride = replyHindi
                )
                handleExecutionPermissionFlags(localMatch.action, exec)

                val fullReply = buildConciseActionReply(
                    action = localMatch.action,
                    routerReply = localMatch.reply,
                    exec = exec
                )
                val usesCloudForLocal = localMatch.action is AssistantAction.WebSearchSummary ||
                    localMatch.action is AssistantAction.BriefMe
                if (!usesCloudForLocal) {
                    diagnosticsStore.recordRequest(
                        path = "Local",
                        modelId = MayaDiagnosticsStore.LOCAL_ROUTER_ID,
                        latencyMs = System.currentTimeMillis() - localStartMs,
                        success = exec.success,
                        errorCode = if (exec.success) null else "ACTION_FAILED",
                        errorMessage = if (exec.success) null else exec.message.take(120),
                        promptPreview = text,
                        countTowardsQuota = false
                    )
                }
                saveAssistantReply(
                    text = fullReply,
                    routingLayer = if (usesCloudForLocal) {
                        if (offlineActive) RoutingLayer.OFFLINE_CACHE else RoutingLayer.GEMINI_CLOUD
                    } else {
                        RoutingLayer.LOCAL_INTENT
                    },
                    action = localMatch.action,
                    offlineOnly = offlineActive,
                    grounding = grounding,
                    savedMemoryText = exec.savedMemoryText,
                    toolCard = exec.toolCard,
                    youtubeCard = exec.youtubeCard
                )
                _processingState.value = AssistantProcessingState.Idle
                val spokenText = if (!exec.success && exec.message.isNotBlank()) {
                    exec.message
                } else {
                    fullReply
                }
                speakIfAllowed(spokenText, prefs.assistantLanguage)
                return@launch
            }

            // 2.5 Smart Auto-Routing in General mode (Image Studio handoff)
            val autoRoute = if (activeMode == GeminiChatMode.GENERAL) {
                SmartAutoRouter.classify(text)
            } else {
                SmartAutoRoute.StandardChat
            }

            if (autoRoute is SmartAutoRoute.OpenImageStudio) {
                _pendingStudioPrompt.value = autoRoute.prompt
                val replyHindi = LocalIntentRouter.shouldReplyInHindi(text, prefs.assistantLanguage)
                val studioReply = if (offlineActive) {
                    if (replyHindi) {
                        "इमेज स्टूडियो में आपका प्रॉम्प्ट तैयार है: \"${autoRoute.prompt}\"। ऑनलाइन होने पर जेनरेट करें।"
                    } else {
                        "Opened Image Studio with your prompt: \"${autoRoute.prompt}\". Reconnect to generate."
                    }
                } else {
                    if (replyHindi) {
                        "इमेज स्टूडियो खोल रही हूँ और आपकी तस्वीर बना रही हूँ: \"${autoRoute.prompt}\""
                    } else {
                        "Opening Image Studio and creating your image: \"${autoRoute.prompt}\""
                    }
                }
                saveAssistantReply(
                    text = studioReply,
                    routingLayer = if (offlineActive) RoutingLayer.OFFLINE_CACHE else RoutingLayer.GEMINI_CLOUD,
                    action = AssistantAction.None,
                    offlineOnly = offlineActive,
                    modelTag = MayaModelConfig.IMAGE_MODEL
                )
                speakIfAllowed(studioReply, prefs.assistantLanguage)
                _pendingNavEvent.value = AssistantNavEvent.OpenImageStudio(autoRoute.prompt)
                if (!offlineActive) {
                    generateOrEditStudioImage(autoRoute.prompt, null, StudioAspectRatio.SQUARE)
                }
                _processingState.value = AssistantProcessingState.Idle
                return@launch
            }

            // 3. Offline Mode Fallback when disconnected or forced offline
            if (offlineActive) {
                val allMemories = loadAllDecryptedMemories()
                val allNotes = loadAllDecryptedNotes()
                val matchingVault = allNotes.filter {
                    it.titlePreview.contains(text, ignoreCase = true) ||
                        it.body.contains(text, ignoreCase = true)
                }
                val matchingMemories = SensitiveDataFilter.findMatchingMemories(text, allMemories)
                val replyHindi = LocalIntentRouter.shouldReplyInHindi(text, prefs.assistantLanguage)
                val offlineReply = buildString {
                    if (replyHindi) {
                        appendLine("अभी आप ऑफ़लाइन हैं — माया डिवाइस पर काम कर रही है।")
                        if (matchingVault.isNotEmpty() || matchingMemories.isNotEmpty()) {
                            appendLine("आपके सेव किए गए डेटा में ${matchingVault.size} नोट और ${matchingMemories.size} मेमोरी मिलीं:")
                            matchingVault.take(3).forEach { appendLine("• ${it.titlePreview}") }
                            matchingMemories.take(3).forEach { appendLine("• ${it.text}") }
                        } else {
                            append("ऑफ़लाइन रहते हुए भी आप समय पूछ सकते हैं, रिमाइंडर सेट कर सकते हैं, मेमोरी सेव कर सकते हैं, कॉल कर सकते हैं या टॉर्च/कैलकुलेटर चला सकते हैं।")
                        }
                    } else {
                        appendLine("No internet right now — Maya is working on your device.")
                        if (matchingVault.isNotEmpty() || matchingMemories.isNotEmpty()) {
                            appendLine("Found ${matchingVault.size} saved item(s) and ${matchingMemories.size} memory match(es):")
                            matchingVault.take(3).forEach { appendLine("• ${it.titlePreview}") }
                            matchingMemories.take(3).forEach { appendLine("• ${it.text}") }
                        } else {
                            append("Even offline, you can ask the time, date, battery, control volume or flashlight, open apps or settings, set alarms/timers, or manage reminders.")
                        }
                    }
                }
                saveAssistantReply(
                    text = offlineReply,
                    routingLayer = RoutingLayer.OFFLINE_CACHE,
                    action = AssistantAction.None,
                    offlineOnly = true
                )
                _processingState.value = AssistantProcessingState.Idle
                speakIfAllowed(offlineReply, prefs.assistantLanguage)
                return@launch
            }

            // 4. Smart Mode & Usage Guard Selection
            val requestedSmartMode = _smartModeEnabled.value ||
                LocalIntentRouter.detectSmartModePhrase(text) ||
                activeMode == GeminiChatMode.DEEP_REASONING
            if (_smartModeEnabled.value) {
                _smartModeEnabled.value = false
            }
            val cleanedPrompt = if (LocalIntentRouter.detectSmartModePhrase(text)) {
                LocalIntentRouter.stripSmartModePrefix(text)
            } else {
                text
            }

            val chainSelection = diagnosticsStore.selectOrderedTextModels(smartMode = requestedSmartMode)
            val effectiveSmartMode = requestedSmartMode && !chainSelection.smartModeBlockedByLimit

            if (chainSelection.smartModeBlockedByLimit) {
                _statusBanner.value = "Daily Smart mode limit reached (${MayaModelConfig.SMART_MODE_DAILY_LIMIT}/${MayaModelConfig.SMART_MODE_DAILY_LIMIT}). Switched to fast backup model."
            } else if (effectiveSmartMode) {
                val nextCount = diagnosticsStore.smartModeUsedToday() + 1
                if (nextCount >= MayaModelConfig.SMART_MODE_WARN_AT) {
                    val left = (MayaModelConfig.SMART_MODE_DAILY_LIMIT - nextCount).coerceAtLeast(0)
                    _statusBanner.value = "Smart mode warning: $nextCount of ${MayaModelConfig.SMART_MODE_DAILY_LIMIT} used today ($left left)."
                }
            } else if (chainSelection.switchedDueToLowQuota) {
                _statusBanner.value = "Main model is below 10% daily quota — switched to ${MayaModelConfig.labelFor(chainSelection.models.first())}."
            }

            // Show typing dots immediately while memory & workspace load IN PARALLEL
            val primaryModelId = chainSelection.models.firstOrNull() ?: MayaModelConfig.TEXT_PRIMARY_MODEL
            _processingState.value = AssistantProcessingState.ThinkingGemini(MayaModelConfig.labelFor(primaryModelId))

            val activeRole = _chatbotRole.value
            val recentHistory = messages.value
                .takeLast(MayaModelConfig.MAX_HISTORY_MESSAGES_IN_PROMPT)
                .map { it.role to it.text }

            val effectiveMode = when (autoRoute) {
                is SmartAutoRoute.MapsGrounding -> {
                    _statusBanner.value = "Finding places on Maps…"
                    GeminiChatMode.MAPS_GROUNDED
                }
                is SmartAutoRoute.SearchGrounding -> {
                    _statusBanner.value = "Searching the web…"
                    GeminiChatMode.SEARCH_GROUNDED
                }
                else -> activeMode
            }

            val shouldUseStructuredPlanner = effectiveMode == GeminiChatMode.GENERAL &&
                !effectiveSmartMode &&
                LocalIntentRouter.looksLikeDeviceActionIntent(cleanedPrompt)

            try {
                if (shouldUseStructuredPlanner) {
                    // Load memories, workspace summary, contacts, and installed apps IN PARALLEL
                    val (allMemories, wsContext, contactNames, installedApps) = coroutineScope {
                        val memDef = async(Dispatchers.IO) { loadAllDecryptedMemories() }
                        val wsDef = async(Dispatchers.IO) { buildWorkspaceSummaryText() }
                        val contactsDef = async(Dispatchers.IO) { actionExecutor.getContactNamesForAiContext() }
                        val appsDef = async(Dispatchers.IO) { actionExecutor.getInstalledAppLabels() }
                        Quad(memDef.await(), wsDef.await(), contactsDef.await(), appsDef.await())
                    }
                    val memContext = SensitiveDataFilter.rankRelevantMemories(
                        query = cleanedPrompt,
                        memories = allMemories,
                        limit = MayaModelConfig.MAX_MEMORIES_IN_PROMPT
                    ).map { "[${it.category}] ${it.text}" }

                    val result = geminiRepository.planAndRespond(
                        userPrompt = cleanedPrompt,
                        role = activeRole,
                        memoryContext = memContext,
                        workspaceContext = wsContext,
                        recentHistory = recentHistory,
                        contactNames = contactNames,
                        installedApps = installedApps,
                        language = prefs.assistantLanguage,
                        orderedModels = chainSelection.models,
                        smartMode = false,
                        diagnosticsStore = diagnosticsStore
                    )
                    if (!result.switchedNotice.isNullOrBlank()) {
                        _statusBanner.value = result.switchedNotice
                    }

                    // Handle image generation request from model
                    val imagePrompt = result.generateImagePrompt
                        ?: (result.action as? AssistantAction.GenerateImage)?.prompt
                    if (!imagePrompt.isNullOrBlank()) {
                        _pendingStudioPrompt.value = imagePrompt
                        saveAssistantReply(
                            text = result.reply,
                            routingLayer = RoutingLayer.GEMINI_CLOUD,
                            action = AssistantAction.GenerateImage(imagePrompt),
                            offlineOnly = false,
                            modelTag = MayaModelConfig.IMAGE_MODEL
                        )
                        _processingState.value = AssistantProcessingState.Idle
                        speakIfAllowed(result.reply, prefs.assistantLanguage)
                        _pendingNavEvent.value = AssistantNavEvent.OpenImageStudio(imagePrompt)
                        generateOrEditStudioImage(imagePrompt, null, StudioAspectRatio.SQUARE)
                        return@launch
                    }

                    // Auto-save lasting personal fact (strictly filtered against passwords/OTPs/cards)
                    var savedMemoryCardText: String? = null
                    val autoFact = result.memoryFactToSave?.trim()
                    if (!autoFact.isNullOrBlank()) {
                        val sensitivity = SensitiveDataFilter.inspect(autoFact)
                        if (!sensitivity.isSensitive) {
                            persistNewMemoryNow(
                                fact = autoFact,
                                category = result.memoryCategory,
                                importance = 4,
                                offlineOnly = false
                            )
                            savedMemoryCardText = autoFact
                        }
                    }

                    // Gate risky actions behind permission-first resolution + brief confirmation
                    if (result.action.isRiskyAction) {
                        prepareRiskyActionForUser(
                            action = result.action,
                            sourceText = text,
                            offlineActive = false,
                            routingLayer = RoutingLayer.GEMINI_CLOUD,
                            modelTag = result.modelUsed,
                            savedMemoryText = savedMemoryCardText
                        )
                        _processingState.value = AssistantProcessingState.Idle
                        return@launch
                    }

                    val outcome = if (result.action != AssistantAction.None) {
                        executeUnifiedActionWithGrounding(
                            action = result.action,
                            offlineOnly = false,
                            isLiveCall = false
                        )
                    } else null
                    val exec = outcome?.first
                    val grounding = outcome?.second

                    if (exec != null) {
                        handleExecutionPermissionFlags(result.action, exec)
                    }
                    if (savedMemoryCardText == null && !exec?.savedMemoryText.isNullOrBlank()) {
                        savedMemoryCardText = exec?.savedMemoryText
                    }

                    val finalReply = if (exec != null) {
                        buildConciseActionReply(
                            action = result.action,
                            routerReply = result.reply,
                            exec = exec
                        )
                    } else {
                        result.reply
                    }

                    saveAssistantReply(
                        text = finalReply,
                        routingLayer = RoutingLayer.GEMINI_CLOUD,
                        action = result.action,
                        offlineOnly = false,
                        modelTag = result.modelUsed,
                        grounding = grounding,
                        savedMemoryText = savedMemoryCardText,
                        toolCard = exec?.toolCard,
                        youtubeCard = exec?.youtubeCard
                    )
                    _processingState.value = AssistantProcessingState.Idle
                    val spokenText = if (exec != null && !exec.success && exec.message.isNotBlank()) {
                        exec.message
                    } else {
                        finalReply
                    }
                    speakIfAllowed(spokenText, prefs.assistantLanguage)
                } else {
                    // FAST STREAMING PATH (Text Chat, Smart Mode, Search/Maps Grounded)
                    // Load top 5 memories and workspace summary IN PARALLEL on Dispatchers.IO
                    val (allMemories, wsContext) = coroutineScope {
                        val memDef = async(Dispatchers.IO) { loadAllDecryptedMemories() }
                        val wsDef = async(Dispatchers.IO) { buildWorkspaceSummaryText() }
                        memDef.await() to wsDef.await()
                    }
                    val memContext = SensitiveDataFilter.rankRelevantMemories(
                        query = cleanedPrompt,
                        memories = allMemories,
                        limit = MayaModelConfig.MAX_MEMORIES_IN_PROMPT
                    ).map { "[${it.category}] ${it.text}" }

                    var finalReply = ""
                    var grounding: GroundingAttachment? = null
                    var usedModelId = primaryModelId
                    val mapState = _mapsExplorerState.value

                    val streamFlow = if (effectiveMode == GeminiChatMode.SEARCH_GROUNDED ||
                        effectiveMode == GeminiChatMode.MAPS_GROUNDED
                    ) {
                        geminiRepository.streamMultiTurnChat(
                            userPrompt = cleanedPrompt,
                            historyPairs = recentHistory,
                            mode = effectiveMode,
                            role = activeRole,
                            memoryContext = memContext,
                            workspaceContext = wsContext,
                            language = prefs.assistantLanguage,
                            locationLat = mapState.centerLat,
                            locationLng = mapState.centerLng,
                            diagnosticsStore = diagnosticsStore
                        )
                    } else {
                        geminiRepository.streamTextChatWithFallback(
                            userPrompt = cleanedPrompt,
                            historyPairs = recentHistory,
                            role = activeRole,
                            memoryContext = memContext,
                            workspaceContext = wsContext,
                            language = prefs.assistantLanguage,
                            orderedModels = chainSelection.models,
                            smartMode = effectiveSmartMode,
                            diagnosticsStore = diagnosticsStore
                        )
                    }

                    streamFlow.collect { event ->
                        when (event) {
                            is ChatStreamEvent.SwitchingModel -> {
                                // Keep typing dots alive smoothly while silently trying backup model
                                _processingState.value = AssistantProcessingState.ThinkingGemini(
                                    MayaModelConfig.labelFor(event.toModel)
                                )
                                if (!event.notice.isNullOrBlank()) {
                                    _statusBanner.value = event.notice
                                }
                            }
                            is ChatStreamEvent.Partial -> {
                                usedModelId = event.modelUsed
                                _processingState.value = AssistantProcessingState.StreamingChat(
                                    partialText = event.accumulatedText,
                                    modelLabel = MayaModelConfig.labelFor(event.modelUsed)
                                )
                            }
                            is ChatStreamEvent.Complete -> {
                                finalReply = event.finalText
                                grounding = event.grounding
                                usedModelId = event.modelUsed
                                if (!event.switchedNotice.isNullOrBlank()) {
                                    _statusBanner.value = event.switchedNotice
                                }
                            }
                        }
                    }

                    saveAssistantReply(
                        text = finalReply,
                        routingLayer = RoutingLayer.GEMINI_CLOUD,
                        action = AssistantAction.None,
                        offlineOnly = false,
                        modelTag = usedModelId,
                        grounding = grounding
                    )
                    if (grounding?.mapsPlaces?.isNotEmpty() == true) {
                        _mapsExplorerState.value = _mapsExplorerState.value.copy(
                            answerText = finalReply,
                            pins = grounding!!.mapsPlaces.map {
                                MapPinItem(title = it.title, uri = it.uri, placeId = it.placeId)
                            }
                        )
                    }
                    _processingState.value = AssistantProcessingState.Idle
                    speakIfAllowed(finalReply, prefs.assistantLanguage)
                }
            } catch (e: TimeoutCancellationException) {
                lastFailedPrompt = text
                lastFailedPhoto = null
                val friendly = FriendlyErrorClassifier.classify(e, isOnline = isOnlineProvider(), retryPrompt = text)
                _processingState.value = AssistantProcessingState.Error(friendly.message, friendly)
                speakIfAllowed(friendly.message, prefs.assistantLanguage)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini request failed", e)
                lastFailedPrompt = text
                lastFailedPhoto = null
                val friendly = FriendlyErrorClassifier.classify(e, isOnline = isOnlineProvider(), retryPrompt = text)
                _processingState.value = AssistantProcessingState.Error(friendly.message, friendly)
                speakIfAllowed(friendly.message, prefs.assistantLanguage)
            }
        }
    }

    fun retryLastFailedCommand() {
        val prompt = lastFailedPrompt
        val photo = lastFailedPhoto
        _processingState.value = AssistantProcessingState.Idle
        if (!prompt.isNullOrBlank() || photo != null) {
            submitCommand(prompt.orEmpty(), photo)
        }
    }

    fun dismissProcessingError() {
        if (_processingState.value is AssistantProcessingState.Error) {
            _processingState.value = AssistantProcessingState.Idle
        }
    }

    private fun buildConciseActionReply(
        action: AssistantAction,
        routerReply: String,
        exec: ActionExecutionResult
    ): String {
        val selfContained = action is AssistantAction.GetCurrentDateTime ||
            action is AssistantAction.CreateReminder ||
            action is AssistantAction.ListReminders ||
            action is AssistantAction.DeleteReminder ||
            action is AssistantAction.SnoozeReminder ||
            action is AssistantAction.RememberFact ||
            action is AssistantAction.RecallMemory ||
            action is AssistantAction.ForgetMemory ||
            action is AssistantAction.BriefMe ||
            action is AssistantAction.WebSearchSummary ||
            action is AssistantAction.CalculateOrConvert ||
            action is AssistantAction.ReadBatteryLevel ||
            action is AssistantAction.ToggleFlashlight ||
            action is AssistantAction.AdjustVolume ||
            action is AssistantAction.CopyToClipboard ||
            action is AssistantAction.ShareText ||
            action is AssistantAction.OpenSettingsShortcut ||
            action is AssistantAction.GetConnectivityStatus ||
            action is AssistantAction.ToggleWifi ||
            action is AssistantAction.ToggleBluetooth ||
            action is AssistantAction.SetRingerMode ||
            action is AssistantAction.SetDoNotDisturb ||
            action is AssistantAction.SetBrightness ||
            action is AssistantAction.MediaControl ||
            action is AssistantAction.PlayMusic ||
            action is AssistantAction.PlayYouTube ||
            action is AssistantAction.WhatsPlaying ||
            action is AssistantAction.OpenYouTubeVideo ||
            action is AssistantAction.OpenNotificationListenerSettings ||
            action is AssistantAction.OpenPlayStoreApp ||
            action is AssistantAction.GetDeviceInfo ||
            action is AssistantAction.OpenCamera ||
            action is AssistantAction.OpenGallery ||
            action is AssistantAction.WhereAmI ||
            action is AssistantAction.ShareLocation ||
            action is AssistantAction.LaunchQuickAction

        if (!exec.success && exec.message.isNotBlank()) return exec.message
        if (selfContained && exec.message.isNotBlank()) return exec.message
        return buildString {
            append(routerReply)
            if (exec.message.isNotBlank() && !routerReply.contains(exec.message, ignoreCase = true)) {
                append("\n\n${exec.message}")
            }
        }.trim()
    }

    private suspend fun analyzePhotoWithGemini(prompt: String, bitmap: Bitmap) {
        _processingState.value = AssistantProcessingState.StreamingVision("")
        try {
            val allMemories = loadAllDecryptedMemories()
            val memContext = SensitiveDataFilter.rankRelevantMemories(prompt, allMemories, limit = 8)
                .map { it.text }
            val lang = preferences.value.assistantLanguage
            var finalOutput = ""
            geminiRepository.streamVisionAnalysis(prompt, bitmap, memContext, lang).collect { partial ->
                finalOutput = partial
                _processingState.value = AssistantProcessingState.StreamingVision(partial)
            }
            if (finalOutput.isBlank()) {
                _processingState.value = AssistantProcessingState.Error("Couldn't analyze the photo right now.")
                return
            }
            saveAssistantReply(
                text = finalOutput,
                routingLayer = RoutingLayer.GEMINI_CLOUD,
                action = AssistantAction.None,
                offlineOnly = false
            )
            _processingState.value = AssistantProcessingState.Idle
            speakIfAllowed(finalOutput, lang)
        } catch (e: TimeoutCancellationException) {
            lastFailedPrompt = prompt
            lastFailedPhoto = bitmap
            val friendly = FriendlyErrorClassifier.classify(e, isOnline = isOnlineProvider(), retryPrompt = prompt)
            _processingState.value = AssistantProcessingState.Error(friendly.message, friendly)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Vision streaming failed", e)
            lastFailedPrompt = prompt
            lastFailedPhoto = bitmap
            val friendly = FriendlyErrorClassifier.classify(e, isOnline = isOnlineProvider(), retryPrompt = prompt)
            _processingState.value = AssistantProcessingState.Error(friendly.message, friendly)
        }
    }

    private suspend fun executeUnifiedAction(
        action: AssistantAction,
        offlineOnly: Boolean,
        isLiveCall: Boolean
    ): ActionExecutionResult {
        return executeUnifiedActionWithGrounding(action, offlineOnly, isLiveCall).first
    }

    private suspend fun executeUnifiedActionWithGrounding(
        action: AssistantAction,
        offlineOnly: Boolean,
        isLiveCall: Boolean,
        preferHindiOverride: Boolean? = null
    ): Pair<ActionExecutionResult, GroundingAttachment?> {
        val vault = cryptoVaultFlow.value
        val wsToken = _workspaceAccessToken.value
        val prefs = preferences.value
        val preferHindi = preferHindiOverride ?: (prefs.assistantLanguage == AssistantLanguage.HINDI)

        return when (action) {
            is AssistantAction.GetCurrentDateTime -> {
                val snap = DeviceClockTool.getCurrentDateTime()
                val msg = if (preferHindi) snap.spokenHindi else snap.spokenEnglish
                ActionExecutionResult(true, msg, resolvedDetail = snap.iso8601) to null
            }

            is AssistantAction.CreateReminder -> {
                val cleanTitle = action.text.trim().ifBlank { "Reminder" }
                val parsed = NaturalDateTimeParser.parseSchedule(
                    rawDateTime = action.datetimeText,
                    explicitRepeat = action.repeat
                )
                val entity = ScheduledReminderEntity(
                    id = "rem_${UUID.randomUUID().toString().replace("-", "").take(18)}",
                    userId = currentUserId,
                    title = cleanTitle,
                    triggerAtMillis = parsed.triggerAtMillis,
                    timeLabel = parsed.formattedTimeLabel,
                    repeatRule = parsed.repeatRule,
                    isDone = false,
                    createdAtMillis = System.currentTimeMillis(),
                    syncedToCloud = false
                )
                dao.upsertScheduledReminder(entity)
                val sched = reminderScheduler?.schedule(entity)
                val repeatNote = if (entity.repeatRule != "Once") " (${entity.repeatRule})" else ""
                val permNote = if (sched?.needsNotificationPermission == true) {
                    if (preferHindi) " समय पर अलर्ट पाने के लिए नोटिफिकेशन अनुमति दें।"
                    else " Please allow notifications so I can alert you on time."
                } else ""
                val msg = if (preferHindi) {
                    "रिमाइंडर सेट हो गया: ${entity.title} — ${entity.timeLabel}$repeatNote।$permNote"
                } else {
                    "Reminder set: ${entity.title} for ${entity.timeLabel}$repeatNote.$permNote"
                }
                ActionExecutionResult(
                    success = true,
                    message = msg,
                    resolvedDetail = entity.id,
                    needsNotificationPermission = sched?.needsNotificationPermission == true,
                    needsExactAlarmPermission = sched?.needsExactAlarmPermission == true
                ) to null
            }

            is AssistantAction.ListReminders -> {
                val active = dao.getScheduledRemindersOnce(currentUserId).filter { !it.isDone }
                val dayFilter = action.filterDay.trim().lowercase()
                val filtered = when (dayFilter) {
                    "today", "tomorrow" -> {
                        val targetCal = java.util.Calendar.getInstance().apply {
                            if (dayFilter == "tomorrow") add(java.util.Calendar.DAY_OF_YEAR, 1)
                        }
                        val targetYear = targetCal.get(java.util.Calendar.YEAR)
                        val targetDay = targetCal.get(java.util.Calendar.DAY_OF_YEAR)
                        active.filter { rem ->
                            val rc = java.util.Calendar.getInstance().apply { timeInMillis = rem.triggerAtMillis }
                            rc.get(java.util.Calendar.YEAR) == targetYear &&
                                rc.get(java.util.Calendar.DAY_OF_YEAR) == targetDay
                        }
                    }
                    else -> active
                }
                val msg = when {
                    filtered.isNotEmpty() -> {
                        val lines = filtered.take(6).joinToString("\n") { rem ->
                            val rep = if (rem.repeatRule != "Once") " · ${rem.repeatRule}" else ""
                            "• ${rem.title} (${rem.timeLabel}$rep)"
                        }
                        when (dayFilter) {
                            "tomorrow" -> if (preferHindi) "कल के ${filtered.size} रिमाइंडर:\n$lines"
                            else "You have ${filtered.size} reminder(s) for tomorrow:\n$lines"
                            "today" -> if (preferHindi) "आज के ${filtered.size} रिमाइंडर:\n$lines"
                            else "You have ${filtered.size} reminder(s) for today:\n$lines"
                            else -> if (preferHindi) "आपके ${filtered.size} एक्टिव रिमाइंडर:\n$lines"
                            else "You have ${filtered.size} active reminder(s):\n$lines"
                        }
                    }
                    dayFilter == "tomorrow" -> {
                        val extra = if (active.isNotEmpty()) {
                            if (preferHindi) " कुल ${active.size} अन्य एक्टिव रिमाइंडर हैं।"
                            else " You do have ${active.size} other active reminder(s)."
                        } else ""
                        if (preferHindi) "कल के लिए कोई रिमाइंडर नहीं है।$extra"
                        else "You don't have any reminders scheduled for tomorrow.$extra"
                    }
                    dayFilter == "today" -> {
                        if (preferHindi) "आज के लिए कोई रिमाइंडर नहीं है।"
                        else "You don't have any reminders scheduled for today."
                    }
                    else -> {
                        if (preferHindi) "अभी कोई एक्टिव रिमाइंडर नहीं है।"
                        else "You don't have any active reminders right now."
                    }
                }
                ActionExecutionResult(true, msg) to null
            }

            is AssistantAction.DeleteReminder -> {
                val all = dao.getScheduledRemindersOnce(currentUserId)
                val q = action.query.trim().lowercase()
                if (all.isEmpty()) {
                    return ActionExecutionResult(
                        false,
                        if (preferHindi) "हटाने के लिए कोई रिमाइंडर नहीं मिला।" else "You don't have any reminders to delete."
                    ) to null
                }
                val match = when {
                    q.isBlank() || q in setOf("last", "latest", "recent", "next") -> all.firstOrNull { !it.isDone } ?: all.first()
                    else -> all.firstOrNull { it.title.lowercase().contains(q) }
                        ?: all.firstOrNull { rem ->
                            q.split(" ").filter { it.length >= 3 }.any { tok -> rem.title.lowercase().contains(tok) }
                        }
                }
                if (match == null) {
                    ActionExecutionResult(
                        false,
                        if (preferHindi) "\"${action.query}\" नाम का कोई रिमाइंडर नहीं मिला।"
                        else "I couldn't find a reminder matching \"${action.query}\"."
                    ) to null
                } else {
                    reminderScheduler?.cancel(match.id)
                    dao.deleteScheduledReminder(match.id, currentUserId)
                    ActionExecutionResult(
                        true,
                        if (preferHindi) "रिमाइंडर हटा दिया गया: ${match.title}।"
                        else "Deleted reminder: ${match.title}."
                    ) to null
                }
            }

            is AssistantAction.SnoozeReminder -> {
                val active = dao.getScheduledRemindersOnce(currentUserId).filter { !it.isDone }
                val q = action.query.trim().lowercase()
                val match = if (q.isBlank()) {
                    active.firstOrNull()
                } else {
                    active.firstOrNull { it.title.lowercase().contains(q) }
                        ?: active.firstOrNull { rem ->
                            q.split(" ").filter { it.length >= 3 }.any { tok -> rem.title.lowercase().contains(tok) }
                        }
                        ?: active.firstOrNull()
                }
                if (match == null) {
                    ActionExecutionResult(
                        false,
                        if (preferHindi) "स्नूज़ करने के लिए कोई एक्टिव रिमाइंडर नहीं है।"
                        else "You don't have an active reminder to snooze."
                    ) to null
                } else {
                    val mins = action.minutes.coerceIn(1, 1440)
                    val newTrigger = System.currentTimeMillis() + mins * 60_000L
                    val newLabel = DeviceClockTool.formatDateTimeLabel(newTrigger)
                    dao.recordReminderSnooze(match.id, newTrigger, newLabel)
                    val updated = dao.getScheduledReminderById(match.id)
                    val sched = reminderScheduler?.schedule(
                        (updated ?: match).copy(triggerAtMillis = newTrigger, timeLabel = newLabel, isDone = false)
                    )
                    if (updated != null && updated.snoozeCount >= ReminderAlarmReceiver.SMART_SNOOZE_THRESHOLD) {
                        _reminderFollowUpPrompt.value = ReminderFollowUpPrompt(
                            reminderId = updated.id,
                            title = updated.title,
                            snoozeCount = updated.snoozeCount
                        )
                    }
                    val extraFollowUp = if ((updated?.snoozeCount ?: 0) >= ReminderAlarmReceiver.SMART_SNOOZE_THRESHOLD) {
                        if (preferHindi) " आपने इसे ${updated?.snoozeCount} बार स्नूज़ किया है — क्या इसे बाद के लिए रीशेड्यूल या डिलीट कर दूँ?"
                        else " You've snoozed this ${updated?.snoozeCount} times — want to reschedule or delete it?"
                    } else ""
                    val msg = if (preferHindi) {
                        "\"${match.title}\" को $mins मिनट के लिए स्नूज़ कर दिया ($newLabel)।$extraFollowUp"
                    } else {
                        "Snoozed \"${match.title}\" for $mins minutes (until $newLabel).$extraFollowUp"
                    }
                    ActionExecutionResult(
                        true,
                        msg,
                        needsNotificationPermission = sched?.needsNotificationPermission == true
                    ) to null
                }
            }

            is AssistantAction.RememberFact -> {
                val cleanFact = action.fact.trim()
                if (cleanFact.length < 2) {
                    return ActionExecutionResult(
                        false,
                        if (preferHindi) "कृपया बताइए मैं क्या याद रखूँ।" else "Please tell me what you'd like me to remember."
                    ) to null
                }
                val sensitivity = SensitiveDataFilter.inspect(cleanFact)
                if (sensitivity.isSensitive) {
                    return ActionExecutionResult(false, sensitivity.reason) to null
                }
                persistNewMemoryNow(
                    fact = cleanFact,
                    category = action.category.ifBlank { "personal" },
                    importance = 4,
                    offlineOnly = offlineOnly
                )
                val msg = if (preferHindi) {
                    "ठीक है, मैंने याद रख लिया: \"$cleanFact\"।"
                } else {
                    "Got it — I'll remember: \"$cleanFact\"."
                }
                ActionExecutionResult(true, msg, savedMemoryText = cleanFact) to null
            }

            is AssistantAction.RecallMemory -> {
                val allMems = loadAllDecryptedMemories()
                val matches = SensitiveDataFilter.findMatchingMemories(action.query, allMems)
                val msg = if (matches.isEmpty()) {
                    if (allMems.isEmpty()) {
                        if (preferHindi) "अभी मेरे पास आपके बारे में कोई मेमोरी सेव नहीं है। बस बोलें \"याद रखना...\"।"
                        else "I don't have any saved memories about you yet. Just tell me \"Remember that...\" anytime."
                    } else {
                        if (preferHindi) "मुझे \"${action.query}\" के बारे में कोई सेव मेमोरी नहीं मिली।"
                        else "I don't have any saved memory about \"${action.query}\" yet."
                    }
                } else {
                    val bullets = matches.take(8).joinToString("\n") { "• ${it.text}" }
                    if (preferHindi) "मुझे आपके बारे में यह याद है:\n$bullets"
                    else "Here's what I remember:\n$bullets"
                }
                ActionExecutionResult(true, msg) to null
            }

            is AssistantAction.ForgetMemory -> {
                val allMems = loadAllDecryptedMemories()
                val matches = SensitiveDataFilter.findMatchingMemories(action.query, allMems)
                if (matches.isEmpty()) {
                    ActionExecutionResult(
                        false,
                        if (preferHindi) "\"${action.query}\" से जुड़ी कोई मेमोरी नहीं मिली।"
                        else "I couldn't find any saved memory matching \"${action.query}\"."
                    ) to null
                } else {
                    matches.forEach { deleteMemoryNow(it.id) }
                    val summary = matches.take(3).joinToString("; ") { it.text }
                    ActionExecutionResult(
                        true,
                        if (preferHindi) "${matches.size} मेमोरी हटा दी गई: $summary।"
                        else "Forgot ${matches.size} memory item(s): $summary."
                    ) to null
                }
            }

            is AssistantAction.BriefMe -> {
                val clock = DeviceClockTool.getCurrentDateTime()
                val activeReminders = dao.getScheduledRemindersOnce(currentUserId).filter { !it.isDone }
                if (!wsToken.isNullOrBlank() && !offlineOnly) {
                    runCatching { refreshWorkspaceWithToken(wsToken) }
                }
                val snap = _workspaceSnapshot.value
                var weatherLine = ""
                var weatherGrounding: GroundingAttachment? = null
                if (!offlineOnly) {
                    val weatherRes = geminiRepository.fetchWebSearchSummary(
                        query = "current local weather forecast today",
                        language = prefs.assistantLanguage
                    )
                    if (!weatherRes.summary.contains("couldn't reach", ignoreCase = true)) {
                        weatherLine = weatherRes.summary
                        weatherGrounding = weatherRes.grounding
                    }
                }

                val briefing = buildString {
                    if (preferHindi) {
                        appendLine("आज ${clock.spokenHindi}")
                        if (weatherLine.isNotBlank()) appendLine("मौसम: $weatherLine")
                        if (activeReminders.isNotEmpty()) {
                            appendLine("रिमाइंडर (${activeReminders.size}): " +
                                activeReminders.take(4).joinToString("; ") { "${it.title} (${it.timeLabel})" })
                        } else {
                            appendLine("आज कोई पेंडिंग रिमाइंडर नहीं है।")
                        }
                        if (snap.events.isNotEmpty()) {
                            appendLine("कैलेंडर: " + snap.events.take(3).joinToString("; ") { "${it.summary} (${it.startTime})" })
                        }
                        if (snap.tasks.isNotEmpty()) {
                            appendLine("टास्क: " + snap.tasks.take(3).joinToString("; ") { it.title })
                        }
                    } else {
                        appendLine("Today is ${clock.dayOfWeek}, ${clock.dateFormatted} (${clock.timeFormatted}).")
                        if (weatherLine.isNotBlank()) appendLine("Weather: $weatherLine")
                        if (activeReminders.isNotEmpty()) {
                            appendLine("Reminders (${activeReminders.size}): " +
                                activeReminders.take(4).joinToString("; ") { "${it.title} (${it.timeLabel})" } + ".")
                        } else {
                            appendLine("No active reminders right now.")
                        }
                        if (snap.events.isNotEmpty()) {
                            appendLine("Calendar: " + snap.events.take(3).joinToString("; ") { "${it.summary} (${it.startTime})" } + ".")
                        }
                        if (snap.tasks.isNotEmpty()) {
                            appendLine("Top tasks: " + snap.tasks.take(3).joinToString("; ") { it.title } + ".")
                        }
                    }
                }.trim()
                ActionExecutionResult(true, briefing) to weatherGrounding
            }

            is AssistantAction.WebSearchSummary -> {
                if (offlineOnly) {
                    ActionExecutionResult(
                        false,
                        if (preferHindi) "वेब सर्च के लिए इंटरनेट ज़रूरी है। कृपया कनेक्ट करके फिर पूछें।"
                        else "I need an internet connection to search the web. Please reconnect and try again."
                    ) to null
                } else {
                    val res = geminiRepository.fetchWebSearchSummary(
                        query = action.query,
                        language = prefs.assistantLanguage
                    )
                    ActionExecutionResult(true, res.summary) to res.grounding
                }
            }

            is AssistantAction.GenerateImage -> {
                _pendingStudioPrompt.value = action.prompt
                _pendingNavEvent.value = AssistantNavEvent.OpenImageStudio(action.prompt)
                if (!offlineOnly) {
                    generateOrEditStudioImage(action.prompt, null, StudioAspectRatio.SQUARE)
                }
                val msg = if (offlineOnly) {
                    "Opened Image Studio with \"${action.prompt}\". Reconnect to generate."
                } else {
                    "Opening Image Studio and creating \"${action.prompt}\"."
                }
                ActionExecutionResult(true, msg) to null
            }

            is AssistantAction.SaveKeepNote -> {
                val combined = "${action.title}\n${action.body}"
                val env = vault.encrypt(combined)
                persistVaultItem(
                    itemType = "keep_note",
                    titlePreview = action.title,
                    encryptedPayload = env.ciphertextBase64,
                    iv = env.ivBase64,
                    searchTokens = vault.extractSearchTokens(combined),
                    workspaceSynced = !wsToken.isNullOrBlank(),
                    offlineOnly = offlineOnly
                )
                if (!wsToken.isNullOrBlank() && !offlineOnly) {
                    workspaceRepository.createGoogleTask(wsToken, action.title, action.body)
                }
                actionExecutor.execute(action) to null
            }

            is AssistantAction.CreateCalendarEvent -> {
                val combined = "${action.title}\n${action.whenDescription}"
                val env = vault.encrypt(combined)
                persistVaultItem(
                    itemType = "calendar_event",
                    titlePreview = action.title,
                    encryptedPayload = env.ciphertextBase64,
                    iv = env.ivBase64,
                    searchTokens = vault.extractSearchTokens(combined),
                    workspaceSynced = !wsToken.isNullOrBlank(),
                    offlineOnly = offlineOnly
                )
                if (!wsToken.isNullOrBlank() && !offlineOnly) {
                    workspaceRepository.createCalendarEvent(wsToken, action.title, action.whenDescription)
                    refreshWorkspaceWithToken(wsToken)
                }
                actionExecutor.execute(action) to null
            }

            is AssistantAction.SearchVault -> {
                _vaultSearchQuery.value = action.query
                val allNotes = loadAllDecryptedNotes()
                val matches = allNotes.filter {
                    it.titlePreview.contains(action.query, ignoreCase = true) ||
                        it.body.contains(action.query, ignoreCase = true)
                }
                val msg = if (matches.isNotEmpty()) {
                    "Found ${matches.size} note(s) for \"${action.query}\": " +
                        matches.take(4).joinToString("; ") { it.titlePreview }
                } else {
                    "No saved notes matched \"${action.query}\"."
                }
                ActionExecutionResult(true, msg) to null
            }

            is AssistantAction.ReadWorkspaceSummary -> {
                if (!wsToken.isNullOrBlank() && !offlineOnly) {
                    refreshWorkspaceWithToken(wsToken)
                }
                ActionExecutionResult(
                    true,
                    buildWorkspaceSummaryText().ifBlank {
                        "Connect your Google account in Settings -> Accounts & Google for live Calendar and Gmail summaries."
                    }
                ) to null
            }

            is AssistantAction.PlayMusic -> {
                val res = actionExecutor.mediaTools.playMusic(
                    query = action.query,
                    app = action.app,
                    focusHint = action.focus
                )
                res to null
            }

            is AssistantAction.PlayYouTube -> {
                val res = actionExecutor.mediaTools.playYouTube(
                    query = action.query,
                    openSubscriptions = action.openSubscriptions,
                    searchOnly = action.searchOnly
                )
                res to null
            }

            is AssistantAction.WhatsPlaying -> {
                val alreadyAsked = preferences.value.askedNotificationListenerAccess
                val res = actionExecutor.mediaTools.whatsPlaying(alreadyAskedListenerPermission = alreadyAsked)
                if (res.needsNotificationListenerPermission && !alreadyAsked) {
                    preferencesRepository.setAskedNotificationListenerAccess(true)
                }
                res to null
            }

            is AssistantAction.SearchPlayStore,
            is AssistantAction.SearchYouTube,
            is AssistantAction.WebSearch -> {
                val queryText = when (action) {
                    is AssistantAction.SearchPlayStore -> "Play Store: ${action.query}"
                    is AssistantAction.SearchYouTube -> "YouTube: ${action.query}"
                    is AssistantAction.WebSearch -> "Web: ${action.url ?: action.query}"
                    else -> ""
                }
                val env = vault.encrypt(queryText)
                persistVaultItem(
                    itemType = "saved_search",
                    titlePreview = queryText.take(80),
                    encryptedPayload = env.ciphertextBase64,
                    iv = env.ivBase64,
                    searchTokens = vault.extractSearchTokens(queryText),
                    workspaceSynced = false,
                    offlineOnly = offlineOnly
                )
                val execRes = if (action is AssistantAction.SearchYouTube) {
                    actionExecutor.mediaTools.playYouTube(query = action.query, searchOnly = true)
                } else {
                    actionExecutor.execute(action)
                }
                execRes to null
            }

            is AssistantAction.ShareText -> {
                val resolvedBody = if (action.shareLastAnswer || action.text.isBlank()) {
                    messages.value.lastOrNull { it.role == "assistant" }?.text.orEmpty()
                } else {
                    action.text
                }
                if (resolvedBody.isBlank()) {
                    ActionExecutionResult(false, "I don't have a recent answer to share yet.") to null
                } else {
                    actionExecutor.execute(AssistantAction.ShareText(resolvedBody), autoOpenSpecialPermissionScreens = isLiveCall) to null
                }
            }

            is AssistantAction.CopyToClipboard -> {
                val resolvedBody = if (action.copyLastAnswer || action.text.isBlank()) {
                    messages.value.lastOrNull { it.role == "assistant" }?.text.orEmpty()
                } else {
                    action.text
                }
                if (resolvedBody.isBlank()) {
                    ActionExecutionResult(false, "I don't have a recent answer to copy yet.") to null
                } else {
                    actionExecutor.execute(AssistantAction.CopyToClipboard(resolvedBody), autoOpenSpecialPermissionScreens = isLiveCall) to null
                }
            }

            else -> actionExecutor.execute(action, autoOpenSpecialPermissionScreens = isLiveCall) to null
        }
    }

    fun triggerActionCard(action: AssistantAction) {
        if (action is AssistantAction.PlayMusic || action is AssistantAction.PlayYouTube || action is AssistantAction.WhatsPlaying) {
            val prefs = preferences.value
            val offlineActive = prefs.offlineModeForced || !isOnlineProvider()
            viewModelScope.launch {
                val (res, _) = executeUnifiedActionWithGrounding(
                    action = action,
                    offlineOnly = offlineActive,
                    isLiveCall = false
                )
                handleExecutionPermissionFlags(action, res)
                _statusBanner.value = res.message
                if (res.youtubeCard != null) {
                    saveAssistantReply(
                        text = res.message,
                        routingLayer = RoutingLayer.LOCAL_INTENT,
                        action = action,
                        offlineOnly = offlineActive,
                        youtubeCard = res.youtubeCard
                    )
                }
            }
            return
        }
        val resolvedAction = when (action) {
            is AssistantAction.ShareText -> if (action.shareLastAnswer || action.text.isBlank()) {
                AssistantAction.ShareText(messages.value.lastOrNull { it.role == "assistant" }?.text.orEmpty())
            } else action
            is AssistantAction.CopyToClipboard -> if (action.copyLastAnswer || action.text.isBlank()) {
                AssistantAction.CopyToClipboard(messages.value.lastOrNull { it.role == "assistant" }?.text.orEmpty())
            } else action
            else -> action
        }
        val result = actionExecutor.execute(resolvedAction, autoOpenSpecialPermissionScreens = false)
        handleExecutionPermissionFlags(resolvedAction, result)
        _statusBanner.value = result.message
    }

    fun triggerMiniPlayerControl(command: String) {
        val result = actionExecutor.mediaTools.mediaControl(command)
        _statusBanner.value = result.message
    }

    fun refreshNowPlayingState() {
        actionExecutor.mediaTools.sessionBridge.refreshNowPlaying()
    }

    fun playYouTubeCardVideo(video: YouTubeVideoItem, preferWatchUrlInApp: Boolean = false) {
        val result = actionExecutor.mediaTools.openYouTubeVideo(
            videoId = video.videoId,
            title = video.title,
            channel = video.channelTitle,
            preferWatchUrlInApp = preferWatchUrlInApp
        )
        _statusBanner.value = result.message
    }

    fun playNextYouTubeCardResult(messageId: String) {
        val existing = _youtubeCardByMsgId.value[messageId] ?: return
        val nextCard = existing.withNextResult()
        _youtubeCardByMsgId.value = _youtubeCardByMsgId.value + (messageId to nextCard)
        nextCard.activeVideo?.let { nextVideo ->
            playYouTubeCardVideo(nextVideo, preferWatchUrlInApp = false)
        }
    }

    private suspend fun saveAssistantReply(
        text: String,
        routingLayer: RoutingLayer,
        action: AssistantAction,
        offlineOnly: Boolean,
        modelTag: String = "",
        grounding: GroundingAttachment? = null,
        savedMemoryText: String? = null,
        toolCard: ToolCardAttachment? = null,
        youtubeCard: YouTubeSearchCardAttachment? = null
    ) {
        val serializedPayload = ChatMessageCodec.encode(
            text = text,
            modelTag = modelTag,
            grounding = grounding
        )
        val env = cryptoVaultFlow.value.encrypt(serializedPayload)
        val savedId = persistConversationTurn(
            role = "assistant",
            routingLayer = when (routingLayer) {
                RoutingLayer.GEMINI_CLOUD -> "gemini_cloud"
                RoutingLayer.OFFLINE_CACHE -> "offline_cache"
                RoutingLayer.LOCAL_INTENT -> "local_intent"
            },
            actionType = action.actionType,
            encryptedContent = env.ciphertextBase64,
            iv = env.ivBase64,
            offlineOnly = offlineOnly
        )
        savedId?.let { id ->
            if (action != AssistantAction.None) {
                _lastActions.value = _lastActions.value + (id to action)
            }
            if (toolCard != null) {
                _toolCardByMsgId.value = _toolCardByMsgId.value + (id to toolCard)
            }
            if (youtubeCard != null) {
                _youtubeCardByMsgId.value = _youtubeCardByMsgId.value + (id to youtubeCard)
            }
            if (modelTag.isNotBlank()) {
                _modelTagByMsgId.value = _modelTagByMsgId.value + (id to modelTag)
            }
            if (grounding != null) {
                _groundingByMsgId.value = _groundingByMsgId.value + (id to grounding)
            }
            if (!savedMemoryText.isNullOrBlank()) {
                _savedMemoryByMsgId.value = _savedMemoryByMsgId.value + (id to savedMemoryText)
            }
        }
    }

    fun cancelActiveGeneration() {
        val currentState = _processingState.value
        activeCommandJob?.cancel()
        activeCommandJob = null
        _processingState.value = AssistantProcessingState.Idle

        val partial = when (currentState) {
            is AssistantProcessingState.StreamingChat -> currentState.partialText.trim() to currentState.modelLabel
            is AssistantProcessingState.StreamingVision -> currentState.partialText.trim() to GeminiAssistantRepository.MODEL_DEFAULT_FLASH
            else -> null
        }
        if (partial != null && partial.first.isNotBlank()) {
            viewModelScope.launch {
                saveAssistantReply(
                    text = "${partial.first}\n\n_(Generation stopped)_",
                    routingLayer = RoutingLayer.GEMINI_CLOUD,
                    action = AssistantAction.None,
                    offlineOnly = preferences.value.offlineModeForced || !isOnlineProvider(),
                    modelTag = partial.second
                )
            }
        }
        _statusBanner.value = "Generation stopped."
    }

    fun speakMessage(text: String) {
        if (text.isBlank()) return
        voiceEngine.speak(text, preferences.value.assistantLanguage)
    }

    fun stopSpeaking() {
        voiceEngine.stopSpeaking()
    }

    fun clearConversation() {
        activeCommandJob?.cancel()
        activeCommandJob = null
        voiceEngine.stopSpeaking()
        _processingState.value = AssistantProcessingState.Idle
        _lastActions.value = emptyMap()
        _toolCardByMsgId.value = emptyMap()
        _youtubeCardByMsgId.value = emptyMap()
        _savedMemoryByMsgId.value = emptyMap()
        _groundingByMsgId.value = emptyMap()
        _modelTagByMsgId.value = emptyMap()
        _pendingConfirmationAction.value = null
        _contactPickerPrompt.value = null
        _contactNotFoundPrompt.value = null
        val sid = _activeSessionId.value
        viewModelScope.launch {
            dao.deleteMessagesForSession(currentUserId, sid)
            _statusBanner.value = "Started a fresh chat. Your reminders, notes, and memories are safe."
        }
    }

    fun startNewChat() {
        activeCommandJob?.cancel()
        activeCommandJob = null
        voiceEngine.stopSpeaking()
        _processingState.value = AssistantProcessingState.Idle
        _pendingConfirmationAction.value = null
        _contactPickerPrompt.value = null
        _contactNotFoundPrompt.value = null
        val newId = "chat_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        _activeSessionId.value = newId
        _statusBanner.value = "Started a new chat."
    }

    fun selectChatSession(sessionId: String) {
        if (sessionId.isBlank()) return
        activeCommandJob?.cancel()
        _processingState.value = AssistantProcessingState.Idle
        _pendingConfirmationAction.value = null
        _contactPickerPrompt.value = null
        _contactNotFoundPrompt.value = null
        _activeSessionId.value = sessionId
    }

    fun renameChatSession(sessionId: String, newTitle: String) {
        val clean = newTitle.trim().take(60)
        if (clean.isBlank()) return
        viewModelScope.launch {
            dao.renameChatSession(sessionId, currentUserId, clean, System.currentTimeMillis())
        }
    }

    fun togglePinChatSession(sessionId: String) {
        viewModelScope.launch {
            val current = dao.getChatSessionById(sessionId, currentUserId) ?: return@launch
            dao.setChatSessionPinned(sessionId, currentUserId, !current.isPinned)
        }
    }

    fun deleteChatSession(sessionId: String) {
        viewModelScope.launch {
            dao.deleteMessagesForSession(currentUserId, sessionId)
            dao.deleteChatSession(sessionId, currentUserId)
            if (_activeSessionId.value == sessionId) {
                val remaining = dao.observeChatSessions(currentUserId).first()
                _activeSessionId.value = remaining.firstOrNull()?.id ?: DEFAULT_SESSION_ID
            }
            _statusBanner.value = "Chat deleted."
        }
    }

    fun clearAllChats() {
        activeCommandJob?.cancel()
        voiceEngine.stopSpeaking()
        _processingState.value = AssistantProcessingState.Idle
        _pendingConfirmationAction.value = null
        _contactPickerPrompt.value = null
        _contactNotFoundPrompt.value = null
        viewModelScope.launch {
            dao.deleteAllMessages(currentUserId)
            dao.deleteAllChatSessions(currentUserId)
            _activeSessionId.value = DEFAULT_SESSION_ID
            _statusBanner.value = "All chats cleared. Your reminders, notes, and memories are safe."
        }
    }

    fun updateChatSearchQuery(query: String) {
        _chatSearchQuery.value = query
    }

    fun consumeNavEvent() {
        _pendingNavEvent.value = null
    }

    fun clearPendingStudioPrompt() {
        _pendingStudioPrompt.value = ""
    }

    fun setChatMode(mode: GeminiChatMode) {
        _chatMode.value = mode
        _statusBanner.value = "${mode.label} — ${mode.description}"
    }

    fun setChatbotRole(role: ChatbotRole) {
        _chatbotRole.value = role
        _statusBanner.value = "Personality set to ${role.title}"
    }

    fun generateOrEditStudioImage(
        prompt: String,
        inputBitmap: Bitmap?,
        aspectRatio: StudioAspectRatio = StudioAspectRatio.SQUARE
    ) {
        val cleanPrompt = prompt.trim()
        if (cleanPrompt.isBlank()) {
            _imageStudioState.value = ImageStudioUiState.Error("Enter a prompt to create or edit an image.")
            return
        }
        viewModelScope.launch {
            _imageStudioState.value = ImageStudioUiState.Loading
            try {
                val bitmap = geminiRepository.generateOrEditImage(
                    prompt = cleanPrompt,
                    inputBitmap = inputBitmap,
                    aspectRatio = aspectRatio
                )
                _imageStudioState.value = ImageStudioUiState.Success(
                    bitmap = bitmap,
                    promptUsed = cleanPrompt,
                    isEdit = inputBitmap != null
                )
            } catch (e: TimeoutCancellationException) {
                _imageStudioState.value = ImageStudioUiState.Error(
                    "Image generation timed out after 60s. Please retry."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _imageStudioState.value = ImageStudioUiState.Error(
                    e.localizedMessage ?: "Couldn't create the image right now. Please try again."
                )
            }
        }
    }

    fun clearImageStudioState() {
        _imageStudioState.value = ImageStudioUiState.Idle
    }

    fun updateExplorerLocation(latitude: Double, longitude: Double, hasDeviceLocation: Boolean) {
        _mapsExplorerState.value = _mapsExplorerState.value.copy(
            centerLat = latitude,
            centerLng = longitude,
            hasDeviceLocation = hasDeviceLocation
        )
    }

    fun searchMapsExplorer(query: String) {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return
        val current = _mapsExplorerState.value
        viewModelScope.launch {
            _mapsExplorerState.value = current.copy(isLoading = true, errorMessage = null)
            try {
                val result = geminiRepository.queryMapsGrounding(
                    query = cleanQuery,
                    latitude = current.centerLat,
                    longitude = current.centerLng,
                    language = preferences.value.assistantLanguage
                )
                val pins = result.places.mapIndexed { idx, place ->
                    val offset = (idx + 1) * 0.004
                    MapPinItem(
                        title = place.title,
                        uri = place.uri,
                        placeId = place.placeId,
                        latitude = current.centerLat + (if (idx % 2 == 0) offset else -offset),
                        longitude = current.centerLng + (if (idx % 2 == 0) -offset else offset)
                    )
                }
                _mapsExplorerState.value = _mapsExplorerState.value.copy(
                    isLoading = false,
                    answerText = result.text,
                    pins = pins,
                    errorMessage = null
                )
            } catch (e: TimeoutCancellationException) {
                _mapsExplorerState.value = _mapsExplorerState.value.copy(
                    isLoading = false,
                    errorMessage = "Maps Grounding timed out after 60s."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _mapsExplorerState.value = _mapsExplorerState.value.copy(
                    isLoading = false,
                    errorMessage = e.localizedMessage ?: "Maps Grounding query failed."
                )
            }
        }
    }

    fun showStatusNotice(message: String) {
        _statusBanner.value = message
    }

    fun addEncryptedNote(title: String, body: String, itemType: String = "keep_note") {
        viewModelScope.launch {
            val vault = cryptoVaultFlow.value
            val offline = isPreviewMode || preferences.value.offlineModeForced || !isOnlineProvider()
            val combined = "$title\n$body"
            val env = vault.encrypt(combined)
            persistVaultItem(
                itemType = itemType,
                titlePreview = title.ifBlank { "Encrypted Note" },
                encryptedPayload = env.ciphertextBase64,
                iv = env.ivBase64,
                searchTokens = vault.extractSearchTokens(combined),
                workspaceSynced = !_workspaceAccessToken.value.isNullOrBlank(),
                offlineOnly = offline
            )
            _statusBanner.value = if (isPreviewMode) {
                "Note saved privately on this device."
            } else if (offline) {
                "Note saved offline — will sync when connected."
            } else {
                "Note saved and synced."
            }
        }
    }

    fun addReminder(title: String, timeLabel: String, repeatRule: String = "Once") {
        val cleanTitle = title.trim()
        if (cleanTitle.isBlank()) return
        val cleanTime = timeLabel.trim().ifBlank { "Today" }
        val cleanRepeat = NaturalDateTimeParser.normalizeRepeatRule(repeatRule)
        viewModelScope.launch {
            val parsed = NaturalDateTimeParser.parseSchedule(
                rawDateTime = cleanTime,
                explicitRepeat = cleanRepeat
            )
            val entity = ScheduledReminderEntity(
                id = "rem_${UUID.randomUUID().toString().replace("-", "").take(18)}",
                userId = currentUserId,
                title = cleanTitle,
                triggerAtMillis = parsed.triggerAtMillis,
                timeLabel = cleanTime,
                repeatRule = cleanRepeat,
                isDone = false,
                createdAtMillis = System.currentTimeMillis(),
                syncedToCloud = false
            )
            dao.upsertScheduledReminder(entity)
            val sched = reminderScheduler?.schedule(entity)
            if (sched?.needsNotificationPermission == true) {
                _needsNotificationPermission.value = true
            }
            if (sched?.needsExactAlarmPermission == true) {
                maybeTriggerExactAlarmPrompt(true)
            }
            _statusBanner.value = "Reminder saved: $cleanTitle ($cleanTime)"
        }
    }

    fun toggleReminderDone(reminder: MayaReminder) {
        viewModelScope.launch {
            val newDone = !reminder.isDone
            dao.updateReminderDone(reminder.id, newDone)
            if (newDone) {
                reminderScheduler?.cancel(reminder.id)
            } else {
                dao.getScheduledReminderById(reminder.id)?.let { entity ->
                    reminderScheduler?.schedule(entity.copy(isDone = false))
                }
            }
        }
    }

    fun snoozeReminder(id: String, minutes: Int = 10) {
        viewModelScope.launch {
            val existing = dao.getScheduledReminderById(id) ?: return@launch
            val mins = minutes.coerceIn(1, 1440)
            val newTrigger = System.currentTimeMillis() + mins * 60_000L
            val newLabel = DeviceClockTool.formatDateTimeLabel(newTrigger)
            dao.recordReminderSnooze(id, newTrigger, newLabel)
            val updated = dao.getScheduledReminderById(id)
            reminderScheduler?.schedule((updated ?: existing).copy(triggerAtMillis = newTrigger, timeLabel = newLabel, isDone = false))
            if (updated != null && updated.snoozeCount >= ReminderAlarmReceiver.SMART_SNOOZE_THRESHOLD) {
                _reminderFollowUpPrompt.value = ReminderFollowUpPrompt(
                    reminderId = updated.id,
                    title = updated.title,
                    snoozeCount = updated.snoozeCount
                )
            }
            _statusBanner.value = "Snoozed \"${existing.title}\" for $mins minutes."
        }
    }

    fun rescheduleFollowUpReminder(reminderId: String, hoursLater: Int = 3) {
        _reminderFollowUpPrompt.value = null
        viewModelScope.launch {
            val existing = dao.getScheduledReminderById(reminderId) ?: return@launch
            val newTrigger = System.currentTimeMillis() + hoursLater * 3_600_000L
            val newLabel = DeviceClockTool.formatDateTimeLabel(newTrigger)
            dao.rescheduleReminderResetSnooze(reminderId, newTrigger, newLabel)
            reminderScheduler?.schedule(
                existing.copy(triggerAtMillis = newTrigger, timeLabel = newLabel, isDone = false, snoozeCount = 0)
            )
            _statusBanner.value = "Rescheduled \"${existing.title}\" to $newLabel."
        }
    }

    fun deleteFollowUpReminder(reminderId: String) {
        _reminderFollowUpPrompt.value = null
        deleteReminder(reminderId)
        _statusBanner.value = "Reminder deleted."
    }

    fun dismissReminderFollowUp() {
        _reminderFollowUpPrompt.value = null
    }

    fun deleteReminder(id: String) {
        viewModelScope.launch {
            reminderScheduler?.cancel(id)
            dao.deleteScheduledReminder(id, currentUserId)
        }
    }

    fun addEncryptedMemory(text: String, category: String = "preference", importance: Int = 3) {
        val clean = text.trim()
        if (clean.isBlank()) return
        val check = SensitiveDataFilter.inspect(clean)
        if (check.isSensitive) {
            _statusBanner.value = check.reason
            return
        }
        viewModelScope.launch {
            val offline = isPreviewMode || preferences.value.offlineModeForced || !isOnlineProvider()
            persistNewMemoryNow(
                fact = clean,
                category = category,
                importance = importance,
                offlineOnly = offline
            )
        }
    }

    private suspend fun persistNewMemoryNow(
        fact: String,
        category: String,
        importance: Int,
        offlineOnly: Boolean
    ) {
        val vault = cryptoVaultFlow.value
        val env = vault.encrypt(fact)
        persistMemory(
            category = category,
            encryptedPayload = env.ciphertextBase64,
            iv = env.ivBase64,
            searchTokens = vault.extractSearchTokens(fact),
            importance = importance,
            offlineOnly = offlineOnly
        )
    }

    private suspend fun loadAllDecryptedMemories(): List<DecryptedMemory> {
        val vault = cryptoVaultFlow.value
        val entities = dao.observeMemories(currentUserId).first()
        return entities.map { entity ->
            DecryptedMemory(
                id = entity.id,
                category = entity.category,
                text = vault.decrypt(entity.encryptedPayload, entity.iv),
                sourceDevice = entity.sourceDevice,
                importance = entity.importance,
                updatedAtMillis = entity.updatedAtMillis,
                syncedToCloud = entity.syncedToCloud
            )
        }
    }

    private suspend fun loadAllDecryptedNotes(): List<DecryptedVaultItem> {
        val vault = cryptoVaultFlow.value
        val entities = dao.observeVaultItems(currentUserId).first()
        return entities
            .filter { it.itemType != ReminderCodec.ITEM_TYPE_REMINDER }
            .map { entity ->
                val raw = vault.decrypt(entity.encryptedPayload, entity.iv)
                val lines = raw.split("\n", limit = 2)
                val title = entity.titlePreview.ifBlank { lines.firstOrNull().orEmpty().take(60) }
                val body = if (lines.size > 1) lines[1] else raw
                DecryptedVaultItem(
                    id = entity.id,
                    itemType = entity.itemType,
                    titlePreview = title,
                    body = body,
                    workspaceSynced = entity.workspaceSynced,
                    sourceDevice = entity.sourceDevice,
                    updatedAtMillis = entity.updatedAtMillis,
                    syncedToCloud = entity.syncedToCloud
                )
            }
    }

    fun deleteVaultItem(id: String) {
        viewModelScope.launch {
            if (isPreviewMode || syncRepository == null) {
                dao.deleteVaultItem(id, currentUserId)
            } else {
                syncRepository.deleteVaultItem(id)
            }
        }
    }

    fun deleteMemory(id: String) {
        viewModelScope.launch { deleteMemoryNow(id) }
    }

    private suspend fun deleteMemoryNow(id: String) {
        if (isPreviewMode || syncRepository == null) {
            dao.deleteMemory(id, currentUserId)
        } else {
            syncRepository.deleteMemory(id)
        }
    }

    private suspend fun tryHandleBuiltInMayaFlow(
        text: String,
        language: AssistantLanguage,
        offlineActive: Boolean,
        ttsEnabled: Boolean
    ): Boolean {
        val lower = text.trim().lowercase()
        val replyHindi = LocalIntentRouter.shouldReplyInHindi(text, language)

        // 1. "What's on my day?" summary chip or question -> unified BriefMe
        if (lower in setOf("what's on my day?", "whats on my day?", "what's on my day", "whats on my day", "my day")) {
            val (exec, grounding) = executeUnifiedActionWithGrounding(
                action = AssistantAction.BriefMe,
                offlineOnly = offlineActive,
                isLiveCall = false
            )
            saveAssistantReply(
                text = exec.message,
                routingLayer = if (offlineActive) RoutingLayer.LOCAL_INTENT else RoutingLayer.GEMINI_CLOUD,
                action = AssistantAction.BriefMe,
                offlineOnly = offlineActive,
                grounding = grounding
            )
            if (ttsEnabled) speakIfAllowed(exec.message, language)
            return true
        }

        // 2. Suggestion chip: "Set a reminder"
        if (lower in setOf("set a reminder", "add a reminder", "create a reminder")) {
            val reply = if (replyHindi) {
                "ज़रूर! किस चीज़ के लिए और कब याद दिलाऊँ? जैसे: \"कल सुबह 7 बजे दवा का रिमाइंडर लगाओ\"।"
            } else {
                "Sure — what should I remind you about, and when? Try \"Remind me to take medicine at 9pm\"."
            }
            saveAssistantReply(
                text = reply,
                routingLayer = RoutingLayer.LOCAL_INTENT,
                action = AssistantAction.None,
                offlineOnly = offlineActive
            )
            if (ttsEnabled) speakIfAllowed(reply, language)
            return true
        }

        // 3. Suggestion chip: "Remember something"
        if (lower in setOf("remember something", "add a memory", "save a memory")) {
            val reply = if (replyHindi) {
                "बताइए, मैं आपके बारे में क्या याद रखूँ? जैसे: \"याद रखना कि मुझे सुबह की मीटिंग पसंद है\"।"
            } else {
                "I'm listening! Tell me anything to remember, like \"Remember that my exam is on May 12\"."
            }
            saveAssistantReply(
                text = reply,
                routingLayer = RoutingLayer.LOCAL_INTENT,
                action = AssistantAction.None,
                offlineOnly = offlineActive
            )
            if (ttsEnabled) speakIfAllowed(reply, language)
            return true
        }

        // 4. Suggestion chip: "Call someone"
        if (lower in setOf("call someone", "make a call", "call a contact")) {
            val topContacts = _deviceContacts.value.take(4).map { it.name }
            val reply = if (topContacts.isNotEmpty()) {
                val sample = topContacts.joinToString(", ")
                if (replyHindi) {
                    "किसे कॉल करना है? बोलें \"[नाम] को कॉल करो\" — जैसे: $sample।"
                } else {
                    "Who should I call? Say \"Call [name]\" — for example: $sample."
                }
            } else {
                if (replyHindi) {
                    "किसे कॉल करना है? बस बोलें या लिखें \"[नाम] को कॉल करो\"।"
                } else {
                    "Who should I call? Say \"Call [name]\" or a phone number."
                }
            }
            saveAssistantReply(
                text = reply,
                routingLayer = RoutingLayer.LOCAL_INTENT,
                action = AssistantAction.None,
                offlineOnly = offlineActive
            )
            if (ttsEnabled) speakIfAllowed(reply, language)
            return true
        }

        // 5. Bare "save a note" / "take a note" / "add a note" -> ask what to write & capture next message
        if (lower in setOf(
                "save a note", "add a note", "take a note", "create a note", "new note", "write a note",
                "note save karo", "नोट सेव करो", "नोट लिखो"
            )
        ) {
            awaitingNoteContent = true
            val reply = if (replyHindi) {
                "ज़रूर! आप नोट में क्या लिखना चाहते हैं? बस बोलें या टाइप करें।"
            } else {
                "Sure — what would you like me to write in your note?"
            }
            saveAssistantReply(
                text = reply,
                routingLayer = RoutingLayer.LOCAL_INTENT,
                action = AssistantAction.None,
                offlineOnly = offlineActive
            )
            if (ttsEnabled) speakIfAllowed(reply, language)
            return true
        }

        return false
    }

    private suspend fun ensureSessionMetadataForTurn(role: String, plainHint: String? = null) {
        val sid = _activeSessionId.value
        val now = System.currentTimeMillis()
        val existing = dao.getChatSessionById(sid, currentUserId)
        if (existing == null) {
            val autoTitle = plainHint
                ?.replace(Regex("\\s+"), " ")
                ?.trim()
                ?.take(44)
                ?.ifBlank { "New chat" }
                ?: "New chat"
            dao.upsertChatSession(
                ChatSessionEntity(
                    id = sid,
                    userId = currentUserId,
                    title = autoTitle,
                    isPinned = false,
                    createdAtMillis = now,
                    updatedAtMillis = now
                )
            )
        } else if (role == "user" && existing.title == "New chat" && !plainHint.isNullOrBlank()) {
            val autoTitle = plainHint.replace(Regex("\\s+"), " ").trim().take(44)
            dao.renameChatSession(sid, currentUserId, autoTitle, now)
        } else {
            dao.touchChatSession(sid, currentUserId, now)
        }
    }

    private suspend fun persistConversationTurn(
        role: String,
        routingLayer: String,
        actionType: String,
        encryptedContent: String,
        iv: String,
        offlineOnly: Boolean
    ): String? {
        val sid = _activeSessionId.value
        val msgId = if (!isPreviewMode && syncRepository != null) {
            syncRepository.saveConversationTurn(
                role = role,
                routingLayer = routingLayer,
                actionType = actionType,
                encryptedContent = encryptedContent,
                iv = iv,
                offlineOnly = offlineOnly,
                sessionId = sid
            ).getOrNull()
        } else {
            val id = "msg_${UUID.randomUUID().toString().replace("-", "").take(20)}"
            dao.upsertMessage(
                LocalMessageEntity(
                    id = id,
                    userId = currentUserId,
                    sessionId = sid,
                    role = role,
                    routingLayer = routingLayer,
                    actionType = actionType,
                    encryptedContent = encryptedContent,
                    iv = iv,
                    sourceDevice = previewDeviceLabel,
                    createdAtMillis = System.currentTimeMillis(),
                    syncedToCloud = false
                )
            )
            id
        }

        viewModelScope.launch {
            val plainHint = if (role == "user") {
                runCatching { cryptoVaultFlow.value.decrypt(encryptedContent, iv) }.getOrNull()
            } else null
            runCatching { ensureSessionMetadataForTurn(role, plainHint) }
        }
        return msgId
    }

    private suspend fun persistVaultItem(
        itemType: String,
        titlePreview: String,
        encryptedPayload: String,
        iv: String,
        searchTokens: List<String>,
        workspaceSynced: Boolean,
        offlineOnly: Boolean
    ): String {
        if (!isPreviewMode && syncRepository != null) {
            return syncRepository.saveEncryptedVaultItem(
                itemType = itemType,
                titlePreview = titlePreview,
                encryptedPayload = encryptedPayload,
                iv = iv,
                searchTokens = searchTokens,
                workspaceSynced = workspaceSynced,
                offlineOnly = offlineOnly
            ).getOrElse { "" }
        }
        val itemId = "vault_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        dao.upsertVaultItem(
            LocalVaultEntity(
                id = itemId,
                userId = currentUserId,
                itemType = itemType,
                titlePreview = titlePreview.take(120),
                encryptedPayload = encryptedPayload,
                iv = iv,
                searchTokensJoined = searchTokens.joinToString(","),
                workspaceSynced = workspaceSynced,
                sourceDevice = previewDeviceLabel,
                updatedAtMillis = System.currentTimeMillis(),
                syncedToCloud = false
            )
        )
        return itemId
    }

    private suspend fun persistMemory(
        category: String,
        encryptedPayload: String,
        iv: String,
        searchTokens: List<String>,
        importance: Int,
        offlineOnly: Boolean
    ): String {
        if (!isPreviewMode && syncRepository != null) {
            return syncRepository.saveEncryptedMemory(
                category = category,
                encryptedPayload = encryptedPayload,
                iv = iv,
                searchTokens = searchTokens,
                importance = importance,
                offlineOnly = offlineOnly
            ).getOrElse { "" }
        }
        val memId = "mem_${UUID.randomUUID().toString().replace("-", "").take(20)}"
        dao.upsertMemory(
            LocalMemoryEntity(
                id = memId,
                userId = currentUserId,
                category = category,
                encryptedPayload = encryptedPayload,
                iv = iv,
                searchTokensJoined = searchTokens.joinToString(","),
                sourceDevice = previewDeviceLabel,
                importance = importance.coerceIn(1, 5),
                updatedAtMillis = System.currentTimeMillis(),
                syncedToCloud = false
            )
        )
        return memId
    }

    private val previewDeviceLabel: String
        get() = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL} (Preview)".take(60)

    fun onWorkspaceTokenReceived(token: String) {
        _workspaceAccessToken.value = token
        refreshWorkspaceWithToken(token)
    }

    fun refreshWorkspaceWithToken(token: String) {
        viewModelScope.launch {
            val snap = workspaceRepository.fetchWorkspaceSnapshot(token)
            _workspaceSnapshot.value = snap
            if (snap.lastError != null) {
                _statusBanner.value = snap.lastError
            } else {
                _statusBanner.value = "Synced ${snap.events.size} events, ${snap.emails.size} emails, ${snap.tasks.size} tasks, ${snap.driveSnapshots.size} Drive backup(s)."
            }
        }
    }

    fun buildEncryptedSnapshotJson(): String {
        val vault = cryptoVaultFlow.value
        return VaultArchiveSerializer.createEncryptedSnapshotJson(
            vault = vault,
            vaultItems = vaultItems.value,
            memories = memories.value
        )
    }

    fun exportEncryptedSnapshotToDrive() {
        val token = _workspaceAccessToken.value
        if (token.isNullOrBlank()) {
            _statusBanner.value = "Connect your Google account in Settings -> Accounts & Google to back up to Google Drive."
            return
        }
        viewModelScope.launch {
            _isDriveBackupBusy.value = true
            try {
                val json = buildEncryptedSnapshotJson()
                val stamp = java.text.SimpleDateFormat("yyyyMMdd_HHmm", java.util.Locale.US)
                    .format(java.util.Date())
                val fileName = "maya_backup_$stamp.json"
                val result = workspaceRepository.uploadDriveEncryptedSnapshot(token, fileName, json)
                if (result.success) {
                    val refreshed = workspaceRepository.listDriveSnapshots(token)
                    _workspaceSnapshot.value = _workspaceSnapshot.value.copy(driveSnapshots = refreshed)
                    _statusBanner.value = "Private backup uploaded to Google Drive: ${result.fileName}"
                } else {
                    _statusBanner.value = result.errorMessage ?: "Google Drive backup failed."
                }
            } finally {
                _isDriveBackupBusy.value = false
            }
        }
    }

    fun restoreEncryptedSnapshotFromDrive(fileId: String) {
        val token = _workspaceAccessToken.value
        if (token.isNullOrBlank()) {
            _statusBanner.value = "Connect your Google account first to restore from Google Drive."
            return
        }
        viewModelScope.launch {
            _isDriveBackupBusy.value = true
            try {
                val raw = workspaceRepository.downloadDriveEncryptedSnapshot(token, fileId)
                if (raw.isNullOrBlank()) {
                    _statusBanner.value = "Unable to download backup from Google Drive."
                } else {
                    _statusBanner.value = applyRestoredSnapshotJson(raw)
                }
            } finally {
                _isDriveBackupBusy.value = false
            }
        }
    }

    fun importEncryptedSnapshotFromJson(rawJson: String) {
        viewModelScope.launch {
            _statusBanner.value = applyRestoredSnapshotJson(rawJson)
        }
    }

    suspend fun applyRestoredSnapshotJson(rawJson: String): String {
        val vault = cryptoVaultFlow.value
        return when (val result = VaultArchiveSerializer.restoreEncryptedSnapshot(rawJson, vault)) {
            is SnapshotRestoreResult.Error -> result.message
            is SnapshotRestoreResult.Success -> {
                val offline = isPreviewMode || preferences.value.offlineModeForced || !isOnlineProvider()
                val existingTitles = vaultItems.value.map { it.titlePreview to it.body }.toSet()
                val existingMemories = memories.value.map { it.text }.toSet()
                var restoredNotes = 0
                var restoredMems = 0

                result.data.vaultItems.forEach { item ->
                    if ((item.titlePreview to item.body) !in existingTitles) {
                        val combined = "${item.titlePreview}\n${item.body}".trim()
                        val env = vault.encrypt(combined)
                        persistVaultItem(
                            itemType = item.itemType,
                            titlePreview = item.titlePreview,
                            encryptedPayload = env.ciphertextBase64,
                            iv = env.ivBase64,
                            searchTokens = vault.extractSearchTokens(combined),
                            workspaceSynced = item.workspaceSynced,
                            offlineOnly = offline
                        )
                        restoredNotes++
                    }
                }

                result.data.memories.forEach { mem ->
                    if (mem.text !in existingMemories) {
                        val env = vault.encrypt(mem.text)
                        persistMemory(
                            category = mem.category,
                            encryptedPayload = env.ciphertextBase64,
                            iv = env.ivBase64,
                            searchTokens = vault.extractSearchTokens(mem.text),
                            importance = mem.importance,
                            offlineOnly = offline
                        )
                        restoredMems++
                    }
                }

                "Restored $restoredNotes item(s) and $restoredMems memory item(s) from backup."
            }
        }
    }

    fun toggleTts(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setTtsEnabled(enabled)
            if (!enabled) voiceEngine.stopSpeaking()
        }
    }

    fun setTtsSpeechRate(rate: Float) {
        val clamped = rate.coerceIn(0.6f, 1.8f)
        voiceEngine.setSpeechRate(clamped)
        viewModelScope.launch {
            preferencesRepository.setTtsSpeechRate(clamped)
        }
    }

    fun previewLiveVoice(voice: MayaLiveVoice) {
        selectLiveVoice(voice)
        voiceEngine.previewVoice(
            voice = voice,
            language = preferences.value.assistantLanguage,
            rate = preferences.value.ttsSpeechRate
        )
    }

    fun updateDailyBriefing(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            preferencesRepository.setDailyBriefing(enabled, hour, minute)
            onDailyBriefingChanged(enabled, hour, minute)
            _statusBanner.value = if (enabled) {
                "Daily briefing set for ${QuietHoursHelper.formatHour(hour)}."
            } else {
                "Daily briefing turned off."
            }
        }
    }

    fun updateQuietHours(enabled: Boolean, startHour: Int, endHour: Int) {
        viewModelScope.launch {
            preferencesRepository.setQuietHours(enabled, startHour, endHour)
            _statusBanner.value = if (enabled) {
                "Quiet hours active from ${QuietHoursHelper.formatHour(startHour)} to ${QuietHoursHelper.formatHour(endHour)}."
            } else {
                "Sleep-time quiet hours turned off."
            }
        }
    }

    fun completeOnboarding(
        name: String,
        language: AssistantLanguage,
        runSamplePrompt: Boolean = false
    ) {
        val cleanName = name.trim()
        viewModelScope.launch {
            if (cleanName.isNotBlank()) {
                preferencesRepository.setPreferredUserName(cleanName)
                val offline = isPreviewMode || preferences.value.offlineModeForced || !isOnlineProvider()
                persistNewMemoryNow(
                    fact = "My name is $cleanName",
                    category = "personal",
                    importance = 5,
                    offlineOnly = offline
                )
            }
            preferencesRepository.setAssistantLanguage(language)
            preferencesRepository.setOnboardingCompleted(true)
            if (runSamplePrompt) {
                submitCommand("What time is it?")
            }
        }
    }

    fun openDefaultAssistantSettings() {
        val result = actionExecutor.openDefaultAssistantSettings()
        _statusBanner.value = result.message
    }

    fun triggerDailyBriefingSpoken() {
        submitCommand("Brief me")
    }

    fun startQuickNotePrompt() {
        submitCommand("Save a note")
    }

    fun setAssistantLanguage(language: AssistantLanguage) {
        viewModelScope.launch {
            preferencesRepository.setAssistantLanguage(language)
            _statusBanner.value = when (language) {
                AssistantLanguage.ENGLISH -> "Response language set to English."
                AssistantLanguage.HINDI -> "भाषा हिन्दी पर सेट की गई है।"
                AssistantLanguage.BILINGUAL -> "Bilingual mode active: English & हिन्दी supported."
            }
        }
    }

    fun setThemeMode(mode: com.example.data.local.AppThemeMode) {
        viewModelScope.launch {
            preferencesRepository.setThemeMode(mode)
        }
    }

    fun setAccentColor(accent: com.example.data.local.AccentColorOption) {
        viewModelScope.launch {
            preferencesRepository.setAccentColor(accent)
        }
    }

    fun toggleStrictLocalPrivacy(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setStrictLocalPrivacy(enabled) }
    }

    fun toggleOfflineMode(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setOfflineModeForced(enabled)
            if (!enabled && !isPreviewMode && syncRepository != null && isOnlineProvider()) {
                val flushed = syncRepository.flushPendingSyncQueue()
                if (flushed > 0) _statusBanner.value = "Synced $flushed queued offline item(s) to cloud."
                if (preferences.value.backgroundSyncEnabled) onScheduleImmediateSync()
            }
        }
    }

    fun toggleBiometricVaultLock(enabled: Boolean) {
        _isVaultSessionUnlocked.value = !enabled
        viewModelScope.launch {
            preferencesRepository.setBiometricVaultLock(enabled)
            _statusBanner.value = if (enabled) {
                "Biometric lock enabled."
            } else {
                "Biometric lock turned off."
            }
        }
    }

    fun markVaultUnlocked() {
        _isVaultSessionUnlocked.value = true
    }

    fun lockVaultNow() {
        if (preferences.value.biometricVaultLock) {
            _isVaultSessionUnlocked.value = false
            _statusBanner.value = "Private data locked."
        }
    }

    fun toggleBackgroundSync(enabled: Boolean) {
        viewModelScope.launch {
            preferencesRepository.setBackgroundSyncEnabled(enabled)
            onBackgroundSyncChanged(enabled)
            _statusBanner.value = if (enabled) {
                "Background sync enabled."
            } else {
                "Background sync paused."
            }
        }
    }

    fun updateSyncPassphrase(passphrase: String) {
        viewModelScope.launch {
            preferencesRepository.setSyncPassphrase(passphrase)
            val newFp = CryptoVault(currentUserId, passphrase).keyFingerprint
            if (!isPreviewMode && syncRepository != null) {
                syncRepository.upsertUserProfile(
                    displayName = userDisplayName,
                    email = userEmail,
                    preferredVoiceTts = preferences.value.ttsEnabled,
                    localPrivacyMode = preferences.value.strictLocalPrivacy,
                    offlineSyncEnabled = true,
                    encryptionKeyFingerprint = newFp
                )
            }
            _statusBanner.value = "Sync passphrase updated."
        }
    }

    fun flushOfflineQueueNow() {
        viewModelScope.launch {
            if (isPreviewMode || syncRepository == null) {
                _statusBanner.value = "Items are saved privately on this device. Sign in with Google to sync across devices."
                return@launch
            }
            if (preferences.value.backgroundSyncEnabled) {
                onScheduleImmediateSync()
            }
            val count = syncRepository.flushPendingSyncQueue()
            if (count > 0) {
                preferencesRepository.setLastBackgroundSyncMillis(System.currentTimeMillis())
            }
            _statusBanner.value = if (count > 0) {
                "Synced $count item(s)."
            } else {
                "Everything is up to date."
            }
        }
    }

    private fun buildWorkspaceSummaryText(): String {
        val snap = _workspaceSnapshot.value
        if (!snap.connected) return ""
        return buildString {
            if (snap.events.isNotEmpty()) {
                append("Upcoming Calendar: ")
                append(snap.events.take(3).joinToString("; ") { "${it.summary} (${it.startTime})" })
                append(". ")
            }
            if (snap.emails.isNotEmpty()) {
                append("Recent Gmail: ")
                append(snap.emails.take(3).joinToString("; ") { "${it.subject} from ${it.from}" })
                append(". ")
            }
            if (snap.tasks.isNotEmpty()) {
                append("Tasks: ")
                append(snap.tasks.take(3).joinToString("; ") { it.title })
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        actionExecutor.mediaTools.sessionBridge.stopObserving()
        liveVoiceManager.stopSession()
        voiceEngine.release()
    }

    companion object {
        private const val TAG = "MayaViewModel"
        private const val STOP_TIMEOUT_MS = 5000L
        const val DEFAULT_SESSION_ID = "default"
        const val CATEGORY_CONTACT_NICKNAME = "contact_nickname"
    }
}
