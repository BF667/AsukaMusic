package com.metrolist.android.data

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore by preferencesDataStore(name = "asukamusic_settings")

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

enum class AccentPreset(
    val label: String,
    val seedColor: Color,
) {
    ASUKA_CRIMSON("Apple Crimson", Color(0xFFFA243C)),
    ELECTRIC_VIOLET("Spatial Violet", Color(0xFF8B5CF6)),
    SYNTH_EMERALD("Studio Mint", Color(0xFF10B981)),
    SOLAR_AMBER("Warm Gold", Color(0xFFF59E0B)),
    CYBER_CYAN("Ocean Cyan", Color(0xFF06B6D4)),
}

enum class MiniPlayerStyle(val label: String) {
    EXPRESSIVE_PILL("Frosted Capsule"),
    DOCKED_BAR("Docked Glass"),
    COMPACT_CARD("Compact Card"),
}

enum class NavBarStyle(val label: String) {
    FLOATING_PILL("Frosted Dock"),
    STANDARD_M3("Classic Bar"),
}

data class UserPreferences(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val pureBlack: Boolean = false,
    val useDynamicColor: Boolean = false,
    val accentPreset: AccentPreset = AccentPreset.ASUKA_CRIMSON,
    val richPlayerEnabled: Boolean = true,
    val bassBounceIntensity: Float = 1.15f,
    val artworkCornerRadiusDp: Float = 18f,
    val vinylSpinEnabled: Boolean = false,
    val miniPlayerStyle: MiniPlayerStyle = MiniPlayerStyle.EXPRESSIVE_PILL,
    val navBarStyle: NavBarStyle = NavBarStyle.FLOATING_PILL,
    val compactDensity: Boolean = false,
    val bassBoostStrength: Float = 0.15f,
    val playbackSpeed: Float = 1.0f,
    val playbackPitch: Float = 1.0f,
    val skipSilence: Boolean = false,
    val canvasEnabled: Boolean = true,
    val hideExplicit: Boolean = false,
    val listenBrainzToken: String = "",
    val lastFmSessionKey: String = "",
    val lastFmUsername: String = "",
)

class SettingsRepository(private val context: Context) {
    private object Keys {
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val PURE_BLACK = booleanPreferencesKey("pure_black")
        val DYNAMIC_COLOR = booleanPreferencesKey("dynamic_color")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val RICH_PLAYER = booleanPreferencesKey("rich_player")
        val BASS_BOUNCE_INTENSITY = floatPreferencesKey("bass_bounce_intensity")
        val ARTWORK_CORNER_RADIUS = floatPreferencesKey("artwork_corner_radius")
        val VINYL_SPIN = booleanPreferencesKey("vinyl_spin")
        val MINI_PLAYER_STYLE = stringPreferencesKey("mini_player_style")
        val NAV_BAR_STYLE = stringPreferencesKey("nav_bar_style")
        val COMPACT_DENSITY = booleanPreferencesKey("compact_density")
        val BASS_BOOST = floatPreferencesKey("bass_boost")
        val PLAYBACK_SPEED = floatPreferencesKey("playback_speed")
        val PLAYBACK_PITCH = floatPreferencesKey("playback_pitch")
        val SKIP_SILENCE = booleanPreferencesKey("skip_silence")
        val CANVAS_ENABLED = booleanPreferencesKey("canvas_enabled")
        val HIDE_EXPLICIT = booleanPreferencesKey("hide_explicit")
        val LISTENBRAINZ_TOKEN = stringPreferencesKey("listenbrainz_token")
        val LASTFM_SESSION = stringPreferencesKey("lastfm_session")
        val LASTFM_USER = stringPreferencesKey("lastfm_user")
    }

