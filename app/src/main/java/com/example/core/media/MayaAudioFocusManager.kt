package com.example.core.media

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build

/**
 * Coordinates Android Audio Focus ducking so background music (YouTube Music, Spotify,
 * YouTube, JioSaavn, etc.) automatically lowers its volume while Maya speaks, and
 * smoothly restores full volume the moment Maya finishes or is interrupted.
 */
class MayaAudioFocusManager(
    private val context: Context?,
    private val audioManagerProvider: () -> AudioManager? = {
        context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
) {
    private val lock = Any()
    private var focusRequest: AudioFocusRequest? = null
    private var hasTransientFocus: Boolean = false

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { _ ->
        // Maya requests short transient duck focus while speaking; no action required on loss.
    }

    /**
     * Requests AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK so music ducks cleanly while Maya talks.
     */
    fun requestDuckForMayaSpeech(): Boolean {
        synchronized(lock) {
            val am = audioManagerProvider() ?: return false
            if (hasTransientFocus) return true
            val result = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    val attrs = AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                    val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                        .setAudioAttributes(attrs)
                        .setAcceptsDelayedFocusGain(false)
                        .setWillPauseWhenDucked(false)
                        .setOnAudioFocusChangeListener(focusChangeListener)
                        .build()
                    focusRequest = req
                    am.requestAudioFocus(req)
                } else {
                    @Suppress("DEPRECATION")
                    am.requestAudioFocus(
                        focusChangeListener,
                        AudioManager.STREAM_MUSIC,
                        AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                    )
                }
            } catch (_: Exception) {
                AudioManager.AUDIOFOCUS_REQUEST_FAILED
            }
            hasTransientFocus = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            return hasTransientFocus
        }
    }

    /**
     * Abandons transient duck focus so background music immediately restores normal volume.
     */
    fun abandonFocusAfterMayaSpeech() {
        synchronized(lock) {
            if (!hasTransientFocus) return
            hasTransientFocus = false
            val am = audioManagerProvider() ?: return
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    focusRequest?.let { am.abandonAudioFocusRequest(it) }
                    focusRequest = null
                } else {
                    @Suppress("DEPRECATION")
                    am.abandonAudioFocus(focusChangeListener)
                }
            } catch (_: Exception) {
            }
        }
    }

    fun isDuckingActive(): Boolean = synchronized(lock) { hasTransientFocus }
}
