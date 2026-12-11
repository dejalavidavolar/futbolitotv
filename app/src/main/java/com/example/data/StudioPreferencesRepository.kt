package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ClockDirection
import com.example.model.EnergyPreset
import com.example.model.MatchState
import com.example.model.OverlayConfig
import com.example.model.ScoreboardPosition
import com.example.model.ScoreboardStyle
import com.example.model.StreamSettings
import com.example.model.TeamInfo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.studioDataStore: DataStore<Preferences> by preferencesDataStore(name = "suenos_tv_studio")

data class PersistedStudioConfig(
    val matchDefaults: MatchState,
    val overlay: OverlayConfig,
    val streamSettings: StreamSettings,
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
        val HALF_DURATION = intPreferencesKey("half_duration")
        val CLOCK_DIRECTION = stringPreferencesKey("clock_direction")

        val OVERLAY_STYLE = stringPreferencesKey("overlay_style")
        val OVERLAY_POSITION = stringPreferencesKey("overlay_position")
        val SHOW_SCOREBOARD = booleanPreferencesKey("show_scoreboard")
        val SHOW_WATERMARK = booleanPreferencesKey("show_watermark")
        val WATERMARK_TEXT = stringPreferencesKey("watermark_text")
        val WATERMARK_LOGO = stringPreferencesKey("watermark_logo")
        val SHOW_SPONSOR = booleanPreferencesKey("show_sponsor")
        val SPONSOR_TEXT = stringPreferencesKey("sponsor_text")
        val SPONSOR_LOGO = stringPreferencesKey("sponsor_logo")
        val SHOW_FOULS = booleanPreferencesKey("show_fouls")
        val SHOW_LOWER_THIRD = booleanPreferencesKey("show_lower_third")
        val LOWER_THIRD_TEXT = stringPreferencesKey("lower_third_text")

        val RTMP_URL = stringPreferencesKey("rtmp_url")
        val STREAM_KEY = stringPreferencesKey("stream_key")
        val ENERGY_PRESET = stringPreferencesKey("energy_preset")
        val AUTO_HIDE_HUD = booleanPreferencesKey("auto_hide_hud")
        val LOCK_LANDSCAPE = booleanPreferencesKey("lock_landscape")
    }

    val configFlow: Flow<PersistedStudioConfig> = context.studioDataStore.data.map { prefs ->
        val home = TeamInfo(
            name = prefs[Keys.HOME_NAME] ?: "Local",
            abbreviation = prefs[Keys.HOME_ABBR] ?: "LOC",
            colorArgb = prefs[Keys.HOME_COLOR] ?: 0xFF00E676L,
            logoUri = prefs[Keys.HOME_LOGO]?.takeIf { it.isNotBlank() },
        )
        val away = TeamInfo(
            name = prefs[Keys.AWAY_NAME] ?: "Visitante",
            abbreviation = prefs[Keys.AWAY_ABBR] ?: "VIS",
            colorArgb = prefs[Keys.AWAY_COLOR] ?: 0xFF2563EBL,
            logoUri = prefs[Keys.AWAY_LOGO]?.takeIf { it.isNotBlank() },
        )
        val clockDirection = prefs[Keys.CLOCK_DIRECTION]?.let {
            runCatching { ClockDirection.valueOf(it) }.getOrNull()
        } ?: ClockDirection.COUNT_UP

        val style = prefs[Keys.OVERLAY_STYLE]?.let {
            runCatching { ScoreboardStyle.valueOf(it) }.getOrNull()
        } ?: ScoreboardStyle.MODERN

        val position = prefs[Keys.OVERLAY_POSITION]?.let {
            runCatching { ScoreboardPosition.valueOf(it) }.getOrNull()
        } ?: ScoreboardPosition.TOP_LEFT

        val preset = prefs[Keys.ENERGY_PRESET]?.let {
            runCatching { EnergyPreset.valueOf(it) }.getOrNull()
        } ?: EnergyPreset.ECO

        PersistedStudioConfig(
            matchDefaults = MatchState(
                home = home,
                away = away,
                halfDurationMinutes = prefs[Keys.HALF_DURATION] ?: 25,
                clockDirection = clockDirection,
            ),
            overlay = OverlayConfig(
                style = style,
                position = position,
                showScoreboard = prefs[Keys.SHOW_SCOREBOARD] ?: true,
                showWatermark = prefs[Keys.SHOW_WATERMARK] ?: true,
                watermarkText = prefs[Keys.WATERMARK_TEXT] ?: "SUEÑOS TV",
                watermarkLogoUri = prefs[Keys.WATERMARK_LOGO]?.takeIf { it.isNotBlank() },
                showSponsor = prefs[Keys.SHOW_SPONSOR] ?: false,
                sponsorText = prefs[Keys.SPONSOR_TEXT] ?: "",
                sponsorLogoUri = prefs[Keys.SPONSOR_LOGO]?.takeIf { it.isNotBlank() },
                showFouls = prefs[Keys.SHOW_FOULS] ?: false,
                showLowerThird = prefs[Keys.SHOW_LOWER_THIRD] ?: false,
                lowerThirdText = prefs[Keys.LOWER_THIRD_TEXT] ?: "Fútbol 7 · Transmisión en Vivo",
            ),
            streamSettings = StreamSettings(
                rtmpUrl = prefs[Keys.RTMP_URL] ?: StreamSettings.DEFAULT_YOUTUBE_RTMP_URL,
                streamKey = prefs[Keys.STREAM_KEY] ?: "",
                energyPreset = preset,
                autoHideHud = prefs[Keys.AUTO_HIDE_HUD] ?: true,
                lockLandscape = prefs[Keys.LOCK_LANDSCAPE] ?: false,
            ),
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
            prefs[Keys.HALF_DURATION] = match.halfDurationMinutes
            prefs[Keys.CLOCK_DIRECTION] = match.clockDirection.name
        }
    }

    suspend fun saveOverlayConfig(overlay: OverlayConfig) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.OVERLAY_STYLE] = overlay.style.name
            prefs[Keys.OVERLAY_POSITION] = overlay.position.name
            prefs[Keys.SHOW_SCOREBOARD] = overlay.showScoreboard
            prefs[Keys.SHOW_WATERMARK] = overlay.showWatermark
            prefs[Keys.WATERMARK_TEXT] = overlay.watermarkText
            prefs[Keys.WATERMARK_LOGO] = overlay.watermarkLogoUri.orEmpty()
            prefs[Keys.SHOW_SPONSOR] = overlay.showSponsor
            prefs[Keys.SPONSOR_TEXT] = overlay.sponsorText
            prefs[Keys.SPONSOR_LOGO] = overlay.sponsorLogoUri.orEmpty()
            prefs[Keys.SHOW_FOULS] = overlay.showFouls
            prefs[Keys.SHOW_LOWER_THIRD] = overlay.showLowerThird
            prefs[Keys.LOWER_THIRD_TEXT] = overlay.lowerThirdText
        }
    }

    suspend fun saveStreamSettings(settings: StreamSettings) {
        context.studioDataStore.edit { prefs ->
            prefs[Keys.RTMP_URL] = settings.rtmpUrl
            prefs[Keys.STREAM_KEY] = settings.streamKey
            prefs[Keys.ENERGY_PRESET] = settings.energyPreset.name
            prefs[Keys.AUTO_HIDE_HUD] = settings.autoHideHud
            prefs[Keys.LOCK_LANDSCAPE] = settings.lockLandscape
        }
    }
}