    val preferences: Flow<UserPreferences> = context.settingsDataStore.data.map { prefs ->
        UserPreferences(
            themeMode = prefs[Keys.THEME_MODE]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: ThemeMode.DARK,
            pureBlack = prefs[Keys.PURE_BLACK] ?: false,
            useDynamicColor = prefs[Keys.DYNAMIC_COLOR] ?: false,
            accentPreset = prefs[Keys.ACCENT_PRESET]?.let { runCatching { AccentPreset.valueOf(it) }.getOrNull() } ?: AccentPreset.ASUKA_CRIMSON,
            richPlayerEnabled = prefs[Keys.RICH_PLAYER] ?: true,
            bassBounceIntensity = (prefs[Keys.BASS_BOUNCE_INTENSITY] ?: 1.15f).coerceIn(0.2f, 1.8f),
            artworkCornerRadiusDp = (prefs[Keys.ARTWORK_CORNER_RADIUS] ?: 18f).coerceIn(8f, 160f),
            vinylSpinEnabled = prefs[Keys.VINYL_SPIN] ?: false,
            miniPlayerStyle = prefs[Keys.MINI_PLAYER_STYLE]?.let { runCatching { MiniPlayerStyle.valueOf(it) }.getOrNull() } ?: MiniPlayerStyle.EXPRESSIVE_PILL,
            navBarStyle = prefs[Keys.NAV_BAR_STYLE]?.let { runCatching { NavBarStyle.valueOf(it) }.getOrNull() } ?: NavBarStyle.FLOATING_PILL,
            compactDensity = prefs[Keys.COMPACT_DENSITY] ?: false,
            bassBoostStrength = (prefs[Keys.BASS_BOOST] ?: 0.15f).coerceIn(0f, 1f),
            playbackSpeed = (prefs[Keys.PLAYBACK_SPEED] ?: 1.0f).coerceIn(0.5f, 2.0f),
            playbackPitch = (prefs[Keys.PLAYBACK_PITCH] ?: 1.0f).coerceIn(0.75f, 1.35f),
            skipSilence = prefs[Keys.SKIP_SILENCE] ?: false,
            canvasEnabled = prefs[Keys.CANVAS_ENABLED] ?: true,
            hideExplicit = prefs[Keys.HIDE_EXPLICIT] ?: false,
            listenBrainzToken = prefs[Keys.LISTENBRAINZ_TOKEN].orEmpty(),
            lastFmSessionKey = prefs[Keys.LASTFM_SESSION].orEmpty(),
            lastFmUsername = prefs[Keys.LASTFM_USER].orEmpty(),
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.settingsDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setPureBlack(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.PURE_BLACK] = enabled }
    }

    suspend fun setUseDynamicColor(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.DYNAMIC_COLOR] = enabled }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.settingsDataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
    }

    suspend fun setRichPlayerEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.RICH_PLAYER] = enabled }
    }

    suspend fun setBassBounceIntensity(intensity: Float) {
        context.settingsDataStore.edit { it[Keys.BASS_BOUNCE_INTENSITY] = intensity.coerceIn(0.2f, 1.8f) }
    }

    suspend fun setArtworkCornerRadiusDp(radiusDp: Float) {
        context.settingsDataStore.edit { it[Keys.ARTWORK_CORNER_RADIUS] = radiusDp.coerceIn(8f, 160f) }
    }

    suspend fun setVinylSpinEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.VINYL_SPIN] = enabled }
    }

    suspend fun setMiniPlayerStyle(style: MiniPlayerStyle) {
        context.settingsDataStore.edit { it[Keys.MINI_PLAYER_STYLE] = style.name }
    }

    suspend fun setNavBarStyle(style: NavBarStyle) {
        context.settingsDataStore.edit { it[Keys.NAV_BAR_STYLE] = style.name }
    }

    suspend fun setCompactDensity(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.COMPACT_DENSITY] = enabled }
    }

    suspend fun setAudioFx(bassBoost: Float, speed: Float, pitch: Float) {
        context.settingsDataStore.edit {
            it[Keys.BASS_BOOST] = bassBoost.coerceIn(0f, 1f)
            it[Keys.PLAYBACK_SPEED] = speed.coerceIn(0.5f, 2.0f)
            it[Keys.PLAYBACK_PITCH] = pitch.coerceIn(0.75f, 1.35f)
        }
    }

    suspend fun setSkipSilence(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.SKIP_SILENCE] = enabled }
    }

    suspend fun setListenBrainzToken(token: String) {
        context.settingsDataStore.edit { it[Keys.LISTENBRAINZ_TOKEN] = token.trim() }
    }

    suspend fun setLastFmSession(username: String, sessionKey: String) {
        context.settingsDataStore.edit {
            it[Keys.LASTFM_USER] = username
            it[Keys.LASTFM_SESSION] = sessionKey
        }
    }

    suspend fun clearLastFmSession() {
        context.settingsDataStore.edit {
            it.remove(Keys.LASTFM_USER)
            it.remove(Keys.LASTFM_SESSION)
        }
    }

    suspend fun setCanvasEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.CANVAS_ENABLED] = enabled }
    }

    suspend fun setHideExplicit(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.HIDE_EXPLICIT] = enabled }
    }
}
