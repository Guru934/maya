package com.example.core.media

import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

sealed interface YouTubeApiResult {
    data class Success(val videos: List<YouTubeVideoItem>) : YouTubeApiResult
    data object MissingApiKey : YouTubeApiResult
    data class QuotaExceeded(val detail: String) : YouTubeApiResult
    data class InvalidApiKey(val detail: String) : YouTubeApiResult
    data class NetworkError(val detail: String) : YouTubeApiResult
    data object NoResults : YouTubeApiResult
}

/**
 * YouTube Data API v3 client that reads YOUTUBE_API_KEY from BuildConfig (Secrets panel),
 * searches videos, filters out live streams and Shorts unless requested, and ranks
 * official channels / best matches first.
 */
class YouTubeDataApiClient(
    private val apiKeyProvider: () -> String = { BuildConfig.YOUTUBE_API_KEY },
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build(),
    private val baseUrl: String = YOUTUBE_SEARCH_ENDPOINT
) {
    fun hasConfiguredKey(): Boolean {
        val key = apiKeyProvider().trim()
        return key.isNotBlank() &&
            !key.equals(PLACEHOLDER_KEY, ignoreCase = true) &&
            !key.startsWith("YOUR_", ignoreCase = true)
    }

    suspend fun searchBestVideos(query: String, maxResults: Int = 10): YouTubeApiResult {
        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) return YouTubeApiResult.NoResults

        val apiKey = apiKeyProvider().trim()
        if (!hasConfiguredKey()) {
            return YouTubeApiResult.MissingApiKey
        }

        return withContext(Dispatchers.IO) {
            try {
                val url = baseUrl.toHttpUrl().newBuilder()
                    .addQueryParameter("part", "snippet")
                    .addQueryParameter("type", "video")
                    .addQueryParameter("maxResults", maxResults.coerceIn(3, 15).toString())
                    .addQueryParameter("q", cleanQuery)
                    .addQueryParameter("key", apiKey)
                    .build()

                val request = Request.Builder()
                    .url(url)
                    .get()
                    .header("Accept", "application/json")
                    .build()

                httpClient.newCall(request).execute().use { response ->
                    val bodyText = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        return@withContext classifyHttpError(response.code, bodyText)
                    }
                    parseAndRankResponse(bodyText, cleanQuery)
                }
            } catch (e: Exception) {
                YouTubeApiResult.NetworkError(e.message ?: "Couldn't reach YouTube servers.")
            }
        }
    }

    internal fun classifyHttpError(code: Int, bodyText: String): YouTubeApiResult {
        val lower = bodyText.lowercase()
        val reason = runCatching {
            val errObj = JSONObject(bodyText).optJSONObject("error")
            val firstReason = errObj?.optJSONArray("errors")?.optJSONObject(0)?.optString("reason").orEmpty()
            val message = errObj?.optString("message").orEmpty()
            listOf(firstReason, message).filter { it.isNotBlank() }.joinToString(": ")
        }.getOrDefault("")

        return when {
            lower.contains("quotaexceeded") ||
                lower.contains("dailylimitexceeded") ||
                lower.contains("ratelimitexceeded") ||
                code == 429 -> YouTubeApiResult.QuotaExceeded(
                reason.ifBlank { "YouTube API daily quota reached." }
            )
            lower.contains("keyinvalid") ||
                lower.contains("api key not valid") ||
                lower.contains("accessnotconfigured") ||
                (code == 400 && lower.contains("key")) -> YouTubeApiResult.InvalidApiKey(
                reason.ifBlank { "YOUTUBE_API_KEY is invalid or YouTube Data API v3 is not enabled." }
            )
            else -> YouTubeApiResult.NetworkError(
                reason.ifBlank { "YouTube API returned HTTP $code." }
            )
        }
    }

    internal fun parseAndRankResponse(jsonBody: String, query: String): YouTubeApiResult {
        val root = runCatching { JSONObject(jsonBody) }.getOrNull()
            ?: return YouTubeApiResult.NetworkError("Invalid response from YouTube.")
        val items = root.optJSONArray("items") ?: return YouTubeApiResult.NoResults

        val lowerQuery = query.lowercase()
        val wantsLive = LIVE_REQUEST_REGEX.containsMatchIn(lowerQuery)
        val wantsShorts = SHORTS_REQUEST_REGEX.containsMatchIn(lowerQuery)
        val queryTokens = lowerQuery.split(Regex("\\s+")).filter { it.length >= 2 }

        data class ScoredCandidate(
            val item: YouTubeVideoItem,
            val score: Int,
            val originalIndex: Int
        )

        val candidates = mutableListOf<ScoredCandidate>()
        val fallbackCandidates = mutableListOf<ScoredCandidate>()

        for (i in 0 until items.length()) {
            val obj = items.optJSONObject(i) ?: continue
            val videoId = obj.optJSONObject("id")?.optString("videoId").orEmpty().trim()
            if (videoId.isBlank()) continue
            val snippet = obj.optJSONObject("snippet") ?: continue
            val title = decodeHtmlEntities(snippet.optString("title").trim())
            val channelTitle = decodeHtmlEntities(snippet.optString("channelTitle").trim())
            val description = snippet.optString("description").orEmpty()
            val liveContent = snippet.optString("liveBroadcastContent").orEmpty().lowercase()

            val thumbs = snippet.optJSONObject("thumbnails")
            val thumbUrl = thumbs?.optJSONObject("high")?.optString("url")
                ?.takeIf { it.isNotBlank() }
                ?: thumbs?.optJSONObject("medium")?.optString("url")?.takeIf { it.isNotBlank() }
                ?: thumbs?.optJSONObject("default")?.optString("url")?.takeIf { it.isNotBlank() }
                ?: "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

            val isLive = liveContent == "live" || liveContent == "upcoming"
            val isShort = SHORT_MARKER_REGEX.containsMatchIn("$title $description")

            val isOfficial = isOfficialChannel(channelTitle, lowerQuery)
            val videoItem = YouTubeVideoItem(
                videoId = videoId,
                title = title.ifBlank { query },
                channelTitle = channelTitle.ifBlank { "YouTube" },
                thumbnailUrl = thumbUrl,
                isOfficialChannel = isOfficial
            )

            val score = scoreCandidate(
                title = title,
                channelTitle = channelTitle,
                isOfficial = isOfficial,
                queryTokens = queryTokens,
                originalIndex = i
            )
            val scored = ScoredCandidate(videoItem, score, i)
            fallbackCandidates += scored

            if ((isLive && !wantsLive) || (isShort && !wantsShorts)) {
                continue
            }
            candidates += scored
        }

        val ranked = (if (candidates.isNotEmpty()) candidates else fallbackCandidates)
            .sortedWith(compareByDescending<ScoredCandidate> { it.score }.thenBy { it.originalIndex })
            .map { it.item }
            .take(8)

        return if (ranked.isEmpty()) YouTubeApiResult.NoResults else YouTubeApiResult.Success(ranked)
    }

    private fun isOfficialChannel(channelTitle: String, lowerQuery: String): Boolean {
        val ch = channelTitle.lowercase()
        if (OFFICIAL_CHANNEL_HINTS.any { ch.contains(it) }) return true
        if (ch.endsWith(" - topic")) return true
        // If user asked for a specific artist/creator name and channel matches closely
        val compactCh = ch.replace(Regex("[^a-z0-9]"), "")
        val compactQ = lowerQuery.replace(Regex("[^a-z0-9]"), "")
        return compactCh.length >= 4 && compactQ.contains(compactCh)
    }

    private fun scoreCandidate(
        title: String,
        channelTitle: String,
        isOfficial: Boolean,
        queryTokens: List<String>,
        originalIndex: Int
    ): Int {
        var score = (10 - originalIndex).coerceAtLeast(0) * 3 // Keep YouTube's relevance prior
        val lowerTitle = title.lowercase()
        val lowerChannel = channelTitle.lowercase()

        if (isOfficial) score += 28
        if (lowerTitle.contains("official video") || lowerTitle.contains("official audio") || lowerTitle.contains("full video")) {
            score += 14
        }
        val matchedTokens = queryTokens.count { tok ->
            lowerTitle.contains(tok) || lowerChannel.contains(tok)
        }
        score += matchedTokens * 8
        if (lowerTitle.contains("cover") && queryTokens.none { it == "cover" }) score -= 10
        if (lowerTitle.contains("reaction") && queryTokens.none { it == "reaction" }) score -= 14
        if (lowerTitle.contains("status") && queryTokens.none { it == "status" }) score -= 12
        return score
    }

    private fun decodeHtmlEntities(raw: String): String {
        return raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    companion object {
        const val YOUTUBE_SEARCH_ENDPOINT = "https://www.googleapis.com/youtube/v3/search"
        const val PLACEHOLDER_KEY = "YOUTUBE_API_KEY_DEFAULT_VALUE"

        private val LIVE_REQUEST_REGEX = Regex("""\b(live|livestream|live\s+stream|24/7|radio)\b""")
        private val SHORTS_REQUEST_REGEX = Regex("""\b(shorts?|reel|reels)\b""")
        private val SHORT_MARKER_REGEX = Regex("""#shorts\b|\byoutube\s+shorts\b|\bshorts\b""", RegexOption.IGNORE_CASE)

        private val OFFICIAL_CHANNEL_HINTS = listOf(
            "vevo", "official", "t-series", "sony music", "zee music", "saregama",
            "yrf", "tips official", "universal music", "warner music", "lofigirl",
            "lofi girl", "coke studio", "eros now", "shemaroo", "speed records"
        )
    }
}
