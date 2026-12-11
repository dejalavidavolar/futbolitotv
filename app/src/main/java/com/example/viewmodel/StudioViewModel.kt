package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.camera.core.ImageProxy
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.audio.GoalAudioPlayer
import com.example.data.LocalMediaStorage
import com.example.data.StudioPreferencesRepository
import com.example.model.GoalAudioClip
import com.example.model.GoalBanner
import com.example.model.MatchIntroBanner
import com.example.model.OverlayConfig
import com.example.model.ReplayPlaybackState
import com.example.model.ReplayTransitionEvent
import com.example.model.SetupTab
import com.example.model.StreamConnectionState
import com.example.model.StreamSettings
import com.example.model.StudioUiState
import com.example.model.VideoProfile
import com.example.model.YouTubeAccountState
import com.example.model.YouTubePrivacy
import com.example.streaming.LiveBroadcastEngine
import com.example.streaming.PreviewFrameRingBuffer
import com.example.youtube.YouTubeAccountAuthHelper
import com.example.youtube.YouTubeLiveApiClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val repository = StudioPreferencesRepository(appContext)
    private val youtubeApi = YouTubeLiveApiClient()
    private val goalAudioPlayer = GoalAudioPlayer(appContext)
    private val previewReplayBuffer = PreviewFrameRingBuffer()
    val broadcastEngine = LiveBroadcastEngine(appContext)

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var matchClockJob: Job? = null
    private var hudAutoHideJob: Job? = null
    private var bannerDismissJob: Job? = null
    private var matchIntroDismissJob: Job? = null
    private var replayOrchestrationJob: Job? = null
    private var replayTransitionClearJob: Job? = null
    private var activeReplayTempFile: File? = null

    private var bannerIdCounter = 0L
    private var introIdCounter = 0L
    private var replayIdCounter = 0L
    private var transitionIdCounter = 0L

    init {
        broadcastEngine.setMicMuted(false)

        viewModelScope.launch {
            val saved = repository.configFlow.first()
            _uiState.update { current ->
                current.copy(
                    match = current.match.copy(
                        home = saved.matchDefaults.home,
                        away = saved.matchDefaults.away,
                        stadiumName = saved.matchDefaults.stadiumName,
                    ),
                    overlay = saved.overlay,
                    streamSettings = saved.streamSettings,
                    youtubeAccount = current.youtubeAccount.copy(
                        accountEmail = saved.savedYoutubeEmail,
                        channelTitle = saved.savedYoutubeChannel,
                    ),
                )
            }
            pushOverlayToEncoder()

            val savedEmail = saved.savedYoutubeEmail
            if (!savedEmail.isNullOrBlank()) {
                val silentToken = YouTubeAccountAuthHelper.trySilentToken(appContext, savedEmail)
                if (!silentToken.isNullOrBlank()) {
                    onYouTubeAuthorized(savedEmail, silentToken)
                }
            }
        }

        viewModelScope.launch {
            goalAudioPlayer.playingClipId.collect { playingId ->
                _uiState.update { it.copy(playingPreviewAudioId = playingId) }
            }
        }

        viewModelScope.launch {
            broadcastEngine.connectionState.collect { connState ->
                _uiState.update { it.copy(connectionState = connState) }
                if (connState is StreamConnectionState.Live && _uiState.value.streamSettings.autoHideHud) {
                    scheduleHudAutoHide()
                } else if (connState is StreamConnectionState.Error) {
                    hudAutoHideJob?.cancel()
                    _uiState.update { it.copy(hudVisible = true, ecoScreenActive = false) }
                }
            }
        }
    }

    // --- Preview Replay Frame Buffering ---

    fun onPreviewReplayFrame(imageProxy: ImageProxy) {
        val state = _uiState.value
        if (!state.overlay.goalReplayEnabled || state.match.isReplayActive) return
        previewReplayBuffer.offerImageProxy(imageProxy)
    }

    // --- HUD & Zoom ---

    fun toggleHudVisibility() {
        val next = !_uiState.value.hudVisible
        _uiState.update { it.copy(hudVisible = next) }
        if (next) {
            scheduleHudAutoHideIfLive()
        } else {
            hudAutoHideJob?.cancel()
        }
    }

    fun registerHudInteraction() {
        if (!_uiState.value.hudVisible) {
            _uiState.update { it.copy(hudVisible = true) }
        }
        scheduleHudAutoHideIfLive()
    }

    private fun scheduleHudAutoHideIfLive() {
        val state = _uiState.value
        if (state.connectionState is StreamConnectionState.Live &&
            state.streamSettings.autoHideHud &&
            state.setupSheetTab == null
        ) {
            scheduleHudAutoHide()
        } else {
            hudAutoHideJob?.cancel()
        }
    }

    private fun scheduleHudAutoHide() {
        hudAutoHideJob?.cancel()
        hudAutoHideJob = viewModelScope.launch {
            delay(4_500L)
            val s = _uiState.value
            if (s.connectionState is StreamConnectionState.Live &&
                s.streamSettings.autoHideHud &&
                s.setupSheetTab == null
            ) {
                _uiState.update { it.copy(hudVisible = false) }
            }
        }
    }

    fun setEcoScreenActive(active: Boolean) {
        _uiState.update { it.copy(ecoScreenActive = active, hudVisible = !active) }
        if (!active) scheduleHudAutoHideIfLive()
    }

    fun setZoomRatio(zoom: Float) {
        registerHudInteraction()
        _uiState.update { it.copy(zoomRatio = zoom.coerceIn(1.0f, 4.0f)) }
    }

    fun openSetupSheet(tab: SetupTab) {
        hudAutoHideJob?.cancel()
        _uiState.update { it.copy(setupSheetTab = tab, hudVisible = true) }
    }

    fun closeSetupSheet() {
        goalAudioPlayer.stop()
        _uiState.update { it.copy(setupSheetTab = null) }
        scheduleHudAutoHideIfLive()
    }

    // --- Native YouTube Account Integration ---

    fun onYouTubeAccountConnecting(email: String) {
        _uiState.update {
            it.copy(
                youtubeAccount = it.youtubeAccount.copy(
                    accountEmail = email,
                    isConnectingAccount = true,
                    statusNote = "Verificando canal de YouTube…",
                    needsSignatureSetup = false,
                ),
            )
        }
    }

    fun onYouTubeAuthorized(email: String, accessToken: String) {
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    youtubeAccount = it.youtubeAccount.copy(
                        accountEmail = email,
                        accessToken = accessToken,
                        isConnectingAccount = true,
                        statusNote = "Obteniendo datos de tu canal…",
                        needsSignatureSetup = false,
                    ),
                )
            }
            try {
                val profile = youtubeApi.fetchMyChannel(accessToken)
                _uiState.update {
                    it.copy(
                        youtubeAccount = YouTubeAccountState(
                            accountEmail = email,
                            channelTitle = profile.channelTitle,
                            channelThumbnailUri = profile.thumbnailUrl,
                            accessToken = accessToken,
                            isConnectingAccount = false,
                            statusNote = "Conectado y listo para transmitir",
                            needsSignatureSetup = false,
                        ),
                    )
                }
                repository.saveYoutubeAccount(email, profile.channelTitle)
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        youtubeAccount = YouTubeAccountState(
                            accountEmail = email,
                            accessToken = accessToken,
                            isConnectingAccount = false,
                            statusNote = e.message ?: "No se pudo consultar el canal de YouTube.",
                            needsSignatureSetup = false,
                        ),
                    )
                }
            }
        }
    }

    fun onYouTubeAuthFailed(errorMessage: String, needsSignatureSetup: Boolean = false) {
        _uiState.update {
            it.copy(
                youtubeAccount = it.youtubeAccount.copy(
                    isConnectingAccount = false,
                    statusNote = errorMessage,
                    needsSignatureSetup = needsSignatureSetup,
                ),
            )
        }
    }

    fun disconnectYouTubeAccount() {
        val currentToken = _uiState.value.youtubeAccount.accessToken
        viewModelScope.launch {
            if (!currentToken.isNullOrBlank()) {
                YouTubeAccountAuthHelper.clearCachedToken(appContext, currentToken)
            }
            repository.saveYoutubeAccount(null, null)
            _uiState.update {
                it.copy(youtubeAccount = YouTubeAccountState())
            }
        }
    }

    // --- Live Broadcast (Native YouTube API + Hardware RTMP) ---

    fun toggleBroadcast() {
        val state = _uiState.value
        when (state.connectionState) {
            is StreamConnectionState.Live,
            is StreamConnectionState.Connecting,
            is StreamConnectionState.Reconnecting -> {
                cancelActiveReplayImmediate()
                val activeToken = state.youtubeAccount.accessToken
                val activeBroadcastId = state.youtubeAccount.activeBroadcastId
                broadcastEngine.stopBroadcast()
                _uiState.update {
                    it.copy(
                        ecoScreenActive = false,
                        hudVisible = true,
                        youtubeAccount = it.youtubeAccount.copy(activeBroadcastId = null),
                    )
                }
                if (!activeToken.isNullOrBlank() && !activeBroadcastId.isNullOrBlank()) {
                    viewModelScope.launch {
                        youtubeApi.completeBroadcast(activeToken, activeBroadcastId)
                    }
                }
            }
            is StreamConnectionState.Idle,
            is StreamConnectionState.Error -> {
                if (!hasNetworkConnection()) {
                    _uiState.update {
                        it.copy(
                            connectionState = StreamConnectionState.Error(
                                "Sin conexión a internet. Verifica tus datos móviles o Wi-Fi.",
                            ),
                        )
                    }
                    return
                }

                val ytToken = state.youtubeAccount.accessToken
                if (!ytToken.isNullOrBlank()) {
                    startNativeYouTubeBroadcast(ytToken)
                } else if (state.streamSettings.hasManualKey) {
                    broadcastEngine.setMicMuted(false)
                    broadcastEngine.startBroadcast(
                        settings = state.streamSettings,
                        match = state.match,
                        overlay = state.overlay,
                    )
                } else {
                    openSetupSheet(SetupTab.YOUTUBE_ECO)
                }
            }
        }
    }

    private fun startNativeYouTubeBroadcast(accessToken: String) {
        val state = _uiState.value
        _uiState.update { it.copy(connectionState = StreamConnectionState.Connecting) }
        viewModelScope.launch {
            try {
                val defaultTitle = "${state.match.home.name} vs ${state.match.away.name} · Sueños TV"
                val title = state.streamSettings.broadcastTitle.ifBlank { defaultTitle }
                val session = youtubeApi.createAndBindLiveBroadcast(
                    accessToken = accessToken,
                    title = title,
                    privacy = state.streamSettings.broadcastPrivacy,
                    profile = state.streamSettings.videoProfile,
                )
                val resolvedSettings = state.streamSettings.copy(
                    rtmpUrl = session.rtmpIngestionUrl,
                    streamKey = session.streamKey,
                )
                _uiState.update {
                    it.copy(
                        streamSettings = resolvedSettings,
                        youtubeAccount = it.youtubeAccount.copy(activeBroadcastId = session.broadcastId),
                    )
                }
                broadcastEngine.setMicMuted(false)
                broadcastEngine.startBroadcast(
                    settings = resolvedSettings,
                    match = _uiState.value.match,
                    overlay = _uiState.value.overlay,
                )
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        connectionState = StreamConnectionState.Error(
                            e.message ?: "No se pudo iniciar la transmisión con tu cuenta de YouTube.",
                        ),
                    )
                }
            }
        }
    }

    fun dismissStreamError() {
        broadcastEngine.clearError()
        _uiState.update {
            if (it.connectionState is StreamConnectionState.Error) {
                it.copy(connectionState = StreamConnectionState.Idle)
            } else {
                it
            }
        }
    }

    // --- Match Controls (Optimized Goal Animation + Random Audio + Automatic 10-15s Instant Replay) ---

    fun adjustScore(isHome: Boolean, delta: Int) {
        registerHudInteraction()
        var scoreIncreased = false
        _uiState.update { state ->
            val target = if (isHome) state.match.home else state.match.away
            val newScore = (target.score + delta).coerceIn(0, 99)
            scoreIncreased = newScore > target.score
            val updatedMatch = if (isHome) {
                state.match.copy(home = target.copy(score = newScore))
            } else {
                state.match.copy(away = target.copy(score = newScore))
            }
            state.copy(match = updatedMatch)
        }
        if (scoreIncreased) {
            val currentState = _uiState.value
            val match = currentState.match
            val scorer = if (isHome) match.home else match.away
            triggerGoalBanner(
                isHome = isHome,
                teamName = scorer.name,
                teamAbbr = scorer.abbreviation,
                teamLogoUri = scorer.logoUri,
                scoreLine = "${match.home.abbreviation} ${match.home.score} - ${match.away.score} ${match.away.abbreviation}",
                accentColorArgb = scorer.colorArgb,
                secondaryColorArgb = scorer.secondaryColorArgb,
                durationMs = if (isHome) 6_650L else 5_200L,
            )

            // Play a random configured goal audio clip for either team
            val overlay = currentState.overlay
            if (overlay.goalAudioEnabled && overlay.goalAudioClips.isNotEmpty()) {
                goalAudioPlayer.playRandom(overlay.goalAudioClips)
            }

            // Launch automatic 10-15s instant goal replay preceded by official Champions League transition wipe
            if (overlay.goalReplayEnabled && !match.isReplayActive) {
                scheduleInstantGoalReplay(overlay.goalReplayDurationSec)
            }
        } else {
            pushOverlayToEncoder()
        }
    }

    private fun scheduleInstantGoalReplay(durationSec: Int) {
        replayOrchestrationJob?.cancel()
        replayOrchestrationJob = viewModelScope.launch {
            // Brief capture window (1.1s) after +1 so the ball impact & initial celebration are cleanly included
            delay(1_100L)

            val isLive = broadcastEngine.isCurrentlyStreaming()
            val preparedMp4 = if (isLive) {
                withContext(Dispatchers.IO) { broadcastEngine.exportLiveReplayMp4(durationSec) }
            } else {
                null
            }
            val preparedFrames = if (preparedMp4 == null) {
                withContext(Dispatchers.Default) { previewReplayBuffer.snapshotLastSeconds(durationSec) }
            } else {
                emptyList()
            }

            if (preparedMp4 == null && preparedFrames.isEmpty()) {
                return@launch
            }

            // Let viewers enjoy the initial goal celebration on the scoreboard (~1.8s), then fire Champions League Wipe!
            delay(1_800L)

            val replayId = ++replayIdCounter
            triggerReplayTransitionWipe(durationMs = 960L)

            // Cut seamlessly from Live -> Replay right when the Glass Starball wipe covers 100% of the screen
            delay(440L)

            if (preparedMp4 != null) {
                val (mp4File, clipDurationMs) = preparedMp4
                activeReplayTempFile?.let { runCatching { it.delete() } }
                activeReplayTempFile = mp4File

                _uiState.update {
                    it.copy(
                        match = it.match.copy(isReplayActive = true),
                        replayPlaybackState = ReplayPlaybackState.PlayingMp4(
                            id = replayId,
                            filePath = mp4File.absolutePath,
                            durationMs = clipDurationMs,
                        ),
                    )
                }
                pushOverlayToEncoder()

                // Inject the exact same replay into the live YouTube RTMP stream!
                broadcastEngine.startLiveStreamReplay(mp4File) {
                    onReplayPlaybackFinished(replayId)
                }
            } else {
                _uiState.update {
                    it.copy(
                        match = it.match.copy(isReplayActive = true),
                        replayPlaybackState = ReplayPlaybackState.PlayingFrames(
                            id = replayId,
                            frames = preparedFrames,
                        ),
                    )
                }
            }
        }
    }

    fun onReplayPlaybackFinished(replayId: Long) {
        val currentReplay = _uiState.value.replayPlaybackState
        val matchesCurrent = when (currentReplay) {
            is ReplayPlaybackState.PlayingMp4 -> currentReplay.id == replayId
            is ReplayPlaybackState.PlayingFrames -> currentReplay.id == replayId
            ReplayPlaybackState.Idle -> false
        }
        if (!matchesCurrent) return

        replayOrchestrationJob?.cancel()
        replayOrchestrationJob = viewModelScope.launch {
            // Official Champions League exit wipe returning cleanly to live real-time feed
            triggerReplayTransitionWipe(durationMs = 820L)
            delay(380L)

            broadcastEngine.stopLiveStreamReplay()
            _uiState.update {
                it.copy(
                    match = it.match.copy(isReplayActive = false),
                    replayPlaybackState = ReplayPlaybackState.Idle,
                )
            }
            pushOverlayToEncoder()

            activeReplayTempFile?.let { file ->
                withContext(Dispatchers.IO) { runCatching { file.delete() } }
            }
            activeReplayTempFile = null
        }
    }

    private fun cancelActiveReplayImmediate() {
        replayOrchestrationJob?.cancel()
        replayTransitionClearJob?.cancel()
        broadcastEngine.stopLiveStreamReplay()
        _uiState.update {
            it.copy(
                match = it.match.copy(isReplayActive = false),
                replayPlaybackState = ReplayPlaybackState.Idle,
                replayTransition = null,
            )
        }
        activeReplayTempFile?.let { file ->
            runCatching { file.delete() }
        }
        activeReplayTempFile = null
    }

    private fun triggerReplayTransitionWipe(durationMs: Long) {
        val event = ReplayTransitionEvent(id = ++transitionIdCounter, durationMs = durationMs)
        _uiState.update { it.copy(replayTransition = event) }
        replayTransitionClearJob?.cancel()
        replayTransitionClearJob = viewModelScope.launch {
            delay(durationMs + 80L)
            _uiState.update { state ->
                if (state.replayTransition?.id == event.id) state.copy(replayTransition = null) else state
            }
        }
    }

    private fun triggerGoalBanner(
        isHome: Boolean,
        teamName: String,
        teamAbbr: String,
        teamLogoUri: String?,
        scoreLine: String,
        accentColorArgb: Long,
        secondaryColorArgb: Long,
        durationMs: Long,
    ) {
        val banner = GoalBanner(
            id = ++bannerIdCounter,
            isHome = isHome,
            teamName = teamName,
            teamAbbr = teamAbbr,
            teamLogoUri = teamLogoUri,
            scoreLine = scoreLine,
            accentColorArgb = accentColorArgb,
            secondaryColorArgb = secondaryColorArgb,
        )
        _uiState.update { it.copy(match = it.match.copy(activeGoalBanner = banner)) }
        pushOverlayToEncoder()

        bannerDismissJob?.cancel()
        bannerDismissJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { state ->
                if (state.match.activeGoalBanner?.id == banner.id) {
                    state.copy(match = state.match.copy(activeGoalBanner = null))
                } else {
                    state
                }
            }
            pushOverlayToEncoder()
        }
    }

    fun toggleMatchClock() {
        registerHudInteraction()
        val nowRunning = !_uiState.value.match.clockRunning
        _uiState.update { it.copy(match = it.match.copy(clockRunning = nowRunning)) }
        if (nowRunning) {
            startMatchClockLoop()
            triggerMatchIntroBanner(durationMs = 5_000L)
        } else {
            matchClockJob?.cancel()
            pushOverlayToEncoder()
        }
    }

    private fun triggerMatchIntroBanner(durationMs: Long) {
        val intro = MatchIntroBanner(
            id = ++introIdCounter,
            stadiumName = _uiState.value.match.stadiumName,
        )
        _uiState.update { it.copy(match = it.match.copy(activeMatchIntro = intro)) }
        pushOverlayToEncoder()

        matchIntroDismissJob?.cancel()
        matchIntroDismissJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { state ->
                if (state.match.activeMatchIntro?.id == intro.id) {
                    state.copy(match = state.match.copy(activeMatchIntro = null))
                } else {
                    state
                }
            }
            pushOverlayToEncoder()
        }
    }

    private fun startMatchClockLoop() {
        matchClockJob?.cancel()
        matchClockJob = viewModelScope.launch {
            while (isActive && _uiState.value.match.clockRunning) {
                delay(1_000L)
                _uiState.update { state ->
                    state.copy(match = state.match.copy(elapsedSeconds = state.match.elapsedSeconds + 1))
                }
                pushOverlayToEncoder()
            }
        }
    }

    fun resetMatch() {
        matchClockJob?.cancel()
        bannerDismissJob?.cancel()
        matchIntroDismissJob?.cancel()
        cancelActiveReplayImmediate()
        _uiState.update { state ->
            state.copy(
                match = state.match.copy(
                    home = state.match.home.copy(score = 0),
                    away = state.match.away.copy(score = 0),
                    elapsedSeconds = 0,
                    clockRunning = false,
                    activeGoalBanner = null,
                    activeMatchIntro = null,
                    isReplayActive = false,
                ),
            )
        }
        pushOverlayToEncoder()
    }

    // --- Team, Stadium, Persistent Media, Watermark Position, Replay & Audio Settings ---

    fun updateStadiumName(stadiumName: String) {
        _uiState.update { state ->
            state.copy(match = state.match.copy(stadiumName = stadiumName))
        }
        viewModelScope.launch {
            repository.saveMatchConfig(_uiState.value.match)
        }
        pushOverlayToEncoder()
    }

    fun updateTeam(
        isHome: Boolean,
        name: String? = null,
        abbreviation: String? = null,
        colorArgb: Long? = null,
        secondaryColorArgb: Long? = null,
        clearLogo: Boolean = false,
    ) {
        _uiState.update { state ->
            val cur = if (isHome) state.match.home else state.match.away
            val updated = cur.copy(
                name = name ?: cur.name,
                abbreviation = (abbreviation ?: cur.abbreviation).uppercase().take(3),
                colorArgb = colorArgb ?: cur.colorArgb,
                secondaryColorArgb = secondaryColorArgb ?: cur.secondaryColorArgb,
                logoUri = if (clearLogo) null else cur.logoUri,
            )
            val newMatch = if (isHome) state.match.copy(home = updated) else state.match.copy(away = updated)
            state.copy(match = newMatch)
        }
        viewModelScope.launch {
            if (clearLogo) {
                LocalMediaStorage.deleteSlotImages(appContext, if (isHome) "home_logo" else "away_logo")
            }
            repository.saveMatchConfig(_uiState.value.match)
        }
        pushOverlayToEncoder()
    }

    fun persistPickedTeamLogo(isHome: Boolean, sourceUri: Uri) {
        viewModelScope.launch {
            val slot = if (isHome) "home_logo" else "away_logo"
            val persistedUri = LocalMediaStorage.persistPickedImage(appContext, sourceUri, slot) ?: return@launch
            _uiState.update { state ->
                val cur = if (isHome) state.match.home else state.match.away
                val updated = cur.copy(logoUri = persistedUri)
                val newMatch = if (isHome) state.match.copy(home = updated) else state.match.copy(away = updated)
                state.copy(match = newMatch)
            }
            repository.saveMatchConfig(_uiState.value.match)
            pushOverlayToEncoder()
        }
    }

    fun persistPickedWatermarkLogo(sourceUri: Uri) {
        viewModelScope.launch {
            val persistedUri = LocalMediaStorage.persistPickedImage(appContext, sourceUri, "watermark_logo") ?: return@launch
            _uiState.update { state ->
                state.copy(overlay = state.overlay.copy(watermarkLogoUri = persistedUri, showWatermark = true))
            }
            repository.saveOverlayConfig(_uiState.value.overlay)
            pushOverlayToEncoder()
        }
    }

    fun clearWatermarkLogo() {
        _uiState.update { state ->
            state.copy(overlay = state.overlay.copy(watermarkLogoUri = null))
        }
        viewModelScope.launch {
            LocalMediaStorage.deleteSlotImages(appContext, "watermark_logo")
            repository.saveOverlayConfig(_uiState.value.overlay)
        }
        pushOverlayToEncoder()
    }

    fun updateWatermarkOffset(offsetX: Float, offsetY: Float) = updateOverlay {
        it.copy(
            watermarkOffsetX = offsetX.coerceIn(0f, 1f),
            watermarkOffsetY = offsetY.coerceIn(0f, 1f),
        )
    }

    fun resetWatermarkPosition() = updateWatermarkOffset(1.0f, 0.0f)

    fun toggleGoalReplayEnabled(enabled: Boolean) {
        if (!enabled) {
            cancelActiveReplayImmediate()
            previewReplayBuffer.clear()
        }
        updateOverlay { it.copy(goalReplayEnabled = enabled) }
    }

    fun updateGoalReplayDuration(seconds: Int) = updateOverlay {
        it.copy(goalReplayDurationSec = seconds.coerceIn(10, 15))
    }

    fun addGoalAudioClips(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val addedClips = uris.mapNotNull { uri ->
                LocalMediaStorage.persistPickedAudio(appContext, uri)
            }
            if (addedClips.isEmpty()) return@launch
            _uiState.update { state ->
                val updatedList = state.overlay.goalAudioClips + addedClips
                state.copy(
                    overlay = state.overlay.copy(
                        goalAudioClips = updatedList,
                        goalAudioEnabled = true,
                    ),
                )
            }
            repository.saveOverlayConfig(_uiState.value.overlay)
        }
    }

    fun removeGoalAudioClip(clipId: String) {
        val target = _uiState.value.overlay.goalAudioClips.firstOrNull { it.id == clipId } ?: return
        if (_uiState.value.playingPreviewAudioId == clipId) {
            goalAudioPlayer.stop()
        }
        _uiState.update { state ->
            state.copy(
                overlay = state.overlay.copy(
                    goalAudioClips = state.overlay.goalAudioClips.filterNot { it.id == clipId },
                ),
            )
        }
        viewModelScope.launch {
            LocalMediaStorage.deleteLocalFile(target.fileUri)
            repository.saveOverlayConfig(_uiState.value.overlay)
        }
    }

    fun toggleGoalAudioEnabled(enabled: Boolean) {
        if (!enabled) goalAudioPlayer.stop()
        updateOverlay { it.copy(goalAudioEnabled = enabled) }
    }

    fun togglePreviewGoalAudio(clip: GoalAudioClip) {
        goalAudioPlayer.togglePreview(clip)
    }

    fun updateOverlay(transform: (OverlayConfig) -> OverlayConfig) {
        _uiState.update { state -> state.copy(overlay = transform(state.overlay)) }
        viewModelScope.launch { repository.saveOverlayConfig(_uiState.value.overlay) }
        pushOverlayToEncoder()
    }

    fun updateScoreboardScale(scale: Float) = updateOverlay {
        it.copy(scoreboardScale = scale.coerceIn(0.50f, 1.50f))
    }

    fun updateWatermarkSize(sizeDp: Float) = updateOverlay {
        it.copy(watermarkSizeDp = sizeDp.coerceIn(24f, 96f))
    }

    fun updateStreamSettings(transform: (StreamSettings) -> StreamSettings) {
        _uiState.update { state -> state.copy(streamSettings = transform(state.streamSettings)) }
        viewModelScope.launch { repository.saveStreamSettings(_uiState.value.streamSettings) }
    }

    fun selectVideoProfile(profile: VideoProfile) = updateStreamSettings { it.copy(videoProfile = profile) }
    fun selectBroadcastPrivacy(privacy: YouTubePrivacy) = updateStreamSettings { it.copy(broadcastPrivacy = privacy) }

    private fun pushOverlayToEncoder() {
        val s = _uiState.value
        broadcastEngine.updateOverlayState(s.match, s.overlay)
    }

    private fun hasNetworkConnection(): Boolean {
        val cm = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    override fun onCleared() {
        super.onCleared()
        matchClockJob?.cancel()
        hudAutoHideJob?.cancel()
        bannerDismissJob?.cancel()
        matchIntroDismissJob?.cancel()
        cancelActiveReplayImmediate()
        previewReplayBuffer.clear()
        goalAudioPlayer.release()
        broadcastEngine.release()
    }
}
