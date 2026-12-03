package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AssistantState
import com.example.ai.GeminiConnectionState
import com.example.data.local.ChatMessageEntity
import com.example.data.local.UltronSettings
import com.example.ui.components.ChatMessageCard
import com.example.ui.components.ContextSummaryBanner
import com.example.ui.components.EmptyAssistantStarter
import com.example.ui.components.UltronOrbVisualizer
import com.example.ui.theme.AshText
import com.example.ui.theme.CrimsonCore
import com.example.ui.theme.EmberDark
import com.example.ui.theme.GunmetalElevated
import com.example.ui.theme.GunmetalPanel
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ScarletGlow
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalCrimson
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SilverText
import com.example.ui.theme.SteelBorder
import com.example.ui.theme.SteelBorderBright
import com.example.ui.theme.TitaniumText
import com.example.ui.theme.VoidBlack

@Composable
fun AssistantScreen(
    settings: UltronSettings,
    messages: List<ChatMessageEntity>,
    sessionSummary: String,
    assistantState: AssistantState,
    connectionState: GeminiConnectionState,
    micAmplitude: Float,
    liveTranscript: String,
    statusBanner: String?,
    isWakeServiceRunning: Boolean,
    isRecordingScreen: Boolean,
    captureStatus: String?,
    onMicClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onStopListening: () -> Unit,
    onListenAgain: () -> Unit,
    onSendText: (String) -> Unit,
    onToggleWakeWord: () -> Unit,
    onOpenSettings: () -> Unit,
    onClearChat: () -> Unit,
    onNewSession: () -> Unit,
    onStopRecording: () -> Unit,
    onDismissBanner: () -> Unit,
    onClearCaptureStatus: () -> Unit,
    onDismissUnexpectedStop: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    var inputText by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.size - 1)
        }
    }

    Scaffold(
        containerColor = VoidBlack,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            UltronTopTelemetryBar(
                connectionState = connectionState,
                wakeActive = settings.wakeWordEnabled && isWakeServiceRunning,
                wakeEnabledSetting = settings.wakeWordEnabled,
                onToggleWakeWord = onToggleWakeWord,
                onNewSession = onNewSession,
                onClearChat = onClearChat,
                onOpenSettings = onOpenSettings
            )
        }
    ) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(VoidBlack, ObsidianSurface, VoidBlack)
                    )
                )
                .padding(innerPadding)
        ) {
            val isExpanded = maxWidth >= 700.dp

            if (isExpanded) {
                Row(
                    modifier = Modifier.fillMaxSize()
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .weight(0.42f)
                            .fillMaxHeight()
                            .padding(16.dp)
                    ) {
                        UltronOrbVisualizer(
                            assistantState = assistantState,
                            micAmplitude = micAmplitude,
                            liveTranscript = liveTranscript,
                            lowMemoryMode = settings.lowMemoryMode,
                            orbSize = 210.dp,
                            onMicClick = onMicClick,
                            onStopSpeaking = onStopSpeaking,
                            onStopListening = onStopListening,
                            onListenAgain = onListenAgain
                        )
                    }

                    Column(
                        modifier = Modifier
                            .weight(0.58f)
                            .fillMaxHeight()
                    ) {
                        AlertBanners(
                            connectionState = connectionState,
                            unexpectedServiceStop = settings.unexpectedServiceStop,
                            isRecordingScreen = isRecordingScreen,
                            captureStatus = captureStatus,
                            statusBanner = statusBanner,
                            onOpenSettings = onOpenSettings,
                            onOpenBatterySettings = onOpenBatterySettings,
                            onDismissUnexpectedStop = onDismissUnexpectedStop,
                            onStopRecording = onStopRecording,
                            onClearCaptureStatus = onClearCaptureStatus,
                            onDismissBanner = onDismissBanner
                        )

                        ConversationArea(
                            messages = messages,
                            sessionSummary = sessionSummary,
                            assistantState = assistantState,
                            listState = listState,
                            onQuickCommand = onSendText,
                            modifier = Modifier.weight(1f)
                        )

                        CommandInputBar(
                            text = inputText,
                            onTextChange = { inputText = it },
                            onSend = {
                                if (inputText.isNotBlank()) {
                                    onSendText(inputText)
                                    inputText = ""
                                }
                            },
                            onMicClick = onMicClick
                        )
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                ) {
                    AlertBanners(
                        connectionState = connectionState,
                        unexpectedServiceStop = settings.unexpectedServiceStop,
                        isRecordingScreen = isRecordingScreen,
                        captureStatus = captureStatus,
                        statusBanner = statusBanner,
                        onOpenSettings = onOpenSettings,
                        onOpenBatterySettings = onOpenBatterySettings,
                        onDismissUnexpectedStop = onDismissUnexpectedStop,
                        onStopRecording = onStopRecording,
                        onClearCaptureStatus = onClearCaptureStatus,
                        onDismissBanner = onDismissBanner
                    )

                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 6.dp)
                    ) {
                        UltronOrbVisualizer(
                            assistantState = assistantState,
                            micAmplitude = micAmplitude,
                            liveTranscript = liveTranscript,
                            lowMemoryMode = settings.lowMemoryMode,
                            orbSize = 152.dp,
                            onMicClick = onMicClick,
                            onStopSpeaking = onStopSpeaking,
                            onStopListening = onStopListening,
                            onListenAgain = onListenAgain
                        )
                    }

                    ConversationArea(
                        messages = messages,
                        sessionSummary = sessionSummary,
                        assistantState = assistantState,
                        listState = listState,
                        onQuickCommand = onSendText,
                        modifier = Modifier.weight(1f)
                    )

                    CommandInputBar(
                        text = inputText,
                        onTextChange = { inputText = it },
                        onSend = {
                            if (inputText.isNotBlank()) {
                                onSendText(inputText)
                                inputText = ""
                            }
                        },
                        onMicClick = onMicClick
                    )
                }
            }
        }
    }
}

