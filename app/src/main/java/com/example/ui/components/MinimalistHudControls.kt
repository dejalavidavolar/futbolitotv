package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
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
 * Ultra-minimalist tap-to-reveal HUD:
 * - No top info bar (720p/eco/battery/temp removed)
 * - No top action bar (mic/switch camera removed)
 * - Eco Screen & Settings moved cleanly right above the bottom score/clock/live bar
 * - Tactile animated -/+ goal buttons with spring compression, glow & haptic feedback
 */
@Composable
fun MinimalistHudLayer(
    state: StudioUiState,
    onShowHud: () -> Unit,
    onHideHud: () -> Unit,
    onToggleEcoScreen: () -> Unit,
    onOpenSettings: (SetupTab) -> Unit,
    onSelectZoom: (Float) -> Unit,
    onAdjustScore: (isHome: Boolean, delta: Int) -> Unit,
    onToggleClock: () -> Unit,
    onToggleBroadcast: () -> Unit,
    onDismissError: () -> Unit,
    onDismissSavedNotice: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isSetupOpen = state.setupSheetTab != null
    val showHudControls = state.hudVisible && !state.ecoScreenActive && !isSetupOpen

    Box(modifier = modifier.fillMaxSize()) {
        // Landscape bottom-edge tap / swipe-up reveal zone when HUD is hidden
        // (keeps the rest of the camera viewfinder dedicated to tap-to-focus)
        if (!state.hudVisible && !state.ecoScreenActive && !isSetupOpen) {
            Box(
                contentAlignment = Alignment.BottomCenter,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(84.dp)
                    .testTag("bottom_hud_reveal_zone")
                    .pointerInput(onShowHud) {
                        detectTapGestures(onTap = { onShowHud() })
                    }
                    .pointerInput(onShowHud) {
                        var cumulativeUp = 0f
                        var triggered = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                cumulativeUp = 0f
                                triggered = false
                            },
                            onVerticalDrag = { _, dragAmount ->
                                cumulativeUp += dragAmount
                                if (!triggered && cumulativeUp < -18f) {
                                    triggered = true
                                    onShowHud()
                                }
                            },
                        )
                    }
                    .padding(bottom = 12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = ObsidianBlack.copy(alpha = 0.56f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                    ) {
                        // Subtle bottom pull-up handle
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(Color.White.copy(alpha = 0.42f)),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when (val conn = state.connectionState) {
                                is StreamConnectionState.Live -> {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(LiveCrimson),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    LiveElapsedText(liveState = conn)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "· ${stringResource(R.string.hint_live_bottom_reveal)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.78f),
                                    )
                                }
                                is StreamConnectionState.Reconnecting -> {
                                    Box(
                                        modifier = Modifier
                                            .size(7.dp)
                                            .clip(CircleShape)
                                            .background(CardAmber),
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.status_reconnecting, conn.attempt),
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = CardAmber,
                                    )
                                }
                                else -> {
                                    Text(
                                        text = stringResource(R.string.hint_tap_for_controls),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.82f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Confirmation toast when a local MP4 video finishes saving to Movies/Sueños TV
        AnimatedVisibility(
            visible = !state.lastSavedRecordingMessage.isNullOrBlank() && !state.ecoScreenActive,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 56.dp, start = 20.dp, end = 20.dp),
        ) {
            val notice = state.lastSavedRecordingMessage
            if (!notice.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = ObsidianBlack.copy(alpha = 0.90f),
                    border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.7f)),
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .clickable { onDismissSavedNotice() },
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = PitchEmerald,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = notice,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = Color.White,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        // Honest RTMP / YouTube Error Banner (only when an actual connection error happens)
        AnimatedVisibility(
            visible = state.connectionState is StreamConnectionState.Error && !state.ecoScreenActive,
            enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 60.dp, start = 20.dp, end = 20.dp),
        ) {
            val errState = state.connectionState as? StreamConnectionState.Error
            if (errState != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = LiveCrimson.copy(alpha = 0.92f),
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
                            text = errState.message,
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

        // Right-edge smooth Zoom Selector (glides out smoothly when Settings opens)
        AnimatedVisibility(
            visible = showHudControls,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(160)),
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
                        val bgColor by animateColorAsState(
                            targetValue = if (selected) PitchEmerald.copy(alpha = 0.28f) else Color.Transparent,
                            animationSpec = tween(220),
                            label = "zoom_bg",
                        )
                        val textColor by animateColorAsState(
                            targetValue = if (selected) PitchEmerald else Color.White.copy(alpha = 0.8f),
                            animationSpec = tween(220),
                            label = "zoom_text",
                        )
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(bgColor)
                                .clickable { onSelectZoom(ratio) },
                        ) {
                            Text(
                                text = label,
                                fontFamily = TelemetryMonoFont,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 11.sp,
                                color = textColor,
                            )
                        }
                    }
                }
            }
        }

        // Bottom Floating Studio Controls (glides smoothly out when Settings opens or HUD hides)
        AnimatedVisibility(
            visible = showHudControls,
            enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 2 },
            exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                slideOutVertically(tween(210, easing = FastOutSlowInEasing)) { it / 2 },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(onHideHud) {
                        var cumulativeDown = 0f
                        var triggered = false
                        detectVerticalDragGestures(
                            onDragStart = {
                                cumulativeDown = 0f
                                triggered = false
                            },
                            onVerticalDrag = { _, dragAmount ->
                                cumulativeDown += dragAmount
                                if (!triggered && cumulativeDown > 34f) {
                                    triggered = true
                                    onHideHud()
                                }
                            },
                        )
                    },
            ) {
                // Moved here: Only Pantalla Eco & Ajustes pills (clean & clutter-free!)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(bottom = 10.dp),
                ) {
                    HudUtilityPill(
                        label = stringResource(R.string.action_eco_screen),
                        icon = Icons.Filled.DarkMode,
                        iconTint = PitchEmerald,
                        tag = "eco_screen_button",
                        onClick = onToggleEcoScreen,
                    )
                    HudUtilityPill(
                        label = stringResource(R.string.action_settings),
                        icon = Icons.Filled.Tune,
                        iconTint = Color.White,
                        tag = "open_settings_button",
                        onClick = { onOpenSettings(SetupTab.MATCH) },
                    )
                }

                // Bottom Match Dock: Home -/+ | Clock Play/Pause + Transmitir | Away -/+
                Surface(
                    shape = RoundedCornerShape(26.dp),
                    color = ObsidianBlack.copy(alpha = 0.84f),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.widthIn(max = 620.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        // Home animated score stepper
                        AnimatedScoreStepper(
                            abbreviation = state.match.home.abbreviation,
                            accentColor = Color(state.match.home.colorArgb),
                            onDecrement = { onAdjustScore(true, -1) },
                            onIncrement = { onAdjustScore(true, 1) },
                            minusTag = "home_score_minus",
                            plusTag = "home_score_plus",
                        )

                        // Center: Clock toggle + Transmitir/Detener (no period button)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            AnimatedCircleButton(
                                icon = if (state.match.clockRunning) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = stringResource(
                                    if (state.match.clockRunning) R.string.action_pause_clock else R.string.action_play_clock,
                                ),
                                baseColor = ObsidianContainer,
                                pressedColor = PitchEmerald.copy(alpha = 0.35f),
                                borderColor = if (state.match.clockRunning) PitchEmerald.copy(alpha = 0.65f) else Color.White.copy(alpha = 0.14f),
                                iconTint = if (state.match.clockRunning) PitchEmerald else Color.White,
                                sizeDp = 48,
                                tag = "clock_toggle_button",
                                onClick = onToggleClock,
                            )

                            GoLiveButton(
                                connectionState = state.connectionState,
                                onClick = onToggleBroadcast,
                            )
                        }

                        // Away animated score stepper
                        AnimatedScoreStepper(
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
private fun HudUtilityPill(
    label: String,
    icon: ImageVector,
    iconTint: Color,
    tag: String,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessHigh),
        label = "utility_pill_scale",
    )

    Surface(
        shape = RoundedCornerShape(999.dp),
        color = ObsidianBlack.copy(alpha = 0.78f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
        modifier = Modifier
            .scale(scale)
            .testTag(tag)
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = PitchEmerald),
                onClick = onClick,
            ),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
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
private fun AnimatedScoreStepper(
    abbreviation: String,
    accentColor: Color,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    minusTag: String,
    plusTag: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .width(4.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(accentColor),
        )
        Text(
            text = abbreviation.take(3).uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = SoftSilver,
            maxLines = 1,
            overflow = TextOverflow.Clip,
        )
        AnimatedCircleButton(
            icon = Icons.Filled.Remove,
            contentDescription = "-1 $abbreviation",
            baseColor = ObsidianContainer,
            pressedColor = Color.White.copy(alpha = 0.25f),
            borderColor = Color.White.copy(alpha = 0.18f),
            iconTint = SoftSilver,
            sizeDp = 44,
            tag = minusTag,
            onClick = onDecrement,
        )
        AnimatedCircleButton(
            icon = Icons.Filled.Add,
            contentDescription = "+1 $abbreviation",
            baseColor = accentColor.copy(alpha = 0.28f),
            pressedColor = accentColor.copy(alpha = 0.85f),
            borderColor = accentColor.copy(alpha = 0.80f),
            iconTint = Color.White,
            sizeDp = 48,
            tag = plusTag,
            onClick = onIncrement,
        )
    }
}

