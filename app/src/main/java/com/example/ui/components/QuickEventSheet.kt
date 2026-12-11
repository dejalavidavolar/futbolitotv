package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.model.EventBannerType
import com.example.model.MatchState
import com.example.ui.theme.CardAmber
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.MutedSlate
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SlateOutline
import com.example.ui.theme.SoftSilver

/**
 * Fast 1-second modal to launch a Goal, Yellow Card, or Red Card broadcast banner
 * for either team with optional player name/number.
 */
@Composable
fun QuickEventDialog(
    eventType: EventBannerType,
    match: MatchState,
    onDismiss: () -> Unit,
    onConfirm: (isHome: Boolean, playerLabel: String) -> Unit,
) {
    var selectedHome by remember { mutableStateOf(true) }
    var playerLabel by remember { mutableStateOf("") }

    val title = when (eventType) {
        EventBannerType.GOAL -> stringResource(R.string.banner_goal_title)
        EventBannerType.YELLOW_CARD -> stringResource(R.string.banner_yellow_card_title)
        EventBannerType.RED_CARD -> stringResource(R.string.banner_red_card_title)
        else -> "Evento en vivo"
    }
    val accent = when (eventType) {
        EventBannerType.GOAL -> PitchEmerald
        EventBannerType.YELLOW_CARD -> CardAmber
        EventBannerType.RED_CARD -> LiveCrimson
        else -> PitchEmerald
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = ObsidianSurface,
        titleContentColor = accent,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    TeamPickChip(
                        name = match.home.name,
                        colorArgb = match.home.colorArgb,
                        selected = selectedHome,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedHome = true },
                    )
                    TeamPickChip(
                        name = match.away.name,
                        colorArgb = match.away.colorArgb,
                        selected = !selectedHome,
                        modifier = Modifier.weight(1f),
                        onClick = { selectedHome = false },
                    )
                }

                OutlinedTextField(
                    value = playerLabel,
                    onValueChange = { playerLabel = it.take(28) },
                    label = { Text("Jugador / Dorsal (opcional)") },
                    placeholder = { Text("Ej: #10 Diego") },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = accent,
                        unfocusedBorderColor = SlateOutline,
                        focusedLabelColor = accent,
                        unfocusedLabelColor = MutedSlate,
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("quick_event_player_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(selectedHome, playerLabel.trim()) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = accent,
                    contentColor = if (eventType == EventBannerType.RED_CARD) Color.White else ObsidianBlack,
                ),
                modifier = Modifier.testTag("confirm_quick_event_button"),
            ) {
                Text("Mostrar en vivo", fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar", color = SoftSilver)
            }
        },
    )
}

@Composable
private fun TeamPickChip(
    name: String,
    colorArgb: Long,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val teamColor = Color(colorArgb)
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) teamColor.copy(alpha = 0.24f) else ObsidianContainer,
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) teamColor else SlateOutline,
        ),
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable { onClick() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier.padding(horizontal = 10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(teamColor),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}
