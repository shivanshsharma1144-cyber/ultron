package com.example.service

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.UltronApplication
import com.example.ai.AssistantState
import com.example.device.DeviceCommandParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Foreground microphone service for local "ULTRON" wake-word detection.
 * Never streams continuous microphone audio to Gemini.
 * Uses a low-CPU local RMS energy gate before invoking SpeechRecognizer for wake phrase checks.
 */
class UltronForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var wakeLoopJob: Job? = null
    private var speechRecognizer: SpeechRecognizer? = null
    @Volatile
    private var isCleanShutdown = false
    @Volatile
    private var isCheckingWakePhrase = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopServiceGracefully()
                return START_NOT_STICKY
            }
            ACTION_TALK_NOW -> {
                val app = application as UltronApplication
                app.container.orchestrator.onMicButtonPressed()
                return START_STICKY
            }
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf()
            return START_NOT_STICKY
        }

        startForegroundNotification()
        _isServiceRunning.value = true

        val container = (application as UltronApplication).container
        serviceScope.launch {
            container.settingsRepository.setBackgroundServiceEnabled(true)
            container.settingsRepository.setUnexpectedServiceStop(true)
        }

        startWakeWordLoop()
        return START_STICKY
    }

    private fun startForegroundNotification() {
        val notification = buildNotification("Listening locally for \"Ultron\"…")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val openAppIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, UltronForegroundService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val talkIntent = PendingIntent.getService(
            this,
            2,
            Intent(this, UltronForegroundService::class.java).apply { action = ACTION_TALK_NOW },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("ULTRON Wake Standby")
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.notif_action_ask_ultron), talkIntent)
            .addAction(0, getString(R.string.notif_action_stop_listening), stopIntent)
            .build()
    }

    @SuppressLint("MissingPermission")
    private fun startWakeWordLoop() {
        if (wakeLoopJob?.isActive == true) return
        val container = (application as UltronApplication).container

        wakeLoopJob = serviceScope.launch(Dispatchers.IO) {
            val sampleRate = 8000
            val minBuf = AudioRecord.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(1600)
            val shortBuf = ShortArray(640) // 80ms frames at 8kHz (minimal CPU/RAM)

            while (isActive) {
                val state = container.orchestrator.assistantState.value
                if (state == AssistantState.LISTENING ||
                    state == AssistantState.SPEAKING ||
                    state == AssistantState.THINKING ||
                    isCheckingWakePhrase
                ) {
                    delay(350L)
                    continue
                }

                if (ContextCompat.checkSelfPermission(
                        this@UltronForegroundService,
                        Manifest.permission.RECORD_AUDIO
                    ) != PackageManager.PERMISSION_GRANTED
                ) {
                    delay(1000L)
                    continue
                }

                var recorder: AudioRecord? = null
                try {
                    val activeRecorder = AudioRecord(
                        MediaRecorder.AudioSource.VOICE_RECOGNITION,
                        sampleRate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT,
                        minBuf
                    )
                    recorder = activeRecorder
                    if (activeRecorder.state != AudioRecord.STATE_INITIALIZED) {
                        activeRecorder.release()
                        recorder = null
                        delay(1000L)
                        continue
                    }
                    activeRecorder.startRecording()

                    var speechFrames = 0
                    while (isActive &&
                        !isCheckingWakePhrase &&
                        container.orchestrator.assistantState.value == AssistantState.WAKE_STANDBY
                    ) {
                        val read = activeRecorder.read(shortBuf, 0, shortBuf.size)
                        if (read > 0) {
                            val rms = computeRms(shortBuf, read)
                            if (rms > WAKE_RMS_THRESHOLD) {
                                speechFrames++
                                if (speechFrames >= 2) {
                                    // Speech activity detected locally — run single SpeechRecognizer wake check
                                    activeRecorder.stop()
                                    activeRecorder.release()
                                    recorder = null
                                    triggerLocalWakePhraseCheck(container.settingsRepository.current().languageCode)
                                    break
                                }
                            } else {
                                speechFrames = (speechFrames - 1).coerceAtLeast(0)
                            }
                        }
                    }
                } catch (_: Exception) {
                    delay(1200L)
                } finally {
                    recorder?.let {
                        runCatching {
                            if (it.recordingState == AudioRecord.RECORDSTATE_RECORDING) it.stop()
                        }
                        runCatching { it.release() }
                    }
                }
                delay(250L)
            }
        }
    }

    private fun triggerLocalWakePhraseCheck(languageTag: String) {
        isCheckingWakePhrase = true
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(this)) {
                isCheckingWakePhrase = false
                return@post
            }
            cleanupRecognizer()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    cleanupRecognizer()
                    isCheckingWakePhrase = false
                }

                override fun onResults(results: Bundle?) {
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    cleanupRecognizer()
                    val matchedText = matches.firstOrNull { DeviceCommandParser.containsWakeWord(it) }
                    if (matchedText != null) {
                        playAckTone()
                        val trailing = DeviceCommandParser.stripWakeWord(matchedText)
                        val container = (application as UltronApplication).container
                        container.orchestrator.onWakeWordDetected(trailing.takeIf { it.isNotBlank() })
                    }
                    isCheckingWakePhrase = false
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (DeviceCommandParser.containsWakeWord(partial) && partial.length <= 16) {
                        // Early wake word match when user says just "Ultron"
                        cleanupRecognizer()
                        playAckTone()
                        val container = (application as UltronApplication).container
                        container.orchestrator.onWakeWordDetected(null)
                        isCheckingWakePhrase = false
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            runCatching { recognizer.startListening(intent) }.onFailure {
                cleanupRecognizer()
                isCheckingWakePhrase = false
            }
        }
    }

    private fun playAckTone() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
            tone.startTone(ToneGenerator.TONE_PROP_ACK, 130)
            mainHandler.postDelayed({ runCatching { tone.release() } }, 200L)
        }
    }

    private fun cleanupRecognizer() {
        speechRecognizer?.let { rec ->
            runCatching { rec.cancel() }
            runCatching { rec.destroy() }
        }
        speechRecognizer = null
    }

    private fun stopServiceGracefully() {
        isCleanShutdown = true
        wakeLoopJob?.cancel()
        mainHandler.post { cleanupRecognizer() }
        val container = (application as UltronApplication).container
        serviceScope.launch {
            container.settingsRepository.setWakeWordEnabled(false)
            container.settingsRepository.setBackgroundServiceEnabled(false)
            container.settingsRepository.setUnexpectedServiceStop(false)
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        super.onTaskRemoved(rootIntent)
        // Keep foreground service running if user enabled background listening and OS permits
    }

    override fun onDestroy() {
        _isServiceRunning.value = false
        wakeLoopJob?.cancel()
        cleanupRecognizer()
        val container = (application as UltronApplication).container
        if (!isCleanShutdown) {
            // Leave unexpectedServiceStop = true so UI informs user if Android/ColorOS killed it
            serviceScope.launch {
                container.settingsRepository.setBackgroundServiceEnabled(false)
            }
        }
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun computeRms(buffer: ShortArray, read: Int): Double {
        var sum = 0.0
        for (i in 0 until read) {
            val s = buffer[i].toDouble()
            sum += s * s
        }
        return sqrt(sum / read.coerceAtLeast(1))
    }

    companion object {
        const val CHANNEL_ID = "ultron_wake_channel"
        const val NOTIFICATION_ID = 4101
        const val ACTION_STOP = "com.ultron.assistant.ACTION_STOP_WAKE"
        const val ACTION_TALK_NOW = "com.ultron.assistant.ACTION_TALK_NOW"
        private const val WAKE_RMS_THRESHOLD = 1400.0

        private val _isServiceRunning = MutableStateFlow(false)
        val isServiceRunning: StateFlow<Boolean> = _isServiceRunning.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, UltronForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, UltronForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
