package com.example.viewmodel

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.StudioPreferencesRepository
import com.example.model.ClockDirection
import com.example.model.EnergyPreset
import com.example.model.EventBannerType
import com.example.model.LiveEventBanner
import com.example.model.MatchPeriod
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ScoreboardPosition
import com.example.model.ScoreboardStyle
import com.example.model.SetupTab
import com.example.model.StreamConnectionState
import com.example.model.StreamSettings
import com.example.model.StudioUiState
import com.example.streaming.LiveBroadcastEngine
import com.example.system.DeviceHealthMonitor
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class StudioViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = StudioPreferencesRepository(application)
    private val healthMonitor = DeviceHealthMonitor(application)
    val broadcastEngine = LiveBroadcastEngine()

    private val _uiState = MutableStateFlow(StudioUiState())
    val uiState: StateFlow<StudioUiState> = _uiState.asStateFlow()

    private var matchClockJob: Job? = null
    private var hudAutoHideJob: Job? = null
    private var bannerDismissJob: Job? = null
    private var bannerIdCounter = 0L

    init {
        viewModelScope.launch {
            val saved = repository.configFlow.first()
            _uiState.update { current ->
                current.copy(
                    match = current.match.copy(
                        home = saved.matchDefaults.home,
                        away = saved.matchDefaults.away,
                        halfDurationMinutes = saved.matchDefaults.halfDurationMinutes,
                        clockDirection = saved.matchDefaults.clockDirection,
                    ),
                    overlay = saved.overlay,
                    streamSettings = saved.streamSettings,
                )
            }
            pushOverlayToEncoder()
        }

        viewModelScope.launch {
            healthMonitor.observeHealth().collect { health ->
                _uiState.update { it.copy(deviceHealth = health) }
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

    // --- HUD & Camera controls ---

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
            state.setupSheetTab == null &&
            state.quickEventDialogType == null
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
                s.setupSheetTab == null &&
                s.quickEventDialogType == null
            ) {
                _uiState.update { it.copy(hudVisible = false) }
            }
        }
    }

    fun setEcoScreenActive(active: Boolean) {
        _uiState.update { it.copy(ecoScreenActive = active, hudVisible = if (active) false else true) }
        if (!active) scheduleHudAutoHideIfLive()
    }

    fun toggleMicMuted() {
        registerHudInteraction()
        val next = !_uiState.value.micMuted
        broadcastEngine.setMicMuted(next)
        _uiState.update { it.copy(micMuted = next) }
    }

    fun toggleCameraFacing() {
        registerHudInteraction()
        _uiState.update { it.copy(useFrontCamera = !it.useFrontCamera, zoomRatio = 1.0f) }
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
        _uiState.update { it.copy(setupSheetTab = null) }
        scheduleHudAutoHideIfLive()
    }

    fun openQuickEventDialog(type: EventBannerType?) {
        hudAutoHideJob?.cancel()
        _uiState.update { it.copy(quickEventDialogType = type) }
        if (type == null) scheduleHudAutoHideIfLive()
    }

    // --- Live Broadcast (YouTube RTMP) ---

    fun toggleBroadcast() {
        val state = _uiState.value
        when (state.connectionState) {
            is StreamConnectionState.Live,
            is StreamConnectionState.Connecting,
            is StreamConnectionState.Reconnecting -> {
                broadcastEngine.stopBroadcast()
                _uiState.update { it.copy(ecoScreenActive = false, hudVisible = true) }
            }
            is StreamConnectionState.Idle,
            is StreamConnectionState.Error -> {
                if (!state.streamSettings.isConfigured) {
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
                broadcastEngine.setMicMuted(state.micMuted)
                broadcastEngine.startBroadcast(
                    settings = state.streamSettings,
                    match = state.match,
                    overlay = state.overlay,
                )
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

    // --- Fútbol 7 Match Actions ---

    fun adjustScore(isHome: Boolean, delta: Int) {
        registerHudInteraction()
        _uiState.update { state ->
            val target = if (isHome) state.match.home else state.match.away
            val newScore = (target.score + delta).coerceIn(0, 99)
            val updatedMatch = if (isHome) {
                state.match.copy(home = target.copy(score = newScore))
            } else {
                state.match.copy(away = target.copy(score = newScore))
            }
            state.copy(match = updatedMatch)
        }
        if (delta > 0) {
            val team = if (isHome) _uiState.value.match.home else _uiState.value.match.away
            triggerEventBanner(
                type = EventBannerType.GOAL,
                title = "¡GOOOOL!",
                subtitle = "${team.name} · ${_uiState.value.match.home.score} - ${_uiState.value.match.away.score}",
                accentColorArgb = team.colorArgb,
            )
        } else {
            pushOverlayToEncoder()
        }
    }

    fun adjustFouls(isHome: Boolean, delta: Int) {
        registerHudInteraction()
        _uiState.update { state ->
            val target = if (isHome) state.match.home else state.match.away
            val newFouls = (target.fouls + delta).coerceIn(0, 20)
            val updated = if (isHome) {
                state.match.copy(home = target.copy(fouls = newFouls))
            } else {
                state.match.copy(away = target.copy(fouls = newFouls))
            }
            state.copy(match = updated)
        }
        pushOverlayToEncoder()
    }

    fun toggleMatchClock() {
        registerHudInteraction()
        val nowRunning = !_uiState.value.match.clockRunning
        _uiState.update { it.copy(match = it.match.copy(clockRunning = nowRunning)) }
        if (nowRunning) {
            startMatchClockLoop()
        } else {
            matchClockJob?.cancel()
            pushOverlayToEncoder()
        }
    }

    private fun startMatchClockLoop() {
        matchClockJob?.cancel()
        matchClockJob = viewModelScope.launch {
            while (isActive && _uiState.value.match.clockRunning) {
                delay(1_000L)
                _uiState.update { state ->
                    val nextSec = state.match.elapsedSeconds + 1
                    state.copy(match = state.match.copy(elapsedSeconds = nextSec))
                }
                pushOverlayToEncoder()
            }
        }
    }

    fun advancePeriod() {
        registerHudInteraction()
        val nextPeriod = _uiState.value.match.period.next()
        val shouldResetClock = nextPeriod == MatchPeriod.FIRST_HALF || nextPeriod == MatchPeriod.SECOND_HALF
        if (nextPeriod == MatchPeriod.HALFTIME || nextPeriod == MatchPeriod.FULL_TIME) {
            matchClockJob?.cancel()
        }
        _uiState.update { state ->
            state.copy(
                match = state.match.copy(
                    period = nextPeriod,
                    elapsedSeconds = if (shouldResetClock) 0 else state.match.elapsedSeconds,
                    clockRunning = if (nextPeriod == MatchPeriod.HALFTIME || nextPeriod == MatchPeriod.FULL_TIME) {
                        false
                    } else {
                        state.match.clockRunning
                    },
                    addedMinutes = if (shouldResetClock) 0 else state.match.addedMinutes,
                ),
            )
        }
        when (nextPeriod) {
            MatchPeriod.HALFTIME -> triggerEventBanner(
                type = EventBannerType.HALFTIME,
                title = "DESCANSO",
                subtitle = "${_uiState.value.match.home.abbreviation} ${_uiState.value.match.home.score} - ${_uiState.value.match.away.score} ${_uiState.value.match.away.abbreviation}",
                accentColorArgb = 0xFF38BDF8L,
            )
            MatchPeriod.FULL_TIME -> triggerEventBanner(
                type = EventBannerType.FULLTIME,
                title = "FINAL DEL PARTIDO",
                subtitle = "${_uiState.value.match.home.name} ${_uiState.value.match.home.score} - ${_uiState.value.match.away.score} ${_uiState.value.match.away.name}",
                accentColorArgb = 0xFF00E676L,
            )
            else -> pushOverlayToEncoder()
        }
    }

    fun triggerEventBanner(
        type: EventBannerType,
        title: String,
        subtitle: String,
        accentColorArgb: Long,
        durationMs: Long = 5_000L,
    ) {
        val banner = LiveEventBanner(
            id = ++bannerIdCounter,
            type = type,
            title = title,
            subtitle = subtitle,
            accentColorArgb = accentColorArgb,
        )
        _uiState.update { it.copy(match = it.match.copy(activeBanner = banner), quickEventDialogType = null) }
        pushOverlayToEncoder()

        bannerDismissJob?.cancel()
        bannerDismissJob = viewModelScope.launch {
            delay(durationMs)
            _uiState.update { state ->
                if (state.match.activeBanner?.id == banner.id) {
                    state.copy(match = state.match.copy(activeBanner = null))
                } else {
                    state
                }
            }
            pushOverlayToEncoder()
        }
    }

    fun dismissBanner() {
        bannerDismissJob?.cancel()
        _uiState.update { it.copy(match = it.match.copy(activeBanner = null)) }
        pushOverlayToEncoder()
    }

    // --- Match Setup Updates ---

    fun updateTeam(
        isHome: Boolean,
        name: String? = null,
        abbreviation: String? = null,
        colorArgb: Long? = null,
        logoUri: String? = null,
        clearLogo: Boolean = false,
    ) {
        _uiState.update { state ->
            val cur = if (isHome) state.match.home else state.match.away
            val updated = cur.copy(
                name = name ?: cur.name,
                abbreviation = (abbreviation ?: cur.abbreviation).uppercase().take(3),
                colorArgb = colorArgb ?: cur.colorArgb,
                logoUri = if (clearLogo) null else (logoUri ?: cur.logoUri),
            )
            val newMatch = if (isHome) state.match.copy(home = updated) else state.match.copy(away = updated)
            state.copy(match = newMatch)
        }
        persistMatchConfig()
        pushOverlayToEncoder()
    }

    fun updateHalfDuration(minutes: Int) {
        _uiState.update { state ->
            state.copy(match = state.match.copy(halfDurationMinutes = minutes.coerceIn(5, 60)))
        }
        persistMatchConfig()
        pushOverlayToEncoder()
    }

    fun updateClockDirection(direction: ClockDirection) {
        _uiState.update { state ->
            state.copy(match = state.match.copy(clockDirection = direction))
        }
        persistMatchConfig()
        pushOverlayToEncoder()
    }

    fun adjustAddedMinutes(delta: Int) {
        _uiState.update { state ->
            val next = (state.match.addedMinutes + delta).coerceIn(0, 15)
            state.copy(match = state.match.copy(addedMinutes = next))
        }
        pushOverlayToEncoder()
    }

    fun swapTeams() {
        _uiState.update { state ->
            state.copy(
                match = state.match.copy(
                    home = state.match.away,
                    away = state.match.home,
                ),
            )
        }
        persistMatchConfig()
        pushOverlayToEncoder()
    }

    fun resetMatch() {
        matchClockJob?.cancel()
        _uiState.update { state ->
            state.copy(
                match = state.match.copy(
                    home = state.match.home.copy(score = 0, fouls = 0),
                    away = state.match.away.copy(score = 0, fouls = 0),
                    period = MatchPeriod.FIRST_HALF,
                    elapsedSeconds = 0,
                    clockRunning = false,
                    addedMinutes = 0,
                    activeBanner = null,
                ),
            )
        }
        pushOverlayToEncoder()
    }

    // --- Overlay Graphics Updates ---

    fun updateOverlay(transform: (OverlayConfig) -> OverlayConfig) {
        _uiState.update { state ->
            state.copy(overlay = transform(state.overlay))
        }
        viewModelScope.launch {
            repository.saveOverlayConfig(_uiState.value.overlay)
        }
        pushOverlayToEncoder()
    }

    fun updateScoreboardStyle(style: ScoreboardStyle) = updateOverlay { it.copy(style = style) }
    fun updateScoreboardPosition(position: ScoreboardPosition) = updateOverlay { it.copy(position = position) }
    fun toggleLowerThird() {
        registerHudInteraction()
        updateOverlay { it.copy(showLowerThird = !it.showLowerThird) }
    }

    // --- Stream & Energy Settings ---

    fun updateStreamSettings(transform: (StreamSettings) -> StreamSettings) {
        _uiState.update { state ->
            state.copy(streamSettings = transform(state.streamSettings))
        }
        viewModelScope.launch {
            repository.saveStreamSettings(_uiState.value.streamSettings)
        }
    }

    fun selectEnergyPreset(preset: EnergyPreset) = updateStreamSettings { it.copy(energyPreset = preset) }

    private fun persistMatchConfig() {
        val match = _uiState.value.match
        viewModelScope.launch {
            repository.saveMatchConfig(match)
        }
    }

    private fun pushOverlayToEncoder() {
        val s = _uiState.value
        broadcastEngine.updateOverlayState(s.match, s.overlay)
    }

    private fun hasNetworkConnection(): Boolean {
        val cm = getApplication<Application>().getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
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
        broadcastEngine.release()
    }
}
