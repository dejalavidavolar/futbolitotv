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
import com.example.model.StreamConnectionState
import com.example.ui.components.BroadcastOverlayLayer
import com.example.ui.components.CameraViewfinder
import com.example.ui.components.EcoScreenBlackoutOverlay
import com.example.ui.components.MinimalistHudLayer
import com.example.ui.components.ReplayVideoOverlay
import com.example.ui.components.SetupModalSheet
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

    fun requireCameraAndAudio(action: () -> Unit) {
        if (!hasCameraPermission || !hasAudioPermission) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
            )
        } else {
            action()
        }
    }

    // Request camera + microphone automatically on first launch if needed
    LaunchedEffect(Unit) {
        if (!hasCameraPermission || !hasAudioPermission) {
            permissionLauncher.launch(
                arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
            )
        }
    }

    // Always lock to sensorLandscape, keep screen on, and drop brightness in Eco Screen mode
    DisposableEffect(activity, state.ecoScreenActive) {
        val window = activity?.window
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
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
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            if (window != null) {
                val lp = window.attributes
                lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                window.attributes = lp
            }
        }
    }

    // Back gesture smoothly exits Eco Screen or Setup Sheet
    BackHandler(enabled = state.ecoScreenActive || state.setupSheetTab != null) {
        when {
            state.ecoScreenActive -> viewModel.setEcoScreenActive(false)
            state.setupSheetTab != null -> viewModel.closeSetupSheet()
        }
    }

    val isStreamingActive = state.connectionState is StreamConnectionState.Live ||
        state.connectionState is StreamConnectionState.Connecting ||
        state.connectionState is StreamConnectionState.Reconnecting

    val onStartPreviewReplay = remember(viewModel) { viewModel::startPreviewReplayRecorder }
    val onStopPreviewReplay = remember(viewModel) { viewModel::stopPreviewReplayRecorder }
    val onDisplayRotationChanged = remember(viewModel) { viewModel::updateDisplayRotation }
    val onShowHud = remember(viewModel) { viewModel::showHudControls }
    val onHideHud = remember(viewModel) { viewModel::hideHudControls }
    val onPinchZoom = remember(viewModel) { viewModel::setZoomRatio }
    val onPrepareExitWipe = remember(viewModel) { viewModel::onPrepareReplayExitWipe }
    val onReplayFinished = remember(viewModel) { viewModel::onReplayPlaybackFinished }
    val onToggleEcoScreen = remember(viewModel) { { viewModel.setEcoScreenActive(true) } }
    val onUnlockEcoScreen = remember(viewModel) { { viewModel.setEcoScreenActive(false) } }
    val onOpenSettings = remember(viewModel) { viewModel::openSetupSheet }
    val onCloseSettings = remember(viewModel) { viewModel::closeSetupSheet }
    val onAdjustScore = remember(viewModel) { viewModel::adjustScore }
    val onToggleClock = remember(viewModel) { viewModel::toggleMatchClock }
    val onDismissError = remember(viewModel) { viewModel::dismissStreamError }
    val onDismissSavedNotice = remember(viewModel) { viewModel::dismissSavedRecordingNotice }

    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 1: Full-bleed CameraX hardware viewfinder (native video ISP, tap-to-focus, smooth zoom, replay buffer)
        CameraViewfinder(
            hasCameraPermission = hasCameraPermission,
            zoomRatio = state.zoomRatio,
            videoProfile = state.streamSettings.videoProfile,
            isStreamingActive = isStreamingActive,
            enablePreviewReplayBuffer = state.overlay.goalReplayEnabled && !state.ecoScreenActive,
            encoderSurfaceProvider = viewModel.broadcastEngine.encoderSurfaceProvider,
            previewReplaySurfaceProvider = viewModel.previewReplayRecorder.surfaceProvider,
            onStartPreviewReplay = onStartPreviewReplay,
            onStopPreviewReplay = onStopPreviewReplay,
            onDisplayRotationChanged = onDisplayRotationChanged,
            onPinchZoom = onPinchZoom,
        )

        // Layer 1.5: Instant 10-15s Goal Replay Video Overlay (auto-returns to live camera when done)
        ReplayVideoOverlay(
            replayState = state.replayPlaybackState,
            isLiveStreaming = isStreamingActive,
            onPrepareExitWipe = onPrepareExitWipe,
            onReplayFinished = onReplayFinished,
        )

        // Layer 2 & 3: Skip on-screen overlays & HUD during Eco Screen (live stream & backup MP4 still burn overlays via hardware encoder!)
        if (!state.ecoScreenActive) {
            // Layer 2: Broadcast TV Overlays (Scoreboard + ESPN Watermark + Match Intro + REPETICIÓN + Replay Transition)
            BroadcastOverlayLayer(
                match = state.match,
                overlay = state.overlay,
                connectionState = state.connectionState,
                replayTransition = state.replayTransition,
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            )

            // Non-blocking compact Camera Permission prompt if pending
            if (!hasCameraPermission && state.hudVisible && state.setupSheetTab == null) {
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

            // Layer 3: Ultra-minimalist bottom-edge-reveal HUD (stays mounted so bottom bar glides out smoothly)
            MinimalistHudLayer(
                state = state,
                onShowHud = onShowHud,
                onHideHud = onHideHud,
                onToggleEcoScreen = onToggleEcoScreen,
                onOpenSettings = onOpenSettings,
                onSelectZoom = onPinchZoom,
                onAdjustScore = onAdjustScore,
                onToggleClock = onToggleClock,
                onToggleBroadcast = { requireCameraAndAudio { viewModel.toggleBroadcast() } },
                onDismissError = onDismissError,
                onDismissSavedNotice = onDismissSavedNotice,
                modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
            )
        }

        // Layer 3.5: GPU-accelerated in-window 4-Tab Setup Sheet (zero Popup/Dialog creation jank)
        SetupModalSheet(
            activeTab = state.setupSheetTab,
            homeTeam = state.match.home,
            awayTeam = state.match.away,
            stadiumName = state.match.stadiumName,
            overlay = state.overlay,
            streamSettings = state.streamSettings,
            connectionState = state.connectionState,
            connectionTest = state.connectionTest,
            playingPreviewAudioId = state.playingPreviewAudioId,
            onSelectTab = onOpenSettings,
            onDismiss = onCloseSettings,
            onUpdateTeam = remember(viewModel) { viewModel::updateTeam },
            onPickTeamLogo = remember(viewModel) { viewModel::persistPickedTeamLogo },
            onUpdateStadiumName = remember(viewModel) { viewModel::updateStadiumName },
            onResetMatch = remember(viewModel) { viewModel::resetMatch },
            onSelectGraphicsPack = remember(viewModel) { viewModel::selectGraphicsPack },
            onToggleShowScoreboard = remember(viewModel) {
                { show -> viewModel.updateOverlay { it.copy(showScoreboard = show) } }
            },
            onToggleGoalReplayEnabled = remember(viewModel) { viewModel::toggleGoalReplayEnabled },
            onSelectGoalReplayDuration = remember(viewModel) { viewModel::updateGoalReplayDuration },
            onToggleGoalAudioEnabled = remember(viewModel) { viewModel::toggleGoalAudioEnabled },
            onAddGoalAudioClips = remember(viewModel) { viewModel::addGoalAudioClips },
            onTogglePreviewGoalAudio = remember(viewModel) { viewModel::togglePreviewGoalAudio },
            onRemoveGoalAudioClip = remember(viewModel) { viewModel::removeGoalAudioClip },
            onUpdateRtmpUrl = remember(viewModel) {
                { url -> viewModel.updateStreamSettings { it.copy(rtmpUrl = url) } }
            },
            onUpdateStreamKey = remember(viewModel) {
                { key -> viewModel.updateStreamSettings { it.copy(streamKey = key) } }
            },
            onRunConnectionTest = remember(viewModel) { viewModel::runConnectionSpeedTest },
            onApplyRecommendedProfile = remember(viewModel) { viewModel::applyRecommendedVideoProfile },
            onSelectVideoProfile = remember(viewModel) { viewModel::selectVideoProfile },
            onToggleSaveRecording = remember(viewModel) { viewModel::toggleSaveRecordingToDevice },
            onStartBroadcast = { requireCameraAndAudio { viewModel.toggleBroadcast() } },
        )

        // Layer 4: AMOLED Eco Screen Black-Out (1-tap anywhere to exit)
        if (state.ecoScreenActive) {
            EcoScreenBlackoutOverlay(
                state = state,
                onUnlock = onUnlockEcoScreen,
            )
        }
    }
}
