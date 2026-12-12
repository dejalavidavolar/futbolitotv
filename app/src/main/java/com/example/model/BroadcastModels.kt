package com.example.model

import android.os.SystemClock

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

data class ConnectionTestState(
    val isTesting: Boolean = false,
    val uploadMbps: Float? = null,
    val latencyMs: Int? = null,
    val recommendedProfile: VideoProfile? = null,
    val errorMessage: String? = null,
)

data class GoalAudioClip(
    val id: String,
    val displayName: String,
    val fileUri: String,
)

enum class GraphicsPack(
    val id: String,
    val displayName: String,
) {
    CHAMPIONS(id = "champions", displayName = "Champions"),
}

data class GoalBanner(
    val id: Long,
    val isHome: Boolean,
    val teamName: String,
    val teamAbbr: String,
    val teamLogoUri: String?,
    val scoreLine: String,
    val accentColorArgb: Long,
    val secondaryColorArgb: Long = 0xFFF8FAFCL,
    val previousScore: Int = 0,
    val newScore: Int = 1,
    val startedAtElapsedMs: Long = SystemClock.elapsedRealtime(),
)

data class MatchIntroBanner(
    val id: Long,
    val stadiumName: String,
    val startedAtElapsedMs: Long = SystemClock.elapsedRealtime(),
)

sealed interface ReplayPlaybackState {
    data object Idle : ReplayPlaybackState
    data class PlayingMp4(
        val id: Long,
        val filePath: String,
        val durationMs: Long,
    ) : ReplayPlaybackState
}

data class ReplayTransitionEvent(
    val id: Long,
    val durationMs: Long = 820L,
    val startedAtElapsedMs: Long = SystemClock.elapsedRealtime(),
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
        name = "Sueños de Niñez FC",
        abbreviation = "SDN",
        colorArgb = 0xFF15803DL,
        secondaryColorArgb = 0xFF111418L,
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
    val lastReplayIsHomeGoal: Boolean = false,
) {
    fun formattedClock(): String {
        val minutes = elapsedSeconds / 60
        val seconds = elapsedSeconds % 60
        return "%02d:%02d".format(minutes, seconds)
    }

    fun broadcastTitle(): String {
        val homeLabel = home.name.trim().ifBlank { home.abbreviation.ifBlank { "Local" } }
        val awayLabel = away.name.trim().ifBlank { away.abbreviation.ifBlank { "Rival" } }
        return "$homeLabel vs $awayLabel"
    }
}

data class OverlayConfig(
    val graphicsPack: GraphicsPack = GraphicsPack.CHAMPIONS,
    val showScoreboard: Boolean = true,
    val goalAudioEnabled: Boolean = true,
    val goalAudioClips: List<GoalAudioClip> = emptyList(),
    val goalReplayEnabled: Boolean = true,
    val goalReplayDurationSec: Int = 12,
)

data class StreamSettings(
    val rtmpUrl: String = DEFAULT_YOUTUBE_RTMP_URL,
    val streamKey: String = "",
    val videoProfile: VideoProfile = VideoProfile.HD_720_30,
    val saveRecordingToDevice: Boolean = true,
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
        val isSavingToDevice: Boolean = false,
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
    val connectionTest: ConnectionTestState = ConnectionTestState(),
    val connectionState: StreamConnectionState = StreamConnectionState.Idle,
    val lastSavedRecordingMessage: String? = null,
    val hudVisible: Boolean = true,
    val ecoScreenActive: Boolean = false,
    val zoomRatio: Float = 1.0f,
    val setupSheetTab: SetupTab? = null,
    val playingPreviewAudioId: String? = null,
    val replayPlaybackState: ReplayPlaybackState = ReplayPlaybackState.Idle,
    val replayTransition: ReplayTransitionEvent? = null,
)
