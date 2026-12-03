package com.example

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.device.ScreenCaptureEvent
import com.example.ui.UltronViewModel
import com.example.ui.screens.AssistantScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.theme.UltronTheme

private object Routes {
    const val ASSISTANT = "assistant"
    const val SETTINGS = "settings"
}

class MainActivity : ComponentActivity() {

    private val viewModel: UltronViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        setContent {
            val context = LocalContext.current
            val navController = rememberNavController()

            val settings by viewModel.settings.collectAsStateWithLifecycle()
            val apiKeys by viewModel.apiKeys.collectAsStateWithLifecycle()
            val messages by viewModel.messages.collectAsStateWithLifecycle()
            val sessionSummary by viewModel.sessionSummary.collectAsStateWithLifecycle()
            val assistantState by viewModel.assistantState.collectAsStateWithLifecycle()
            val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
            val micAmplitude by viewModel.micAmplitude.collectAsStateWithLifecycle()
            val liveTranscript by viewModel.livePartialTranscript.collectAsStateWithLifecycle()
            val statusBanner by viewModel.statusBanner.collectAsStateWithLifecycle()
            val isWakeServiceRunning by viewModel.isWakeServiceRunning.collectAsStateWithLifecycle()
            val isRecordingScreen by viewModel.isRecordingScreen.collectAsStateWithLifecycle()
            val captureStatus by viewModel.captureStatus.collectAsStateWithLifecycle()
            val keyFeedback by viewModel.keyFeedback.collectAsStateWithLifecycle()
            val testingKeyId by viewModel.testingKeyId.collectAsStateWithLifecycle()

            var hasMicPermission by remember { mutableStateOf(checkMicPermission(context)) }
            var hasNotifPermission by remember { mutableStateOf(checkNotifPermission(context)) }
            var hasWriteSettings by remember { mutableStateOf(Settings.System.canWrite(context)) }
            var pendingActionAfterMic by remember { mutableStateOf<String?>(null) }
            var pendingProjectionMode by remember { mutableStateOf<String?>(null) }

            // Apply in-app window brightness adjustments cleanly
            LaunchedEffect(settings.inAppBrightness) {
                if (settings.inAppBrightness in 0.01f..1.0f) {
                    val lp = window.attributes
                    lp.screenBrightness = settings.inAppBrightness
                    window.attributes = lp
                }
            }

            val micLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasMicPermission = granted
                if (granted) {
                    when (pendingActionAfterMic) {
                        "mic" -> viewModel.onMicButtonPressed()
                        "wake" -> viewModel.onToggleWakeWord(true, true)
                    }
                }
                pendingActionAfterMic = null
            }