@Composable
private fun AnimatedCircleButton(
    icon: ImageVector,
    contentDescription: String,
    baseColor: Color,
    pressedColor: Color,
    borderColor: Color,
    iconTint: Color,
    sizeDp: Int,
    tag: String,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.78f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessHigh,
        ),
        label = "btn_press_scale",
    )
    val bgColor by animateColorAsState(
        targetValue = if (isPressed) pressedColor else baseColor,
        animationSpec = tween(durationMillis = 90),
        label = "btn_press_bg",
    )
    val animatedBorder by animateColorAsState(
        targetValue = if (isPressed) Color.White else borderColor,
        animationSpec = tween(durationMillis = 90),
        label = "btn_press_border",
    )

    Surface(
        shape = CircleShape,
        color = bgColor,
        border = BorderStroke(if (isPressed) 2.dp else 1.2.dp, animatedBorder),
        modifier = Modifier
            .size(sizeDp.dp)
            .scale(scale)
            .testTag(tag)
            .clip(CircleShape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = true, color = Color.White),
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onClick()
                },
            ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size((sizeDp * 0.48f).dp),
            )
        }
    }
}

@Composable
private fun LiveElapsedText(liveState: StreamConnectionState.Live) {
    var elapsedSec by remember(liveState.startedAtMs) { mutableLongStateOf(0L) }
    LaunchedEffect(liveState.startedAtMs) {
        while (true) {
            elapsedSec = ((System.currentTimeMillis() - liveState.startedAtMs) / 1000L).coerceAtLeast(0L)
            delay(1_000L)
        }
    }
    val mins = elapsedSec / 60
    val secs = elapsedSec % 60
    val prefix = if (liveState.isSavingToDevice) {
        "${stringResource(R.string.status_live)} · REC"
    } else {
        stringResource(R.string.status_live)
    }
    Text(
        text = "$prefix %02d:%02d".format(mins, secs),
        style = MaterialTheme.typography.labelMedium,
        fontFamily = TelemetryMonoFont,
        fontWeight = FontWeight.Bold,
        color = Color.White,
    )
}