@Composable
private fun UltronTopTelemetryBar(
    connectionState: GeminiConnectionState,
    wakeActive: Boolean,
    wakeEnabledSetting: Boolean,
    onToggleWakeWord: () -> Unit,
    onNewSession: () -> Unit,
    onClearChat: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Surface(
        color = ObsidianSurface,
        border = BorderStroke(1.dp, SteelBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(CrimsonCore)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.brand_ultron),
                        style = MaterialTheme.typography.headlineSmall,
                        color = TitaniumText
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = onNewSession,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("new_session_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.AddComment,
                            contentDescription = "Start fresh conversation",
                            tint = SilverText
                        )
                    }
                    IconButton(
                        onClick = onClearChat,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_clear_chat),
                            tint = SilverText
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = TitaniumText
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 14.dp, end = 14.dp, bottom = 10.dp)
            ) {
                // Gemini Connection Status Pill
                val connColor = when (connectionState) {
                    GeminiConnectionState.LIVE_CONNECTED, GeminiConnectionState.REST_READY -> SignalEmerald
                    GeminiConnectionState.CONNECTING -> SignalAmber
                    GeminiConnectionState.RATE_LIMITED, GeminiConnectionState.AUTH_ERROR,
                    GeminiConnectionState.NO_KEY, GeminiConnectionState.NETWORK_ERROR -> SignalCrimson
                    GeminiConnectionState.DISCONNECTED -> AshText
                }
                Surface(
                    color = GunmetalPanel,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, connColor.copy(alpha = 0.55f)),
                    modifier = Modifier.testTag("gemini_status_pill")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(connColor)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "GEMINI: ${connectionState.label}",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverText
                        )
                    }
                }

                // Wake-Word Toggle Chip
                val wakeColor = if (wakeActive) SignalEmerald else if (wakeEnabledSetting) SignalAmber else AshText
                Surface(
                    color = if (wakeActive) EmberDark.copy(alpha = 0.65f) else GunmetalPanel,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, wakeColor.copy(alpha = 0.6f)),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onToggleWakeWord)
                        .testTag("wake_word_toggle_chip")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Hearing,
                            contentDescription = "Wake word status",
                            tint = wakeColor,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = if (wakeActive) "WAKE: ON" else "WAKE: OFF",
                            style = MaterialTheme.typography.labelSmall,
                            color = TitaniumText
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AlertBanners(
    connectionState: GeminiConnectionState,
    unexpectedServiceStop: Boolean,
    isRecordingScreen: Boolean,
    captureStatus: String?,
    statusBanner: String?,
    onOpenSettings: () -> Unit,
    onOpenBatterySettings: () -> Unit,
    onDismissUnexpectedStop: () -> Unit,
    onStopRecording: () -> Unit,
    onClearCaptureStatus: () -> Unit,
    onDismissBanner: () -> Unit
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        if (isRecordingScreen) {
            Surface(
                color = EmberDark,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, ScarletGlow)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.FiberManualRecord,
                            contentDescription = "Screen recording active",
                            tint = ScarletGlow,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Screen recording in progress",
                            style = MaterialTheme.typography.labelMedium,
                            color = TitaniumText
                        )
                    }
                    TextButton(
                        onClick = onStopRecording,
                        colors = ButtonDefaults.textButtonColors(contentColor = ScarletGlow),
                        modifier = Modifier.testTag("stop_screen_recording_banner_btn")
                    ) {
                        Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("STOP")
                    }
                }
            }
        }

        if (connectionState == GeminiConnectionState.NO_KEY) {
            Surface(
                color = GunmetalPanel,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.6f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Add a Gemini API key in Settings for AI voice & chat.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverText,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("banner_add_key_btn")
                    ) {
                        Text("ADD KEY", color = ScarletGlow)
                    }
                }
            }
        }

        if (unexpectedServiceStop) {
            Surface(
                color = GunmetalPanel,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, SignalAmber)
            ) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = SignalAmber,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Background wake listening was stopped by Android/battery saver.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TitaniumText,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(onClick = onOpenBatterySettings) {
                            Text("Battery Settings", color = ScarletGlow)
                        }
                        TextButton(onClick = onDismissUnexpectedStop) {
                            Text("Dismiss", color = AshText)
                        }
                    }
                }
            }
        }

        AnimatedVisibility(visible = !captureStatus.isNullOrBlank()) {
            Surface(
                color = GunmetalPanel,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, SignalEmerald.copy(alpha = 0.5f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = captureStatus.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverText,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(onClick = onClearCaptureStatus) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = AshText)
                    }
                }
            }
        }

        AnimatedVisibility(visible = !statusBanner.isNullOrBlank()) {
            Surface(
                color = GunmetalPanel,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, CrimsonCore.copy(alpha = 0.5f))
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = statusBanner.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverText,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismissBanner) {
                        Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = AshText)
                    }
                }
            }
        }
    }
}