            val notifLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission()
            ) { granted ->
                hasNotifPermission = granted
            }

            val projectionLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) { res ->
                val data = res.data
                val captureMgr = (application as UltronApplication).container.screenCaptureManager
                if (res.resultCode == Activity.RESULT_OK && data != null) {
                    when (pendingProjectionMode) {
                        "screenshot" -> captureMgr.startScreenshotWithConsent(res.resultCode, data)
                        "record" -> captureMgr.startRecordingWithConsent(res.resultCode, data)
                    }
                } else {
                    captureMgr.onRecordingStateChanged(false, "Screen capture permission was cancelled.")
                }
                pendingProjectionMode = null
            }

            val writeSettingsLauncher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.StartActivityForResult()
            ) {
                hasWriteSettings = Settings.System.canWrite(context)
            }

            // Listen for screenshot / screen recording consent requests from DeviceCommandExecutor
            LaunchedEffect(Unit) {
                viewModel.captureEvents.collect { event ->
                    val projMgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                    when (event) {
                        ScreenCaptureEvent.RequestScreenshotConsent -> {
                            pendingProjectionMode = "screenshot"
                            projectionLauncher.launch(projMgr.createScreenCaptureIntent())
                        }
                        ScreenCaptureEvent.RequestRecordingConsent -> {
                            pendingProjectionMode = "record"
                            projectionLauncher.launch(projMgr.createScreenCaptureIntent())
                        }
                        ScreenCaptureEvent.StopRecording -> {
                            viewModel.onStopScreenRecording()
                        }
                    }
                }
            }

            fun requestMicAndRun(actionTag: String, onAlreadyGranted: () -> Unit) {
                hasMicPermission = checkMicPermission(context)
                if (hasMicPermission) {
                    onAlreadyGranted()
                } else {
                    pendingActionAfterMic = actionTag
                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }

            UltronTheme {
                NavHost(
                    navController = navController,
                    startDestination = Routes.ASSISTANT
                ) {
                    composable(Routes.ASSISTANT) {
                        AssistantScreen(
                            settings = settings,
                            messages = messages,
                            sessionSummary = sessionSummary,
                            assistantState = assistantState,
                            connectionState = connectionState,
                            micAmplitude = micAmplitude,
                            liveTranscript = liveTranscript,
                            statusBanner = statusBanner,
                            isWakeServiceRunning = isWakeServiceRunning,
                            isRecordingScreen = isRecordingScreen,
                            captureStatus = captureStatus,
                            onMicClick = {
                                requestMicAndRun("mic") {
                                    viewModel.onMicButtonPressed()
                                }
                            },
                            onStopSpeaking = { viewModel.onStopSpeaking() },
                            onStopListening = { viewModel.onStopListening() },
                            onListenAgain = {
                                requestMicAndRun("mic") {
                                    viewModel.onListenAgain()
                                }
                            },
                            onSendText = { viewModel.onSendMessage(it) },
                            onToggleWakeWord = {
                                val nextEnabled = !settings.wakeWordEnabled
                                if (nextEnabled) {
                                    requestMicAndRun("wake") {
                                        viewModel.onToggleWakeWord(true, true)
                                    }
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !checkNotifPermission(context)) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                } else {
                                    viewModel.onToggleWakeWord(false, hasMicPermission)
                                }
                            },
                            onOpenSettings = {
                                hasMicPermission = checkMicPermission(context)
                                hasNotifPermission = checkNotifPermission(context)
                                hasWriteSettings = Settings.System.canWrite(context)
                                navController.navigate(Routes.SETTINGS)
                            },
                            onClearChat = { viewModel.onClearConversation() },
                            onNewSession = { viewModel.onStartFreshSession() },
                            onStopRecording = { viewModel.onStopScreenRecording() },
                            onDismissBanner = { viewModel.dismissStatusBanner() },
                            onClearCaptureStatus = { viewModel.clearCaptureStatus() },
                            onDismissUnexpectedStop = { viewModel.dismissUnexpectedStopNotice() },
                            onOpenBatterySettings = { openBatteryOptimizationSettings(context) }
                        )
                    }

                    composable(Routes.SETTINGS) {
                        SettingsScreen(
                            settings = settings,
                            apiKeys = apiKeys,
                            keyFeedback = keyFeedback,
                            testingKeyId = testingKeyId,
                            hasMicPermission = hasMicPermission,
                            hasNotificationPermission = hasNotifPermission,
                            hasWriteSettingsPermission = hasWriteSettings,
                            isWakeServiceRunning = isWakeServiceRunning,
                            ramSummary = viewModel.getDeviceRamSummary(),
                            onBack = { navController.popBackStack() },
                            onAddApiKey = { label, key -> viewModel.addApiKey(label, key) },
                            onTestApiKey = { viewModel.testApiKey(it) },
                            onSelectActiveKey = { viewModel.setActiveKey(it) },
                            onToggleKeyEnabled = { id, enabled -> viewModel.toggleKeyEnabled(id, enabled) },
                            onDeleteKey = { viewModel.deleteKey(it) },
                            onDismissKeyFeedback = { viewModel.clearKeyFeedback() },
                            onSetAutoFailover = { viewModel.setAutoFailoverKeys(it) },
                            onSetProxyConfig = { enabled, url -> viewModel.setProxyConfig(enabled, url) },
                            onSetUseLiveApi = { viewModel.setUseLiveApi(it) },
                            onSetLiveModel = { viewModel.setLiveModelId(it) },
                            onSetTextModel = { viewModel.setTextModelId(it) },
                            onSetVoiceName = { viewModel.setVoiceName(it) },
                            onSetLanguageCode = { viewModel.setLanguageCode(it) },
                            onSetPreferBluetooth = { viewModel.setPreferBluetoothAudio(it) },
                            onToggleWakeWord = { enabled ->
                                if (enabled) {
                                    requestMicAndRun("wake") {
                                        viewModel.onToggleWakeWord(true, true)
                                    }
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !checkNotifPermission(context)) {
                                        notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    }
                                } else {
                                    viewModel.onToggleWakeWord(false, hasMicPermission)
                                }
                            },
                            onSetLowMemoryMode = { viewModel.setLowMemoryMode(it) },
                            onSetContextLength = { viewModel.setContextLength(it) },
                            onClearConversation = { viewModel.onClearConversation() },
                            onStartFreshSession = { viewModel.onStartFreshSession() },
                            onRequestMicPermission = {
                                if (!checkMicPermission(context)) {
                                    micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }
                            },
                            onRequestNotificationPermission = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !checkNotifPermission(context)) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                            onOpenWriteSettings = {
                                val intent = Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS).apply {
                                    data = Uri.parse("package:${context.packageName}")
                                }
                                writeSettingsLauncher.launch(intent)
                            },
                            onOpenBatteryOptimizationSettings = { openBatteryOptimizationSettings(context) }
                        )
                    }
                }
            }
        }
    }

    private fun checkMicPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
    }

    private fun checkNotifPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun openBatteryOptimizationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            val fallback = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(fallback)
        }
    }
}
