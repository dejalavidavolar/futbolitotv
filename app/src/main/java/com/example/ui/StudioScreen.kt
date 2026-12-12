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

    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 1: Full-bleed CameraX hardware viewfinder (rear main camera + smooth zoom + replay buffer)
        CameraViewfinder(
            hasCameraPermission = hasCameraPermission,
            zoomRatio = state.zoomRatio,
            videoProfile = state.streamSettings.videoProfile,
            isStreamingActive = isStreamingActive,
            enablePreviewReplayBuffer = state.overlay.goalReplayEnabled && !state.ecoScreenActive,
            encoderSurfaceProvider = viewModel.broadcastEngine.encoderSurfaceProvider,
            previewReplaySurfaceProvider = viewModel.previewReplayRecorder.surfaceProvider,
            onStartPreviewReplay = { profile -> viewModel.startPreviewReplayRecorder(profile) },
            onStopPreviewReplay = { viewModel.stopPreviewReplayRecorder() },
            onTapScreen = { viewModel.toggleHudVisibility() },
            onPinchZoom = { viewModel.setZoomRatio(it) },
        )

        // Layer 1.5: Instant 10-15s Goal Replay Video Overlay (auto-returns to live camera when done)
        ReplayVideoOverlay(
            replayState = state.replayPlaybackState,
            onReplayFinished = { replayId -> viewModel.onReplayPlaybackFinished(replayId) },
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
            if (!hasCameraPermission && state.hudVisible) {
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

            // Layer 3: Ultra-minimalist tap-to-reveal HUD (skipped while Setup Sheet is open to reduce overdraw)
            if (state.setupSheetTab == null) {
                MinimalistHudLayer(
                    state = state,
                    onToggleEcoScreen = { viewModel.setEcoScreenActive(true) },
                    onOpenSettings = { tab -> viewModel.openSetupSheet(tab) },
                    onSelectZoom = { viewModel.setZoomRatio(it) },
                    onAdjustScore = { isHome, delta -> viewModel.adjustScore(isHome, delta) },
                    onToggleClock = { viewModel.toggleMatchClock() },
                    onToggleBroadcast = { requireCameraAndAudio { viewModel.toggleBroadcast() } },
                    onDismissError = { viewModel.dismissStreamError() },
                    onDismissSavedNotice = { viewModel.dismissSavedRecordingNotice() },
                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                )
            }
        }

        // Layer 4: AMOLED Eco Screen Black-Out (1-tap anywhere to exit)
        if (state.ecoScreenActive) {
            EcoScreenBlackoutOverlay(
                state = state,
                onUnlock = { viewModel.setEcoScreenActive(false) },
            )
        }
    }

    // Unified 4-Tab Setup Modal Sheet (receives granular state so clock ticks never cause menu jank)
    state.setupSheetTab?.let { activeTab ->
        SetupModalSheet(
            activeTab = activeTab,
            homeTeam = state.match.home,
            awayTeam = state.match.away,
            stadiumName = state.match.stadiumName,
            overlay = state.overlay,
            streamSettings = state.streamSettings,
            connectionState = state.connectionState,
            connectionTest = state.connectionTest,
            playingPreviewAudioId = state.playingPreviewAudioId,
            onSelectTab = { viewModel.openSetupSheet(it) },
            onDismiss = { viewModel.closeSetupSheet() },
            onUpdateTeam = { isHome, name, abbr, color, secondaryColor, clearLogo ->
                viewModel.updateTeam(isHome, name, abbr, color, secondaryColor, clearLogo)
            },
            onPickTeamLogo = { isHome, uri -> viewModel.persistPickedTeamLogo(isHome, uri) },
            onUpdateStadiumName = { stadium -> viewModel.updateStadiumName(stadium) },
            onResetMatch = { viewModel.resetMatch() },
            onSelectGraphicsPack = { pack -> viewModel.selectGraphicsPack(pack) },
            onToggleShowScoreboard = { show -> viewModel.updateOverlay { it.copy(showScoreboard = show) } },
            onToggleGoalReplayEnabled = { enabled -> viewModel.toggleGoalReplayEnabled(enabled) },
            onSelectGoalReplayDuration = { sec -> viewModel.updateGoalReplayDuration(sec) },
            onToggleGoalAudioEnabled = { enabled -> viewModel.toggleGoalAudioEnabled(enabled) },
            onAddGoalAudioClips = { uris -> viewModel.addGoalAudioClips(uris) },
            onTogglePreviewGoalAudio = { clip -> viewModel.togglePreviewGoalAudio(clip) },
            onRemoveGoalAudioClip = { clipId -> viewModel.removeGoalAudioClip(clipId) },
            onUpdateRtmpUrl = { url -> viewModel.updateStreamSettings { it.copy(rtmpUrl = url) } },
            onUpdateStreamKey = { key -> viewModel.updateStreamSettings { it.copy(streamKey = key) } },
            onRunConnectionTest = { viewModel.runConnectionSpeedTest() },
            onApplyRecommendedProfile = { viewModel.applyRecommendedVideoProfile() },
            onSelectVideoProfile = { viewModel.selectVideoProfile(it) },
            onToggleSaveRecording = { enabled -> viewModel.toggleSaveRecordingToDevice(enabled) },
            onStartBroadcast = { requireCameraAndAudio { viewModel.toggleBroadcast() } },
        )
    }
}
