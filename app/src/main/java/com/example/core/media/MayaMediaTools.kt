package com.example.core.media

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import com.example.core.intent.ActionExecutionResult
import com.example.core.intent.AssistantAction
import com.example.core.intent.ToolCardAttachment
import kotlinx.coroutines.delay

/**
 * Complete Real Media Playback Engine for Maya:
 * 1. YouTube Music direct play via MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH
 *    with EXTRA_MEDIA_FOCUS, honest missing-app handling, and honest search-results fallback.
 * 2. YouTube Video direct playback via YouTube Data API v3 (BuildConfig.YOUTUBE_API_KEY)
 *    + vnd.youtube:VIDEO_ID (fallback: watch URL), rich video cards, and honest API-key/quota fallback.
 * 3. Universal playback controls (play, pause, next, previous, stop, seek ±10s) and "What's playing?".
 */
class MayaMediaTools(
    private val context: Context,
    val sessionBridge: MayaMediaSessionBridge = MayaMediaSessionBridge(context),
    private val youtubeApiClient: YouTubeDataApiClient = YouTubeDataApiClient(),
    private val packageInstalledChecker: (String) -> Boolean = { pkg ->
        defaultIsPackageInstalled(context, pkg)
    },
    private val intentLauncher: (Intent) -> Boolean = { intent ->
        defaultLaunchIntent(context, intent)
    },
    private val intentResolver: (Intent) -> Boolean = { intent ->
        runCatching {
            context.packageManager.resolveActivity(intent, 0) != null
        }.getOrDefault(false)
    },
    private val playbackStartVerifier: suspend () -> Boolean = {
        // Give YT Music a brief moment to acquire audio focus / report active playback
        delay(650L)
        sessionBridge.refreshNowPlaying().isPlaying || sessionBridge.isMusicActiveNow()
    }
) {

    // =========================================================================
    // 1. play_music(query, app = ytmusic | youtube | auto)
    // =========================================================================
    suspend fun playMusic(
        query: String,
        app: String = "auto",
        focusHint: String = "auto",
        verifyPlaybackStarted: Boolean = true
    ): ActionExecutionResult {
        val preference = MediaAppPreference.fromString(app)
        val cleanQuery = query.trim()

        // Explicit YouTube app preference -> route to playYouTube
        if (preference == MediaAppPreference.YOUTUBE && cleanQuery.isNotBlank()) {
            return playYouTube(cleanQuery)
        }

        val ytMusicInstalled = packageInstalledChecker(MediaPackages.YOUTUBE_MUSIC)
        val youtubeInstalled = packageInstalledChecker(MediaPackages.YOUTUBE)

        // Open YT Music directly when query is empty ("YT Music kholo" / "open YT Music")
        if (cleanQuery.isBlank()) {
            if (!ytMusicInstalled) {
                return buildMissingYtMusicResult(query = "", youtubeInstalled = youtubeInstalled)
            }
            val launch = context.packageManager.getLaunchIntentForPackage(MediaPackages.YOUTUBE_MUSIC)
                ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://music.youtube.com/")).setPackage(MediaPackages.YOUTUBE_MUSIC)
            val opened = intentLauncher(launch)
            return if (opened) {
                ActionExecutionResult(
                    success = true,
                    message = "Opened YouTube Music.",
                    resolvedDetail = MediaOutcomeKind.OPENED_APP_OR_SEARCH.name,
                    toolCard = ToolCardAttachment(
                        iconKey = "music",
                        title = "YouTube Music",
                        status = "App opened",
                        actionButtonLabel = "Play / Pause",
                        followUpAction = AssistantAction.MediaControl("play_pause")
                    )
                )
            } else {
                ActionExecutionResult(
                    success = false,
                    message = "Couldn't launch YouTube Music right now.",
                    resolvedDetail = MediaOutcomeKind.FAILED.name
                )
            }
        }

        // If user asked for YT Music (or AUTO and YT Music is missing), handle missing YT Music honestly
        if (!ytMusicInstalled) {
            return buildMissingYtMusicResult(query = cleanQuery, youtubeInstalled = youtubeInstalled)
        }

        val focus = MediaFocusType.fromHintOrQuery(focusHint, cleanQuery)
        val isLikedSongs = cleanQuery.equals("liked songs", ignoreCase = true) ||
            cleanQuery.equals("my liked songs", ignoreCase = true) ||
            cleanQuery.equals("liked music", ignoreCase = true)
        val effectiveQuery = if (isLikedSongs) "Liked music" else cleanQuery

        // Primary direct-play intent: MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH
        val playIntent = buildYtMusicPlayFromSearchIntent(effectiveQuery, focus)
        val canResolveDirectPlay = intentResolver(playIntent)

        if (canResolveDirectPlay && intentLauncher(playIntent)) {
            val playbackVerified = if (verifyPlaybackStarted) {
                runCatching { playbackStartVerifier() }.getOrDefault(false)
            } else {
                true
            }

            if (playbackVerified) {
                sessionBridge.reportMayaStartedPlayback(
                    title = if (isLikedSongs) "Liked Songs" else cleanQuery,
                    artist = if (focus == MediaFocusType.ARTIST) cleanQuery else "",
                    appName = "YouTube Music",
                    packageName = MediaPackages.YOUTUBE_MUSIC,
                    isPlaying = true
                )
                val spoken = when {
                    isLikedSongs -> "Playing your Liked Songs on YouTube Music."
                    focus == MediaFocusType.ARTIST -> "Playing songs by $cleanQuery on YouTube Music."
                    focus == MediaFocusType.PLAYLIST -> "Playing $cleanQuery on YouTube Music."
                    else -> "Playing \"$cleanQuery\" on YouTube Music."
                }
                return ActionExecutionResult(
                    success = true,
                    message = spoken,
                    resolvedDetail = MediaOutcomeKind.PLAYED_DIRECTLY.name,
                    toolCard = ToolCardAttachment(
                        iconKey = "music",
                        title = if (isLikedSongs) "Liked Songs" else cleanQuery,
                        status = "Playing on YouTube Music (${focus.label})",
                        actionButtonLabel = "Pause",
                        followUpAction = AssistantAction.MediaControl("pause"),
                        secondaryButtonLabel = "Next",
                        secondaryAction = AssistantAction.MediaControl("next")
                    )
                )
            }

            // Honest fallback: app opened from MEDIA_PLAY_FROM_SEARCH, but playback didn't start ->
            // open YT Music search results (or Liked Music playlist) and tell the user honestly.
            val fallbackOpened = openYtMusicSearchFallback(effectiveQuery, isLikedSongs)
            if (fallbackOpened) {
                return ActionExecutionResult(
                    success = true,
                    message = if (isLikedSongs) {
                        "I opened your Liked Songs in YouTube Music — tap Play to start."
                    } else {
                        "I opened the search, tap the first song."
                    },
                    resolvedDetail = MediaOutcomeKind.OPENED_APP_OR_SEARCH.name,
                    toolCard = ToolCardAttachment(
                        iconKey = "music",
                        title = if (isLikedSongs) "Liked Songs" else cleanQuery,
                        status = "Opened YouTube Music search · Tap first song",
                        actionButtonLabel = "Play on YouTube",
                        followUpAction = AssistantAction.PlayYouTube(cleanQuery)
                    )
                )
            }
        }

        // Direct play intent wasn't handled by YT Music -> open YT Music search results honestly
        if (openYtMusicSearchFallback(effectiveQuery, isLikedSongs)) {
            return ActionExecutionResult(
                success = true,
                message = "I opened the search, tap the first song.",
                resolvedDetail = MediaOutcomeKind.OPENED_APP_OR_SEARCH.name,
                toolCard = ToolCardAttachment(
                    iconKey = "music",
                    title = cleanQuery,
                    status = "Opened YouTube Music search · Tap first song",
                    actionButtonLabel = "Play on YouTube",
                    followUpAction = AssistantAction.PlayYouTube(cleanQuery)
                )
            )
        }

        return ActionExecutionResult(
            success = false,
            message = "Couldn't open YouTube Music for \"$cleanQuery\".",
            resolvedDetail = MediaOutcomeKind.FAILED.name,
            toolCard = ToolCardAttachment(
                iconKey = "music",
                title = "YouTube Music",
                status = "Unable to start playback",
                actionButtonLabel = "Try YouTube",
                followUpAction = AssistantAction.PlayYouTube(cleanQuery)
            )
        )
    }

    internal fun buildYtMusicPlayFromSearchIntent(
        query: String,
        focus: MediaFocusType
    ): Intent {
        return Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            setPackage(MediaPackages.YOUTUBE_MUSIC)
            putExtra(MediaStore.EXTRA_MEDIA_FOCUS, focus.mimeType)
            putExtra(SearchManager.QUERY, query)
            when (focus) {
                MediaFocusType.ARTIST -> putExtra(MediaStore.EXTRA_MEDIA_ARTIST, query)
                MediaFocusType.ALBUM -> putExtra(MediaStore.EXTRA_MEDIA_ALBUM, query)
                MediaFocusType.PLAYLIST -> putExtra(MediaStore.EXTRA_MEDIA_TITLE, query)
                MediaFocusType.SONG, MediaFocusType.UNSTRUCTURED -> putExtra(MediaStore.EXTRA_MEDIA_TITLE, query)
            }
        }
    }

    private fun openYtMusicSearchFallback(query: String, isLikedSongs: Boolean): Boolean {
        val url = if (isLikedSongs) {
            "https://music.youtube.com/playlist?list=LM"
        } else {
            "https://music.youtube.com/search?q=${Uri.encode(query)}"
        }
        val appSearch = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage(MediaPackages.YOUTUBE_MUSIC)
        }
        if (intentLauncher(appSearch)) return true
        return intentLauncher(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }

    private fun buildMissingYtMusicResult(
        query: String,
        youtubeInstalled: Boolean
    ): ActionExecutionResult {
        val msg = if (query.isBlank()) {
            "YouTube Music isn't installed on this phone. You can install it from Play Store or use YouTube instead."
        } else {
            "YouTube Music isn't installed on this phone. You can install it from Play Store, or tap below to play \"$query\" on YouTube instead."
        }
        return ActionExecutionResult(
            success = false,
            message = msg,
            resolvedDetail = MediaOutcomeKind.MISSING_APP.name,
            toolCard = ToolCardAttachment(
                iconKey = "music",
                title = "YouTube Music Not Installed",
                status = if (youtubeInstalled) "Install YT Music or play on YouTube" else "Install YT Music from Play Store",
                actionButtonLabel = "Install YT Music",
                followUpAction = AssistantAction.OpenPlayStoreApp(
                    packageName = MediaPackages.YOUTUBE_MUSIC,
                    appLabel = "YouTube Music"
                ),
                secondaryButtonLabel = if (query.isNotBlank()) "Use YouTube" else null,
                secondaryAction = if (query.isNotBlank()) AssistantAction.PlayYouTube(query) else null
            )
        )
    }

    // =========================================================================
    // 2. play_youtube(query) — YouTube Data API v3 + direct vnd.youtube intent
    // =========================================================================
    suspend fun playYouTube(
        query: String,
        openSubscriptions: Boolean = false,
        searchOnly: Boolean = false
    ): ActionExecutionResult {
        if (openSubscriptions) {
            return openYouTubeSubscriptions()
        }

        val cleanQuery = query.trim()
        if (cleanQuery.isBlank()) {
            return openYouTubeAppHome()
        }

        if (searchOnly) {
            val opened = openYouTubeSearchResults(cleanQuery)
            return if (opened) {
                ActionExecutionResult(
                    success = true,
                    message = "Opened YouTube search results for \"$cleanQuery\".",
                    resolvedDetail = MediaOutcomeKind.OPENED_APP_OR_SEARCH.name,
                    toolCard = ToolCardAttachment(
                        iconKey = "youtube",
                        title = "YouTube Search",
                        status = cleanQuery,
                        actionButtonLabel = "Play Top Video",
                        followUpAction = AssistantAction.PlayYouTube(cleanQuery)
                    )
                )
            } else {
                ActionExecutionResult(
                    success = false,
                    message = "Couldn't open YouTube search right now.",
                    resolvedDetail = MediaOutcomeKind.FAILED.name
                )
            }
        }

        return when (val apiResult = youtubeApiClient.searchBestVideos(cleanQuery)) {
            is YouTubeApiResult.Success -> {
                val topVideo = apiResult.videos.first()
                val launchedDirect = launchYouTubeVideo(topVideo.videoId)
                val ytCard = YouTubeSearchCardAttachment(
                    query = cleanQuery,
                    results = apiResult.videos,
                    currentIndex = 0
                )
                if (launchedDirect) {
                    sessionBridge.reportMayaStartedPlayback(
                        title = topVideo.title,
                        artist = topVideo.channelTitle,
                        appName = "YouTube",
                        packageName = MediaPackages.YOUTUBE,
                        isPlaying = true
                    )
                    ActionExecutionResult(
                        success = true,
                        message = "Playing \"${topVideo.title}\" by ${topVideo.channelTitle} on YouTube.",
                        resolvedDetail = MediaOutcomeKind.PLAYED_DIRECTLY.name,
                        youtubeCard = ytCard
                    )
                } else {
                    ActionExecutionResult(
                        success = false,
                        message = "Found \"${topVideo.title}\", but couldn't launch YouTube or a browser.",
                        resolvedDetail = MediaOutcomeKind.FAILED.name,
                        youtubeCard = ytCard
                    )
                }
            }

            is YouTubeApiResult.MissingApiKey -> {
                val openedSearch = openYouTubeSearchResults(cleanQuery)
                ActionExecutionResult(
                    success = openedSearch,
                    message = if (openedSearch) {
                        "I opened YouTube search for \"$cleanQuery\" because YOUTUBE_API_KEY is not configured yet. Add YOUTUBE_API_KEY in AI Studio Secrets so I can start the best video directly."
                    } else {
                        "YOUTUBE_API_KEY is missing in Secrets and YouTube couldn't be opened."
                    },
                    resolvedDetail = if (openedSearch) MediaOutcomeKind.OPENED_APP_OR_SEARCH.name else MediaOutcomeKind.FAILED.name,
                    toolCard = ToolCardAttachment(
                        iconKey = "youtube",
                        title = "YouTube Search Opened",
                        status = "Add YOUTUBE_API_KEY in Secrets for direct play",
                        actionButtonLabel = "Open Search Again",
                        followUpAction = AssistantAction.PlayYouTube(cleanQuery, searchOnly = true)
                    )
                )
            }

            is YouTubeApiResult.QuotaExceeded -> {
                val openedSearch = openYouTubeSearchResults(cleanQuery)
                ActionExecutionResult(
                    success = openedSearch,
                    message = if (openedSearch) {
                        "Today's YouTube API quota is over, so I opened YouTube search for \"$cleanQuery\" instead. You can check or replace YOUTUBE_API_KEY in AI Studio Secrets."
                    } else {
                        "YouTube API daily quota is over and YouTube couldn't be opened."
                    },
                    resolvedDetail = if (openedSearch) MediaOutcomeKind.OPENED_APP_OR_SEARCH.name else MediaOutcomeKind.FAILED.name,
                    toolCard = ToolCardAttachment(
                        iconKey = "youtube",
                        title = "YouTube Quota Reached",
                        status = "Opened search fallback for \"$cleanQuery\"",
                        actionButtonLabel = "Open Search",
                        followUpAction = AssistantAction.PlayYouTube(cleanQuery, searchOnly = true)
                    )
                )
            }

            is YouTubeApiResult.InvalidApiKey -> {
                val openedSearch = openYouTubeSearchResults(cleanQuery)
                ActionExecutionResult(
                    success = openedSearch,
                    message = "Your YOUTUBE_API_KEY wasn't accepted by YouTube (${apiResult.detail}), so I opened YouTube search for \"$cleanQuery\" instead. Please check YOUTUBE_API_KEY in AI Studio Secrets.",
                    resolvedDetail = if (openedSearch) MediaOutcomeKind.OPENED_APP_OR_SEARCH.name else MediaOutcomeKind.FAILED.name,
                    toolCard = ToolCardAttachment(
                        iconKey = "youtube",
                        title = "YouTube Search Opened",
                        status = "Check YOUTUBE_API_KEY in Secrets",
                        actionButtonLabel = "Open Search",
                        followUpAction = AssistantAction.PlayYouTube(cleanQuery, searchOnly = true)
                    )
                )
            }

            is YouTubeApiResult.NetworkError, YouTubeApiResult.NoResults -> {
                val reason = if (apiResult is YouTubeApiResult.NetworkError) {
                    "Couldn't reach YouTube Data API (${apiResult.detail})"
                } else {
                    "No direct video match came back"
                }
                val openedSearch = openYouTubeSearchResults(cleanQuery)
                ActionExecutionResult(
                    success = openedSearch,
                    message = if (openedSearch) {
                        "$reason, so I opened YouTube search for \"$cleanQuery\"."
                    } else {
                        "$reason and YouTube couldn't be opened."
                    },
                    resolvedDetail = if (openedSearch) MediaOutcomeKind.OPENED_APP_OR_SEARCH.name else MediaOutcomeKind.FAILED.name,
                    toolCard = ToolCardAttachment(
                        iconKey = "youtube",
                        title = "YouTube Search",
                        status = cleanQuery,
                        actionButtonLabel = "Try Again",
                        followUpAction = AssistantAction.PlayYouTube(cleanQuery)
                    )
                )
            }
        }
    }

    fun openYouTubeVideo(
        videoId: String,
        title: String,
        channel: String,
        preferWatchUrlInApp: Boolean = false
    ): ActionExecutionResult {
        val launched = launchYouTubeVideo(videoId, preferWatchUrlInApp = preferWatchUrlInApp)
        if (launched) {
            sessionBridge.reportMayaStartedPlayback(
                title = title,
                artist = channel,
                appName = "YouTube",
                packageName = MediaPackages.YOUTUBE,
                isPlaying = true
            )
        }
        return if (launched) {
            ActionExecutionResult(
                success = true,
                message = "Playing \"$title\" on YouTube.",
                resolvedDetail = MediaOutcomeKind.PLAYED_DIRECTLY.name
            )
        } else {
            ActionExecutionResult(
                success = false,
                message = "Couldn't open YouTube for \"$title\".",
                resolvedDetail = MediaOutcomeKind.FAILED.name
            )
        }
    }

    internal fun launchYouTubeVideo(videoId: String, preferWatchUrlInApp: Boolean = false): Boolean {
        val cleanId = videoId.trim()
        if (cleanId.isBlank()) return false
        val watchUri = Uri.parse("https://www.youtube.com/watch?v=${Uri.encode(cleanId)}")
        val ytInstalled = packageInstalledChecker(MediaPackages.YOUTUBE)

        if (!preferWatchUrlInApp && ytInstalled) {
            val vndIntent = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$cleanId")).apply {
                setPackage(MediaPackages.YOUTUBE)
            }
            if (intentLauncher(vndIntent)) return true
        }
        if (ytInstalled) {
            val appWatchIntent = Intent(Intent.ACTION_VIEW, watchUri).apply {
                setPackage(MediaPackages.YOUTUBE)
            }
            if (intentLauncher(appWatchIntent)) return true
        }
        // Fallback: vnd.youtube without package or standard browser watch URL
        if (!preferWatchUrlInApp) {
            val vndGeneric = Intent(Intent.ACTION_VIEW, Uri.parse("vnd.youtube:$cleanId"))
            if (intentResolver(vndGeneric) && intentLauncher(vndGeneric)) return true
        }
        return intentLauncher(Intent(Intent.ACTION_VIEW, watchUri))
    }

    private fun openYouTubeSubscriptions(): ActionExecutionResult {
        val subUri = Uri.parse("https://www.youtube.com/feed/subscriptions")
        val ytInstalled = packageInstalledChecker(MediaPackages.YOUTUBE)
        val launched = (ytInstalled && intentLauncher(Intent(Intent.ACTION_VIEW, subUri).setPackage(MediaPackages.YOUTUBE))) ||
            intentLauncher(Intent(Intent.ACTION_VIEW, subUri))
        return if (launched) {
            ActionExecutionResult(
                success = true,
                message = "Opened your YouTube subscriptions.",
                resolvedDetail = MediaOutcomeKind.OPENED_APP_OR_SEARCH.name,
                toolCard = ToolCardAttachment(
                    iconKey = "youtube",
                    title = "YouTube Subscriptions",
                    status = if (ytInstalled) "Opened in YouTube" else "Opened in browser",
                    actionButtonLabel = "Open Again",
                    followUpAction = AssistantAction.PlayYouTube("", openSubscriptions = true)
                )
            )
        } else {
            ActionExecutionResult(
                success = false,
                message = "YouTube isn't installed and no browser was found to open subscriptions.",
                resolvedDetail = MediaOutcomeKind.MISSING_APP.name,
                toolCard = ToolCardAttachment(
                    iconKey = "youtube",
                    title = "YouTube Not Installed",
                    status = "Install YouTube from Play Store",
                    actionButtonLabel = "Install YouTube",
                    followUpAction = AssistantAction.OpenPlayStoreApp(MediaPackages.YOUTUBE, "YouTube")
                )
            )
        }
    }

    private fun openYouTubeAppHome(): ActionExecutionResult {
        val ytInstalled = packageInstalledChecker(MediaPackages.YOUTUBE)
        if (!ytInstalled) {
            return ActionExecutionResult(
                success = false,
                message = "YouTube isn't installed on this phone. Tap below to install it from Play Store.",
                resolvedDetail = MediaOutcomeKind.MISSING_APP.name,
                toolCard = ToolCardAttachment(
                    iconKey = "youtube",
                    title = "YouTube Not Installed",
                    status = "Install from Play Store",
                    actionButtonLabel = "Install YouTube",
                    followUpAction = AssistantAction.OpenPlayStoreApp(MediaPackages.YOUTUBE, "YouTube")
                )
            )
        }
        val launch = context.packageManager.getLaunchIntentForPackage(MediaPackages.YOUTUBE)
            ?: Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/")).setPackage(MediaPackages.YOUTUBE)
        val ok = intentLauncher(launch)
        return ActionExecutionResult(
            success = ok,
            message = if (ok) "Opened YouTube." else "Couldn't open YouTube right now.",
            resolvedDetail = if (ok) MediaOutcomeKind.OPENED_APP_OR_SEARCH.name else MediaOutcomeKind.FAILED.name
        )
    }

    private fun openYouTubeSearchResults(query: String): Boolean {
        val encoded = Uri.encode(query)
        val ytInstalled = packageInstalledChecker(MediaPackages.YOUTUBE)
        if (ytInstalled) {
            val appSearch = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(MediaPackages.YOUTUBE)
                putExtra("query", query)
            }
            if (intentLauncher(appSearch)) return true
            val appView = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=$encoded")
            ).setPackage(MediaPackages.YOUTUBE)
            if (intentLauncher(appView)) return true
        }
        return intentLauncher(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/results?search_query=$encoded"))
        )
    }

    fun openPlayStoreListing(packageName: String, appLabel: String): ActionExecutionResult {
        val marketIntent = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$packageName")).apply {
            setPackage(MediaPackages.PLAY_STORE)
        }
        val webIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=$packageName")
        )
        val ok = intentLauncher(marketIntent) || intentLauncher(webIntent)
        return ActionExecutionResult(
            success = ok,
            message = if (ok) "Opened Play Store page for $appLabel." else "Couldn't open Play Store for $appLabel.",
            resolvedDetail = if (ok) MediaOutcomeKind.OPENED_APP_OR_SEARCH.name else MediaOutcomeKind.FAILED.name
        )
    }

    // =========================================================================
    // 3. media_control(play | pause | next | previous | stop | seek_forward | seek_backward)
    // =========================================================================
    fun mediaControl(command: String): ActionExecutionResult {
        val normalized = command.lowercase().trim()
        val ok = sessionBridge.dispatchPlaybackCommand(normalized)
        if (!ok) {
            return ActionExecutionResult(
                success = false,
                message = "Couldn't send media control command right now.",
                resolvedDetail = MediaOutcomeKind.FAILED.name
            )
        }
        val (spoken, status, toggleLabel, toggleCmd) = when (normalized) {
            "play", "resume" -> Quad("Resumed playback.", "Playing", "Pause", "pause")
            "pause" -> Quad("Paused playback.", "Paused", "Play", "play")
            "next", "skip" -> Quad("Skipped to the next track.", "Next track", "Pause", "pause")
            "previous", "prev", "back" -> Quad("Went to the previous track.", "Previous track", "Pause", "pause")
            "stop" -> Quad("Stopped playback.", "Stopped", "Play", "play")
            "seek_forward", "forward", "forward_10", "fast_forward" ->
                Quad("Skipped forward 10 seconds.", "Forward 10s", "Back 10s", "seek_backward")
            "seek_backward", "rewind", "back_10", "backward" ->
                Quad("Rewound 10 seconds.", "Rewind 10s", "Forward 10s", "seek_forward")
            else -> Quad("Toggled play/pause.", "Play / Pause", "Next", "next")
        }
        return ActionExecutionResult(
            success = true,
            message = spoken,
            resolvedDetail = MediaOutcomeKind.PLAYED_DIRECTLY.name,
            toolCard = ToolCardAttachment(
                iconKey = "media",
                title = "Media Control",
                status = status,
                actionButtonLabel = toggleLabel,
                followUpAction = AssistantAction.MediaControl(toggleCmd),
                secondaryButtonLabel = if (normalized != "next") "Next" else null,
                secondaryAction = if (normalized != "next") AssistantAction.MediaControl("next") else null
            )
        )
    }

    // =========================================================================
    // 4. whats_playing()
    // =========================================================================
    fun whatsPlaying(alreadyAskedListenerPermission: Boolean): ActionExecutionResult {
        val hasListenerAccess = sessionBridge.isNotificationListenerEnabled()
        val now = sessionBridge.refreshNowPlaying()

        if (hasListenerAccess) {
            if (!now.isActive && now.title.isBlank()) {
                return ActionExecutionResult(
                    success = true,
                    message = "Nothing is playing right now.",
                    resolvedDetail = "IDLE",
                    toolCard = ToolCardAttachment(
                        iconKey = "music",
                        title = "Now Playing",
                        status = "Nothing playing right now",
                        actionButtonLabel = "Resume",
                        followUpAction = AssistantAction.MediaControl("play")
                    )
                )
            }
            val titlePart = now.title.ifBlank { "an audio track" }
            val byArtist = if (now.artist.isNotBlank()) " by ${now.artist}" else ""
            val onApp = if (now.appName.isNotBlank()) " on ${now.appName}" else ""
            val stateWord = if (now.isPlaying) "Now playing" else "Paused"
            val spoken = "$stateWord \"$titlePart\"$byArtist$onApp."
            return ActionExecutionResult(
                success = true,
                message = spoken,
                resolvedDetail = MediaOutcomeKind.PLAYED_DIRECTLY.name,
                toolCard = ToolCardAttachment(
                    iconKey = "music",
                    title = now.title.ifBlank { "Now Playing" },
                    status = now.displaySubtitle.ifBlank { if (now.isPlaying) "Playing" else "Paused" },
                    actionButtonLabel = if (now.isPlaying) "Pause" else "Play",
                    followUpAction = AssistantAction.MediaControl(if (now.isPlaying) "pause" else "play"),
                    secondaryButtonLabel = "Next",
                    secondaryAction = AssistantAction.MediaControl("next")
                )
            )
        }

        // Notification Listener access NOT granted yet:
        val msg = if (!alreadyAskedListenerPermission) {
            "To see the song name playing in other apps, allow Notification Access for Maya once. Tap 'Allow Access' below, or skip — I can't read the track name without it."
        } else {
            if (now.isActive && now.title.isNotBlank()) {
                "I can't read live media sessions without Notification Access, though the last track I started was \"${now.title}\"."
            } else {
                "I can't see the song name because Notification Access isn't enabled for Maya. I can still pause, skip, or change volume."
            }
        }
        return ActionExecutionResult(
            success = false,
            message = msg,
            resolvedDetail = "NEEDS_NOTIFICATION_LISTENER",
            needsNotificationListenerPermission = !alreadyAskedListenerPermission,
            toolCard = ToolCardAttachment(
                iconKey = "music",
                title = "Now Playing",
                status = "Notification Access needed to read song titles",
                actionButtonLabel = "Allow Access",
                followUpAction = AssistantAction.OpenNotificationListenerSettings
            )
        )
    }

    private data class Quad(
        val first: String,
        val second: String,
        val third: String,
        val fourth: String
    )

    companion object {
        fun defaultIsPackageInstalled(context: Context, packageName: String): Boolean {
            return runCatching {
                context.packageManager.getPackageInfo(packageName, 0) != null
            }.getOrDefault(false)
        }

        fun defaultLaunchIntent(context: Context, intent: Intent): Boolean {
            return runCatching {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                true
            }.getOrDefault(false)
        }
    }
}
