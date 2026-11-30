package com.example

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.core.intent.DeviceActionExecutor
import com.example.core.intent.LocalIntentRouter
import com.example.core.reminders.DailyBriefingScheduler
import com.example.core.reminders.ReminderScheduler
import com.example.core.security.BiometricAvailability
import com.example.core.security.BiometricVaultGuard
import com.example.core.security.configureAppCheck
import com.example.core.voice.GeminiLiveVoiceManager
import com.example.core.voice.MayaMediaButtonController
import com.example.core.voice.VoiceEngine
import com.example.service.MayaHandsFreeService
import com.example.data.local.AetherDatabase
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserPrivacyPreferences
import com.example.data.remote.GeminiAssistantRepository
import com.example.data.remote.GoogleWorkspaceRepository
import com.example.data.remote.SyncRepository
import com.example.data.sync.BackgroundSyncState
import com.example.data.sync.SyncWorkScheduler
import com.example.ui.assistant.AssistantScreen
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOut
import com.example.ui.capabilities.CapabilitiesScreen
import com.example.ui.diagnostics.DiagnosticsScreen
import com.example.ui.maps.MapsExplorerScreen
import com.example.ui.mystuff.MyStuffScreen
import com.example.ui.onboarding.OnboardingScreen
import com.example.ui.roadmap.RoadmapPrivacyScreen
import com.example.ui.studio.ImageStudioScreen
import com.example.ui.theme.AetherTheme
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.vault.VaultMemoryScreen
import com.example.ui.viewmodel.AetherViewModel
import com.example.ui.workspace.WorkspaceHubScreen
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.serialization.Serializable

@Serializable
data object AssistantRoute

@Serializable
data object MyStuffRoute

@Serializable
data object SettingsRoute

@Serializable
data object WorkspaceRoute

@Serializable
data object VaultRoute

@Serializable
data object ImageStudioRoute

@Serializable
data object MapsExplorerRoute

@Serializable
data object CapabilitiesRoute

@Serializable
data object DiagnosticsRoute

private data class NavDestinationItem(
    val route: Any,
    val labelRes: Int,
    val icon: ImageVector,
    val testTag: String
)

private val TOP_DESTINATIONS = listOf(
    NavDestinationItem(
        route = AssistantRoute,
        labelRes = R.string.nav_assistant,
        icon = Icons.Rounded.AutoAwesome,
        testTag = "nav_assistant"
    ),
    NavDestinationItem(
        route = MyStuffRoute,
        labelRes = R.string.nav_my_stuff,
        icon = Icons.Rounded.Bookmarks,
        testTag = "nav_my_stuff"
    ),
    NavDestinationItem(
        route = SettingsRoute,
        labelRes = R.string.nav_settings,
        icon = Icons.Rounded.Settings,
        testTag = "nav_settings"
    )
)

private fun topTabIndexForRoute(route: String?): Int = when {
    route == null -> -1
    route.contains("AssistantRoute") -> 0
    route.contains("MyStuffRoute") -> 1
    route.contains("SettingsRoute") -> 2
    else -> -1
}

private const val ACTION_START_LIVE = "com.example.maya.ACTION_START_LIVE"
private const val ACTION_ADD_REMINDER = "com.example.maya.ACTION_ADD_REMINDER"
private const val ACTION_QUICK_NOTE = "com.example.maya.ACTION_QUICK_NOTE"

class MainActivity : FragmentActivity() {
    private var launchAction by mutableStateOf<String?>(null)
    private var launchActionNonce by mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Mandatory Step 1: Configure App Check with launch intent before UI or ViewModels
        configureAppCheck(this, intent)
        captureLaunchAction(intent)

        enableEdgeToEdge()
        val rootPreferencesRepository = PreferencesRepository(applicationContext)
        setContent {
            val rootPrefs by rootPreferencesRepository.preferences.collectAsStateWithLifecycle(
                initialValue = UserPrivacyPreferences()
            )
            AetherTheme(
                themeMode = rootPrefs.themeMode,
                accentColor = rootPrefs.accentColor
            ) {
                val isDark = LocalIsDarkTheme.current
                val view = LocalView.current
                SideEffect {
                    val controller = WindowCompat.getInsetsController(window, view)
                    controller.isAppearanceLightStatusBars = !isDark
                    controller.isAppearanceLightNavigationBars = !isDark
                }
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    AppNavigation(
                        launchAction = launchAction,
                        launchActionNonce = launchActionNonce
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        captureLaunchAction(intent)
    }

    private fun captureLaunchAction(intent: Intent?) {
        val action = intent?.action ?: return
        if (action == ACTION_START_LIVE ||
            action == ACTION_ADD_REMINDER ||
            action == ACTION_QUICK_NOTE ||
            action == MayaHandsFreeService.ACTION_OPEN_CAR_MODE ||
            action == DailyBriefingScheduler.ACTION_SPEAK_BRIEFING ||
            action == Intent.ACTION_ASSIST
        ) {
            launchAction = action
            launchActionNonce += 1
        }
    }
}

@Composable
fun AppNavigation(
    launchAction: String? = null,
    launchActionNonce: Int = 0
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }
    var isDebugPreviewMode by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
            if (auth.currentUser != null) {
                isDebugPreviewMode = false
            }
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose {
            Firebase.auth.removeAuthStateListener(listener)
        }
    }

