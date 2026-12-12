package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.RawRes
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.audio.GoalAudioPlayer
import com.example.data.LocalMediaStorage
import com.example.data.StudioPreferencesRepository
import com.example.model.ConnectionTestState
import com.example.model.GoalAudioClip
import com.example.model.GoalBanner
import com.example.model.GraphicsPack
import com.example.model.MatchIntroBanner
import com.example.model.OverlayConfig
import com.example.model.ReplayPlaybackState
import com.example.model.ReplayTransitionEvent
import com.example.model.SetupTab
import com.example.model.StreamConnectionState
import com.example.model.StreamSettings
import com.example.model.StudioUiState
import com.example.model.VideoProfile
import com.example.streaming.LiveBroadcastEngine
import com.example.streaming.LocalPreviewReplayRecorder
import com.example.streaming.NetworkSpeedTester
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
    private val goalAudioPlayer = GoalAudioPlayer(appContext)
    val previewReplayRecorder = LocalPreviewReplayRecorder(appContext)
    val broadcastEngine = LiveBroadcastEngine(appContext)

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var matchClockJob: Job? = null
    private var hudAutoHideJob: Job? = null
    private var bannerDismissJob: Job? = null
    private var matchIntroDismissJob: Job? = null
    private var replayOrchestrationJob: Job? = null
    private var replayTransitionClearJob: Job? = null
    private var speedTestJob: Job? = null
    private var savedNoticeDismissJob: Job? = null
    private var overlaySaveDebounceJob: Job? = null
    private var matchSaveDebounceJob: Job? = null
    private var streamSaveDebounceJob: Job? = null
    private var overlayPushDebounceJob: Job? = null
    private var activeReplayTempFile: File? = null

    private var bannerIdCounter = 0L
    private var introIdCounter = 0L
    private var replayIdCounter = 0L
    private var transitionIdCounter = 0L
    private var lastFinishedReplayId = -1L
    private var exitWipeTriggeredForReplayId = -1L
    private var exitWipeStartedAtMs = 0L

    init {
        broadcastEngine.setMicMuted(false)

        viewModelScope.launch {
            val saved = repository.configFlow.first()
            var hydratedMatch = saved.matchDefaults
            var hydratedOverlay = saved.overlay

            if (!saved.defaultHomeEmblemSeeded) {
                var home = hydratedMatch.home
                var matchChanged = false
                if (home.name == "Mi Equipo") {
                    home = home.copy(name = "Sueños de Niñez FC")
                    matchChanged = true
                }
                if (home.abbreviation == "LOC") {
                    home = home.copy(abbreviation = "SDN")
                    matchChanged = true
                }
                if (home.logoUri.isNullOrBlank()) {
                    val seededLogoUri = LocalMediaStorage.persistBundledImage(
                        context = appContext,
                        resId = R.raw.emblem_suenos_fc,
                        slotKey = "home_logo",
                    )
                    if (seededLogoUri != null) {
                        home = home.copy(logoUri = seededLogoUri)
                        matchChanged = true
                    }
                }
                if (matchChanged) {
                    hydratedMatch = hydratedMatch.copy(home = home)
                    repository.saveMatchConfig(hydratedMatch)
                }
                repository.markDefaultHomeEmblemSeeded()
            }

            if (!saved.defaultHomeColorsSeeded) {
                var home = hydratedMatch.home
                var colorsChanged = false
                if (home.colorArgb == 0xFF00E676L) {
                    home = home.copy(colorArgb = 0xFF15803DL)
                    colorsChanged = true
                }
                if (home.secondaryColorArgb == 0xFFF8FAFCL) {
                    home = home.copy(secondaryColorArgb = 0xFF111418L)
                    colorsChanged = true
                }
                if (colorsChanged) {
                    hydratedMatch = hydratedMatch.copy(home = home)
                    repository.saveMatchConfig(hydratedMatch)
                }
                repository.markDefaultHomeColorsSeeded()
            }

            val unseededDefaults = DEFAULT_GOAL_AUDIOS.filter { it.id !in saved.seededDefaultAudioIds }
            if (unseededDefaults.isNotEmpty()) {
                val existingIds = hydratedOverlay.goalAudioClips.mapTo(mutableSetOf()) { it.id }
                val newlySeededClips = mutableListOf<GoalAudioClip>()
                for (defaultClip in unseededDefaults) {
                    if (defaultClip.id in existingIds) continue
                    val persisted = LocalMediaStorage.persistBundledAudio(
                        context = appContext,
                        resId = defaultClip.resId,
                        clipId = defaultClip.id,
                        displayName = defaultClip.displayName,
                        fileName = defaultClip.fileName,
                    )
                    if (persisted != null) {
                        newlySeededClips.add(persisted)
                    }
                }
                if (newlySeededClips.isNotEmpty()) {
                    hydratedOverlay = hydratedOverlay.copy(
                        goalAudioClips = hydratedOverlay.goalAudioClips + newlySeededClips,
                    )
                    repository.saveOverlayConfig(hydratedOverlay)
                }
                repository.markDefaultAudiosSeeded(unseededDefaults.mapTo(mutableSetOf()) { it.id })
            }

            _uiState.update { current ->
                current.copy(
                    match = current.match.copy(
                        home = hydratedMatch.home,
                        away = hydratedMatch.away,
                        stadiumName = hydratedMatch.stadiumName,
                    ),
                    overlay = hydratedOverlay,
                    streamSettings = saved.streamSettings,
                )
            }
            pushOverlayToEncoder()
        }

        viewModelScope.launch {
            goalAudioPlayer.playingClipId.collect { playingId ->
                _uiState.update { it.copy(playingPreviewAudioId = playingId) }
            }
        }

        viewModelScope.launch {
            broadcastEngine.connectionState.collect { connState ->
                _uiState.update { it.copy(connectionState = connState) }
                when (connState) {
                    is StreamConnectionState.Live -> {
                        if (_uiState.value.setupSheetTab == null) {
                            scheduleHudAutoHide()
                        }
                    }
                    is StreamConnectionState.Reconnecting -> {
                        hudAutoHideJob?.cancel()
                    }
                    is StreamConnectionState.Error -> {
                        hudAutoHideJob?.cancel()
                        _uiState.update { it.copy(hudVisible = true, ecoScreenActive = false) }
                    }
                    else -> Unit
                }
            }
        }

        viewModelScope.launch {
            broadcastEngine.lastSavedFileName.collect { savedFileName ->
                if (!savedFileName.isNullOrBlank()) {
                    _uiState.update {
                        it.copy(
                            lastSavedRecordingMessage = "Video guardado en Películas/Sueños TV ($savedFileName)",
                        )
                    }
                    broadcastEngine.clearSavedNotice()
                    savedNoticeDismissJob?.cancel()
                    savedNoticeDismissJob = viewModelScope.launch {
                        delay(5_500L)
                        _uiState.update { it.copy(lastSavedRecordingMessage = null) }
                    }
                }
            }
        }
    }

    // --- Native HD/FHD Preview Replay Recorder ---

    fun startPreviewReplayRecorder(profile: VideoProfile) {
        previewReplayRecorder.start(profile)
    }

    fun stopPreviewReplayRecorder() {
        previewReplayRecorder.stop()
    }

    fun updateDisplayRotation(surfaceRotation: Int) {
        broadcastEngine.setDisplayRotation(surfaceRotation)
        previewReplayRecorder.setDisplayRotation(surfaceRotation)
    }

    // --- HUD & Zoom ---

    fun showHudControls() {
        _uiState.update { it.copy(hudVisible = true) }
        scheduleHudAutoHideIfLive()
    }

    fun hideHudControls() {
        hudAutoHideJob?.cancel()
        _uiState.update { it.copy(hudVisible = false) }
    }

    fun toggleHudVisibility() {
        if (_uiState.value.hudVisible) hideHudControls() else showHudControls()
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

    fun dismissSavedRecordingNotice() {
        savedNoticeDismissJob?.cancel()
        _uiState.update { it.copy(lastSavedRecordingMessage = null) }
    }

    // --- Upload Connection Speed Test & Recommended Mode ---

    fun runConnectionSpeedTest() {
        if (!hasNetworkConnection()) {
            _uiState.update {
                it.copy(
                    connectionTest = ConnectionTestState(
                        isTesting = false,
                        errorMessage = "Sin conexión a internet. Verifica tus datos móviles o Wi-Fi.",
                    ),
                )
            }
            return
        }

        speedTestJob?.cancel()
        _uiState.update {
            it.copy(
                connectionTest = it.connectionTest.copy(
                    isTesting = true,
                    errorMessage = null,
                ),
            )
        }
        speedTestJob = viewModelScope.launch {
            try {
                val result = NetworkSpeedTester.runUploadTest()
                _uiState.update {
                    it.copy(
                        connectionTest = ConnectionTestState(
                            isTesting = false,
                            uploadMbps = result.uploadMbps,
                            latencyMs = result.latencyMs,
                            recommendedProfile = result.recommendedProfile,
                            errorMessage = null,
                        ),
                    )
                }
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        connectionTest = it.connectionTest.copy(
                            isTesting = false,
                            errorMessage = "No se pudo completar el test de conexión. Intenta nuevamente.",
                        ),
                    )
                }
            }
        }
    }

    fun applyRecommendedVideoProfile() {
        val recommended = _uiState.value.connectionTest.recommendedProfile ?: return
        selectVideoProfile(recommended)
    }

    // --- Live RTMP Broadcast & Local Device Video Recording ---

    fun toggleBroadcast() {
        val state = _uiState.value
        when (state.connectionState) {
            is StreamConnectionState.Live,
            is StreamConnectionState.Connecting,
            is StreamConnectionState.Reconnecting -> {
                stopActivePipeline()
            }
            is StreamConnectionState.Idle,
            is StreamConnectionState.Error -> {
                if (!state.streamSettings.hasManualKey) {
                    openSetupSheet(SetupTab.YOUTUBE_ECO)
                    return
                }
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
                broadcastEngine.setMicMuted(false)
                broadcastEngine.startBroadcast(
                    settings = state.streamSettings,
                    match = state.match,
                    overlay = state.overlay,
                )
            }
        }
    }

    private fun stopActivePipeline() {
        cancelActiveReplayImmediate()
        broadcastEngine.stopBroadcast()
        _uiState.update {
            it.copy(
                ecoScreenActive = false,
                hudVisible = true,
            )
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

    // --- Match Controls (Goal Animation + Random Audio + Accurate 10-15s Instant Replay) ---

    fun adjustScore(isHome: Boolean, delta: Int) {
        registerHudInteraction()
        var scoreIncreased = false
        var previousScore = 0
        var updatedScore = 0
        _uiState.update { state ->
            val target = if (isHome) state.match.home else state.match.away
            previousScore = target.score
            val newScore = (target.score + delta).coerceIn(0, 99)
            updatedScore = newScore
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
                previousScore = previousScore,
                newScore = updatedScore,
                durationMs = 2_450L,
            )

            // Play a random configured goal audio clip synced to the phone's volume AND mix into live stream
            val overlay = currentState.overlay
            if (overlay.goalAudioEnabled && overlay.goalAudioClips.isNotEmpty()) {
                val chosenFile = goalAudioPlayer.playRandom(overlay.goalAudioClips)
                if (chosenFile != null) {
                    broadcastEngine.triggerLiveGoalAudio(
                        file = chosenFile,
                        volume = goalAudioPlayer.currentPhoneVolumeRatio(),
                    )
                }
            }

            // Launch automatic 10-15s instant goal replay preceded by exact Champions League transition wipe
            if (overlay.goalReplayEnabled && !match.isReplayActive) {
                scheduleInstantGoalReplay(overlay.goalReplayDurationSec, isHomeGoal = isHome)
            }
        } else {
            pushOverlayToEncoder()
        }
    }

    private fun scheduleInstantGoalReplay(durationSec: Int, isHomeGoal: Boolean) {
        replayOrchestrationJob?.cancel()
        replayOrchestrationJob = viewModelScope.launch {
            // Brief capture window (1.1s) after +1 so the ball impact & initial celebration are cleanly included
            delay(1_100L)

            val isPipelineRunning = broadcastEngine.isCurrentlyRunning()
            val preparedMp4 = withContext(Dispatchers.IO) {
                if (isPipelineRunning) {
                    broadcastEngine.exportLiveReplayMp4(durationSec)
                } else {
                    previewReplayRecorder.exportLastSecondsMp4(durationSec)
                }
            } ?: return@launch

            // Let viewers watch the exact scoreboard GOOOL + score roll finish (~1.6s), then fire Champions Starball wipe!
            delay(1_600L)

            val replayId = ++replayIdCounter
            exitWipeTriggeredForReplayId = -1L
            exitWipeStartedAtMs = 0L
            triggerReplayTransitionWipe(durationMs = 820L)

            // Cut seamlessly from Live -> Replay right as the translucent blue starball arm crosses the frame
            delay(410L)

            val (mp4File, clipDurationMs) = preparedMp4
            activeReplayTempFile?.let { runCatching { it.delete() } }
            activeReplayTempFile = mp4File
            previewReplayRecorder.setPaused(true)

            _uiState.update {
                it.copy(
                    match = it.match.copy(
                        isReplayActive = true,
                        lastReplayIsHomeGoal = isHomeGoal,
                    ),
                    replayPlaybackState = ReplayPlaybackState.PlayingMp4(
                        id = replayId,
                        filePath = mp4File.absolutePath,
                        durationMs = clipDurationMs,
                    ),
                )
            }
            pushOverlayToEncoder()

            if (isPipelineRunning) {
                // Inject the exact same HD/FHD replay into the live RTMP stream / local MP4 recording,
                // triggering the exit Starball wipe ~430ms BEFORE completion so live camera never flashes early!
                broadcastEngine.startLiveStreamReplay(
                    mp4File = mp4File,
                    onPrepareExitWipe = { onPrepareReplayExitWipe(replayId) },
                    onCompleted = { onReplayPlaybackFinished(replayId, fromLocalPreviewError = false) },
                )
            }

            // Safety watchdog so replay always returns to live even if MediaPlayer misses a callback
            delay(clipDurationMs.coerceAtLeast(3_000L) + 2_500L)
            onReplayPlaybackFinished(replayId, fromLocalPreviewError = false)
        }
    }

    /**
     * Fires the Champions League exit Starball wipe ~430ms BEFORE the replay finishes so the
     * sweeping Starball cleanly masks the Replay -> Live cut without any early live-camera flash.
     */
    fun onPrepareReplayExitWipe(replayId: Long) {
        viewModelScope.launch {
            val currentReplay = _uiState.value.replayPlaybackState
            val matchesCurrent = currentReplay is ReplayPlaybackState.PlayingMp4 && currentReplay.id == replayId
            if (!matchesCurrent || exitWipeTriggeredForReplayId == replayId) return@launch
            exitWipeTriggeredForReplayId = replayId
            exitWipeStartedAtMs = SystemClock.elapsedRealtime()
            triggerReplayTransitionWipe(durationMs = 820L)
        }
    }

    fun onReplayPlaybackFinished(replayId: Long, fromLocalPreviewError: Boolean = false) {
        viewModelScope.launch {
            if (fromLocalPreviewError && broadcastEngine.isCurrentlyRunning()) {
                // Never abort the live YouTube stream replay if the secondary on-screen preview hits a codec limit
                return@launch
            }
            if (lastFinishedReplayId == replayId) return@launch
            val currentReplay = _uiState.value.replayPlaybackState
            val matchesCurrent = when (currentReplay) {
                is ReplayPlaybackState.PlayingMp4 -> currentReplay.id == replayId
                ReplayPlaybackState.Idle -> false
            }
            if (!matchesCurrent) return@launch
            lastFinishedReplayId = replayId

            replayOrchestrationJob?.cancel()
            replayOrchestrationJob = viewModelScope.launch {
                // Ensure the exit wipe has started, and cut back to live at its exact peak coverage midpoint (~410ms)
                if (exitWipeTriggeredForReplayId != replayId) {
                    exitWipeTriggeredForReplayId = replayId
                    exitWipeStartedAtMs = SystemClock.elapsedRealtime()
                    triggerReplayTransitionWipe(durationMs = 820L)
                }
                val elapsedSinceWipe = (SystemClock.elapsedRealtime() - exitWipeStartedAtMs).coerceAtLeast(0L)
                val remainingToMidpoint = (410L - elapsedSinceWipe).coerceIn(0L, 410L)
                if (remainingToMidpoint > 0L) {
                    delay(remainingToMidpoint)
                }

                broadcastEngine.stopLiveStreamReplay()
                previewReplayRecorder.setPaused(false)
                _uiState.update {
                    it.copy(
                        match = it.match.copy(
                            isReplayActive = false,
                            lastReplayIsHomeGoal = false,
                        ),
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
    }

    private fun cancelActiveReplayImmediate() {
        replayOrchestrationJob?.cancel()
        replayTransitionClearJob?.cancel()
        exitWipeTriggeredForReplayId = -1L
        exitWipeStartedAtMs = 0L
        broadcastEngine.stopLiveStreamReplay()
        previewReplayRecorder.setPaused(false)
        _uiState.update {
            it.copy(
                match = it.match.copy(
                    isReplayActive = false,
                    lastReplayIsHomeGoal = false,
                ),
                replayPlaybackState = ReplayPlaybackState.Idle,
                replayTransition = null,
            )
        }
        pushOverlayToEncoder()
        activeReplayTempFile?.let { file ->
            runCatching { file.delete() }
        }
        activeReplayTempFile = null
    }

    private fun triggerReplayTransitionWipe(durationMs: Long) {
        val event = ReplayTransitionEvent(id = ++transitionIdCounter, durationMs = durationMs)
        _uiState.update { it.copy(replayTransition = event) }
        pushOverlayToEncoder()
        replayTransitionClearJob?.cancel()
        replayTransitionClearJob = viewModelScope.launch {
            delay(durationMs + 80L)
            _uiState.update { state ->
                if (state.replayTransition?.id == event.id) state.copy(replayTransition = null) else state
            }
            pushOverlayToEncoder()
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
        previousScore: Int,
        newScore: Int,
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
            previousScore = previousScore,
            newScore = newScore,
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
                    lastReplayIsHomeGoal = false,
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
        scheduleSaveMatchConfig()
        schedulePushOverlayToEncoder()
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
        if (clearLogo) {
            viewModelScope.launch {
                LocalMediaStorage.deleteSlotImages(appContext, if (isHome) "home_logo" else "away_logo")
            }
        }
        scheduleSaveMatchConfig()
        if (name != null || abbreviation != null) {
            schedulePushOverlayToEncoder()
        } else {
            pushOverlayToEncoder()
        }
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

    fun selectGraphicsPack(pack: GraphicsPack) = updateOverlay {
        it.copy(graphicsPack = pack)
    }

    fun toggleGoalReplayEnabled(enabled: Boolean) {
        if (!enabled) {
            cancelActiveReplayImmediate()
            previewReplayRecorder.stop()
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
        scheduleSaveOverlayConfig()
        pushOverlayToEncoder()
    }

    fun updateStreamSettings(transform: (StreamSettings) -> StreamSettings) {
        _uiState.update { state -> state.copy(streamSettings = transform(state.streamSettings)) }
        scheduleSaveStreamSettings()
    }

    private fun scheduleSaveOverlayConfig() {
        overlaySaveDebounceJob?.cancel()
        overlaySaveDebounceJob = viewModelScope.launch {
            delay(280L)
            repository.saveOverlayConfig(_uiState.value.overlay)
        }
    }

    private fun scheduleSaveMatchConfig() {
        matchSaveDebounceJob?.cancel()
        matchSaveDebounceJob = viewModelScope.launch {
            delay(280L)
            repository.saveMatchConfig(_uiState.value.match)
        }
    }

    private fun scheduleSaveStreamSettings() {
        streamSaveDebounceJob?.cancel()
        streamSaveDebounceJob = viewModelScope.launch {
            delay(280L)
            repository.saveStreamSettings(_uiState.value.streamSettings)
        }
    }

    fun selectVideoProfile(profile: VideoProfile) = updateStreamSettings { it.copy(videoProfile = profile) }

    fun toggleSaveRecordingToDevice(enabled: Boolean) = updateStreamSettings {
        it.copy(saveRecordingToDevice = enabled)
    }

    private fun pushOverlayToEncoder() {
        overlayPushDebounceJob?.cancel()
        val s = _uiState.value
        broadcastEngine.updateOverlayState(s.match, s.overlay, s.replayTransition)
    }

    private fun schedulePushOverlayToEncoder() {
        overlayPushDebounceJob?.cancel()
        overlayPushDebounceJob = viewModelScope.launch {
            delay(140L)
            val s = _uiState.value
            broadcastEngine.updateOverlayState(s.match, s.overlay, s.replayTransition)
        }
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
        speedTestJob?.cancel()
        savedNoticeDismissJob?.cancel()
        overlayPushDebounceJob?.cancel()
        cancelActiveReplayImmediate()
        previewReplayRecorder.release()
        goalAudioPlayer.release()
        broadcastEngine.release()
    }

    private data class BundledGoalAudio(
        val id: String,
        val displayName: String,
        val fileName: String,
        @RawRes val resId: Int,
    )

    companion object {
        private val DEFAULT_GOAL_AUDIOS = listOf(
            BundledGoalAudio(
                id = "default_claudio_palma",
                displayName = "Claudio Palma",
                fileName = "default_claudio_palma.mp3",
                resId = R.raw.goal_claudio_palma,
            ),
        )
    }
}
