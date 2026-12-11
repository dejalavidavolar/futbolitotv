package com.example.model

enum class ScoreboardStyle(val displayName: String) {
    TNT_SPORTS("TNT Sports"),
    ESPN("ESPN"),
    FOX_SPORTS("Fox Sports"),
    LALIGA("LaLiga"),
    PREMIER_LEAGUE("Premier League"),
    SERIE_A("Calcio"),
}

enum class EnergyPreset(
    val width: Int,
    val height: Int,
    val fps: Int,
    val videoBitrateBps: Int,
    val audioBitrateBps: Int,
) {
    ECO(
        width = 1280,
        height = 720,
        fps = 30,
        videoBitrateBps = 2_200_000,
        audioBitrateBps = 96_000,
    ),
    BALANCED(
        width = 1280,
        height = 720,
        fps = 30,
        videoBitrateBps = 3_500_000,
        audioBitrateBps = 128_000,
    ),
    FULL_HD(
        width = 1920,
        height = 1080,
        fps = 30,
        videoBitrateBps = 5_000_000,
        audioBitrateBps = 128_000,
    ),
}

enum class YouTubePrivacy(val apiValue: String) {
    PUBLIC("public"),
    UNLISTED("unlisted"),
    PRIVATE("private"),
}

data class GoalBanner(
    val id: Long,
    val teamName: String,
    val teamAbbr: String,
    val teamLogoUri: String?,
    val scoreLine: String,
    val accentColorArgb: Long,
)

data class TeamInfo(
    val name: String,
    val abbreviation: String,
    val colorArgb: Long,
    val logoUri: String? = null,
    val score: Int = 0,
)

data class MatchState(
    val home: TeamInfo = TeamInfo(
        name = "Mi Equipo",
        abbreviation = "LOC",
        colorArgb = 0xFF00E676L,
    ),
    val away: TeamInfo = TeamInfo(
        name = "Rival",
        abbreviation = "VIS",
        colorArgb = 0xFF2563EBL,
    ),
    val elapsedSeconds: Int = 0,
    val clockRunning: Boolean = false,
    val activeGoalBanner: GoalBanner? = null,
) {
    fun formattedClock(): String {
        val minutes = elapsedSeconds / 60
        val seconds = elapsedSeconds % 60
        return "%02d:%02d".format(minutes, seconds)
    }
}

data class OverlayConfig(
    val style: ScoreboardStyle = ScoreboardStyle.TNT_SPORTS,
    val showScoreboard: Boolean = true,
    val showWatermark: Boolean = true,
    val watermarkText: String = "SUEÑOS TV",
    val watermarkLogoUri: String? = null,
)

data class YouTubeAccountState(
    val accountEmail: String? = null,
    val channelTitle: String? = null,
    val channelThumbnailUri: String? = null,
    val accessToken: String? = null,
    val isConnectingAccount: Boolean = false,
    val activeBroadcastId: String? = null,
    val statusNote: String? = null,
) {
    val isConnected: Boolean
        get() = !accountEmail.isNullOrBlank() && !accessToken.isNullOrBlank()
}

data class StreamSettings(
    val rtmpUrl: String = DEFAULT_YOUTUBE_RTMP_URL,
    val streamKey: String = "",
    val broadcastTitle: String = "",
    val broadcastPrivacy: YouTubePrivacy = YouTubePrivacy.PUBLIC,
    val energyPreset: EnergyPreset = EnergyPreset.ECO,
    val autoHideHud: Boolean = true,
) {
    val hasManualKey: Boolean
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
    MY_TEAM,
}

data class StudioUiState(
    val match: MatchState = MatchState(),
    val overlay: OverlayConfig = OverlayConfig(),
    val streamSettings: StreamSettings = StreamSettings(),
    val youtubeAccount: YouTubeAccountState = YouTubeAccountState(),
    val connectionState: StreamConnectionState = StreamConnectionState.Idle,
    val deviceHealth: DeviceHealthState = DeviceHealthState(),
    val hudVisible: Boolean = true,
    val ecoScreenActive: Boolean = false,
    val zoomRatio: Float = 1.0f,
    val setupSheetTab: SetupTab? = null,
)
