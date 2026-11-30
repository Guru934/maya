package com.example.data.remote

import android.graphics.Bitmap
import android.util.Log
import com.example.core.errors.FriendlyErrorClassifier
import com.example.core.intent.AssistantAction
import com.example.core.tools.DeviceClockTool
import com.example.data.local.AssistantLanguage
import com.example.ui.state.GroundingAttachment
import com.example.ui.state.MapsPlaceLink
import com.example.ui.state.WebSourceLink
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.AspectRatio
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.GenerateContentResponse
import com.google.firebase.ai.type.GenerativeBackend
import com.google.firebase.ai.type.ImageConfig
import com.google.firebase.ai.type.ImagePart
import com.google.firebase.ai.type.ImageSize
import com.google.firebase.ai.type.LatLng
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.RetrievalConfig
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.ToolConfig
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

enum class GeminiChatMode(
    val id: String,
    val label: String,
    val modelName: String,
    val description: String,
    val usesGoogleSearch: Boolean = false,
    val usesGoogleMaps: Boolean = false
) {
    GENERAL(
        id = "general",
        label = "Maya Fast",
        modelName = MayaModelConfig.TEXT_PRIMARY_MODEL,
        description = "Instant local-first router + fast streaming Gemini 3.5 Flash Lite"
    ),
    DEEP_REASONING(
        id = "smart",
        label = "Smart Mode",
        modelName = MayaModelConfig.TEXT_SMART_MODEL,
        description = "Gemini 3.8 Flash for hard questions (20/day limit)"
    ),
    FAST_LITE(
        id = "lite",
        label = "Fast Lite",
        modelName = MayaModelConfig.TEXT_PRIMARY_MODEL,
        description = "Ultra-fast, low-latency conversational replies"
    ),
    SEARCH_GROUNDED(
        id = "search",
        label = "Search Web",
        modelName = MayaModelConfig.TEXT_FALLBACK_2_MODEL,
        description = "Live Google Search grounding with cited web sources",
        usesGoogleSearch = true
    ),
    MAPS_GROUNDED(
        id = "maps",
        label = "Maps Nearby",
        modelName = MayaModelConfig.TEXT_FALLBACK_2_MODEL,
        description = "Real-time Google Maps places & location grounding",
        usesGoogleMaps = true
    )
}

enum class ChatbotRole(
    val id: String,
    val title: String,
    val systemPrompt: String
) {
    CONCIERGE(
        id = "concierge",
        title = "Maya Assistant",
        systemPrompt = "You are Maya, a warm, short, and clear personal voice assistant on Android. Use simple everyday words. Keep spoken answers to 1-3 short sentences unless the user asks for detail. Be completely honest when you cannot do something instead of pretending."
    ),
    STRATEGIST(
        id = "strategist",
        title = "Deep Strategist",
        systemPrompt = "You are Maya in Deep Strategist mode. Be warm, clear, and structured: analyze problems from first principles, compare trade-offs cleanly, and give concise practical recommendations."
    ),
    ARCHITECT(
        id = "architect",
        title = "Tech Architect",
        systemPrompt = "You are Maya in Systems Architect mode. Guide coding, technical, and creative workflows clearly with concrete, practical next steps."
    ),
    CITY_NAVIGATOR(
        id = "navigator",
        title = "Local Guide",
        systemPrompt = "You are Maya in Local Guide mode. Provide clear, up-to-date place details, practical routes, hours, and real-world recommendations."
    )
}

enum class StudioAspectRatio(val label: String, val sdkValue: AspectRatio) {
    SQUARE("1:1", AspectRatio.SQUARE_1x1),
    LANDSCAPE("16:9", AspectRatio.LANDSCAPE_16x9),
    PORTRAIT("9:16", AspectRatio.PORTRAIT_9x16)
}

data class GeminiStructuredResult(
    val reply: String,
    val action: AssistantAction,
    val generateImagePrompt: String? = null,
    val memoryFactToSave: String? = null,
    val memoryCategory: String = "personal",
    val modelUsed: String = MayaModelConfig.TEXT_PRIMARY_MODEL,
    val switchedNotice: String? = null
)

sealed interface ChatStreamEvent {
    data class SwitchingModel(
        val fromModel: String,
        val toModel: String,
        val notice: String? = null
    ) : ChatStreamEvent

    data class Partial(
        val accumulatedText: String,
        val modelUsed: String = MayaModelConfig.TEXT_PRIMARY_MODEL
    ) : ChatStreamEvent

    data class Complete(
        val finalText: String,
        val grounding: GroundingAttachment?,
        val modelUsed: String = MayaModelConfig.TEXT_PRIMARY_MODEL,
        val switchedNotice: String? = null
    ) : ChatStreamEvent
}

data class MapsGroundedResult(
    val text: String,
    val places: List<MapsPlaceLink>
)

data class WebSearchSummaryResult(
    val summary: String,
    val grounding: GroundingAttachment?
)

/**
 * Powered by Firebase AI Logic with centralized model IDs in [MayaModelConfig],
 * minimal thinking budgets for speed, 10-second per-attempt timeouts, max 2 silent
 * fallbacks, compact prompt capping for Backup 2, and full request diagnostics.
 */
