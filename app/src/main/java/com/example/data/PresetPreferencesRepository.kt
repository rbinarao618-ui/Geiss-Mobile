package com.example.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.geiss.engine.MilkPreset
import com.example.geiss.engine.MilkPresetParser
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.geissDataStore by preferencesDataStore(name = "geiss_drop_prefs")

data class UserPreferencesSnapshot(
    val favoritePresetIds: Set<String> = setOf("builtin_geiss_tunnel", "builtin_kaleido_mandala"),
    val autoCyclePresets: Boolean = true,
    val cycleIntervalSeconds: Int = 18,
    val customPresets: List<MilkPreset> = emptyList()
)

class PresetPreferencesRepository(private val context: Context) {

    private object Keys {
        val FAVORITES = stringSetPreferencesKey("favorite_presets")
        val AUTO_CYCLE = booleanPreferencesKey("auto_cycle_presets")
        val CYCLE_SECONDS = intPreferencesKey("cycle_interval_seconds")
        val CUSTOM_PRESETS = stringSetPreferencesKey("custom_milk_presets")
    }

    val preferences: Flow<UserPreferencesSnapshot> = context.geissDataStore.data.map { prefs ->
        val favs = prefs[Keys.FAVORITES] ?: setOf("builtin_geiss_tunnel", "builtin_kaleido_mandala")
        val autoCycle = prefs[Keys.AUTO_CYCLE] ?: true
        val cycleSec = prefs[Keys.CYCLE_SECONDS] ?: 18
        val rawCustom = prefs[Keys.CUSTOM_PRESETS] ?: emptySet()
        val parsedCustom = rawCustom.mapNotNull { encoded ->
            runCatching {
                val sep = encoded.indexOf('\u001E')
                if (sep <= 0) return@mapNotNull null
                val id = encoded.substring(0, sep)
                val body = encoded.substring(sep + 1)
                MilkPresetParser.parse(body, id = id, isUserImported = true)
            }.getOrNull()
        }
        UserPreferencesSnapshot(
            favoritePresetIds = favs,
            autoCyclePresets = autoCycle,
            cycleIntervalSeconds = cycleSec.coerceIn(5, 120),
            customPresets = parsedCustom
        )
    }

    suspend fun toggleFavorite(presetId: String) {
        context.geissDataStore.edit { prefs ->
            val current = prefs[Keys.FAVORITES] ?: setOf("builtin_geiss_tunnel", "builtin_kaleido_mandala")
            prefs[Keys.FAVORITES] = if (presetId in current) current - presetId else current + presetId
        }
    }

    suspend fun setAutoCycle(enabled: Boolean) {
        context.geissDataStore.edit { prefs ->
            prefs[Keys.AUTO_CYCLE] = enabled
        }
    }

    suspend fun setCycleInterval(seconds: Int) {
        context.geissDataStore.edit { prefs ->
            prefs[Keys.CYCLE_SECONDS] = seconds.coerceIn(5, 120)
        }
    }

    suspend fun saveCustomPreset(preset: MilkPreset) {
        val raw = MilkPresetParser.toMilkText(preset)
        val entry = "${preset.id}\u001E$raw"
        context.geissDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_PRESETS] ?: emptySet()
            val filtered = current.filterNot { it.startsWith("${preset.id}\u001E") }.toSet()
            prefs[Keys.CUSTOM_PRESETS] = filtered + entry
        }
    }

    suspend fun deleteCustomPreset(presetId: String) {
        context.geissDataStore.edit { prefs ->
            val current = prefs[Keys.CUSTOM_PRESETS] ?: emptySet()
            prefs[Keys.CUSTOM_PRESETS] = current.filterNot { it.startsWith("$presetId\u001E") }.toSet()
        }
    }
}