@Composable
private fun ConversationArea(
    messages: List<ChatMessageEntity>,
    sessionSummary: String,
    assistantState: AssistantState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onQuickCommand: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (assistantState == AssistantState.THINKING) {
            LinearProgressIndicator(
                color = ScarletGlow,
                trackColor = GunmetalPanel,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .testTag("thinking_indicator")
            )
        }

        if (messages.isEmpty()) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                EmptyAssistantStarter(onSuggestionClick = onQuickCommand)
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("conversation_list")
            ) {
                if (sessionSummary.isNotBlank()) {
                    item(key = "summary_header") {
                        ContextSummaryBanner(summary = sessionSummary)
                    }
                }
                items(items = messages, key = { it.id }) { msg ->
                    ChatMessageCard(message = msg)
                }
            }
        }
    }
}

@Composable
private fun CommandInputBar(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onMicClick: () -> Unit
) {
    Surface(
        color = ObsidianSurface,
        border = BorderStroke(1.dp, SteelBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            OutlinedTextField(
                value = text,
                onValueChange = onTextChange,
                placeholder = {
                    Text(
                        text = stringResource(R.string.input_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = AshText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(onSend = { onSend() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = GunmetalPanel,
                    unfocusedContainerColor = GunmetalPanel,
                    focusedBorderColor = CrimsonCore,
                    unfocusedBorderColor = SteelBorderBright,
                    focusedTextColor = TitaniumText,
                    unfocusedTextColor = TitaniumText,
                    cursorColor = ScarletGlow
                ),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("message_input_field")
            )

            FilledIconButton(
                onClick = onMicClick,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = GunmetalElevated,
                    contentColor = TitaniumText
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("input_mic_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Mic,
                    contentDescription = stringResource(R.string.cd_mic_button)
                )
            }

            FilledIconButton(
                onClick = onSend,
                enabled = text.isNotBlank(),
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = CrimsonCore,
                    contentColor = TitaniumText,
                    disabledContainerColor = GunmetalPanel,
                    disabledContentColor = AshText
                ),
                modifier = Modifier
                    .size(48.dp)
                    .testTag("send_message_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.cd_send_message)
                )
            }
        }
    }
}
