package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MessageSender
import com.example.ui.theme.AshText
import com.example.ui.theme.CrimsonCore
import com.example.ui.theme.EmberDark
import com.example.ui.theme.GunmetalElevated
import com.example.ui.theme.GunmetalPanel
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.ScarletGlow
import com.example.ui.theme.SilverText
import com.example.ui.theme.SteelBorder
import com.example.ui.theme.SteelBorderBright
import com.example.ui.theme.TitaniumText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ChatMessageCard(
    message: ChatMessageEntity,
    modifier: Modifier = Modifier
) {
    val sender = runCatching { MessageSender.valueOf(message.sender) }
        .getOrDefault(MessageSender.ULTRON)
    val timeText = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp))

    when (sender) {
        MessageSender.USER -> {
            Row(
                modifier = modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Surface(
                    color = GunmetalElevated,
                    shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
                    border = BorderStroke(1.dp, SteelBorderBright),
                    modifier = Modifier.widthIn(max = 310.dp)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        Text(
                            text = message.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = TitaniumText
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "YOU • $timeText",
                            style = MaterialTheme.typography.labelSmall,
                            color = AshText,
                            modifier = Modifier.align(Alignment.End)
                        )
                    }
                }
            }
        }

        MessageSender.SYSTEM_ACTION -> {
            Row(
                modifier = modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                Surface(
                    color = EmberDark.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CrimsonCore.copy(alpha = 0.5f)),
                    modifier = Modifier.widthIn(max = 320.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Bolt,
                            contentDescription = "Device command executed",
                            tint = ScarletGlow,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = (message.actionSummary ?: "DEVICE ACTION").uppercase(Locale.ROOT),
                                style = MaterialTheme.typography.labelSmall,
                                color = ScarletGlow
                            )
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = TitaniumText
                            )
                        }
                    }
                }
            }
        }

        MessageSender.ULTRON -> {
            Row(
                modifier = modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Start
            ) {
                Surface(
                    color = ObsidianSurface,
                    shape = RoundedCornerShape(4.dp, 16.dp, 16.dp, 16.dp),
                    border = BorderStroke(1.dp, SteelBorder),
                    modifier = Modifier.widthIn(max = 320.dp)
                ) {
                    Row(modifier = Modifier.padding(12.dp)) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(22.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(CrimsonCore)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "ULTRON",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ScarletGlow
                                )
                                Text(
                                    text = "• $timeText",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = AshText
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = message.text,
                                style = MaterialTheme.typography.bodyLarge,
                                color = SilverText
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ContextSummaryBanner(
    summary: String,
    modifier: Modifier = Modifier
) {
    if (summary.isBlank()) return
    Surface(
        color = GunmetalPanel,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, SteelBorder),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier.padding(12.dp)
        ) {
            Icon(
                imageVector = Icons.Default.Memory,
                contentDescription = "Conversation memory summary",
                tint = CrimsonCore,
                modifier = Modifier.size(16.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Column {
                Text(
                    text = "COMPACTED MEMORY CONTEXT",
                    style = MaterialTheme.typography.labelSmall,
                    color = CrimsonCore
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AshText
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmptyAssistantStarter(
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val suggestions = listOf(
        "Open YouTube",
        "Search YouTube for technology videos",
        "Set volume to 50%",
        "Set brightness to maximum",
        "Open Bluetooth settings",
        "Take a screenshot"
    )

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = "SYSTEM READY",
            style = MaterialTheme.typography.titleSmall,
            color = ScarletGlow
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "Speak in English, Hindi, or Hinglish — or tap a quick phone command below.",
            style = MaterialTheme.typography.bodyMedium,
            color = AshText
        )
        Spacer(modifier = Modifier.height(14.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            suggestions.forEach { cmd ->
                Surface(
                    color = GunmetalPanel,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, SteelBorderBright),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable { onSuggestionClick(cmd) }
                        .testTag("quick_cmd_${cmd.lowercase(Locale.ROOT).replace(" ", "_")}")
                ) {
                    Text(
                        text = cmd,
                        style = MaterialTheme.typography.labelMedium,
                        color = SilverText,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                    )
                }
            }
        }
    }
}