class GeminiAssistantRepository(
    private val attemptTimeoutMs: Long = MayaModelConfig.TEXT_ATTEMPT_TIMEOUT_MS,
    private val streamAttemptOverride: (suspend (modelId: String, systemPrompt: String, userPrompt: String, history: List<Pair<String, String>>) -> List<String>)? = null,
    private val healthTestOverride: (suspend (modelId: String) -> String)? = null
) {

    // Lightweight JSON schema (plain string actionType) so constrained decoding runs fast.
    private val universalAssistantSchema = Schema.obj(
        properties = mapOf(
            "reply" to Schema.string(
                description = "Warm, short, clear spoken-friendly reply (1-3 sentences unless detail is requested) in the exact language the user used."
            ),
            "actionType" to Schema.string(
                description = "Uppercase action key from ALLOWED_ACTIONS, or NONE for pure conversation."
            ),
            "target" to Schema.string(
                description = "Exact contact name, phone number, app name, email recipient, destination, reminder text, or note title",
                nullable = true
            ),
            "queryOrBody" to Schema.string(
                description = "Message text, SMS/email/note body, search query, memory fact/query, text to share/copy, math/unit expression, or image prompt",
                nullable = true
            ),
            "subjectOrWhen" to Schema.string(
                description = "Reminder date/time (e.g. '2026-11-27T21:00' or 'tomorrow 7am'), email subject, calendar time description, or alarm/timer label",
                nullable = true
            ),
            "repeatRule" to Schema.string(
                description = "Reminder repeat rule: Once, Daily, Weekdays, Weekly, Monthly, or Weekly (Monday)",
                nullable = true
            ),
            "alarmHour" to Schema.integer(
                description = "24-hour clock hour (0-23) when actionType is SET_ALARM",
                nullable = true
            ),
            "alarmMinute" to Schema.integer(
                description = "Minute (0-59) when actionType is SET_ALARM",
                nullable = true
            ),
            "timerSeconds" to Schema.integer(
                description = "Total countdown duration in seconds (SET_TIMER), snooze minutes (SNOOZE_REMINDER), or percentage 0-100 (SET_VOLUME / SET_BRIGHTNESS)",
                nullable = true
            ),
            "memoryFact" to Schema.string(
                description = "A short lasting personal fact the user shared (name, birthday, family, preferences, routines) worth remembering automatically. MUST BE NULL for passwords, OTPs, PINs, CVVs, or card numbers.",
                nullable = true
            ),
            "memoryCategory" to Schema.string(
                description = "Category: personal, preference, family, routine, fact, or contact_alias",
                nullable = true
            )
        ),
        optionalProperties = listOf(
            "target",
            "queryOrBody",
            "subjectOrWhen",
            "repeatRule",
            "alarmHour",
            "alarmMinute",
            "timerSeconds",
            "memoryFact",
            "memoryCategory"
        )
    )

    private fun buildStructuredModel(modelId: String): GenerativeModel {
        val level = MayaModelConfig.fastestThinkingLevelFor(modelId)
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelId,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = universalAssistantSchema
                temperature = 0.35f
                maxOutputTokens = 768
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )
    }

    private fun buildTextStreamModel(
        modelId: String,
        systemPrompt: String,
        smartMode: Boolean,
        tools: List<Tool>? = null,
        toolConfig: ToolConfig? = null
    ): GenerativeModel {
        val level = if (smartMode && modelId == MayaModelConfig.TEXT_SMART_MODEL) {
            ThinkingLevel.LOW
        } else {
            MayaModelConfig.fastestThinkingLevelFor(modelId)
        }
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelId,
            generationConfig = generationConfig {
                temperature = if (smartMode) 0.45f else 0.6f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            tools = tools,
            toolConfig = toolConfig,
            systemInstruction = content { text(systemPrompt) }
        )
    }

    private val visionModel by lazy {
        Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = MayaModelConfig.VISION_MODEL,
            generationConfig = generationConfig {
                temperature = 0.55f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = MayaModelConfig.fastestThinkingLevelFor(MayaModelConfig.VISION_MODEL)
                }
            }
        )
    }

    private fun buildImageModel(aspectRatio: StudioAspectRatio): GenerativeModel {
        val config = generationConfig {
            responseModalities = listOf(ResponseModality.IMAGE)
            imageConfig = ImageConfig.builder()
                .setAspectRatio(aspectRatio.sdkValue)
                .setImageSize(ImageSize.SIZE_1K)
                .build()
        }
        return Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = MayaModelConfig.IMAGE_MODEL,
            generationConfig = config
        )
    }

    private fun languageDirective(language: AssistantLanguage): String = when (language) {
        AssistantLanguage.ENGLISH ->
            "LANGUAGE RULE: Reply strictly in simple, warm English."
        AssistantLanguage.HINDI ->
            "LANGUAGE RULE: Reply strictly in warm, simple conversational Hindi (Devanagari script)."
        AssistantLanguage.BILINGUAL ->
            "LANGUAGE RULE: Match the exact language the user writes — English if English, Hindi (Devanagari) if Hindi, or natural Hinglish if Hinglish."
    }

    /**
     * Compact prompt builder: strictly caps memories to [MayaModelConfig.MAX_MEMORIES_IN_PROMPT] (5)
     * and recent history to [MayaModelConfig.MAX_HISTORY_MESSAGES_IN_PROMPT] (10).
     * When [compactForFallback] is true (Backup 2), guarantees prompt stays <= ~12K tokens (~36K chars).
     */
    internal fun buildChatSystemPrompt(
        role: ChatbotRole,
        language: AssistantLanguage,
        memoryContext: List<String>,
        workspaceContext: String,
        smartMode: Boolean,
        compactForFallback: Boolean
    ): String {
        val clockLine = DeviceClockTool.getCurrentDateTime().modelContextLine
        val raw = buildString {
            appendLine(role.systemPrompt)
            appendLine(languageDirective(language))
            appendLine(clockLine)
            if (smartMode) {
                appendLine("SMART MODE: Think carefully and provide a clear, accurate, well-structured answer.")
            } else {
                appendLine("Keep answers crisp, helpful, and easy to scan. Use 1-3 short sentences for simple questions, or clean bullet points when explaining concepts.")
            }
            val memLimit = if (compactForFallback) 3 else MayaModelConfig.MAX_MEMORIES_IN_PROMPT
            if (memoryContext.isNotEmpty()) {
                appendLine("Relevant user memories:")
                memoryContext.take(memLimit).forEach { appendLine("- ${it.take(160)}") }
            }
            if (workspaceContext.isNotBlank() && !compactForFallback) {
                appendLine("Workspace summary: ${workspaceContext.take(400)}")
            }
        }
        return if (compactForFallback && raw.length > 4_000) {
            raw.take(4_000)
        } else {
            raw
        }
    }

    /**
     * Trims history pairs to at most [MayaModelConfig.MAX_HISTORY_MESSAGES_IN_PROMPT] (10)
     * and enforces the ~12K-token (~36,000 char) total budget when targeting Backup 2.
     */
    internal fun prepareHistoryForModel(
        historyPairs: List<Pair<String, String>>,
        userPrompt: String,
        systemPrompt: String,
        compactForFallback: Boolean
    ): Pair<String, List<Pair<String, String>>> {
        val cappedHistory = historyPairs
            .filter { it.second.isNotBlank() }
            .takeLast(MayaModelConfig.MAX_HISTORY_MESSAGES_IN_PROMPT)
        if (!compactForFallback) {
            return userPrompt to cappedHistory
        }
        val maxTotalChars = MayaModelConfig.MAX_COMPACT_FALLBACK_PROMPT_CHARS
        val maxPromptChars = (maxTotalChars / 2).coerceAtLeast(4_000)
        val trimmedUserPrompt = userPrompt.take(maxPromptChars)
        var budget = (maxTotalChars - systemPrompt.length - trimmedUserPrompt.length).coerceAtLeast(0)
        val compactHistoryReversed = mutableListOf<Pair<String, String>>()
        for ((role, msg) in cappedHistory.asReversed()) {
            if (budget <= 100) break
            val clipped = msg.take(minOf(800, budget))
            compactHistoryReversed.add(role to clipped)
            budget -= clipped.length
        }
        return trimmedUserPrompt to compactHistoryReversed.asReversed()
    }

    /**
     * Primary fast streaming text chat with automatic fallback chain:
     * `gemini-3.5-flash-lite` -> `gemini-3.1-flash-lite` -> `gemini-3.5-flash` (compact <=12K tokens)
     * OR `gemini-3.8-flash` first when Smart Mode is active.
     *
     * Rules enforced:
     * - Minimal thinking budget (or LOW for Smart Mode `gemini-3.8-flash`).
     * - 10-second timeout per attempt.
     * - Max 2 silent fallback retries (total max 3 models attempted).
     * - Emits [ChatStreamEvent.SwitchingModel] so typing dots stay alive during switches.
     * - Logs every attempt (latency, model, status, error code/message) to [diagnosticsStore].
     */
    fun streamTextChatWithFallback(
        userPrompt: String,
        historyPairs: List<Pair<String, String>>,
        role: ChatbotRole,
        memoryContext: List<String>,
        workspaceContext: String,
        language: AssistantLanguage,
        orderedModels: List<String> = MayaModelConfig.DEFAULT_TEXT_CHAIN,
        smartMode: Boolean = false,
        diagnosticsStore: MayaDiagnosticsStore? = null,
        tools: List<Tool>? = null,
        toolConfig: ToolConfig? = null
    ): Flow<ChatStreamEvent> = flow {
        val candidates = orderedModels
            .distinct()
            .take(MayaModelConfig.MAX_SILENT_FALLBACK_RETRIES + 1)
            .ifEmpty { MayaModelConfig.DEFAULT_TEXT_CHAIN }

        var lastError: Throwable? = null
        var firstFailureWasRateLimit = false
        val pathLabel = if (smartMode) "Smart" else "Text"

        for ((index, modelId) in candidates.withIndex()) {
            val isCompactFallback = modelId == MayaModelConfig.TEXT_FALLBACK_2_MODEL
            val sysPrompt = buildChatSystemPrompt(
                role = role,
                language = language,
                memoryContext = memoryContext,
                workspaceContext = workspaceContext,
                smartMode = smartMode && modelId == MayaModelConfig.TEXT_SMART_MODEL,
                compactForFallback = isCompactFallback
            )
            val (preparedPrompt, preparedHistory) = prepareHistoryForModel(
                historyPairs = historyPairs,
                userPrompt = userPrompt,
                systemPrompt = sysPrompt,
                compactForFallback = isCompactFallback
            )

            val attemptStart = System.currentTimeMillis()
            val accumulated = StringBuilder()
            var latestGrounding: GroundingAttachment? = null

            try {
                if (streamAttemptOverride != null) {
                    val chunks = withTimeout(attemptTimeoutMs) {
                        streamAttemptOverride.invoke(modelId, sysPrompt, preparedPrompt, preparedHistory)
                    }
                    for (piece in chunks) {
                        if (piece.isNotEmpty()) {
                            accumulated.append(piece)
                            emit(ChatStreamEvent.Partial(accumulated.toString(), modelId))
                        }
                    }
                } else {
                    val chatModel = buildTextStreamModel(
                        modelId = modelId,
                        systemPrompt = sysPrompt,
                        smartMode = smartMode && modelId == MayaModelConfig.TEXT_SMART_MODEL,
                        tools = tools,
                        toolConfig = toolConfig
                    )
                    val sdkHistory: List<Content> = preparedHistory.map { (msgRole, text) ->
                        val normalizedRole = if (msgRole == "model" || msgRole == "assistant") "model" else "user"
                        content(normalizedRole) { text(text) }
                    }
                    val chat = chatModel.startChat(history = sdkHistory)
                    withTimeout(attemptTimeoutMs) {
                        chat.sendMessageStream(preparedPrompt).collect { chunk ->
                            val piece = chunk.text.orEmpty()
                            if (piece.isNotEmpty()) {
                                accumulated.append(piece)
                                emit(ChatStreamEvent.Partial(accumulated.toString(), modelId))
                            }
                            extractGrounding(chunk)?.let { latestGrounding = it }
                        }
                    }
                }

                val finalText = accumulated.toString().trim()
                if (finalText.isBlank()) {
                    throw IllegalStateException("Empty response from $modelId")
                }

                val latencyMs = System.currentTimeMillis() - attemptStart
                diagnosticsStore?.recordRequest(
                    path = pathLabel,
                    modelId = modelId,
                    latencyMs = latencyMs,
                    success = true,
                    promptPreview = userPrompt
                )

                val notice = when {
                    index > 0 && firstFailureWasRateLimit ->
                        "Daily limit reached for the main model, switched to backup (${MayaModelConfig.labelFor(modelId)})."
                    index > 0 ->
                        "Main model was slow or unavailable — replied with ${MayaModelConfig.labelFor(modelId)}."
                    else -> null
                }

                emit(
                    ChatStreamEvent.Complete(
                        finalText = finalText,
                        grounding = latestGrounding,
                        modelUsed = modelId,
                        switchedNotice = notice
                    )
                )
                return@flow
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    val latencyMs = System.currentTimeMillis() - attemptStart
                    Log.w(TAG, "Model $modelId timed out after ${latencyMs}ms")
                    diagnosticsStore?.recordRequest(
                        path = pathLabel,
                        modelId = modelId,
                        latencyMs = latencyMs,
                        success = false,
                        errorCode = "TIMEOUT",
                        errorMessage = "Timed out after ${attemptTimeoutMs / 1000}s",
                        promptPreview = userPrompt
                    )
                    lastError = e
                    val nextModel = candidates.getOrNull(index + 1)
                    if (nextModel != null && accumulated.isEmpty()) {
                        emit(ChatStreamEvent.SwitchingModel(fromModel = modelId, toModel = nextModel))
                        continue
                    } else if (accumulated.isNotBlank()) {
                        // Partial stream already delivered useful text before timeout; complete gracefully
                        emit(
                            ChatStreamEvent.Complete(
                                finalText = accumulated.toString().trim(),
                                grounding = latestGrounding,
                                modelUsed = modelId
                            )
                        )
                        return@flow
                    } else {
                        throw e
                    }
                } else {
                    throw e
                }
            } catch (e: Exception) {
                val latencyMs = System.currentTimeMillis() - attemptStart
                val code = FriendlyErrorClassifier.extractErrorCode(e)
                val reason = FriendlyErrorClassifier.extractShortReason(e)
                Log.w(TAG, "Model $modelId failed ($code): $reason", e)
                diagnosticsStore?.recordRequest(
                    path = pathLabel,
                    modelId = modelId,
                    latencyMs = latencyMs,
                    success = false,
                    errorCode = code,
                    errorMessage = reason,
                    promptPreview = userPrompt
                )
                lastError = e
                if (index == 0 && FriendlyErrorClassifier.isRateLimitOrQuotaError(e)) {
                    firstFailureWasRateLimit = true
                }
                val nextModel = candidates.getOrNull(index + 1)
                if (nextModel != null && accumulated.isEmpty() && FriendlyErrorClassifier.isFallbackTrigger(e)) {
                    val switchNotice = if (firstFailureWasRateLimit) {
                        "Daily limit reached for the main model, switching to backup…"
                    } else {
                        null
                    }
                    emit(
                        ChatStreamEvent.SwitchingModel(
                            fromModel = modelId,
                            toModel = nextModel,
                            notice = switchNotice
                        )
                    )
                    continue
                }
                throw e
            }
        }

        throw (lastError ?: IllegalStateException("All configured AI models failed to reply."))
    }.flowOn(Dispatchers.IO)

    /**
     * Structured device-action planner for Maya when a prompt looks like a phone/tool command
     * that wasn't already handled at 0ms by [com.example.core.intent.LocalIntentRouter].
     *
     * Uses the same ordered fallback chain (`gemini-3.5-flash-lite` -> `gemini-3.1-flash-lite` ->
     * `gemini-3.5-flash`), 10s per-attempt timeout, max 2 silent retries, and compact 5-memory /
     * 10-message context.
     */
    suspend fun planAndRespond(
        userPrompt: String,
        role: ChatbotRole = ChatbotRole.CONCIERGE,
        memoryContext: List<String>,
        workspaceContext: String,
        recentHistory: List<Pair<String, String>>,
        contactNames: List<String> = emptyList(),
        installedApps: List<String> = emptyList(),
        language: AssistantLanguage = AssistantLanguage.BILINGUAL,
        orderedModels: List<String> = MayaModelConfig.DEFAULT_TEXT_CHAIN,
        smartMode: Boolean = false,
        diagnosticsStore: MayaDiagnosticsStore? = null
    ): GeminiStructuredResult {
        val candidates = orderedModels
            .distinct()
            .take(MayaModelConfig.MAX_SILENT_FALLBACK_RETRIES + 1)
            .ifEmpty { MayaModelConfig.DEFAULT_TEXT_CHAIN }

        fun buildSystemBrief(compactForFallback: Boolean): String {
            val clockLine = DeviceClockTool.getCurrentDateTime().modelContextLine
            val raw = buildString {
                appendLine(role.systemPrompt)
                appendLine(languageDirective(language))
                appendLine(clockLine)
                appendLine("ALLOWED_ACTIONS: NONE, GET_DATETIME, CREATE_REMINDER, LIST_REMINDERS, DELETE_REMINDER, SNOOZE_REMINDER, REMEMBER_FACT, RECALL_MEMORY, FORGET_MEMORY, BRIEF_ME, CALL_CONTACT, SEND_SMS, WHATSAPP_MESSAGE, WHATSAPP_CALL, OPEN_APP, SET_ALARM, SET_TIMER, NAVIGATE_MAPS, SEARCH_PLAY_STORE, PLAY_MUSIC, PLAY_YOUTUBE, WHATS_PLAYING, SEARCH_YOUTUBE, WEB_SEARCH, WEB_SEARCH_SUMMARY, KEEP_NOTE, CALENDAR, GMAIL, SEARCH_VAULT, WORKSPACE_SUMMARY, GENERATE_IMAGE, OPEN_SETTINGS, GET_CONNECTIVITY_STATUS, TOGGLE_WIFI, TOGGLE_BLUETOOTH, SET_VOLUME, BATTERY_LEVEL, FLASHLIGHT_ON, FLASHLIGHT_OFF, FLASHLIGHT_TOGGLE, SET_RINGER_MODE, DO_NOT_DISTURB, SET_BRIGHTNESS, MEDIA_CONTROL, GET_DEVICE_INFO, SHARE_TEXT, COPY_CLIPBOARD, OPEN_CAMERA, OPEN_GALLERY, WHERE_AM_I, SHARE_LOCATION, LAUNCH_QUICK_ACTION, CALCULATE.")
                appendLine("HONESTY RULE: Android does not allow silently toggling Wi-Fi, Bluetooth, mobile data, hotspot, or airplane mode. Use TOGGLE_WIFI, TOGGLE_BLUETOOTH, or OPEN_SETTINGS.")
                appendLine("MEMORY: Only put lasting personal facts in memoryFact. NEVER save passwords, OTPs, PINs, or card numbers.")
                if (contactNames.isNotEmpty()) {
                    appendLine("Contacts: ${contactNames.take(25).joinToString(", ")}")
                }
                if (installedApps.isNotEmpty()) {
                    appendLine("Installed Apps: ${installedApps.take(25).joinToString(", ")}")
                }
                if (memoryContext.isNotEmpty()) {
                    appendLine("Memories:")
                    memoryContext.take(MayaModelConfig.MAX_MEMORIES_IN_PROMPT).forEach { appendLine("- ${it.take(150)}") }
                }
                if (workspaceContext.isNotBlank() && !compactForFallback) {
                    appendLine("Workspace: ${workspaceContext.take(350)}")
                }
                if (recentHistory.isNotEmpty()) {
                    appendLine("Recent messages:")
                    recentHistory.takeLast(MayaModelConfig.MAX_HISTORY_MESSAGES_IN_PROMPT).forEach { (r, text) ->
                        appendLine("$r: ${text.take(200)}")
                    }
                }
                appendLine("User says: $userPrompt")
            }
            return if (compactForFallback && raw.length > MayaModelConfig.MAX_COMPACT_FALLBACK_PROMPT_CHARS) {
                raw.take(MayaModelConfig.MAX_COMPACT_FALLBACK_PROMPT_CHARS)
            } else {
                raw
            }
        }

        val pathLabel = if (smartMode) "Smart Action" else "Action Plan"

        return withContext(Dispatchers.IO) {
            var lastError: Throwable? = null
            var firstWasRateLimit = false

            for ((index, modelId) in candidates.withIndex()) {
                val attemptStart = System.currentTimeMillis()
                val brief = buildSystemBrief(compactForFallback = modelId == MayaModelConfig.TEXT_FALLBACK_2_MODEL)
                try {
                    val response = withTimeout(attemptTimeoutMs) {
                        buildStructuredModel(modelId).generateContent(brief)
                    }
                    val jsonText = response.text ?: throw IllegalStateException("Empty response from $modelId")
                    val parsed = parseStructuredJson(
                        jsonText = jsonText,
                        userPrompt = userPrompt,
                        modelUsed = modelId,
                        switchedNotice = when {
                            index > 0 && firstWasRateLimit ->
                                "Daily limit reached for the main model, switched to backup (${MayaModelConfig.labelFor(modelId)})."
                            index > 0 ->
                                "Switched to backup (${MayaModelConfig.labelFor(modelId)})."
                            else -> null
                        }
                    )
                    diagnosticsStore?.recordRequest(
                        path = pathLabel,
                        modelId = modelId,
                        latencyMs = System.currentTimeMillis() - attemptStart,
                        success = true,
                        promptPreview = userPrompt
                    )
                    return@withContext parsed
                } catch (e: CancellationException) {
                    if (e is TimeoutCancellationException) {
                        diagnosticsStore?.recordRequest(
                            path = pathLabel,
                            modelId = modelId,
                            latencyMs = System.currentTimeMillis() - attemptStart,
                            success = false,
                            errorCode = "TIMEOUT",
                            errorMessage = "Timed out after ${attemptTimeoutMs / 1000}s",
                            promptPreview = userPrompt
                        )
                        lastError = e
                        if (index + 1 < candidates.size) continue
                        throw e
                    } else {
                        throw e
                    }
                } catch (e: Exception) {
                    val code = FriendlyErrorClassifier.extractErrorCode(e)
                    val reason = FriendlyErrorClassifier.extractShortReason(e)
                    Log.w(TAG, "Structured planner $modelId failed ($code): $reason", e)
                    diagnosticsStore?.recordRequest(
                        path = pathLabel,
                        modelId = modelId,
                        latencyMs = System.currentTimeMillis() - attemptStart,
                        success = false,
                        errorCode = code,
                        errorMessage = reason,
                        promptPreview = userPrompt
                    )
                    lastError = e
                    if (index == 0 && FriendlyErrorClassifier.isRateLimitOrQuotaError(e)) {
                        firstWasRateLimit = true
                    }
                    if (index + 1 < candidates.size && FriendlyErrorClassifier.isFallbackTrigger(e)) {
                        continue
                    }
                    throw e
                }
            }
            throw (lastError ?: IllegalStateException("All configured planner models failed."))
        }
    }

    private fun parseStructuredJson(
        jsonText: String,
        userPrompt: String,
        modelUsed: String,
        switchedNotice: String?
    ): GeminiStructuredResult {
        val json = JSONObject(jsonText)
        val reply = json.optString("reply", "Done.").ifBlank { "Done." }
        val actionType = json.optString("actionType", "NONE").trim().uppercase()
        val target = json.optString("target", "").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val queryOrBody = json.optString("queryOrBody", "").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val subjectOrWhen = json.optString("subjectOrWhen", "").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        val repeatRule = json.optString("repeatRule", "Once").takeIf { it.isNotBlank() && it != "null" } ?: "Once"
        val alarmHour = if (json.has("alarmHour") && !json.isNull("alarmHour")) json.optInt("alarmHour", 7) else 7
        val alarmMinute = if (json.has("alarmMinute") && !json.isNull("alarmMinute")) json.optInt("alarmMinute", 0) else 0
        val timerSeconds = if (json.has("timerSeconds") && !json.isNull("timerSeconds")) json.optInt("timerSeconds", 60) else 60
        val memoryFact = json.optString("memoryFact", "").takeIf { it.isNotBlank() && it != "null" }
        val rawCategory = json.optString("memoryCategory", "personal").trim().lowercase()
        val memoryCategory = if (rawCategory in ALLOWED_MEMORY_CATEGORIES) rawCategory else "personal"

        val generateImagePrompt = if (actionType == "GENERATE_IMAGE") {
            queryOrBody.ifBlank { target.ifBlank { userPrompt } }
        } else null

        val action = when (actionType) {
            "GET_DATETIME" -> AssistantAction.GetCurrentDateTime
            "CREATE_REMINDER" -> AssistantAction.CreateReminder(
                text = target.ifBlank { queryOrBody.ifBlank { userPrompt } },
                datetimeText = subjectOrWhen.ifBlank { userPrompt },
                repeat = repeatRule
            )
            "LIST_REMINDERS" -> AssistantAction.ListReminders(filterDay = target.ifBlank { queryOrBody })
            "DELETE_REMINDER" -> AssistantAction.DeleteReminder(target.ifBlank { queryOrBody })
            "SNOOZE_REMINDER" -> AssistantAction.SnoozeReminder(
                query = target.ifBlank { queryOrBody },
                minutes = timerSeconds.coerceIn(1, 180)
            )
            "REMEMBER_FACT" -> AssistantAction.RememberFact(
                fact = queryOrBody.ifBlank { target.ifBlank { memoryFact.orEmpty() } },
                category = memoryCategory
            )
            "RECALL_MEMORY" -> AssistantAction.RecallMemory(queryOrBody.ifBlank { target })
            "FORGET_MEMORY" -> AssistantAction.ForgetMemory(queryOrBody.ifBlank { target })
            "BRIEF_ME" -> AssistantAction.BriefMe
            "CALL_CONTACT" -> AssistantAction.CallContact(target.ifBlank { userPrompt })
            "SEND_SMS" -> AssistantAction.SendSms(target.ifBlank { userPrompt }, queryOrBody)
            "WHATSAPP_MESSAGE" -> AssistantAction.WhatsAppMessage(target, queryOrBody, isCall = false)
            "WHATSAPP_CALL" -> AssistantAction.WhatsAppMessage(target, "", isCall = true)
            "OPEN_APP" -> AssistantAction.OpenApp(target.ifBlank { queryOrBody })
            "SET_ALARM" -> AssistantAction.SetAlarm(
                hour = alarmHour,
                minute = alarmMinute,
                label = subjectOrWhen.ifBlank { "Maya Alarm" }
            )
            "SET_TIMER" -> AssistantAction.SetTimer(
                seconds = timerSeconds,
                label = subjectOrWhen.ifBlank { "Maya Timer" }
            )
            "NAVIGATE_MAPS" -> AssistantAction.NavigateMaps(target.ifBlank { queryOrBody })
            "SEARCH_PLAY_STORE" -> AssistantAction.SearchPlayStore(queryOrBody.ifBlank { target })
            "SEARCH_YOUTUBE" -> AssistantAction.SearchYouTube(queryOrBody.ifBlank { target })
            "WEB_SEARCH" -> AssistantAction.WebSearch(queryOrBody.ifBlank { target })
            "WEB_SEARCH_SUMMARY" -> AssistantAction.WebSearchSummary(queryOrBody.ifBlank { target.ifBlank { userPrompt } })
            "KEEP_NOTE" -> AssistantAction.SaveKeepNote(
                title = target.ifBlank { "Maya Note" },
                body = queryOrBody.ifBlank { userPrompt }
            )
            "CALENDAR" -> AssistantAction.CreateCalendarEvent(
                title = target.ifBlank { "Meeting" },
                whenDescription = subjectOrWhen.ifBlank { queryOrBody }
            )
            "GMAIL" -> AssistantAction.ComposeGmail(
                recipient = target,
                subject = subjectOrWhen.ifBlank { "Message from Maya" },
                body = queryOrBody
            )
            "SEARCH_VAULT" -> AssistantAction.SearchVault(queryOrBody.ifBlank { target })
            "WORKSPACE_SUMMARY" -> AssistantAction.ReadWorkspaceSummary
            "GENERATE_IMAGE" -> AssistantAction.GenerateImage(queryOrBody.ifBlank { target.ifBlank { userPrompt } })
            "OPEN_SETTINGS" -> AssistantAction.OpenSettingsShortcut(target.ifBlank { queryOrBody.ifBlank { "settings" } })
            "GET_CONNECTIVITY_STATUS" -> AssistantAction.GetConnectivityStatus
            "TOGGLE_WIFI" -> AssistantAction.ToggleWifi(
                enable = when (target.lowercase()) {
                    "on", "true" -> true
                    "off", "false" -> false
                    else -> null
                }
            )
            "TOGGLE_BLUETOOTH" -> AssistantAction.ToggleBluetooth(
                enable = when (target.lowercase()) {
                    "on", "true" -> true
                    "off", "false" -> false
                    else -> null
                }
            )
            "SET_VOLUME" -> {
                val hasPct = json.has("timerSeconds") && !json.isNull("timerSeconds")
                val dir = target.ifBlank { if (hasPct) "set" else "up" }
                val stream = subjectOrWhen.ifBlank { "media" }
                AssistantAction.AdjustVolume(
                    direction = dir,
                    stream = stream,
                    percent = if (hasPct) timerSeconds.coerceIn(0, 100) else null
                )
            }
            "FLASHLIGHT_ON" -> AssistantAction.ToggleFlashlight(enabled = true)
            "FLASHLIGHT_OFF" -> AssistantAction.ToggleFlashlight(enabled = false)
            "FLASHLIGHT_TOGGLE" -> AssistantAction.ToggleFlashlight(enabled = null, toggle = true)
            "SET_RINGER_MODE" -> AssistantAction.SetRingerMode(target.ifBlank { "normal" })
            "DO_NOT_DISTURB" -> AssistantAction.SetDoNotDisturb(!target.equals("off", ignoreCase = true))
            "SET_BRIGHTNESS" -> {
                val hasPct = json.has("timerSeconds") && !json.isNull("timerSeconds")
                AssistantAction.SetBrightness(
                    direction = target,
                    percent = if (hasPct) timerSeconds.coerceIn(5, 100) else null
                )
            }
            "MEDIA_CONTROL" -> AssistantAction.MediaControl(target.ifBlank { "play_pause" })
            "PLAY_MUSIC" -> AssistantAction.PlayMusic(
                query = queryOrBody.ifBlank { target },
                app = subjectOrWhen.ifBlank { "auto" }
            )
            "PLAY_YOUTUBE" -> AssistantAction.PlayYouTube(
                query = queryOrBody.ifBlank { target },
                openSubscriptions = target.equals("subscriptions", ignoreCase = true),
                searchOnly = subjectOrWhen.equals("search", ignoreCase = true)
            )
            "WHATS_PLAYING" -> AssistantAction.WhatsPlaying
            "GET_DEVICE_INFO" -> AssistantAction.GetDeviceInfo
            "BATTERY_LEVEL" -> AssistantAction.ReadBatteryLevel
            "SHARE_TEXT" -> {
                val body = queryOrBody.ifBlank { target }
                AssistantAction.ShareText(text = body, shareLastAnswer = body.isBlank())
            }
            "COPY_CLIPBOARD" -> {
                val body = queryOrBody.ifBlank { target }
                AssistantAction.CopyToClipboard(text = body, copyLastAnswer = body.isBlank())
            }
            "OPEN_CAMERA" -> AssistantAction.OpenCamera(target.ifBlank { "photo" })
            "OPEN_GALLERY" -> AssistantAction.OpenGallery
            "WHERE_AM_I" -> AssistantAction.WhereAmI
            "SHARE_LOCATION" -> AssistantAction.ShareLocation(
                channel = subjectOrWhen.ifBlank { if (target.isNotBlank()) "whatsapp" else "maps" },
                recipient = target
            )
            "LAUNCH_QUICK_ACTION" -> AssistantAction.LaunchQuickAction(target.ifBlank { queryOrBody.ifBlank { "scan_qr" } })
            "CALCULATE" -> AssistantAction.CalculateOrConvert(queryOrBody.ifBlank { target.ifBlank { userPrompt } })
            else -> AssistantAction.None
        }

        return GeminiStructuredResult(
            reply = reply,
            action = action,
            generateImagePrompt = generateImagePrompt,
            memoryFactToSave = if (action is AssistantAction.RememberFact) null else memoryFact,
            memoryCategory = memoryCategory,
            modelUsed = modelUsed,
            switchedNotice = switchedNotice
        )
    }

    /**
     * Diagnostic health check for Settings -> Diagnostics -> "Test models".
     * Sends "hi" to every configured text/smart model with a 10-second timeout
     * and reports which models work, how fast they replied, and any exact error code/message.
     */
    suspend fun testAllConfiguredModels(
        diagnosticsStore: MayaDiagnosticsStore? = null
    ): List<ModelHealthTestResult> = withContext(Dispatchers.IO) {
        MayaModelConfig.DIAGNOSTIC_TEXT_TEST_MODELS.map { modelId ->
            val start = System.currentTimeMillis()
            try {
                val replyText = withTimeout(attemptTimeoutMs) {
                    if (healthTestOverride != null) {
                        healthTestOverride.invoke(modelId)
                    } else {
                        val model = buildTextStreamModel(
                            modelId = modelId,
                            systemPrompt = "Reply briefly with Hi.",
                            smartMode = modelId == MayaModelConfig.TEXT_SMART_MODEL
                        )
                        model.generateContent("hi").text.orEmpty()
                    }
                }
                val latency = System.currentTimeMillis() - start
                if (replyText.isBlank()) {
                    throw IllegalStateException("Empty reply from $modelId")
                }
                diagnosticsStore?.recordRequest(
                    path = "Diagnostic Test",
                    modelId = modelId,
                    latencyMs = latency,
                    success = true,
                    promptPreview = "hi"
                )
                ModelHealthTestResult(
                    modelId = modelId,
                    label = MayaModelConfig.labelFor(modelId),
                    passed = true,
                    latencyMs = latency
                )
            } catch (e: CancellationException) {
                if (e is TimeoutCancellationException) {
                    val latency = System.currentTimeMillis() - start
                    diagnosticsStore?.recordRequest(
                        path = "Diagnostic Test",
                        modelId = modelId,
                        latencyMs = latency,
                        success = false,
                        errorCode = "TIMEOUT",
                        errorMessage = "Timed out after ${attemptTimeoutMs / 1000}s",
                        promptPreview = "hi"
                    )
                    ModelHealthTestResult(
                        modelId = modelId,
                        label = MayaModelConfig.labelFor(modelId),
                        passed = false,
                        latencyMs = latency,
                        errorCode = "TIMEOUT",
                        errorMessage = "Timed out after ${attemptTimeoutMs / 1000}s"
                    )
                } else {
                    throw e
                }
            } catch (e: Exception) {
                val latency = System.currentTimeMillis() - start
                val code = FriendlyErrorClassifier.extractErrorCode(e)
                val reason = FriendlyErrorClassifier.extractShortReason(e)
                diagnosticsStore?.recordRequest(
                    path = "Diagnostic Test",
                    modelId = modelId,
                    latencyMs = latency,
                    success = false,
                    errorCode = code,
                    errorMessage = reason,
                    promptPreview = "hi"
                )
                ModelHealthTestResult(
                    modelId = modelId,
                    label = MayaModelConfig.labelFor(modelId),
                    passed = false,
                    latencyMs = latency,
                    errorCode = code,
                    errorMessage = reason
                )
            }
        }
    }

    /**
     * Runs a live Google Search-grounded query and returns a short 1-3 sentence spoken-friendly summary.
     */
    suspend fun fetchWebSearchSummary(
        query: String,
        language: AssistantLanguage,
        diagnosticsStore: MayaDiagnosticsStore? = null
    ): WebSearchSummaryResult {
        val clockLine = DeviceClockTool.getCurrentDateTime().modelContextLine
        val modelId = MayaModelConfig.TEXT_FALLBACK_2_MODEL
        val searchModel = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = modelId,
            tools = listOf(Tool.googleSearch()),
            generationConfig = generationConfig {
                temperature = 0.35f
                thinkingConfig = thinkingConfig {
                    thinkingLevel = MayaModelConfig.fastestThinkingLevelFor(modelId)
                }
            },
            systemInstruction = content {
                text(
                    "You are Maya. $clockLine ${languageDirective(language)} Summarize the answer from live Google Search clearly in 1-3 short, simple spoken sentences. No markdown tables."
                )
            }
        )
        return withContext(Dispatchers.IO) {
            val start = System.currentTimeMillis()
            try {
                val response = withTimeout(15_000L) {
                    searchModel.generateContent(query)
                }
                val text = response.text?.trim().orEmpty()
                    .ifBlank { "I couldn't find a clear answer for \"$query\" right now." }
                diagnosticsStore?.recordRequest(
                    path = "Web Search",
                    modelId = modelId,
                    latencyMs = System.currentTimeMillis() - start,
                    success = true,
                    promptPreview = query
                )
                WebSearchSummaryResult(
                    summary = text,
                    grounding = extractGrounding(response)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Web search summary failed", e)
                diagnosticsStore?.recordRequest(
                    path = "Web Search",
                    modelId = modelId,
                    latencyMs = System.currentTimeMillis() - start,
                    success = false,
                    errorCode = FriendlyErrorClassifier.extractErrorCode(e),
                    errorMessage = FriendlyErrorClassifier.extractShortReason(e),
                    promptPreview = query
                )
                WebSearchSummaryResult(
                    summary = "I couldn't reach web search right now. Check your internet connection.",
                    grounding = null
                )
            }
        }
    }

    /**
     * Multi-turn grounded streaming chat (Google Search / Maps / Smart / Fast Lite).
     * Delegates to [streamTextChatWithFallback] so timeouts, fallback chain, and Diagnostics apply uniformly.
     */
    fun streamMultiTurnChat(
        userPrompt: String,
        historyPairs: List<Pair<String, String>>,
        mode: GeminiChatMode,
        role: ChatbotRole,
        memoryContext: List<String>,
        workspaceContext: String,
        language: AssistantLanguage,
        locationLat: Double? = null,
        locationLng: Double? = null,
        orderedModels: List<String>? = null,
        diagnosticsStore: MayaDiagnosticsStore? = null
    ): Flow<ChatStreamEvent> {
        val tools = buildList {
            if (mode.usesGoogleSearch) add(Tool.googleSearch())
            if (mode.usesGoogleMaps) add(Tool.googleMaps())
        }.takeIf { it.isNotEmpty() }

        val toolConfig = if (mode.usesGoogleMaps && locationLat != null && locationLng != null) {
            ToolConfig(
                retrievalConfig = RetrievalConfig.builder()
                    .setLatLng(LatLng(latitude = locationLat, longitude = locationLng))
                    .setLanguageCode(if (language == AssistantLanguage.HINDI) "hi-IN" else "en-US")
                    .build()
            )
        } else {
            null
        }

        val chain = orderedModels ?: when (mode) {
            GeminiChatMode.DEEP_REASONING -> listOf(
                MayaModelConfig.TEXT_SMART_MODEL,
                MayaModelConfig.TEXT_PRIMARY_MODEL,
                MayaModelConfig.TEXT_FALLBACK_1_MODEL
            )
            GeminiChatMode.SEARCH_GROUNDED, GeminiChatMode.MAPS_GROUNDED -> listOf(
                MayaModelConfig.TEXT_FALLBACK_2_MODEL,
                MayaModelConfig.TEXT_PRIMARY_MODEL
            )
            else -> MayaModelConfig.DEFAULT_TEXT_CHAIN
        }

        return streamTextChatWithFallback(
            userPrompt = userPrompt,
            historyPairs = historyPairs,
            role = role,
            memoryContext = memoryContext,
            workspaceContext = workspaceContext,
            language = language,
            orderedModels = chain,
            smartMode = mode == GeminiChatMode.DEEP_REASONING,
            diagnosticsStore = diagnosticsStore,
            tools = tools,
            toolConfig = toolConfig
        )
    }

    suspend fun queryMapsGrounding(
        query: String,
        latitude: Double?,
        longitude: Double?,
        language: AssistantLanguage
    ): MapsGroundedResult {
        val clockLine = DeviceClockTool.getCurrentDateTime().modelContextLine
        val retrievalConfig = if (latitude != null && longitude != null) {
            RetrievalConfig.builder()
                .setLatLng(LatLng(latitude = latitude, longitude = longitude))
                .setLanguageCode(if (language == AssistantLanguage.HINDI) "hi-IN" else "en-US")
                .build()
        } else {
            null
        }
        val mapsModel = Firebase.ai(backend = GenerativeBackend.googleAI()).generativeModel(
            modelName = MayaModelConfig.TEXT_FALLBACK_2_MODEL,
            tools = listOf(Tool.googleMaps()),
            toolConfig = retrievalConfig?.let { ToolConfig(retrievalConfig = it) },
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = MayaModelConfig.fastestThinkingLevelFor(MayaModelConfig.TEXT_FALLBACK_2_MODEL)
                }
            },
            systemInstruction = content {
                text(
                    "You are Maya's Maps Guide. $clockLine Answer clearly and concisely with real-world place details, addresses, and hours. ${languageDirective(language)}"
                )
            }
        )

        return withContext(Dispatchers.IO) {
            try {
                val response = withTimeout(20_000L) {
                    mapsModel.generateContent(query)
                }
                val text = response.text?.trim().orEmpty()
                    .ifBlank { "No Maps results returned." }
                val places = extractGrounding(response)?.mapsPlaces.orEmpty()
                MapsGroundedResult(text = text, places = places)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Maps grounding timed out", e)
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Maps grounding failed", e)
                throw e
            }
        }
    }

    suspend fun generateOrEditImage(
        prompt: String,
        inputBitmap: Bitmap?,
        aspectRatio: StudioAspectRatio = StudioAspectRatio.SQUARE
    ): Bitmap {
        val model = buildImageModel(aspectRatio)
        return withContext(Dispatchers.IO) {
            try {
                val response = withTimeout(60_000L) {
                    if (inputBitmap != null) {
                        model.generateContent(
                            content {
                                image(inputBitmap)
                                text(prompt)
                            }
                        )
                    } else {
                        model.generateContent(prompt)
                    }
                }
                val imagePart = response.candidates.firstOrNull()
                    ?.content?.parts?.filterIsInstance<ImagePart>()
                    ?.firstOrNull()
                imagePart?.image ?: throw IllegalStateException(
                    "No image was returned right now."
                )
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Image generation timed out", e)
                throw e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Image generation/editing failed", e)
                throw e
            }
        }
    }

    fun streamVisionAnalysis(
        prompt: String,
        bitmap: Bitmap,
        memoryContext: List<String>,
        language: AssistantLanguage = AssistantLanguage.BILINGUAL
    ): Flow<String> = flow {
        val clockLine = DeviceClockTool.getCurrentDateTime().modelContextLine
        val fullPrompt = buildString {
            appendLine("You are Maya, a warm, clear multimodal Android assistant. $clockLine ${languageDirective(language)}")
            if (memoryContext.isNotEmpty()) {
                appendLine("User memories: ${memoryContext.take(MayaModelConfig.MAX_MEMORIES_IN_PROMPT).joinToString("; ")}")
            }
            appendLine("Analyze this image clearly in 1-3 short sentences unless detail is asked: ${prompt.ifBlank { "Describe what you see and suggest helpful next actions." }}")
        }
        val accumulated = StringBuilder()
        withTimeout(25_000L) {
            visionModel.generateContentStream(
                content {
                    image(bitmap)
                    text(fullPrompt)
                }
            ).collect { chunk ->
                val piece = chunk.text.orEmpty()
                if (piece.isNotEmpty()) {
                    accumulated.append(piece)
                    emit(accumulated.toString())
                }
            }
        }
    }.flowOn(Dispatchers.IO)

    private fun extractGrounding(response: GenerateContentResponse): GroundingAttachment? {
        val metadata = response.candidates.firstOrNull()?.groundingMetadata ?: return null
        val chunks = metadata.groundingChunks
        val webLinks = chunks.mapNotNull { chunk ->
            chunk.web?.let { web ->
                val uri = web.uri ?: return@let null
                WebSourceLink(
                    title = web.title ?: uri,
                    uri = uri,
                    domain = web.domain.orEmpty()
                )
            }
        }.distinctBy { it.uri }

        val mapLinks = chunks.mapNotNull { chunk ->
            chunk.maps?.let { maps ->
                val uri = maps.uri ?: return@let null
                MapsPlaceLink(
                    title = maps.title ?: "Place on Google Maps",
                    uri = uri,
                    placeId = maps.placeId.orEmpty()
                )
            }
        }.distinctBy { it.uri }

        val searchHtml = metadata.searchEntryPoint?.renderedContent?.takeIf { it.isNotBlank() }

        if (webLinks.isEmpty() && mapLinks.isEmpty() && searchHtml == null) return null
        return GroundingAttachment(
            webSources = webLinks,
            searchSuggestionsHtml = searchHtml,
            mapsPlaces = mapLinks
        )
    }

    companion object {
        private const val TAG = "MayaGeminiRepo"
        const val MODEL_DEFAULT_FLASH = MayaModelConfig.TEXT_SMART_MODEL
        const val MODEL_FAST_LITE = MayaModelConfig.TEXT_PRIMARY_MODEL
        const val MODEL_IMAGE_NANO_BANANA = MayaModelConfig.IMAGE_MODEL
        private val ALLOWED_MEMORY_CATEGORIES = setOf(
            "personal", "preference", "family", "routine", "fact", "contact_alias"
        )
    }
}
