package com.example.ai

import com.example.audio.AudioRoutingController
import com.example.audio.LiveAudioEngine
import com.example.audio.SpeechController
import com.example.data.local.ApiKeyVault
import com.example.data.local.ConversationRepository
import com.example.data.local.MessageSender
import com.example.data.local.SettingsRepository
import com.example.device.DeviceCommandExecutor
import com.example.device.DeviceCommandParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import org.json.JSONObject

class AssistantOrchestrator(
    private val settingsRepository: SettingsRepository,
    private val apiKeyVault: ApiKeyVault,
    private val conversationRepository: ConversationRepository,
    private val deviceCommandExecutor: DeviceCommandExecutor,
    private val audioRoutingController: AudioRoutingController,
    private val liveAudioEngine: LiveAudioEngine,
    private val speechController: SpeechController,
    private val liveClient: GeminiLiveClient,
    private val restClient: GeminiRestClient
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val _assistantState = MutableStateFlow(AssistantState.IDLE)
    val assistantState: StateFlow<AssistantState> = _assistantState.asStateFlow()

    private val _connectionState = MutableStateFlow(GeminiConnectionState.DISCONNECTED)
    val connectionState: StateFlow<GeminiConnectionState> = _connectionState.asStateFlow()

    private val _livePartialTranscript = MutableStateFlow("")
    val livePartialTranscript: StateFlow<String> = _livePartialTranscript.asStateFlow()

    private val _statusBannerMessage = MutableStateFlow<String?>(null)
    val statusBannerMessage: StateFlow<String?> = _statusBannerMessage.asStateFlow()

    private var activeUserTranscriptId: Long? = null
    private var activeUltronTranscriptId: Long? = null
    private val currentUserBuffer = StringBuilder()
    private val currentUltronBuffer = StringBuilder()
    private var fallbackTimeoutJob: Job? = null
    private var returnToWakeAfterTurn = false

    val micAmplitude: StateFlow<Float> = liveAudioEngine.micAmplitude

    init {
        scope.launch {
            combine(
                apiKeyVault.keyEntries,
                settingsRepository.settingsFlow
            ) { keys, settings ->
                Pair(keys, settings)
            }.collect { (keys, settings) ->
                val hasActiveKey = keys.any { it.isEnabled }
                if (!hasActiveKey && !settings.useBackendProxy) {
                    _connectionState.value = GeminiConnectionState.NO_KEY
                } else if (_connectionState.value == GeminiConnectionState.NO_KEY) {
                    _connectionState.value = GeminiConnectionState.DISCONNECTED
                }
                if (_assistantState.value == AssistantState.IDLE && settings.wakeWordEnabled) {
                    _assistantState.value = AssistantState.WAKE_STANDBY
                } else if (_assistantState.value == AssistantState.WAKE_STANDBY && !settings.wakeWordEnabled) {
                    _assistantState.value = AssistantState.IDLE
                }
            }
        }
    }

    fun dismissStatusBanner() {
        _statusBannerMessage.value = null
    }

    fun onWakeWordDetected(trailingCommand: String?) {
        scope.launch {
            if (!trailingCommand.isNullOrBlank()) {
                returnToWakeAfterTurn = true
                handleUserTextOrCommand(trailingCommand, speakReply = true)
            } else {
                returnToWakeAfterTurn = true
                startVoiceListening(fromWakeWord = true)
            }
        }
    }

    fun onMicButtonPressed() {
        scope.launch {
            when (_assistantState.value) {
                AssistantState.LISTENING -> stopVoiceSession()
                AssistantState.SPEAKING -> {
                    stopSpeaking()
                    startVoiceListening(fromWakeWord = false)
                }
                else -> {
                    returnToWakeAfterTurn = settingsRepository.current().wakeWordEnabled
                    startVoiceListening(fromWakeWord = false)
                }
            }
        }
    }

    fun listenAgain() {
        scope.launch {
            stopSpeaking()
            returnToWakeAfterTurn = settingsRepository.current().wakeWordEnabled
            startVoiceListening(fromWakeWord = false)
        }
    }

    fun stopSpeaking() {
        audioRoutingController.stopAllAudioPlayback()
        speechController.stopSpeaking()
        liveAudioEngine.interruptPlayback()
        scope.launch {
            val wakeOn = settingsRepository.current().wakeWordEnabled
            _assistantState.value = if (wakeOn) AssistantState.WAKE_STANDBY else AssistantState.IDLE
        }
    }

    fun stopVoiceSession() {
        fallbackTimeoutJob?.cancel()
        liveAudioEngine.releaseAll()
        speechController.stopSingleSpeechRecognition()
        speechController.stopSpeaking()
        liveClient.disconnect()
        _livePartialTranscript.value = ""
        resetLiveTranscriptBuffers()
        scope.launch {
            val settings = settingsRepository.current()
            _assistantState.value = if (settings.wakeWordEnabled) AssistantState.WAKE_STANDBY else AssistantState.IDLE
            val hasKey = apiKeyVault.getActiveKeySecret() != null || settings.useBackendProxy
            _connectionState.value = if (hasKey) GeminiConnectionState.DISCONNECTED else GeminiConnectionState.NO_KEY
        }
    }

    fun sendTypedMessage(rawText: String) {
        val text = rawText.trim()
        if (text.isBlank()) return
        scope.launch {
            returnToWakeAfterTurn = settingsRepository.current().wakeWordEnabled
            handleUserTextOrCommand(text, speakReply = false)
        }
    }

    private suspend fun startVoiceListening(fromWakeWord: Boolean) {
        audioRoutingController.stopAllAudioPlayback()
        val settings = settingsRepository.current()
        val keyPair = apiKeyVault.getActiveKeySecret()
        val canUseProxy = settings.useBackendProxy && settings.backendProxyUrl.isNotBlank()

        if (keyPair == null && !canUseProxy) {
            _connectionState.value = GeminiConnectionState.NO_KEY
            // Still allow local device commands via Android SpeechRecognizer even without an API key!
            startClassicSpeechTurn(
                languageTag = settings.languageCode,
                hasApiKey = false
            )
            return
        }

        if (settings.useLiveApi) {
            startGeminiLiveSession(
                apiKey = keyPair?.second,
                keyId = keyPair?.first,
                proxyUrl = if (canUseProxy) settings.backendProxyUrl else null,
                modelId = settings.liveModelId,
                voiceName = settings.voiceName,
                preferBluetooth = settings.preferBluetoothAudio,
                fromWakeWord = fromWakeWord
            )
        } else {
            startClassicSpeechTurn(
                languageTag = settings.languageCode,
                hasApiKey = true
            )
        }
    }

    private suspend fun startGeminiLiveSession(
        apiKey: String?,
        keyId: String?,
        proxyUrl: String?,
        modelId: String,
        voiceName: String,
        preferBluetooth: Boolean,
        fromWakeWord: Boolean
    ) {
        _connectionState.value = GeminiConnectionState.CONNECTING
        _assistantState.value = AssistantState.LISTENING
        _livePartialTranscript.value = if (fromWakeWord) "Wake word detected — listening…" else "Connecting to Gemini Live…"
        resetLiveTranscriptBuffers()

        val settings = settingsRepository.current()
        val (summary, recentHistory) = conversationRepository.getContextWindow(settings.contextLength)

        // If Live WebSocket stalls on setup for >6s, fall back cleanly to classic STT + REST
        fallbackTimeoutJob?.cancel()
        fallbackTimeoutJob = scope.launch {
            delay(6500L)
            if (_connectionState.value == GeminiConnectionState.CONNECTING) {
                liveClient.disconnect()
                _statusBannerMessage.value = "Gemini Live handshake timed out. Switched to Voice Turn (STT + Gemini REST)."
                startClassicSpeechTurn(settings.languageCode, hasApiKey = true)
            }
        }

        liveClient.connect(
            apiKey = apiKey,
            proxyUrl = proxyUrl,
            modelId = modelId,
            voiceName = voiceName,
            summaryContext = summary,
            recentHistory = recentHistory,
            callbacks = object : GeminiLiveCallbacks {
                override fun onSetupComplete() {
                    scope.launch {
                        fallbackTimeoutJob?.cancel()
                        _connectionState.value = GeminiConnectionState.LIVE_CONNECTED
                        _assistantState.value = AssistantState.LISTENING
                        _livePartialTranscript.value = "Live — speak naturally"
                        if (keyId != null) apiKeyVault.updateKeyStatus(keyId, "Live Ready")

                        val startedMic = liveAudioEngine.startMicStream(scope) { pcmChunk ->
                            liveClient.sendPcmAudioChunk(pcmChunk)
                        }
                        if (!startedMic) {
                            liveClient.disconnect()
                            _statusBannerMessage.value = "Microphone hardware busy. Trying system speech recognizer."
                            startClassicSpeechTurn(settings.languageCode, hasApiKey = true)
                        }
                    }
                }

                override fun onInputTranscript(text: String) {
                    scope.launch {
                        currentUserBuffer.append(text)
                        val combined = currentUserBuffer.toString().trim()
                        _livePartialTranscript.value = combined
                        if (activeUserTranscriptId == null) {
                            activeUserTranscriptId = conversationRepository.addMessage(MessageSender.USER, combined)
                        } else {
                            conversationRepository.updateMessageText(activeUserTranscriptId!!, combined)
                        }
                    }
                }

                override fun onOutputTranscript(text: String) {
                    scope.launch {
                        currentUltronBuffer.append(text)
                        val combined = currentUltronBuffer.toString().trim()
                        if (activeUltronTranscriptId == null) {
                            activeUltronTranscriptId = conversationRepository.addMessage(MessageSender.ULTRON, combined)
                        } else {
                            conversationRepository.updateMessageText(activeUltronTranscriptId!!, combined)
                        }
                    }
                }

                override fun onAudioChunk(pcm24kBytes: ByteArray) {
                    scope.launch {
                        if (_assistantState.value != AssistantState.SPEAKING) {
                            _assistantState.value = AssistantState.SPEAKING
                        }
                        liveAudioEngine.writePlaybackPcm(pcm24kBytes, preferBluetooth)
                    }
                }

                override fun onInterrupted() {
                    scope.launch {
                        liveAudioEngine.interruptPlayback()
                        _assistantState.value = AssistantState.LISTENING
                        resetLiveTranscriptBuffers()
                    }
                }

                override fun onTurnComplete() {
                    scope.launch {
                        liveAudioEngine.markTurnPlaybackFinished()
                        resetLiveTranscriptBuffers()
                        _livePartialTranscript.value = ""
                        compactContextIfNeeded()
                        _assistantState.value = if (liveClient.isConnected()) {
                            AssistantState.LISTENING
                        } else if (returnToWakeAfterTurn) {
                            AssistantState.WAKE_STANDBY
                        } else {
                            AssistantState.IDLE
                        }
                    }
                }

                override fun onToolCall(callId: String, name: String, args: JSONObject) {
                    scope.launch {
                        if (name == "execute_device_command") {
                            val cmd = DeviceCommandParser.fromToolCallArgs(args)
                            if (cmd != null) {
                                val res = deviceCommandExecutor.execute(cmd)
                                conversationRepository.addMessage(
                                    MessageSender.SYSTEM_ACTION,
                                    res.message,
                                    actionSummary = if (res.success) "Executed" else "Restricted"
                                )
                                liveClient.sendToolResponse(callId, name, res.message, res.success)
                            } else {
                                liveClient.sendToolResponse(callId, name, "Unrecognized device command.", false)
                            }
                        }
                    }
                }

                override fun onError(code: Int, message: String) {
                    scope.launch {
                        fallbackTimeoutJob?.cancel()
                        liveAudioEngine.stopMicStream()
                        val isAuth = code == 401 || code == 403 || code == 1008
                        val isRate = code == 429
                        if (keyId != null) {
                            when {
                                isRate -> apiKeyVault.updateKeyStatus(keyId, "Rate Limited")
                                isAuth -> apiKeyVault.updateKeyStatus(keyId, "Rejected ($code)")
                            }
                        }
                        _connectionState.value = when {
                            isRate -> GeminiConnectionState.RATE_LIMITED
                            isAuth -> GeminiConnectionState.AUTH_ERROR
                            else -> GeminiConnectionState.NETWORK_ERROR
                        }
                        _statusBannerMessage.value = "Live API unavailable: $message. Using Voice Turn fallback."
                        startClassicSpeechTurn(settings.languageCode, hasApiKey = true)
                    }
                }

                override fun onClosed(reason: String) {
                    scope.launch {
                        liveAudioEngine.stopMicStream()
                        _livePartialTranscript.value = ""
                        _assistantState.value = if (settingsRepository.current().wakeWordEnabled) {
                            AssistantState.WAKE_STANDBY
                        } else {
                            AssistantState.IDLE
                        }
                    }
                }
            }
        )
    }

    private fun startClassicSpeechTurn(languageTag: String, hasApiKey: Boolean) {
        _assistantState.value = AssistantState.LISTENING
        _livePartialTranscript.value = "Listening ($languageTag)…"
        speechController.startSingleSpeechRecognition(
            languageTag = languageTag,
            onPartial = { partial ->
                _livePartialTranscript.value = partial
            },
            onResult = { recognized ->
                _livePartialTranscript.value = ""
                scope.launch {
                    if (!hasApiKey) {
                        val localCmd = DeviceCommandParser.parseLocal(recognized)
                        conversationRepository.addMessage(MessageSender.USER, recognized)
                        if (localCmd != null) {
                            val res = deviceCommandExecutor.execute(localCmd)
                            conversationRepository.addMessage(MessageSender.SYSTEM_ACTION, res.message)
                            speakClassicReply(res.message)
                        } else {
                            val msg = "No Gemini API key configured. Add a key in Settings to ask AI questions; device commands still work offline."
                            conversationRepository.addMessage(MessageSender.ULTRON, msg)
                            speakClassicReply(msg)
                        }
                    } else {
                        handleUserTextOrCommand(recognized, speakReply = true)
                    }
                }
            },
            onError = { errMsg ->
                _livePartialTranscript.value = ""
                scope.launch {
                    _statusBannerMessage.value = errMsg
                    _assistantState.value = if (settingsRepository.current().wakeWordEnabled) {
                        AssistantState.WAKE_STANDBY
                    } else {
                        AssistantState.IDLE
                    }
                }
            }
        )
    }

    private suspend fun handleUserTextOrCommand(rawInput: String, speakReply: Boolean) {
        val cleaned = DeviceCommandParser.stripWakeWord(rawInput).ifBlank { rawInput.trim() }
        conversationRepository.addMessage(MessageSender.USER, rawInput)

        // 1. Fast local Android device command check (works offline + zero latency on Realme C11)
        val localCommand = DeviceCommandParser.parseLocal(cleaned)
        if (localCommand != null) {
            val result = deviceCommandExecutor.execute(localCommand)
            conversationRepository.addMessage(
                sender = MessageSender.SYSTEM_ACTION,
                text = result.message,
                actionSummary = if (result.success) "Device Action" else "Notice"
            )
            if (speakReply) {
                speakClassicReply(result.message)
            } else {
                _assistantState.value = if (returnToWakeAfterTurn) AssistantState.WAKE_STANDBY else AssistantState.IDLE
            }
            return
        }

        // 2. If Live WebSocket is already connected, send over live channel
        if (liveClient.isConnected()) {
            _assistantState.value = AssistantState.THINKING
            liveClient.sendTextTurn(cleaned)
            return
        }

        // 3. Otherwise call Gemini REST API with automatic key failover
        val settings = settingsRepository.current()
        val canUseProxy = settings.useBackendProxy && settings.backendProxyUrl.isNotBlank()
        var keyPair = apiKeyVault.getActiveKeySecret()

        if (keyPair == null && !canUseProxy) {
            _connectionState.value = GeminiConnectionState.NO_KEY
            val msg = "Configure a Gemini API key in Settings to unlock AI conversations. Local device controls like volume, brightness, YouTube, and Bluetooth work anytime."
            conversationRepository.addMessage(MessageSender.ULTRON, msg)
            if (speakReply) speakClassicReply(msg)
            return
        }

        _assistantState.value = AssistantState.THINKING
        _connectionState.value = GeminiConnectionState.CONNECTING

        val (summary, recent) = conversationRepository.getContextWindow(settings.contextLength)
        var result = restClient.generateReply(
            apiKey = keyPair?.second,
            proxyUrl = if (canUseProxy) settings.backendProxyUrl else null,
            modelId = settings.textModelId,
            summaryContext = summary,
            history = recent,
            userMessage = cleaned
        )

        // Auto-failover to backup key on HTTP 429 rate limit
        if (result is RestResponse.Failure && result.isRateLimit && settings.autoFailoverKeys && keyPair != null) {
            apiKeyVault.updateKeyStatus(keyPair.first, "Rate Limited")
            val nextPair = apiKeyVault.rotateToNextEnabledKey(keyPair.first)
            if (nextPair != null) {
                keyPair = nextPair
                result = restClient.generateReply(
                    apiKey = nextPair.second,
                    proxyUrl = if (canUseProxy) settings.backendProxyUrl else null,
                    modelId = settings.textModelId,
                    summaryContext = summary,
                    history = recent,
                    userMessage = cleaned
                )
            }
        }

        when (result) {
            is RestResponse.Success -> {
                _connectionState.value = GeminiConnectionState.REST_READY
                if (keyPair != null) apiKeyVault.updateKeyStatus(keyPair.first, "Verified")

                var finalReply = result.text
                if (result.command != null) {
                    val cmdRes = deviceCommandExecutor.execute(result.command)
                    conversationRepository.addMessage(
                        MessageSender.SYSTEM_ACTION,
                        cmdRes.message,
                        actionSummary = if (cmdRes.success) "Device Action" else "Notice"
                    )
                    if (finalReply.isBlank()) {
                        finalReply = cmdRes.message
                    }
                }
                if (finalReply.isNotBlank()) {
                    conversationRepository.addMessage(MessageSender.ULTRON, finalReply)
                    if (speakReply) {
                        speakClassicReply(finalReply)
                    } else {
                        _assistantState.value = if (returnToWakeAfterTurn) AssistantState.WAKE_STANDBY else AssistantState.IDLE
                    }
                } else {
                    _assistantState.value = if (returnToWakeAfterTurn) AssistantState.WAKE_STANDBY else AssistantState.IDLE
                }
                compactContextIfNeeded()
            }

            is RestResponse.Failure -> {
                if (keyPair != null) {
                    when {
                        result.isRateLimit -> apiKeyVault.updateKeyStatus(keyPair.first, "Rate Limited")
                        result.isAuthError -> apiKeyVault.updateKeyStatus(keyPair.first, "Invalid Key")
                    }
                }
                _connectionState.value = when {
                    result.isRateLimit -> GeminiConnectionState.RATE_LIMITED
                    result.isAuthError -> GeminiConnectionState.AUTH_ERROR
                    result.isNetworkError -> GeminiConnectionState.NETWORK_ERROR
                    else -> GeminiConnectionState.DISCONNECTED
                }
                conversationRepository.addMessage(MessageSender.ULTRON, result.message)
                _statusBannerMessage.value = result.message
                if (speakReply) {
                    speakClassicReply(result.message)
                } else {
                    _assistantState.value = if (returnToWakeAfterTurn) AssistantState.WAKE_STANDBY else AssistantState.IDLE
                }
            }
        }
    }

    private suspend fun speakClassicReply(text: String) {
        val settings = settingsRepository.current()
        _assistantState.value = AssistantState.SPEAKING
        speechController.speak(
            text = text,
            languageTag = settings.languageCode,
            preferBluetooth = settings.preferBluetoothAudio
        )
        // Monitor TTS completion to return smoothly to IDLE / WAKE_STANDBY
        scope.launch {
            delay(350L)
            while (speechController.isSpeaking.value) {
                delay(200L)
            }
            if (_assistantState.value == AssistantState.SPEAKING) {
                _assistantState.value = if (settingsRepository.current().wakeWordEnabled) {
                    AssistantState.WAKE_STANDBY
                } else {
                    AssistantState.IDLE
                }
            }
        }
    }

    private suspend fun compactContextIfNeeded() {
        val settings = settingsRepository.current()
        val overflow = conversationRepository.getOverflowBatchForSummary(settings.contextLength)
        if (overflow.isEmpty()) return

        val priorSummary = conversationRepository.getExistingSummary()
        val canUseProxy = settings.useBackendProxy && settings.backendProxyUrl.isNotBlank()
        val keyPair = apiKeyVault.getActiveKeySecret()

        val aiSummary = if (keyPair != null || canUseProxy) {
            restClient.summarizeHistory(
                apiKey = keyPair?.second,
                proxyUrl = if (canUseProxy) settings.backendProxyUrl else null,
                modelId = settings.textModelId,
                previousSummary = priorSummary,
                messagesToSummarize = overflow
            )
        } else null

        val finalSummary = aiSummary ?: buildFallbackLocalSummary(priorSummary, overflow)
        conversationRepository.commitSummary(overflow, finalSummary)
    }

    private fun buildFallbackLocalSummary(
        prior: String,
        overflow: List<com.example.data.local.ChatMessageEntity>
    ): String {
        val recentLines = overflow.takeLast(4).joinToString(" | ") {
            val who = if (it.sender == MessageSender.USER.name) "User" else "Ultron"
            "$who: ${it.text.take(70)}"
        }
        return if (prior.isBlank()) recentLines else "$prior\n$recentLines".takeLast(600)
    }

    private fun resetLiveTranscriptBuffers() {
        activeUserTranscriptId = null
        activeUltronTranscriptId = null
        currentUserBuffer.clear()
        currentUltronBuffer.clear()
    }
}
