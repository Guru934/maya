package com.example.core.media

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.KeyEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Real Android MediaSession + AudioManager bridge for Maya.
 *
 * - Reads active track title, artist, playback state, and source app when Notification Access
 *   is granted for MayaMediaNotificationListenerService.
 * - Controls playback via MediaController.transportControls (including exact ±10s seek) and
 *   AudioManager.dispatchMediaKeyEvent so it works across YT Music, YouTube, Spotify, JioSaavn, etc.
 * - Exposes a live NowPlayingState StateFlow to power Maya's chat mini-player card.
 */
class MayaMediaSessionBridge(
    private val context: Context,
    private val listenerAccessOverride: (() -> Boolean)? = null,
    private val activeNowPlayingOverride: (() -> NowPlayingState?)? = null,
    private val audioManagerProvider: () -> AudioManager? = {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
) {
    private val _nowPlaying = MutableStateFlow(NowPlayingState())
    val nowPlaying: StateFlow<NowPlayingState> = _nowPlaying.asStateFlow()

    private var activeController: MediaController? = null
    private var sessionListenerRegistered: Boolean = false
    private var lastMayaInitiatedTrack: NowPlayingState? = null
    private var lastMayaInitiatedAtMillis: Long = 0L

    private val componentName = ComponentName(context, MayaMediaNotificationListenerService::class.java)

    private val controllerCallback = object : MediaController.Callback() {
        override fun onPlaybackStateChanged(state: PlaybackState?) {
            refreshNowPlaying()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            refreshNowPlaying()
        }

        override fun onSessionDestroyed() {
            activeController = null
            refreshNowPlaying()
        }
    }

    private val sessionsChangedListener = MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
        bindBestController(controllers.orEmpty())
        refreshNowPlaying()
    }

    fun startObserving() {
        registerSessionListenerIfAllowed()
        refreshNowPlaying()
    }

    fun stopObserving() {
        try {
            activeController?.unregisterCallback(controllerCallback)
        } catch (_: Exception) {
        }
        activeController = null
        if (sessionListenerRegistered) {
            try {
                val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                msm?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
            } catch (_: Exception) {
            }
            sessionListenerRegistered = false
        }
    }

    fun isNotificationListenerEnabled(): Boolean {
        listenerAccessOverride?.let { return it() }
        val enabled = runCatching {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners").orEmpty()
        }.getOrDefault("")
        val flat = componentName.flattenToString()
        val shortFlat = componentName.flattenToShortString()
        return enabled.contains(flat, ignoreCase = true) ||
            enabled.contains(shortFlat, ignoreCase = true) ||
            enabled.contains(context.packageName, ignoreCase = true)
    }

    fun openNotificationListenerSettings(): Boolean {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    fun isMusicActiveNow(): Boolean {
        activeNowPlayingOverride?.invoke()?.let { return it.isPlaying }
        return runCatching { audioManagerProvider()?.isMusicActive == true }.getOrDefault(false)
    }

    /**
     * Records a track/video Maya just started so the mini-player immediately shows useful info
     * even before Notification Listener access is granted.
     */
    fun reportMayaStartedPlayback(
        title: String,
        artist: String = "",
        appName: String = "",
        packageName: String = "",
        isPlaying: Boolean = true
    ) {
        val state = NowPlayingState(
            isActive = true,
            isPlaying = isPlaying,
            title = title.trim(),
            artist = artist.trim(),
            appName = appName.trim(),
            packageName = packageName.trim(),
            hasSessionAccess = isNotificationListenerEnabled(),
            canControl = true
        )
        lastMayaInitiatedTrack = state
        lastMayaInitiatedAtMillis = System.currentTimeMillis()
        _nowPlaying.value = state
    }

    fun reportPlaybackPausedOrStopped(stopped: Boolean) {
        val cur = _nowPlaying.value
        if (stopped) {
            lastMayaInitiatedTrack = null
            _nowPlaying.value = cur.copy(isActive = false, isPlaying = false)
        } else if (cur.isActive) {
            val updated = cur.copy(isPlaying = false)
            lastMayaInitiatedTrack = updated
            _nowPlaying.value = updated
        }
    }

    fun reportPlaybackResumed() {
        val cur = _nowPlaying.value
        if (cur.isActive || lastMayaInitiatedTrack != null) {
            val updated = (if (cur.isActive) cur else lastMayaInitiatedTrack!!).copy(
                isActive = true,
                isPlaying = true
            )
            lastMayaInitiatedTrack = updated
            _nowPlaying.value = updated
        } else {
            refreshNowPlaying()
        }
    }

    fun getActiveMediaController(): MediaController? {
        if (!isNotificationListenerEnabled()) return null
        return runCatching {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return null
            val controllers = msm.getActiveSessions(componentName).orEmpty()
            pickBestController(controllers)
        }.getOrNull()
    }

    fun refreshNowPlaying(): NowPlayingState {
        activeNowPlayingOverride?.invoke()?.let { overrideState ->
            _nowPlaying.value = overrideState
            return overrideState
        }

        val hasAccess = isNotificationListenerEnabled()
        if (hasAccess) {
            registerSessionListenerIfAllowed()
            val controller = getActiveMediaController()
            if (controller != null) {
                val meta = controller.metadata
                val playback = controller.playbackState
                val stateCode = playback?.state ?: PlaybackState.STATE_NONE
                val playing = stateCode == PlaybackState.STATE_PLAYING || stateCode == PlaybackState.STATE_BUFFERING
                val paused = stateCode == PlaybackState.STATE_PAUSED
                val title = meta?.getString(MediaMetadata.METADATA_KEY_TITLE)
                    ?.takeIf { it.isNotBlank() }
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE).orEmpty()
                val artist = meta?.getString(MediaMetadata.METADATA_KEY_ARTIST)
                    ?.takeIf { it.isNotBlank() }
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
                        ?.takeIf { it.isNotBlank() }
                    ?: meta?.getString(MediaMetadata.METADATA_KEY_DISPLAY_SUBTITLE).orEmpty()
                val pkg = controller.packageName.orEmpty()
                val appLabel = resolveAppLabel(pkg)

                if (playing || paused || title.isNotBlank()) {
                    val state = NowPlayingState(
                        isActive = playing || paused,
                        isPlaying = playing,
                        title = title.trim(),
                        artist = artist.trim(),
                        appName = appLabel,
                        packageName = pkg,
                        hasSessionAccess = true,
                        canControl = true
                    )
                    _nowPlaying.value = state
                    return state
                }
            }
        }

        // Without Notification Listener (or when no session metadata is exposed),
        // check AudioManager.isMusicActive and combine with last Maya-started track if recent.
        val audioActive = runCatching { audioManagerProvider()?.isMusicActive == true }.getOrDefault(false)
        val recent = lastMayaInitiatedTrack?.takeIf {
            System.currentTimeMillis() - lastMayaInitiatedAtMillis <= 2 * 60 * 60_000L
        }

        val resolved = when {
            audioActive && recent != null -> recent.copy(
                isActive = true,
                isPlaying = true,
                hasSessionAccess = hasAccess,
                canControl = true
            )
            audioActive -> NowPlayingState(
                isActive = true,
                isPlaying = true,
                title = "",
                artist = "",
                appName = "",
                hasSessionAccess = hasAccess,
                canControl = true
            )
            recent != null && recent.isActive -> recent.copy(
                hasSessionAccess = hasAccess,
                canControl = true
            )
            else -> NowPlayingState(
                isActive = false,
                isPlaying = false,
                hasSessionAccess = hasAccess,
                canControl = false
            )
        }
        _nowPlaying.value = resolved
        return resolved
    }

    /**
     * Sends a playback command via active MediaController first when available,
     * and dispatches AudioManager media key events so playback works across all media apps
     * (YT Music, YouTube, Spotify, JioSaavn, etc.) even without Notification Access.
     */
    fun dispatchPlaybackCommand(command: String): Boolean {
        val normalized = command.lowercase().trim()
        val controller = getActiveMediaController()
        if (controller != null) {
            val handledBySession = runCatching {
                val controls = controller.transportControls
                when (normalized) {
                    "play", "resume" -> {
                        controls.play(); true
                    }
                    "pause" -> {
                        controls.pause(); true
                    }
                    "next", "skip" -> {
                        controls.skipToNext(); true
                    }
                    "previous", "prev", "back" -> {
                        controls.skipToPrevious(); true
                    }
                    "stop" -> {
                        controls.stop(); true
                    }
                    "seek_forward", "forward", "forward_10", "fast_forward" -> {
                        val pos = controller.playbackState?.position ?: -1L
                        if (pos >= 0L) controls.seekTo(pos + SEEK_DELTA_MS) else controls.fastForward()
                        true
                    }
                    "seek_backward", "rewind", "back_10", "backward" -> {
                        val pos = controller.playbackState?.position ?: -1L
                        if (pos >= 0L) controls.seekTo((pos - SEEK_DELTA_MS).coerceAtLeast(0L)) else controls.rewind()
                        true
                    }
                    else -> {
                        val playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
                        if (playing) controls.pause() else controls.play()
                        true
                    }
                }
            }.getOrDefault(false)
            if (handledBySession) {
                updateLocalMirrorAfterCommand(normalized)
                return true
            }
        }

        // Standard AudioManager media key dispatch — works with YT Music, YouTube, Spotify, JioSaavn, etc.
        val audioManager = audioManagerProvider() ?: return false
        val keyCode = when (normalized) {
            "play", "resume" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "pause" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "next", "skip" -> KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "prev", "back" -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            "stop" -> KeyEvent.KEYCODE_MEDIA_STOP
            "seek_forward", "forward", "forward_10", "fast_forward" -> KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
            "seek_backward", "rewind", "back_10", "backward" -> KeyEvent.KEYCODE_MEDIA_REWIND
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        return try {
            val eventTime = SystemClock.uptimeMillis()
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_DOWN, keyCode, 0))
            audioManager.dispatchMediaKeyEvent(KeyEvent(eventTime, eventTime, KeyEvent.ACTION_UP, keyCode, 0))
            updateLocalMirrorAfterCommand(normalized)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun updateLocalMirrorAfterCommand(normalized: String) {
        when (normalized) {
            "pause" -> reportPlaybackPausedOrStopped(stopped = false)
            "stop" -> reportPlaybackPausedOrStopped(stopped = true)
            "play", "resume" -> reportPlaybackResumed()
            "play_pause" -> {
                if (_nowPlaying.value.isPlaying) reportPlaybackPausedOrStopped(stopped = false)
                else reportPlaybackResumed()
            }
        }
    }

    private fun registerSessionListenerIfAllowed() {
        if (sessionListenerRegistered || !isNotificationListenerEnabled()) return
        runCatching {
            val msm = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as? MediaSessionManager
                ?: return
            msm.addOnActiveSessionsChangedListener(
                sessionsChangedListener,
                componentName,
                Handler(Looper.getMainLooper())
            )
            sessionListenerRegistered = true
            bindBestController(msm.getActiveSessions(componentName).orEmpty())
        }
    }

    private fun bindBestController(controllers: List<MediaController>) {
        val best = pickBestController(controllers)
        if (best?.sessionToken == activeController?.sessionToken) return
        runCatching { activeController?.unregisterCallback(controllerCallback) }
        activeController = best
        runCatching { best?.registerCallback(controllerCallback, Handler(Looper.getMainLooper())) }
    }

    private fun pickBestController(controllers: List<MediaController>): MediaController? {
        if (controllers.isEmpty()) return null
        return controllers.firstOrNull {
            val s = it.playbackState?.state
            s == PlaybackState.STATE_PLAYING || s == PlaybackState.STATE_BUFFERING
        } ?: controllers.firstOrNull {
            it.playbackState?.state == PlaybackState.STATE_PAUSED
        } ?: controllers.firstOrNull()
    }

    private fun resolveAppLabel(packageName: String): String {
        if (packageName.isBlank()) return ""
        return when (packageName) {
            MediaPackages.YOUTUBE_MUSIC -> "YouTube Music"
            MediaPackages.YOUTUBE -> "YouTube"
            MediaPackages.SPOTIFY -> "Spotify"
            MediaPackages.JIOSAAVN -> "JioSaavn"
            MediaPackages.WYNK -> "Wynk Music"
            MediaPackages.GAANA -> "Gaana"
            MediaPackages.AMAZON_MUSIC -> "Amazon Music"
            MediaPackages.APPLE_MUSIC -> "Apple Music"
            else -> runCatching {
                val pm = context.packageManager
                val appInfo = pm.getApplicationInfo(packageName, 0)
                pm.getApplicationLabel(appInfo).toString()
            }.getOrDefault(packageName)
        }
    }

    companion object {
        const val SEEK_DELTA_MS = 10_000L
    }
}
