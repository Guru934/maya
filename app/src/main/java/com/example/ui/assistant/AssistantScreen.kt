package com.example.ui.assistant

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognizerIntent
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryStd
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.DoNotDisturbOn
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsPaused
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberDrawerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import com.example.ui.theme.MayaDesignTokens
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.example.R
import com.example.core.errors.FriendlyErrorAction
import com.example.core.intent.AssistantAction
import com.example.core.intent.DeviceContact
import com.example.core.intent.MayaReminder
import com.example.core.intent.RoutingLayer
import com.example.core.intent.ToolCardAttachment
import com.example.core.media.NowPlayingState
import com.example.core.media.YouTubeVideoItem
import com.example.core.voice.LiveSessionUiState
import com.example.core.voice.MayaLiveVoice
import com.example.core.voice.VoiceUiState
import com.example.data.local.AssistantLanguage
import com.example.data.local.UserPrivacyPreferences
import com.example.data.remote.WorkspaceCalendarEvent
import com.example.data.remote.ChatbotRole
import com.example.data.remote.GeminiChatMode
import com.example.data.remote.MayaModelConfig
import com.example.ui.state.AssistantProcessingState
import com.example.ui.state.ChatSessionSummary
import com.example.ui.state.ContactNotFoundPrompt
import com.example.ui.state.ContactPickerPrompt
import com.example.ui.state.DecryptedMessage
import com.example.ui.state.GroundingAttachment
import com.example.ui.state.ReminderFollowUpPrompt
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AssistantScreen(
    messages: List<DecryptedMessage>,
    voiceState: VoiceUiState,
    liveState: LiveSessionUiState = LiveSessionUiState(),
    processingState: AssistantProcessingState,
    preferences: UserPrivacyPreferences,
    statusBanner: String?,
    isPreviewMode: Boolean = false,
    userDisplayName: String = "",
    isOnline: Boolean = true,
    chatMode: GeminiChatMode = GeminiChatMode.GENERAL,
    chatbotRole: ChatbotRole = ChatbotRole.CONCIERGE,
    pendingPermissionAction: AssistantAction? = null,
    pendingConfirmationAction: AssistantAction? = null,
    needsNotificationPermission: Boolean = false,
    onBuildFallbackVoiceIntent: () -> Intent = { Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH) },
    onConsumeVoiceFallback: () -> Unit = {},
    onContactsPermissionResult: (Boolean) -> Unit = {},
    onNotificationPermissionResult: (Boolean) -> Unit = {},
    onConfirmRiskyAction: () -> Unit = {},
    onCancelRiskyAction: () -> Unit = {},
    onSelectChatMode: (GeminiChatMode) -> Unit = {},
    onSelectChatbotRole: (ChatbotRole) -> Unit = {},
    onOpenImageStudio: () -> Unit = {},
    onOpenMapsExplorer: () -> Unit = {},
    onOpenCapabilities: () -> Unit = {},
    onStartLiveVoice: () -> Unit = {},
    onStopLiveVoice: () -> Unit = {},
    onToggleLiveMute: () -> Unit = {},
    onSelectLiveVoice: (MayaLiveVoice) -> Unit = {},
    onStartVoice: () -> Unit,
    onStopVoice: () -> Unit,
    onSendCommand: (String, Bitmap?) -> Unit,
    onExecuteAction: (AssistantAction) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onSelectLanguage: (AssistantLanguage) -> Unit = {},
    onStopGeneration: () -> Unit = {},
    onSpeakMessage: (String) -> Unit = {},
    onStopSpeaking: () -> Unit = {},
    onClearConversation: () -> Unit = {},
    onShowNotice: (String) -> Unit = {},
    onDismissBanner: () -> Unit,
    nextReminder: MayaReminder? = null,
    nextCalendarEvent: WorkspaceCalendarEvent? = null,
    chatSessions: List<ChatSessionSummary> = emptyList(),
    activeSessionId: String = "default",
    chatSearchQuery: String = "",
    contactPickerPrompt: ContactPickerPrompt? = null,
    contactNotFoundPrompt: ContactNotFoundPrompt? = null,
    reminderFollowUpPrompt: ReminderFollowUpPrompt? = null,
    onChatSearchQueryChange: (String) -> Unit = {},
    onNewChat: () -> Unit = {},
    onSelectChatSession: (String) -> Unit = {},
    onRenameChatSession: (String, String) -> Unit = { _, _ -> },
    onTogglePinChatSession: (String) -> Unit = {},
    onDeleteChatSession: (String) -> Unit = {},
    onClearAllChats: () -> Unit = {},
    onPickDisambiguatedContact: (DeviceContact) -> Unit = {},
    onDismissContactPicker: () -> Unit = {},
    onEnterContactPhoneNumber: (String) -> Unit = {},
    onOpenContactFallbackApp: () -> Unit = {},
    onDismissContactNotFound: () -> Unit = {},
    onRescheduleFollowUpReminder: (String) -> Unit = {},
    onDeleteFollowUpReminder: (String) -> Unit = {},
    onDismissReminderFollowUp: () -> Unit = {},
    onRetryFailedCommand: () -> Unit = {},
    onOpenRemindersTab: () -> Unit = {},
    onOpenWorkspace: () -> Unit = {},
    onStartCarMode: () -> Unit = {},
    onToggleLiveCarMode: (Boolean) -> Unit = {},
    onToggleLiveKeepScreenOn: (Boolean) -> Unit = {},
    onSetLiveCameraStreaming: (Boolean) -> Unit = {},
    onSendLiveVideoFrame: (ByteArray) -> Unit = {},
    smartModeEnabled: Boolean = false,
    smartModeUsedToday: Int = 0,
    onToggleSmartMode: () -> Unit = {},
    nowPlaying: NowPlayingState = NowPlayingState(),
    onMiniPlayerControl: (String) -> Unit = {},
    onPlayYouTubeCardVideo: (YouTubeVideoItem, Boolean) -> Unit = { _, _ -> },
    onNextYouTubeCardResult: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val drawerScope = rememberCoroutineScope()
    var inputText by remember { mutableStateOf("") }
    var attachedBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var permissionTip by remember { mutableStateOf<String?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showToolsSheet by remember { mutableStateOf(false) }
    var showMicRationaleDialog by remember { mutableStateOf(false) }
    var showCameraRationaleDialog by remember { mutableStateOf(false) }
    var pendingMicModeIsLive by remember { mutableStateOf(true) }
    var pendingMicStartInCarMode by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val isLiveActive = liveState.isLive || liveState.isConnecting || liveState.isReconnecting
    val isGenerating = processingState is AssistantProcessingState.ThinkingGemini ||
        processingState is AssistantProcessingState.ProcessingLocal ||
        processingState is AssistantProcessingState.StreamingChat ||
        processingState is AssistantProcessingState.StreamingVision
    val isHindiUi = preferences.assistantLanguage == AssistantLanguage.HINDI
    val hasActiveConversation = messages.isNotEmpty() || processingState !is AssistantProcessingState.Idle
    val effectiveOnline = isOnline && !preferences.offlineModeForced

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionTip = null
            when {
                pendingMicStartInCarMode -> {
                    pendingMicStartInCarMode = false
                    onStartCarMode()
                }
                pendingMicModeIsLive -> onStartLiveVoice()
                else -> onStartVoice()
            }
        } else {
            pendingMicStartInCarMode = false
            permissionTip = context.getString(R.string.permission_mic_rationale)
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            permissionTip = null
            onSetLiveCameraStreaming(true)
        } else {
            permissionTip = context.getString(R.string.permission_camera_rationale)
        }
    }

    val contactsPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val contactsGranted = grants[Manifest.permission.READ_CONTACTS] == true ||
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.READ_CONTACTS
            ) == PackageManager.PERMISSION_GRANTED
        onContactsPermissionResult(contactsGranted)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onNotificationPermissionResult(granted)
    }

    val systemVoiceLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val matches = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
            val spoken = matches?.firstOrNull()?.trim()
            if (!spoken.isNullOrBlank()) {
                onSendCommand(spoken, null)
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            attachedBitmap = loadScaledBitmap(context, uri)
        }
    }

    LaunchedEffect(voiceState.needsSystemRecognizerFallback) {
        if (voiceState.needsSystemRecognizerFallback) {
            onConsumeVoiceFallback()
            runCatching {
                systemVoiceLauncher.launch(onBuildFallbackVoiceIntent())
            }.onFailure {
                permissionTip = "Voice recognition isn't available on this device. You can type below."
            }
        }
    }

    LaunchedEffect(messages.size, processingState) {
        val lastItemIndex = when {
            isGenerating -> messages.size
            messages.isNotEmpty() -> messages.lastIndex
            else -> -1
        }
        if (lastItemIndex >= 0) {
            listState.animateScrollToItem(lastItemIndex)
        }
    }

    fun triggerLiveVoiceOrb() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (voiceState.isSpeaking) onStopSpeaking()
        if (voiceState.isListening) onStopVoice()
        if (isLiveActive) {
            onStopLiveVoice()
            return
        }
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            onStartLiveVoice()
        } else {
            pendingMicModeIsLive = true
            pendingMicStartInCarMode = false
            showMicRationaleDialog = true
        }
    }

    fun triggerCarMode() {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        if (voiceState.isSpeaking) onStopSpeaking()
        if (voiceState.isListening) onStopVoice()
        if (isLiveActive) {
            onToggleLiveCarMode(true)
            return
        }
        val hasMic = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasMic) {
            onStartCarMode()
        } else {
            pendingMicModeIsLive = true
            pendingMicStartInCarMode = true
            showMicRationaleDialog = true
        }
    }

    fun triggerShowMayaCamera() {
        if (liveState.isCameraStreaming) {
            onSetLiveCameraStreaming(false)
            return
        }
        val hasCamera = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (hasCamera) {
            onSetLiveCameraStreaming(true)
        } else {
            showCameraRationaleDialog = true
        }
    }

    fun triggerQuickVoice() {
        if (isLiveActive) onStopLiveVoice()
        if (voiceState.isSpeaking) onStopSpeaking()
        if (voiceState.isListening) {
            onStopVoice()
        } else {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                onStartVoice()
            } else {
                pendingMicModeIsLive = false
                pendingMicStartInCarMode = false
                showMicRationaleDialog = true
            }
        }
    }

    fun submitTypedMessage() {
        val txt = inputText.trim()
        val bmp = attachedBitmap
        if (txt.isBlank() && bmp == null) return
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        inputText = ""
        attachedBitmap = null
        onSendCommand(txt, bmp)
    }

    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = !isLiveActive,
        drawerContent = {
            ChatHistoryDrawerContent(
                sessions = chatSessions,
                activeSessionId = activeSessionId,
                searchQuery = chatSearchQuery,
                onSearchQueryChange = onChatSearchQueryChange,
                onNewChat = {
                    onNewChat()
                    drawerScope.launch { drawerState.close() }
                },
                onSelectSession = { id ->
                    onSelectChatSession(id)
                    drawerScope.launch { drawerState.close() }
                },
                onRenameSession = onRenameChatSession,
                onTogglePinSession = onTogglePinChatSession,
                onDeleteSession = onDeleteChatSession,
                onClearAllChats = {
                    onClearAllChats()
                    drawerScope.launch { drawerState.close() }
                }
            )
        }
    ) {
    AnimatedMayaBackground(
        modifier = Modifier
            .fillMaxSize()
            .imePadding()
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .padding(horizontal = MayaDesignTokens.Space16)
        ) {
        // Calm, uncluttered top bar: History Drawer | "Maya" + online dot | EN/हिं/Both + Menu
        MayaTopBar(
            isOnline = effectiveOnline,
            selectedLanguage = preferences.assistantLanguage,
            onOpenHistory = { drawerScope.launch { drawerState.open() } },
            onSelectLanguage = onSelectLanguage,
            onOpenMenu = { showToolsSheet = true }
        )

        // Compact mini-player bar at top of chat while music/video is active
        AnimatedVisibility(visible = !isLiveActive && nowPlaying.isActive) {
            ChatMiniPlayerCard(
                nowPlaying = nowPlaying,
                onTogglePlayPause = {
                    onMiniPlayerControl(if (nowPlaying.isPlaying) "pause" else "play")
                },
                onNext = { onMiniPlayerControl("next") }
            )
        }

        // Subtle dismissible notice banner (only when needed)
        val activeNotice = permissionTip ?: liveState.lastError ?: voiceState.lastError ?: statusBanner
        AnimatedVisibility(visible = !activeNotice.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = MayaDesignTokens.Space8)
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = activeNotice.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            permissionTip = null
                            onDismissBanner()
                        },
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss message",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        // Main Stage: Full-screen Live Voice, Greeting + Suggestions, or Conversation Feed
        AnimatedContent(
            targetState = when {
                isLiveActive -> StageMode.LIVE
                hasActiveConversation -> StageMode.CHAT
                else -> StageMode.GREETING
            },
            transitionSpec = {
                (fadeIn(tween(240)) + slideInVertically(tween(240)) { it / 18 }) togetherWith
                    (fadeOut(tween(160)) + slideOutVertically(tween(160)) { -it / 24 })
            },
            label = "maya_main_stage",
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
        ) { stage ->
            when (stage) {
                StageMode.LIVE -> {
                    MayaLiveCallStage(
                        liveState = liveState,
                        isHindiUi = isHindiUi,
                        onToggleMute = onToggleLiveMute,
                        onEndLive = onStopLiveVoice,
                        onOpenTools = { showToolsSheet = true },
                        onToggleCarMode = onToggleLiveCarMode,
                        onToggleKeepScreenOn = onToggleLiveKeepScreenOn,
                        onToggleCamera = ::triggerShowMayaCamera,
                        onStopCamera = { onSetLiveCameraStreaming(false) },
                        onSendVideoFrame = onSendLiveVideoFrame,
                        onCopyCaptionLine = { line ->
                            clipboard.setText(AnnotatedString(line))
                            onShowNotice(context.getString(R.string.copied_to_clipboard))
                        }
                    )
                }

                StageMode.GREETING -> {
                    MayaGreetingStage(
                        userDisplayName = userDisplayName,
                        isHindiUi = isHindiUi,
                        nextReminder = nextReminder,
                        nextCalendarEvent = nextCalendarEvent,
                        onTapTimeOrDate = { onSendCommand("What time is it?", null) },
                        onTapBattery = { onSendCommand("What's my battery?", null) },
                        onTapReminder = onOpenRemindersTab,
                        onTapCalendar = onOpenWorkspace,
                        onChipClick = { prompt ->
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSendCommand(prompt, null)
                        }
                    )
                }

                StageMode.CHAT -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("assistant_messages_list"),
                        verticalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space8),
                        contentPadding = PaddingValues(vertical = MayaDesignTokens.Space8)
                    ) {
                        itemsIndexed(messages, key = { _, msg -> msg.id }) { index, msg ->
                            val prev = messages.getOrNull(index - 1)
                            val next = messages.getOrNull(index + 1)
                            val showTimeGroupHeader = prev == null ||
                                (msg.createdAtMillis - prev.createdAtMillis) > 15 * 60_000L
                            val groupedWithPrevious = prev != null &&
                                !showTimeGroupHeader &&
                                prev.role == msg.role &&
                                (msg.createdAtMillis - prev.createdAtMillis) <= 5 * 60_000L
                            val groupedWithNext = next != null &&
                                next.role == msg.role &&
                                (next.createdAtMillis - msg.createdAtMillis) <= 5 * 60_000L

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .animateItem()
                            ) {
                                if (showTimeGroupHeader) {
                                    ChatTimeGroupHeader(
                                        timestampMillis = msg.createdAtMillis,
                                        tagIndex = index
                                    )
                                }
                                MessageBubble(
                                    message = msg,
                                    isSpeaking = voiceState.isSpeaking,
                                    groupedWithPrevious = groupedWithPrevious,
                                    groupedWithNext = groupedWithNext,
                                    onExecuteAction = onExecuteAction,
                                    onOpenMapsExplorer = onOpenMapsExplorer,
                                    onCopyText = { textToCopy ->
                                        clipboard.setText(AnnotatedString(textToCopy))
                                        onShowNotice(context.getString(R.string.copied_to_clipboard))
                                    },
                                    onCodeCopied = onShowNotice,
                                    onSpeakText = { textToRead ->
                                        if (voiceState.isSpeaking) {
                                            onStopSpeaking()
                                        } else {
                                            onSpeakMessage(textToRead)
                                        }
                                    },
                                    onPlayYouTubeCardVideo = onPlayYouTubeCardVideo,
                                    onNextYouTubeCardResult = { onNextYouTubeCardResult(msg.id) }
                                )
                            }
                        }

                        when (processingState) {
                            is AssistantProcessingState.ProcessingLocal,
                            is AssistantProcessingState.ThinkingGemini -> {
                                item(key = "maya_typing_indicator") {
                                    MayaTypingDotsBubble(onStop = onStopGeneration)
                                }
                            }
                            is AssistantProcessingState.StreamingChat -> {
                                item(key = "streaming_chat") {
                                    MessageBubble(
                                        message = DecryptedMessage(
                                            id = "streaming_chat",
                                            role = "assistant",
                                            text = processingState.partialText.ifBlank { stringResource(R.string.thinking_now) },
                                            routingLayer = RoutingLayer.GEMINI_CLOUD,
                                            actionType = "NONE",
                                            sourceDevice = "",
                                            createdAtMillis = System.currentTimeMillis(),
                                            syncedToCloud = false
                                        ),
                                        isStreaming = true,
                                        onExecuteAction = {},
                                        onOpenMapsExplorer = onOpenMapsExplorer,
                                        onStopStreaming = onStopGeneration
                                    )
                                }
                            }
                            is AssistantProcessingState.StreamingVision -> {
                                item(key = "streaming_vision") {
                                    MessageBubble(
                                        message = DecryptedMessage(
                                            id = "streaming_vision",
                                            role = "assistant",
                                            text = processingState.partialText.ifBlank { "Looking at your photo…" },
                                            routingLayer = RoutingLayer.GEMINI_CLOUD,
                                            actionType = "NONE",
                                            sourceDevice = "",
                                            createdAtMillis = System.currentTimeMillis(),
                                            syncedToCloud = false
                                        ),
                                        isStreaming = true,
                                        onExecuteAction = {},
                                        onOpenMapsExplorer = onOpenMapsExplorer,
                                        onStopStreaming = onStopGeneration
                                    )
                                }
                            }
                            is AssistantProcessingState.Error -> {
                                item(key = "processing_error") {
                                    val friendly = processingState.friendlyError
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = RoundedCornerShape(18.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("friendly_error_card")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.ErrorOutline,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.error,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Text(
                                                    text = friendly?.title ?: "Something went wrong",
                                                    color = MaterialTheme.colorScheme.error,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                            }
                                            Text(
                                                text = friendly?.message ?: processingState.message,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                style = MaterialTheme.typography.bodyMedium
                                            )
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                Button(
                                                    onClick = {
                                                        when (friendly?.action) {
                                                            FriendlyErrorAction.OPEN_PERMISSIONS -> {
                                                                runCatching {
                                                                    context.startActivity(
                                                                        Intent(
                                                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                                                            Uri.parse("package:${context.packageName}")
                                                                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                    )
                                                                }
                                                            }
                                                            FriendlyErrorAction.OPEN_WIFI_SETTINGS -> {
                                                                runCatching {
                                                                    context.startActivity(
                                                                        Intent(Settings.ACTION_WIFI_SETTINGS)
                                                                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                                    )
                                                                }
                                                            }
                                                            else -> onRetryFailedCommand()
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .minimumInteractiveComponentSize()
                                                        .testTag("friendly_error_retry_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Refresh,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Text(friendly?.actionLabel ?: "Retry")
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            else -> {}
                        }
                    }
                }
            }
        }

        // Quick Voice Listening / Speaking status strip (when not in Live full-screen)
        AnimatedVisibility(visible = !isLiveActive && (voiceState.isListening || voiceState.isSpeaking)) {
            QuickVoiceStatusStrip(
                voiceState = voiceState,
                isHindiUi = isHindiUi,
                onStopListening = onStopVoice,
                onStopSpeaking = onStopSpeaking
            )
        }

        // Attached Photo Preview for Vision
        AnimatedVisibility(visible = !isLiveActive && attachedBitmap != null) {
            attachedBitmap?.let { bmp ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                            RoundedCornerShape(16.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Selected photo attachment",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = "Photo attached — ask Maya about it",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { attachedBitmap = null }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Remove photo"
                            )
                        }
                    }
                }
            }
        }

        // Multi-Contact Disambiguation Picker ("Which Rohit?")
        AnimatedVisibility(visible = !isLiveActive && contactPickerPrompt != null) {
            contactPickerPrompt?.let { prompt ->
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            RoundedCornerShape(18.dp)
                        )
                        .testTag("contact_picker_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = if (isHindiUi) "कौन से ${prompt.query}?" else "Which ${prompt.query}?",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            TextButton(onClick = onDismissContactPicker) {
                                Text(stringResource(R.string.cancel_action))
                            }
                        }
                        prompt.matches.take(5).forEachIndexed { idx, contact ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onPickDisambiguatedContact(contact)
                                    }
                                    .minimumInteractiveComponentSize()
                                    .testTag("contact_pick_$idx")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Person,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = contact.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = contact.phoneNumber,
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
        }

        // Contact Not Found Card (Search by number or Open Dialer / Messages / WhatsApp)
        AnimatedVisibility(visible = !isLiveActive && contactNotFoundPrompt != null) {
            contactNotFoundPrompt?.let { prompt ->
                var numberDraft by remember(prompt.query) { mutableStateOf("") }
                val fallbackButtonLabel = when (prompt.action) {
                    is AssistantAction.SendSms -> "Open Messages"
                    is AssistantAction.WhatsAppMessage -> "Open WhatsApp"
                    else -> "Open dialer"
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.5f),
                            RoundedCornerShape(18.dp)
                        )
                        .testTag("contact_not_found_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Couldn't find \"${prompt.query}\"",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onDismissContactNotFound) {
                                Text(stringResource(R.string.cancel_action))
                            }
                        }
                        OutlinedTextField(
                            value = numberDraft,
                            onValueChange = { numberDraft = it },
                            label = { Text("Search by number") },
                            placeholder = { Text("Enter phone number") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("contact_not_found_number_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenContactFallbackApp,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("contact_not_found_open_app")
                            ) {
                                Text(fallbackButtonLabel, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Button(
                                onClick = { onEnterContactPhoneNumber(numberDraft) },
                                enabled = numberDraft.isNotBlank(),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .minimumInteractiveComponentSize()
                                    .testTag("contact_not_found_submit_number")
                            ) {
                                Text("Use number", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // Smart 3-Snooze Reminder Follow-Up Card
        AnimatedVisibility(visible = !isLiveActive && reminderFollowUpPrompt != null) {
            reminderFollowUpPrompt?.let { prompt ->
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
                            RoundedCornerShape(18.dp)
                        )
                        .testTag("reminder_followup_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsPaused,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "You snoozed \"${prompt.title}\" ${prompt.snoozeCount} times. Reschedule for later or delete it?",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = onDismissReminderFollowUp) {
                                Text("Keep")
                            }
                            TextButton(
                                onClick = { onDeleteFollowUpReminder(prompt.reminderId) },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("followup_delete_button")
                            ) {
                                Text("Delete", color = MaterialTheme.colorScheme.error)
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Button(
                                onClick = { onRescheduleFollowUpReminder(prompt.reminderId) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("followup_reschedule_button")
                            ) {
                                Text("Reschedule (+3h)")
                            }
                        }
                    }
                }
            }
        }

        // Risky Action Confirmation Bar (Call / SMS / WhatsApp / Email)
        AnimatedVisibility(visible = !isLiveActive && pendingConfirmationAction != null) {
            pendingConfirmationAction?.let { action ->
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp)
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            RoundedCornerShape(16.dp)
                        )
                        .testTag("risky_action_confirm_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = action.confirmationPrompt(isHindiUi),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(
                                onClick = onCancelRiskyAction,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("cancel_risky_action_button")
                            ) {
                                Text(
                                    text = if (isHindiUi) "नहीं" else "Cancel",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onConfirmRiskyAction()
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("confirm_risky_action_button")
                            ) {
                                Text(text = if (isHindiUi) "हाँ" else "Confirm")
                            }
                        }
                    }
                }
            }
        }

        // Gemini-style Bottom Input Bar (hidden only while Live Voice full-screen stage is active)
        if (!isLiveActive) {
            if (smartModeEnabled) {
                val warnLimit = smartModeUsedToday >= MayaModelConfig.SMART_MODE_WARN_AT
                Surface(
                    color = if (warnLimit) {
                        MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .padding(bottom = 4.dp)
                        .testTag("smart_mode_active_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Psychology,
                            contentDescription = null,
                            tint = if (warnLimit) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(
                                R.string.smart_mode_active_banner,
                                smartModeUsedToday,
                                MayaModelConfig.SMART_MODE_DAILY_LIMIT
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = if (warnLimit) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            MayaGeminiInputBar(
                inputText = inputText,
                isHindiUi = isHindiUi,
                hasAttachment = attachedBitmap != null,
                isGenerating = isGenerating,
                isQuickListening = voiceState.isListening,
                voiceRmsDb = voiceState.rmsDb,
                smartModeEnabled = smartModeEnabled,
                smartModeUsedToday = smartModeUsedToday,
                onInputChange = { inputText = it },
                onPickPhoto = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onToggleSmartMode = onToggleSmartMode,
                onSend = ::submitTypedMessage,
                onStopGeneration = onStopGeneration,
                onMicTapLive = ::triggerLiveVoiceOrb,
                onMicHoldQuick = ::triggerQuickVoice
            )
        }
        }
        }
    }
    }

    // Menu Bottom Sheet
    if (showToolsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showToolsSheet = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            MayaToolsSheetContent(
                chatMode = chatMode,
                chatbotRole = chatbotRole,
                selectedLiveVoice = liveState.selectedVoice,
                ttsEnabled = preferences.ttsEnabled,
                hasMessages = messages.isNotEmpty(),
                onSelectLiveVoice = { voice ->
                    onSelectLiveVoice(voice)
                    showToolsSheet = false
                },
                onSelectChatMode = { mode ->
                    onSelectChatMode(mode)
                    showToolsSheet = false
                },
                onSelectChatbotRole = { role ->
                    onSelectChatbotRole(role)
                },
                onToggleTts = onToggleTts,
                onOpenImageStudio = {
                    showToolsSheet = false
                    onOpenImageStudio()
                },
                onOpenMapsExplorer = {
                    showToolsSheet = false
                    onOpenMapsExplorer()
                },
                onOpenCapabilities = {
                    showToolsSheet = false
                    onOpenCapabilities()
                },
                onOpenCarMode = {
                    showToolsSheet = false
                    triggerCarMode()
                },
                onRequestClearChat = {
                    showToolsSheet = false
                    showClearDialog = true
                }
            )
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(R.string.clear_chat_title)) },
            text = { Text(stringResource(R.string.clear_chat_message)) },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearConversation()
                    },
                    modifier = Modifier.testTag("confirm_clear_chat_button")
                ) {
                    Text(stringResource(R.string.clear_chat_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.cancel_action))
                }
            }
        )
    }

    // Smooth just-in-time friendly rationale for Microphone
    if (showMicRationaleDialog) {
        AlertDialog(
            onDismissRequest = {
                showMicRationaleDialog = false
                pendingMicStartInCarMode = false
            },
            title = { Text(stringResource(R.string.permission_mic_title)) },
            text = { Text(stringResource(R.string.permission_mic_rationale)) },
            confirmButton = {
                Button(
                    onClick = {
                        showMicRationaleDialog = false
                        micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
                    modifier = Modifier.testTag("allow_mic_rationale_button")
                ) {
                    Text(stringResource(R.string.permission_allow_action))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showMicRationaleDialog = false
                    pendingMicStartInCarMode = false
                }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    }

    // Smooth just-in-time friendly rationale for Camera ("Show Maya")
    if (showCameraRationaleDialog) {
        AlertDialog(
            onDismissRequest = { showCameraRationaleDialog = false },
            title = { Text(stringResource(R.string.permission_camera_title)) },
            text = { Text(stringResource(R.string.permission_camera_rationale)) },
            confirmButton = {
                Button(
                    onClick = {
                        showCameraRationaleDialog = false
                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                    },
                    modifier = Modifier.testTag("allow_camera_rationale_button")
                ) {
                    Text(stringResource(R.string.permission_allow_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { showCameraRationaleDialog = false }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    }

    // Smooth just-in-time friendly rationale for Contacts & Phone (only when first needed)
    if (pendingPermissionAction != null) {
        AlertDialog(
            onDismissRequest = { onContactsPermissionResult(false) },
            title = { Text(stringResource(R.string.permission_contacts_title)) },
            text = { Text(stringResource(R.string.permission_contacts_rationale)) },
            confirmButton = {
                Button(
                    onClick = {
                        contactsPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.READ_CONTACTS,
                                Manifest.permission.CALL_PHONE
                            )
                        )
                    },
                    modifier = Modifier.testTag("allow_contacts_rationale_button")
                ) {
                    Text(stringResource(R.string.permission_allow_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { onContactsPermissionResult(false) }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    }
}

private enum class StageMode { LIVE, GREETING, CHAT }

@Composable
private fun MayaTopBar(
    isOnline: Boolean,
    selectedLanguage: AssistantLanguage,
    onOpenHistory: () -> Unit,
    onSelectLanguage: (AssistantLanguage) -> Unit,
    onOpenMenu: () -> Unit
) {
    val onlineLabel = stringResource(
        if (isOnline) R.string.a11y_online_status else R.string.a11y_offline_status
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MayaDesignTokens.Space8, bottom = MayaDesignTokens.Space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space4),
            modifier = Modifier.weight(1f)
        ) {
            IconButton(
                onClick = onOpenHistory,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("open_history_drawer_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Menu,
                    contentDescription = stringResource(R.string.chat_history_title),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(
                        if (isOnline) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    )
                    .semantics { contentDescription = onlineLabel }
                    .testTag("maya_online_dot")
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() }
            )
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            LanguageQuickSwitcher(
                selected = selectedLanguage,
                onSelect = onSelectLanguage
            )
            IconButton(
                onClick = onOpenMenu,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("open_tools_sheet_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.MoreVert,
                    contentDescription = stringResource(R.string.open_tools_sheet),
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }
        }
    }
}

@Composable
private fun MayaGreetingStage(
    userDisplayName: String,
    isHindiUi: Boolean,
    nextReminder: MayaReminder?,
    nextCalendarEvent: WorkspaceCalendarEvent?,
    onTapTimeOrDate: () -> Unit,
    onTapBattery: () -> Unit,
    onTapReminder: () -> Unit,
    onTapCalendar: () -> Unit,
    onChipClick: (String) -> Unit
) {
    val firstName = remember(userDisplayName) {
        val cleaned = userDisplayName.trim()
        if (cleaned.isBlank() || cleaned.equals("Test User", ignoreCase = true) || cleaned.equals("Maya User", ignoreCase = true)) {
            ""
        } else {
            cleaned.substringBefore(" ")
        }
    }
    val greeting = remember(firstName, isHindiUi) {
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        if (isHindiUi) {
            val base = when (hour) {
                in 5..11 -> "शुभ प्रभात"
                in 12..16 -> "नमस्ते"
                else -> "शुभ संध्या"
            }
            if (firstName.isNotBlank()) "$base, $firstName" else base
        } else {
            val base = when (hour) {
                in 5..11 -> "Good morning"
                in 12..16 -> "Good afternoon"
                else -> "Good evening"
            }
            if (firstName.isNotBlank()) "$base, $firstName" else base
        }
    }

    val chipReminder = stringResource(R.string.chip_set_reminder)
    val chipMyDay = stringResource(R.string.chip_whats_on_my_day)
    val chipRemember = stringResource(R.string.chip_remember_something)
    val chipCall = stringResource(R.string.chip_call_someone)

    val infinite = rememberInfiniteTransition(label = "greeting_orb")
    val glow by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow"
    )
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Live-updating compact "Today" card (collapses once conversation starts)
        HomeTodayCard(
            nextReminder = nextReminder,
            nextCalendarEvent = nextCalendarEvent,
            onTapTimeOrDate = onTapTimeOrDate,
            onTapBattery = onTapBattery,
            onTapReminder = onTapReminder,
            onTapCalendar = onTapCalendar
        )

        Spacer(modifier = Modifier.height(4.dp))

        // Subtle Ambient Orb Emblem
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(72.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension / 2f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.36f),
                            secondary.copy(alpha = 0.14f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = r * glow
                    ),
                    radius = r * glow,
                    center = center
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = CircleShape,
                modifier = Modifier
                    .size(46.dp)
                    .border(1.dp, primary.copy(alpha = 0.55f), CircleShape)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        Text(
            text = greeting,
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center,
            modifier = Modifier.testTag("home_greeting_title")
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = if (isHindiUi) "मैं आज आपकी क्या मदद कर सकती हूँ?" else "How can I help you today?",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(28.dp))

        // 4 Working Suggestion Chips in a tidy 2x2 grid
        Column(
            modifier = Modifier.widthIn(max = 520.dp).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SuggestionChipCard(
                    icon = Icons.Rounded.NotificationsActive,
                    label = chipReminder,
                    onClick = { onChipClick(chipReminder) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chip_set_reminder")
                )
                SuggestionChipCard(
                    icon = Icons.Rounded.CalendarToday,
                    label = chipMyDay,
                    onClick = { onChipClick(chipMyDay) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chip_whats_on_my_day")
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SuggestionChipCard(
                    icon = Icons.Rounded.Psychology,
                    label = chipRemember,
                    onClick = { onChipClick(chipRemember) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chip_remember_something")
                )
                SuggestionChipCard(
                    icon = Icons.Rounded.Call,
                    label = chipCall,
                    onClick = { onChipClick(chipCall) },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chip_call_someone")
                )
            }
        }
    }
}

@Composable
private fun SuggestionChipCard(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MayaGeminiInputBar(
    inputText: String,
    isHindiUi: Boolean,
    hasAttachment: Boolean,
    isGenerating: Boolean,
    isQuickListening: Boolean,
    voiceRmsDb: Float = 0f,
    smartModeEnabled: Boolean = false,
    smartModeUsedToday: Int = 0,
    onInputChange: (String) -> Unit,
    onPickPhoto: () -> Unit,
    onToggleSmartMode: () -> Unit = {},
    onSend: () -> Unit,
    onStopGeneration: () -> Unit,
    onMicTapLive: () -> Unit,
    onMicHoldQuick: () -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val hint = stringResource(if (isHindiUi) R.string.assistant_prompt_hint_hi else R.string.assistant_prompt_hint)
    val micDescription = stringResource(R.string.tap_to_speak)
    val smartModeCd = stringResource(R.string.smart_mode_cd)

    val infinite = rememberInfiniteTransition(label = "mic_pulse")
    val pulse by infinite.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    val rmsBoost = (voiceRmsDb.coerceIn(0f, 12f) / 12f) * 0.22f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MayaDesignTokens.Space8, bottom = MayaDesignTokens.Space8),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space8)
    ) {
        // Gemini-style rounded input pill with Camera/Photo + Text field
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(28.dp),
            modifier = Modifier
                .weight(1f)
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                    RoundedCornerShape(28.dp)
                )
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp, end = 14.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onPickPhoto,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("photo_picker_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhotoCamera,
                        contentDescription = stringResource(R.string.attach_photo),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = hint,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = onInputChange,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 4,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onSend() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("command_input_field")
                    )
                }
            }
        }

        // Smart mode toggle button right next to Send / Mic (uses Gemini 3.8 Flash for hard questions only)
        Surface(
            color = if (smartModeEnabled) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
            },
            shape = CircleShape,
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .border(
                    width = if (smartModeEnabled) 1.5.dp else 1.dp,
                    color = if (smartModeEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)
                    },
                    shape = CircleShape
                )
                .minimumInteractiveComponentSize()
                .semantics {
                    selected = smartModeEnabled
                    contentDescription = "$smartModeCd, $smartModeUsedToday of ${MayaModelConfig.SMART_MODE_DAILY_LIMIT} used today"
                }
                .clickable(role = Role.Switch) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggleSmartMode()
                }
                .testTag("smart_mode_toggle_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    tint = if (smartModeEnabled) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.size(22.dp)
                )
            }
        }

        // Right primary action: Stop | Send | Big Mic (Tap = Live, Hold = Quick Tap)
        when {
            isGenerating -> {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .minimumInteractiveComponentSize()
                        .clickable(role = Role.Button, onClick = onStopGeneration)
                        .testTag("stop_generating_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Stop,
                            contentDescription = stringResource(R.string.stop_generating),
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
            inputText.isNotBlank() || hasAttachment -> {
                Surface(
                    color = MaterialTheme.colorScheme.primary,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(54.dp)
                        .clip(CircleShape)
                        .minimumInteractiveComponentSize()
                        .clickable(role = Role.Button, onClick = onSend)
                        .testTag("send_command_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Send,
                            contentDescription = stringResource(R.string.send_command),
                            tint = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }
            else -> {
                val primary = MaterialTheme.colorScheme.primary
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(58.dp)
                ) {
                    if (isQuickListening) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = primary.copy(alpha = 0.24f + rmsBoost * 0.5f),
                                radius = (size.minDimension / 2f) * (pulse + rmsBoost)
                            )
                        }
                    }
                    Surface(
                        color = primary,
                        shape = CircleShape,
                        shadowElevation = 6.dp,
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .minimumInteractiveComponentSize()
                            .semantics { contentDescription = micDescription }
                            .combinedClickable(
                                role = Role.Button,
                                onClick = onMicTapLive,
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onMicHoldQuick()
                                }
                            )
                            .testTag("voice_orb_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isQuickListening) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickVoiceStatusStrip(
    voiceState: VoiceUiState,
    isHindiUi: Boolean,
    onStopListening: () -> Unit,
    onStopSpeaking: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = when {
                    voiceState.partialTranscript.isNotBlank() -> "\"${voiceState.partialTranscript}\""
                    voiceState.isListening -> stringResource(
                        if (isHindiUi) R.string.listening_now_hi else R.string.listening_now
                    )
                    else -> stringResource(R.string.speaking_now)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 2,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            TextButton(
                onClick = if (voiceState.isListening) onStopListening else onStopSpeaking,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("stop_speaking_chip")
            ) {
                Text(
                    text = stringResource(R.string.stop_speaking),
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
private fun ChatTimeGroupHeader(
    timestampMillis: Long,
    tagIndex: Int
) {
    val label = remember(timestampMillis) { formatChatGroupHeader(timestampMillis) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = MayaDesignTokens.Space8, bottom = MayaDesignTokens.Space8)
            .testTag("chat_time_group_$tagIndex"),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f),
            shape = RoundedCornerShape(999.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun MayaTypingDotsBubble(
    onStop: () -> Unit
) {
    val thinkingA11y = stringResource(R.string.a11y_maya_thinking)
    val infinite = rememberInfiniteTransition(label = "typing_dots")
    val dot1 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(460, delayMillis = 0, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d1"
    )
    val dot2 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(460, delayMillis = 150, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d2"
    )
    val dot3 by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(460, delayMillis = 300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "d3"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = thinkingA11y }
            .testTag("maya_typing_indicator"),
        horizontalArrangement = Arrangement.Start
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp),
            modifier = Modifier.border(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomEnd = 20.dp, bottomStart = 6.dp)
            )
        ) {
            Row(
                modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(dot1, dot2, dot3).forEach { wave ->
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                translationY = -wave * 6f
                                alpha = 0.35f + wave * 0.65f
                            }
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                TextButton(
                    onClick = onStop,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Text(
                        text = stringResource(R.string.stop_generating),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: DecryptedMessage,
    isSpeaking: Boolean = false,
    isStreaming: Boolean = false,
    groupedWithPrevious: Boolean = false,
    groupedWithNext: Boolean = false,
    onExecuteAction: (AssistantAction) -> Unit,
    onOpenMapsExplorer: () -> Unit = {},
    onCopyText: (String) -> Unit = {},
    onCodeCopied: (String) -> Unit = {},
    onSpeakText: (String) -> Unit = {},
    onStopStreaming: () -> Unit = {},
    onPlayYouTubeCardVideo: (YouTubeVideoItem, Boolean) -> Unit = { _, _ -> },
    onNextYouTubeCardResult: () -> Unit = {}
) {
    val context = LocalContext.current
    val isUser = message.role == "user"
    val timeLabel = remember(message.createdAtMillis) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(message.createdAtMillis))
    }

    // Smooth appear animation for newly rendered messages
    val appearProgress = remember(message.id) { Animatable(0f) }
    LaunchedEffect(message.id) {
        appearProgress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing)
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = if (groupedWithPrevious) 0.dp else MayaDesignTokens.Space4)
            .graphicsLayer {
                alpha = 0.25f + 0.75f * appearProgress.value
                translationY = (1f - appearProgress.value) * 18f
            },
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start
    ) {
        val bubbleShape = RoundedCornerShape(
            topStart = if (!isUser && groupedWithPrevious) 8.dp else 20.dp,
            topEnd = if (isUser && groupedWithPrevious) 8.dp else 20.dp,
            bottomStart = if (!isUser && !groupedWithNext) 6.dp else if (!isUser) 8.dp else 20.dp,
            bottomEnd = if (isUser && !groupedWithNext) 6.dp else if (isUser) 8.dp else 20.dp
        )

        Surface(
            color = if (isUser) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.surface,
            shape = bubbleShape,
            modifier = Modifier
                .widthIn(max = 460.dp)
                .then(
                    if (!isUser) {
                        Modifier.border(
                            1.dp,
                            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
                            bubbleShape
                        )
                    } else Modifier
                )
                .testTag(if (isUser) "user_bubble_${message.id}" else "maya_bubble_${message.id}")
        ) {
            Column(modifier = Modifier.padding(horizontal = MayaDesignTokens.Space16, vertical = 12.dp)) {
                if (!isUser && message.routingLayer == RoutingLayer.OFFLINE_CACHE) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(bottom = MayaDesignTokens.Space8)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = stringResource(R.string.processing_offline),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (isUser) {
                    Text(
                        text = message.text,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    MarkdownMessageText(
                        markdown = message.text,
                        textColor = MaterialTheme.colorScheme.onSurface,
                        onCodeCopied = onCodeCopied
                    )
                }

                // Grounding sources (Search / Maps)
                message.grounding?.let { grounding ->
                    GroundingSourcesSection(
                        grounding = grounding,
                        onOpenUrl = { url ->
                            runCatching {
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            }
                        },
                        onOpenMapsExplorer = onOpenMapsExplorer
                    )
                }

                // "Saved to memory" unified inline action card inside chat
                if (!isUser && !message.savedMemoryText.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(MayaDesignTokens.Space8))
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                                RoundedCornerShape(MayaDesignTokens.CardRadius)
                            )
                            .testTag("saved_memory_card")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.Psychology,
                                        contentDescription = "Saved to memory",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Saved to memory",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = message.savedMemoryText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                // Rich YouTube video result card inside chat
                if (!isUser && message.youtubeCard != null) {
                    Spacer(modifier = Modifier.height(MayaDesignTokens.Space8))
                    YouTubeResultChatCard(
                        card = message.youtubeCard,
                        onPlayAgain = { video -> onPlayYouTubeCardVideo(video, false) },
                        onNextResult = onNextYouTubeCardResult,
                        onOpenInYouTube = { video -> onPlayYouTubeCardVideo(video, true) }
                    )
                }

                // Unified Action / Tool Result Card inside the chat bubble
                if ((message.toolCard != null || (message.action != AssistantAction.None && message.action.summary.isNotBlank())) &&
                    message.action !is AssistantAction.RememberFact &&
                    message.youtubeCard == null
                ) {
                    Spacer(modifier = Modifier.height(MayaDesignTokens.Space8))
                    ActionResultInlineCard(
                        action = message.action,
                        toolCard = message.toolCard,
                        onClick = {
                            val targetAction = message.toolCard?.followUpAction ?: message.action
                            if (targetAction != AssistantAction.None) {
                                onExecuteAction(targetAction)
                            }
                        },
                        onSecondaryClick = {
                            val secondary = message.toolCard?.secondaryAction
                            if (secondary != null && secondary != AssistantAction.None) {
                                onExecuteAction(secondary)
                            }
                        }
                    )
                }

                // Footer row: timestamp + Copy & Listen buttons (omits timestamp on mid-group user bubbles)
                val showFooter = !isUser || !groupedWithNext
                if (showFooter) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        if (!isUser) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                if (isStreaming) {
                                    TextButton(
                                        onClick = onStopStreaming,
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("streaming_stop_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.StopCircle,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = stringResource(R.string.stop_generating),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.error,
                                            maxLines = 1
                                        )
                                    }
                                } else {
                                    val copyLabel = stringResource(R.string.copy_message)
                                    val listenLabel = stringResource(
                                        if (isSpeaking) R.string.stop_speaking else R.string.speak_message
                                    )
                                    TextButton(
                                        onClick = { onCopyText(message.text) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .semantics { contentDescription = "Copy Maya's reply" }
                                            .testTag("copy_msg_${message.id}")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = copyLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                    TextButton(
                                        onClick = { onSpeakText(message.text) },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .semantics { contentDescription = "$listenLabel Maya's reply" }
                                            .testTag("speak_msg_${message.id}")
                                    ) {
                                        Icon(
                                            imageVector = if (isSpeaking) Icons.Rounded.StopCircle
                                            else Icons.AutoMirrored.Rounded.VolumeUp,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = listenLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionResultInlineCard(
    action: AssistantAction,
    toolCard: ToolCardAttachment? = null,
    onClick: () -> Unit,
    onSecondaryClick: () -> Unit = {}
) {
    val actionIcon = when (toolCard?.iconKey) {
        "wifi" -> Icons.Rounded.Wifi
        "bluetooth" -> Icons.Rounded.Bluetooth
        "volume" -> Icons.AutoMirrored.Rounded.VolumeUp
        "battery" -> Icons.Rounded.BatteryStd
        "flashlight" -> Icons.Rounded.FlashlightOn
        "ringer" -> Icons.Rounded.Vibration
        "dnd" -> Icons.Rounded.DoNotDisturbOn
        "brightness" -> Icons.Rounded.Brightness6
        "media" -> Icons.Rounded.MusicNote
        "music" -> Icons.AutoMirrored.Rounded.QueueMusic
        "youtube" -> Icons.Rounded.PlayCircle
        "device" -> Icons.Rounded.PhoneAndroid
        "share" -> Icons.Rounded.Share
        "copy" -> Icons.Rounded.ContentCopy
        "camera" -> Icons.Rounded.PhotoCamera
        "gallery" -> Icons.Rounded.PhotoLibrary
        "location" -> Icons.Rounded.MyLocation
        "quick" -> Icons.Rounded.QrCodeScanner
        "settings" -> Icons.Rounded.Settings
        else -> when (action) {
            is AssistantAction.CallContact -> Icons.Rounded.Call
            is AssistantAction.SendSms, is AssistantAction.WhatsAppMessage -> Icons.Rounded.Sms
            is AssistantAction.SetAlarm, is AssistantAction.SetTimer -> Icons.Rounded.Alarm
            is AssistantAction.CreateReminder,
            is AssistantAction.ListReminders,
            is AssistantAction.SnoozeReminder,
            is AssistantAction.DeleteReminder -> Icons.Rounded.NotificationsActive
            is AssistantAction.GetCurrentDateTime -> Icons.Rounded.Schedule
            is AssistantAction.RememberFact,
            is AssistantAction.RecallMemory,
            is AssistantAction.ForgetMemory -> Icons.Rounded.Psychology
            is AssistantAction.BriefMe -> Icons.Rounded.WbSunny
            is AssistantAction.ToggleFlashlight -> Icons.Rounded.FlashlightOn
            is AssistantAction.AdjustVolume -> Icons.AutoMirrored.Rounded.VolumeUp
            is AssistantAction.OpenSettingsShortcut -> Icons.Rounded.Settings
            is AssistantAction.GetConnectivityStatus,
            is AssistantAction.ToggleWifi -> Icons.Rounded.Wifi
            is AssistantAction.ToggleBluetooth -> Icons.Rounded.Bluetooth
            is AssistantAction.ReadBatteryLevel -> Icons.Rounded.BatteryStd
            is AssistantAction.SetRingerMode -> Icons.Rounded.Vibration
            is AssistantAction.SetDoNotDisturb -> Icons.Rounded.DoNotDisturbOn
            is AssistantAction.SetBrightness -> Icons.Rounded.Brightness6
            is AssistantAction.MediaControl,
            is AssistantAction.WhatsPlaying -> Icons.Rounded.MusicNote
            is AssistantAction.PlayMusic -> Icons.AutoMirrored.Rounded.QueueMusic
            is AssistantAction.PlayYouTube,
            is AssistantAction.OpenYouTubeVideo,
            is AssistantAction.SearchYouTube -> Icons.Rounded.PlayCircle
            is AssistantAction.GetDeviceInfo -> Icons.Rounded.PhoneAndroid
            is AssistantAction.ShareText -> Icons.Rounded.Share
            is AssistantAction.CopyToClipboard -> Icons.Rounded.ContentCopy
            is AssistantAction.OpenCamera -> Icons.Rounded.PhotoCamera
            is AssistantAction.OpenGallery -> Icons.Rounded.PhotoLibrary
            is AssistantAction.WhereAmI,
            is AssistantAction.ShareLocation -> Icons.Rounded.MyLocation
            is AssistantAction.LaunchQuickAction -> Icons.Rounded.QrCodeScanner
            is AssistantAction.CalculateOrConvert -> Icons.Rounded.Calculate
            is AssistantAction.WebSearchSummary -> Icons.Rounded.Public
            is AssistantAction.GenerateImage -> Icons.Rounded.Brush
            is AssistantAction.CreateCalendarEvent -> Icons.Rounded.CalendarToday
            is AssistantAction.SaveKeepNote -> Icons.Rounded.Description
            is AssistantAction.OpenApp -> Icons.Rounded.Apps
            is AssistantAction.NavigateMaps -> Icons.Rounded.Map
            else -> Icons.Rounded.CheckCircle
        }
    }

    val titleText = toolCard?.title?.takeIf { it.isNotBlank() } ?: action.summary
    val statusText = toolCard?.status?.takeIf { it.isNotBlank() } ?: "Ready to run on this device"
    val buttonLabel = toolCard?.actionButtonLabel ?: stringResource(R.string.execute_action)
    val hasClickableAction = toolCard == null || toolCard.followUpAction != null

    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MayaDesignTokens.CardRadius))
            .border(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                RoundedCornerShape(MayaDesignTokens.CardRadius)
            )
            .testTag("action_result_card")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(MayaDesignTokens.Space8)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Consistent 40dp Rounded Icon Badge
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = actionIcon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                // Consistent Title + One-Line Detail
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = titleText,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Clear Tonal Action Pill Button (>= 48dp touch target)
                if (hasClickableAction && buttonLabel.isNotBlank()) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .minimumInteractiveComponentSize()
                            .semantics { contentDescription = "$buttonLabel: $titleText" }
                            .clickable(role = Role.Button, onClick = onClick)
                            .testTag("execute_action_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = buttonLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            val secondaryLabel = toolCard?.secondaryButtonLabel
            val hasSecondaryAction = !secondaryLabel.isNullOrBlank() && toolCard.secondaryAction != null
            if (hasSecondaryAction) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    OutlinedButton(
                        onClick = onSecondaryClick,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .semantics { contentDescription = "$secondaryLabel: $titleText" }
                            .testTag("execute_secondary_action_button")
                    ) {
                        Text(
                            text = secondaryLabel.orEmpty(),
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            toolCard?.progressFraction?.let { frac ->
                LinearProgressIndicator(
                    progress = { frac.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
                )
            }
        }
    }
}

@Composable
private fun MayaToolsSheetContent(
    chatMode: GeminiChatMode,
    chatbotRole: ChatbotRole,
    selectedLiveVoice: MayaLiveVoice,
    ttsEnabled: Boolean,
    hasMessages: Boolean,
    onSelectLiveVoice: (MayaLiveVoice) -> Unit,
    onSelectChatMode: (GeminiChatMode) -> Unit,
    onSelectChatbotRole: (ChatbotRole) -> Unit,
    onToggleTts: (Boolean) -> Unit,
    onOpenImageStudio: () -> Unit,
    onOpenMapsExplorer: () -> Unit,
    onOpenCapabilities: () -> Unit,
    onOpenCarMode: () -> Unit = {},
    onRequestClearChat: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .padding(bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = stringResource(R.string.open_tools_sheet),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )

        // Quick Launch Row: Car / Hands-free + What can Maya do?
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f),
                        RoundedCornerShape(16.dp)
                    )
                    .clickable(onClick = onOpenCarMode)
                    .minimumInteractiveComponentSize()
                    .testTag("open_car_mode_sheet_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DirectionsCar,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.live_car_mode_label),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(16.dp))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        RoundedCornerShape(16.dp)
                    )
                    .clickable(onClick = onOpenCapabilities)
                    .minimumInteractiveComponentSize()
                    .testTag("open_capabilities_button")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.HelpOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.capabilities_title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Speak Replies toggle
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.toggle_voice_reply),
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "Read Maya's replies aloud automatically",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(
                checked = ttsEnabled,
                onCheckedChange = onToggleTts,
                modifier = Modifier.testTag("toggle_tts_button")
            )
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        // Live Voice Picker
        Text(
            text = "Maya Voice",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        LazyRow(
            modifier = Modifier.testTag("live_voice_strip"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(MayaLiveVoice.entries) { voice ->
                FilterChip(
                    selected = voice == selectedLiveVoice,
                    onClick = { onSelectLiveVoice(voice) },
                    label = { Text(voice.label, style = MaterialTheme.typography.labelMedium) },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("live_voice_${voice.id}")
                )
            }
        }

        // Response Style (clean labels, no raw model IDs)
        Text(
            text = "Assistant Mode",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        LazyRow(
            modifier = Modifier.testTag("chat_mode_strip"),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(GeminiChatMode.entries) { mode ->
                FilterChip(
                    selected = mode == chatMode,
                    onClick = { onSelectChatMode(mode) },
                    label = { Text(mode.label, style = MaterialTheme.typography.labelMedium) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                    ),
                    modifier = Modifier.testTag("chat_mode_${mode.id}")
                )
            }
        }
        Text(
            text = chatMode.description,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        // Personality
        Text(
            text = "Personality",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
        val roles = ChatbotRole.entries
        val nextRole = roles[(roles.indexOf(chatbotRole) + 1) % roles.size]
        AssistChip(
            onClick = { onSelectChatbotRole(nextRole) },
            label = { Text("${chatbotRole.title} · Tap to switch") },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.Psychology,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            },
            modifier = Modifier.testTag("chatbot_role_chip")
        )

        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))

        // Creative & Maps Shortcuts
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = onOpenImageStudio,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("open_image_studio_button")
            ) {
                Icon(Icons.Rounded.Brush, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.image_studio_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onOpenMapsExplorer,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .testTag("open_maps_explorer_button")
            ) {
                Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.maps_explorer_title),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (hasMessages) {
            TextButton(
                onClick = onRequestClearChat,
                modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .testTag("clear_chat_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteSweep,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.new_chat_thread),
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun LanguageQuickSwitcher(
    selected: AssistantLanguage,
    onSelect: (AssistantLanguage) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(MayaDesignTokens.CardRadius),
        modifier = Modifier.border(
            1.dp,
            MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
            RoundedCornerShape(MayaDesignTokens.CardRadius)
        )
    ) {
        Row(
            modifier = Modifier.padding(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistantLanguage.entries.forEach { lang ->
                val isSelected = lang == selected
                Surface(
                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .defaultMinSize(minWidth = 36.dp, minHeight = 48.dp)
                        .semantics {
                            this.selected = isSelected
                            contentDescription = "Language: ${lang.displayName}"
                        }
                        .clickable(role = Role.RadioButton) { onSelect(lang) }
                        .testTag("lang_pill_${lang.code}")
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = lang.shortChip,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun GroundingSourcesSection(
    grounding: GroundingAttachment,
    onOpenUrl: (String) -> Unit,
    onOpenMapsExplorer: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!grounding.searchSuggestionsHtml.isNullOrBlank()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        setBackgroundColor(android.graphics.Color.TRANSPARENT)
                        loadDataWithBaseURL(
                            "https://www.google.com",
                            grounding.searchSuggestionsHtml,
                            "text/html",
                            "UTF-8",
                            null
                        )
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .clip(RoundedCornerShape(10.dp))
            )
        }

        if (grounding.webSources.isNotEmpty()) {
            Text(
                text = "Sources",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(grounding.webSources.take(5)) { src ->
                    AssistChip(
                        onClick = { onOpenUrl(src.uri) },
                        label = {
                            Text(
                                text = src.title.take(28),
                                style = MaterialTheme.typography.labelSmall
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Public,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
            }
        }

        if (grounding.mapsPlaces.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.maps_attribution),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Normal,
                    maxLines = 1,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = onOpenMapsExplorer,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("View Map", style = MaterialTheme.typography.labelSmall)
                }
            }
            grounding.mapsPlaces.take(4).forEach { place ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenUrl(place.uri) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = place.title,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = stringResource(R.string.maps_attribution),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Normal,
                                maxLines = 1,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                            contentDescription = "Open ${place.title}",
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}

private fun loadScaledBitmap(context: android.content.Context, uri: Uri): Bitmap? {
    return try {
        val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, _, _ ->
                decoder.isMutableRequired = true
            }
        } else {
            @Suppress("DEPRECATION")
            MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
        }
        val maxDim = 1024
        if (raw.width > maxDim || raw.height > maxDim) {
            val ratio = minOf(maxDim.toFloat() / raw.width, maxDim.toFloat() / raw.height)
            Bitmap.createScaledBitmap(raw, (raw.width * ratio).toInt(), (raw.height * ratio).toInt(), true)
        } else raw
    } catch (_: Exception) {
        null
    }
}
