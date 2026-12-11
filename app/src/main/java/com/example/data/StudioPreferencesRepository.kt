package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.EnergyPreset
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ScoreboardStyle
import com.example.model.StreamSettings
import com.example.model.TeamInfo
import com.example.model.YouTubePrivacy
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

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
        val HOME_LOGO = stringPreferencesKey("home_logo")
        val AWAY_NAME = stringPreferencesKey("away_name")
        val AWAY_ABBR = stringPreferencesKey("away_abbr")
        val AWAY_COLOR = longPreferencesKey("away_color")
        val AWAY_LOGO = stringPreferencesKey("away_logo")

        val OVERLAY_STYLE = stringPreferencesKey("overlay_style")
        val SHOW_SCOREBOARD = booleanPreferencesKey("show_scoreboard")
        val SHOW_WATERMARK = booleanPreferencesKey("show_watermark")
        val WATERMARK_TEXT = stringPreferencesKey("watermark_text")
        val WATERMARK_LOGO = stringPreferencesKey("watermark_logo")

        val RTMP_URL = stringPreferencesKey("rtmp_url")
        val STREAM_KEY = stringPreferencesKey("stream_key")
        val BROADCAST_TITLE = stringPreferencesKey("broadcast_title")
        val BROADCAST_PRIVACY = stringPreferencesKey("broadcast_privacy")
        val ENERGY_PRESET = stringPreferencesKey("energy_preset")
        val AUTO_HIDE_HUD = booleanPreferencesKey("auto_hide_hud")
        val YOUTUBE_EMAIL = stringPreferencesKey("youtube_email")
        val YOUTUBE_CHANNEL = stringPreferencesKey("youtube_channel")
    }

    val configFlow: Flow<PersistedStudioConfig> = context.studioDataStore.data.map { prefs ->
        val home = TeamInfo(
            name = prefs[Keys.HOME_NAME] ?: "Mi Equipo",
            abbreviation = prefs[Keys.HOME_ABBR] ?: "LOC",
            colorArgb = prefs[Keys.HOME_COLOR] ?: 0xFF00E676L,
            logoUri = prefs[Keys.HOME_LOGO]?.takeIf { it.isNotBlank() },
        )
        val away = TeamInfo(
            name = prefs[Keys.AWAY_NAME] ?: "Rival",
            abbreviation = prefs[Keys.AWAY_ABBR] ?: "VIS",
            colorArgb = prefs[Keys.AWAY_COLOR] ?: 0xFF2563EBL,
            logoUri = prefs[Keys.AWAY_LOGO]?.takeIf { it.isNotBlank() },
        )

        val style = prefs[Keys.OVERLAY_STYLE]?.let {
            runCatching { ScoreboardStyle.valueOf(it) }.getOrNull()
        } ?: ScoreboardStyle.TNT_SPORTS

        val preset = prefs[Keys.ENERGY_PRESET]?.let {
            runCatching { EnergyPreset.valueOf(it) }.getOrNull()
        } ?: EnergyPreset.ECO

        val privacy = prefs[Keys.BROADCAST_PRIVACY]?.let {
            runCatching { YouTubePrivacy.valueOf(it) }.getOrNull()
        } ?: YouTubePrivacy.PUBLIC

        PersistedStudioConfig(
            matchDefaults = MatchState(home = home, away = away),
            overlay = OverlayConfig(
                style = style,
                showScoreboard = prefs[Keys.SHOW_SCOREBOARD] ?: true,
                showWatermark = prefs[Keys.SHOW_WATERMARK] ?: true,
                watermarkText = prefs[Keys.WATERMARK_TEXT] ?: "SUEÑOS TV",
                watermarkLogoUri = prefs[Keys.WATERMARK_LOGO]?.takeIf { it.isNotBlank() },
            ),
            streamSettings = StreamSettings(
                rtmpUrl = prefs[Keys.RTMP_URL] ?: StreamSettings.DEFAULT_YOUTUBE_RTMP_URL,
                streamKey = prefs[Keys.STREAM_KEY] ?: "",
                broadcastTitle = prefs[Keys.BROADCAST_TITLE] ?: "",
                broadcastPrivacy = privacy,
                energyPreset = preset,
                autoHideHud = prefs[Keys.AUTO_HIDE_HUD] ?: true,
            ),
            savedYoutubeEmail = prefs[Keys.YOUTUBE_EMAIL]?.takeIf { it.isNotBlank() },
            savedYoutubeChannel = prefs[Keys.YOUTUBE_CHANNEL]?.takeIf { it.isNotBlank() },
        )
    }

    suspend fun saveMatchConfig(match: MatchState) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.HOME_NAME] = match.home.name
            prefs[Keys.HOME_ABBR] = match.home.abbreviation
            prefs[Keys.HOME_COLOR] = match.home.colorArgb
            prefs[Keys.HOME_LOGO] = match.home.logoUri.orEmpty()
            prefs[Keys.AWAY_NAME] = match.away.name
            prefs[Keys.AWAY_ABBR] = match.away.abbreviation
            prefs[Keys.AWAY_COLOR] = match.away.colorArgb
            prefs[Keys.AWAY_LOGO] = match.away.logoUri.orEmpty()
        }
    }

    suspend fun saveOverlayConfig(overlay: OverlayConfig) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.OVERLAY_STYLE] = overlay.style.name
            prefs[Keys.SHOW_SCOREBOARD] = overlay.showScoreboard
            prefs[Keys.SHOW_WATERMARK] = overlay.showWatermark
            prefs[Keys.WATERMARK_TEXT] = overlay.watermarkText
            prefs[Keys.WATERMARK_LOGO] = overlay.watermarkLogoUri.orEmpty()
        }
    }

    suspend fun saveStreamSettings(settings: StreamSettings) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.RTMP_URL] = settings.rtmpUrl
            prefs[Keys.STREAM_KEY] = settings.streamKey
            prefs[Keys.BROADCAST_TITLE] = settings.broadcastTitle
            prefs[Keys.BROADCAST_PRIVACY] = settings.broadcastPrivacy.name
            prefs[Keys.ENERGY_PRESET] = settings.energyPreset.name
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
