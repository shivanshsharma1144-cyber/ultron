package com.example.ui

import android.app.Application
import android.content.Context
import android.media.AudioManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.UltronApplication
import com.example.ai.AssistantState
import com.example.ai.GeminiConnectionState
import com.example.data.local.ApiKeyEntry
import com.example.data.local.ChatMessageEntity
import com.example.data.local.UltronSettings
import com.example.device.ScreenCaptureEvent
import com.example.service.UltronForegroundService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class KeyActionFeedback(
    val message: String,
    val isError: Boolean
)

class UltronViewModel(application: Application) : AndroidViewModel(application) {

    private val container = (application as UltronApplication).container
    private val settingsRepo = container.settingsRepository
    private val keyVault = container.apiKeyVault
    private val conversationRepo = container.conversationRepository
    private val orchestrator = container.orchestrator
    private val restClient = container.geminiRestClient
    private val screenCaptureManager = container.screenCaptureManager

    val settings: StateFlow<UltronSettings> = settingsRepo.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UltronSettings())

    val apiKeys: StateFlow<List<ApiKeyEntry>> = keyVault.keyEntries
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val messages: StateFlow<List<ChatMessageEntity>> = conversationRepo.activeMessages
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val sessionSummary: StateFlow<String> = combine(
        conversationRepo.activeSessionMeta
    ) { arr -> arr[0]?.summaryText.orEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), "")

    val assistantState: StateFlow<AssistantState> = orchestrator.assistantState
    val connectionState: StateFlow<GeminiConnectionState> = orchestrator.connectionState
    val livePartialTranscript: StateFlow<String> = orchestrator.livePartialTranscript
    val statusBanner: StateFlow<String?> = orchestrator.statusBannerMessage
    val micAmplitude: StateFlow<Float> = orchestrator.micAmplitude

    val isWakeServiceRunning: StateFlow<Boolean> = UltronForegroundService.isServiceRunning
    val isRecordingScreen: StateFlow<Boolean> = screenCaptureManager.isRecording
    val captureStatus: StateFlow<String?> = screenCaptureManager.lastCaptureStatus
    val captureEvents: SharedFlow<ScreenCaptureEvent> = container.deviceCommandExecutor.captureEvents

    private val _keyFeedback = MutableStateFlow<KeyActionFeedback?>(null)
    val keyFeedback: StateFlow<KeyActionFeedback?> = _keyFeedback.asStateFlow()

    private val _testingKeyId = MutableStateFlow<String?>(null)
    val testingKeyId: StateFlow<String?> = _testingKeyId.asStateFlow()

    fun onMicButtonPressed() {
        orchestrator.onMicButtonPressed()
    }

    fun onStopListening() {
        orchestrator.stopVoiceSession()
    }

    fun onStopSpeaking() {
        orchestrator.stopSpeaking()
    }

    fun onListenAgain() {
        orchestrator.listenAgain()
    }

    fun onSendMessage(text: String) {
        orchestrator.sendTypedMessage(text)
    }

    fun dismissStatusBanner() {
        orchestrator.dismissStatusBanner()
    }

    fun clearCaptureStatus() {
        screenCaptureManager.clearStatus()
    }

    fun onStopScreenRecording() {
        screenCaptureManager.stopRecording()
    }

    fun onClearConversation() {
        viewModelScope.launch {
            conversationRepo.clearCurrentConversation()
        }
    }

    fun onStartFreshSession() {
        viewModelScope.launch {
            orchestrator.stopVoiceSession()
            conversationRepo.startFreshSession()
        }
    }

    fun onToggleWakeWord(enabled: Boolean, hasMicPermission: Boolean) {
        viewModelScope.launch {
            if (enabled && !hasMicPermission) {
                return@launch
            }
            settingsRepo.setWakeWordEnabled(enabled)
            val appCtx = getApplication<Application>()
            if (enabled) {
                UltronForegroundService.start(appCtx)
            } else {
                UltronForegroundService.stop(appCtx)
            }
        }
    }

    fun dismissUnexpectedStopNotice() {
        viewModelScope.launch {
            settingsRepo.setUnexpectedServiceStop(false)
        }
    }

    fun addApiKey(label: String, rawKey: String) {
        viewModelScope.launch {
            val res = keyVault.addKey(label, rawKey)
            res.onSuccess { entry ->
                _keyFeedback.value = KeyActionFeedback("Added ${entry.label} (${entry.maskedPreview}) securely to Keystore.", false)
            }.onFailure { err ->
                _keyFeedback.value = KeyActionFeedback(err.message ?: "Could not save key.", true)
            }
        }
    }

    fun testApiKey(entry: ApiKeyEntry) {
        viewModelScope.launch {
            _testingKeyId.value = entry.id
            val secret = keyVault.getKeySecretById(entry.id)
            if (secret == null) {
                _keyFeedback.value = KeyActionFeedback("Could not decrypt key.", true)
                _testingKeyId.value = null
                return@launch
            }
            val (ok, statusLabel) = restClient.validateKey(secret, settings.value.textModelId)
            keyVault.updateKeyStatus(entry.id, statusLabel)
            _keyFeedback.value = KeyActionFeedback(
                "${entry.label}: $statusLabel",
                isError = !ok
            )
            _testingKeyId.value = null
        }
    }

    fun setActiveKey(id: String) {
        viewModelScope.launch { keyVault.setActiveKey(id) }
    }

    fun toggleKeyEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { keyVault.toggleKeyEnabled(id, enabled) }
    }

    fun deleteKey(id: String) {
        viewModelScope.launch {
            keyVault.deleteKey(id)
            _keyFeedback.value = KeyActionFeedback("API key removed.", false)
        }
    }

    fun clearKeyFeedback() {
        _keyFeedback.value = null
    }

    fun setUseLiveApi(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setUseLiveApi(enabled) }
    }

    fun setLiveModelId(id: String) {
        viewModelScope.launch { settingsRepo.setLiveModelId(id) }
    }

    fun setTextModelId(id: String) {
        viewModelScope.launch { settingsRepo.setTextModelId(id) }
    }

    fun setVoiceName(voice: String) {
        viewModelScope.launch { settingsRepo.setVoiceName(voice) }
    }

    fun setLanguageCode(lang: String) {
        viewModelScope.launch { settingsRepo.setLanguageCode(lang) }
    }

    fun setLowMemoryMode(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setLowMemoryMode(enabled) }
    }

    fun setContextLength(length: Int) {
        viewModelScope.launch { settingsRepo.setContextLength(length) }
    }

    fun setAutoFailoverKeys(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setAutoFailoverKeys(enabled) }
    }

    fun setPreferBluetoothAudio(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setPreferBluetoothAudio(enabled) }
    }

    fun setProxyConfig(enabled: Boolean, url: String) {
        viewModelScope.launch { settingsRepo.setProxyConfig(enabled, url) }
    }

    fun getDeviceRamSummary(): String {
        val am = getApplication<Application>().getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
            ?: return "Unknown RAM"
        val info = android.app.ActivityManager.MemoryInfo()
        am.getMemoryInfo(info)
        val totalGb = info.totalMem / (1024.0 * 1024.0 * 1024.0)
        val availMb = info.availMem / (1024L * 1024L)
        return String.format("%.1f GB Total • %d MB Free", totalGb, availMb)
    }

    fun getMediaVolumePercent(): Int {
        val am = getApplication<Application>().getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return ((am.getStreamVolume(AudioManager.STREAM_MUSIC) * 100f) / max).toInt()
    }
}
