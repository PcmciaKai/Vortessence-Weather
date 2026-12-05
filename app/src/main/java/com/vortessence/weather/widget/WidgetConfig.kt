package com.vortessence.weather.widget

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import com.vortessence.weather.core.model.WeatherCondition

enum class WidgetShapeStyle(val displayName: String) {
    SQUIRCLE("Rounded Square"),
    CIRCLE("Circle"),
    COOKIE_9("Cookie"),
    CLOVER_4("Clover"),
    SOFT_BURST("Soft Burst"),
    PILL("Pill"),
    SOFT_HEX("Soft Gem");

    companion object {
        fun fromName(name: String?): WidgetShapeStyle =
            entries.firstOrNull { it.name == name } ?: COOKIE_9
    }
}

enum class WidgetBackgroundTheme(val displayName: String) {
    DYNAMIC("Material You"),
    WEATHER_TINTED("Weather Sky"),
    LIGHT("Bright"),
    DARK("Dark"),
    TRANSPARENT("Transparent");

    companion object {
        fun fromName(name: String?): WidgetBackgroundTheme =
            entries.firstOrNull { it.name == name } ?: WEATHER_TINTED
    }
}

data class WidgetHourlySlot(
    val timeLabel: String,
    val tempLabel: String,
)

data class WidgetDisplayState(
    val revision: Int = 0,
    val shape: WidgetShapeStyle = WidgetShapeStyle.COOKIE_9,
    val theme: WidgetBackgroundTheme = WidgetBackgroundTheme.WEATHER_TINTED,
    val configuredPlaceId: String = "",
    val placeName: String = "Weather",
    val tempText: String = "--°",
    val feelsText: String = "",
    val hiLoText: String = "",
    val condition: WeatherCondition = WeatherCondition.PARTLY_CLOUDY,
    val conditionLabel: String = "",
    val isDay: Boolean = true,
    val precipText: String = "",
    val hourlySlots: List<WidgetHourlySlot> = emptyList(),
    val updatedText: String = "",
    val hasData: Boolean = false,
)

object WidgetPrefsKeys {
    val REVISION = intPreferencesKey("w_revision")
    val SHAPE = stringPreferencesKey("w_shape")
    val THEME = stringPreferencesKey("w_theme")
    val CONFIGURED_PLACE_ID = stringPreferencesKey("w_place_id")
    val PLACE_NAME = stringPreferencesKey("w_place_name")
    val TEMP_TEXT = stringPreferencesKey("w_temp_text")
    val FEELS_TEXT = stringPreferencesKey("w_feels_text")
    val HILO_TEXT = stringPreferencesKey("w_hilo_text")
    val CONDITION_CODE = stringPreferencesKey("w_condition_code")
    val CONDITION_LABEL = stringPreferencesKey("w_condition_label")
    val IS_DAY = booleanPreferencesKey("w_is_day")
    val PRECIP_TEXT = stringPreferencesKey("w_precip_text")
    val HOURLY_SLOTS = stringPreferencesKey("w_hourly_slots")
    val UPDATED_TEXT = stringPreferencesKey("w_updated_text")
    val HAS_DATA = booleanPreferencesKey("w_has_data")

    fun readState(prefs: Preferences): WidgetDisplayState {
        val condName = prefs[CONDITION_CODE]
        val condition = WeatherCondition.entries.firstOrNull { it.name == condName }
            ?: WeatherCondition.PARTLY_CLOUDY
        return WidgetDisplayState(
            revision = prefs[REVISION] ?: 0,
            shape = WidgetShapeStyle.fromName(prefs[SHAPE]),
            theme = WidgetBackgroundTheme.fromName(prefs[THEME]),
            configuredPlaceId = prefs[CONFIGURED_PLACE_ID].orEmpty(),
            placeName = prefs[PLACE_NAME]?.ifBlank { "Weather" } ?: "Weather",
            tempText = prefs[TEMP_TEXT]?.ifBlank { "--°" } ?: "--°",
            feelsText = prefs[FEELS_TEXT].orEmpty(),
            hiLoText = prefs[HILO_TEXT].orEmpty(),
            condition = condition,
            conditionLabel = prefs[CONDITION_LABEL].orEmpty(),
            isDay = prefs[IS_DAY] ?: true,
            precipText = prefs[PRECIP_TEXT].orEmpty(),
            hourlySlots = decodeHourlySlots(prefs[HOURLY_SLOTS].orEmpty()),
            updatedText = prefs[UPDATED_TEXT].orEmpty(),
            hasData = prefs[HAS_DATA] ?: false,
        )
    }

    fun encodeHourlySlots(slots: List<WidgetHourlySlot>): String =
        slots.take(4).joinToString(";") { slot ->
            val safeTime = slot.timeLabel.replace("|", "").replace(";", "")
            val safeTemp = slot.tempLabel.replace("|", "").replace(";", "")
            "$safeTime|$safeTemp"
        }

    fun decodeHourlySlots(encoded: String): List<WidgetHourlySlot> {
        if (encoded.isBlank()) return emptyList()
        return encoded.split(";").mapNotNull { entry ->
            val parts = entry.split("|")
            if (parts.size >= 2) {
                WidgetHourlySlot(timeLabel = parts[0], tempLabel = parts[1])
            } else {
                null
            }
        }
    }
}
