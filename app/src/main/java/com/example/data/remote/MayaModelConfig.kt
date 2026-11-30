package com.example.data.remote

import com.google.firebase.ai.type.ThinkingLevel

/**
 * Single centralized configuration for ALL Maya AI model IDs, routing limits,
 * timeouts, thinking budgets, and daily quota guards.
 *
 * Change any model ID in this one file to update Maya's Live voice, text chat,
 * Smart mode, fallback chain, and Diagnostics health check everywhere.
 */
object MayaModelConfig {

    // -------------------------------------------------------------------------
    // 1. LIVE VOICE PATH (Firebase AI Logic Live API)
    // -------------------------------------------------------------------------
    // Verified against Firebase AI Logic Live API supported models:
    // "Gemini 3.8 Live" and Live Extended Thinking are NOT currently available in
    // Firebase AI Logic (Live API currently supports `gemini-3.1-flash-live-preview`
    // and `gemini-2.5-flash-native-audio-preview-12-2025`, and Live thinking config
    // is not yet exposed by the SDK). Closest working Live default & fallback:
    const val LIVE_PRIMARY_MODEL = "gemini-3.1-flash-live-preview"
    const val LIVE_THINK_HARDER_MODEL = "gemini-3.1-flash-live-preview"
    const val LIVE_FALLBACK_MODEL = "gemini-2.5-flash-native-audio-preview-12-2025"

    // -------------------------------------------------------------------------
    // 2. TEXT CHAT PATH (Fast primary + automatic fallback chain)
    // -------------------------------------------------------------------------
    // Verified against Firebase AI Logic supported models:
    // - `gemini-3.5-flash-lite`: Available & stable (supports ThinkingLevel.MINIMAL)
    // - `gemini-3.1-flash-lite`: Available & stable (supports ThinkingLevel.MINIMAL)
    // - "Gemma 4 31B" (`gemma-*`): NOT available on Firebase AI Logic (`Firebase.ai`
    //   only hosts Gemini models). Closest working compact-prompt fallback:
    //   `gemini-3.5-flash` (stable, supports ThinkingLevel.MINIMAL) with a strict
    //   ~12K-token (~36,000 char) prompt ceiling.
    const val TEXT_PRIMARY_MODEL = "gemini-3.5-flash-lite"
    const val TEXT_FALLBACK_1_MODEL = "gemini-3.1-flash-lite"
    const val TEXT_FALLBACK_2_MODEL = "gemini-3.5-flash"

    // -------------------------------------------------------------------------
    // 3. SMART MODE (Hard questions only — capped at 20/day, warn at 15/20)
    // -------------------------------------------------------------------------
    // Verified: `gemini-3.8-flash` is available & stable, and requires LOW/MEDIUM/HIGH
    // thinking (does NOT accept ThinkingLevel.MINIMAL).
    const val TEXT_SMART_MODEL = "gemini-3.8-flash"

    // -------------------------------------------------------------------------
    // 4. IMAGE STUDIO & VISION
    // -------------------------------------------------------------------------
    const val IMAGE_MODEL = "gemini-nano-banana-2.1"
    const val VISION_MODEL = "gemini-3.5-flash"

    // -------------------------------------------------------------------------
    // 5. SPEED, TIMEOUT, RETRY, CONTEXT & QUOTA GUARD CONSTANTS
    // -------------------------------------------------------------------------
    const val TEXT_ATTEMPT_TIMEOUT_MS = 10_000L
    const val MAX_SILENT_FALLBACK_RETRIES = 2
    const val MAX_MEMORIES_IN_PROMPT = 5
    const val MAX_HISTORY_MESSAGES_IN_PROMPT = 10
    /** ~12K tokens ceiling (approx 3 chars/token for mixed English/Hindi) for fallback #2. */
    const val MAX_COMPACT_FALLBACK_PROMPT_CHARS = 36_000

