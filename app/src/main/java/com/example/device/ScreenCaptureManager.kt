package com.example.device

import android.content.Context
import android.content.Intent
import android.os.Build
import com.example.service.ScreenCaptureService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class ScreenCaptureManager(private val context: Context) {

    private val _isRecording = MutableStateFlow(false)
    val isRecording: StateFlow<Boolean> = _isRecording.asStateFlow()

    private val _lastCaptureStatus = MutableStateFlow<String?>(null)
    val lastCaptureStatus: StateFlow<String?> = _lastCaptureStatus.asStateFlow()

    fun onRecordingStateChanged(active: Boolean, statusMessage: String? = null) {
        _isRecording.value = active
        if (statusMessage != null) {
            _lastCaptureStatus.value = statusMessage
        }
    }

    fun clearStatus() {
        _lastCaptureStatus.value = null
    }

    fun startScreenshotWithConsent(resultCode: Int, data: Intent) {
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_SCREENSHOT
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
        }
        startForegroundCompat(intent)
    }

    fun startRecordingWithConsent(resultCode: Int, data: Intent) {
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_START_RECORDING
            putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
            putExtra(ScreenCaptureService.EXTRA_RESULT_DATA, data)
        }
        startForegroundCompat(intent)
    }

    fun stopRecording() {
        val intent = Intent(context, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP_RECORDING
        }
        context.startService(intent)
    }

    private fun startForegroundCompat(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(intent)
        } else {
            context.startService(intent)
        }
    }
}
