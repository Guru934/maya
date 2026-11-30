package com.example.data.remote

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

data class DiagnosticRequestLog(
    val id: String = UUID.randomUUID().toString().take(8),
    val timestampMillis: Long = System.currentTimeMillis(),
    val path: String, // "Local", "Text", "Smart", "Live", "Diagnostic Test"
    val modelId: String,
    val modelLabel: String,
    val latencyMs: Long,
    val success: Boolean,
    val errorCode: String? = null,
    val errorMessage: String? = null,
    val promptPreview: String = ""
)

data class ModelHealthTestResult(
    val modelId: String,
    val label: String,
    val passed: Boolean,
    val latencyMs: Long,
    val errorCode: String? = null,
    val errorMessage: String? = null
)

data class ModelUsageSnapshot(
    val modelId: String,
    val label: String,
    val usedToday: Int,
    val dailyQuota: Int,
    val remainingRatio: Double,
    val lowQuotaAutoSkip: Boolean
)

/**
 * Tracks Maya's last 20 model/local requests and per-model daily usage counts
 * with automatic daily reset and <10% quota guard routing.
 */
class MayaDiagnosticsStore(
    private val dateProvider: () -> String = { currentLocalDateKey() },
    private val onPersistDailyUsage: (String) -> Unit = {}
) {
    private val lock = Any()
    private var activeDateKey: String = dateProvider()

    private val _logs = MutableStateFlow<List<DiagnosticRequestLog>>(emptyList())
    val logs: StateFlow<List<DiagnosticRequestLog>> = _logs.asStateFlow()

    private val _dailyCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val dailyCounts: StateFlow<Map<String, Int>> = _dailyCounts.asStateFlow()

    private val _usageSnapshots = MutableStateFlow<List<ModelUsageSnapshot>>(buildSnapshots(emptyMap()))
    val usageSnapshots: StateFlow<List<ModelUsageSnapshot>> = _usageSnapshots.asStateFlow()

    /**
     * Hydrates persisted daily counts from DataStore JSON if the stored date matches today.
     */
    fun loadPersistedUsage(jsonString: String) {
        if (jsonString.isBlank()) return
        synchronized(lock) {
            val today = dateProvider()
            activeDateKey = today
            val parsed = runCatching { JSONObject(jsonString) }.getOrNull() ?: return
            val savedDate = parsed.optString("date", "")
            if (savedDate != today) {
                _dailyCounts.value = emptyMap()
                _usageSnapshots.value = buildSnapshots(emptyMap())
                return
            }
            val countsObj = parsed.optJSONObject("counts") ?: return
            val map = mutableMapOf<String, Int>()
            val keys = countsObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val count = countsObj.optInt(key, 0)
                if (count > 0) map[key] = count
            }
            _dailyCounts.value = map
            _usageSnapshots.value = buildSnapshots(map)
        }
    }

    /**
     * Records a completed or failed request into the rolling 20-entry diagnostics ring
     * and increments daily model usage when a cloud model was invoked.
     */
    fun recordRequest(
        path: String,
        modelId: String,
        latencyMs: Long,
        success: Boolean,
        errorCode: String? = null,
        errorMessage: String? = null,
        promptPreview: String = "",
        countTowardsQuota: Boolean = modelId != LOCAL_ROUTER_ID
    ) {
        val serialized: String?
        synchronized(lock) {
            ensureDateCurrentLocked()
            val entry = DiagnosticRequestLog(
                path = path,
                modelId = modelId,
                modelLabel = MayaModelConfig.labelFor(modelId),
                latencyMs = latencyMs.coerceAtLeast(0L),
                success = success,
                errorCode = errorCode?.takeIf { it.isNotBlank() },
                errorMessage = errorMessage?.takeIf { it.isNotBlank() },
                promptPreview = promptPreview.trim().take(60)
            )
            _logs.value = (listOf(entry) + _logs.value).take(MAX_LOGS)

            if (countTowardsQuota) {
                val updated = _dailyCounts.value.toMutableMap()
                updated[modelId] = (updated[modelId] ?: 0) + 1
                _dailyCounts.value = updated
                _usageSnapshots.value = buildSnapshots(updated)
                serialized = serializeUsageLocked(updated)
            } else {
                serialized = null
            }
        }
        if (serialized != null) {
            onPersistDailyUsage(serialized)
        }
    }

    fun clearLogs() {
        synchronized(lock) {
            _logs.value = emptyList()
        }
    }

    fun countUsedToday(modelId: String): Int = synchronized(lock) {
        ensureDateCurrentLocked()
        _dailyCounts.value[modelId] ?: 0
    }

    fun remainingQuotaRatio(modelId: String): Double {
        val quota = MayaModelConfig.dailyQuotaFor(modelId).coerceAtLeast(1)
        val used = countUsedToday(modelId)
        return ((quota - used).coerceAtLeast(0)).toDouble() / quota.toDouble()
    }

    fun isLowQuota(modelId: String): Boolean =
        remainingQuotaRatio(modelId) < MayaModelConfig.LOW_QUOTA_THRESHOLD_RATIO

    fun smartModeUsedToday(): Int = countUsedToday(MayaModelConfig.TEXT_SMART_MODEL)

    fun isSmartModeWarning(): Boolean =
        smartModeUsedToday() >= MayaModelConfig.SMART_MODE_WARN_AT

    fun isSmartModeLimitReached(): Boolean =
        smartModeUsedToday() >= MayaModelConfig.SMART_MODE_DAILY_LIMIT

    /**
     * Returns the ordered list of text models to attempt (at most 1 primary + 2 silent fallbacks = 3).
     *
     * Usage Guard rule:
     * - When the main model has less than 10% daily quota remaining, automatically prefer
     *   the next healthy model in the fallback chain first (putting low-quota models at the end).
     * - When `smartMode` is requested and Smart mode daily limit (20) is not reached,
     *   puts `TEXT_SMART_MODEL` first followed by up to 2 healthy fast fallbacks.
     */
    fun selectOrderedTextModels(smartMode: Boolean): ModelChainSelection {
        synchronized(lock) {
            ensureDateCurrentLocked()
            val baseChain = MayaModelConfig.DEFAULT_TEXT_CHAIN
            val healthyFast = baseChain.filter { !isLowQuotaLocked(it) }
            val depletedFast = baseChain.filter { isLowQuotaLocked(it) }
            val orderedFast = (healthyFast + depletedFast)
                .distinct()
                .take(MayaModelConfig.MAX_SILENT_FALLBACK_RETRIES + 1)

            val mainLowQuotaSwitched = isLowQuotaLocked(MayaModelConfig.TEXT_PRIMARY_MODEL) &&
                orderedFast.firstOrNull() != MayaModelConfig.TEXT_PRIMARY_MODEL

            if (!smartMode) {
                return ModelChainSelection(
                    models = orderedFast,
                    switchedDueToLowQuota = mainLowQuotaSwitched,
                    smartModeBlockedByLimit = false
                )
            }

            val smartUsed = _dailyCounts.value[MayaModelConfig.TEXT_SMART_MODEL] ?: 0
            if (smartUsed >= MayaModelConfig.SMART_MODE_DAILY_LIMIT) {
                return ModelChainSelection(
                    models = orderedFast,
                    switchedDueToLowQuota = mainLowQuotaSwitched,
                    smartModeBlockedByLimit = true
                )
            }

            val smartChain = (listOf(MayaModelConfig.TEXT_SMART_MODEL) + orderedFast)
                .distinct()
                .take(MayaModelConfig.MAX_SILENT_FALLBACK_RETRIES + 1)

            return ModelChainSelection(
                models = smartChain,
                switchedDueToLowQuota = false,
                smartModeBlockedByLimit = false
            )
        }
    }

    private fun isLowQuotaLocked(modelId: String): Boolean {
        val quota = MayaModelConfig.dailyQuotaFor(modelId).coerceAtLeast(1)
        val used = _dailyCounts.value[modelId] ?: 0
        val ratio = ((quota - used).coerceAtLeast(0)).toDouble() / quota.toDouble()
        return ratio < MayaModelConfig.LOW_QUOTA_THRESHOLD_RATIO
    }

    private fun ensureDateCurrentLocked() {
        val today = dateProvider()
        if (today != activeDateKey) {
            activeDateKey = today
            _dailyCounts.value = emptyMap()
            _usageSnapshots.value = buildSnapshots(emptyMap())
        }
    }

    private fun serializeUsageLocked(counts: Map<String, Int>): String {
        val root = JSONObject()
        root.put("date", activeDateKey)
        val countsObj = JSONObject()
        counts.forEach { (k, v) -> countsObj.put(k, v) }
        root.put("counts", countsObj)
        return root.toString()
    }

    private fun buildSnapshots(counts: Map<String, Int>): List<ModelUsageSnapshot> {
        val orderedIds = listOf(
            MayaModelConfig.TEXT_PRIMARY_MODEL,
            MayaModelConfig.TEXT_FALLBACK_1_MODEL,
            MayaModelConfig.TEXT_FALLBACK_2_MODEL,
            MayaModelConfig.TEXT_SMART_MODEL,
            MayaModelConfig.LIVE_PRIMARY_MODEL,
            MayaModelConfig.LIVE_FALLBACK_MODEL
        ).distinct()

        return orderedIds.map { id ->
            val quota = MayaModelConfig.dailyQuotaFor(id).coerceAtLeast(1)
            val used = counts[id] ?: 0
            val ratio = ((quota - used).coerceAtLeast(0)).toDouble() / quota.toDouble()
            ModelUsageSnapshot(
                modelId = id,
                label = MayaModelConfig.labelFor(id),
                usedToday = used,
                dailyQuota = quota,
                remainingRatio = ratio,
                lowQuotaAutoSkip = ratio < MayaModelConfig.LOW_QUOTA_THRESHOLD_RATIO
            )
        }
    }

    companion object {
        const val MAX_LOGS = 20
        const val LOCAL_ROUTER_ID = "local_router"

        fun currentLocalDateKey(): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
}

data class ModelChainSelection(
    val models: List<String>,
    val switchedDueToLowQuota: Boolean,
    val smartModeBlockedByLimit: Boolean
)
