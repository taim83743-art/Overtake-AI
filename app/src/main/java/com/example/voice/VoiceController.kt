package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class VoiceUiState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val isSttAvailable: Boolean = false,
    val isTtsReady: Boolean = false,
    val partialTranscript: String = "",
    val rmsDb: Float = 0f,
    val error: String = "",
)

/**
 * Manages real Android SpeechRecognizer (speech-to-text) and TextToSpeech APIs
 * with explicit recording status, immediate stop, and clean resource disposal.
 */
class VoiceController(
    private val context: Context,
    private val onFinalTranscript: (String) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null

    private val _state = MutableStateFlow(
        VoiceUiState(isSttAvailable = SpeechRecognizer.isRecognitionAvailable(context))
    )
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    init {
        mainHandler.post {
            runCatching {
                tts = TextToSpeech(context.applicationContext) { status ->
                    val ready = status == TextToSpeech.SUCCESS
                    if (ready) {
                        runCatching {
                            tts?.language = Locale.getDefault()
                            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) {
                                    _state.value = _state.value.copy(isSpeaking = true)
                                }

                                override fun onDone(utteranceId: String?) {
                                    _state.value = _state.value.copy(isSpeaking = false)
                                }

                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    _state.value = _state.value.copy(isSpeaking = false)
                                }
                            })
                        }
                    }
                    _state.value = _state.value.copy(isTtsReady = ready)
                }
            }.onFailure {
                _state.value = _state.value.copy(isTtsReady = false)
            }
        }
    }

    fun startListening() {
        mainHandler.post {
            val available = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)
            if (!available) {
                _state.value = _state.value.copy(
                    isSttAvailable = false,
                    isListening = false,
                    error = "Speech recognition service is unavailable on this device.",
                )
                return@post
            }
            stopSpeaking()
            destroyRecognizer()

            val sr = runCatching {
                SpeechRecognizer.createSpeechRecognizer(context.applicationContext)
            }.getOrElse { err ->
                _state.value = _state.value.copy(
                    isListening = false,
                    error = err.localizedMessage ?: "Unable to start speech recognizer.",
                )
                return@post
            }
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _state.value = _state.value.copy(isListening = true, partialTranscript = "", error = "")
                }

                override fun onBeginningOfSpeech() = Unit

                override fun onRmsChanged(rmsdB: Float) {
                    _state.value = _state.value.copy(rmsDb = rmsdB.coerceIn(0f, 12f))
                }

                override fun onBufferReceived(buffer: ByteArray?) = Unit

                override fun onEndOfSpeech() {
                    _state.value = _state.value.copy(isListening = false, rmsDb = 0f)
                }

                override fun onError(error: Int) {
                    val message = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error."
                        SpeechRecognizer.ERROR_CLIENT -> ""
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Speech service requires network or an offline voice pack."
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic to try again."
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                        else -> "Voice input stopped (code $error)."
                    }
                    _state.value = _state.value.copy(isListening = false, rmsDb = 0f, error = message)
                }

                override fun onResults(results: Bundle?) {
                    val text = results
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        ?.trim()
                        .orEmpty()
                    _state.value = _state.value.copy(
                        isListening = false,
                        partialTranscript = "",
                        rmsDb = 0f,
                    )
                    if (text.isNotEmpty()) {
                        onFinalTranscript(text)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    _state.value = _state.value.copy(partialTranscript = partial)
                }

                override fun onEvent(eventType: Int, params: Bundle?) = Unit
            })
            recognizer = sr

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            runCatching {
                sr.startListening(intent)
            }.onFailure { err ->
                _state.value = _state.value.copy(
                    isListening = false,
                    error = err.localizedMessage ?: "Failed to open microphone.",
                )
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            runCatching { recognizer?.stopListening() }
            runCatching { recognizer?.cancel() }
            _state.value = _state.value.copy(isListening = false, rmsDb = 0f)
        }
    }

    fun speak(text: String) {
        if (text.isBlank()) return
        mainHandler.post {
            if (!_state.value.isTtsReady) return@post
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
        }
    }

    fun stopSpeaking() {
        mainHandler.post {
            runCatching { tts?.stop() }
            _state.value = _state.value.copy(isSpeaking = false)
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = "")
    }

    private fun destroyRecognizer() {
        runCatching { recognizer?.cancel() }
        runCatching { recognizer?.destroy() }
        recognizer = null
    }

    fun release() {
        mainHandler.post {
            destroyRecognizer()
            runCatching { tts?.stop() }
            runCatching { tts?.shutdown() }
            tts = null
        }
    }
}
