package com.example.model

enum class VideoProfile(
    val width: Int,
    val height: Int,
    val fps: Int,
    val videoBitrateBps: Int,
    val audioBitrateBps: Int,
) {
    HD_720_30(
        width = 1280,
        height = 720,
        fps = 30,
        videoBitrateBps = 2_500_000,
        audioBitrateBps = 96_000,
    ),
    HD_720_60(
        width = 1280,
        height = 720,
        fps = 60,
        videoBitrateBps = 4_000_000,
        audioBitrateBps = 128_000,
    ),
    FHD_1080_30(
        width = 1920,
        height = 1080,
        fps = 30,
        videoBitrateBps = 4_500_000,
        audioBitrateBps = 128_000,
    ),
    FHD_1080_60(
        width = 1920,
        height = 1080,
        fps = 60,
        videoBitrateBps = 6_500_000,
        audioBitrateBps = 128_000,
    ),
}

enum class YouTubePrivacy(val apiValue: String) {
    PUBLIC("public"),
    UNLISTED("unlisted"),
    PRIVATE("private"),
}

data class GoalAudioClip(
    val id: String,
    val displayName: String,
    val fileUri: String,
)

data class GoalBanner(
    val id: Long,
    val isHome: Boolean,
    val teamName: String,
    val teamAbbr: String,
    val teamLogoUri: String?,
    val scoreLine: String,
    val accentColorArgb: Long,
    val secondaryColorArgb: Long = 0xFFF8FAFCL,
)

data class MatchIntroBanner(
    val id: Long,
    val stadiumName: String,
)

data class ReplayCapturedFrame(
    val timestampMs: Long,
    val jpegBytes: ByteArray,
)

sealed interface ReplayPlaybackState {
    data object Idle : ReplayPlaybackState
    data class PlayingMp4(
        val id: Long,
        val filePath: String,
        val durationMs: Long,
    ) : ReplayPlaybackState

    data class PlayingFrames(
        val id: Long,
        val frames: List<ReplayCapturedFrame>,
    ) : ReplayPlaybackState
}

data class ReplayTransitionEvent(
    val id: Long,
    val durationMs: Long = 960L,
)

data class TeamInfo(
    val name: String,
    val abbreviation: String,
    val colorArgb: Long,
    val secondaryColorArgb: Long = 0xFFF8FAFCL,
    val logoUri: String? = null,
    val score: Int = 0,
)

data class MatchState(
    val home: TeamInfo = TeamInfo(
        name = "Mi Equipo",
        abbreviation = "LOC",
        colorArgb = 0xFF00E676L,
        secondaryColorArgb = 0xFFF8FAFCL,
    ),
    val away: TeamInfo = TeamInfo(
        name = "Rival",
        abbreviation = "VIS",
        colorArgb = 0xFF2563EBL,
        secondaryColorArgb = 0xFFF8FAFCL,
    ),
    val stadiumName: String = "Estadio Sueños",
    val elapsedSeconds: Int = 0,
    val clockRunning: Boolean = false,
    val activeGoalBanner: GoalBanner? = null,
    val activeMatchIntro: MatchIntroBanner? = null,
    val isReplayActive: Boolean = false,
) {
    fun formattedClock(): String {
        val minutes = elapsedSeconds / 60
        val seconds = elapsedSeconds % 60
        return "%02d:%02d".format(minutes, seconds)
    }
}

data class OverlayConfig(
    val showScoreboard: Boolean = true,
    val scoreboardScale: Float = 0.70f,
    val showWatermark: Boolean = true,
    val watermarkLogoUri: String? = null,
    val watermarkSizeDp: Float = 46f,
    val watermarkOffsetX: Float = 1.0f,
    val watermarkOffsetY: Float = 0.0f,
    val goalAudioEnabled: Boolean = true,
    val goalAudioClips: List<GoalAudioClip> = emptyList(),
    val goalReplayEnabled: Boolean = true,
    val goalReplayDurationSec: Int = 12,
)

data class YouTubeAccountState(
    val accountEmail: String? = null,
    val channelTitle: String? = null,
    val channelThumbnailUri: String? = null,
    val accessToken: String? = null,
    val isConnectingAccount: Boolean = false,
    val activeBroadcastId: String? = null,
    val statusNote: String? = null,
    val needsSignatureSetup: Boolean = false,
) {
    val isConnected: Boolean
        get() = !accountEmail.isNullOrBlank() && !accessToken.isNullOrBlank()
}

data class StreamSettings(
    val rtmpUrl: String = DEFAULT_YOUTUBE_RTMP_URL,
    val streamKey: String = "",
    val broadcastTitle: String = "",
    val broadcastPrivacy: YouTubePrivacy = YouTubePrivacy.PUBLIC,
    val videoProfile: VideoProfile = VideoProfile.HD_720_30,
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
    val hudVisible: Boolean = true,
    val ecoScreenActive: Boolean = false,
    val zoomRatio: Float = 1.0f,
    val setupSheetTab: SetupTab? = null,
    val playingPreviewAudioId: String? = null,
    val replayPlaybackState: ReplayPlaybackState = ReplayPlaybackState.Idle,
    val replayTransition: ReplayTransitionEvent? = null,
)
