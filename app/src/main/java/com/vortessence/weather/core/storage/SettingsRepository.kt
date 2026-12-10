package com.vortessence.weather.core.storage

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.vortessence.weather.core.model.ErrorBandMode
import com.vortessence.weather.core.model.LocationMode
import com.vortessence.weather.core.model.PollenSensitivity
import com.vortessence.weather.core.model.PollenType
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.core.model.UserSettings
import com.vortessence.weather.core.model.WarningSourcePreference
import com.vortessence.weather.core.model.WeatherPanelId
import com.vortessence.weather.core.model.WeatherProviderId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.weatherSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "weather_settings",
)

class SettingsRepository(
    context: Context,
    private val json: Json,
) {
    private val dataStore: DataStore<Preferences> = context.applicationContext.weatherSettingsDataStore

    val settings: Flow<UserSettings> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { prefs -> decodeSettings(prefs[KEY_SETTINGS_JSON]) }

    suspend fun getCurrentSettings(): UserSettings = settings.first()

    suspend fun update(transform: (UserSettings) -> UserSettings) {
        dataStore.edit { prefs ->
            val current = decodeSettings(prefs[KEY_SETTINGS_JSON])
            val updated = sanitize(transform(current))
            prefs[KEY_SETTINGS_JSON] = json.encodeToString(updated)
        }
    }

    suspend fun setLocationMode(mode: LocationMode) = update { it.copy(locationMode = mode) }

    suspend fun setFixedPlaceId(placeId: String?) = update { it.copy(fixedPlaceId = placeId) }

    suspend fun setProviderWeights(weights: Map<WeatherProviderId, Double>) = update {
        it.copy(providerWeights = weights)
    }

    suspend fun setErrorBandMode(mode: ErrorBandMode) = update {
        it.copy(errorBandMode = mode)
    }

    suspend fun setLineageBalancing(enabled: Boolean) = update {
        it.copy(lineageBalancing = enabled)
    }

    suspend fun resetProviderDefaults() = update {
        it.copy(
            providerWeights = UserSettings.DEFAULT_PROVIDER_WEIGHTS,
            errorBandMode = ErrorBandMode.MIN_MAX,
            lineageBalancing = true,
        )
    }

    suspend fun setWarningSource(source: WarningSourcePreference) = update {
        it.copy(warningSource = source)
    }

    suspend fun setUnits(units: UnitPreferences) = update { it.copy(units = units) }

    suspend fun updatePollenSensitivities(
        transform: (Map<PollenType, PollenSensitivity>) -> Map<PollenType, PollenSensitivity>,
    ) = update { current ->
        current.copy(pollenSensitivities = transform(current.pollenSensitivities))
    }

    suspend fun setPanelOrder(order: List<WeatherPanelId>) = update {
        it.copy(panelOrder = UserSettings.normalizePanelOrder(order))
    }

    suspend fun movePanel(panel: WeatherPanelId, delta: Int) = update { current ->
        current.copy(
            panelOrder = UserSettings.movePanel(current.normalizedPanelOrder, panel, delta),
        )
    }

    suspend fun setPanelVisible(panel: WeatherPanelId, visible: Boolean) = update { current ->
        val nextHidden = if (visible) current.hiddenPanels - panel else current.hiddenPanels + panel
        current.copy(hiddenPanels = nextHidden)
    }

    suspend fun resetPanelDefaults() = update {
        it.copy(
            panelOrder = UserSettings.DEFAULT_PANEL_ORDER,
            hiddenPanels = emptySet(),
        )
    }

    suspend fun setReducedMotion(enabled: Boolean) = update { it.copy(reducedMotion = enabled) }

    suspend fun setBackgroundRefreshEnabled(enabled: Boolean) = update {
        it.copy(backgroundRefreshEnabled = enabled)
    }

    private fun decodeSettings(raw: String?): UserSettings {
        if (raw.isNullOrBlank()) return UserSettings()
        return runCatching { sanitize(json.decodeFromString<UserSettings>(raw)) }
            .getOrDefault(UserSettings())
    }

    private fun sanitize(settings: UserSettings): UserSettings {
        val validWeights = settings.providerWeights
            .filterValues { it.isFinite() && it > 0.0 }
            .ifEmpty { UserSettings.DEFAULT_PROVIDER_WEIGHTS }
        return settings.copy(
            providerWeights = validWeights,
            panelOrder = UserSettings.normalizePanelOrder(settings.panelOrder),
        )
    }

    companion object {
        private val KEY_SETTINGS_JSON = stringPreferencesKey("user_settings_json")
    }
}
