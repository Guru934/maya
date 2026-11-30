package com.example.core.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.core.media.MayaAudioFocusManager
import com.example.data.local.AssistantLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class VoiceUiState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val rmsDb: Float = 0f,
    val partialTranscript: String = "",
    val lastError: String? = null,
    val speechAvailable: Boolean = true,
    val needsSystemRecognizerFallback: Boolean = false
)

class VoiceEngine(context: Context) {
    private val appContext = context.applicationContext
    private val _state = MutableStateFlow(
        VoiceUiState(speechAvailable = SpeechRecognizer.isRecognitionAvailable(appContext))
    )
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingSpeech: Pair<String, AssistantLanguage>? = null
    private var onFinalTranscript: ((String) -> Unit)? = null
    private var latestPartial: String = ""
    private var resultDispatched: Boolean = false
    private var currentSpeechRate: Float = 1.0f
    private val audioFocusManager = MayaAudioFocusManager(appContext)

    init {
        tts = TextToSpeech(appContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                tts?.setSpeechRate(currentSpeechRate)
                tts?.setPitch(1.0f)
                tts?.language = Locale.getDefault()
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        audioFocusManager.requestDuckForMayaSpeech()
                        _state.value = _state.value.copy(isSpeaking = true)
                    }

                    override fun onDone(utteranceId: String?) {
                        audioFocusManager.abandonFocusAfterMayaSpeech()
                        _state.value = _state.value.copy(isSpeaking = false)
                    }

                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) {
                        audioFocusManager.abandonFocusAfterMayaSpeech()
                        _state.value = _state.value.copy(isSpeaking = false)
                    }