@Composable
private fun GoLiveButton(
    connectionState: StreamConnectionState,
    onClick: () -> Unit,
) {
    val isLive = connectionState is StreamConnectionState.Live
    val reconnecting = connectionState as? StreamConnectionState.Reconnecting
    val isConnecting = connectionState is StreamConnectionState.Connecting

    val containerColor = when {
        isLive -> LiveCrimson
        reconnecting != null -> CardAmber
        else -> PitchEmerald
    }
    val contentColor = if (isLive) Color.White else ObsidianBlack

    Button(
        onClick = onClick,
        shape = RoundedCornerShape(999.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp),
        modifier = Modifier
            .height(48.dp)
            .testTag("go_live_button"),
    ) {
        when {
            reconnecting != null -> {
                CircularProgressIndicator(
                    modifier = Modifier.size(15.dp),
                    strokeWidth = 2.dp,
                    color = ObsidianBlack,
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.status_reconnecting, reconnecting.attempt),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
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
                Spacer(modifier = Modifier.width(5.dp))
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
 * Exits immediately on a single tap anywhere on screen.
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
                    onTap = { onUnlock() },
                )
            },
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(24.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val reconnecting = state.connectionState as? StreamConnectionState.Reconnecting
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                state.connectionState is StreamConnectionState.Live -> LiveCrimson.copy(alpha = 0.65f)
                                reconnecting != null -> CardAmber.copy(alpha = 0.75f)
                                else -> PitchEmerald.copy(alpha = 0.55f)
                            },
                        ),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (reconnecting != null) {
                        stringResource(R.string.status_reconnecting, reconnecting.attempt)
                    } else {
                        stringResource(R.string.eco_mode_title)
                    },
                    style = MaterialTheme.typography.titleSmall,
                    color = if (reconnecting != null) CardAmber.copy(alpha = 0.80f) else Color.White.copy(alpha = 0.45f),
                )
            }

            Text(
                text = "${state.match.home.abbreviation} ${state.match.home.score} - ${state.match.away.score} ${state.match.away.abbreviation}  ·  ${state.match.formattedClock()}",
                fontFamily = TelemetryMonoFont,
                fontSize = 20.sp,
                color = Color.White.copy(alpha = 0.55f),
            )
        }
    }
}