    const val SMART_MODE_DAILY_LIMIT = 20
    const val SMART_MODE_WARN_AT = 15
    const val LOW_QUOTA_THRESHOLD_RATIO = 0.10

    /** Ordered default fast text fallback chain (primary + max 2 silent fallbacks). */
    val DEFAULT_TEXT_CHAIN: List<String> = listOf(
        TEXT_PRIMARY_MODEL,
        TEXT_FALLBACK_1_MODEL,
        TEXT_FALLBACK_2_MODEL
    )

    /** Ordered Live voice connection chain. */
    val DEFAULT_LIVE_CHAIN: List<String> = listOf(
        LIVE_PRIMARY_MODEL,
        LIVE_FALLBACK_MODEL
    )

    /** Models checked by Settings -> Diagnostics -> "Test models". */
    val DIAGNOSTIC_TEXT_TEST_MODELS: List<String> = listOf(
        TEXT_PRIMARY_MODEL,
        TEXT_FALLBACK_1_MODEL,
        TEXT_FALLBACK_2_MODEL,
        TEXT_SMART_MODEL
    )

    /** Daily soft-quota budgets used by the Usage Guard (<10% left auto-prefers next model). */
    val DAILY_QUOTA_BY_MODEL: Map<String, Int> = mapOf(
        TEXT_PRIMARY_MODEL to 500,
        TEXT_FALLBACK_1_MODEL to 500,
        TEXT_FALLBACK_2_MODEL to 250,
        TEXT_SMART_MODEL to SMART_MODE_DAILY_LIMIT,
        LIVE_PRIMARY_MODEL to 100,
        LIVE_FALLBACK_MODEL to 100
    )

    fun dailyQuotaFor(modelId: String): Int =
        DAILY_QUOTA_BY_MODEL[modelId] ?: 250

    fun labelFor(modelId: String): String = when (modelId) {
        TEXT_PRIMARY_MODEL -> "Gemini 3.5 Flash Lite (Main)"
        TEXT_FALLBACK_1_MODEL -> "Gemini 3.1 Flash Lite (Backup 1)"
        TEXT_FALLBACK_2_MODEL -> "Gemini 3.5 Flash (Backup 2)"
        TEXT_SMART_MODEL -> "Gemini 3.8 Flash (Smart)"
        LIVE_PRIMARY_MODEL -> "Gemini 3.1 Flash Live (Primary)"
        LIVE_FALLBACK_MODEL -> "Gemini 2.5 Flash Live (Backup)"
        IMAGE_MODEL -> "Nano Banana 2.1 (Image)"
        "local_router" -> "On-device (Local)"
        else -> modelId
    }

    /**
     * Returns the fastest supported ThinkingLevel for each model.
     * IMPORTANT: `gemini-3.8-flash` does NOT support MINIMAL (HTTP 400); use LOW.
     */
    fun fastestThinkingLevelFor(modelId: String): ThinkingLevel = when (modelId) {
        TEXT_SMART_MODEL -> ThinkingLevel.LOW
        else -> ThinkingLevel.MINIMAL
    }

    /** Human-readable availability notes shown in Settings -> Diagnostics. */
    val AVAILABILITY_NOTES: List<String> = listOf(
        "Live Voice: Gemini 3.8 Live & Live Extended Thinking are not yet offered in Firebase AI Logic, so Maya uses $LIVE_PRIMARY_MODEL (fallback: $LIVE_FALLBACK_MODEL). \"Think harder (slower)\" enables deeper single-session reasoning instructions and resets automatically after the call.",
        "Text Backup 2: Gemma 4 31B is not hosted on Firebase AI Logic (Gemini models only), so Maya uses $TEXT_FALLBACK_2_MODEL with a compact ~12K-token prompt ceiling as Backup 2.",
        "Text Main / Backup 1 / Smart: $TEXT_PRIMARY_MODEL, $TEXT_FALLBACK_1_MODEL, and $TEXT_SMART_MODEL are all verified available on Firebase AI Logic."
    )
}
