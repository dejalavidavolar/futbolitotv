package com.example.model

enum class MatchPeriod(val shortLabel: String, val displayName: String) {
    FIRST_HALF("1T", "1er Tiempo"),
    HALFTIME("ENT", "Descanso"),
    SECOND_HALF("2T", "2do Tiempo"),
    EXTRA_TIME("TE", "Tiempo Extra"),
    PENALTIES("PEN", "Penales"),
    FULL_TIME("FIN", "Final");

    fun next(): MatchPeriod = when (this) {
        FIRST_HALF -> HALFTIME
        HALFTIME -> SECOND_HALF
        SECOND_HALF -> FULL_TIME
        EXTRA_TIME -> PENALTIES
        PENALTIES -> FULL_TIME
        FULL_TIME -> FIRST_HALF
    }
}

enum class ClockDirection {
    COUNT_UP,
    COUNT_DOWN,
}

enum class ScoreboardStyle {
    MODERN,
    MINIMAL,
    CLASSIC,
}

enum class ScoreboardPosition {
    TOP_LEFT,
    TOP_CENTER,
    BOTTOM_LEFT,
    BOTTOM_CENTER,
}

enum class EnergyPreset(
    val width: Int,
    val height: Int,
    val fps: Int,
    val videoBitrateBps: Int,
    val audioBitrateBps: Int,
    val badge: String,
) {
    ECO(
        width = 1280,
        height = 720,
        fps = 30,
        videoBitrateBps = 2_200_000,
        audioBitrateBps = 96_000,
        badge = "720p · ECO",
    ),
    BALANCED(
        width = 1280,
        height = 720,
        fps = 30,
        videoBitrateBps = 3_500_000,
        audioBitrateBps = 128_000,
        badge = "720p · 3.5M",
    ),
    FULL_HD(
        width = 1920,
        height = 1080,
        fps = 30,
        videoBitrateBps = 5_000_000,
        audioBitrateBps = 128_000,
        badge = "1080p · HD",
    ),
}

enum class EventBannerType {
    GOAL,
    YELLOW_CARD,
    RED_CARD,
    HALFTIME,
    FULLTIME,
    CUSTOM,
}

data class LiveEventBanner(
    val id: Long,
    val type: EventBannerType,
    val title: String,
    val subtitle: String,
    val accentColorArgb: Long,
)

data class TeamInfo(
    val name: String,
    val abbreviation: String,
    val colorArgb: Long,
    val logoUri: String? = null,
    val score: Int = 0,
    val fouls: Int = 0,
)

data class MatchState(
    val home: TeamInfo = TeamInfo(
        name = "Local",
        abbreviation = "LOC",
        colorArgb = 0xFF00E676L,
    ),
    val away: TeamInfo = TeamInfo(
        name = "Visitante",
        abbreviation = "VIS",
        colorArgb = 0xFF2563EBL,
    ),
    val period: MatchPeriod = MatchPeriod.FIRST_HALF,
    val halfDurationMinutes: Int = 25,
    val elapsedSeconds: Int = 0,
    val clockRunning: Boolean = false,
    val clockDirection: ClockDirection = ClockDirection.COUNT_UP,
    val addedMinutes: Int = 0,
    val activeBanner: LiveEventBanner? = null,
) {
    fun formattedClock(): String {
        val totalHalfSeconds = halfDurationMinutes * 60
        val displaySeconds = when (clockDirection) {
            ClockDirection.COUNT_UP -> elapsedSeconds
            ClockDirection.COUNT_DOWN -> (totalHalfSeconds - elapsedSeconds).coerceAtLeast(0)
        }
        val minutes = displaySeconds / 60
        val seconds = displaySeconds % 60
        return "%02d:%02d".format(minutes, seconds)
    }
}

data class OverlayConfig(
    val style: ScoreboardStyle = ScoreboardStyle.MODERN,
    val position: ScoreboardPosition = ScoreboardPosition.TOP_LEFT,
    val showScoreboard: Boolean = true,
    val showWatermark: Boolean = true,
    val watermarkText: String = "SUEÑOS TV",
    val watermarkLogoUri: String? = null,
    val showSponsor: Boolean = false,
    val sponsorText: String = "",
    val sponsorLogoUri: String? = null,
    val showFouls: Boolean = false,
    val showLowerThird: Boolean = false,
    val lowerThirdText: String = "Fútbol 7 · Transmisión en Vivo",
)

data class StreamSettings(
    val rtmpUrl: String = DEFAULT_YOUTUBE_RTMP_URL,
    val streamKey: String = "",
    val energyPreset: EnergyPreset = EnergyPreset.ECO,
    val autoHideHud: Boolean = true,
    val lockLandscape: Boolean = false,
) {
    val isConfigured: Boolean
        get() = rtmpUrl.isNotBlank() && streamKey.isNotBlank()

    fun fullEndpoint(): String {
        val cleanBase = rtmpUrl.trim().trimEnd('/')
        val cleanKey = streamKey.trim().trimStart('/')
        return "$cleanBase/$cleanKey"
    }

    companion object {
        const val DEFAULT_YOUTUBE_RTMP_URL = "rtmp://a.rtmp.youtube.com/live2"
        const val SECURE_YOUTUBE_RTMPS_URL = "rtmps://a.rtmps.youtube.com/live2"
    }
}

sealed interface StreamConnectionState {
    data object Idle : StreamConnectionState
    data object Connecting : StreamConnectionState
    data class Live(
        val startedAtMs: Long,
        val bitrateKbps: Int = 0,
        val fps: Int = 0,
        val droppedFrames: Int = 0,
    ) : StreamConnectionState

    data class Reconnecting(val attempt: Int) : StreamConnectionState
    data class Error(val message: String) : StreamConnectionState
}

data class DeviceHealthState(
    val batteryPercent: Int = 100,
    val isCharging: Boolean = false,
    val temperatureCelsius: Int = 30,
    val isThermalHot: Boolean = false,
)

enum class SetupTab {
    MATCH,
    GRAPHICS,
    YOUTUBE_ECO,
}

data class StudioUiState(
    val match: MatchState = MatchState(),
    val overlay: OverlayConfig = OverlayConfig(),
    val streamSettings: StreamSettings = StreamSettings(),
    val connectionState: StreamConnectionState = StreamConnectionState.Idle,
    val deviceHealth: DeviceHealthState = DeviceHealthState(),
    val hudVisible: Boolean = true,
    val ecoScreenActive: Boolean = false,
    val micMuted: Boolean = false,
    val useFrontCamera: Boolean = false,
    val zoomRatio: Float = 1.0f,
    val setupSheetTab: SetupTab? = null,
    val quickEventDialogType: EventBannerType? = null,
)
