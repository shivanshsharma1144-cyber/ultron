package com.example.ai

import org.json.JSONArray
import org.json.JSONObject

enum class AssistantState {
    IDLE,
    WAKE_STANDBY,
    LISTENING,
    THINKING,
    SPEAKING
}

enum class GeminiConnectionState(val label: String) {
    NO_KEY("NO API KEY"),
    DISCONNECTED("STANDBY"),
    CONNECTING("CONNECTING"),
    LIVE_CONNECTED("LIVE API"),
    REST_READY("READY"),
    RATE_LIMITED("RATE LIMIT"),
    AUTH_ERROR("KEY ERROR"),
    NETWORK_ERROR("OFFLINE")
}

data class VoiceOption(val name: String, val description: String)
data class LanguageOption(val code: String, val label: String)
data class ModelOption(val id: String, val label: String)

object GeminiCatalog {
    val voices = listOf(
        VoiceOption("Fenrir", "Deep, commanding resonant voice"),
        VoiceOption("Charon", "Calm, analytical baritone"),
        VoiceOption("Kore", "Crisp, clear neutral voice"),
        VoiceOption("Aoede", "Warm, expressive natural voice"),
        VoiceOption("Puck", "Quick, energetic conversational voice"),
        VoiceOption("Zephyr", "Balanced, smooth assistant voice")
    )

    val languages = listOf(
        LanguageOption("en-IN", "English / Hindi / Hinglish (India)"),
        LanguageOption("en-US", "English (US)"),
        LanguageOption("hi-IN", "Hindi (India)")
    )

    val liveModels = listOf(
        ModelOption("models/gemini-2.5-flash-native-audio-preview-12-2025", "Gemini 2.5 Flash Native Audio (12-2025)"),
        ModelOption("models/gemini-2.5-flash-native-audio-preview-09-2025", "Gemini 2.5 Flash Native Audio (09-2025)"),
        ModelOption("models/gemini-2.0-flash-live-001", "Gemini 2.0 Flash Live")
    )

    val textModels = listOf(
        ModelOption("gemini-2.5-flash", "Gemini 2.5 Flash (Balanced)"),
        ModelOption("gemini-2.5-flash-lite", "Gemini 2.5 Flash-Lite (Fastest / Low RAM)")
    )

    fun buildSystemPrompt(summaryContext: String): String {
        val base = """
            You are ULTRON, a sharp, reliable, futuristic personal AI voice assistant running natively on Android.
            - Understand English, Hindi, and Hinglish seamlessly, and respond primarily in clear, natural English unless the user explicitly asks for Hindi.
            - Keep spoken responses concise, direct, and natural (1 to 3 short sentences for casual queries; detailed only when asked).
            - Never claim to have performed a phone action unless the execute_device_command tool actually returned success.
            - If the user asks to control YouTube, apps, volume, brightness, Bluetooth, home screen, screenshot, or screen recording, call execute_device_command with the matching action.
            - Never ask for or repeat API keys. Never fabricate connection success if an operation failed.
        """.trimIndent()
        return if (summaryContext.isBlank()) base
        else "$base\n\nEarlier conversation summary:\n$summaryContext"
    }

    fun buildDeviceToolDeclarationJson(): JSONArray {
        val actionEnum = JSONArray(
            listOf(
                "open_youtube",
                "search_youtube",
                "play_youtube_music",
                "open_app",
                "go_home",
                "open_app_settings",
                "max_volume",
                "mute_volume",
                "set_volume_percent",
                "adjust_volume_percent",
                "set_brightness_percent",
                "adjust_brightness_percent",
                "open_bluetooth_settings",
                "take_screenshot",
                "start_screen_recording",
                "stop_screen_recording",
                "force_close_app"
            )
        )

        val properties = JSONObject().apply {
            put("action", JSONObject().apply {
                put("type", "STRING")
                put("enum", actionEnum)
                put("description", "The Android device control action to run.")
            })
            put("value", JSONObject().apply {
                put("type", "STRING")
                put("description", "App name or YouTube search/music query when applicable.")
            })
            put("percent", JSONObject().apply {
                put("type", "INTEGER")
                put("description", "Percentage 0-100 for set actions, or signed delta percentage like -20 or 20 for adjust actions.")
            })
        }

        val parameters = JSONObject().apply {
            put("type", "OBJECT")
            put("properties", properties)
            put("required", JSONArray(listOf("action")))
        }

        val fnDecl = JSONObject().apply {
            put("name", "execute_device_command")
            put("description", "Executes an Android device control command on the user's phone.")
            put("parameters", parameters)
        }

        return JSONArray().put(
            JSONObject().put("functionDeclarations", JSONArray().put(fnDecl))
        )
    }

    fun sanitizeErrorMessage(raw: String?): String {
        if (raw.isNullOrBlank()) return "Connection error occurred."
        return raw
            .replace(Regex("key=[^&\\s\"']+"), "key=[REDACTED]")
            .replace(Regex("AIza[0-9A-Za-z_-]{10,}"), "[REDACTED_KEY]")
            .replace(Regex("AQ\\.[0-9A-Za-z_-]{10,}"), "[REDACTED_KEY]")
            .take(220)
    }
}
