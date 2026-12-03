package com.example.ai

import android.util.Base64
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MessageSender
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

interface GeminiLiveCallbacks {
    fun onSetupComplete()
    fun onInputTranscript(text: String)
    fun onOutputTranscript(text: String)
    fun onAudioChunk(pcm24kBytes: ByteArray)
    fun onInterrupted()
    fun onTurnComplete()
    fun onToolCall(callId: String, name: String, args: JSONObject)
    fun onError(code: Int, message: String)
    fun onClosed(reason: String)
}

/**
 * OkHttp WebSocket client for Gemini Live API (BidiGenerateContent).
 * Ensures only a single WebSocket connection is open at any time.
 */
class GeminiLiveClient(
    private val okHttpClient: OkHttpClient
) {
    private val socketLock = Any()
    private var webSocket: WebSocket? = null
    @Volatile
    private var isSetupDone = false

    fun isConnected(): Boolean = synchronized(socketLock) { webSocket != null && isSetupDone }

    fun connect(
        apiKey: String?,
        proxyUrl: String?,
        modelId: String,
        voiceName: String,
        summaryContext: String,
        recentHistory: List<ChatMessageEntity>,
        callbacks: GeminiLiveCallbacks
    ) {
        disconnect()

        val wsUrl = buildWebSocketUrl(proxyUrl)
        val reqBuilder = Request.Builder().url(wsUrl)
        if (proxyUrl.isNullOrBlank() && !apiKey.isNullOrBlank()) {
            reqBuilder.addHeader("x-goog-api-key", apiKey)
        }

        val liveHttpClient = okHttpClient.newBuilder()
            .pingInterval(20, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .build()

        synchronized(socketLock) {
            isSetupDone = false
            webSocket = liveHttpClient.newWebSocket(reqBuilder.build(), object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    val setupMsg = buildSetupPayload(
                        modelId = modelId,
                        voiceName = voiceName,
                        summaryContext = summaryContext,
                        recentHistory = recentHistory
                    )
                    webSocket.send(setupMsg.toString())
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    handleServerJson(text, callbacks)
                }

                override fun onMessage(webSocket: WebSocket, bytes: okio.ByteString) {
                    handleServerJson(bytes.utf8(), callbacks)
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    val code = response?.code ?: -1
                    synchronized(socketLock) {
                        if (this@GeminiLiveClient.webSocket === webSocket) {
                            this@GeminiLiveClient.webSocket = null
                            isSetupDone = false
                        }
                    }
                    val safeMsg = GeminiCatalog.sanitizeErrorMessage(
                        t.message ?: response?.message ?: "Live WebSocket connection failed."
                    )
                    callbacks.onError(code, safeMsg)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    synchronized(socketLock) {
                        if (this@GeminiLiveClient.webSocket === webSocket) {
                            this@GeminiLiveClient.webSocket = null
                            isSetupDone = false
                        }
                    }
                    if (code != 1000 && code != 1001) {
                        callbacks.onError(code, GeminiCatalog.sanitizeErrorMessage(reason.ifBlank { "Live session closed ($code)" }))
                    } else {
                        callbacks.onClosed(reason)
                    }
                }
            })
        }
    }

    fun sendPcmAudioChunk(pcm16kBytes: ByteArray) {
        val ws = synchronized(socketLock) { if (isSetupDone) webSocket else null } ?: return
        val b64 = Base64.encodeToString(pcm16kBytes, Base64.NO_WRAP)
        val mediaChunk = JSONObject().apply {
            put("mimeType", "audio/pcm;rate=16000")
            put("data", b64)
        }
        val payload = JSONObject().apply {
            put(
                "realtimeInput",
                JSONObject().put("mediaChunks", JSONArray().put(mediaChunk))
            )
        }
        ws.send(payload.toString())
    }

    fun sendTextTurn(text: String) {
        val ws = synchronized(socketLock) { if (isSetupDone) webSocket else null } ?: return
        val turn = JSONObject().apply {
            put("role", "user")
            put("parts", JSONArray().put(JSONObject().put("text", text)))
        }
        val payload = JSONObject().apply {
            put(
                "clientContent",
                JSONObject().apply {
                    put("turns", JSONArray().put(turn))
                    put("turnComplete", true)
                }
            )
        }
        ws.send(payload.toString())
    }

    fun sendToolResponse(callId: String, name: String, resultMessage: String, success: Boolean) {
        val ws = synchronized(socketLock) { if (isSetupDone) webSocket else null } ?: return
        val responseObj = JSONObject().apply {
            put("id", callId)
            put("name", name)
            put(
                "response",
                JSONObject().apply {
                    put("success", success)
                    put("message", resultMessage)
                }
            )
        }
        val payload = JSONObject().apply {
            put(
                "toolResponse",
                JSONObject().put("functionResponses", JSONArray().put(responseObj))
            )
        }
        ws.send(payload.toString())
    }

    fun disconnect() {
        synchronized(socketLock) {
            isSetupDone = false
            webSocket?.let { ws ->
                runCatching { ws.close(1000, "User ended session") }
            }
            webSocket = null
        }
    }

    private fun handleServerJson(raw: String, callbacks: GeminiLiveCallbacks) {
        val root = runCatching { JSONObject(raw) }.getOrNull() ?: return

        if (root.has("setupComplete")) {
            isSetupDone = true
            callbacks.onSetupComplete()
        }

        if (root.has("error")) {
            val err = root.optJSONObject("error")
            val code = err?.optInt("code", -1) ?: -1
            val msg = GeminiCatalog.sanitizeErrorMessage(err?.optString("message", "Live API error"))
            callbacks.onError(code, msg)
            return
        }

        val toolCall = root.optJSONObject("toolCall")
        if (toolCall != null) {
            val fnCalls = toolCall.optJSONArray("functionCalls")
            if (fnCalls != null) {
                for (i in 0 until fnCalls.length()) {
                    val fn = fnCalls.optJSONObject(i) ?: continue
                    val id = fn.optString("id", "")
                    val name = fn.optString("name", "")
                    val args = fn.optJSONObject("args") ?: JSONObject()
                    callbacks.onToolCall(id, name, args)
                }
            }
        }

        val serverContent = root.optJSONObject("serverContent") ?: return
        if (serverContent.optBoolean("interrupted", false)) {
            callbacks.onInterrupted()
        }

        serverContent.optJSONObject("inputTranscription")?.optString("text")?.let { txt ->
            if (txt.isNotBlank()) callbacks.onInputTranscript(txt)
        }

        serverContent.optJSONObject("outputTranscription")?.optString("text")?.let { txt ->
            if (txt.isNotBlank()) callbacks.onOutputTranscript(txt)
        }

        val modelTurn = serverContent.optJSONObject("modelTurn")
        val parts = modelTurn?.optJSONArray("parts")
        if (parts != null) {
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                val inlineData = part.optJSONObject("inlineData")
                if (inlineData != null) {
                    val mime = inlineData.optString("mimeType", "")
                    val b64 = inlineData.optString("data", "")
                    if (mime.startsWith("audio/pcm") && b64.isNotBlank()) {
                        val bytes = Base64.decode(b64, Base64.DEFAULT)
                        callbacks.onAudioChunk(bytes)
                    }
                }
                val textPart = part.optString("text", "")
                if (textPart.isNotBlank() && !part.optBoolean("thought", false)) {
                    callbacks.onOutputTranscript(textPart)
                }
            }
        }

        if (serverContent.optBoolean("turnComplete", false)) {
            callbacks.onTurnComplete()
        }
    }

    private fun buildSetupPayload(
        modelId: String,
        voiceName: String,
        summaryContext: String,
        recentHistory: List<ChatMessageEntity>
    ): JSONObject {
        val voiceConfig = JSONObject().put(
            "prebuiltVoiceConfig",
            JSONObject().put("voiceName", voiceName)
        )
        val genConfig = JSONObject().apply {
            put("responseModalities", JSONArray().put("AUDIO"))
            put("speechConfig", JSONObject().put("voiceConfig", voiceConfig))
        }

        val contextBlock = buildString {
            append(GeminiCatalog.buildSystemPrompt(summaryContext))
            if (recentHistory.isNotEmpty()) {
                append("\n\nRecent conversation turns:\n")
                recentHistory.takeLast(8).forEach { msg ->
                    val role = if (msg.sender == MessageSender.USER.name) "User" else "Ultron"
                    append("$role: ${msg.text.take(240)}\n")
                }
            }
        }

        val sysInstruction = JSONObject().put(
            "parts",
            JSONArray().put(JSONObject().put("text", contextBlock))
        )

        val setupObj = JSONObject().apply {
            put("model", modelId)
            put("generationConfig", genConfig)
            put("systemInstruction", sysInstruction)
            put("inputAudioTranscription", JSONObject())
            put("outputAudioTranscription", JSONObject())
            put("tools", GeminiCatalog.buildDeviceToolDeclarationJson())
        }
        return JSONObject().put("setup", setupObj)
    }

    private fun buildWebSocketUrl(proxyUrl: String?): String {
        val cleanProxy = proxyUrl?.trim().orEmpty()
        if (cleanProxy.isNotBlank()) {
            return cleanProxy
                .replaceFirst("https://", "wss://")
                .replaceFirst("http://", "ws://")
        }
        return "wss://generativelanguage.googleapis.com/ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent"
    }
}
