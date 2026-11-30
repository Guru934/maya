package com.example.core.voice

import android.annotation.SuppressLint
import android.content.Context
import android.os.SystemClock
import android.util.Log
import com.example.core.errors.FriendlyErrorClassifier
import com.example.core.intent.ActionExecutionResult
import com.example.core.intent.AssistantAction
import com.example.core.tools.DeviceClockTool
import com.example.data.local.AssistantLanguage
import com.example.data.local.LiveReplyPace
import com.example.data.remote.ChatbotRole
import com.example.data.remote.MayaDiagnosticsStore
import com.example.data.remote.MayaModelConfig
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ActivityDetectionConfig
import com.google.firebase.ai.type.AudioTranscriptionConfig
import com.google.firebase.ai.type.ContextWindowCompressionConfig
import com.google.firebase.ai.type.FunctionCallPart
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.FunctionResponsePart
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.InlineData
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.LiveServerContent
import com.google.firebase.ai.type.LiveServerGoAway
import com.google.firebase.ai.type.LiveServerToolCall
import com.google.firebase.ai.type.LiveServerToolCallCancellation
import com.google.firebase.ai.type.LiveSession
import com.google.firebase.ai.type.LiveSessionResumptionUpdate
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.RealtimeInputConfig
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.SessionResumptionConfig
import com.google.firebase.ai.type.SlidingWindow
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.liveGenerationConfig
import com.google.firebase.ai.type.realtimeInputConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import java.util.UUID

enum class MayaLiveVoice(val id: String, val label: String) {
    AOEDE("AOEDE", "Aoede (Warm)"),
    KORE("KORE", "Kore (Crisp)"),
    ZEPHYR("ZEPHYR", "Zephyr (Bright)"),
    PUCK("PUCK", "Puck (Playful)")
}

data class LiveActionLogItem(
    val id: String = UUID.randomUUID().toString().take(8),
    val summary: String,
    val detail: String,
    val success: Boolean,
    val timestampMillis: Long = System.currentTimeMillis()
)

data class LiveTranscriptTurn(
    val role: String, // "user" or "assistant"
    val text: String,
    val timestampMillis: Long = System.currentTimeMillis(),
    val id: String = UUID.randomUUID().toString().take(8)
)

data class LiveSessionUiState(
    val isConnecting: Boolean = false,
    val isReconnecting: Boolean = false,
    val isLive: Boolean = false,
    val isMuted: Boolean = false,
    val isPrewarmed: Boolean = false,
    val audioLevel: Float = 0f,
    val isMayaSpeaking: Boolean = false,
    val isMayaThinking: Boolean = false,
    val isCarMode: Boolean = false,
    val isCameraStreaming: Boolean = false,
    val keepScreenOn: Boolean = true,
    val replyPace: LiveReplyPace = LiveReplyPace.NORMAL,
    val silenceSecondsRemaining: Int = DEFAULT_SILENCE_AUTO_STOP_SECONDS,
    val sessionResumptionActive: Boolean = false,
    val activeModelName: String = "",
    val selectedVoice: MayaLiveVoice = MayaLiveVoice.AOEDE,
    val statusText: String = "",
    val userCaption: String = "",
    val mayaCaption: String = "",
    val transcriptHistory: List<LiveTranscriptTurn> = emptyList(),
    val acknowledgementHint: String? = null,
    val lastError: String? = null,
    val recentActions: List<LiveActionLogItem> = emptyList()
) {
    companion object {
        const val DEFAULT_SILENCE_AUTO_STOP_SECONDS = 120
    }
}

/**
 * Real-time full-duplex bidirectional voice & camera streaming engine for Maya powered by
 * Firebase AI Logic Gemini Live API.
 *
 * Features:
 * - Session resumption (`SessionResumptionConfig` + `LiveSessionResumptionUpdate` + `LiveServerGoAway`)
 *   and sliding-window `ContextWindowCompressionConfig` for unlimited long conversations.
 * - Automatic seamless reconnection preserving conversation context + "Reconnecting..." chip.
 * - Instant barge-in via full-duplex AEC/NS `LiveFullDuplexAudioEngine` + server interruption flush.
 * - Tunable Voice Activity Detection (`Patient` / `Normal` / `Fast`) via `RealtimeInputConfig`.
 * - Natural spoken acknowledgements before slow tool actions so there is no dead silence.
 * - Live camera frame streaming (`sendVideoFrame`) at ~1 FPS for "Show Maya".
 * - Battery-safe 2-minute silence auto-stop (automatically paused in Car / Hands-free mode).
 * - Pre-warming on app startup for fast first reply.
 */