                    override fun onError(utteranceId: String?, errorCode: Int) {
                        audioFocusManager.abandonFocusAfterMayaSpeech()
                        _state.value = _state.value.copy(isSpeaking = false)
                    }
                })
                ttsReady = true
                pendingSpeech?.let { (text, lang) ->
                    pendingSpeech = null
                    speak(text, lang)
                }
            }
        }
    }

    fun startListening(
        language: AssistantLanguage = AssistantLanguage.BILINGUAL,
        preferOffline: Boolean = false,
        onResult: (String) -> Unit
    ) {
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            _state.value = _state.value.copy(
                speechAvailable = false,
                needsSystemRecognizerFallback = true,
                lastError = "Launching Android system voice input…"
            )
            return
        }

        stopSpeaking()
        onFinalTranscript = onResult
        latestPartial = ""
        resultDispatched = false

        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }

        val recognizer = try {
            SpeechRecognizer.createSpeechRecognizer(appContext)
        } catch (_: Exception) {
            _state.value = _state.value.copy(
                isListening = false,
                needsSystemRecognizerFallback = true,
                lastError = "Switching to system voice input…"
            )
            return
        }
        speechRecognizer = recognizer

        _state.value = _state.value.copy(
            isListening = true,
            partialTranscript = "",
            lastError = null,
            needsSystemRecognizerFallback = false
        )

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.value = _state.value.copy(
                    isListening = true,
                    partialTranscript = "",
                    lastError = null
                )
            }

            override fun onBeginningOfSpeech() {
                _state.value = _state.value.copy(isListening = true)
            }

            override fun onRmsChanged(rmsdB: Float) {
                _state.value = _state.value.copy(rmsDb = rmsdB.coerceIn(0f, 12f))
            }

            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                _state.value = _state.value.copy(isListening = false, rmsDb = 0f)
            }

            override fun onError(error: Int) {
                val capturedPartial = latestPartial.trim()
                // If SpeechRecognizer already heard clear partial words before timing out or returning NO_MATCH,
                // honor the user's speech immediately instead of dropping it.
                if (
                    capturedPartial.isNotEmpty() &&
                    !resultDispatched &&
                    (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
                ) {
                    resultDispatched = true
                    latestPartial = ""
                    _state.value = _state.value.copy(
                        isListening = false,
                        rmsDb = 0f,
                        partialTranscript = "",
                        lastError = null
                    )
                    onFinalTranscript?.invoke(capturedPartial)
                    return
                }

                val triggerFallback = error == SpeechRecognizer.ERROR_CLIENT ||
                    error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ||
                    error == SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED

                val msg = when (error) {
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Please try speaking again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required for Maya to hear you."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Voice network busy; retrying or you can type below."
                    SpeechRecognizer.ERROR_NO_MATCH -> "I didn't catch that. Tap Maya and speak clearly."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Didn't hear anything. Tap Maya to talk."
                    else -> "Voice input paused ($error). Switching to system voice dialog."
                }
                _state.value = _state.value.copy(
                    isListening = false,
                    rmsDb = 0f,
                    partialTranscript = "",
                    lastError = if (triggerFallback) null else msg,
                    needsSystemRecognizerFallback = triggerFallback
                )
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val finalText = matches?.firstOrNull().orEmpty().trim()
                    .ifBlank { latestPartial.trim() }
                latestPartial = ""
                _state.value = _state.value.copy(
                    isListening = false,
                    rmsDb = 0f,
                    partialTranscript = "",
                    lastError = null
                )
                if (finalText.isNotEmpty() && !resultDispatched) {
                    resultDispatched = true
                    onFinalTranscript?.invoke(finalText)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                    .trim()
                if (partial.isNotBlank()) {
                    latestPartial = partial
                    _state.value = _state.value.copy(partialTranscript = partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = buildRecognizerIntent(language = language, preferOffline = preferOffline)
        try {
            recognizer.startListening(intent)
        } catch (_: Exception) {
            _state.value = _state.value.copy(
                isListening = false,
                needsSystemRecognizerFallback = true
            )
        }
    }

    fun buildRecognizerIntent(
        language: AssistantLanguage = AssistantLanguage.BILINGUAL,
        preferOffline: Boolean = false
    ): Intent {
        val recognizerLang = when (language) {
            AssistantLanguage.ENGLISH -> "en-US"
            AssistantLanguage.HINDI -> "hi-IN"
            AssistantLanguage.BILINGUAL -> "en-IN"
        }
        return Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, recognizerLang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, recognizerLang)
            putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
            putExtra(RecognizerIntent.EXTRA_PROMPT, "Talk to Maya…")
            if (preferOffline) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }
    }

    fun consumeFallbackFlag() {
        _state.value = _state.value.copy(needsSystemRecognizerFallback = false)
    }

    fun stopListening() {
        val captured = latestPartial.trim()
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        _state.value = _state.value.copy(isListening = false, rmsDb = 0f)
        if (captured.isNotEmpty() && !resultDispatched) {
            resultDispatched = true
            latestPartial = ""
            _state.value = _state.value.copy(partialTranscript = "")
            onFinalTranscript?.invoke(captured)
        }
    }

    fun setSpeechRate(rate: Float) {
        currentSpeechRate = rate.coerceIn(0.6f, 1.8f)
        runCatching { tts?.setSpeechRate(currentSpeechRate) }
    }

    fun previewVoice(
        voice: MayaLiveVoice,
        language: AssistantLanguage = AssistantLanguage.BILINGUAL,
        rate: Float = currentSpeechRate
    ) {
        setSpeechRate(rate)
        val pitch = when (voice) {
            MayaLiveVoice.AOEDE -> 1.0f
            MayaLiveVoice.KORE -> 1.08f
            MayaLiveVoice.ZEPHYR -> 1.14f
            MayaLiveVoice.PUCK -> 0.94f
        }
        runCatching { tts?.setPitch(pitch) }
        val sampleText = if (language == AssistantLanguage.HINDI) {
            "नमस्ते, मैं माया हूँ। यह ${voice.label.substringBefore(" (")} आवाज़ का प्रिव्यू है।"
        } else {
            "Hi, I'm Maya. Here's a quick preview of the ${voice.label.substringBefore(" (")} voice."
        }
        speak(sampleText, language)
    }

    fun speak(
        text: String,
        language: AssistantLanguage = AssistantLanguage.BILINGUAL
    ) {
        if (text.isBlank()) return
        if (!ttsReady) {
            pendingSpeech = text to language
            return
        }
        runCatching { tts?.setSpeechRate(currentSpeechRate) }
        val hasDevanagari = DEVANAGARI_REGEX.containsMatchIn(text)
        val hindiLocale = Locale.Builder().setLanguage("hi").setRegion("IN").build()
        val indianEnglishLocale = Locale.Builder().setLanguage("en").setRegion("IN").build()
        val targetLocale = when {
            language == AssistantLanguage.HINDI -> hindiLocale
            language == AssistantLanguage.BILINGUAL && hasDevanagari -> hindiLocale
            language == AssistantLanguage.BILINGUAL -> indianEnglishLocale
            else -> Locale.US
        }
        val langSupport = tts?.isLanguageAvailable(targetLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED
        if (langSupport >= TextToSpeech.LANG_AVAILABLE) {
            tts?.language = targetLocale
        } else {
            tts?.language = Locale.US
        }
        val clean = cleanForSpeech(text)
        if (clean.isBlank()) return
        audioFocusManager.requestDuckForMayaSpeech()
        _state.value = _state.value.copy(isSpeaking = true)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "maya_tts_${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        pendingSpeech = null
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        audioFocusManager.abandonFocusAfterMayaSpeech()
        _state.value = _state.value.copy(isSpeaking = false)
    }

    fun clearError() {
        _state.value = _state.value.copy(lastError = null)
    }

    fun release() {
        pendingSpeech = null
        audioFocusManager.abandonFocusAfterMayaSpeech()
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }

    private companion object {
        val DEVANAGARI_REGEX = Regex("[\\u0900-\\u097F]")
        val CODE_BLOCK_REGEX = Regex("```[\\s\\S]*?```")
        val URL_REGEX = Regex("https?://\\S+")
        val MARKDOWN_REGEX = Regex("[*#`_~>\\[\\]]")

        fun cleanForSpeech(raw: String): String {
            return raw
                .replace(CODE_BLOCK_REGEX, " code block shown on screen. ")
                .replace(URL_REGEX, "")
                .replace(MARKDOWN_REGEX, "")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(900)
        }
    }
}
