package com.example.core.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import com.example.core.media.MayaAudioFocusManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Full-duplex 16kHz input / 24kHz output PCM16 audio engine for Gemini Live.
 *
 * Attaches hardware AcousticEchoCanceler & NoiseSuppressor so Maya's voice never
 * echoes into the mic, computes real-time RMS volume for the glowing orb, and supports
 * instant (~10ms) barge-in playback flush the moment the user starts speaking.
 */
class LiveFullDuplexAudioEngine(
    private val context: Context?
) {
    private var audioRecord: AudioRecord? = null
    private var audioTrack: AudioTrack? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var captureJob: Job? = null
    private val trackLock = Any()
    private var previousAudioMode: Int? = null
    private val audioFocusManager = MayaAudioFocusManager(context)

    @Volatile
    private var muted: Boolean = false

    @Volatile
    private var mayaCurrentlyPlaying: Boolean = false

    fun setMuted(isMuted: Boolean) {
        muted = isMuted
    }

    @SuppressLint("MissingPermission")
    fun start(
        scope: CoroutineScope,
        onPcmChunkCaptured: suspend (ByteArray, Float) -> Unit,
        onLocalBargeInDetected: () -> Unit
    ): Boolean {
        stop()
        configureCommunicationAudioMode()

        val minInBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(INPUT_CHUNK_BYTES * 2)

        val record = runCatching {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minInBuf
            )
        }.getOrNull()

        if (record == null || record.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { record?.release() }
            restoreAudioMode()
            Log.e(TAG, "Failed to initialize AudioRecord for Gemini Live")
            return false
        }

        audioRecord = record
        attachAudioEffects(record.audioSessionId)

        val minOutBuf = AudioTrack.getMinBufferSize(
            OUTPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4800)

        val track = runCatching {
            AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(OUTPUT_SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(minOutBuf * 2)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
        }.getOrNull()

        if (track != null && track.state == AudioTrack.STATE_INITIALIZED) {
            synchronized(trackLock) {
                audioTrack = track
                runCatching { track.play() }
            }
        } else {
            runCatching { track?.release() }
        }

        runCatching { record.startRecording() }.onFailure {
            stop()
            return false
        }

        captureJob = scope.launch(Dispatchers.IO) {
            val buffer = ByteArray(INPUT_CHUNK_BYTES)
            var consecutiveLoudFrames = 0
            try {
                while (isActive) {
                    val read = record.read(buffer, 0, buffer.size)
                    if (read <= 0) continue
                    if (muted) continue

                    val chunk = if (read == buffer.size) buffer.copyOf() else buffer.copyOf(read)
                    val rms = computeNormalizedRms(chunk)

                    // Local hardware-assisted barge-in guard: if user speaks strongly over
                    // Maya's speaker playback for ~120ms (3 frames), stop playback immediately
                    // even before the server's interrupted flag completes the round-trip.
                    if (mayaCurrentlyPlaying && rms >= LOCAL_BARGE_IN_RMS_THRESHOLD) {
                        consecutiveLoudFrames++
                        if (consecutiveLoudFrames >= 3) {
                            consecutiveLoudFrames = 0
                            interruptPlaybackImmediately()
                            onLocalBargeInDetected()
                        }
                    } else {
                        consecutiveLoudFrames = 0
                    }

                    onPcmChunkCaptured(chunk, rms)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Audio capture loop ended: ${e.message}")
            }
        }
        return true
    }

    /**
     * Streams a 24kHz mono PCM16 audio chunk received from Gemini Live directly to AudioTrack.
     * Returns normalized RMS [0..1] for the glowing orb animation.
     */
    fun writePlaybackPcm(pcmBytes: ByteArray): Float {
        if (pcmBytes.isEmpty()) return 0f
        if (!mayaCurrentlyPlaying) {
            audioFocusManager.requestDuckForMayaSpeech()
        }
        mayaCurrentlyPlaying = true
        synchronized(trackLock) {
            val track = audioTrack ?: return 0f
            runCatching {
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    track.play()
                }
                track.write(pcmBytes, 0, pcmBytes.size, AudioTrack.WRITE_BLOCKING)
            }
        }
        return computeNormalizedRms(pcmBytes)
    }

    /**
     * Instant barge-in flush: halts any buffered Maya audio immediately so Maya
     * stops talking the instant the user interrupts.
     */
    fun interruptPlaybackImmediately() {
        mayaCurrentlyPlaying = false
        audioFocusManager.abandonFocusAfterMayaSpeech()
        synchronized(trackLock) {
            val track = audioTrack ?: return
            runCatching {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                }
                track.flush()
                track.play()
            }
        }
    }

    fun markMayaTurnComplete() {
        mayaCurrentlyPlaying = false
        audioFocusManager.abandonFocusAfterMayaSpeech()
    }

    fun stop() {
        mayaCurrentlyPlaying = false
        audioFocusManager.abandonFocusAfterMayaSpeech()
        captureJob?.cancel()
        captureJob = null

        runCatching { echoCanceler?.release() }
        echoCanceler = null
        runCatching { noiseSuppressor?.release() }
        noiseSuppressor = null

        runCatching {
            audioRecord?.stop()
            audioRecord?.release()
        }
        audioRecord = null

        synchronized(trackLock) {
            runCatching {
                audioTrack?.pause()
                audioTrack?.flush()
                audioTrack?.stop()
                audioTrack?.release()
            }
            audioTrack = null
        }

        restoreAudioMode()
    }

    private fun attachAudioEffects(audioSessionId: Int) {
        if (AcousticEchoCanceler.isAvailable()) {
            runCatching {
                echoCanceler = AcousticEchoCanceler.create(audioSessionId)?.apply {
                    enabled = true
                }
            }
        }
        if (NoiseSuppressor.isAvailable()) {
            runCatching {
                noiseSuppressor = NoiseSuppressor.create(audioSessionId)?.apply {
                    enabled = true
                }
            }
        }
    }

    private fun configureCommunicationAudioMode() {
        val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching {
            if (previousAudioMode == null) {
                previousAudioMode = am.mode
            }
            am.mode = AudioManager.MODE_IN_COMMUNICATION
        }
    }

    private fun restoreAudioMode() {
        val prev = previousAudioMode ?: return
        previousAudioMode = null
        val am = context?.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        runCatching { am.mode = prev }
    }

    companion object {
        private const val TAG = "LiveFullDuplexAudio"
        const val INPUT_SAMPLE_RATE = 16_000
        const val OUTPUT_SAMPLE_RATE = 24_000
        const val INPUT_MIME_TYPE = "audio/pcm;rate=16000"
        // 40ms chunks at 16kHz 16-bit mono = 1280 bytes
        private const val INPUT_CHUNK_BYTES = 1280
        private const val LOCAL_BARGE_IN_RMS_THRESHOLD = 0.34f

        fun computeNormalizedRms(pcm16LittleEndian: ByteArray): Float {
            if (pcm16LittleEndian.size < 2) return 0f
            var sumSq = 0.0
            val samples = pcm16LittleEndian.size / 2
            var i = 0
            while (i + 1 < pcm16LittleEndian.size) {
                val low = pcm16LittleEndian[i].toInt() and 0xFF
                val high = pcm16LittleEndian[i + 1].toInt()
                val sample = (high shl 8) or low
                val normalized = sample / 32768.0
                sumSq += normalized * normalized
                i += 2
            }
            val rms = sqrt(sumSq / samples.coerceAtLeast(1))
            return (rms * 3.2).toFloat().coerceIn(0f, 1f)
        }
    }
}
