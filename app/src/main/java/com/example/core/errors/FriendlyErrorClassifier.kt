package com.example.core.errors

import kotlinx.coroutines.TimeoutCancellationException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

enum class FriendlyErrorKind {
    NO_INTERNET,
    SLOW_NETWORK,
    DAILY_LIMIT_REACHED,
    MODEL_NOT_AVAILABLE,
    MODEL_BUSY,
    PERMISSION_DENIED,
    GENERIC
}

enum class FriendlyErrorAction {
    RETRY,
    OPEN_PERMISSIONS,
    OPEN_WIFI_SETTINGS
}

data class FriendlyErrorUi(
    val kind: FriendlyErrorKind,
    val title: String,
    val message: String,
    val actionLabel: String,
    val action: FriendlyErrorAction,
    val retryPrompt: String? = null
)

/**
 * Translates raw exceptions into clear, human-readable explanations of what actually happened
 * (never generic "Something went wrong"), plus exact diagnostic error codes and fallback triggers.
 */
object FriendlyErrorClassifier {

    fun classify(
        error: Throwable?,
        isOnline: Boolean = true,
        retryPrompt: String? = null
    ): FriendlyErrorUi {
        val raw = error?.message.orEmpty().lowercase()

        if (!isOnline ||
            error is UnknownHostException ||
            raw.contains("unable to resolve host") ||
            raw.contains("no address associated") ||
            raw.contains("network is unreachable") ||
            raw.contains("offline")
        ) {
            return FriendlyErrorUi(
                kind = FriendlyErrorKind.NO_INTERNET,
                title = "No internet",
                message = "No internet connection right now. On-device actions (time, date, battery, volume, flashlight, apps, alarms, and reminders) still work instantly.",
                actionLabel = "Retry",
                action = FriendlyErrorAction.RETRY,
                retryPrompt = retryPrompt
            )
        }

        if (error is TimeoutCancellationException ||
            error is SocketTimeoutException ||
            raw.contains("timeout") ||
            raw.contains("timed out")
        ) {
            return FriendlyErrorUi(
                kind = FriendlyErrorKind.SLOW_NETWORK,
                title = "Request timed out",
                message = "The AI servers took longer than 10 seconds to respond across primary and backup models. Check your signal and tap Retry.",
                actionLabel = "Retry",
                action = FriendlyErrorAction.RETRY,
                retryPrompt = retryPrompt
            )
        }

        if (raw.contains("model not found") ||
            raw.contains("is not found for api version") ||
            raw.contains("not supported for generatecontent") ||
            raw.contains("404") ||
            raw.contains("unsupported model")
        ) {
            return FriendlyErrorUi(
                kind = FriendlyErrorKind.MODEL_NOT_AVAILABLE,
                title = "Model not available",
                message = "The requested AI model is not available on this Firebase AI Logic backend right now. Open Settings → Diagnostics to test working models.",
                actionLabel = "Retry",
                action = FriendlyErrorAction.RETRY,
                retryPrompt = retryPrompt
            )
        }

        if (raw.contains("429") ||
            raw.contains("quota") ||
            raw.contains("rate limit") ||
            raw.contains("resource_exhausted")
        ) {
            return FriendlyErrorUi(
                kind = FriendlyErrorKind.DAILY_LIMIT_REACHED,
                title = "Daily limit reached",
                message = "Daily limit reached for the AI models right now. On-device commands still work, or wait a moment and tap Retry.",
                actionLabel = "Retry",
                action = FriendlyErrorAction.RETRY,
                retryPrompt = retryPrompt
            )
        }

        if (raw.contains("503") ||
            raw.contains("overloaded") ||
            raw.contains("service unavailable") ||
            raw.contains("unavailable")
        ) {
            return FriendlyErrorUi(
                kind = FriendlyErrorKind.MODEL_BUSY,
                title = "AI server temporarily busy",
                message = "Both the main and backup AI models are temporarily overloaded (503). Wait a few seconds and tap Retry.",
                actionLabel = "Retry",
                action = FriendlyErrorAction.RETRY,
                retryPrompt = retryPrompt
            )
        }

        if (error is SecurityException ||
            raw.contains("permission") ||
            raw.contains("denied")
        ) {
            return FriendlyErrorUi(
                kind = FriendlyErrorKind.PERMISSION_DENIED,
                title = "Permission missing",
                message = "Permission missing for that action. Tap Fix to allow it in App Settings.",
                actionLabel = "Fix",
                action = FriendlyErrorAction.OPEN_PERMISSIONS,
                retryPrompt = retryPrompt
            )
        }

        if (raw.contains("app check") || raw.contains("403") || raw.contains("401") || raw.contains("unauthenticated")) {
            return FriendlyErrorUi(
                kind = FriendlyErrorKind.MODEL_NOT_AVAILABLE,
                title = "Firebase App Check blocked",
                message = "Firebase AI Logic rejected the request (401/403). Check Settings → Diagnostics for details.",
                actionLabel = "Retry",
                action = FriendlyErrorAction.RETRY,
                retryPrompt = retryPrompt
            )
        }

        if (error is IOException) {
            return FriendlyErrorUi(
                kind = FriendlyErrorKind.SLOW_NETWORK,
                title = "Connection interrupted",
                message = "Your network connection dropped mid-reply. Tap Retry to ask again.",
                actionLabel = "Retry",
                action = FriendlyErrorAction.RETRY,
                retryPrompt = retryPrompt
            )
        }

        val detail = extractShortReason(error)
        return FriendlyErrorUi(
            kind = FriendlyErrorKind.GENERIC,
            title = "AI request could not finish",
            message = if (detail.isNotBlank()) {
                "Could not complete the reply: $detail. Open Settings → Diagnostics for full details."
            } else {
                "Could not reach the AI model right now. Check Settings → Diagnostics or tap Retry."
            },
            actionLabel = "Retry",
            action = FriendlyErrorAction.RETRY,
            retryPrompt = retryPrompt
        )
    }

