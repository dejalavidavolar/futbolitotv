package com.example.ui

import android.Manifest
import android.accounts.AccountManager
import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.youtube.NativeYouTubeTokenResult
import com.example.youtube.YouTubeAccountAuthHelper
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.launch

@Composable
fun StudioScreen(
    viewModel: StudioViewModel = viewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()

    var pendingAccountEmail by remember { mutableStateOf<String?>(null) }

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

    // Fallback Identity AuthorizationClient consent launcher (properly diagnoses code 8 INTERNAL_ERROR & code 10 DEVELOPER_ERROR)
    val identityConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val email = pendingAccountEmail ?: "Cuenta Google"
        if (activity == null) {
            viewModel.onYouTubeAuthFailed("No se pudo completar la autorización de YouTube.")
            return@rememberLauncherForActivityResult
        }
        try {
            val authResult = Identity.getAuthorizationClient(activity)
                .getAuthorizationResultFromIntent(result.data)
            val token = authResult.accessToken
            if (result.resultCode == Activity.RESULT_OK && !token.isNullOrBlank()) {
                viewModel.onYouTubeAuthorized(email, token)
            } else {
                val canceled = result.resultCode == Activity.RESULT_CANCELED
                viewModel.onYouTubeAuthFailed(
                    errorMessage = YouTubeAccountAuthHelper.buildSignatureAwareError(
                        context = context,
                        email = email,
                        detail = if (canceled) "cancelada o firma SHA-1 sin registrar" else null,
                        likelyUnregistered = canceled,
                    ),
                    needsSignatureSetup = canceled,
                )
            }
        } catch (e: ApiException) {
            val unregistered = e.statusCode == CommonStatusCodes.INTERNAL_ERROR ||
                e.statusCode == CommonStatusCodes.DEVELOPER_ERROR ||
                e.statusCode == CommonStatusCodes.CANCELED
            viewModel.onYouTubeAuthFailed(
                errorMessage = YouTubeAccountAuthHelper.buildSignatureAwareError(
                    context = context,
                    email = email,
                    detail = "código ${e.statusCode}",
                    likelyUnregistered = unregistered,
                ),
                needsSignatureSetup = unregistered,
            )
        } catch (e: Exception) {
            viewModel.onYouTubeAuthFailed(
                errorMessage = YouTubeAccountAuthHelper.buildSignatureAwareError(
                    context = context,
                    email = email,
                    detail = e.message,
                    likelyUnregistered = false,
                ),
                needsSignatureSetup = false,
            )
        }
    }

    fun launchIdentityClientFallback(email: String) {
        val hostActivity = activity ?: return
        // Omit setAccount() here: passing an unlinked Account directly to AuthorizationRequest triggers GMS INTERNAL_ERROR (8)
        val request = AuthorizationRequest.builder()
            .setRequestedScopes(listOf(Scope(YouTubeAccountAuthHelper.YOUTUBE_SCOPE_URI)))
            .build()

        Identity.getAuthorizationClient(hostActivity)
            .authorize(request)
            .addOnSuccessListener { authResult ->
                val pendingIntent = authResult.pendingIntent
                if (authResult.hasResolution() && pendingIntent != null) {
                    identityConsentLauncher.launch(
                        IntentSenderRequest.Builder(pendingIntent.intentSender).build(),
                    )
                } else if (!authResult.accessToken.isNullOrBlank()) {
                    viewModel.onYouTubeAuthorized(email, authResult.accessToken!!)
                } else {
                    viewModel.onYouTubeAuthFailed("No se obtuvo token de acceso para $email.")
                }
            }
            .addOnFailureListener { e ->
                val code = (e as? ApiException)?.statusCode
                val unregistered = code == CommonStatusCodes.INTERNAL_ERROR ||
                    code == CommonStatusCodes.DEVELOPER_ERROR
                viewModel.onYouTubeAuthFailed(
                    errorMessage = YouTubeAccountAuthHelper.buildSignatureAwareError(
                        context = context,
                        email = email,
                        detail = code?.let { "código $it" } ?: e.message,
                        likelyUnregistered = unregistered,
                    ),
                    needsSignatureSetup = unregistered,
                )
            }
    }

    // Native GoogleAuthUtil UserRecoverableAuthException consent launcher
    val googleAuthConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val email = pendingAccountEmail ?: return@rememberLauncherForActivityResult
        if (result.resultCode == Activity.RESULT_OK) {
            scope.launch {
                when (val tokenRes = YouTubeAccountAuthHelper.requestAccessToken(context, email)) {
                    is NativeYouTubeTokenResult.Success -> viewModel.onYouTubeAuthorized(email, tokenRes.accessToken)
                    is NativeYouTubeTokenResult.NeedsConsent -> launchIdentityClientFallback(email)
                    is NativeYouTubeTokenResult.Error -> viewModel.onYouTubeAuthFailed(
                        tokenRes.message,
                        needsSignatureSetup = tokenRes.isUnregisteredSignature,
                    )
                }
            }
        } else {
            launchIdentityClientFallback(email)
        }
    }

    fun authorizeSelectedGoogleAccount(email: String) {
        pendingAccountEmail = email
        viewModel.onYouTubeAccountConnecting(email)
        scope.launch {
            when (val res = YouTubeAccountAuthHelper.requestAccessToken(context, email)) {
                is NativeYouTubeTokenResult.Success -> {
                    viewModel.onYouTubeAuthorized(email, res.accessToken)
                }
                is NativeYouTubeTokenResult.NeedsConsent -> {
                    runCatching {
                        googleAuthConsentLauncher.launch(res.consentIntent)
                    }.onFailure {
                        launchIdentityClientFallback(email)
                    }
                }
                is NativeYouTubeTokenResult.Error -> {
                    if (res.isUnregisteredSignature) {
                        launchIdentityClientFallback(email)
                    } else {
                        viewModel.onYouTubeAuthFailed(res.message, needsSignatureSetup = false)
                    }
                }
            }
        }
    }

    // Native Android System Google Account Picker (lists all signed-in Google accounts on the device)
    val googleAccountPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val email = result.data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
        if (result.resultCode == Activity.RESULT_OK && !email.isNullOrBlank()) {
            authorizeSelectedGoogleAccount(email)
        } else {
            viewModel.onYouTubeAuthFailed("No se seleccionó ninguna cuenta de Google.")
        }
    }

    fun launchNativeGoogleAccountPicker() {
        val intent = AccountManager.newChooseAccountIntent(
            null,
            null,
            arrayOf("com.google"),
            null,
            null,
            null,
            null,
        )
        runCatching {
            googleAccountPickerLauncher.launch(intent)
        }.onFailure {
            viewModel.onYouTubeAuthFailed("No se encontraron cuentas de Google configuradas en este dispositivo.")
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
        state.connectionState is StreamConnectionState.Connecting

    Box(modifier = Modifier.fillMaxSize()) {
        // Layer 1: Full-bleed CameraX hardware viewfinder (rear main camera + smooth zoom + replay buffer)
        CameraViewfinder(
            hasCameraPermission = hasCameraPermission,
            zoomRatio = state.zoomRatio,
            videoProfile = state.streamSettings.videoProfile,
            isStreamingActive = isStreamingActive,
            enablePreviewReplayBuffer = state.overlay.goalReplayEnabled,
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

        // Layer 2: Broadcast TV Overlays (Scoreboard + Movable Watermark + Intro + REPETICIÓN + UCL Transition Wipe)
        BroadcastOverlayLayer(
            match = state.match,
            overlay = state.overlay,
            connectionState = state.connectionState,
            replayTransition = state.replayTransition,
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
        )

        // Non-blocking compact Camera Permission prompt if pending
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

        // Layer 3: Ultra-minimalist tap-to-reveal HUD
        MinimalistHudLayer(
            state = state,
            onToggleEcoScreen = { viewModel.setEcoScreenActive(true) },
            onOpenSettings = { tab -> viewModel.openSetupSheet(tab) },
            onSelectZoom = { viewModel.setZoomRatio(it) },
            onAdjustScore = { isHome, delta -> viewModel.adjustScore(isHome, delta) },
            onToggleClock = { viewModel.toggleMatchClock() },
            onToggleBroadcast = {
                if (!hasCameraPermission || !hasAudioPermission) {
                    permissionLauncher.launch(
                        arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO),
                    )
                } else {
                    viewModel.toggleBroadcast()
                }
            },
            onDismissError = { viewModel.dismissStreamError() },
            modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
        )

        // Layer 4: AMOLED Eco Screen Black-Out (1-tap anywhere to exit)
        if (state.ecoScreenActive) {
            EcoScreenBlackoutOverlay(
                state = state,
                onUnlock = { viewModel.setEcoScreenActive(false) },
            )
        }
    }

    // Unified 4-Tab Setup Modal Sheet
    state.setupSheetTab?.let { activeTab ->
        SetupModalSheet(
            activeTab = activeTab,
            state = state,
            onSelectTab = { viewModel.openSetupSheet(it) },
            onDismiss = { viewModel.closeSetupSheet() },
            onUpdateTeam = { isHome, name, abbr, color, secondaryColor, clearLogo ->
                viewModel.updateTeam(isHome, name, abbr, color, secondaryColor, clearLogo)
            },
            onPickTeamLogo = { isHome, uri -> viewModel.persistPickedTeamLogo(isHome, uri) },
            onUpdateStadiumName = { stadium -> viewModel.updateStadiumName(stadium) },
            onResetMatch = { viewModel.resetMatch() },
            onToggleShowScoreboard = { show -> viewModel.updateOverlay { it.copy(showScoreboard = show) } },
            onUpdateScoreboardScale = { scale -> viewModel.updateScoreboardScale(scale) },
            onToggleWatermark = { show -> viewModel.updateOverlay { it.copy(showWatermark = show) } },
            onUpdateWatermarkSize = { sizeDp -> viewModel.updateWatermarkSize(sizeDp) },
            onUpdateWatermarkOffset = { ox, oy -> viewModel.updateWatermarkOffset(ox, oy) },
            onPickWatermarkLogo = { uri -> viewModel.persistPickedWatermarkLogo(uri) },
            onClearWatermarkLogo = { viewModel.clearWatermarkLogo() },
            onToggleGoalReplayEnabled = { enabled -> viewModel.toggleGoalReplayEnabled(enabled) },
            onSelectGoalReplayDuration = { sec -> viewModel.updateGoalReplayDuration(sec) },
            onToggleGoalAudioEnabled = { enabled -> viewModel.toggleGoalAudioEnabled(enabled) },
            onAddGoalAudioClips = { uris -> viewModel.addGoalAudioClips(uris) },
            onTogglePreviewGoalAudio = { clip -> viewModel.togglePreviewGoalAudio(clip) },
            onRemoveGoalAudioClip = { clipId -> viewModel.removeGoalAudioClip(clipId) },
            onChooseYouTubeAccount = { launchNativeGoogleAccountPicker() },
            onDisconnectYouTubeAccount = { viewModel.disconnectYouTubeAccount() },
            onUpdateBroadcastTitle = { title -> viewModel.updateStreamSettings { it.copy(broadcastTitle = title) } },
            onSelectBroadcastPrivacy = { privacy -> viewModel.selectBroadcastPrivacy(privacy) },
            onUpdateRtmpUrl = { url -> viewModel.updateStreamSettings { it.copy(rtmpUrl = url) } },
            onUpdateStreamKey = { key -> viewModel.updateStreamSettings { it.copy(streamKey = key) } },
            onSelectVideoProfile = { viewModel.selectVideoProfile(it) },
            onToggleAutoHideHud = { auto -> viewModel.updateStreamSettings { it.copy(autoHideHud = auto) } },
            onStartBroadcast = { viewModel.toggleBroadcast() },
        )
    }
}
