package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.model.EventBannerType
import com.example.model.StreamConnectionState
import com.example.ui.components.BroadcastOverlayLayer
import com.example.ui.components.CameraViewfinder
import com.example.ui.components.EcoScreenBlackoutOverlay
import com.example.ui.components.MinimalistHudLayer
import com.example.ui.components.QuickEventDialog
import com.example.ui.components.SetupModalSheet
import com.example.ui.theme.CardAmber
import com.example.ui.theme.LiveCrimson
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.PitchEmerald
import com.example.ui.theme.SoftSilver
import com.example.viewmodel.StudioViewModel

@Composable
fun StudioScreen(
    viewModel: StudioViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        hasCameraPermission = grants[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        hasAudioPermission = grants[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    }

    // Request camera + microphone automatically on first launch if not granted
    LaunchedEffect(Unit) {
        if (!hasCameraPermission || !hasAudioPermission) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
            )
        }
    }

    // Manage screen keep-on, Eco Screen low brightness, and optional landscape lock
    DisposableEffect(activity, state.ecoScreenActive, state.streamSettings.lockLandscape) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (window != null) {
            val lp = window.attributes
            lp.screenBrightness = if (state.ecoScreenActive) {
                0.01f
            } else {
                WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
            }
            window.attributes = lp
        }
        if (activity != null) {
            activity.requestedOrientation = if (state.streamSettings.lockLandscape) {
                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            } else {
                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
    }

    // Back gesture smoothly exits Eco Screen, Quick Event dialog, or Setup Sheet
    BackHandler(
        enabled = state.ecoScreenActive || state.setupSheetTab != null || state.quickEventDialogType != null,
    ) {
        when {
            state.ecoScreenActive -> viewModel.setEcoScreenActive(false)
            state.quickEventDialogType != null -> viewModel.openQuickEventDialog(null)
            state.setupSheetTab != null -> viewModel.closeSetupSheet()
        }
    }

    val isStreamingActive = state.connectionState is StreamConnectionState.Live ||
        state.connectionState is StreamConnectionState.Connecting

    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 1: Full-bleed CameraX hardware viewfinder (tap anywhere to toggle HUD)
        CameraViewfinder(
            hasCameraPermission = hasCameraPermission,
            useFrontCamera = state.useFrontCamera,
            zoomRatio = state.zoomRatio,
            isStreamingActive = isStreamingActive,
            encoderSurfaceProvider = viewModel.broadcastEngine.encoderSurfaceProvider,
            onTapScreen = { viewModel.toggleHudVisibility() },
            onPinchZoom = { viewModel.setZoomRatio(it) },
        )

        // Layer 2: Safe-area Broadcast Overlays (always clean, mirrors RTMP output)
        BroadcastOverlayLayer(
            match = state.match,
            overlay = state.overlay,
            connectionState = state.connectionState,
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
        )

        // Non-blocking compact Camera Permission CTA if denied/pending (user can still customize overlays!)
        if (!hasCameraPermission && state.hudVisible && !state.ecoScreenActive) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = ObsidianBlack.copy(alpha = 0.86f),
                border = BorderStroke(1.dp, PitchEmerald.copy(alpha = 0.45f)),
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .widthIn(max = 360.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(20.dp),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Videocam,
                        contentDescription = null,
                        tint = PitchEmerald,
                        modifier = Modifier.size(34.dp),
                    )
                    Text(
                        text = stringResource(R.string.camera_permission_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                    )
                    Text(
                        text = stringResource(R.string.camera_permission_desc),
                        style = MaterialTheme.typography.bodySmall,
                        color = SoftSilver,
                    )
                    Button(
                        onClick = {
                            permissionLauncher.launch(
                                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
                            )
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PitchEmerald,
                            contentColor = ObsidianBlack,
                        ),
                        modifier = Modifier.testTag("grant_camera_button"),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Videocam, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_grant_camera),
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }
            }
        }

        // Layer 3: Tap-to-reveal Minimalist HUD
        MinimalistHudLayer(
            state = state,
            onToggleEcoScreen = { viewModel.setEcoScreenActive(true) },
            onToggleMic = { viewModel.toggleMicMuted() },
            onSwitchCamera = { viewModel.toggleCameraFacing() },
            onOpenSettings = { tab -> viewModel.openSetupSheet(tab) },
            onSelectZoom = { viewModel.setZoomRatio(it) },
            onAdjustScore = { isHome, delta -> viewModel.adjustScore(isHome, delta) },
            onToggleClock = { viewModel.toggleMatchClock() },
            onAdvancePeriod = { viewModel.advancePeriod() },
            onToggleBroadcast = {
                if (!hasCameraPermission || !hasAudioPermission) {
                    permissionLauncher.launch(
                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
                    )
                } else {
                    viewModel.toggleBroadcast()
                }
            },
            onTriggerQuickEvent = { type -> viewModel.openQuickEventDialog(type) },
            onToggleLowerThird = { viewModel.toggleLowerThird() },
            onDismissError = { viewModel.dismissStreamError() },
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
        )

        // Layer 4: AMOLED Black-Out Battery Saver Overlay
        if (state.ecoScreenActive) {
            EcoScreenBlackoutOverlay(
                state = state,
                onUnlock = { viewModel.setEcoScreenActive(false) },
            )
        }
    }

    // Unified 3-Tab Minimalist Setup Modal Sheet
    state.setupSheetTab?.let { activeTab ->
        SetupModalSheet(
            activeTab = activeTab,
            state = state,
            onSelectTab = { viewModel.openSetupSheet(it) },
            onDismiss = { viewModel.closeSetupSheet() },
            onUpdateTeam = { isHome, name, abbr, color, logoUri, clearLogo ->
                viewModel.updateTeam(isHome, name, abbr, color, logoUri, clearLogo)
            },
            onUpdateHalfDuration = { viewModel.updateHalfDuration(it) },
            onUpdateClockDirection = { viewModel.updateClockDirection(it) },
            onAdjustAddedMinutes = { viewModel.adjustAddedMinutes(it) },
            onAdjustFouls = { isHome, delta -> viewModel.adjustFouls(isHome, delta) },
            onSwapTeams = { viewModel.swapTeams() },
            onResetMatch = { viewModel.resetMatch() },
            onUpdateStyle = { viewModel.updateScoreboardStyle(it) },
            onUpdatePosition = { viewModel.updateScoreboardPosition(it) },
            onToggleShowScoreboard = { show -> viewModel.updateOverlay { it.copy(showScoreboard = show) } },
            onToggleWatermark = { show -> viewModel.updateOverlay { it.copy(showWatermark = show) } },
            onUpdateWatermarkText = { txt -> viewModel.updateOverlay { it.copy(watermarkText = txt) } },
            onUpdateWatermarkLogo = { uri -> viewModel.updateOverlay { it.copy(watermarkLogoUri = uri) } },
            onToggleSponsor = { show -> viewModel.updateOverlay { it.copy(showSponsor = show) } },
            onUpdateSponsorText = { txt -> viewModel.updateOverlay { it.copy(sponsorText = txt) } },
            onUpdateSponsorLogo = { uri -> viewModel.updateOverlay { it.copy(sponsorLogoUri = uri) } },
            onToggleFouls = { show -> viewModel.updateOverlay { it.copy(showFouls = show) } },
            onToggleLowerThird = { show -> viewModel.updateOverlay { it.copy(showLowerThird = show) } },
            onUpdateLowerThirdText = { txt -> viewModel.updateOverlay { it.copy(lowerThirdText = txt) } },
            onUpdateRtmpUrl = { url -> viewModel.updateStreamSettings { it.copy(rtmpUrl = url) } },
            onUpdateStreamKey = { key -> viewModel.updateStreamSettings { it.copy(streamKey = key) } },
            onSelectEnergyPreset = { viewModel.selectEnergyPreset(it) },
            onToggleAutoHideHud = { auto -> viewModel.updateStreamSettings { it.copy(autoHideHud = auto) } },
            onToggleLockLandscape = { lock -> viewModel.updateStreamSettings { it.copy(lockLandscape = lock) } },
            onStartBroadcast = { viewModel.toggleBroadcast() },
        )
    }

    // Fast 1-second Quick Event Dialog (Goal / Yellow Card / Red Card)
    state.quickEventDialogType?.let { eventType ->
        QuickEventDialog(
            eventType = eventType,
            match = state.match,
            onDismiss = { viewModel.openQuickEventDialog(null) },
            onConfirm = { isHome, playerLabel ->
                val team = if (isHome) state.match.home else state.match.away
                when (eventType) {
                    EventBannerType.GOAL -> {
                        viewModel.adjustScore(isHome, 1)
                        if (playerLabel.isNotBlank()) {
                            val updatedHome = state.match.home.score + if (isHome) 1 else 0
                            val updatedAway = state.match.away.score + if (!isHome) 1 else 0
                            viewModel.triggerEventBanner(
                                type = EventBannerType.GOAL,
                                title = "¡GOOOOL! · ${team.abbreviation}",
                                subtitle = "$playerLabel  ·  $updatedHome - $updatedAway",
                                accentColorArgb = team.colorArgb,
                            )
                        }
                    }
                    EventBannerType.YELLOW_CARD -> {
                        viewModel.triggerEventBanner(
                            type = EventBannerType.YELLOW_CARD,
                            title = "TARJETA AMARILLA",
                            subtitle = if (playerLabel.isNotBlank()) "${team.name} · $playerLabel" else team.name,
                            accentColorArgb = 0xFFFFC107L,
                        )
                    }
                    EventBannerType.RED_CARD -> {
                        viewModel.triggerEventBanner(
                            type = EventBannerType.RED_CARD,
                            title = "TARJETA ROJA",
                            subtitle = if (playerLabel.isNotBlank()) "${team.name} · $playerLabel" else team.name,
                            accentColorArgb = 0xFFFF2D55L,
                        )
                    }
                    else -> viewModel.openQuickEventDialog(null)
                }
            },
        )
    }
}
