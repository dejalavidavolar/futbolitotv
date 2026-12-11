package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.BatteryStd
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.SportsSoccer
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.DeviceHealthState
import com.example.model.EventBannerType
import com.example.model.SetupTab
import com.example.model.StreamConnectionState
import com.example.model.StudioUiState
import com.example.ui.theme.CardAmber
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.ObsidianContainer
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SoftSilver
import com.example.ui.theme.TelemetryMonoFont
import kotlinx.coroutines.delay

/**
 * Tap-to-reveal minimalist floating HUD.
 * When hidden, ZERO chrome clutters the viewfinder — only the live TV scoreboard and a subtle status indicator remain.
 */
@Composable
fun MinimalistHudLayer(
    state: StudioUiState,
    onToggleEcoScreen: () -> Unit,
    onToggleMic: () -> Unit,
    onSwitchCamera: () -> Unit,
    onOpenSettings: (SetupTab) -> Unit,
    onSelectZoom: (Float) -> Unit,
    onAdjustScore: (isHome: Boolean, delta: Int) -> Unit,
    onToggleClock: () -> Unit,
    onAdvancePeriod: () -> Unit,
    onToggleBroadcast: () -> Unit,
    onTriggerQuickEvent: (EventBannerType) -> Unit,
    onToggleLowerThird: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.fillMaxSize()) {
        // Subtle live/hint indicator when HUD is hidden
        AnimatedVisibility(
            visible = !state.hudVisible && !state.ecoScreenActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = ObsidianBlack.copy(alpha = 0.50f),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    if (state.connectionState is StreamConnectionState.Live) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(LiveCrimson),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        LiveElapsedText(startedAtMs = state.connectionState.startedAtMs)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "· Toca para controles",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.72f),
                        )
                    } else {
                        Text(
                            text = stringResource(R.string.hint_tap_for_controls),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.78f),
                        )
                    }
                }
            }
        }

        // Top Floating Studio Bar (appears/disappears on tap)
        AnimatedVisibility(
            visible = state.hudVisible && !state.ecoScreenActive,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 56.dp), // Clears top scoreboard & watermark cleanly
                ) {
                    // Left: Stream status + real telemetry pill
                    StreamTelemetryPill(
                        connectionState = state.connectionState,
                        health = state.deviceHealth,
                        presetBadge = state.streamSettings.energyPreset.badge,
                        onClick = { onOpenSettings(SetupTab.YOUTUBE_ECO) },
                    )

                    // Right: Minimalist 4-icon studio toolbar
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = ObsidianBlack.copy(alpha = 0.76f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        ) {
                            HudIconButton(
                                icon = Icons.Filled.DarkMode,
                                contentDescription = stringResource(R.string.action_eco_screen),
                                tint = PitchEmerald,
                                tag = "eco_screen_button",
                                onClick = onToggleEcoScreen,
                            )
                            HudIconButton(
                                icon = if (state.micMuted) Icons.Filled.MicOff else Icons.Filled.Mic,
                                contentDescription = stringResource(
                                    if (state.micMuted) R.string.action_unmute_mic else R.string.action_mute_mic,
                                ),
                                tint = if (state.micMuted) LiveCrimson else Color.White,
                                tag = "mic_toggle_button",
                                onClick = onToggleMic,
                            )
                            HudIconButton(
                                icon = Icons.Filled.Cameraswitch,
                                contentDescription = stringResource(R.string.action_switch_camera),
                                tint = Color.White,
                                tag = "switch_camera_button",
                                onClick = onSwitchCamera,
                            )
                            HudIconButton(
                                icon = Icons.Filled.Tune,
                                contentDescription = stringResource(R.string.action_settings),
                                tint = Color.White,
                                tag = "open_settings_button",
                                onClick = { onOpenSettings(SetupTab.MATCH) },
                            )
                        }
                    }
                }

                // Thermal warning banner (only when device gets genuinely hot)
                if (state.deviceHealth.isThermalHot) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = CardAmber.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, CardAmber.copy(alpha = 0.6f)),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Warning,
                                contentDescription = null,
                                tint = CardAmber,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.thermal_warning, state.deviceHealth.temperatureCelsius),
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                            )
                        }
                    }
                }

                // Honest RTMP Error Banner
                if (state.connectionState is StreamConnectionState.Error) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = LiveCrimson.copy(alpha = 0.90f),
                        modifier = Modifier.widthIn(max = 520.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = state.connectionState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = stringResource(R.string.action_configure_youtube),
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.28f))
                                    .clickable {
                                        onDismissError()
                                        onOpenSettings(SetupTab.YOUTUBE_ECO)
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        // Right-edge compact Zoom Selector (visible with HUD)
        AnimatedVisibility(
            visible = state.hudVisible && !state.ecoScreenActive,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = ObsidianBlack.copy(alpha = 0.68f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(vertical = 4.dp, horizontal = 4.dp),
                ) {
                    listOf(1.0f to "1x", 1.5f to "1.5", 2.0f to "2x").forEach { (ratio, label) ->
                        val selected = kotlin.math.abs(state.zoomRatio - ratio) < 0.2f
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(if (selected) PitchEmerald.copy(alpha = 0.24f) else Color.Transparent)
                                .clickable { onSelectZoom(ratio) },
                        ) {
                            Text(
                                text = label,
                                fontFamily = TelemetryMonoFont,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp,
                                color = if (selected) PitchEmerald else Color.White.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }
        }

        // Bottom Floating Match & Live Dock (appears/disappears on tap)
        AnimatedVisibility(
            visible = state.hudVisible && !state.ecoScreenActive,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Quick broadcast graphics triggers (1 tap!)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 10.dp),
                ) {
                    QuickEventPill(
                        label = stringResource(R.string.event_goal),
                        dotColor = PitchEmerald,
                        icon = Icons.Filled.SportsSoccer,
                        tag = "quick_goal_chip",
                        onClick = { onTriggerQuickEvent(EventBannerType.GOAL) },
                    )
                    QuickEventPill(
                        label = stringResource(R.string.event_yellow_card),
                        dotColor = CardAmber,
                        tag = "quick_yellow_chip",
                        onClick = { onTriggerQuickEvent(EventBannerType.YELLOW_CARD) },
                    )
                    QuickEventPill(
                        label = stringResource(R.string.event_red_card),
                        dotColor = LiveCrimson,
                        tag = "quick_red_chip",
                        onClick = { onTriggerQuickEvent(EventBannerType.RED_CARD) },
                    )
                    QuickEventPill(
                        label = stringResource(R.string.event_ticker),
                        dotColor = if (state.overlay.showLowerThird) PitchEmerald else SoftSilver,
                        icon = Icons.Filled.Campaign,
                        active = state.overlay.showLowerThird,
                        tag = "quick_ticker_chip",
                        onClick = onToggleLowerThird,
                    )
                }

                // Main Minimalist Score + Clock + Go Live Bar
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = ObsidianBlack.copy(alpha = 0.84f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.widthIn(max = 640.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        // Home quick stepper
                        QuickScoreStepper(
                            abbreviation = state.match.home.abbreviation,
                            accentColor = Color(state.match.home.colorArgb),
                            onDecrement = { onAdjustScore(true, -1) },
                            onIncrement = { onAdjustScore(true, 1) },
                            minusTag = "home_score_minus",
                            plusTag = "home_score_plus",
                        )

                        // Center: Clock toggle + Period + Iconic Live Button
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = ObsidianContainer,
                                modifier = Modifier
                                    .size(48.dp)
                                    .testTag("clock_toggle_button")
                                    .clip(CircleShape)
                                    .clickable { onToggleClock() },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (state.match.clockRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = stringResource(
                                            if (state.match.clockRunning) R.string.action_pause_clock else R.string.action_play_clock,
                                        ),
                                        tint = if (state.match.clockRunning) PitchEmerald else Color.White,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = ObsidianContainer,
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("period_button")
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onAdvancePeriod() },
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 10.dp),
                                ) {
                                    Text(
                                        text = state.match.period.shortLabel,
                                        fontFamily = TelemetryMonoFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = PitchEmerald,
                                    )
                                }
                            }

                            GoLiveButton(
                                connectionState = state.connectionState,
                                onClick = onToggleBroadcast,
                            )
                        }

                        // Away quick stepper
                        QuickScoreStepper(
                            abbreviation = state.match.away.abbreviation,
                            accentColor = Color(state.match.away.colorArgb),
                            onDecrement = { onAdjustScore(false, -1) },
                            onIncrement = { onAdjustScore(false, 1) },
                            minusTag = "away_score_minus",
                            plusTag = "away_score_plus",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StreamTelemetryPill(
    connectionState: StreamConnectionState,
    health: DeviceHealthState,
    presetBadge: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = ObsidianBlack.copy(alpha = 0.76f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
        modifier = Modifier
            .testTag("telemetry_pill")
            .clip(RoundedCornerShape(999.dp))
            .clickable { onClick() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            when (connectionState) {
                is StreamConnectionState.Live -> {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(LiveCrimson),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    LiveElapsedText(startedAtMs = connectionState.startedAtMs)
                    if (connectionState.bitrateKbps > 0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${connectionState.bitrateKbps} kbps",
                            style = MaterialTheme.typography.labelMedium,
                            color = PitchEmerald,
                        )
                    }
                }
                is StreamConnectionState.Connecting,
                is StreamConnectionState.Reconnecting -> {
                    CircularProgressIndicator(
                        modifier = Modifier.size(12.dp),
                        strokeWidth = 2.dp,
                        color = CardAmber,
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.status_connecting),
                        style = MaterialTheme.typography.labelMedium,
                        color = CardAmber,
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(PitchEmerald),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = presetBadge,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White,
                    )
                }
            }

            Spacer(modifier = Modifier.width(10.dp))
            Icon(
                imageVector = if (health.isCharging) Icons.Filled.BatteryChargingFull else Icons.Filled.BatteryStd,
                contentDescription = null,
                tint = when {
                    health.batteryPercent <= 15 -> LiveCrimson
                    health.isCharging -> PitchEmerald
                    else -> SoftSilver
                },
                modifier = Modifier.size(14.dp),
            )
            Spacer(modifier = Modifier.width(2.dp))
            Text(
                text = "${health.batteryPercent}% · ${health.temperatureCelsius}°C",
                style = MaterialTheme.typography.labelMedium,
                color = if (health.isThermalHot) CardAmber else SoftSilver,
            )
        }
    }
}