@OptIn(PublicPreviewAPI::class)
class GeminiLiveVoiceManager(
    private val appContext: Context? = null
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _state = MutableStateFlow(LiveSessionUiState())
    val state: StateFlow<LiveSessionUiState> = _state.asStateFlow()

    private val audioEngine = LiveFullDuplexAudioEngine(appContext)
    private val cachedLiveTools by lazy { listOf(buildMayaLiveTools()) }

    private var activeSession: LiveSession? = null
    private var liveJob: Job? = null
    private var silenceWatchdogJob: Job? = null
    private var audioDecayJob: Job? = null
    private var activeActionExecutor: ((AssistantAction) -> ActionExecutionResult)? = null
    private var onSessionEndedCallback: ((List<LiveTranscriptTurn>) -> Unit)? = null
    private var onAcknowledgementCallback: ((String, AssistantLanguage) -> Unit)? = null
    private var onAutoStoppedCallback: ((String) -> Unit)? = null
    private var onConsumeThinkHarderOnceCallback: (() -> Unit)? = null
    private var activeDiagnosticsStore: MayaDiagnosticsStore? = null

    @Volatile
    private var activeSessionHandle: String? = null

    @Volatile
    private var lastActivityElapsedMs: Long = 0L

    @Volatile
    private var currentLanguage: AssistantLanguage = AssistantLanguage.BILINGUAL

    private val transcriptLock = Any()
    private val sessionTranscript = mutableListOf<LiveTranscriptTurn>()

    fun selectVoice(voice: MayaLiveVoice) {
        _state.value = _state.value.copy(selectedVoice = voice)
    }

    fun setReplyPace(pace: LiveReplyPace) {
        _state.value = _state.value.copy(replyPace = pace)
    }

    fun setKeepScreenOn(enabled: Boolean) {
        _state.value = _state.value.copy(keepScreenOn = enabled)
    }

    fun setCarMode(enabled: Boolean) {
        _state.value = _state.value.copy(
            isCarMode = enabled,
            silenceSecondsRemaining = if (enabled) -1 else LiveSessionUiState.DEFAULT_SILENCE_AUTO_STOP_SECONDS
        )
        markActivity()
    }

    fun setCameraStreaming(enabled: Boolean) {
        _state.value = _state.value.copy(isCameraStreaming = enabled)
        if (enabled) markActivity()
    }

    fun clearError() {
        _state.value = _state.value.copy(lastError = null)
    }

    fun updateAudioLevel(level: Float) {
        if (!_state.value.isLive || _state.value.isMuted) return
        _state.value = _state.value.copy(audioLevel = level.coerceIn(0f, 1f))
    }

    /**
     * Pre-warms Firebase AI Live model definitions, tool schemas, and audio buffers
     * in the background when Maya opens so the first Live call connects fast.
     */
    fun prewarm(
        language: AssistantLanguage,
        replyPace: LiveReplyPace = LiveReplyPace.NORMAL
    ) {
        if (_state.value.isPrewarmed) return
        scope.launch {
            runCatching {
                cachedLiveTools // Warm tool schema tree
                buildLiveGenerationConfig(
                    voiceName = _state.value.selectedVoice.id,
                    replyPace = replyPace
                )
                Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
                    modelName = MODEL_LIVE_PRIMARY,
                    generationConfig = buildLiveGenerationConfig(
                        voiceName = _state.value.selectedVoice.id,
                        replyPace = replyPace
                    ),
                    tools = cachedLiveTools
                )
                _state.value = _state.value.copy(
                    isPrewarmed = true,
                    replyPace = replyPace
                )
                Log.d(TAG, "Gemini Live pre-warmed ($language, pace=${replyPace.code})")
            }.onFailure { err ->
                Log.d(TAG, "Pre-warm skipped: ${err.message}")
            }
        }
    }

    /**
     * Streams a single JPEG camera frame into the active Gemini Live session (~1 FPS).
     */
    fun sendVideoFrame(jpegBytes: ByteArray) {
        val session = activeSession ?: return
        if (!_state.value.isLive || !_state.value.isCameraStreaming || jpegBytes.isEmpty()) return
        markActivity()
        scope.launch {
            runCatching {
                session.sendVideoRealtime(InlineData(jpegBytes, "image/jpeg"))
            }.onFailure { err ->
                Log.w(TAG, "Failed sending live video frame: ${err.message}")
            }
        }
    }

    /**
     * Prompts Maya to briefly announce an incoming reminder aloud during an active
     * Live or Car / Hands-free session.
     */
    fun announceIncomingReminder(title: String) {
        val session = activeSession ?: return
        if (!_state.value.isLive || title.isBlank()) return
        markActivity()
        scope.launch {
            runCatching {
                val prompt = when (currentLanguage) {
                    AssistantLanguage.HINDI ->
                        "[सिस्टम रिमाइंडर अलर्ट]: उपयोगकर्ता को अभी यह रिमाइंडर एक छोटे वाक्य में बोलकर बताएं: $title"
                    else ->
                        "[SYSTEM REMINDER ALERT]: Briefly announce this reminder aloud to the user right now in one short friendly sentence: $title"
                }
                session.send(
                    content("user") { text(prompt) },
                    turnComplete = true
                )
            }.onFailure { err ->
                Log.w(TAG, "Failed announcing reminder in Live session: ${err.message}")
            }
        }
    }

    /**
     * Connects to the Gemini Live API with session resumption, context compression,
     * tuned VAD, and full-duplex AEC audio for natural barge-in conversations.
     */
    @SuppressLint("MissingPermission")
    fun startSession(
        language: AssistantLanguage,
        role: ChatbotRole,
        contactNames: List<String>,
        installedApps: List<String>,
        memoryContext: List<String>,
        workspaceContext: String,
        replyPace: LiveReplyPace = _state.value.replyPace,
        carMode: Boolean = false,
        keepScreenOn: Boolean = _state.value.keepScreenOn,
        thinkHarderOnce: Boolean = false,
        diagnosticsStore: MayaDiagnosticsStore? = null,
        onConsumeThinkHarderOnce: () -> Unit = {},
        onExecuteAction: (AssistantAction) -> ActionExecutionResult,
        onSessionEnded: (List<LiveTranscriptTurn>) -> Unit = {},
        onSpeakAcknowledgement: (String, AssistantLanguage) -> Unit = { _, _ -> },
        onAutoStopped: (String) -> Unit = {}
    ) {
        if (_state.value.isConnecting || _state.value.isLive) {
            if (carMode && !_state.value.isCarMode) {
                setCarMode(true)
            }
            return
        }

        currentLanguage = language
        activeActionExecutor = onExecuteAction
        onSessionEndedCallback = onSessionEnded
        onAcknowledgementCallback = onSpeakAcknowledgement
        onAutoStoppedCallback = onAutoStopped
        onConsumeThinkHarderOnceCallback = if (thinkHarderOnce) onConsumeThinkHarderOnce else null
        activeDiagnosticsStore = diagnosticsStore
        activeSessionHandle = null
        synchronized(transcriptLock) { sessionTranscript.clear() }
        markActivity()

        liveJob?.cancel()
        silenceWatchdogJob?.cancel()

        liveJob = scope.launch {
            val baseSystemPrompt = buildLiveSystemInstruction(
                language = language,
                role = role,
                contactNames = contactNames,
                installedApps = installedApps,
                memoryContext = memoryContext.take(MayaModelConfig.MAX_MEMORIES_IN_PROMPT),
                workspaceContext = workspaceContext,
                carMode = carMode,
                replyPace = replyPace,
                thinkHarderOnce = thinkHarderOnce
            )

            val voiceName = _state.value.selectedVoice.id
            val primaryLiveModel = if (thinkHarderOnce) {
                MayaModelConfig.LIVE_THINK_HARDER_MODEL
            } else {
                MayaModelConfig.LIVE_PRIMARY_MODEL
            }
            val modelsToTry = listOf(primaryLiveModel, MayaModelConfig.LIVE_FALLBACK_MODEL).distinct()
            var reconnectAttempts = 0

            while (isActive) {
                val isRetry = reconnectAttempts > 0
                val existingHistory = snapshotTranscript()
                val promptForConnection = if (isRetry && activeSessionHandle == null && existingHistory.isNotEmpty()) {
                    buildReconnectFallbackPrompt(baseSystemPrompt, existingHistory)
                } else {
                    baseSystemPrompt
                }

                _state.value = _state.value.copy(
                    isConnecting = !isRetry,
                    isReconnecting = isRetry,
                    isLive = false,
                    isMuted = false,
                    isMayaThinking = false,
                    isMayaSpeaking = false,
                    isCarMode = carMode || _state.value.isCarMode,
                    keepScreenOn = keepScreenOn,
                    replyPace = replyPace,
                    silenceSecondsRemaining = if (carMode || _state.value.isCarMode) -1 else LiveSessionUiState.DEFAULT_SILENCE_AUTO_STOP_SECONDS,
                    lastError = null,
                    statusText = if (isRetry) "Reconnecting…" else "Connecting to Maya…",
                    userCaption = if (isRetry) _state.value.userCaption else "",
                    mayaCaption = if (isRetry) _state.value.mayaCaption else "",
                    transcriptHistory = if (isRetry) existingHistory else emptyList(),
                    recentActions = if (isRetry) _state.value.recentActions else emptyList()
                )

                val genConfig = buildLiveGenerationConfig(
                    voiceName = voiceName,
                    replyPace = replyPace
                )
                val resumptionConfig = activeSessionHandle?.let {
                    SessionResumptionConfig(handle = it)
                } ?: SessionResumptionConfig()

                var connectedSession: LiveSession? = null
                var chosenModel = MODEL_LIVE_PRIMARY
                var lastConnectError: Throwable? = null

                for (modelId in modelsToTry) {
                    val connectStart = System.currentTimeMillis()
                    try {
                        val liveModel = Firebase.ai(backend = GenerativeBackend.googleAI()).liveModel(
                            modelName = modelId,
                            generationConfig = genConfig,
                            systemInstruction = content { text(promptForConnection) },
                            tools = cachedLiveTools
                        )
                        connectedSession = withTimeout(15_000L) {
                            try {
                                liveModel.connect(sessionResumption = resumptionConfig)
                            } catch (resumeErr: Exception) {
                                // If an expired handle fails handshake, cleanly fall back to a fresh
                                // resumable session with transcript context already in systemInstruction.
                                if (activeSessionHandle != null) {
                                    Log.w(TAG, "Session handle expired; starting fresh resumable session")
                                    activeSessionHandle = null
                                    liveModel.connect(sessionResumption = SessionResumptionConfig())
                                } else {
                                    throw resumeErr
                                }
                            }
                        }
                        chosenModel = modelId
                        activeDiagnosticsStore?.recordRequest(
                            path = if (thinkHarderOnce) "Live (Think Harder)" else "Live",
                            modelId = modelId,
                            latencyMs = System.currentTimeMillis() - connectStart,
                            success = true,
                            promptPreview = if (carMode) "Car mode Live session" else "Live voice session"
                        )
                        break
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        Log.w(TAG, "Gemini Live connect failed for $modelId: ${e.message}", e)
                        activeDiagnosticsStore?.recordRequest(
                            path = if (thinkHarderOnce) "Live (Think Harder)" else "Live",
                            modelId = modelId,
                            latencyMs = System.currentTimeMillis() - connectStart,
                            success = false,
                            errorCode = FriendlyErrorClassifier.extractErrorCode(e),
                            errorMessage = FriendlyErrorClassifier.extractShortReason(e),
                            promptPreview = "Live voice connect"
                        )
                        lastConnectError = e
                    }
                }

                if (connectedSession == null) {
                    consumeThinkHarderOnceIfPending()
                    val friendly = FriendlyErrorClassifier.classify(lastConnectError, isOnline = true)
                    _state.value = _state.value.copy(
                        isConnecting = false,
                        isReconnecting = false,
                        isLive = false,
                        isCameraStreaming = false,
                        lastError = friendly.message,
                        statusText = ""
                    )
                    return@launch
                }

                activeSession = connectedSession
                markActivity()
                reconnectAttempts = 0

                _state.value = _state.value.copy(
                    isConnecting = false,
                    isReconnecting = false,
                    isLive = true,
                    isMuted = false,
                    isMayaThinking = false,
                    activeModelName = chosenModel,
                    statusText = "Listening… talk naturally anytime"
                )

                startSilenceWatchdog()

                var proactiveReconnectRequested = false
                try {
                    val audioStarted = audioEngine.start(
                        scope = this,
                        onPcmChunkCaptured = { pcmBytes, rms ->
                            if (!_state.value.isMuted) {
                                if (rms > 0.08f) {
                                    markActivity()
                                    if (!_state.value.isMayaSpeaking) {
                                        _state.value = _state.value.copy(audioLevel = rms.coerceIn(0.12f, 1f))
                                    }
                                }
                                runCatching {
                                    connectedSession.sendAudioRealtime(
                                        InlineData(pcmBytes, LiveFullDuplexAudioEngine.INPUT_MIME_TYPE)
                                    )
                                }
                            }
                        },
                        onLocalBargeInDetected = {
                            markActivity()
                            _state.value = _state.value.copy(
                                isMayaSpeaking = false,
                                isMayaThinking = false,
                                statusText = "Listening…"
                            )
                        }
                    )

                    if (!audioStarted) {
                        throw IllegalStateException("Microphone is unavailable or in use by another app.")
                    }

                    connectedSession.receive().collect { serverMessage ->
                        when (serverMessage) {
                            is LiveSessionResumptionUpdate -> {
                                if (serverMessage.resumable == true && !serverMessage.newHandle.isNullOrBlank()) {
                                    activeSessionHandle = serverMessage.newHandle
                                    _state.value = _state.value.copy(sessionResumptionActive = true)
                                }
                            }

                            is LiveServerGoAway -> {
                                Log.i(TAG, "Received LiveServerGoAway — proactively resuming session seamlessly")
                                proactiveReconnectRequested = true
                                throw ProactiveReconnectSignal()
                            }

                            is LiveServerContent -> {
                                handleLiveServerContent(serverMessage)
                            }

                            is LiveServerToolCall -> {
                                handleLiveServerToolCall(connectedSession, serverMessage)
                            }

                            is LiveServerToolCallCancellation -> {
                                _state.value = _state.value.copy(
                                    isMayaThinking = false,
                                    acknowledgementHint = null
                                )
                            }

                            else -> Unit
                        }
                    }

                    // Stream closed naturally; if we have a handle and user did not stop, reconnect smoothly
                    if (_state.value.isLive) {
                        proactiveReconnectRequested = true
                        throw ProactiveReconnectSignal()
                    }
                    break
                } catch (e: CancellationException) {
                    audioEngine.stop()
                    closeSessionInternal()
                    throw e
                } catch (e: ProactiveReconnectSignal) {
                    audioEngine.stop()
                    closeSessionInternal()
                    reconnectAttempts = 1
                    _state.value = _state.value.copy(
                        isConnecting = false,
                        isReconnecting = true,
                        isLive = false,
                        isMayaSpeaking = false,
                        isMayaThinking = false,
                        statusText = "Reconnecting…"
                    )
                    delay(350L)
                    continue
                } catch (e: Exception) {
                    Log.e(TAG, "Live audio conversation interrupted (attempt $reconnectAttempts)", e)
                    audioEngine.stop()
                    closeSessionInternal()

                    val shouldRetry = (proactiveReconnectRequested ||
                        reconnectAttempts < MAX_RECONNECT_ATTEMPTS &&
                        (activeSessionHandle != null || FriendlyErrorClassifier.isRetryableLiveDrop(e)))

                    if (shouldRetry) {
                        reconnectAttempts++
                        _state.value = _state.value.copy(
                            isConnecting = false,
                            isReconnecting = true,
                            isLive = false,
                            isMayaSpeaking = false,
                            isMayaThinking = false,
                            statusText = "Reconnecting…"
                        )
                        delay(reconnectAttempts * 1_000L)
                        continue
                    }

                    flushTranscriptToCaller()
                    consumeThinkHarderOnceIfPending()
                    val friendly = FriendlyErrorClassifier.classify(e, isOnline = true)
                    _state.value = _state.value.copy(
                        isConnecting = false,
                        isReconnecting = false,
                        isLive = false,
                        isMuted = false,
                        isMayaSpeaking = false,
                        isMayaThinking = false,
                        isCameraStreaming = false,
                        lastError = friendly.message,
                        statusText = ""
                    )
                    break
                }
            }
            consumeThinkHarderOnceIfPending()
        }
    }

    private fun handleLiveServerContent(serverContent: LiveServerContent) {
        // 1. Instant barge-in: stop playback audio immediately and clear buffered PCM
        if (serverContent.interrupted) {
            audioEngine.interruptPlaybackImmediately()
            markActivity()
            _state.value = _state.value.copy(
                isMayaSpeaking = false,
                isMayaThinking = false,
                acknowledgementHint = null,
                statusText = "Listening…"
            )
        }

        val inputText = serverContent.inputTranscription?.text?.trim().orEmpty()
        val outputText = serverContent.outputTranscription?.text?.trim().orEmpty()

        if (inputText.isNotBlank()) {
            markActivity()
            if (_state.value.isMayaSpeaking) {
                audioEngine.interruptPlaybackImmediately()
            }
            recordTranscriptChunk(userText = inputText, mayaText = "")
            _state.value = _state.value.copy(
                isMayaSpeaking = false,
                isMayaThinking = true
            )
        }

        // 2. Stream received PCM audio chunks directly to AudioTrack
        val parts = serverContent.content?.parts.orEmpty()
        for (part in parts) {
            if (part is InlineDataPart && part.mimeType.startsWith("audio/", ignoreCase = true)) {
                markActivity()
                val rms = audioEngine.writePlaybackPcm(part.inlineData)
                _state.value = _state.value.copy(
                    isMayaThinking = false,
                    isMayaSpeaking = true,
                    acknowledgementHint = null,
                    audioLevel = maxOf(rms, 0.24f)
                )
            }
        }

        if (outputText.isNotBlank()) {
            markActivity()
            recordTranscriptChunk(userText = "", mayaText = outputText)
            _state.value = _state.value.copy(
                isMayaThinking = false,
                acknowledgementHint = null
            )
        }

        if (serverContent.turnComplete) {
            audioEngine.markMayaTurnComplete()
            _state.value = _state.value.copy(
                isMayaSpeaking = false,
                isMayaThinking = false,
                acknowledgementHint = null,
                audioLevel = 0.14f,
                statusText = "Listening… talk naturally anytime"
            )
        }
    }

    private suspend fun handleLiveServerToolCall(
        session: LiveSession,
        toolCall: LiveServerToolCall
    ) {
        val calls = toolCall.functionCalls
        if (calls.isEmpty()) return
        markActivity()

        _state.value = _state.value.copy(isMayaThinking = true)

        // Emit a natural short spoken acknowledgement before slow tool actions so there's no dead silence
        val hasSlowTool = calls.any { it.name in SLOW_LIVE_TOOLS }
        if (hasSlowTool) {
            val ack = pickNaturalAcknowledgement(currentLanguage)
            _state.value = _state.value.copy(acknowledgementHint = ack)
            onAcknowledgementCallback?.invoke(ack, currentLanguage)
        }

        val responses = calls.map { callPart ->
            handleLiveFunctionCall(callPart)
        }

        runCatching {
            session.sendFunctionResponse(responses)
        }.onFailure { err ->
            Log.w(TAG, "Failed sending Live tool response: ${err.message}")
        }
    }

    private fun startSilenceWatchdog() {
        silenceWatchdogJob?.cancel()
        silenceWatchdogJob = scope.launch {
            while (isActive) {
                delay(1_000L)
                val current = _state.value
                if (!current.isLive) continue
                if (current.isCarMode) {
                    if (current.silenceSecondsRemaining != -1) {
                        _state.value = current.copy(silenceSecondsRemaining = -1)
                    }
                    continue
                }
                if (current.isMayaSpeaking || current.isMayaThinking || current.isCameraStreaming) {
                    markActivity()
                    continue
                }

                val elapsedSec = ((SystemClock.elapsedRealtime() - lastActivityElapsedMs) / 1_000L).toInt()
                val remaining = (LiveSessionUiState.DEFAULT_SILENCE_AUTO_STOP_SECONDS - elapsedSec)
                    .coerceAtLeast(0)
                if (remaining != current.silenceSecondsRemaining) {
                    _state.value = current.copy(silenceSecondsRemaining = remaining)
                }

                if (remaining == 0) {
                    val notice = "Stopped Live after 2 minutes of silence to save battery."
                    val autoStopCb = onAutoStoppedCallback
                    stopSession()
                    autoStopCb?.invoke(notice)
                    break
                }
            }
        }
    }

    internal fun markActivity(nowElapsedMs: Long = SystemClock.elapsedRealtime()) {
        lastActivityElapsedMs = nowElapsedMs
        val current = _state.value
        if (!current.isCarMode && current.silenceSecondsRemaining != LiveSessionUiState.DEFAULT_SILENCE_AUTO_STOP_SECONDS) {
            _state.value = current.copy(
                silenceSecondsRemaining = LiveSessionUiState.DEFAULT_SILENCE_AUTO_STOP_SECONDS
            )
        }
    }

    fun toggleMute() {
        if (!_state.value.isLive) return
        val nextMuted = !_state.value.isMuted
        audioEngine.setMuted(nextMuted)
        if (!nextMuted) markActivity()
        _state.value = _state.value.copy(
            isMuted = nextMuted,
            audioLevel = if (nextMuted) 0f else 0.15f,
            statusText = if (nextMuted) "Microphone muted" else "Listening… talk naturally anytime"
        )
    }

    fun stopSession() {
        flushTranscriptToCaller()
        consumeThinkHarderOnceIfPending()
        silenceWatchdogJob?.cancel()
        silenceWatchdogJob = null
        audioDecayJob?.cancel()
        audioDecayJob = null
        liveJob?.cancel()
        liveJob = null
        activeActionExecutor = null
        onSessionEndedCallback = null
        onAcknowledgementCallback = null
        onAutoStoppedCallback = null
        activeSessionHandle = null
        audioEngine.stop()
        scope.launch {
            closeSessionInternal()
        }
        _state.value = _state.value.copy(
            isConnecting = false,
            isReconnecting = false,
            isLive = false,
            isMuted = false,
            isMayaSpeaking = false,
            isMayaThinking = false,
            isCarMode = false,
            isCameraStreaming = false,
            sessionResumptionActive = false,
            silenceSecondsRemaining = LiveSessionUiState.DEFAULT_SILENCE_AUTO_STOP_SECONDS,
            audioLevel = 0f,
            activeModelName = "",
            statusText = "",
            userCaption = "",
            mayaCaption = "",
            transcriptHistory = emptyList(),
            acknowledgementHint = null
        )
    }

    internal fun recordTranscriptChunk(userText: String, mayaText: String) {
        if (userText.isBlank() && mayaText.isBlank()) return
        markActivity()
        val updatedHistory = synchronized(transcriptLock) {
            if (userText.isNotBlank()) {
                appendOrMergeTurn("user", userText)
            }
            if (mayaText.isNotBlank()) {
                appendOrMergeTurn("assistant", mayaText)
            }
            sessionTranscript.toList()
        }
        val speechIntensity = ((maxOf(userText.length, mayaText.length).coerceIn(4, 48)) / 48f)
            .let { 0.42f + it * 0.56f }
        _state.value = _state.value.copy(
            userCaption = if (userText.isNotBlank()) currentTurnText("user", userText) else _state.value.userCaption,
            mayaCaption = if (mayaText.isNotBlank()) currentTurnText("assistant", mayaText) else _state.value.mayaCaption,
            transcriptHistory = updatedHistory
        )
        pulseLiveAudioLevel(peak = speechIntensity, mayaSpeaking = mayaText.isNotBlank())
    }

    private fun pulseLiveAudioLevel(peak: Float, mayaSpeaking: Boolean) {
        if (!_state.value.isLive || _state.value.isMuted) return
        _state.value = _state.value.copy(
            audioLevel = peak.coerceIn(0.15f, 1f),
            isMayaSpeaking = mayaSpeaking
        )
        audioDecayJob?.cancel()
        audioDecayJob = scope.launch {
            var level = peak.coerceIn(0.15f, 1f)
            while (level > 0.12f && _state.value.isLive && !_state.value.isMuted) {
                delay(110L)
                level *= 0.78f
                _state.value = _state.value.copy(
                    audioLevel = if (level <= 0.14f) 0.12f else level,
                    isMayaSpeaking = if (level <= 0.18f) false else _state.value.isMayaSpeaking
                )
            }
        }
    }

    private fun appendOrMergeTurn(role: String, chunk: String) {
        val clean = chunk.trim()
        if (clean.isBlank()) return
        val last = sessionTranscript.lastOrNull()
        if (last != null && last.role == role) {
            val merged = when {
                clean.startsWith(last.text) -> clean
                last.text.endsWith(clean) -> last.text
                else -> "${last.text} $clean".replace(Regex("\\s+"), " ").trim()
            }
            sessionTranscript[sessionTranscript.lastIndex] = last.copy(text = merged)
        } else {
            sessionTranscript.add(LiveTranscriptTurn(role = role, text = clean))
        }
    }

    private fun currentTurnText(role: String, fallback: String): String {
        return synchronized(transcriptLock) {
            sessionTranscript.lastOrNull { it.role == role }?.text ?: fallback
        }
    }

    internal fun snapshotTranscript(): List<LiveTranscriptTurn> = synchronized(transcriptLock) {
        sessionTranscript.toList()
    }

    private fun flushTranscriptToCaller() {
        val snapshot = synchronized(transcriptLock) {
            val copy = sessionTranscript.filter { it.text.isNotBlank() }
            sessionTranscript.clear()
            copy
        }
        if (snapshot.isNotEmpty()) {
            val cb = onSessionEndedCallback
            onSessionEndedCallback = null
            cb?.invoke(snapshot)
        }
    }

    private suspend fun closeSessionInternal() {
        val session = activeSession
        activeSession = null
        if (session != null) {
            runCatching { session.close() }
        }
    }

    internal fun handleLiveFunctionCall(callPart: FunctionCallPart): FunctionResponsePart {
        val action = mapFunctionCallToAction(callPart.name, callPart.args)
        if (action == AssistantAction.None) {
            return FunctionResponsePart(
                name = callPart.name,
                response = JsonObject(
                    mapOf(
                        "success" to JsonPrimitive(false),
                        "message" to JsonPrimitive("Unknown or incomplete tool call: ${callPart.name}")
                    )
                )
            )
        }

        val executor = activeActionExecutor
        val result = if (executor != null) {
            runCatching { executor.invoke(action) }.getOrElse { err ->
                ActionExecutionResult(
                    success = false,
                    message = err.localizedMessage ?: "Failed to execute ${action.summary}"
                )
            }
        } else {
            ActionExecutionResult(false, "Action executor unavailable.")
        }

        val logEntry = LiveActionLogItem(
            summary = action.summary.ifBlank { callPart.name },
            detail = result.message,
            success = result.success
        )
        _state.value = _state.value.copy(
            recentActions = (listOf(logEntry) + _state.value.recentActions).take(6)
        )

        return FunctionResponsePart(
            name = callPart.name,
            response = JsonObject(
                mapOf(
                    "success" to JsonPrimitive(result.success),
                    "message" to JsonPrimitive(result.message),
                    "needsContactsPermission" to JsonPrimitive(result.needsContactsPermission),
                    "needsNotificationPermission" to JsonPrimitive(result.needsNotificationPermission),
                    "needsLocationPermission" to JsonPrimitive(result.needsLocationPermission),
                    "needsBluetoothPermission" to JsonPrimitive(result.needsBluetoothPermission),
                    "needsWriteSettingsPermission" to JsonPrimitive(result.needsWriteSettingsPermission),
                    "needsDndPolicyPermission" to JsonPrimitive(result.needsDndPolicyPermission)
                )
            )
        )
    }

    private fun consumeThinkHarderOnceIfPending() {
        val cb = onConsumeThinkHarderOnceCallback
        onConsumeThinkHarderOnceCallback = null
        cb?.invoke()
    }

    private class ProactiveReconnectSignal : Exception("Seamless Live session refresh")

    companion object {
        private const val TAG = "GeminiLiveVoiceManager"
        private const val MAX_RECONNECT_ATTEMPTS = 4

        const val MODEL_LIVE_PRIMARY = MayaModelConfig.LIVE_PRIMARY_MODEL
        const val MODEL_LIVE_FALLBACK = MayaModelConfig.LIVE_FALLBACK_MODEL

        val SLOW_LIVE_TOOLS: Set<String> = setOf(
            "web_search_summary",
            "brief_me",
            "workspace_briefing",
            "generate_image",
            "create_calendar_event",
            "where_am_i",
            "share_location",
            "send_gmail"
        )

        fun pickNaturalAcknowledgement(language: AssistantLanguage): String = when (language) {
            AssistantLanguage.HINDI -> "जी, एक सेकंड…"
            AssistantLanguage.ENGLISH -> "Sure, one second…"
            AssistantLanguage.BILINGUAL -> "Okay, one second…"
        }

        fun formatCountdown(seconds: Int): String {
            val safe = seconds.coerceAtLeast(0)
            val mins = safe / 60
            val secs = safe % 60
            return "$mins:${secs.toString().padStart(2, '0')}"
        }

        fun buildLiveGenerationConfig(
            voiceName: String,
            replyPace: LiveReplyPace
        ) = liveGenerationConfig {
            responseModality = ResponseModality.AUDIO
            speechConfig = SpeechConfig(voice = Voice(voiceName))
            inputAudioTranscription = AudioTranscriptionConfig()
            outputAudioTranscription = AudioTranscriptionConfig()
            contextWindowCompression = ContextWindowCompressionConfig(
                triggerTokens = 28_000,
                slidingWindow = SlidingWindow(targetTokens = 16_000)
            )
            realtimeInputConfig = realtimeInputConfig {
                automaticActivityDetection = ActivityDetectionConfig.builder()
                    .setStartSensitivity(
                        when (replyPace) {
                            LiveReplyPace.PATIENT -> ActivityDetectionConfig.Sensitivity.LOW
                            LiveReplyPace.NORMAL -> ActivityDetectionConfig.Sensitivity.HIGH
                            LiveReplyPace.FAST -> ActivityDetectionConfig.Sensitivity.HIGH
                        }
                    )
                    .setEndSensitivity(
                        when (replyPace) {
                            LiveReplyPace.PATIENT -> ActivityDetectionConfig.Sensitivity.LOW
                            LiveReplyPace.NORMAL -> ActivityDetectionConfig.Sensitivity.LOW
                            LiveReplyPace.FAST -> ActivityDetectionConfig.Sensitivity.HIGH
                        }
                    )
                    .setPrefixPaddingMs(replyPace.prefixPaddingMs)
                    .setSilenceDurationMs(replyPace.silenceDurationMs)
                    .build()
                activityHandling = RealtimeInputConfig.ActivityHandling.INTERRUPT
                turnCoverage = RealtimeInputConfig.TurnCoverage.ONLY_ACTIVITY
            }
        }

        internal fun buildReconnectFallbackPrompt(
            basePrompt: String,
            recentTurns: List<LiveTranscriptTurn>
        ): String = buildString {
            appendLine(basePrompt)
            appendLine()
            appendLine("RESUMED CONVERSATION CONTEXT (continue seamlessly without re-introducing yourself):")
            recentTurns.takeLast(10).forEach { turn ->
                val speaker = if (turn.role == "user") "User" else "Maya"
                appendLine("$speaker: ${turn.text}")
            }
        }

        fun mapFunctionCallToAction(
            name: String,
            args: Map<String, kotlinx.serialization.json.JsonElement>
        ): AssistantAction {
            fun str(key: String): String =
                args[key]?.jsonPrimitive?.content?.trim().orEmpty()

            fun intVal(key: String, default: Int): Int =
                args[key]?.jsonPrimitive?.intOrNull ?: default

            fun boolVal(key: String, default: Boolean = false): Boolean =
                args[key]?.jsonPrimitive?.booleanOrNull ?: default

            return when (name) {
                // Part A: Time & Date
                "get_current_datetime" -> AssistantAction.GetCurrentDateTime

                // Part B: Real Reminders
                "create_reminder" -> {
                    val text = str("text").ifBlank { str("title") }
                    val datetime = str("datetime").ifBlank { str("when") }
                    val repeat = str("repeat").ifBlank { "Once" }
                    if (text.isNotBlank()) {
                        AssistantAction.CreateReminder(text = text, datetimeText = datetime, repeat = repeat)
                    } else AssistantAction.None
                }
                "list_reminders" -> AssistantAction.ListReminders(filterDay = str("filter_day"))
                "delete_reminder" -> {
                    val query = str("query").ifBlank { str("text") }
                    if (query.isNotBlank()) AssistantAction.DeleteReminder(query) else AssistantAction.None
                }
                "snooze_reminder" -> {
                    val query = str("query")
                    val minutes = intVal("minutes", 10).coerceIn(1, 180)
                    AssistantAction.SnoozeReminder(query = query, minutes = minutes)
                }

                // Part C: Memory
                "remember_fact" -> {
                    val fact = str("text").ifBlank { str("fact") }
                    val category = str("category").ifBlank { "personal" }
                    if (fact.isNotBlank()) AssistantAction.RememberFact(fact, category) else AssistantAction.None
                }
                "recall_memory" -> AssistantAction.RecallMemory(str("query"))
                "forget_memory" -> {
                    val query = str("query")
                    if (query.isNotBlank()) AssistantAction.ForgetMemory(query) else AssistantAction.None
                }

                // Part D: Briefing, Workspace, Vault, Image Studio
                "brief_me" -> AssistantAction.BriefMe
                "create_calendar_event" -> {
                    val title = str("title")
                    val whenDesc = str("when").ifBlank { str("datetime") }
                    if (title.isNotBlank()) AssistantAction.CreateCalendarEvent(title, whenDesc) else AssistantAction.None
                }
                "send_gmail" -> {
                    val recipient = str("recipient").ifBlank { str("to") }
                    val subject = str("subject").ifBlank { "Message from Maya" }
                    val body = str("body")
                    if (recipient.isNotBlank()) AssistantAction.ComposeGmail(recipient, subject, body) else AssistantAction.None
                }
                "workspace_briefing" -> AssistantAction.ReadWorkspaceSummary
                "search_vault" -> {
                    val query = str("query")
                    if (query.isNotBlank()) AssistantAction.SearchVault(query) else AssistantAction.None
                }
                "generate_image" -> {
                    val prompt = str("prompt")
                    if (prompt.isNotBlank()) AssistantAction.GenerateImage(prompt) else AssistantAction.None
                }

                // Complete 14-Tool Device Control Suite
                "open_settings", "open_settings_shortcut" -> {
                    val page = str("page").ifBlank { str("setting") }.ifBlank { "settings" }
                    AssistantAction.OpenSettingsShortcut(page)
                }
                "get_connectivity_status" -> AssistantAction.GetConnectivityStatus
                "toggle_wifi" -> {
                    val stateStr = str("state").lowercase()
                    val enable: Boolean? = when {
                        args["enable"] != null -> args["enable"]?.jsonPrimitive?.booleanOrNull
                        stateStr == "on" -> true
                        stateStr == "off" -> false
                        else -> null
                    }
                    AssistantAction.ToggleWifi(enable)
                }
                "toggle_bluetooth" -> {
                    val stateStr = str("state").lowercase()
                    val enable: Boolean? = when {
                        args["enable"] != null -> args["enable"]?.jsonPrimitive?.booleanOrNull
                        stateStr == "on" -> true
                        stateStr == "off" -> false
                        else -> null
                    }
                    AssistantAction.ToggleBluetooth(enable)
                }
                "set_volume", "adjust_volume" -> {
                    val direction = str("direction").ifBlank { "up" }
                    val stream = str("stream").ifBlank { "media" }
                    val level = args["level"]?.jsonPrimitive?.intOrNull
                        ?: args["percent"]?.jsonPrimitive?.intOrNull
                    AssistantAction.AdjustVolume(
                        direction = if (level != null) "set" else direction,
                        stream = stream,
                        percent = level
                    )
                }
                "get_battery_status", "read_battery_level" -> AssistantAction.ReadBatteryLevel
                "flashlight", "toggle_flashlight" -> {
                    val mode = str("mode").lowercase()
                    val hasBool = args["enabled"] != null
                    when {
                        mode == "toggle" -> AssistantAction.ToggleFlashlight(enabled = null, toggle = true)
                        mode == "on" -> AssistantAction.ToggleFlashlight(enabled = true, toggle = false)
                        mode == "off" -> AssistantAction.ToggleFlashlight(enabled = false, toggle = false)
                        hasBool -> AssistantAction.ToggleFlashlight(enabled = boolVal("enabled", true), toggle = false)
                        else -> AssistantAction.ToggleFlashlight(enabled = null, toggle = true)
                    }
                }
                "set_ringer_mode" -> {
                    val mode = str("mode").ifBlank { "normal" }
                    AssistantAction.SetRingerMode(mode)
                }
                "do_not_disturb" -> {
                    val enabled = if (args["enabled"] != null) {
                        boolVal("enabled", true)
                    } else {
                        !str("state").equals("off", ignoreCase = true)
                    }
                    AssistantAction.SetDoNotDisturb(enabled)
                }
                "set_brightness" -> {
                    val level = args["level"]?.jsonPrimitive?.intOrNull
                        ?: args["percent"]?.jsonPrimitive?.intOrNull
                    val dir = str("direction")
                    AssistantAction.SetBrightness(direction = dir, percent = level)
                }
                "media_control" -> {
                    val cmd = str("command").ifBlank { str("action") }.ifBlank { "play_pause" }
                    AssistantAction.MediaControl(cmd)
                }
                "play_music" -> {
                    val q = str("query").ifBlank { str("song") }.ifBlank { str("artist") }
                    val app = str("app").ifBlank { "auto" }
                    val focus = str("focus").ifBlank { "auto" }
                    AssistantAction.PlayMusic(query = q, app = app, focus = focus)
                }
                "play_youtube" -> {
                    val q = str("query").ifBlank { str("video") }
                    val subs = boolVal("open_subscriptions", false)
                    val searchOnly = boolVal("search_only", false)
                    AssistantAction.PlayYouTube(
                        query = q,
                        openSubscriptions = subs,
                        searchOnly = searchOnly
                    )
                }
                "whats_playing" -> AssistantAction.WhatsPlaying
                "get_device_info" -> AssistantAction.GetDeviceInfo
                "share_text" -> {
                    val text = str("text")
                    val useLast = boolVal("last_answer", false) || text.isBlank()
                    AssistantAction.ShareText(text = text, shareLastAnswer = useLast)
                }
                "copy_to_clipboard" -> {
                    val text = str("text")
                    val useLast = boolVal("last_answer", false) || text.isBlank()
                    AssistantAction.CopyToClipboard(text = text, copyLastAnswer = useLast)
                }
                "open_camera" -> AssistantAction.OpenCamera(str("mode").ifBlank { "photo" })
                "open_gallery" -> AssistantAction.OpenGallery
                "where_am_i" -> AssistantAction.WhereAmI
                "share_location" -> {
                    val channel = str("channel").ifBlank { "maps" }
                    val recipient = str("recipient").ifBlank { str("contact_name") }
                    AssistantAction.ShareLocation(channel = channel, recipient = recipient)
                }
                "launch_quick_actions" -> {
                    val kind = str("action").ifBlank { str("kind") }.ifBlank { "scan_qr" }
                    AssistantAction.LaunchQuickAction(kind)
                }
                "calculate_or_convert" -> {
                    val expr = str("expression")
                    if (expr.isNotBlank()) AssistantAction.CalculateOrConvert(expr) else AssistantAction.None
                }
                "web_search_summary" -> {
                    val query = str("query")
                    if (query.isNotBlank()) AssistantAction.WebSearchSummary(query) else AssistantAction.None
                }

                // Existing 11 Core Device Tools
                "call_contact" -> {
                    val target = str("contact_name").ifBlank { str("phone_number") }
                    if (target.isNotBlank()) AssistantAction.CallContact(target) else AssistantAction.None
                }
                "send_whatsapp" -> {
                    val target = str("contact_name")
                    val message = str("message")
                    val isCall = boolVal("is_call", false)
                    if (target.isNotBlank()) {
                        AssistantAction.WhatsAppMessage(target = target, message = message, isCall = isCall)
                    } else AssistantAction.None
                }
                "send_sms" -> {
                    val target = str("contact_name")
                    val message = str("message")
                    if (target.isNotBlank()) AssistantAction.SendSms(target, message) else AssistantAction.None
                }
                "open_app" -> {
                    val appName = str("app_name")
                    if (appName.isNotBlank()) AssistantAction.OpenApp(appName) else AssistantAction.None
                }
                "set_alarm" -> {
                    val hour = intVal("hour", 7).coerceIn(0, 23)
                    val minute = intVal("minute", 0).coerceIn(0, 59)
                    val label = str("label").ifBlank { "Maya Alarm" }
                    AssistantAction.SetAlarm(hour, minute, label)
                }
                "set_timer" -> {
                    val seconds = intVal("seconds", 60).coerceAtLeast(1)
                    val label = str("label").ifBlank { "Maya Timer" }
                    AssistantAction.SetTimer(seconds, label)
                }
                "navigate_maps" -> {
                    val dest = str("destination")
                    if (dest.isNotBlank()) AssistantAction.NavigateMaps(dest) else AssistantAction.None
                }
                "search_youtube" -> {
                    val query = str("query")
                    if (query.isNotBlank()) AssistantAction.SearchYouTube(query) else AssistantAction.None
                }
                "search_play_store" -> {
                    val query = str("query")
                    if (query.isNotBlank()) AssistantAction.SearchPlayStore(query) else AssistantAction.None
                }
                "web_search" -> {
                    val query = str("query")
                    if (query.isNotBlank()) AssistantAction.WebSearch(query) else AssistantAction.None
                }
                "save_note" -> {
                    val body = str("body").ifBlank { str("title") }
                    val title = str("title").ifBlank { body.take(40) }
                    if (body.isNotBlank()) AssistantAction.SaveKeepNote(title, body) else AssistantAction.None
                }
                else -> AssistantAction.None
            }
        }

        fun buildMayaLiveTools(): Tool {
            val declarations = listOf(
                FunctionDeclaration(
                    name = "get_current_datetime",
                    description = "Read the real Android device clock, today's date, day of week, and timezone. Always call this for time or date questions.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "create_reminder",
                    description = "Schedule a real Android reminder notification with alarm timing (supports natural times like '9pm', 'tomorrow 7am', 'in 20 minutes', 'every Monday 10am', or ISO datetime).",
                    parameters = mapOf(
                        "text" to Schema.string("What to remind the user about"),
                        "datetime" to Schema.string("When to fire (ISO datetime like '2026-11-27T21:00' or natural phrase like 'tomorrow 7am' or 'in 20 minutes')"),
                        "repeat" to Schema.string("Repeat rule: Once, Daily, Weekdays, Weekly, Monthly, or Weekly (Monday)")
                    ),
                    optionalParameters = listOf("repeat")
                ),
                FunctionDeclaration(
                    name = "list_reminders",
                    description = "List the user's active upcoming reminders.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "delete_reminder",
                    description = "Delete a saved reminder matching a keyword or title.",
                    parameters = mapOf(
                        "query" to Schema.string("Title or keyword of the reminder to delete")
                    )
                ),
                FunctionDeclaration(
                    name = "snooze_reminder",
                    description = "Snooze the most recent or matching reminder by a number of minutes (default 10).",
                    parameters = mapOf(
                        "query" to Schema.string("Optional reminder title keyword"),
                        "minutes" to Schema.integer("Minutes to snooze (default 10)")
                    ),
                    optionalParameters = listOf("query", "minutes")
                ),
                FunctionDeclaration(
                    name = "remember_fact",
                    description = "Save a lasting personal fact or preference about the user to Maya's private memory. NEVER use for passwords, OTPs, PINs, or card numbers.",
                    parameters = mapOf(
                        "text" to Schema.string("Short clear fact about the user"),
                        "category" to Schema.string("Category: personal, preference, family, routine, or fact")
                    ),
                    optionalParameters = listOf("category")
                ),
                FunctionDeclaration(
                    name = "recall_memory",
                    description = "Search Maya's stored personal memories about the user (pass empty query for 'what do you know about me?').",
                    parameters = mapOf(
                        "query" to Schema.string("Topic or keyword to search, or empty string for all memories")
                    ),
                    optionalParameters = listOf("query")
                ),
                FunctionDeclaration(
                    name = "forget_memory",
                    description = "Forget/delete stored personal memories matching a topic.",
                    parameters = mapOf(
                        "query" to Schema.string("Topic or phrase to forget")
                    )
                ),
                FunctionDeclaration(
                    name = "brief_me",
                    description = "Run Maya's daily briefing: returns today's date, live weather, active reminders, calendar events, and top tasks in one short summary.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "create_calendar_event",
                    description = "Create a Google Calendar event.",
                    parameters = mapOf(
                        "title" to Schema.string("Event title"),
                        "when" to Schema.string("Date and time description for the event")
                    )
                ),
                FunctionDeclaration(
                    name = "send_gmail",
                    description = "Compose and open Gmail to email someone. Confirm briefly with the user before calling.",
                    parameters = mapOf(
                        "recipient" to Schema.string("Recipient email address or name"),
                        "subject" to Schema.string("Email subject"),
                        "body" to Schema.string("Email message body")
                    ),
                    optionalParameters = listOf("subject", "body")
                ),
                FunctionDeclaration(
                    name = "workspace_briefing",
                    description = "Read upcoming Google Calendar events, recent Gmail messages, and Google Tasks.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "search_vault",
                    description = "Search the user's saved private notes and items.",
                    parameters = mapOf(
                        "query" to Schema.string("Keyword to search in saved notes")
                    )
                ),
                FunctionDeclaration(
                    name = "generate_image",
                    description = "Open Maya Image Studio and generate an image from a vivid description.",
                    parameters = mapOf(
                        "prompt" to Schema.string("Vivid description of the image to generate")
                    )
                ),
                FunctionDeclaration(
                    name = "open_settings",
                    description = "Open a specific Android Settings page or system panel (wifi, bluetooth, mobile_data, hotspot, airplane_mode, display, sound, battery, storage, apps, location, notifications, accessibility, date_time, language, security, developer, about_phone, settings).",
                    parameters = mapOf(
                        "page" to Schema.string("Target settings page key")
                    )
                ),
                FunctionDeclaration(
                    name = "get_connectivity_status",
                    description = "Read real Wi-Fi on/off and SSID (if allowed), Bluetooth on/off, mobile data/airplane mode, and internet connectivity status.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "toggle_wifi",
                    description = "Honest Wi-Fi helper: reads current Wi-Fi state, opens the Android Wi-Fi panel, and returns a simple one-sentence instruction on what to tap.",
                    parameters = mapOf(
                        "enable" to Schema.boolean("True if user wants Wi-Fi on, false for off")
                    ),
                    optionalParameters = listOf("enable")
                ),
                FunctionDeclaration(
                    name = "toggle_bluetooth",
                    description = "Honest Bluetooth helper: reads current Bluetooth state, uses system enable dialog when allowed or opens Bluetooth settings, and tells the user what to tap.",
                    parameters = mapOf(
                        "enable" to Schema.boolean("True if user wants Bluetooth on, false for off")
                    ),
                    optionalParameters = listOf("enable")
                ),
                FunctionDeclaration(
                    name = "set_volume",
                    description = "Change media, ring, or alarm volume up, down, mute, unmute, or to an exact percentage (0-100).",
                    parameters = mapOf(
                        "direction" to Schema.string("One of: up, down, mute, unmute, set"),
                        "stream" to Schema.string("One of: media, ring, alarm (default media)"),
                        "level" to Schema.integer("Exact volume percentage 0-100 when setting a specific level")
                    ),
                    optionalParameters = listOf("direction", "stream", "level")
                ),
                FunctionDeclaration(
                    name = "get_battery_status",
                    description = "Read the phone's real battery percentage, charging status, and low-battery suggestion if below 20%.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "flashlight",
                    description = "Turn the camera flashlight/torch on, off, or toggle it.",
                    parameters = mapOf(
                        "mode" to Schema.string("One of: on, off, toggle")
                    )
                ),
                FunctionDeclaration(
                    name = "set_ringer_mode",
                    description = "Set the phone ringer mode to normal, vibrate, or silent.",
                    parameters = mapOf(
                        "mode" to Schema.string("One of: normal, vibrate, silent")
                    )
                ),
                FunctionDeclaration(
                    name = "do_not_disturb",
                    description = "Turn Do Not Disturb on or off.",
                    parameters = mapOf(
                        "enabled" to Schema.boolean("True to enable Do Not Disturb, false to disable")
                    )
                ),
                FunctionDeclaration(
                    name = "set_brightness",
                    description = "Change screen brightness up, down, or to an exact percentage 5-100.",
                    parameters = mapOf(
                        "direction" to Schema.string("up or down"),
                        "level" to Schema.integer("Exact brightness percentage 5-100")
                    ),
                    optionalParameters = listOf("direction", "level")
                ),
                FunctionDeclaration(
                    name = "media_control",
                    description = "Control currently playing music or video across any media app (YT Music, YouTube, Spotify, JioSaavn, etc.): play, pause, next, previous, stop, seek_forward (forward 10s), or seek_backward (rewind 10s).",
                    parameters = mapOf(
                        "command" to Schema.string("One of: play, pause, next, previous, stop, seek_forward, seek_backward")
                    )
                ),
                FunctionDeclaration(
                    name = "play_music",
                    description = "Play a song, artist, album, playlist, or liked songs directly on YouTube Music (or YouTube if requested). Pass empty query to just open YouTube Music.",
                    parameters = mapOf(
                        "query" to Schema.string("Song, artist, album, playlist name, or 'liked songs'"),
                        "app" to Schema.string("One of: ytmusic, youtube, auto (default ytmusic/auto)"),
                        "focus" to Schema.string("Optional hint: song, artist, album, playlist, or auto")
                    ),
                    optionalParameters = listOf("app", "focus")
                ),
                FunctionDeclaration(
                    name = "play_youtube",
                    description = "Find and directly play the best matching YouTube video via YouTube Data API v3, open YouTube subscriptions, or open YouTube search results.",
                    parameters = mapOf(
                        "query" to Schema.string("Video, song, or topic to play or search on YouTube"),
                        "open_subscriptions" to Schema.boolean("True to open the user's YouTube subscriptions feed"),
                        "search_only" to Schema.boolean("True if the user explicitly asked to browse search results rather than auto-play")
                    ),
                    optionalParameters = listOf("query", "open_subscriptions", "search_only")
                ),
                FunctionDeclaration(
                    name = "whats_playing",
                    description = "Check what song or video is currently playing on the phone (track title, artist, and app).",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "get_device_info",
                    description = "Read phone model, Android version, free/total storage, RAM, and awake uptime.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "share_text",
                    description = "Open Android's share sheet with specific text or Maya's last answer.",
                    parameters = mapOf(
                        "text" to Schema.string("Text to share"),
                        "last_answer" to Schema.boolean("True to share Maya's last answer")
                    ),
                    optionalParameters = listOf("text", "last_answer")
                ),
                FunctionDeclaration(
                    name = "copy_to_clipboard",
                    description = "Copy specific text or Maya's last answer to the clipboard.",
                    parameters = mapOf(
                        "text" to Schema.string("Text to copy"),
                        "last_answer" to Schema.boolean("True to copy Maya's last answer")
                    ),
                    optionalParameters = listOf("text", "last_answer")
                ),
                FunctionDeclaration(
                    name = "open_camera",
                    description = "Open the system camera app in photo, selfie, or video mode.",
                    parameters = mapOf(
                        "mode" to Schema.string("One of: photo, selfie, video")
                    ),
                    optionalParameters = listOf("mode")
                ),
                FunctionDeclaration(
                    name = "open_gallery",
                    description = "Open the Photos or Gallery app.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "where_am_i",
                    description = "Read the user's current street address and city using GPS.",
                    parameters = emptyMap()
                ),
                FunctionDeclaration(
                    name = "share_location",
                    description = "Share the user's current location link via Maps, WhatsApp, or SMS.",
                    parameters = mapOf(
                        "channel" to Schema.string("maps, whatsapp, or sms"),
                        "recipient" to Schema.string("Optional contact name")
                    ),
                    optionalParameters = listOf("channel", "recipient")
                ),
                FunctionDeclaration(
                    name = "launch_quick_actions",
                    description = "Launch quick actions like scan_qr, pay_upi, google_lens, or translate.",
                    parameters = mapOf(
                        "action" to Schema.string("One of: scan_qr, pay_upi, google_lens, translate")
                    )
                ),
                FunctionDeclaration(
                    name = "calculate_or_convert",
                    description = "Evaluate math expressions or unit conversions accurately.",
                    parameters = mapOf(
                        "expression" to Schema.string("Math expression or unit conversion")
                    )
                ),
                FunctionDeclaration(
                    name = "web_search_summary",
                    description = "Search the live web and return a concise spoken summary answer for current news, facts, weather, or scores.",
                    parameters = mapOf(
                        "query" to Schema.string("Search query to look up and summarize")
                    )
                ),
                FunctionDeclaration(
                    name = "call_contact",
                    description = "Dial or phone-call a contact or phone number. Confirm briefly ('Call Rahul now?') before calling.",
                    parameters = mapOf(
                        "contact_name" to Schema.string("Exact contact name from the user's phonebook or spoken name/number")
                    )
                ),
                FunctionDeclaration(
                    name = "send_whatsapp",
                    description = "Open WhatsApp to message or call a contact. Confirm briefly before calling.",
                    parameters = mapOf(
                        "contact_name" to Schema.string("Contact name or phone number"),
                        "message" to Schema.string("Message text to prefill (empty string if just calling)"),
                        "is_call" to Schema.boolean("True for a WhatsApp voice/video call, false for a text message")
                    ),
                    optionalParameters = listOf("message", "is_call")
                ),
                FunctionDeclaration(
                    name = "send_sms",
                    description = "Open SMS messaging to a contact. Confirm briefly before calling.",
                    parameters = mapOf(
                        "contact_name" to Schema.string("Contact name or phone number"),
                        "message" to Schema.string("Text message body")
                    ),
                    optionalParameters = listOf("message")
                ),
                FunctionDeclaration(
                    name = "open_app",
                    description = "Immediately launch any installed Android app (e.g., Instagram, WhatsApp, Spotify, Camera, YouTube, Gmail).",
                    parameters = mapOf(
                        "app_name" to Schema.string("App name matching the user's installed apps or requested app")
                    )
                ),
                FunctionDeclaration(
                    name = "set_alarm",
                    description = "Immediately set an Android Clock app alarm for a specific 24-hour time.",
                    parameters = mapOf(
                        "hour" to Schema.integer("Hour in 24-hour format (0 to 23)"),
                        "minute" to Schema.integer("Minute (0 to 59)"),
                        "label" to Schema.string("Optional alarm label")
                    ),
                    optionalParameters = listOf("minute", "label")
                ),
                FunctionDeclaration(
                    name = "set_timer",
                    description = "Immediately start an Android Clock app countdown timer for a given duration in seconds.",
                    parameters = mapOf(
                        "seconds" to Schema.integer("Total duration in seconds"),
                        "label" to Schema.string("Optional timer label")
                    ),
                    optionalParameters = listOf("label")
                ),
                FunctionDeclaration(
                    name = "navigate_maps",
                    description = "Immediately start Google Maps turn-by-turn navigation to a place or address.",
                    parameters = mapOf(
                        "destination" to Schema.string("Destination name, landmark, or address")
                    )
                ),
                FunctionDeclaration(
                    name = "search_youtube",
                    description = "Immediately open YouTube and play or search for a video, song, or channel.",
                    parameters = mapOf(
                        "query" to Schema.string("Video, song, or topic to search on YouTube")
                    )
                ),
                FunctionDeclaration(
                    name = "search_play_store",
                    description = "Immediately open Google Play Store to find or install an app.",
                    parameters = mapOf(
                        "query" to Schema.string("App name or keyword")
                    )
                ),
                FunctionDeclaration(
                    name = "web_search",
                    description = "Open a web search or website in the user's browser.",
                    parameters = mapOf(
                        "query" to Schema.string("Search query or website URL")
                    )
                ),
                FunctionDeclaration(
                    name = "save_note",
                    description = "Save a private note to My Stuff.",
                    parameters = mapOf(
                        "title" to Schema.string("Short note title"),
                        "body" to Schema.string("Full note content")
                    ),
                    optionalParameters = listOf("title")
                )
            )
            return Tool.functionDeclarations(declarations)
        }

        fun buildLiveSystemInstruction(
            language: AssistantLanguage,
            role: ChatbotRole,
            contactNames: List<String>,
            installedApps: List<String>,
            memoryContext: List<String>,
            workspaceContext: String,
            carMode: Boolean = false,
            replyPace: LiveReplyPace = LiveReplyPace.NORMAL,
            thinkHarderOnce: Boolean = false
        ): String = buildString {
            val clockLine = DeviceClockTool.getCurrentDateTime().modelContextLine
            appendLine(role.systemPrompt)
            appendLine(clockLine)
            if (thinkHarderOnce) {
                appendLine("THINK HARDER MODE (THIS SESSION ONLY): Reason step-by-step carefully before answering complex or tricky questions while keeping your final spoken answer clear and structured.")
            }
            appendLine(
                when (language) {
                    AssistantLanguage.ENGLISH ->
                        "STRICT LANGUAGE & LENGTH RULE: Reply in warm, natural English. Match the user's language on EVERY turn and NEVER switch languages on your own. Keep every spoken answer strictly to 1-3 short sentences unless the user explicitly says 'explain in detail'."
                    AssistantLanguage.HINDI ->
                        "STRICT LANGUAGE & LENGTH RULE: Reply in warm, natural Hindi (हिन्दी). Match the user's language on EVERY turn and NEVER switch languages on your own. Keep every spoken answer strictly to 1-3 short sentences unless the user explicitly asks to explain in detail ('detail mein batao')."
                    AssistantLanguage.BILINGUAL ->
                        "STRICT LANGUAGE & LENGTH RULE: Match the EXACT language the user speaks on EVERY single turn — if they speak English, answer only in English; if they speak Hindi, answer in Hindi; if they speak Hinglish, answer in natural Hinglish. NEVER switch languages on your own. Keep every spoken answer strictly to 1-3 short sentences unless the user explicitly says 'explain in detail' or 'detail mein batao'."
                }
            )
            appendLine("CONVERSATION FLOW & ACKNOWLEDGEMENTS:")
            appendLine("- Before calling a slow tool (web search, daily briefing, workspace summary, image generation, or location lookup), first say a very short natural acknowledgement like 'Sure, one second' or 'Okay, checking now' (or 'जी, एक सेकंड' in Hindi) so there is never awkward silence.")
            appendLine("- If the user shows you live camera video frames ('what is this?', 'read this text', 'translate this sign', 'help me solve this question'), answer directly and concisely based on what you see in the live camera stream.")
            appendLine("- Reply pacing preference: ${replyPace.label} (${replyPace.subtitle}).")
            if (carMode) {
                appendLine("CAR / HANDS-FREE MODE ACTIVE: The user is hands-free or driving. Keep replies extra short and eyes-free. ALWAYS ask for a clear spoken confirmation before calling or texting anyone. When a [SYSTEM REMINDER ALERT] arrives, announce it briefly right away.")
            }
            appendLine("TOOL RULES:")
            appendLine("1. CLEAR NON-RISKY COMMANDS (open_app, open_settings, get_connectivity_status, toggle_wifi, toggle_bluetooth, set_volume, get_battery_status, flashlight, set_ringer_mode, do_not_disturb, set_brightness, play_music, play_youtube, media_control, whats_playing, get_device_info, share_text, copy_to_clipboard, open_camera, open_gallery, where_am_i, launch_quick_actions, set_alarm, set_timer, create_reminder, list_reminders, delete_reminder, snooze_reminder, get_current_datetime, remember_fact, recall_memory, forget_memory, brief_me, calculate_or_convert, web_search_summary, save_note, search_vault, navigate_maps, search_youtube, create_calendar_event, workspace_briefing, generate_image): Call the tool IMMEDIATELY without asking first.")
            appendLine("2. RISKY ACTIONS & DISAMBIGUATION (call_contact, send_sms, send_whatsapp, send_gmail, share_location via whatsapp/sms): For messages, always read the draft text back before sending. Confirm briefly in one short question first (e.g. 'Call Rahul now?' or 'Send WhatsApp to Rohit: On my way — send now?'), then call the tool once the user says yes/haan/ok. If a tool reports multiple matching contacts (e.g. 'Rohit Sharma' and 'Rohit Bhaiya'), ask aloud 'Which Rohit?' and once the user picks, call the tool with their exact full name AND call remember_fact to save their nickname choice for next time.")
            appendLine("3. TIME & MEMORY: Never guess time — call get_current_datetime. Automatically call remember_fact when the user shares lasting personal info (name, birthday, family, preferences, routines) — NEVER save passwords, OTPs, PINs, or card numbers.")
            appendLine("4. STRICT ANDROID HONESTY RULE: Android does NOT allow apps to silently toggle Wi-Fi, Bluetooth, mobile data, hotspot, or airplane mode. NEVER pretend you toggled them. Always call the tool (toggle_wifi, toggle_bluetooth, open_settings), speak the exact returned message (e.g. 'Wi-Fi is off. I opened the Wi-Fi panel, tap the switch to turn it on.'), and for anything Android restricts, say clearly: 'I can't do that directly, but here's the fastest way...'")
            if (contactNames.isNotEmpty()) {
                appendLine("User's saved contacts: ${contactNames.take(40).joinToString(", ")}")
            }
            if (installedApps.isNotEmpty()) {
                appendLine("User's installed apps: ${installedApps.take(40).joinToString(", ")}")
            }
            if (memoryContext.isNotEmpty()) {
                appendLine("Personal memories you already know about the user (do not ask again): ${memoryContext.take(MayaModelConfig.MAX_MEMORIES_IN_PROMPT).joinToString(" | ")}")
            }
            if (workspaceContext.isNotBlank()) {
                appendLine("Workspace context: $workspaceContext")
            }
        }
    }
}