    val activeUser = currentUser
    if (activeUser != null) {
        key(activeUser.uid) {
            MainFeatureScreen(
                currentUserId = activeUser.uid,
                userDisplayName = activeUser.displayName ?: "Maya User",
                userEmail = activeUser.email,
                isPreviewMode = false,
                launchAction = launchAction,
                launchActionNonce = launchActionNonce,
                onExitPreview = {}
            )
        }
    } else if (BuildConfig.DEBUG && isDebugPreviewMode) {
        key("preview_test_user") {
            MainFeatureScreen(
                currentUserId = "preview_test_user",
                userDisplayName = "Test User",
                userEmail = "testuser@example.com",
                isPreviewMode = true,
                launchAction = launchAction,
                launchActionNonce = launchActionNonce,
                onExitPreview = { isDebugPreviewMode = false }
            )
        }
    } else {
        AuthScreen(
            onAuthSuccess = { currentUser = Firebase.auth.currentUser },
            onContinueAsTestUser = if (BuildConfig.DEBUG) {
                { isDebugPreviewMode = true }
            } else {
                null
            }
        )
    }
}

@Composable
fun MainFeatureScreen(
    currentUserId: String,
    userDisplayName: String,
    userEmail: String?,
    isPreviewMode: Boolean = false,
    launchAction: String? = null,
    launchActionNonce: Int = 0,
    onExitPreview: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val viewModel: AetherViewModel = viewModel(
        key = "${currentUserId}_$isPreviewMode",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val dao = AetherDatabase.getInstance(app).aetherDao()
                val syncRepository = if (isPreviewMode) {
                    null
                } else {
                    val databaseId = app.getString(R.string.firestore_database_id)
                    SyncRepository(FirebaseFirestore.getInstance(databaseId), dao)
                }
                val androidDeviceId = Settings.Secure.getString(
                    app.contentResolver,
                    Settings.Secure.ANDROID_ID
                ) ?: "android_primary"

                AetherViewModel(
                    currentUserId = currentUserId,
                    userDisplayName = userDisplayName,
                    userEmail = userEmail,
                    deviceId = androidDeviceId,
                    isPreviewMode = isPreviewMode,
                    isOnlineProvider = { isDeviceOnline(app) },
                    syncRepository = syncRepository,
                    dao = dao,
                    preferencesRepository = PreferencesRepository(app),
                    geminiRepository = GeminiAssistantRepository(),
                    workspaceRepository = GoogleWorkspaceRepository(),
                    voiceEngine = VoiceEngine(app),
                    actionExecutor = DeviceActionExecutor(app),
                    localIntentRouter = LocalIntentRouter(),
                    liveVoiceManager = GeminiLiveVoiceManager(app),
                    reminderScheduler = ReminderScheduler(app),
                    onBackgroundSyncChanged = { enabled ->
                        if (enabled && !isPreviewMode) {
                            SyncWorkScheduler.schedulePeriodicSync(app)
                        } else {
                            SyncWorkScheduler.cancelPeriodicSync(app)
                        }
                    },
                    onScheduleImmediateSync = {
                        if (!isPreviewMode) {
                            SyncWorkScheduler.enqueueImmediateSync(app)
                        }
                    },
                    onDailyBriefingChanged = { enabled, hour, minute ->
                        val scheduler = DailyBriefingScheduler(app)
                        if (enabled) {
                            scheduler.schedule(hour, minute)
                        } else {
                            scheduler.cancel()
                        }
                    },
                    onHandsFreeServiceChanged = { enabled ->
                        if (enabled) {
                            MayaHandsFreeService.start(app)
                        } else {
                            MayaHandsFreeService.stop(app)
                        }
                    },
                    onQuickTalkNotificationChanged = { enabled ->
                        MayaHandsFreeService.setQuickTalkNotificationVisible(app, enabled)
                    }
                )
            }
        }
    )

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDest = backStackEntry?.destination

    val messages by viewModel.messages.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()
    val liveState by viewModel.liveState.collectAsStateWithLifecycle()
    val processingState by viewModel.processingState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val isVaultUnlocked by viewModel.isVaultUnlocked.collectAsStateWithLifecycle()
    val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val vaultSearchQuery by viewModel.vaultSearchQuery.collectAsStateWithLifecycle()
    val vaultItems by viewModel.vaultItems.collectAsStateWithLifecycle()
    val reminders by viewModel.reminders.collectAsStateWithLifecycle()
    val notes by viewModel.notes.collectAsStateWithLifecycle()
    val memories by viewModel.memories.collectAsStateWithLifecycle()
    val connectedDevices by viewModel.connectedDevices.collectAsStateWithLifecycle()
    val pendingSyncCount by viewModel.pendingSyncCount.collectAsStateWithLifecycle()
    val workspaceSnapshot by viewModel.workspaceSnapshot.collectAsStateWithLifecycle()
    val workspaceToken by viewModel.workspaceAccessToken.collectAsStateWithLifecycle()
    val deviceContacts by viewModel.deviceContacts.collectAsStateWithLifecycle()
    val fingerprint by viewModel.encryptionFingerprint.collectAsStateWithLifecycle()
    val isDriveBackupBusy by viewModel.isDriveBackupBusy.collectAsStateWithLifecycle()
    val chatMode by viewModel.chatMode.collectAsStateWithLifecycle()
    val chatbotRole by viewModel.chatbotRole.collectAsStateWithLifecycle()
    val imageStudioState by viewModel.imageStudioState.collectAsStateWithLifecycle()
    val mapsExplorerState by viewModel.mapsExplorerState.collectAsStateWithLifecycle()
    val pendingNavEvent by viewModel.pendingNavEvent.collectAsStateWithLifecycle()
    val pendingStudioPrompt by viewModel.pendingStudioPrompt.collectAsStateWithLifecycle()
    val pendingPermissionAction by viewModel.pendingPermissionAction.collectAsStateWithLifecycle()
    val pendingConfirmationAction by viewModel.pendingConfirmationAction.collectAsStateWithLifecycle()
    val needsNotificationPermission by viewModel.needsNotificationPermission.collectAsStateWithLifecycle()
    val needsExactAlarmPermission by viewModel.needsExactAlarmPermission.collectAsStateWithLifecycle()
    val pendingLocationAction by viewModel.pendingLocationAction.collectAsStateWithLifecycle()
    val needsBluetoothPermission by viewModel.needsBluetoothPermission.collectAsStateWithLifecycle()
    val needsWriteSettingsPermission by viewModel.needsWriteSettingsPermission.collectAsStateWithLifecycle()
    val needsDndPolicyPermission by viewModel.needsDndPolicyPermission.collectAsStateWithLifecycle()
    val effectiveDisplayName by viewModel.effectiveDisplayName.collectAsStateWithLifecycle()
    val chatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
    val activeSessionId by viewModel.activeSessionId.collectAsStateWithLifecycle()
    val chatSearchQuery by viewModel.chatSearchQuery.collectAsStateWithLifecycle()
    val contactPickerPrompt by viewModel.contactPickerPrompt.collectAsStateWithLifecycle()
    val contactNotFoundPrompt by viewModel.contactNotFoundPrompt.collectAsStateWithLifecycle()
    val reminderFollowUpPrompt by viewModel.reminderFollowUpPrompt.collectAsStateWithLifecycle()
    val smartModeEnabled by viewModel.smartModeEnabled.collectAsStateWithLifecycle()
    val smartModeUsedToday by viewModel.smartModeUsedToday.collectAsStateWithLifecycle()
    val diagnosticsLogs by viewModel.diagnosticsLogs.collectAsStateWithLifecycle()
    val modelUsageSnapshots by viewModel.modelUsageSnapshots.collectAsStateWithLifecycle()
    val modelTestResults by viewModel.modelTestResults.collectAsStateWithLifecycle()
    val isTestingModels by viewModel.isTestingModels.collectAsStateWithLifecycle()
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshNowPlayingState()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val persistedPreferences by remember(context) {
        PreferencesRepository(context).preferences
    }.collectAsStateWithLifecycle(initialValue = null as UserPrivacyPreferences?)
    val hasBiometricHardware = remember(context) {
        BiometricVaultGuard.checkAvailability(context) != BiometricAvailability.NO_HARDWARE
    }
    var myStuffInitialTab by remember { mutableIntStateOf(0) }
    var myStuffTabKey by remember { mutableIntStateOf(0) }
    val backgroundSyncState by remember(context) {
        SyncWorkScheduler.observeSyncState(context)
    }.collectAsStateWithLifecycle(initialValue = BackgroundSyncState.IDLE)

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onNotificationPermissionResult(granted)
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        viewModel.onLocationPermissionResult(granted)
    }

    val bluetoothPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onBluetoothPermissionResult(granted)
    }

    var pendingLaunchInCarMode by remember { mutableStateOf(false) }

    val launchMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val carMode = pendingLaunchInCarMode
        pendingLaunchInCarMode = false
        if (granted) {
            viewModel.startLiveVoiceSession(carMode = carMode)
        } else {
            viewModel.showStatusNotice(context.getString(R.string.permission_mic_rationale))
        }
    }

    // Bluetooth headset & wired earphone button controller: press starts or stops Maya Live
    val mediaButtonController = remember(context) {
        MayaMediaButtonController(context) {
            val hasMic = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasMic) {
                viewModel.toggleLiveFromHeadsetButton()
            } else {
                pendingLaunchInCarMode = false
                launchMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }
    DisposableEffect(mediaButtonController) {
        mediaButtonController.start()
        onDispose { mediaButtonController.release() }
    }
    LaunchedEffect(liveState.isLive, liveState.isConnecting, liveState.isReconnecting) {
        mediaButtonController.updateLiveActive(
            liveState.isLive || liveState.isConnecting || liveState.isReconnecting
        )
    }

    // Keep the hands-free foreground notification synced with live mute & status
    LaunchedEffect(liveState.isCarMode, liveState.isLive, liveState.isMuted, liveState.statusText) {
        if (liveState.isCarMode && (liveState.isLive || liveState.isConnecting || liveState.isReconnecting)) {
            MayaHandsFreeService.updateStatus(
                context = context,
                isMuted = liveState.isMuted,
                statusLine = liveState.statusText.ifBlank { "Maya Hands-free active" }
            )
        }
    }

    LaunchedEffect(needsNotificationPermission) {
        if (needsNotificationPermission && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            viewModel.onNotificationPermissionResult(true)
        }
    }

    LaunchedEffect(needsBluetoothPermission) {
        if (needsBluetoothPermission && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
            viewModel.onBluetoothPermissionResult(true)
        }
    }

    LaunchedEffect(pendingNavEvent) {
        when (pendingNavEvent) {
            is com.example.ui.state.AssistantNavEvent.OpenImageStudio -> {
                navController.navigate(ImageStudioRoute) {
                    launchSingleTop = true
                }
                viewModel.consumeNavEvent()
            }
            null -> {}
        }
    }

    LaunchedEffect(preferences.backgroundSyncEnabled, isPreviewMode) {
        if (preferences.backgroundSyncEnabled && !isPreviewMode) {
            SyncWorkScheduler.schedulePeriodicSync(context)
        } else {
            SyncWorkScheduler.cancelPeriodicSync(context)
        }
    }

    fun requestBiometricUnlock(onUnlocked: () -> Unit) {
        val activity = context as? FragmentActivity
        if (activity == null) {
            viewModel.markVaultUnlocked()
            onUnlocked()
            return
        }
        when (BiometricVaultGuard.checkAvailability(activity)) {
            BiometricAvailability.READY -> {
                BiometricVaultGuard.authenticate(
                    activity = activity,
                    onSuccess = {
                        viewModel.markVaultUnlocked()
                        onUnlocked()
                    },
                    onError = { err ->
                        Toast.makeText(activity, err, Toast.LENGTH_SHORT).show()
                    }
                )
            }
            BiometricAvailability.NONE_ENROLLED,
            BiometricAvailability.NO_HARDWARE,
            BiometricAvailability.UNAVAILABLE -> {
                if (BuildConfig.DEBUG && isPreviewMode) {
                    Toast.makeText(
                        activity,
                        "No lock screen enrolled in emulator — preview unlock granted.",
                        Toast.LENGTH_SHORT
                    ).show()
                    viewModel.markVaultUnlocked()
                    onUnlocked()
                } else {
                    Toast.makeText(
                        activity,
                        "Enroll a screen lock PIN or fingerprint in Android Settings to unlock.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }
    }

    fun navigateTo(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    // First-launch 3-step onboarding (waits for DataStore initial emission to prevent flash)
    val shouldShowOnboarding = persistedPreferences != null && !persistedPreferences!!.onboardingCompleted

    LaunchedEffect(launchAction, launchActionNonce, shouldShowOnboarding) {
        if (shouldShowOnboarding || launchActionNonce == 0 || launchAction.isNullOrBlank()) return@LaunchedEffect
        when (launchAction) {
            ACTION_START_LIVE, Intent.ACTION_ASSIST -> {
                navigateTo(AssistantRoute)
                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    viewModel.startLiveVoiceSession(carMode = false)
                } else {
                    pendingLaunchInCarMode = false
                    launchMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            MayaHandsFreeService.ACTION_OPEN_CAR_MODE -> {
                navigateTo(AssistantRoute)
                val hasMic = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasMic) {
                    viewModel.startLiveVoiceSession(carMode = true)
                } else {
                    pendingLaunchInCarMode = true
                    launchMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
            ACTION_ADD_REMINDER -> {
                myStuffInitialTab = 0
                myStuffTabKey += 1
                navigateTo(MyStuffRoute)
            }
            ACTION_QUICK_NOTE -> {
                navigateTo(AssistantRoute)
                viewModel.startQuickNotePrompt()
            }
            DailyBriefingScheduler.ACTION_SPEAK_BRIEFING -> {
                navigateTo(AssistantRoute)
                viewModel.triggerDailyBriefingSpoken()
            }
        }
    }

    if (shouldShowOnboarding) {
        OnboardingScreen(
            initialName = userDisplayName,
            initialLanguage = preferences.assistantLanguage,
            onComplete = { name, language, runSample ->
                viewModel.completeOnboarding(
                    name = name,
                    language = language,
                    runSamplePrompt = runSample
                )
            }
        )
        return
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp
        val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
        val hideBottomBarForKeyboard = isImeVisible && currentDest?.hasRoute(AssistantRoute::class) == true

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
            bottomBar = {
                if (!useNavigationRail && !hideBottomBarForKeyboard) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.navigationBarsPadding()
                    ) {
                        TOP_DESTINATIONS.forEach { item ->
                            val selected = if (item.route == SettingsRoute) {
                                currentDest?.hasRoute(SettingsRoute::class) == true ||
                                    currentDest?.hasRoute(WorkspaceRoute::class) == true ||
                                    currentDest?.hasRoute(VaultRoute::class) == true ||
                                    currentDest?.hasRoute(ImageStudioRoute::class) == true ||
                                    currentDest?.hasRoute(MapsExplorerRoute::class) == true
                            } else {
                                currentDest?.hasRoute(item.route::class) == true
                            }
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavigationRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.statusBarsPadding()
                    ) {
                        TOP_DESTINATIONS.forEach { item ->
                            val selected = if (item.route == SettingsRoute) {
                                currentDest?.hasRoute(SettingsRoute::class) == true ||
                                    currentDest?.hasRoute(WorkspaceRoute::class) == true ||
                                    currentDest?.hasRoute(VaultRoute::class) == true ||
                                    currentDest?.hasRoute(ImageStudioRoute::class) == true ||
                                    currentDest?.hasRoute(MapsExplorerRoute::class) == true
                            } else {
                                currentDest?.hasRoute(item.route::class) == true
                            }
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(item.route) },
                                icon = {
                                    Icon(
                                        imageVector = item.icon,
                                        contentDescription = stringResource(item.labelRes)
                                    )
                                },
                                label = { Text(stringResource(item.labelRes)) },
                                modifier = Modifier.testTag(item.testTag)
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    NavHost(
                        navController = navController,
                        startDestination = AssistantRoute,
                        enterTransition = {
                            val fromTab = topTabIndexForRoute(initialState.destination.route)
                            val toTab = topTabIndexForRoute(targetState.destination.route)
                            val dir = if (fromTab >= 0 && toTab >= 0 && toTab < fromTab) -1 else 1
                            slideInHorizontally(
                                animationSpec = tween(240, easing = FastOutSlowInEasing)
                            ) { fullWidth -> dir * (fullWidth / 5) } + fadeIn(tween(220))
                        },
                        exitTransition = {
                            val fromTab = topTabIndexForRoute(initialState.destination.route)
                            val toTab = topTabIndexForRoute(targetState.destination.route)
                            val dir = if (fromTab >= 0 && toTab >= 0 && toTab < fromTab) 1 else -1
                            slideOutHorizontally(
                                animationSpec = tween(180, easing = FastOutSlowInEasing)
                            ) { fullWidth -> dir * (fullWidth / 8) } + fadeOut(tween(160))
                        },
                        popEnterTransition = {
                            slideInHorizontally(
                                animationSpec = tween(220, easing = FastOutSlowInEasing)
                            ) { fullWidth -> -(fullWidth / 6) } + fadeIn(tween(200))
                        },
                        popExitTransition = {
                            slideOutHorizontally(
                                animationSpec = tween(200, easing = FastOutSlowInEasing)
                            ) { fullWidth -> fullWidth / 5 } + fadeOut(tween(160))
                        }
                    ) {
                        composable<AssistantRoute> {
                            val nextUpcomingReminder = remember(reminders) {
                                reminders.firstOrNull { !it.isDone }
                            }
                            val nextCalendarEvent = remember(workspaceSnapshot.events) {
                                workspaceSnapshot.events.firstOrNull()
                            }
                            AssistantScreen(
                                messages = messages,
                                voiceState = voiceState,
                                liveState = liveState,
                                processingState = processingState,
                                preferences = preferences,
                                statusBanner = statusBanner,
                                isPreviewMode = isPreviewMode,
                                userDisplayName = effectiveDisplayName,
                                isOnline = isDeviceOnline(context),
                                chatMode = chatMode,
                                chatbotRole = chatbotRole,
                                pendingPermissionAction = pendingPermissionAction,
                                pendingConfirmationAction = pendingConfirmationAction,
                                needsNotificationPermission = needsNotificationPermission,
                                onBuildFallbackVoiceIntent = viewModel::buildSystemVoiceRecognizerIntent,
                                onConsumeVoiceFallback = viewModel::consumeVoiceFallback,
                                onContactsPermissionResult = viewModel::onContactsPermissionResult,
                                onNotificationPermissionResult = viewModel::onNotificationPermissionResult,
                                onConfirmRiskyAction = viewModel::confirmPendingRiskyAction,
                                onCancelRiskyAction = viewModel::cancelPendingRiskyAction,
                                onSelectChatMode = viewModel::setChatMode,
                                onSelectChatbotRole = viewModel::setChatbotRole,
                                onOpenImageStudio = { navController.navigate(ImageStudioRoute) },
                                onOpenMapsExplorer = { navController.navigate(MapsExplorerRoute) },
                                onOpenCapabilities = {
                                    navController.navigate(CapabilitiesRoute) { launchSingleTop = true }
                                },
                                onStartLiveVoice = viewModel::startLiveVoiceSession,
                                onStopLiveVoice = viewModel::stopLiveVoiceSession,
                                onToggleLiveMute = viewModel::toggleLiveMute,
                                onSelectLiveVoice = viewModel::selectLiveVoice,
                                onStartVoice = viewModel::startVoiceCommand,
                                onStopVoice = viewModel::stopVoiceCommand,
                                onSendCommand = viewModel::submitCommand,
                                onExecuteAction = viewModel::triggerActionCard,
                                onToggleTts = viewModel::toggleTts,
                                onSelectLanguage = viewModel::setAssistantLanguage,
                                onStopGeneration = viewModel::cancelActiveGeneration,
                                onSpeakMessage = viewModel::speakMessage,
                                onStopSpeaking = viewModel::stopSpeaking,
                                onClearConversation = viewModel::clearConversation,
                                onShowNotice = viewModel::showStatusNotice,
                                onDismissBanner = {
                                    viewModel.clearVoiceError()
                                    viewModel.clearLiveError()
                                    viewModel.clearStatusBanner()
                                },
                                nextReminder = nextUpcomingReminder,
                                nextCalendarEvent = nextCalendarEvent,
                                chatSessions = chatSessions,
                                activeSessionId = activeSessionId,
                                chatSearchQuery = chatSearchQuery,
                                contactPickerPrompt = contactPickerPrompt,
                                contactNotFoundPrompt = contactNotFoundPrompt,
                                reminderFollowUpPrompt = reminderFollowUpPrompt,
                                onChatSearchQueryChange = viewModel::updateChatSearchQuery,
                                onNewChat = viewModel::startNewChat,
                                onSelectChatSession = viewModel::selectChatSession,
                                onRenameChatSession = viewModel::renameChatSession,
                                onTogglePinChatSession = viewModel::togglePinChatSession,
                                onDeleteChatSession = viewModel::deleteChatSession,
                                onClearAllChats = viewModel::clearAllChats,
                                onPickDisambiguatedContact = viewModel::onContactDisambiguationPicked,
                                onDismissContactPicker = viewModel::dismissContactPicker,
                                onEnterContactPhoneNumber = viewModel::onContactNotFoundNumberEntered,
                                onOpenContactFallbackApp = viewModel::onContactNotFoundOpenApp,
                                onDismissContactNotFound = viewModel::dismissContactNotFound,
                                onRescheduleFollowUpReminder = { id -> viewModel.rescheduleFollowUpReminder(id) },
                                onDeleteFollowUpReminder = viewModel::deleteFollowUpReminder,
                                onDismissReminderFollowUp = viewModel::dismissReminderFollowUp,
                                onRetryFailedCommand = viewModel::retryLastFailedCommand,
                                onOpenRemindersTab = {
                                    myStuffInitialTab = 0
                                    myStuffTabKey += 1
                                    navigateTo(MyStuffRoute)
                                },
                                onOpenWorkspace = { navController.navigate(WorkspaceRoute) },
                                onStartCarMode = { viewModel.startLiveVoiceSession(carMode = true) },
                                onToggleLiveCarMode = viewModel::setLiveCarMode,
                                onToggleLiveKeepScreenOn = viewModel::toggleLiveKeepScreenOn,
                                onSetLiveCameraStreaming = viewModel::setLiveCameraStreaming,
                                onSendLiveVideoFrame = viewModel::sendLiveVideoFrame,
                                smartModeEnabled = smartModeEnabled,
                                smartModeUsedToday = smartModeUsedToday,
                                onToggleSmartMode = viewModel::toggleSmartMode,
                                nowPlaying = nowPlaying,
                                onMiniPlayerControl = viewModel::triggerMiniPlayerControl,
                                onPlayYouTubeCardVideo = viewModel::playYouTubeCardVideo,
                                onNextYouTubeCardResult = viewModel::playNextYouTubeCardResult
                            )
                        }
                        composable<MyStuffRoute> {
                            MyStuffScreen(
                                reminders = reminders,
                                notes = notes,
                                memories = memories,
                                searchQuery = vaultSearchQuery,
                                isLocked = preferences.biometricVaultLock && !isVaultUnlocked,
                                initialTab = myStuffInitialTab,
                                initialTabKey = myStuffTabKey,
                                onUnlockRequested = { requestBiometricUnlock {} },
                                onSearchQueryChange = viewModel::updateVaultSearch,
                                onAddReminder = viewModel::addReminder,
                                onToggleReminderDone = viewModel::toggleReminderDone,
                                onDeleteReminder = viewModel::deleteReminder,
                                onAddNote = { title, body ->
                                    viewModel.addEncryptedNote(title, body, "keep_note")
                                },
                                onDeleteNote = viewModel::deleteVaultItem,
                                onAddMemory = { text ->
                                    viewModel.addEncryptedMemory(text, "personal", 4)
                                },
                                onDeleteMemory = viewModel::deleteMemory
                            )
                        }
                        composable<SettingsRoute> {
                            RoadmapPrivacyScreen(
                                userEmail = userEmail,
                                isPreviewMode = isPreviewMode,
                                preferences = preferences,
                                encryptionFingerprint = fingerprint,
                                hardwareKeystoreReady = viewModel.hardwareKeystoreReady,
                                pendingSyncCount = pendingSyncCount,
                                selectedLiveVoice = liveState.selectedVoice,
                                workspaceConnected = !workspaceToken.isNullOrBlank(),
                                deviceContactsCount = deviceContacts.size,
                                vaultItemsCount = vaultItems.size,
                                memoriesCount = memories.size,
                                isVaultUnlocked = isVaultUnlocked,
                                backgroundSyncStateLabel = if (isPreviewMode) {
                                    "On this device"
                                } else if (!preferences.backgroundSyncEnabled) {
                                    BackgroundSyncState.DISABLED.label
                                } else {
                                    backgroundSyncState.label
                                },
                                onSelectLiveVoice = viewModel::selectLiveVoice,
                                onOpenWorkspace = { navController.navigate(WorkspaceRoute) },
                                onOpenVault = { navController.navigate(VaultRoute) },
                                onOpenImageStudio = { navController.navigate(ImageStudioRoute) },
                                onOpenMapsExplorer = { navController.navigate(MapsExplorerRoute) },
                                onUnlockVaultRequested = { afterUnlock ->
                                    requestBiometricUnlock(afterUnlock)
                                },
                                onLockVaultNow = viewModel::lockVaultNow,
                                onSelectLanguage = viewModel::setAssistantLanguage,
                                onToggleLocalPrivacy = viewModel::toggleStrictLocalPrivacy,
                                onToggleOfflineMode = viewModel::toggleOfflineMode,
                                onToggleTts = viewModel::toggleTts,
                                onToggleBiometricLock = viewModel::toggleBiometricVaultLock,
                                onToggleBackgroundSync = viewModel::toggleBackgroundSync,
                                onUpdateSyncPassphrase = viewModel::updateSyncPassphrase,
                                onFlushOfflineQueue = viewModel::flushOfflineQueueNow,
                                onSignOut = {
                                    if (isPreviewMode) {
                                        onExitPreview()
                                    } else {
                                        signOut(
                                            credentialManager = credentialManager,
                                            scope = scope
                                        )
                                    }
                                },
                                showBiometricOption = hasBiometricHardware,
                                onPreviewVoice = viewModel::previewLiveVoice,
                                onSpeechRateChange = viewModel::setTtsSpeechRate,
                                onUpdateDailyBriefing = viewModel::updateDailyBriefing,
                                onUpdateQuietHours = viewModel::updateQuietHours,
                                onOpenMemory = {
                                    myStuffInitialTab = 2
                                    myStuffTabKey += 1
                                    navigateTo(MyStuffRoute)
                                },
                                onOpenDefaultAssistantSettings = viewModel::openDefaultAssistantSettings,
                                onSelectThemeMode = viewModel::setThemeMode,
                                onSelectAccentColor = viewModel::setAccentColor,
                                onSelectLiveReplyPace = viewModel::setLiveReplyPace,
                                onToggleTalkNotification = viewModel::setTalkNotificationEnabled,
                                onToggleLiveThinkHarderOnce = viewModel::setLiveThinkHarderOnce,
                                onOpenDiagnostics = {
                                    navController.navigate(DiagnosticsRoute) { launchSingleTop = true }
                                }
                            )
                        }
                        composable<WorkspaceRoute> {
                            WorkspaceHubScreen(
                                workspaceSnapshot = workspaceSnapshot,
                                deviceContacts = deviceContacts,
                                hasAccessToken = !workspaceToken.isNullOrBlank(),
                                onWorkspaceTokenObtained = viewModel::onWorkspaceTokenReceived,
                                onRefreshWorkspace = {
                                    workspaceToken?.let { viewModel.refreshWorkspaceWithToken(it) }
                                },
                                onRefreshContacts = viewModel::refreshDeviceContacts,
                                onExecuteAction = viewModel::triggerActionCard,
                                onSaveKeepNote = { title, body ->
                                    viewModel.addEncryptedNote(title, body, "keep_note")
                                },
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                        composable<VaultRoute> {
                            if (preferences.biometricVaultLock && !isVaultUnlocked) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(24.dp),
                                    verticalArrangement = Arrangement.Center,
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Fingerprint,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(56.dp)
                                    )
                                    Spacer(modifier = Modifier.height(16.dp))
                                    Text(
                                        text = "Private Data Locked",
                                        style = MaterialTheme.typography.titleLarge
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Button(onClick = { requestBiometricUnlock {} }) {
                                        Text(stringResource(R.string.biometric_unlock_button))
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    TextButton(onClick = { navController.popBackStack() }) {
                                        Text(stringResource(R.string.back_to_settings))
                                    }
                                }
                            } else {
                                VaultMemoryScreen(
                                    searchQuery = vaultSearchQuery,
                                    vaultItems = vaultItems,
                                    memories = memories,
                                    connectedDevices = connectedDevices,
                                    pendingSyncCount = pendingSyncCount,
                                    hasDriveAccess = !workspaceToken.isNullOrBlank(),
                                    driveSnapshots = workspaceSnapshot.driveSnapshots,
                                    isBackupBusy = isDriveBackupBusy,
                                    backupStatusMessage = statusBanner,
                                    onSearchQueryChange = viewModel::updateVaultSearch,
                                    onAddVaultNote = { title, body ->
                                        viewModel.addEncryptedNote(title, body, "keep_note")
                                    },
                                    onAddMemory = { text ->
                                        viewModel.addEncryptedMemory(text, "preference", 4)
                                    },
                                    onDeleteVaultItem = viewModel::deleteVaultItem,
                                    onDeleteMemory = viewModel::deleteMemory,
                                    onBuildSnapshotJson = viewModel::buildEncryptedSnapshotJson,
                                    onBackupToDrive = viewModel::exportEncryptedSnapshotToDrive,
                                    onRestoreFromDrive = viewModel::restoreEncryptedSnapshotFromDrive,
                                    onRestoreFromLocalJson = viewModel::importEncryptedSnapshotFromJson,
                                    onNavigateBack = { navController.popBackStack() }
                                )
                            }
                        }
                        composable<ImageStudioRoute> {
                            ImageStudioScreen(
                                uiState = imageStudioState,
                                initialPrompt = pendingStudioPrompt,
                                onGenerateOrEdit = viewModel::generateOrEditStudioImage,
                                onNavigateBack = {
                                    viewModel.clearPendingStudioPrompt()
                                    navController.popBackStack()
                                }
                            )
                        }
                        composable<MapsExplorerRoute> {
                            MapsExplorerScreen(
                                uiState = mapsExplorerState,
                                onUpdateLocation = viewModel::updateExplorerLocation,
                                onSearchNearby = viewModel::searchMapsExplorer,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                        composable<CapabilitiesRoute> {
                            CapabilitiesScreen(
                                onTryCommand = { example ->
                                    navController.popBackStack()
                                    viewModel.submitCommand(example)
                                },
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                        composable<DiagnosticsRoute> {
                            DiagnosticsScreen(
                                logs = diagnosticsLogs,
                                usageSnapshots = modelUsageSnapshots,
                                testResults = modelTestResults,
                                isTestingModels = isTestingModels,
                                onTestModels = viewModel::runModelDiagnosticsTest,
                                onClearLogs = viewModel::clearDiagnosticsLogs,
                                onNavigateBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }

    // Smooth just-in-time friendly rationale for Reminder Notifications (Android 13+)
    if (needsNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        AlertDialog(
            onDismissRequest = { viewModel.onNotificationPermissionResult(false) },
            title = { Text(stringResource(R.string.permission_notifications_title)) },
            text = { Text(stringResource(R.string.permission_notifications_rationale)) },
            confirmButton = {
                Button(
                    onClick = {
                        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    },
                    modifier = Modifier.testTag("allow_notifications_rationale_button")
                ) {
                    Text(stringResource(R.string.permission_allow_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onNotificationPermissionResult(false) }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    } else if (needsExactAlarmPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        // Smooth just-in-time friendly rationale for Exact Alarms (Android 12+, asked only once)
        AlertDialog(
            onDismissRequest = { viewModel.onExactAlarmPromptHandled() },
            title = { Text(stringResource(R.string.permission_exact_alarm_title)) },
            text = { Text(stringResource(R.string.permission_exact_alarm_rationale)) },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.onExactAlarmPromptHandled()
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                    Uri.parse("package:${context.packageName}")
                                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        }
                    },
                    modifier = Modifier.testTag("allow_exact_alarm_rationale_button")
                ) {
                    Text(stringResource(R.string.permission_open_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onExactAlarmPromptHandled() }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    } else if (pendingLocationAction != null) {
        AlertDialog(
            onDismissRequest = { viewModel.onLocationPermissionResult(false) },
            title = { Text(stringResource(R.string.permission_location_title)) },
            text = { Text(stringResource(R.string.permission_location_rationale)) },
            confirmButton = {
                Button(
                    onClick = {
                        locationPermissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    },
                    modifier = Modifier.testTag("allow_location_rationale_button")
                ) {
                    Text(stringResource(R.string.permission_allow_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onLocationPermissionResult(false) }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    } else if (needsBluetoothPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        AlertDialog(
            onDismissRequest = { viewModel.onBluetoothPermissionResult(false) },
            title = { Text(stringResource(R.string.permission_bluetooth_title)) },
            text = { Text(stringResource(R.string.permission_bluetooth_rationale)) },
            confirmButton = {
                Button(
                    onClick = {
                        bluetoothPermissionLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                    },
                    modifier = Modifier.testTag("allow_bluetooth_rationale_button")
                ) {
                    Text(stringResource(R.string.permission_allow_action))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onBluetoothPermissionResult(false) }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    } else if (needsWriteSettingsPermission) {
        AlertDialog(
            onDismissRequest = { viewModel.onWriteSettingsPromptHandled(false) },
            title = { Text(stringResource(R.string.permission_write_settings_title)) },
            text = { Text(stringResource(R.string.permission_write_settings_rationale)) },
            confirmButton = {
                Button(
                    onClick = { viewModel.onWriteSettingsPromptHandled(true) },
                    modifier = Modifier.testTag("allow_write_settings_rationale_button")
                ) {
                    Text(stringResource(R.string.permission_open_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onWriteSettingsPromptHandled(false) }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    } else if (needsDndPolicyPermission) {
        AlertDialog(
            onDismissRequest = { viewModel.onDndPolicyPromptHandled(false) },
            title = { Text(stringResource(R.string.permission_dnd_title)) },
            text = { Text(stringResource(R.string.permission_dnd_rationale)) },
            confirmButton = {
                Button(
                    onClick = { viewModel.onDndPolicyPromptHandled(true) },
                    modifier = Modifier.testTag("allow_dnd_rationale_button")
                ) {
                    Text(stringResource(R.string.permission_open_settings))
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.onDndPolicyPromptHandled(false) }) {
                    Text(stringResource(R.string.permission_not_now))
                }
            }
        )
    }
}

private fun isDeviceOnline(context: Context): Boolean {
    val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
    val network = cm.activeNetwork ?: return false
    val caps = cm.getNetworkCapabilities(network) ?: return false
    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