    /**
     * Returns true when a text model failure should trigger an automatic silent fallback
     * to the next configured model: 429, 503, timeout, or "model not found" / 404.
     */
    fun isFallbackTrigger(error: Throwable?): Boolean {
        if (error == null) return false
        if (error is TimeoutCancellationException || error is SocketTimeoutException) return true
        val raw = error.message.orEmpty().lowercase()
        return raw.contains("429") ||
            raw.contains("503") ||
            raw.contains("404") ||
            raw.contains("timeout") ||
            raw.contains("timed out") ||
            raw.contains("quota") ||
            raw.contains("rate limit") ||
            raw.contains("resource_exhausted") ||
            raw.contains("unavailable") ||
            raw.contains("overloaded") ||
            raw.contains("model not found") ||
            raw.contains("is not found") ||
            raw.contains("not supported") ||
            raw.contains("empty response")
    }

    fun isRateLimitOrQuotaError(error: Throwable?): Boolean {
        val raw = error?.message.orEmpty().lowercase()
        return raw.contains("429") ||
            raw.contains("quota") ||
            raw.contains("rate limit") ||
            raw.contains("resource_exhausted")
    }

    fun extractErrorCode(error: Throwable?): String {
        if (error == null) return "UNKNOWN"
        if (error is TimeoutCancellationException || error is SocketTimeoutException) return "TIMEOUT"
        if (error is UnknownHostException) return "NO_INTERNET"
        if (error is SecurityException) return "PERMISSION"
        val raw = error.message.orEmpty()
        val lower = raw.lowercase()
        return when {
            lower.contains("429") || lower.contains("resource_exhausted") || lower.contains("quota") -> "429"
            lower.contains("503") || lower.contains("unavailable") || lower.contains("overloaded") -> "503"
            lower.contains("404") || lower.contains("model not found") || lower.contains("is not found") -> "404"
            lower.contains("403") -> "403"
            lower.contains("401") -> "401"
            lower.contains("400") || lower.contains("invalid_argument") -> "400"
            lower.contains("timeout") || lower.contains("timed out") -> "TIMEOUT"
            lower.contains("unable to resolve host") || lower.contains("offline") -> "NO_INTERNET"
            else -> error.javaClass.simpleName.ifBlank { "ERROR" }
        }
    }

    fun extractShortReason(error: Throwable?): String {
        if (error == null) return ""
        if (error is TimeoutCancellationException) return "Timed out after 10s"
        if (error is UnknownHostException) return "No internet connection"
        val msg = error.message?.trim().orEmpty()
        if (msg.isBlank()) return error.javaClass.simpleName
        return msg.replace('\n', ' ').take(140)
    }

    fun isRetryableLiveDrop(error: Throwable?): Boolean {
        val raw = error?.message.orEmpty().lowercase()
        return error is IOException ||
            error is TimeoutCancellationException ||
            raw.contains("network") ||
            raw.contains("socket") ||
            raw.contains("reset") ||
            raw.contains("closed") ||
            raw.contains("unavailable") ||
            raw.contains("timeout") ||
            raw.contains("503")
    }
}
