package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AssistantState
import com.example.ui.theme.AshText
import com.example.ui.theme.CrimsonCore
import com.example.ui.theme.CrimsonDim
import com.example.ui.theme.EmberDark
import com.example.ui.theme.GunmetalElevated
import com.example.ui.theme.GunmetalPanel
import com.example.ui.theme.ScarletGlow
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SilverText
import com.example.ui.theme.SteelBorder
import com.example.ui.theme.SteelBorderBright
import com.example.ui.theme.TitaniumText
import com.example.ui.theme.VoidBlack

@Composable
fun UltronOrbVisualizer(
    assistantState: AssistantState,
    micAmplitude: Float,
    liveTranscript: String,
    lowMemoryMode: Boolean,
    orbSize: Dp = 176.dp,
    onMicClick: () -> Unit,
    onStopSpeaking: () -> Unit,
    onStopListening: () -> Unit,
    onListenAgain: () -> Unit,
    modifier: Modifier = Modifier
) {
    val smoothedAmp by animateFloatAsState(
        targetValue = micAmplitude.coerceIn(0f, 1f),
        animationSpec = spring(stiffness = 320f),
        label = "amp"
    )

    // In lowMemoryMode (e.g. Realme C11 2GB RAM), keep rotation disabled to save GPU/CPU cycles
    val infiniteTransition = if (!lowMemoryMode) rememberInfiniteTransition(label = "hud") else null
    val rotationAngle = infiniteTransition?.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8000, easing = LinearEasing)
        ),
        label = "ringRot"
    )?.value ?: 0f

    val pulseFactor = infiniteTransition?.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )?.value ?: 1f

    val coreColor = when (assistantState) {
        AssistantState.LISTENING -> ScarletGlow
        AssistantState.SPEAKING -> CrimsonCore
        AssistantState.THINKING -> SignalAmber
        AssistantState.WAKE_STANDBY -> CrimsonDim
        AssistantState.IDLE -> SteelBorderBright
    }

    val stateLabel = when (assistantState) {
        AssistantState.IDLE -> "STANDBY // TAP MIC"
        AssistantState.WAKE_STANDBY -> "WAKE ACTIVE // SAY \"ULTRON\""
        AssistantState.LISTENING -> "LISTENING // LIVE AUDIO"
        AssistantState.THINKING -> "PROCESSING // GEMINI"
        AssistantState.SPEAKING -> "ULTRON SPEAKING"
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(orbSize)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxRadius = size.minDimension / 2f - 6.dp.toPx()

                // Ambient radial crimson core glow (subtle, no purple)
                if (!lowMemoryMode && assistantState != AssistantState.IDLE) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(coreColor.copy(alpha = 0.24f), Color.Transparent),
                            center = center,
                            radius = maxRadius * pulseFactor
                        ),
                        radius = maxRadius * pulseFactor,
                        center = center
                    )
                }

                // Outer metallic ring
                drawCircle(
                    color = SteelBorder,
                    radius = maxRadius,
                    center = center,
                    style = Stroke(width = 1.5.dp.toPx())
                )

                // Segmented HUD arc
                val arcRadius = maxRadius - 10.dp.toPx()
                val arcRectTopLeft = Offset(center.x - arcRadius, center.y - arcRadius)
                val arcSize = Size(arcRadius * 2f, arcRadius * 2f)
                val sweep = when (assistantState) {
                    AssistantState.LISTENING -> 110f + (smoothedAmp * 60f)
                    AssistantState.SPEAKING -> 130f
                    AssistantState.THINKING -> 95f
                    AssistantState.WAKE_STANDBY -> 60f
                    AssistantState.IDLE -> 35f
                }

                drawArc(
                    color = coreColor,
                    startAngle = rotationAngle,
                    sweepAngle = sweep,
                    useCenter = false,
                    topLeft = arcRectTopLeft,
                    size = arcSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )

                drawArc(
                    color = coreColor.copy(alpha = 0.55f),
                    startAngle = rotationAngle + 180f,
                    sweepAngle = sweep * 0.75f,
                    useCenter = false,
                    topLeft = arcRectTopLeft,
                    size = arcSize,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                )

                // Amplitude reactive inner ring when listening
                if (assistantState == AssistantState.LISTENING) {
                    val reactiveR = (maxRadius * 0.56f) + (smoothedAmp * 14.dp.toPx())
                    drawCircle(
                        color = ScarletGlow.copy(alpha = 0.45f),
                        radius = reactiveR,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            // Central interactive Microphone / Interrupt core button (76dp target >= 48dp)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(
                        brush = Brush.verticalGradient(
                            colors = if (assistantState == AssistantState.LISTENING || assistantState == AssistantState.SPEAKING) {
                                listOf(CrimsonCore, EmberDark)
                            } else {
                                listOf(GunmetalElevated, VoidBlack)
                            }
                        )
                    )
                    .border(
                        width = 1.5.dp,
                        color = if (assistantState == AssistantState.IDLE) SteelBorderBright else coreColor,
                        shape = CircleShape
                    )
                    .clickable(onClick = onMicClick)
                    .testTag("central_mic_button")
            ) {
                Icon(
                    imageVector = when (assistantState) {
                        AssistantState.LISTENING -> Icons.Default.Stop
                        AssistantState.SPEAKING -> Icons.Default.GraphicEq
                        else -> Icons.Default.Mic
                    },
                    contentDescription = if (assistantState == AssistantState.LISTENING) {
                        stringResource(R.string.cd_stop_listening)
                    } else {
                        stringResource(R.string.cd_mic_button)
                    },
                    tint = TitaniumText,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        Surface(
            color = GunmetalPanel,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.dp, coreColor.copy(alpha = 0.6f))
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(
                            when (assistantState) {
                                AssistantState.LISTENING, AssistantState.SPEAKING -> ScarletGlow
                                AssistantState.THINKING -> SignalAmber
                                AssistantState.WAKE_STANDBY -> SignalEmerald
                                AssistantState.IDLE -> AshText
                            }
                        )
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stateLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = TitaniumText
                )
            }
        }

        if (liveTranscript.isNotBlank()) {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = liveTranscript,
                style = MaterialTheme.typography.bodyMedium,
                color = SilverText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 24.dp)
            )
        }

        if (assistantState == AssistantState.SPEAKING || assistantState == AssistantState.LISTENING) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (assistantState == AssistantState.SPEAKING) {
                    FilledTonalButton(
                        onClick = onStopSpeaking,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = EmberDark,
                            contentColor = ScarletGlow
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("stop_speaking_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = stringResource(R.string.cd_stop_speaking),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop Speaking", style = MaterialTheme.typography.labelMedium)
                    }

                    OutlinedButton(
                        onClick = onListenAgain,
                        border = BorderStroke(1.dp, SteelBorderBright),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TitaniumText),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("listen_again_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.cd_listen_again),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Listen Again", style = MaterialTheme.typography.labelMedium)
                    }
                } else {
                    FilledTonalButton(
                        onClick = onStopListening,
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = EmberDark,
                            contentColor = ScarletGlow
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("stop_listening_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Stop,
                            contentDescription = stringResource(R.string.cd_stop_listening),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stop Listening", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
