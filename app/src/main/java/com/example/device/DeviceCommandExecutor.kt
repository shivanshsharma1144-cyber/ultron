package com.example.device

import android.Manifest
import android.app.SearchManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.data.local.SettingsRepository
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.Locale
import kotlin.math.roundToInt

class DeviceCommandExecutor(
    private val context: Context,
    private val settingsRepository: SettingsRepository,
    private val screenCaptureManager: ScreenCaptureManager
) {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private val _captureEvents = MutableSharedFlow<ScreenCaptureEvent>(extraBufferCapacity = 4)
    val captureEvents: SharedFlow<ScreenCaptureEvent> = _captureEvents.asSharedFlow()

    suspend fun execute(command: DeviceCommand): CommandExecutionResult {
        return when (command) {
            DeviceCommand.OpenYouTube -> openYouTube()
            is DeviceCommand.SearchYouTube -> searchYouTube(command.query)
            is DeviceCommand.PlayYouTubeMusic -> playYouTubeMusic(command.query)
            is DeviceCommand.OpenApp -> openAppByName(command.appName)
            DeviceCommand.GoHome -> goHome()
            DeviceCommand.OpenAppSettings -> openAppSettings()
            is DeviceCommand.UnsupportedForceClose -> CommandExecutionResult(
                handled = true,
                success = false,
                message = "Android does not allow third-party assistants to force-close ${command.appName}. I can take you to the home screen or open app settings instead."
            )

            DeviceCommand.MaxVolume -> setMediaVolumePercent(100)
            DeviceCommand.MuteVolume -> setMediaVolumePercent(0)
            is DeviceCommand.SetVolumePercent -> setMediaVolumePercent(command.percent)
            is DeviceCommand.AdjustVolumePercent -> adjustMediaVolumePercent(command.deltaPercent)

            is DeviceCommand.SetBrightnessPercent -> setBrightnessPercent(command.percent)
            is DeviceCommand.AdjustBrightnessPercent -> adjustBrightnessPercent(command.deltaPercent)

            DeviceCommand.OpenBluetoothSettings -> openBluetoothSettings()
            DeviceCommand.TakeScreenshot -> {
                _captureEvents.emit(ScreenCaptureEvent.RequestScreenshotConsent)
                CommandExecutionResult(
                    handled = true,
                    success = true,
                    message = "Please approve the Android screen capture prompt to save a screenshot to Pictures/Ultron."
                )
            }
            DeviceCommand.StartScreenRecording -> {
                if (screenCaptureManager.isRecording.value) {
                    CommandExecutionResult(
                        handled = true,
                        success = true,
                        message = "Screen recording is already active."
                    )
                } else {
                    _captureEvents.emit(ScreenCaptureEvent.RequestRecordingConsent)
                    CommandExecutionResult(
                        handled = true,
                        success = true,
                        message = "Please confirm the Android screen recording permission dialog to begin recording."
                    )
                }
            }
            DeviceCommand.StopScreenRecording -> {
                if (!screenCaptureManager.isRecording.value) {
                    CommandExecutionResult(
                        handled = true,
                        success = false,
                        message = "No screen recording is currently active."
                    )
                } else {
                    _captureEvents.emit(ScreenCaptureEvent.StopRecording)
                    CommandExecutionResult(
                        handled = true,
                        success = true,
                        message = "Stopping screen recording and saving video to Movies/Ultron."
                    )
                }
            }
        }
    }

    private fun openYouTube(): CommandExecutionResult {
        val ytPackage = "com.google.android.youtube"
        val launchIntent = context.packageManager.getLaunchIntentForPackage(ytPackage)
        return if (launchIntent != null) {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            CommandExecutionResult(true, true, "Opening YouTube.")
        } else {
            openWebFallback("https://m.youtube.com", "YouTube app is not installed. Opening YouTube in your browser.")
        }
    }

    private fun searchYouTube(query: String): CommandExecutionResult {
        val ytPackage = "com.google.android.youtube"
        val isYtInstalled = isPackageInstalled(ytPackage)
        if (isYtInstalled) {
            val searchIntent = Intent(Intent.ACTION_SEARCH).apply {
                setPackage(ytPackage)
                putExtra(SearchManager.QUERY, query)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (searchIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(searchIntent)
                return CommandExecutionResult(true, true, "Searching YouTube for \"$query\".")
            }
        }
        val encoded = Uri.encode(query)
        return openWebFallback(
            "https://www.youtube.com/results?search_query=$encoded",
            if (isYtInstalled) "Opening YouTube search for \"$query\"." else "YouTube app unavailable. Searching YouTube in browser for \"$query\"."
        )
    }

    private fun playYouTubeMusic(query: String?): CommandExecutionResult {
        val searchTerm = query?.takeIf { it.isNotBlank() } ?: "music"
        val ytPackage = "com.google.android.youtube"
        val ytMusicPackage = "com.google.android.apps.youtube.music"
        val targetPkg = when {
            isPackageInstalled(ytMusicPackage) -> ytMusicPackage
            isPackageInstalled(ytPackage) -> ytPackage
            else -> null
        }
        if (targetPkg != null) {
            val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                setPackage(targetPkg)
                putExtra(SearchManager.QUERY, searchTerm)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (playIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(playIntent)
                return CommandExecutionResult(true, true, "Starting playback for \"$searchTerm\" on YouTube.")
            }
            if (query != null) {
                return searchYouTube(query)
            }
            return openYouTube()
        }
        val encoded = Uri.encode(searchTerm)
        return openWebFallback(
            "https://www.youtube.com/results?search_query=$encoded",
            "YouTube app is unavailable on this device. Opening YouTube music results in browser."
        )
    }

    private fun openAppByName(appName: String): CommandExecutionResult {
        val query = appName.lowercase(Locale.ROOT).trim()
        val wellKnownPackages = mapOf(
            "youtube" to "com.google.android.youtube",
            "youtube music" to "com.google.android.apps.youtube.music",
            "chrome" to "com.android.chrome",
            "whatsapp" to "com.whatsapp",
            "spotify" to "com.spotify.music",
            "maps" to "com.google.android.apps.maps",
            "google maps" to "com.google.android.apps.maps",
            "gmail" to "com.google.android.gm",
            "settings" to "com.android.settings"
        )
        wellKnownPackages[query]?.let { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg)?.let { intent ->
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                return CommandExecutionResult(true, true, "Opening $appName.")
            }
        }

        if (query == "settings" || query == "system settings") {
            val intent = Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            return CommandExecutionResult(true, true, "Opening system settings.")
        }

        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = context.packageManager.queryIntentActivities(mainIntent, 0)
        val match = apps.firstOrNull { resolveInfo ->
            val label = resolveInfo.loadLabel(context.packageManager).toString().lowercase(Locale.ROOT)
            label == query || label.contains(query) || query.contains(label)
        }
        if (match != null) {
            val pkg = match.activityInfo.packageName
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                val displayName = match.loadLabel(context.packageManager).toString()
                return CommandExecutionResult(true, true, "Opening $displayName.")
            }
        }

        return CommandExecutionResult(
            handled = true,
            success = false,
            message = "Could not find an installed app named \"$appName\"."
        )
    }

    private fun goHome(): CommandExecutionResult {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(homeIntent)
        return CommandExecutionResult(true, true, "Navigating to the home screen.")
    }

    private fun openAppSettings(): CommandExecutionResult {
        val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
            data = Uri.fromParts("package", context.packageName, null)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
        return CommandExecutionResult(true, true, "Opening Ultron app settings.")
    }

    private fun setMediaVolumePercent(percent: Int): CommandExecutionResult {
        val clamped = percent.coerceIn(0, 100)
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val targetIndex = ((maxVol * clamped) / 100.0).roundToInt().coerceIn(0, maxVol)
        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetIndex, AudioManager.FLAG_SHOW_UI)
        val actualPercent = ((targetIndex * 100.0) / maxVol).roundToInt()
        return CommandExecutionResult(
            handled = true,
            success = true,
            message = if (targetIndex == 0) "Media volume muted (0%)." else "Media volume set to $actualPercent%."
        )
    }

    private fun adjustMediaVolumePercent(deltaPercent: Int): CommandExecutionResult {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val currentVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val currentPct = ((currentVol * 100.0) / maxVol).roundToInt()
        val targetPct = (currentPct + deltaPercent).coerceIn(0, 100)
        return setMediaVolumePercent(targetPct)
    }

    private suspend fun setBrightnessPercent(percent: Int): CommandExecutionResult {
        val clamped = percent.coerceIn(2, 100)
        val windowBrightness = (clamped / 100f).coerceIn(0.02f, 1.0f)
        settingsRepository.setInAppBrightness(windowBrightness)

        return if (Settings.System.canWrite(context)) {
            try {
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS_MODE,
                    Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                )
                val systemValue = ((clamped / 100.0) * 255.0).roundToInt().coerceIn(8, 255)
                Settings.System.putInt(
                    context.contentResolver,
                    Settings.System.SCREEN_BRIGHTNESS,
                    systemValue
                )
                CommandExecutionResult(
                    handled = true,
                    success = true,
                    message = "System and app brightness set to $clamped%."
                )
            } catch (_: SecurityException) {
                CommandExecutionResult(
                    handled = true,
                    success = true,
                    message = "In-app brightness set to $clamped%. Grant Modify System Settings to control device-wide brightness.",
                    needsWriteSettingsPermission = true
                )
            }
        } else {
            CommandExecutionResult(
                handled = true,
                success = true,
                message = "In-app brightness set to $clamped%. For system-wide brightness, allow Modify System Settings.",
                needsWriteSettingsPermission = true
            )
        }
    }

    private suspend fun adjustBrightnessPercent(deltaPercent: Int): CommandExecutionResult {
        val currentPct = if (Settings.System.canWrite(context)) {
            val sysVal = Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            ((sysVal * 100.0) / 255.0).roundToInt().coerceIn(2, 100)
        } else {
            val appVal = settingsRepository.current().inAppBrightness
            if (appVal > 0f) (appVal * 100f).roundToInt() else 50
        }
        return setBrightnessPercent((currentPct + deltaPercent).coerceIn(2, 100))
    }

    private fun openBluetoothSettings(): CommandExecutionResult {
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter: BluetoothAdapter? = btManager?.adapter
        val stateNote = if (adapter == null) {
            "Bluetooth hardware was not detected."
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            "Opened Bluetooth settings. Grant Nearby Devices permission if you want Ultron to check connection status."
        } else {
            val status = if (adapter.isEnabled) "currently ON" else "currently OFF"
            "Bluetooth is $status. Opened Bluetooth settings so you can toggle or pair devices."
        }

        val intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            CommandExecutionResult(true, true, stateNote)
        } catch (_: Exception) {
            CommandExecutionResult(true, false, "Could not open Bluetooth settings on this device.")
        }
    }

    private fun openWebFallback(url: String, message: String): CommandExecutionResult {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            CommandExecutionResult(true, true, message)
        } catch (_: Exception) {
            CommandExecutionResult(true, false, "No compatible browser or app available to open this link.")
        }
    }

    private fun isPackageInstalled(pkg: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: Exception) {
            false
        }
    }

    fun getCurrentMediaVolumePercent(): Int {
        val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val cur = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        return ((cur * 100.0) / maxVol).roundToInt()
    }
}