@Composable
private fun LiveElapsedText(startedAtMs: Long) {
    var elapsedSec by remember(startedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(startedAtMs) {
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - startedAtMs) / 1000L).coerceAtLeast(0L)
            delay(1_000L)
        }
    }
    val mins = elapsedSec / 60
    val secs = elapsedSec % 60
    Text(
        text = "EN VIVO %02d:%02d".format(mins, secs),
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = Color.White,
    )
}

@Composable
private fun HudIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    tag: String,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .size(48.dp)
            .testTag(tag),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun QuickEventPill(
    label: String,
    dotColor: Color,
    tag: String,
    icon: ImageVector? = null,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = if (active) PitchEmerald.copy(alpha = 0.22f) else ObsidianBlack.copy(alpha = 0.72f),
        border = BorderStroke(
            1.dp,
            if (active) PitchEmerald else Color.White.copy(alpha = 0.14f),
        ),
        modifier = Modifier
            .testTag(tag)
            .clip(RoundedCornerShape(999.dp))
            .clickable { onClick() },
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = dotColor,
                    modifier = Modifier.size(14.dp),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(width = 9.dp, height = 13.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(dotColor),
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = Color.White,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun QuickScoreStepper(
    abbreviation: String,
    accentColor: Color,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    minusTag: String,
    plusTag: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(24.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accentColor),
        )
        Text(
            text = abbreviation.take(3).uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = SoftSilver,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        Surface(
            shape = CircleShape,
            color = ObsidianContainer,
            modifier = Modifier
                .size(40.dp)
                .testTag(minusTag)
                .clip(CircleShape)
                .clickable { onDecrement() },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Remove,
                    contentDescription = "-1 $abbreviation",
                    tint = SoftSilver,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
        Surface(
            shape = CircleShape,
            color = accentColor.copy(alpha = 0.24f),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
            modifier = Modifier
                .size(44.dp)
                .testTag(plusTag)
                .clip(CircleShape)
                .clickable { onIncrement() },
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Filled.Add,
                    contentDescription = "+1 $abbreviation",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun GoLiveButton(
    connectionState: StreamConnectionState,
    onClick: () -> Unit,
) {
    val isLive = connectionState is StreamConnectionState.Live
    val isConnecting = connectionState is StreamConnectionState.Connecting ||
        connectionState is StreamConnectionState.Reconnecting

    Button(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isLive) LiveCrimson else PitchEmerald,
            contentColor = if (isLive) Color.White else ObsidianBlack,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
        modifier = Modifier
            .height(48.dp)
            .testTag("go_live_button"),
    ) {
        when {
            isConnecting -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = ObsidianBlack,
                )
            }
            isLive -> {
                Icon(
                    imageVector = Icons.Filled.Stop,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = stringResource(R.string.action_stop_live),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            else -> {
                Icon(
                    imageVector = Icons.Filled.FiberManualRecord,
                    contentDescription = null,
                    tint = LiveCrimson,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.action_go_live),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

/**
 * AMOLED Black-Out Battery Saver overlay while live streaming.
 * Keeps pixels off and window brightness minimal while preserving accidental-touch protection.
 */
@Composable
fun EcoScreenBlackoutOverlay(
    state: StudioUiState,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("eco_blackout_overlay")
            .pointerInput(Unit) {
                detectTapGestures(
                    onDoubleTap = { onUnlock() },
                    onLongPress = { onUnlock() },
                )
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.connectionState is StreamConnectionState.Live) {
                                LiveCrimson.copy(alpha = 0.65f)
                            } else {
                                PitchEmerald.copy(alpha = 0.55f)
                            },
                        ),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.eco_mode_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.White.copy(alpha = 0.45f),
                )
            }

            Text(
                text = "${state.match.home.abbreviation} ${state.match.home.score} - ${state.match.away.score} ${state.match.away.abbreviation}  ·  ${state.match.formattedClock()}",
                fontFamily = TelemetryMonoFont,
                fontSize = 20.sp,
                color = Color.White.copy(alpha = 0.55f),
            )

            Text(
                text = "${state.deviceHealth.batteryPercent}% · ${state.deviceHealth.temperatureCelsius}°C",
                style = MaterialTheme.typography.labelMedium,
                color = PitchEmerald.copy(alpha = 0.45f),
            )

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = stringResource(R.string.eco_mode_unlock),
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.35f),
            )
        }
    }
}
