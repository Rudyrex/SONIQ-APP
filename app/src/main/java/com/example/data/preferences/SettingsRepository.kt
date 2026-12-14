package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.AccentPalette
import com.example.model.EqualizerMode
import com.example.model.EqualizerPreset
import com.example.model.SortDirection
import com.example.model.TrackSortField
import com.example.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "sona_settings"
)

class SettingsRepository(private val context: Context) {

    private object Keys {
        val IS_DARK_THEME = booleanPreferencesKey("is_dark_theme")
        val ACCENT_PALETTE = stringPreferencesKey("accent_palette")
        val EQUALIZER_MODE = stringPreferencesKey("equalizer_mode")
        val EQUALIZER_PRESET = stringPreferencesKey("equalizer_preset")
        val CUSTOM_BAND_LEVELS = stringPreferencesKey("custom_band_levels")
        val CROSSFADE_ENABLED = booleanPreferencesKey("crossfade_enabled")
        val CROSSFADE_DURATION_SEC = intPreferencesKey("crossfade_duration_sec")
        val MIN_DURATION_SEC = intPreferencesKey("min_duration_sec")
        val SORT_FIELD = stringPreferencesKey("sort_field")
        val SORT_DIRECTION = stringPreferencesKey("sort_direction")
    }

    val settingsFlow: Flow<UserSettings> = context.settingsDataStore.data.map { prefs ->
        val isDarkTheme = prefs[Keys.IS_DARK_THEME] ?: false
        val accentPalette = prefs[Keys.ACCENT_PALETTE]?.let {
            runCatching { AccentPalette.valueOf(it) }.getOrNull()
        } ?: AccentPalette.CORAL
        val eqMode = prefs[Keys.EQUALIZER_MODE]?.let {
            runCatching { EqualizerMode.valueOf(it) }.getOrNull()
        } ?: EqualizerMode.APP
        val eqPreset = prefs[Keys.EQUALIZER_PRESET]?.let {
            runCatching { EqualizerPreset.valueOf(it) }.getOrNull()
        } ?: EqualizerPreset.FLAT
        val customBands = prefs[Keys.CUSTOM_BAND_LEVELS]
            ?.split(",")
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: listOf(0, 0, 0, 0, 0)
        val crossfadeEnabled = prefs[Keys.CROSSFADE_ENABLED] ?: false
        val crossfadeDurationSec = (prefs[Keys.CROSSFADE_DURATION_SEC] ?: 4).coerceIn(2, 10)
        val minDurationSec = (prefs[Keys.MIN_DURATION_SEC] ?: 90).coerceIn(0, 300)
        val sortField = prefs[Keys.SORT_FIELD]?.let {
            runCatching { TrackSortField.valueOf(it) }.getOrNull()
        } ?: TrackSortField.TITLE
        val sortDirection = prefs[Keys.SORT_DIRECTION]?.let {
            runCatching { SortDirection.valueOf(it) }.getOrNull()
        } ?: SortDirection.ASCENDING

        UserSettings(
            isDarkTheme = isDarkTheme,
            accentPalette = accentPalette,
            equalizerMode = eqMode,
            selectedPreset = eqPreset,
            customBandLevelsMb = customBands,
            crossfadeEnabled = crossfadeEnabled,
            crossfadeDurationSec = crossfadeDurationSec,
            minDurationSec = minDurationSec,
            sortField = sortField,
            sortDirection = sortDirection
        )
    }

    suspend fun setDarkTheme(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.IS_DARK_THEME] = enabled }
    }

    suspend fun setAccentPalette(palette: AccentPalette) {
        context.settingsDataStore.edit { it[Keys.ACCENT_PALETTE] = palette.name }
    }

    suspend fun setEqualizerMode(mode: EqualizerMode) {
        context.settingsDataStore.edit { it[Keys.EQUALIZER_MODE] = mode.name }
    }

    suspend fun setEqualizerPreset(preset: EqualizerPreset) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.EQUALIZER_PRESET] = preset.name
            if (preset != EqualizerPreset.CUSTOM) {
                prefs[Keys.CUSTOM_BAND_LEVELS] = preset.bandOffsetsMb.joinToString(",")
            }
        }
    }

    suspend fun setCustomBandLevels(levelsMb: List<Int>) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.EQUALIZER_PRESET] = EqualizerPreset.CUSTOM.name
            prefs[Keys.CUSTOM_BAND_LEVELS] = levelsMb.joinToString(",")
        }
    }

    suspend fun setCrossfadeEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { it[Keys.CROSSFADE_ENABLED] = enabled }
    }

    suspend fun setCrossfadeDurationSec(seconds: Int) {
        context.settingsDataStore.edit { it[Keys.CROSSFADE_DURATION_SEC] = seconds.coerceIn(2, 10) }
    }

    suspend fun setMinDurationSec(seconds: Int) {
        context.settingsDataStore.edit { it[Keys.MIN_DURATION_SEC] = seconds.coerceIn(0, 300) }
    }

    suspend fun setSortOption(field: TrackSortField, direction: SortDirection) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.SORT_FIELD] = field.name
            prefs[Keys.SORT_DIRECTION] = direction.name
        }
    }
}
