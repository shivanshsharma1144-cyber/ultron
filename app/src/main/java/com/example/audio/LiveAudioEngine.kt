package com.example.audio

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.sqrt

/**
 * Lightweight 16kHz PCM capture and 24kHz PCM playback engine for Gemini Live API.
 * Strictly releases native audio buffers when idle to preserve RAM on 2GB devices.
 */
class LiveAudioEngine(
    private val audioRoutingController: AudioRoutingController
) {
    private val _micAmplitude = MutableStateFlow(0f)
    val micAmplitude: StateFlow<Float> = _micAmplitude.asStateFlow()

    private val _isPlayingAudio = MutableStateFlow(false)
    val isPlayingAudio: StateFlow<Boolean> = _isPlayingAudio.asStateFlow()

    private var recordJob: Job? = null
    private var audioRecord: AudioRecord? = null
    private var echoCanceler: AcousticEchoCanceler? = null

    private val trackLock = Any()
    private var audioTrack: AudioTrack? = null

    init {
        audioRoutingController.registerInterruptHook { interruptPlayback() }
    }

    @SuppressLint("MissingPermission")
    fun startMicStream(
        scope: CoroutineScope,
        onPcmChunk: (ByteArray) -> Unit
    ): Boolean {
        stopMicStream()
        val minBuf = AudioRecord.getMinBufferSize(
            INPUT_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(3200)

        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                INPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
        } catch (_: Exception) {
            return false
        }

        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            return false
        }

        if (AcousticEchoCanceler.isAvailable()) {
            echoCanceler = runCatching {
                AcousticEchoCanceler.create(recorder.audioSessionId)?.apply { enabled = true }
            }.getOrNull()
        }

        audioRecord = recorder
        recorder.startRecording()

        recordJob = scope.launch(Dispatchers.IO) {
            // 100ms chunks at 16kHz mono 16-bit = 3200 bytes
            val chunkBuffer = ByteArray(3200)
            while (isActive && recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                val read = recorder.read(chunkBuffer, 0, chunkBuffer.size)
                if (read > 0) {
                    val copy = chunkBuffer.copyOf(read)
                    _micAmplitude.value = computeNormalizedRms(copy, read)
                    onPcmChunk(copy)
                }
            }
            _micAmplitude.value = 0f
        }
        return true
    }

    fun stopMicStream() {
        recordJob?.cancel()
        recordJob = null
        echoCanceler?.release()
        echoCanceler = null
        audioRecord?.let { rec ->
            runCatching {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
            }
            runCatching { rec.release() }
        }
        audioRecord = null
        _micAmplitude.value = 0f
    }

    fun preparePlayback(preferBluetooth: Boolean) {
        synchronized(trackLock) {
            if (audioTrack != null) return
            audioRoutingController.requestSpeechFocus(preferBluetooth)
            val minBuf = AudioTrack.getMinBufferSize(
                OUTPUT_SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(4800)

            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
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
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(minBuf * 2)
                .build()

            track.play()
            audioTrack = track
        }
    }

    fun writePlaybackPcm(pcm24kBytes: ByteArray, preferBluetooth: Boolean) {
        if (pcm24kBytes.isEmpty()) return
        synchronized(trackLock) {
            if (audioTrack == null) {
                preparePlayback(preferBluetooth)
            }
            val track = audioTrack ?: return
            _isPlayingAudio.value = true
            track.write(pcm24kBytes, 0, pcm24kBytes.size)
        }
    }

    fun interruptPlayback() {
        synchronized(trackLock) {
            audioTrack?.let { track ->
                runCatching {
                    track.pause()
                    track.flush()
                    track.stop()
                }
                runCatching { track.release() }
            }
            audioTrack = null
            _isPlayingAudio.value = false
        }
        audioRoutingController.abandonAudioFocus()
    }

    fun markTurnPlaybackFinished() {
        _isPlayingAudio.value = false
    }

    fun releaseAll() {
        stopMicStream()
        interruptPlayback()
    }

    private fun computeNormalizedRms(bytes: ByteArray, length: Int): Float {
        if (length < 2) return 0f
        var sumSq = 0.0
        var samples = 0
        var i = 0
        while (i + 1 < length) {
            val lo = bytes[i].toInt() and 0xFF
            val hi = bytes[i + 1].toInt()
            val sample = (hi shl 8) or lo
            sumSq += sample * sample.toDouble()
            samples++
            i += 2
        }
        if (samples == 0) return 0f
        val rms = sqrt(sumSq / samples)
        return (rms / 9000.0).toFloat().coerceIn(0f, 1f)
    }

    companion object {
        const val INPUT_SAMPLE_RATE = 16000
        const val OUTPUT_SAMPLE_RATE = 24000
    }
}
