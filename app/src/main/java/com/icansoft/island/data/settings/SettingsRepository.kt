package com.icansoft.island.data.settings

import android.content.Context
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.icansoft.island.core.model.AppSettings
import com.icansoft.island.core.model.GameMode
import com.icansoft.island.core.model.IslandAlignment
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore by preferencesDataStore(name = "island_settings")

/**
 * Setting aplikasi di DataStore Preferences. Tidak ada isi notifikasi / pesan
 * yang disimpan di sini — hanya preferensi non-sensitif.
 */
class SettingsRepository(private val context: Context) {

    private object Keys {
        val ISLAND_ENABLED = booleanPreferencesKey("island_enabled")
        val GAME_MODE = stringPreferencesKey("game_mode")
        val GAME_PACKAGES = stringSetPreferencesKey("game_packages")
        val MONITORED_PACKAGES = stringSetPreferencesKey("monitored_packages")
        val HIDE_PREVIEW = booleanPreferencesKey("hide_preview")
        val HIDE_SENSITIVE = booleanPreferencesKey("hide_sensitive")
        val ALIGNMENT = stringPreferencesKey("alignment")
        val COMPACT_ICON_ONLY = booleanPreferencesKey("compact_icon_only")
        val LIME_OUTLINE = booleanPreferencesKey("lime_outline")
        val FULL_WIDTH_EXPANDED = booleanPreferencesKey("full_width_expanded")
        val ANIMATIONS_ENABLED = booleanPreferencesKey("animations_enabled")
        val REDUCE_MOTION = booleanPreferencesKey("reduce_motion")
        val ANIMATION_SPEED = floatPreferencesKey("animation_speed")
        val MANUAL_VISIBLE = booleanPreferencesKey("manual_visible")
        val OFFSET_X_DP = intPreferencesKey("offset_x_dp")
        val OFFSET_Y_DP = intPreferencesKey("offset_y_dp")
    }

    val settings: Flow<AppSettings> = context.settingsDataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs -> read(prefs) }

    suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsDataStore.edit { prefs ->
            val current = read(prefs)
            val next = transform(current)
            write(prefs, next)
        }
    }

    private fun read(prefs: Preferences): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            islandEnabled = prefs[Keys.ISLAND_ENABLED] ?: defaults.islandEnabled,
            gameMode = prefs[Keys.GAME_MODE]?.let { name ->
                runCatching { GameMode.valueOf(name) }.getOrNull()
            } ?: defaults.gameMode,
            gamePackages = prefs[Keys.GAME_PACKAGES] ?: defaults.gamePackages,
            monitoredPackages = prefs[Keys.MONITORED_PACKAGES] ?: defaults.monitoredPackages,
            hidePreview = prefs[Keys.HIDE_PREVIEW] ?: defaults.hidePreview,
            hideSensitive = prefs[Keys.HIDE_SENSITIVE] ?: defaults.hideSensitive,
            alignment = prefs[Keys.ALIGNMENT]?.let { name ->
                runCatching { IslandAlignment.valueOf(name) }.getOrNull()
            } ?: defaults.alignment,
            compactIconOnly = prefs[Keys.COMPACT_ICON_ONLY] ?: defaults.compactIconOnly,
            limeOutline = prefs[Keys.LIME_OUTLINE] ?: defaults.limeOutline,
            fullWidthExpanded = prefs[Keys.FULL_WIDTH_EXPANDED] ?: defaults.fullWidthExpanded,
            animationsEnabled = prefs[Keys.ANIMATIONS_ENABLED] ?: defaults.animationsEnabled,
            reduceMotion = prefs[Keys.REDUCE_MOTION] ?: defaults.reduceMotion,
            animationSpeed = prefs[Keys.ANIMATION_SPEED] ?: defaults.animationSpeed,
            manualVisible = prefs[Keys.MANUAL_VISIBLE] ?: defaults.manualVisible,
            offsetXDp = prefs[Keys.OFFSET_X_DP],
            offsetYDp = prefs[Keys.OFFSET_Y_DP]
        )
    }

    private fun write(prefs: MutablePreferences, settings: AppSettings) {
        prefs[Keys.ISLAND_ENABLED] = settings.islandEnabled
        prefs[Keys.GAME_MODE] = settings.gameMode.name
        prefs[Keys.GAME_PACKAGES] = settings.gamePackages
        prefs[Keys.MONITORED_PACKAGES] = settings.monitoredPackages
        prefs[Keys.HIDE_PREVIEW] = settings.hidePreview
        prefs[Keys.HIDE_SENSITIVE] = settings.hideSensitive
        prefs[Keys.ALIGNMENT] = settings.alignment.name
        prefs[Keys.COMPACT_ICON_ONLY] = settings.compactIconOnly
        prefs[Keys.LIME_OUTLINE] = settings.limeOutline
        prefs[Keys.FULL_WIDTH_EXPANDED] = settings.fullWidthExpanded
        prefs[Keys.ANIMATIONS_ENABLED] = settings.animationsEnabled
        prefs[Keys.REDUCE_MOTION] = settings.reduceMotion
        prefs[Keys.ANIMATION_SPEED] = settings.animationSpeed
        prefs[Keys.MANUAL_VISIBLE] = settings.manualVisible
        if (settings.offsetXDp != null && settings.offsetYDp != null) {
            prefs[Keys.OFFSET_X_DP] = settings.offsetXDp
            prefs[Keys.OFFSET_Y_DP] = settings.offsetYDp
        } else {
            prefs.remove(Keys.OFFSET_X_DP)
            prefs.remove(Keys.OFFSET_Y_DP)
        }
    }
}
