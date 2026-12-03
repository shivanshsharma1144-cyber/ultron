package com.example.audio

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

/**
 * Handles Android-native TextToSpeech (with interruptibility and Bluetooth/speaker routing)
 * and Android SpeechRecognizer for classic STT or Hindi/Hinglish/English dictation.
 */
class SpeechController(
    private val context: Context,
    private val audioRoutingController: AudioRoutingController
) {
    private val mainHandler = Handler(Looper.getMainLooper())

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingUtterance: Pair<String, Boolean>? = null
    private var currentLanguageTag: String = "en-IN"

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private var speechRecognizer: SpeechRecognizer? = null

    init {
        audioRoutingController.registerInterruptHook { stopSpeakingInternal() }
        initTts()
    }

    private fun initTts() {
        tts = TextToSpeech(context.applicationContext) { status ->
            ttsReady = (status == TextToSpeech.SUCCESS)
            if (ttsReady) {
                applyTtsDefaults()
                pendingUtterance?.let { (text, preferBt) ->
                    pendingUtterance = null
                    speak(text, currentLanguageTag, preferBt)
                }
            }
        }
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                _isSpeaking.value = true
            }

            override fun onDone(utteranceId: String?) {
                _isSpeaking.value = false
                audioRoutingController.abandonAudioFocus()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                _isSpeaking.value = false
                audioRoutingController.abandonAudioFocus()
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                _isSpeaking.value = false
                audioRoutingController.abandonAudioFocus()
            }
        })
    }

    private fun applyTtsDefaults() {
        val engine = tts ?: return
        val locale = Locale.forLanguageTag(currentLanguageTag)
        val res = engine.setLanguage(locale)
        if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
            engine.setLanguage(Locale.US)
        }
        engine.setPitch(0.95f)
        engine.setSpeechRate(1.02f)
    }

    fun speak(text: String, languageTag: String, preferBluetooth: Boolean) {
        val cleanText = text.trim()
        if (cleanText.isBlank()) return
        currentLanguageTag = languageTag

        // Ensure no overlapping audio stream from Live AudioTrack or prior TTS
        audioRoutingController.stopAllAudioPlayback()
        audioRoutingController.requestSpeechFocus(preferBluetooth)

        if (!ttsReady) {
            pendingUtterance = cleanText to preferBluetooth
            return
        }
        applyTtsDefaults()
        val utteranceId = UUID.randomUUID().toString()
        _isSpeaking.value = true
        tts?.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
    }

    fun stopSpeaking() {
        stopSpeakingInternal()
        audioRoutingController.abandonAudioFocus()
    }

    private fun stopSpeakingInternal() {
        pendingUtterance = null
        tts?.stop()
        _isSpeaking.value = false
    }

    fun startSingleSpeechRecognition(
        languageTag: String,
        onPartial: (String) -> Unit,
        onResult: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) {
                onError("On-device speech recognition service is unavailable on this phone.")
                return@post
            }
            stopSingleSpeechRecognition()
            audioRoutingController.stopAllAudioPlayback()

            val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    _isListening.value = false
                    cleanupRecognizer()
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic to try again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech heard."
                        SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required."
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "Speech recognizer network unavailable."
                        else -> "Speech recognition stopped (code $error)."
                    }
                    onError(msg)
                }

                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                        .trim()
                    cleanupRecognizer()
                    if (text.isNotBlank()) {
                        onResult(text)
                    } else {
                        onError("No speech recognized.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                        .trim()
                    if (text.isNotBlank()) {
                        onPartial(text)
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            _isListening.value = true
            recognizer.startListening(intent)
        }
    }

    fun stopSingleSpeechRecognition() {
        mainHandler.post {
            _isListening.value = false
            cleanupRecognizer()
        }
    }

    private fun cleanupRecognizer() {
        speechRecognizer?.let { rec ->
            runCatching { rec.cancel() }
            runCatching { rec.destroy() }
        }
        speechRecognizer = null
    }

    fun release() {
        stopSpeaking()
        stopSingleSpeechRecognition()
        tts?.shutdown()
        tts = null
        ttsReady = false
    }
}
