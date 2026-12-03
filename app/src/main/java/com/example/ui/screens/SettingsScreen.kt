package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.GeminiCatalog
import com.example.data.local.ApiKeyEntry
import com.example.data.local.UltronSettings
import com.example.ui.KeyActionFeedback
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
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: UltronSettings,
    apiKeys: List<ApiKeyEntry>,
    keyFeedback: KeyActionFeedback?,
    testingKeyId: String?,
    hasMicPermission: Boolean,
    hasNotificationPermission: Boolean,
    hasWriteSettingsPermission: Boolean,
    isWakeServiceRunning: Boolean,
    ramSummary: String,
    onBack: () -> Unit,
    onAddApiKey: (label: String, key: String) -> Unit,
    onTestApiKey: (ApiKeyEntry) -> Unit,
    onSelectActiveKey: (String) -> Unit,
    onToggleKeyEnabled: (String, Boolean) -> Unit,
    onDeleteKey: (String) -> Unit,
    onDismissKeyFeedback: () -> Unit,
    onSetAutoFailover: (Boolean) -> Unit,
    onSetProxyConfig: (Boolean, String) -> Unit,
    onSetUseLiveApi: (Boolean) -> Unit,
    onSetLiveModel: (String) -> Unit,
    onSetTextModel: (String) -> Unit,
    onSetVoiceName: (String) -> Unit,
    onSetLanguageCode: (String) -> Unit,
    onSetPreferBluetooth: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onSetLowMemoryMode: (Boolean) -> Unit,
    onSetContextLength: (Int) -> Unit,
    onClearConversation: () -> Unit,
    onStartFreshSession: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onOpenWriteSettings: () -> Unit,
    onOpenBatteryOptimizationSettings: () -> Unit
) {
    var keyLabelInput by rememberSaveable { mutableStateOf("") }
    var rawKeyInput by rememberSaveable { mutableStateOf("") }
    var showRawKey by rememberSaveable { mutableStateOf(false) }
    var proxyUrlInput by rememberSaveable(settings.backendProxyUrl) {
        mutableStateOf(settings.backendProxyUrl)
    }

    Scaffold(
        containerColor = VoidBlack,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "SYSTEM SETTINGS",
                        style = MaterialTheme.typography.headlineSmall,
                        color = TitaniumText
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("settings_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                            tint = TitaniumText
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = ObsidianSurface)
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(116.dp)
                        .clip(RoundedCornerShape(16.dp))
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.img_ultron_banner),
                        contentDescription = "Ultron command interface banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        VoidBlack.copy(alpha = 0.88f),
                                        VoidBlack.copy(alpha = 0.45f)
                                    )
                                )
                            )
                    )
                    Column(
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "ULTRON CORE",
                            style = MaterialTheme.typography.headlineSmall,
                            color = ScarletGlow
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = ramSummary,
                            style = MaterialTheme.typography.labelMedium,
                            color = TitaniumText
                        )
                        Text(
                            text = "Keystore Encrypted • Android 10+ Optimized",
                            style = MaterialTheme.typography.labelSmall,
                            color = SilverText
                        )
                    }
                }
            }

            // 1. GEMINI API KEY VAULT & PROXY
            item {
                SettingsSectionCard(
                    title = "GEMINI API KEYS & SECURITY",
                    icon = Icons.Default.Key
                ) {
                    Text(
                        text = "Keys are encrypted with Android Keystore AES-256-GCM and never logged. Add multiple keys for automatic rate-limit failover, or enable a backend proxy for production.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = AshText
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = keyLabelInput,
                        onValueChange = { keyLabelInput = it },
                        label = { Text("Key Label (e.g. Primary, Backup)") },
                        singleLine = true,
                        colors = ultronTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("api_key_label_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = rawKeyInput,
                        onValueChange = { rawKeyInput = it },
                        label = { Text("Gemini API Key") },
                        singleLine = true,
                        visualTransformation = if (showRawKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { showRawKey = !showRawKey }) {
                                Icon(
                                    imageVector = if (showRawKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = "Toggle key visibility",
                                    tint = AshText
                                )
                            }
                        },
                        colors = ultronTextFieldColors(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("api_key_secret_input")
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    Button(
                        onClick = {
                            onAddApiKey(keyLabelInput, rawKeyInput)
                            keyLabelInput = ""
                            rawKeyInput = ""
                        },
                        enabled = rawKeyInput.isNotBlank(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = CrimsonCore,
                            contentColor = TitaniumText
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_api_key_button")
                    ) {
                        Text("SAVE KEY SECURELY")
                    }

                    if (keyFeedback != null) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            color = if (keyFeedback.isError) EmberDark else GunmetalElevated,
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                1.dp,
                                if (keyFeedback.isError) SignalCrimson else SignalEmerald
                            )
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Text(
                                    text = keyFeedback.message,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TitaniumText,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(onClick = onDismissKeyFeedback) {
                                    Text("OK", color = ScarletGlow)
                                }
                            }
                        }
                    }

                    if (apiKeys.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        apiKeys.forEach { entry ->
                            Surface(
                                color = GunmetalElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    1.dp,
                                    if (entry.isActive) CrimsonCore else SteelBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = entry.label,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = TitaniumText
                                                )
                                                if (entry.isActive) {
                                                    Spacer(modifier = Modifier.width(8.dp))
                                                    Text(
                                                        text = "ACTIVE",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = ScarletGlow
                                                    )
                                                }
                                            }
                                            Text(
                                                text = "${entry.maskedPreview} • ${entry.lastStatus}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AshText
                                            )
                                        }
                                        Switch(
                                            checked = entry.isEnabled,
                                            onCheckedChange = { onToggleKeyEnabled(entry.id, it) },
                                            colors = ultronSwitchColors()
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (!entry.isActive && entry.isEnabled) {
                                            OutlinedButton(
                                                onClick = { onSelectActiveKey(entry.id) },
                                                border = BorderStroke(1.dp, SteelBorderBright),
                                                modifier = Modifier.height(40.dp)
                                            ) {
                                                Text("Set Active", style = MaterialTheme.typography.labelSmall, color = TitaniumText)
                                            }
                                        }
                                        OutlinedButton(
                                            onClick = { onTestApiKey(entry) },
                                            enabled = testingKeyId != entry.id,
                                            border = BorderStroke(1.dp, SteelBorderBright),
                                            modifier = Modifier.height(40.dp)
                                        ) {
                                            if (testingKeyId == entry.id) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(14.dp),
                                                    strokeWidth = 2.dp,
                                                    color = ScarletGlow
                                                )
                                            } else {
                                                Text("Test", style = MaterialTheme.typography.labelSmall, color = SilverText)
                                            }
                                        }
                                        Spacer(modifier = Modifier.weight(1f))
                                        IconButton(
                                            onClick = { onDeleteKey(entry.id) },
                                            modifier = Modifier.size(48.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete API key",
                                                tint = SignalCrimson
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    SettingsToggleRow(
                        title = "Auto-Failover Keys on Rate Limit",
                        subtitle = "Automatically switch to backup key on HTTP 429.",
                        checked = settings.autoFailoverKeys,
                        onCheckedChange = onSetAutoFailover
                    )

                    HorizontalDivider(color = SteelBorder, modifier = Modifier.padding(vertical = 8.dp))

                    SettingsToggleRow(
                        title = "Production Backend Proxy",
                        subtitle = "Recommended for production so API keys stay off the APK/device.",
                        checked = settings.useBackendProxy,
                        onCheckedChange = { onSetProxyConfig(it, proxyUrlInput) }
                    )

                    if (settings.useBackendProxy) {
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedTextField(
                            value = proxyUrlInput,
                            onValueChange = { proxyUrlInput = it },
                            label = { Text("Proxy Base URL (https://...)") },
                            singleLine = true,
                            colors = ultronTextFieldColors(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = { onSetProxyConfig(true, proxyUrlInput) },
                            border = BorderStroke(1.dp, CrimsonCore),
                            modifier = Modifier.height(44.dp)
                        ) {
                            Text("Save Proxy URL", color = TitaniumText)
                        }
                    }
                }
            }

            // 2. VOICE & GEMINI LIVE
            item {
                SettingsSectionCard(
                    title = "VOICE & GEMINI LIVE",
                    icon = Icons.Default.Mic
                ) {
                    SettingsToggleRow(
                        title = "Gemini Live Real-Time Audio",
                        subtitle = "Bidirectional low-latency voice WebSocket (falls back to STT+TTS on timeout).",
                        checked = settings.useLiveApi,
                        onCheckedChange = onSetUseLiveApi
                    )

                    SettingsToggleRow(
                        title = "Prefer Bluetooth Speaker / Headset",
                        subtitle = "Route Ultron replies to connected Bluetooth audio when available.",
                        checked = settings.preferBluetoothAudio,
                        onCheckedChange = onSetPreferBluetooth
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Voice Profile", style = MaterialTheme.typography.titleSmall, color = SilverText)
                    Spacer(modifier = Modifier.height(6.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        GeminiCatalog.voices.forEach { voice ->
                            val selected = settings.voiceName == voice.name
                            FilterChip(
                                selected = selected,
                                onClick = { onSetVoiceName(voice.name) },
                                label = { Text(voice.name) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = EmberDark,
                                    selectedLabelColor = ScarletGlow,
                                    containerColor = GunmetalElevated,
                                    labelColor = SilverText
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = selected,
                                    borderColor = SteelBorder,
                                    selectedBorderColor = CrimsonCore
                                )
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Speech & Language (English / Hindi / Hinglish)", style = MaterialTheme.typography.titleSmall, color = SilverText)
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GeminiCatalog.languages.forEach { lang ->
                            SelectableOptionRow(
                                label = lang.label,
                                selected = settings.languageCode == lang.code,
                                onClick = { onSetLanguageCode(lang.code) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Gemini Live Model", style = MaterialTheme.typography.titleSmall, color = SilverText)
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GeminiCatalog.liveModels.forEach { model ->
                            SelectableOptionRow(
                                label = model.label,
                                selected = settings.liveModelId == model.id,
                                onClick = { onSetLiveModel(model.id) }
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Text & Fallback Model", style = MaterialTheme.typography.titleSmall, color = SilverText)
                    Spacer(modifier = Modifier.height(6.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        GeminiCatalog.textModels.forEach { model ->
                            SelectableOptionRow(
                                label = model.label,
                                selected = settings.textModelId == model.id,
                                onClick = { onSetTextModel(model.id) }
                            )
                        }
                    }
                }
            }

            // 3. WAKE WORD & BACKGROUND BATTERY LIMITATIONS
            item {
                SettingsSectionCard(
                    title = "WAKE-WORD & BACKGROUND SERVICE",
                    icon = Icons.Default.BatteryChargingFull
                ) {
                    SettingsToggleRow(
                        title = "\"ULTRON\" Wake-Word Listening",
                        subtitle = if (isWakeServiceRunning) {
                            "Foreground microphone service is active."
                        } else {
                            "Detects \"Ultron\" locally via low-CPU voice activity gate without streaming idle audio to Gemini."
                        },
                        checked = settings.wakeWordEnabled,
                        onCheckedChange = onToggleWakeWord
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        color = GunmetalElevated,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, SignalAmber.copy(alpha = 0.4f))
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "ANDROID 10 & REALME C11 LIMITATIONS",
                                style = MaterialTheme.typography.labelSmall,
                                color = SignalAmber
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "• Background listening starts only when you turn it on while Ultron is open.\n• Wake-word listening does not survive Force Stop or device reboot.\n• Realme ColorOS / Android 10 aggressive RAM savers may stop background services. Exempt Ultron in Battery Optimization and lock it in Recents for best uptime.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = SilverText
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = onOpenBatteryOptimizationSettings,
                                border = BorderStroke(1.dp, SteelBorderBright),
                                modifier = Modifier.height(44.dp)
                            ) {
                                Text("Open Battery Optimization Settings", color = TitaniumText)
                            }
                        }
                    }
                }
            }

            // 4. PERMISSIONS
            item {
                SettingsSectionCard(
                    title = "ANDROID PERMISSIONS",
                    icon = Icons.Default.Security
                ) {
                    PermissionStatusRow(
                        title = "Microphone (RECORD_AUDIO)",
                        granted = hasMicPermission,
                        actionLabel = "Grant",
                        onAction = onRequestMicPermission
                    )
                    PermissionStatusRow(
                        title = "Notifications (Foreground Controls)",
                        granted = hasNotificationPermission,
                        actionLabel = "Grant",
                        onAction = onRequestNotificationPermission
                    )
                    PermissionStatusRow(
                        title = "System Brightness (WRITE_SETTINGS)",
                        granted = hasWriteSettingsPermission,
                        actionLabel = "Configure",
                        onAction = onOpenWriteSettings
                    )
                }
            }

            // 5. PERFORMANCE & CONVERSATION MEMORY
            item {
                SettingsSectionCard(
                    title = "PERFORMANCE & MEMORY",
                    icon = Icons.Default.Memory
                ) {
                    SettingsToggleRow(
                        title = "Low-Memory Mode (2GB RAM Optimized)",
                        subtitle = "Disables continuous glow/ring animations and minimizes UI overhead for Realme C11.",
                        checked = settings.lowMemoryMode,
                        onCheckedChange = onSetLowMemoryMode
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Context Window Length: ${settings.contextLength} messages (auto-summarizes older turns)",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SilverText
                    )
                    Slider(
                        value = settings.contextLength.toFloat(),
                        onValueChange = { onSetContextLength(it.roundToInt()) },
                        valueRange = 6f..30f,
                        steps = 11,
                        colors = SliderDefaults.colors(
                            thumbColor = ScarletGlow,
                            activeTrackColor = CrimsonCore,
                            inactiveTrackColor = SteelBorder
                        )
                    )

                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        OutlinedButton(
                            onClick = onStartFreshSession,
                            border = BorderStroke(1.dp, SteelBorderBright),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Text("New Session", color = TitaniumText)
                        }
                        OutlinedButton(
                            onClick = onClearConversation,
                            border = BorderStroke(1.dp, SignalCrimson.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("settings_clear_history_btn")
                        ) {
                            Text("Clear History", color = ScarletGlow)
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    Surface(
        color = ObsidianSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, SteelBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = CrimsonCore,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = ScarletGlow
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, color = TitaniumText)
            Text(text = subtitle, style = MaterialTheme.typography.bodyMedium, color = AshText)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = ultronSwitchColors()
        )
    }
}

@Composable
private fun SelectableOptionRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) EmberDark.copy(alpha = 0.65f) else GunmetalPanel,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) CrimsonCore else SteelBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                color = if (selected) TitaniumText else SilverText
            )
            if (selected) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Selected",
                    tint = ScarletGlow,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun PermissionStatusRow(
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, color = TitaniumText)
            Text(
                text = if (granted) "Granted" else "Not granted",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) SignalEmerald else SignalAmber
            )
        }
        if (!granted) {
            OutlinedButton(
                onClick = onAction,
                border = BorderStroke(1.dp, CrimsonCore),
                modifier = Modifier.height(40.dp)
            ) {
                Text(actionLabel, color = ScarletGlow)
            }
        }
    }
}

@Composable
private fun ultronTextFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = GunmetalPanel,
    unfocusedContainerColor = GunmetalPanel,
    focusedBorderColor = CrimsonCore,
    unfocusedBorderColor = SteelBorderBright,
    focusedTextColor = TitaniumText,
    unfocusedTextColor = TitaniumText,
    focusedLabelColor = ScarletGlow,
    unfocusedLabelColor = AshText,
    cursorColor = ScarletGlow
)

@Composable
private fun ultronSwitchColors() = SwitchDefaults.colors(
    checkedThumbColor = TitaniumText,
    checkedTrackColor = CrimsonCore,
    uncheckedThumbColor = AshText,
    uncheckedTrackColor = GunmetalElevated,
    uncheckedBorderColor = SteelBorderBright
)
