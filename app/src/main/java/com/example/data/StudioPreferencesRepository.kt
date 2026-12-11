package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.GoalAudioClip
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.StreamSettings
import com.example.model.TeamInfo
import com.example.model.VideoProfile
import com.example.model.YouTubePrivacy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "suenos_tv_studio")

data class PersistedStudioConfig(
    val matchDefaults: MatchState,
    val overlay: OverlayConfig,
    val streamSettings: StreamSettings,
    val savedYoutubeEmail: String?,
    val savedYoutubeChannel: String?,
)

class StudioPreferencesRepository(private val context: Context) {

    private object Keys {
        val HOME_NAME = stringPreferencesKey("home_name")
        val HOME_ABBR = stringPreferencesKey("home_abbr")
        val HOME_COLOR = longPreferencesKey("home_color")
        val HOME_SECONDARY_COLOR = longPreferencesKey("home_secondary_color")
        val HOME_LOGO = stringPreferencesKey("home_logo")
        val AWAY_NAME = stringPreferencesKey("away_name")
        val AWAY_ABBR = stringPreferencesKey("away_abbr")
        val AWAY_COLOR = longPreferencesKey("away_color")
        val AWAY_SECONDARY_COLOR = longPreferencesKey("away_secondary_color")
        val AWAY_LOGO = stringPreferencesKey("away_logo")
        val STADIUM_NAME = stringPreferencesKey("stadium_name")

        val SHOW_SCOREBOARD = booleanPreferencesKey("show_scoreboard")
        val SCOREBOARD_SCALE = floatPreferencesKey("scoreboard_scale")
        val SHOW_WATERMARK = booleanPreferencesKey("show_watermark")
        val WATERMARK_LOGO = stringPreferencesKey("watermark_logo")
        val WATERMARK_SIZE_DP = floatPreferencesKey("watermark_size_dp")
        val WATERMARK_OFFSET_X = floatPreferencesKey("watermark_offset_x")
        val WATERMARK_OFFSET_Y = floatPreferencesKey("watermark_offset_y")
        val GOAL_AUDIO_ENABLED = booleanPreferencesKey("goal_audio_enabled")
        val GOAL_AUDIO_CLIPS_JSON = stringPreferencesKey("goal_audio_clips_json")
        val GOAL_REPLAY_ENABLED = booleanPreferencesKey("goal_replay_enabled")
        val GOAL_REPLAY_DURATION_SEC = intPreferencesKey("goal_replay_duration_sec")

        val RTMP_URL = stringPreferencesKey("rtmp_url")
        val STREAM_KEY = stringPreferencesKey("stream_key")
        val BROADCAST_TITLE = stringPreferencesKey("broadcast_title")
        val BROADCAST_PRIVACY = stringPreferencesKey("broadcast_privacy")
        val VIDEO_PROFILE = stringPreferencesKey("video_profile")
        val AUTO_HIDE_HUD = booleanPreferencesKey("auto_hide_hud")
        val YOUTUBE_EMAIL = stringPreferencesKey("youtube_email")
        val YOUTUBE_CHANNEL = stringPreferencesKey("youtube_channel")
    }

    val configFlow: Flow<PersistedStudioConfig> = context.studioDataStore.data.map { prefs ->
        val homeLogo = sanitizePersistedMediaUri(prefs[Keys.HOME_LOGO])
        val awayLogo = sanitizePersistedMediaUri(prefs[Keys.AWAY_LOGO])
        val watermarkLogo = sanitizePersistedMediaUri(prefs[Keys.WATERMARK_LOGO])
        val audioClips = deserializeGoalAudioClips(prefs[Keys.GOAL_AUDIO_CLIPS_JSON])

        val home = TeamInfo(
            name = prefs[Keys.HOME_NAME] ?: "Mi Equipo",
            abbreviation = prefs[Keys.HOME_ABBR] ?: "LOC",
            colorArgb = prefs[Keys.HOME_COLOR] ?: 0xFF00E676L,
            secondaryColorArgb = prefs[Keys.HOME_SECONDARY_COLOR] ?: 0xFFF8FAFCL,
            logoUri = homeLogo,
        )
        val away = TeamInfo(
            name = prefs[Keys.AWAY_NAME] ?: "Rival",
            abbreviation = prefs[Keys.AWAY_ABBR] ?: "VIS",
            colorArgb = prefs[Keys.AWAY_COLOR] ?: 0xFF2563EBL,
            secondaryColorArgb = prefs[Keys.AWAY_SECONDARY_COLOR] ?: 0xFFF8FAFCL,
            logoUri = awayLogo,
        )

        val profile = prefs[Keys.VIDEO_PROFILE]?.let {
            runCatching { VideoProfile.valueOf(it) }.getOrNull()
        } ?: VideoProfile.HD_720_30

        val privacy = prefs[Keys.BROADCAST_PRIVACY]?.let {
            runCatching { YouTubePrivacy.valueOf(it) }.getOrNull()
        } ?: YouTubePrivacy.PUBLIC

        PersistedStudioConfig(
            matchDefaults = MatchState(
                home = home,
                away = away,
                stadiumName = prefs[Keys.STADIUM_NAME] ?: "Estadio Sueños",
            ),
            overlay = OverlayConfig(
                showScoreboard = prefs[Keys.SHOW_SCOREBOARD] ?: true,
                scoreboardScale = (prefs[Keys.SCOREBOARD_SCALE] ?: 0.70f).coerceIn(0.50f, 1.50f),
                showWatermark = prefs[Keys.SHOW_WATERMARK] ?: true,
                watermarkLogoUri = watermarkLogo,
                watermarkSizeDp = (prefs[Keys.WATERMARK_SIZE_DP] ?: 46f).coerceIn(24f, 96f),
                watermarkOffsetX = (prefs[Keys.WATERMARK_OFFSET_X] ?: 1.0f).coerceIn(0f, 1f),
                watermarkOffsetY = (prefs[Keys.WATERMARK_OFFSET_Y] ?: 0.0f).coerceIn(0f, 1f),
                goalAudioEnabled = prefs[Keys.GOAL_AUDIO_ENABLED] ?: true,
                goalAudioClips = audioClips,
                goalReplayEnabled = prefs[Keys.GOAL_REPLAY_ENABLED] ?: true,
                goalReplayDurationSec = (prefs[Keys.GOAL_REPLAY_DURATION_SEC] ?: 12).coerceIn(10, 15),
            ),
            streamSettings = StreamSettings(
                rtmpUrl = prefs[Keys.RTMP_URL] ?: StreamSettings.DEFAULT_YOUTUBE_RTMP_URL,
                streamKey = prefs[Keys.STREAM_KEY] ?: "",
                broadcastTitle = prefs[Keys.BROADCAST_TITLE] ?: "",
                broadcastPrivacy = privacy,
                videoProfile = profile,
                autoHideHud = prefs[Keys.AUTO_HIDE_HUD] ?: true,
            ),
            savedYoutubeEmail = prefs[Keys.YOUTUBE_EMAIL]?.takeIf { it.isNotBlank() },
            savedYoutubeChannel = prefs[Keys.YOUTUBE_CHANNEL]?.takeIf { it.isNotBlank() },
        )
    }

