package com.example.core.voice

import android.content.Context
import android.content.Intent
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent

/**
 * Listens for Bluetooth headset, wired earphone, and steering-wheel media button
 * presses using Android's MediaSession API so a single button press starts or stops
 * Maya Live voice hands-free.
 */
class MayaMediaButtonController(
    private val context: Context,
    private val onToggleMayaLive: () -> Unit
) {
    private var mediaSession: MediaSession? = null
    private var lastHandledAtMs: Long = 0L

    fun start() {
        if (mediaSession != null) return
        runCatching {
            val session = MediaSession(context.applicationContext, "MayaHandsFreeMediaSession")
            @Suppress("DEPRECATION")
            session.setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            session.setCallback(object : MediaSession.Callback() {
                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    val event = extractKeyEvent(mediaButtonIntent) ?: return super.onMediaButtonEvent(mediaButtonIntent)
                    return handleKeyEvent(event)
                }

                override fun onPlay() {
                    dispatchDebouncedToggle()
                }

                override fun onPause() {
                    dispatchDebouncedToggle()
                }

                override fun onStop() {
                    dispatchDebouncedToggle()
                }
            })
            session.setPlaybackState(buildPlaybackState(isLiveActive = false))
            session.isActive = true
            mediaSession = session
        }.onFailure { err ->
            Log.w(TAG, "Unable to initialize MediaSession for headset buttons", err)
        }
    }

    fun updateLiveActive(isLiveActive: Boolean) {
        runCatching {
            mediaSession?.setPlaybackState(buildPlaybackState(isLiveActive))
        }
    }

    /**
     * Evaluates a hardware headset/Bluetooth key event and triggers toggle on ACTION_DOWN.
     * Exposed internally for deterministic Robolectric testing.
     */
    internal fun handleKeyEvent(
        event: KeyEvent,
        nowMs: Long = SystemClock.elapsedRealtime()
    ): Boolean {
        if (!isSupportedHeadsetKey(event.keyCode)) return false
        if (event.action != KeyEvent.ACTION_DOWN) return true
        if (event.repeatCount > 0) return true
        return dispatchDebouncedToggle(nowMs)
    }

    private fun dispatchDebouncedToggle(nowMs: Long = SystemClock.elapsedRealtime()): Boolean {
        if (nowMs - lastHandledAtMs in 0 until DEBOUNCE_MS) {
            return true
        }
        lastHandledAtMs = nowMs
        onToggleMayaLive()
        return true
    }

    fun release() {
        runCatching {
            mediaSession?.isActive = false
            mediaSession?.release()
        }
        mediaSession = null
    }

    private fun buildPlaybackState(isLiveActive: Boolean): PlaybackState {
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP
        val state = if (isLiveActive) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        return PlaybackState.Builder()
            .setActions(actions)
            .setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1.0f)
            .build()
    }

    @Suppress("DEPRECATION")
    private fun extractKeyEvent(intent: Intent): KeyEvent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
        }
    }

    companion object {
        private const val TAG = "MayaMediaButtonCtrl"
        private const val DEBOUNCE_MS = 450L

        fun isSupportedHeadsetKey(keyCode: Int): Boolean = when (keyCode) {
            KeyEvent.KEYCODE_HEADSETHOOK,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
            KeyEvent.KEYCODE_MEDIA_PLAY,
            KeyEvent.KEYCODE_MEDIA_PAUSE,
            KeyEvent.KEYCODE_MEDIA_STOP -> true
            else -> false
        }
    }
}
