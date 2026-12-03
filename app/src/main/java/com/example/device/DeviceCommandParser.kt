package com.example.device

import org.json.JSONObject
import java.util.Locale

object DeviceCommandParser {

    private val wakePrefixRegex = Regex("^\\s*(?:hey\\s+|ok\\s+|hi\\s+|hello\\s+)?(?:ultron|altron|oltron|ultran|eltron)[,\\s:;-]*", RegexOption.IGNORE_CASE)
    private val percentRegex = Regex("(\\d{1,3})\\s*(?:%|percent|per\\s*cent|pratishat)")
    private val numberRegex = Regex("\\b(\\d{1,3})\\b")

    fun stripWakeWord(raw: String): String {
        return raw.replace(wakePrefixRegex, "").trim()
    }

    fun containsWakeWord(raw: String): Boolean {
        val lower = raw.lowercase(Locale.ROOT)
        return listOf("ultron", "altron", "oltron", "ultran", "eltron", "all tron")
            .any { lower.contains(it) }
    }

    fun parseLocal(rawInput: String): DeviceCommand? {
        val cleaned = stripWakeWord(rawInput).trimEnd('.', '!', '?', ',', ' ')
        if (cleaned.isBlank()) return null
        val lower = cleaned.lowercase(Locale.ROOT)

        // Screen recording & screenshot
        if (lower.contains("stop") && (lower.contains("record") || lower.contains("recording"))) {
            return DeviceCommand.StopScreenRecording
        }
        if ((lower.contains("start") || lower.contains("begin") || lower.contains("record")) &&
            (lower.contains("screen record") || lower.contains("screen recording") || lower.contains("record screen"))
        ) {
            return DeviceCommand.StartScreenRecording
        }
        if (lower.contains("screenshot") || lower.contains("screen shot") || lower.contains("capture screen")) {
            return DeviceCommand.TakeScreenshot
        }

        // Home screen
        if (lower.contains("go to home") || lower.contains("home screen") || lower == "home" || lower.contains("go home")) {
            return DeviceCommand.GoHome
        }

        // App settings
        if (lower.contains("ultron settings") || lower.contains("app settings") || lower.contains("app info")) {
            return DeviceCommand.OpenAppSettings
        }

        // Bluetooth
        if (lower.contains("bluetooth")) {
            return DeviceCommand.OpenBluetoothSettings
        }

        // Force close honesty check
        val closeMatch = Regex("(?:force\\s*close|kill|close)\\s+([a-z0-9 ._-]+)").find(lower)
        if (closeMatch != null && !lower.contains("recording")) {
            val target = closeMatch.groupValues[1].trim()
            if (target.isNotBlank()) {
                return DeviceCommand.UnsupportedForceClose(target)
            }
        }

        // Volume controls (English + Hinglish)
        if (lower.contains("volume") || lower.contains("awaz") || lower.contains("awaaz") || lower.contains("sound") || lower.contains("mute")) {
            if (lower.contains("max") || lower.contains("full") || lower.contains("100")) {
                return DeviceCommand.MaxVolume
            }
            if (lower.contains("mute") || lower.contains("zero") || lower.contains("silent") ||
                lower.contains("band") || lower.contains("0%") || Regex("\\bto\\s+0\\b").containsMatchIn(lower)
            ) {
                return DeviceCommand.MuteVolume
            }
            if (lower.contains("min") || lower.contains("lowest")) {
                return DeviceCommand.SetVolumePercent(5)
            }
            val pct = extractPercent(lower)
            if (lower.contains("reduce") || lower.contains("decrease") || lower.contains("lower") ||
                lower.contains("down") || lower.contains("kam")
            ) {
                return DeviceCommand.AdjustVolumePercent(-(pct ?: 15))
            }
            if (lower.contains("increase") || lower.contains("raise") || lower.contains("higher") ||
                lower.contains("up") || lower.contains("badha") || lower.contains("zyada")
            ) {
                return DeviceCommand.AdjustVolumePercent(pct ?: 15)
            }
            if (pct != null) {
                return DeviceCommand.SetVolumePercent(pct.coerceIn(0, 100))
            }
        }

        // Brightness controls (English + Hinglish)
        if (lower.contains("brightness") || lower.contains("roshni") || lower.contains("screen light")) {
            if (lower.contains("max") || lower.contains("full") || lower.contains("highest")) {
                return DeviceCommand.SetBrightnessPercent(100)
            }
            if (lower.contains("min") || lower.contains("lowest") || lower.contains("dim")) {
                return DeviceCommand.SetBrightnessPercent(5)
            }
            val pct = extractPercent(lower)
            if (lower.contains("reduce") || lower.contains("decrease") || lower.contains("lower") ||
                lower.contains("down") || lower.contains("kam")
            ) {
                return DeviceCommand.AdjustBrightnessPercent(-(pct ?: 20))
            }
            if (lower.contains("increase") || lower.contains("raise") || lower.contains("brighter") ||
                lower.contains("up") || lower.contains("badha")
            ) {
                return DeviceCommand.AdjustBrightnessPercent(pct ?: 20)
            }
            if (pct != null) {
                return DeviceCommand.SetBrightnessPercent(pct.coerceIn(2, 100))
            }
        }

        // YouTube & Media
        if (lower.contains("youtube") || lower.contains("play music") || lower.contains("search for ")) {
            if (lower == "open youtube" || lower == "launch youtube" || lower == "youtube kholo" || lower == "youtube") {
                return DeviceCommand.OpenYouTube
            }
            if (lower.contains("play") && (lower.contains("music") || lower.contains("song") || lower.contains("youtube"))) {
                val query = cleaned
                    .replace(Regex("^(?:please\\s+)?(?:play|bajao)\\s+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("\\s+on\\s+youtube.*$", RegexOption.IGNORE_CASE), "")
                    .trim()
                    .takeIf { it.isNotBlank() && !it.equals("music", ignoreCase = true) }
                return DeviceCommand.PlayYouTubeMusic(query)
            }
            if (lower.contains("search")) {
                val q = cleaned
                    .replace(Regex("^(?:please\\s+)?search(?:\\s+youtube)?(?:\\s+for)?\\s+", RegexOption.IGNORE_CASE), "")
                    .replace(Regex("\\s+on\\s+youtube.*$", RegexOption.IGNORE_CASE), "")
                    .trim()
                if (q.isNotBlank()) {
                    return DeviceCommand.SearchYouTube(q)
                }
            }
            if (lower.contains("open youtube")) {
                return DeviceCommand.OpenYouTube
            }
        }

        // Generic "open <app>"
        val openMatch = Regex("^(?:please\\s+)?(?:open|launch|start)\\s+(.+)$", RegexOption.IGNORE_CASE).find(cleaned)
        if (openMatch != null) {
            val target = openMatch.groupValues[1].trim().trimEnd('.', '!', '?')
            if (target.equals("youtube", ignoreCase = true)) return DeviceCommand.OpenYouTube
            if (target.contains("bluetooth", ignoreCase = true)) return DeviceCommand.OpenBluetoothSettings
            if (target.isNotBlank()) return DeviceCommand.OpenApp(target)
        }

        val hindiOpenMatch = Regex("^(.+?)\\s+(?:kholo|chalao)$", RegexOption.IGNORE_CASE).find(cleaned)
        if (hindiOpenMatch != null) {
            val target = hindiOpenMatch.groupValues[1].trim()
            if (target.equals("youtube", ignoreCase = true)) return DeviceCommand.OpenYouTube
            if (target.isNotBlank()) return DeviceCommand.OpenApp(target)
        }

        return null
    }

    fun fromToolCallArgs(args: JSONObject): DeviceCommand? {
        val action = args.optString("action", "").lowercase(Locale.ROOT)
        val value = args.optString("value", "").trim()
        val percent = args.optInt("percent", -1)
        return when (action) {
            "open_youtube" -> DeviceCommand.OpenYouTube
            "search_youtube" -> if (value.isNotBlank()) DeviceCommand.SearchYouTube(value) else DeviceCommand.OpenYouTube
            "play_youtube_music" -> DeviceCommand.PlayYouTubeMusic(value.ifBlank { null })
            "open_app" -> if (value.isNotBlank()) DeviceCommand.OpenApp(value) else null
            "go_home" -> DeviceCommand.GoHome
            "open_app_settings" -> DeviceCommand.OpenAppSettings
            "max_volume" -> DeviceCommand.MaxVolume
            "mute_volume" -> DeviceCommand.MuteVolume
            "set_volume_percent" -> if (percent in 0..100) DeviceCommand.SetVolumePercent(percent) else null
            "adjust_volume_percent" -> DeviceCommand.AdjustVolumePercent(if (percent != -1) percent else 15)
            "set_brightness_percent" -> if (percent in 1..100) DeviceCommand.SetBrightnessPercent(percent) else null
            "adjust_brightness_percent" -> DeviceCommand.AdjustBrightnessPercent(if (percent != -1) percent else 20)
            "open_bluetooth_settings" -> DeviceCommand.OpenBluetoothSettings
            "take_screenshot" -> DeviceCommand.TakeScreenshot
            "start_screen_recording" -> DeviceCommand.StartScreenRecording
            "stop_screen_recording" -> DeviceCommand.StopScreenRecording
            "force_close_app" -> DeviceCommand.UnsupportedForceClose(value.ifBlank { "that app" })
            else -> null
        }
    }

    private fun extractPercent(lower: String): Int? {
        val pctMatch = percentRegex.find(lower)
        if (pctMatch != null) return pctMatch.groupValues[1].toIntOrNull()
        val numMatch = numberRegex.find(lower)
        return numMatch?.groupValues?.get(1)?.toIntOrNull()
    }
}
