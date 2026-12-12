package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.GoalAudioClip
import com.example.model.GraphicsPack
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.StreamSettings
import com.example.model.TeamInfo
import com.example.model.VideoProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "suenos_tv_studio")

data class PersistedStudioConfig(
    val matchDefaults: MatchState,
    val overlay: OverlayConfig,
    val streamSettings: StreamSettings,
    val seededDefaultAudioIds: Set<String> = emptySet(),
    val defaultHomeEmblemSeeded: Boolean = false,
    val defaultHomeColorsSeeded: Boolean = false,
)

class StudioPreferencesRepository(private val context: Context) {

    private object Keys {
        val HOME_NAME = stringPreferencesKey("home_name")
        val HOME_ABBR = stringPreferencesKey("home_abbr")
        val HOME_COLOR = longPreferencesKey("home_color")
        val HOME_SECONDARY_COLOR = longPreferencesKey("home_secondary_color")
        val HOME_LOGO = stringPreferencesKey("home_logo")
        val DEFAULT_HOME_EMBLEM_SEEDED = booleanPreferencesKey("default_home_emblem_seeded")
        val DEFAULT_HOME_COLORS_SEEDED = booleanPreferencesKey("default_home_colors_seeded")
        val AWAY_NAME = stringPreferencesKey("away_name")
        val AWAY_ABBR = stringPreferencesKey("away_abbr")
        val AWAY_COLOR = longPreferencesKey("away_color")
        val AWAY_SECONDARY_COLOR = longPreferencesKey("away_secondary_color")
        val AWAY_LOGO = stringPreferencesKey("away_logo")
        val STADIUM_NAME = stringPreferencesKey("stadium_name")

        val GRAPHICS_PACK = stringPreferencesKey("graphics_pack")
        val SHOW_SCOREBOARD = booleanPreferencesKey("show_scoreboard")
        val GOAL_AUDIO_ENABLED = booleanPreferencesKey("goal_audio_enabled")
        val GOAL_AUDIO_CLIPS_JSON = stringPreferencesKey("goal_audio_clips_json")
        val SEEDED_DEFAULT_AUDIO_IDS = stringSetPreferencesKey("seeded_default_audio_ids")
        val GOAL_REPLAY_ENABLED = booleanPreferencesKey("goal_replay_enabled")
        val GOAL_REPLAY_DURATION_SEC = intPreferencesKey("goal_replay_duration_sec")

        val RTMP_URL = stringPreferencesKey("rtmp_url")
        val STREAM_KEY = stringPreferencesKey("stream_key")
        val VIDEO_PROFILE = stringPreferencesKey("video_profile")
        val SAVE_RECORDING_TO_DEVICE = booleanPreferencesKey("save_recording_to_device")
    }

    val configFlow: Flow<PersistedStudioConfig> = context.studioDataStore.data.map { prefs ->
        val homeLogo = sanitizePersistedMediaUri(prefs[Keys.HOME_LOGO])
        val awayLogo = sanitizePersistedMediaUri(prefs[Keys.AWAY_LOGO])
        val audioClips = deserializeGoalAudioClips(prefs[Keys.GOAL_AUDIO_CLIPS_JSON])

        val home = TeamInfo(
            name = prefs[Keys.HOME_NAME] ?: "Sueños de Niñez FC",
            abbreviation = prefs[Keys.HOME_ABBR] ?: "SDN",
            colorArgb = prefs[Keys.HOME_COLOR] ?: 0xFF15803DL,
            secondaryColorArgb = prefs[Keys.HOME_SECONDARY_COLOR] ?: 0xFF111418L,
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

        val pack = prefs[Keys.GRAPHICS_PACK]?.let {
            runCatching { GraphicsPack.valueOf(it) }.getOrNull()
        } ?: GraphicsPack.CHAMPIONS

        PersistedStudioConfig(
            matchDefaults = MatchState(
                home = home,
                away = away,
                stadiumName = prefs[Keys.STADIUM_NAME] ?: "Estadio Sueños",
            ),
            overlay = OverlayConfig(
                graphicsPack = pack,
                showScoreboard = prefs[Keys.SHOW_SCOREBOARD] ?: true,
                goalAudioEnabled = prefs[Keys.GOAL_AUDIO_ENABLED] ?: true,
                goalAudioClips = audioClips,
                goalReplayEnabled = prefs[Keys.GOAL_REPLAY_ENABLED] ?: true,
                goalReplayDurationSec = (prefs[Keys.GOAL_REPLAY_DURATION_SEC] ?: 12).coerceIn(10, 15),
            ),
            streamSettings = StreamSettings(
                rtmpUrl = prefs[Keys.RTMP_URL] ?: StreamSettings.DEFAULT_YOUTUBE_RTMP_URL,
                streamKey = prefs[Keys.STREAM_KEY] ?: "",
                videoProfile = profile,
                saveRecordingToDevice = prefs[Keys.SAVE_RECORDING_TO_DEVICE] ?: true,
            ),
            seededDefaultAudioIds = prefs[Keys.SEEDED_DEFAULT_AUDIO_IDS].orEmpty(),
            defaultHomeEmblemSeeded = prefs[Keys.DEFAULT_HOME_EMBLEM_SEEDED] ?: false,
            defaultHomeColorsSeeded = prefs[Keys.DEFAULT_HOME_COLORS_SEEDED] ?: false,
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
            prefs[Keys.GRAPHICS_PACK] = overlay.graphicsPack.name
            prefs[Keys.SHOW_SCOREBOARD] = overlay.showScoreboard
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
            prefs[Keys.VIDEO_PROFILE] = settings.videoProfile.name
            prefs[Keys.SAVE_RECORDING_TO_DEVICE] = settings.saveRecordingToDevice
        }
    }

    suspend fun markDefaultAudiosSeeded(ids: Set<String>) {
        if (ids.isEmpty()) return
        context.studioDataStore.edit { prefs ->
            val current = prefs[Keys.SEEDED_DEFAULT_AUDIO_IDS].orEmpty()
            prefs[Keys.SEEDED_DEFAULT_AUDIO_IDS] = current + ids
        }
    }

    suspend fun markDefaultHomeEmblemSeeded() {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_HOME_EMBLEM_SEEDED] = true
        }
    }

    suspend fun markDefaultHomeColorsSeeded() {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.DEFAULT_HOME_COLORS_SEEDED] = true
        }
    }
}
