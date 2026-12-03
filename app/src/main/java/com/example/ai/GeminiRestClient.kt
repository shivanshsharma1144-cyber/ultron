package com.example.ai

import com.example.data.local.ChatMessageEntity
import com.example.data.local.MessageSender
import com.example.device.DeviceCommand
import com.example.device.DeviceCommandParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

sealed interface RestResponse {
    data class Success(
        val text: String,
        val command: DeviceCommand? = null
    ) : RestResponse

    data class Failure(
        val statusCode: Int,
        val isRateLimit: Boolean,
        val isAuthError: Boolean,
        val isNetworkError: Boolean,
        val message: String
    ) : RestResponse
}

class GeminiRestClient(
    private val okHttpClient: OkHttpClient
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun generateReply(
        apiKey: String?,
        proxyUrl: String?,
        modelId: String,
        summaryContext: String,
        history: List<ChatMessageEntity>,
        userMessage: String
    ): RestResponse = withContext(Dispatchers.IO) {
        val contents = JSONArray()
        history.forEach { msg ->
            if (msg.sender == MessageSender.SYSTEM_ACTION.name) return@forEach
            val role = if (msg.sender == MessageSender.USER.name) "user" else "model"
            contents.put(
                JSONObject().apply {
                    put("role", role)
                    put("parts", JSONArray().put(JSONObject().put("text", msg.text)))
                }
            )
        }
        contents.put(
            JSONObject().apply {
                put("role", "user")
                put("parts", JSONArray().put(JSONObject().put("text", userMessage)))
            }
        )

        val bodyJson = JSONObject().apply {
            put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(JSONObject().put("text", GeminiCatalog.buildSystemPrompt(summaryContext)))
                )
            )
            put("contents", contents)
            put("tools", GeminiCatalog.buildDeviceToolDeclarationJson())
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.7)
                    put("maxOutputTokens", 512)
                }
            )
        }

        executeGenerateContent(apiKey, proxyUrl, modelId, bodyJson)
    }

    suspend fun summarizeHistory(
        apiKey: String?,
        proxyUrl: String?,
        modelId: String,
        previousSummary: String,
        messagesToSummarize: List<ChatMessageEntity>
    ): String? = withContext(Dispatchers.IO) {
        val transcript = buildString {
            if (previousSummary.isNotBlank()) {
                append("Prior summary:\n$previousSummary\n\n")
            }
            append("New turns to fold into concise summary:\n")
            messagesToSummarize.forEach { msg ->
                val who = if (msg.sender == MessageSender.USER.name) "User" else "Ultron"
                append("$who: ${msg.text.take(260)}\n")
            }
        }
        val bodyJson = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put(
                                    "text",
                                    "Summarize the following conversation memory in 3-5 concise bullet points preserving user preferences, names, and pending tasks:\n\n$transcript"
                                )
                            )
                        )
                    }
                )
            )
            put(
                "generationConfig",
                JSONObject().apply {
                    put("temperature", 0.2)
                    put("maxOutputTokens", 220)
                }
            )
        }

        when (val res = executeGenerateContent(apiKey, proxyUrl, modelId, bodyJson)) {
            is RestResponse.Success -> res.text.trim().takeIf { it.isNotBlank() }
            is RestResponse.Failure -> null
        }
    }

    suspend fun validateKey(apiKey: String, modelId: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val bodyJson = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("parts", JSONArray().put(JSONObject().put("text", "Reply with OK.")))
                    }
                )
            )
            put("generationConfig", JSONObject().put("maxOutputTokens", 8))
        }
        when (val res = executeGenerateContent(apiKey, null, modelId, bodyJson)) {
            is RestResponse.Success -> true to "Verified"
            is RestResponse.Failure -> when {
                res.isRateLimit -> false to "Rate Limited (429)"
                res.isAuthError -> false to "Invalid / Unauthorized"
                res.isNetworkError -> false to "Network Unreachable"
                else -> false to res.message
            }
        }
    }

    private fun executeGenerateContent(
        apiKey: String?,
        proxyUrl: String?,
        modelId: String,
        bodyJson: JSONObject
    ): RestResponse {
        val cleanModel = modelId.removePrefix("models/")
        val endpoint = if (!proxyUrl.isNullOrBlank()) {
            proxyUrl.trimEnd('/') + "/v1beta/models/$cleanModel:generateContent"
        } else {
            "https://generativelanguage.googleapis.com/v1beta/models/$cleanModel:generateContent"
        }

        val reqBuilder = Request.Builder()
            .url(endpoint)
            .post(bodyJson.toString().toRequestBody(jsonMediaType))

        if (proxyUrl.isNullOrBlank() && !apiKey.isNullOrBlank()) {
            reqBuilder.addHeader("x-goog-api-key", apiKey)
        }

        return try {
            okHttpClient.newCall(reqBuilder.build()).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val code = response.code
                    val errMsg = runCatching {
                        JSONObject(rawBody).optJSONObject("error")?.optString("message")
                    }.getOrNull() ?: response.message
                    val safeMsg = GeminiCatalog.sanitizeErrorMessage(errMsg)
                    return RestResponse.Failure(
                        statusCode = code,
                        isRateLimit = code == 429,
                        isAuthError = code == 400 || code == 401 || code == 403,
                        isNetworkError = false,
                        message = when {
                            code == 429 -> "Gemini rate limit reached. Try again shortly or use a backup key."
                            code == 401 || code == 403 -> "Gemini API key was rejected or lacks permission."
                            else -> "Gemini error ($code): $safeMsg"
                        }
                    )
                }

                val root = JSONObject(rawBody)
                val candidates = root.optJSONArray("candidates")
                val parts = candidates?.optJSONObject(0)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts")

                val textBuilder = StringBuilder()
                var parsedCmd: DeviceCommand? = null

                if (parts != null) {
                    for (i in 0 until parts.length()) {
                        val part = parts.optJSONObject(i) ?: continue
                        if (part.has("functionCall")) {
                            val fn = part.optJSONObject("functionCall")
                            if (fn != null && fn.optString("name") == "execute_device_command") {
                                val args = fn.optJSONObject("args") ?: JSONObject()
                                parsedCmd = DeviceCommandParser.fromToolCallArgs(args)
                            }
                        }
                        val t = part.optString("text", "")
                        if (t.isNotBlank()) {
                            if (textBuilder.isNotEmpty()) textBuilder.append("\n")
                            textBuilder.append(t)
                        }
                    }
                }

                val replyText = textBuilder.toString().trim()
                if (replyText.isBlank() && parsedCmd == null) {
                    RestResponse.Failure(
                        statusCode = 200,
                        isRateLimit = false,
                        isAuthError = false,
                        isNetworkError = false,
                        message = "Gemini returned an empty response."
                    )
                } else {
                    RestResponse.Success(replyText, parsedCmd)
                }
            }
        } catch (io: IOException) {
            RestResponse.Failure(
                statusCode = -1,
                isRateLimit = false,
                isAuthError = false,
                isNetworkError = true,
                message = "No internet connection or request timed out. Device commands still work offline."
            )
        } catch (e: Exception) {
            RestResponse.Failure(
                statusCode = -1,
                isRateLimit = false,
                isAuthError = false,
                isNetworkError = false,
                message = GeminiCatalog.sanitizeErrorMessage(e.localizedMessage)
            )
        }
    }
}
