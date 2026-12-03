package com.example.device

sealed interface DeviceCommand {
    data object OpenYouTube : DeviceCommand
    data class SearchYouTube(val query: String) : DeviceCommand
    data class PlayYouTubeMusic(val query: String?) : DeviceCommand
    data class OpenApp(val appName: String) : DeviceCommand
    data object GoHome : DeviceCommand
    data object OpenAppSettings : DeviceCommand
    data class UnsupportedForceClose(val appName: String) : DeviceCommand

    data object MaxVolume : DeviceCommand
    data object MuteVolume : DeviceCommand
    data class SetVolumePercent(val percent: Int) : DeviceCommand
    data class AdjustVolumePercent(val deltaPercent: Int) : DeviceCommand

    data class SetBrightnessPercent(val percent: Int) : DeviceCommand
    data class AdjustBrightnessPercent(val deltaPercent: Int) : DeviceCommand

    data object OpenBluetoothSettings : DeviceCommand
    data object TakeScreenshot : DeviceCommand
    data object StartScreenRecording : DeviceCommand
    data object StopScreenRecording : DeviceCommand
}

data class CommandExecutionResult(
    val handled: Boolean,
    val success: Boolean,
    val message: String,
    val needsWriteSettingsPermission: Boolean = false
)

sealed interface ScreenCaptureEvent {
    data object RequestScreenshotConsent : ScreenCaptureEvent
    data object RequestRecordingConsent : ScreenCaptureEvent
    data object StopRecording : ScreenCaptureEvent
}