    private fun sanitizePersistedMediaUri(raw: String?): String? {
        val value = raw?.takeIf { it.isNotBlank() } ?: return null
        if (value.startsWith("content://")) return null
        return if (LocalMediaStorage.resolveExistingFile(value) != null) value else null
    }

    private fun serializeGoalAudioClips(clips: List<GoalAudioClip>): String {
        val arr = JSONArray()
        clips.forEach { clip ->
            val obj = JSONObject().apply {
                put("id", clip.id)
                put("name", clip.displayName)
                put("uri", clip.fileUri)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun deserializeGoalAudioClips(raw: String?): List<GoalAudioClip> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val out = mutableListOf<GoalAudioClip>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").takeIf { it.isNotBlank() } ?: continue
                val name = obj.optString("name").ifBlank { "Audio gol" }
                val uri = sanitizePersistedMediaUri(obj.optString("uri")) ?: continue
                out.add(GoalAudioClip(id = id, displayName = name, fileUri = uri))
            }
            out
        }.getOrDefault(emptyList())
    }

    suspend fun saveMatchConfig(match: MatchState) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.HOME_NAME] = match.home.name
            prefs[Keys.HOME_ABBR] = match.home.abbreviation
            prefs[Keys.HOME_COLOR] = match.home.colorArgb
            prefs[Keys.HOME_SECONDARY_COLOR] = match.home.secondaryColorArgb
            prefs[Keys.HOME_LOGO] = match.home.logoUri.orEmpty()
            prefs[Keys.AWAY_NAME] = match.away.name
            prefs[Keys.AWAY_ABBR] = match.away.abbreviation
            prefs[Keys.AWAY_COLOR] = match.away.colorArgb
            prefs[Keys.AWAY_SECONDARY_COLOR] = match.away.secondaryColorArgb
            prefs[Keys.AWAY_LOGO] = match.away.logoUri.orEmpty()
            prefs[Keys.STADIUM_NAME] = match.stadiumName
        }
    }

    suspend fun saveOverlayConfig(overlay: OverlayConfig) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.SHOW_SCOREBOARD] = overlay.showScoreboard
            prefs[Keys.SCOREBOARD_SCALE] = overlay.scoreboardScale
            prefs[Keys.SHOW_WATERMARK] = overlay.showWatermark
            prefs[Keys.WATERMARK_LOGO] = overlay.watermarkLogoUri.orEmpty()
            prefs[Keys.WATERMARK_SIZE_DP] = overlay.watermarkSizeDp
            prefs[Keys.WATERMARK_OFFSET_X] = overlay.watermarkOffsetX
            prefs[Keys.WATERMARK_OFFSET_Y] = overlay.watermarkOffsetY
            prefs[Keys.GOAL_AUDIO_ENABLED] = overlay.goalAudioEnabled
            prefs[Keys.GOAL_AUDIO_CLIPS_JSON] = serializeGoalAudioClips(overlay.goalAudioClips)
            prefs[Keys.GOAL_REPLAY_ENABLED] = overlay.goalReplayEnabled
            prefs[Keys.GOAL_REPLAY_DURATION_SEC] = overlay.goalReplayDurationSec
        }
    }

    suspend fun saveStreamSettings(settings: StreamSettings) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.RTMP_URL] = settings.rtmpUrl
            prefs[Keys.STREAM_KEY] = settings.streamKey
            prefs[Keys.BROADCAST_TITLE] = settings.broadcastTitle
            prefs[Keys.BROADCAST_PRIVACY] = settings.broadcastPrivacy.name
            prefs[Keys.VIDEO_PROFILE] = settings.videoProfile.name
            prefs[Keys.AUTO_HIDE_HUD] = settings.autoHideHud
        }
    }

    suspend fun saveYoutubeAccount(email: String?, channelTitle: String?) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.YOUTUBE_EMAIL] = email.orEmpty()
            prefs[Keys.YOUTUBE_CHANNEL] = channelTitle.orEmpty()
        }
    }
}
