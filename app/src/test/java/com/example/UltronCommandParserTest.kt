package com.example

import com.example.ai.GeminiCatalog
import com.example.device.DeviceCommand
import com.example.device.DeviceCommandParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UltronCommandParserTest {

    @Test
    fun `parses prompt example commands accurately`() {
        assertEquals(DeviceCommand.OpenYouTube, DeviceCommandParser.parseLocal("Ultron, open YouTube."))
        assertEquals(
            DeviceCommand.SearchYouTube("technology videos"),
            DeviceCommandParser.parseLocal("Ultron, search for technology videos.")
        )
        assertEquals(
            DeviceCommand.PlayYouTubeMusic(null),
            DeviceCommandParser.parseLocal("Ultron, play music on YouTube.")
        )
        assertEquals(DeviceCommand.MaxVolume, DeviceCommandParser.parseLocal("Ultron, turn volume to maximum."))
        assertEquals(DeviceCommand.MuteVolume, DeviceCommandParser.parseLocal("Ultron, set volume to zero."))
        assertEquals(
            DeviceCommand.AdjustVolumePercent(-20),
            DeviceCommandParser.parseLocal("Ultron, reduce volume by 20 percent.")
        )
        assertEquals(
            DeviceCommand.SetBrightnessPercent(5),
            DeviceCommandParser.parseLocal("Ultron, set brightness to minimum.")
        )
        assertEquals(
            DeviceCommand.SetBrightnessPercent(100),
            DeviceCommandParser.parseLocal("Ultron, set brightness to maximum.")
        )
        assertEquals(
            DeviceCommand.OpenBluetoothSettings,
            DeviceCommandParser.parseLocal("Ultron, open Bluetooth settings.")
        )
        assertEquals(
            DeviceCommand.TakeScreenshot,
            DeviceCommandParser.parseLocal("Ultron, take a screenshot.")
        )
        assertEquals(
            DeviceCommand.StartScreenRecording,
            DeviceCommandParser.parseLocal("Ultron, start screen recording.")
        )
        assertEquals(
            DeviceCommand.StopScreenRecording,
            DeviceCommandParser.parseLocal("Ultron, stop screen recording.")
        )
        assertEquals(
            DeviceCommand.GoHome,
            DeviceCommandParser.parseLocal("Ultron, go to home screen.")
        )
    }

    @Test
    fun `parses hinglish and wake word variations`() {
        assertTrue(DeviceCommandParser.containsWakeWord("Hey Ultron open YouTube"))
        assertTrue(DeviceCommandParser.containsWakeWord("altron awaz kam karo"))
        assertEquals(
            DeviceCommand.AdjustVolumePercent(-15),
            DeviceCommandParser.parseLocal("Ultron awaz kam karo")
        )
        assertEquals(
            DeviceCommand.OpenYouTube,
            DeviceCommandParser.parseLocal("youtube kholo")
        )
        assertEquals(
            DeviceCommand.UnsupportedForceClose("whatsapp"),
            DeviceCommandParser.parseLocal("force close whatsapp")
        )
    }

    @Test
    fun `sanitizes api keys from error messages`() {
        val raw = "Failed connecting to https://example.com?key=AIzaSySecretToken1234567890 with AQ.Ab8RN6TestSecretKey999"
        val sanitized = GeminiCatalog.sanitizeErrorMessage(raw)
        assertFalse(sanitized.contains("AIzaSySecretToken"))
        assertFalse(sanitized.contains("AQ.Ab8RN6TestSecretKey"))
        assertTrue(sanitized.contains("[REDACTED]"))
        assertTrue(sanitized.contains("[REDACTED_KEY]"))
    }
}
