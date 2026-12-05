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

/**
 * Widget background surface role, aligned with Material You / Calendula (`floret-kit`):
 * - [DYNAMIC] ("Tinted"): `GlanceTheme.colors.secondaryContainer` + `onSecondaryContainer`
 * - [SURFACE] ("Solid"): `GlanceTheme.colors.widgetBackground` + `onSurface` / `onSurfaceVariant`
 * - [ACCENT] ("Accent"): `GlanceTheme.colors.primary` + `onPrimary`
 * - [WEATHER_TINTED] ("Weather Sky"): sky tint derived from current weather condition & day/night
 * - [TRANSPARENT] ("Transparent"): clear backing with `onSurface` / `onSurfaceVariant` text
 */
enum class WidgetBackgroundTheme(val displayName: String) {
    DYNAMIC("Tinted"),
    SURFACE("Solid"),
    ACCENT("Accent"),
    WEATHER_TINTED("Weather Sky"),
    TRANSPARENT("Transparent");

    companion object {
        fun fromName(name: String?): WidgetBackgroundTheme =
            entries.firstOrNull { it.name == name } ?: DYNAMIC
    }
}

/**
 * Per-widget light/dark override, matching Calendula's `WidgetThemeMode`:
 * - [SYSTEM]: follows the device theme live via Glance dynamic color resources
 * - [LIGHT] / [DARK]: pins Glance's dynamic color roles in light or dark mode
 */
enum class WidgetThemeMode(val displayName: String) {
    SYSTEM("Follow system"),
    LIGHT("Light"),
    DARK("Dark");

    companion object {
        fun fromName(name: String?): WidgetThemeMode =
            entries.firstOrNull { it.name == name } ?: SYSTEM
    }
}

data class WidgetHourlySlot(
    val timeLabel: String,
    val tempLabel: String,
)

data class WidgetDisplayState(
    val revision: Int = 0,
    val shape: WidgetShapeStyle = WidgetShapeStyle.COOKIE_9,
    val theme: WidgetBackgroundTheme = WidgetBackgroundTheme.DYNAMIC,
    val themeMode: WidgetThemeMode = WidgetThemeMode.SYSTEM,
    val sizePercent: Int = WidgetPrefsKeys.DEFAULT_SIZE_PERCENT,
    val configuredPlaceId: String = "",
    val placeName: String = "Weather",
    val tempText: String = "--",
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
    const val MIN_SIZE_PERCENT = 75
    const val DEFAULT_SIZE_PERCENT = 100
    const val MAX_SIZE_PERCENT = 115

    val REVISION = intPreferencesKey("w_revision")
    val SHAPE = stringPreferencesKey("w_shape")
    val THEME = stringPreferencesKey("w_theme")
    val THEME_MODE = stringPreferencesKey("w_theme_mode")
    val SIZE_PERCENT = intPreferencesKey("w_size_percent")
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

    fun clampSizePercent(value: Int?): Int =
        (value ?: DEFAULT_SIZE_PERCENT).coerceIn(MIN_SIZE_PERCENT, MAX_SIZE_PERCENT)

    /**
     * Resolves stored theme and theme-mode keys while gracefully migrating legacy `"LIGHT"` / `"DARK"`
     * values from earlier versions to `SURFACE` + pinned `LIGHT` / `DARK`.
     */
    internal fun resolveThemeAndMode(
        rawTheme: String?,
        rawThemeMode: String?,
    ): Pair<WidgetBackgroundTheme, WidgetThemeMode> {
        return when (rawTheme) {
            "LIGHT" -> WidgetBackgroundTheme.SURFACE to
                (rawThemeMode?.let(WidgetThemeMode::fromName) ?: WidgetThemeMode.LIGHT)
            "DARK" -> WidgetBackgroundTheme.SURFACE to
                (rawThemeMode?.let(WidgetThemeMode::fromName) ?: WidgetThemeMode.DARK)
            else -> WidgetBackgroundTheme.fromName(rawTheme) to WidgetThemeMode.fromName(rawThemeMode)
        }
    }

    fun readState(prefs: Preferences): WidgetDisplayState {
        val condName = prefs[CONDITION_CODE]
        val condition = WeatherCondition.entries.firstOrNull { it.name == condName }
            ?: WeatherCondition.PARTLY_CLOUDY
        val resolvedTheme = resolveThemeAndMode(prefs[THEME], prefs[THEME_MODE])
        return WidgetDisplayState(
            revision = prefs[REVISION] ?: 0,
            shape = WidgetShapeStyle.fromName(prefs[SHAPE]),
            theme = resolvedTheme.first,
            themeMode = resolvedTheme.second,
            sizePercent = clampSizePercent(prefs[SIZE_PERCENT]),
            configuredPlaceId = prefs[CONFIGURED_PLACE_ID].orEmpty(),
            placeName = prefs[PLACE_NAME]?.ifBlank { "Weather" } ?: "Weather",
            tempText = prefs[TEMP_TEXT]?.ifBlank { "--" } ?: "--",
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
