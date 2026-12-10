package com.vortessence.weather.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class TemperatureUnit(val symbol: String) {
    CELSIUS("°C"),
    FAHRENHEIT("°F"),
    KELVIN("K"),
}

@Serializable
enum class WindSpeedUnit(val symbol: String) {
    KMH("km/h"),
    MS("m/s"),
    MPH("mph"),
    KNOTS("kn"),
}

@Serializable
enum class PrecipitationUnit(val symbol: String) {
    MM("mm"),
    INCHES("in"),
}

@Serializable
enum class PressureUnit(val symbol: String) {
    HPA("hPa"),
    MBAR("mbar"),
    INHG("inHg"),
    MMHG("mmHg"),
}

@Serializable
enum class VisibilityUnit(val symbol: String) {
    KM("km"),
    MILES("mi"),
}

@Serializable
enum class AqiScale(val displayName: String) {
    EUROPEAN("European AQI"),
    US("US AQI"),
}

@Serializable
enum class TimeFormatPreference(val displayName: String) {
    SYSTEM("System default"),
    HOUR_24("24-hour"),
    HOUR_12("12-hour"),
}

@Serializable
data class UnitPreferences(
    val temperature: TemperatureUnit = TemperatureUnit.CELSIUS,
    val windSpeed: WindSpeedUnit = WindSpeedUnit.KMH,
    val precipitation: PrecipitationUnit = PrecipitationUnit.MM,
    val pressure: PressureUnit = PressureUnit.HPA,
    val visibility: VisibilityUnit = VisibilityUnit.KM,
    val aqiScale: AqiScale = AqiScale.EUROPEAN,
    val timeFormat: TimeFormatPreference = TimeFormatPreference.SYSTEM,
)

@Serializable
enum class ErrorBandMode(val displayName: String) {
    MIN_MAX("Min–max range"),
    STANDARD_DEVIATION("Std. deviation (±1σ)"),
}

@Serializable
enum class PollenGroup(val displayName: String) {
    TREES("Trees"),
    GRASS("Grass"),
    WEEDS("Weeds"),
}

/**
 * European CAMS pollen species supported by the Open-Meteo Air Quality API, along with
 * species-specific concentration thresholds (grains/m³) aligned to European allergology
 * guidance (EAACI / DWD) for normalized 0–100 sub-index scoring.
 */
@Serializable
enum class PollenType(
    val displayName: String,
    val group: PollenGroup,
    val seasonHint: String,
    val lowMax: Double,
    val moderateMax: Double,
    val highMax: Double,
    val veryHighRef: Double,
) {
    ALDER("Alder", PollenGroup.TREES, "Feb–Apr", lowMax = 15.0, moderateMax = 60.0, highMax = 200.0, veryHighRef = 400.0),
    BIRCH("Birch", PollenGroup.TREES, "Mar–May", lowMax = 15.0, moderateMax = 60.0, highMax = 200.0, veryHighRef = 400.0),
    OLIVE("Olive", PollenGroup.TREES, "Apr–Jun", lowMax = 15.0, moderateMax = 60.0, highMax = 200.0, veryHighRef = 400.0),
    GRASS("Grass", PollenGroup.GRASS, "May–Aug", lowMax = 10.0, moderateMax = 30.0, highMax = 100.0, veryHighRef = 200.0),
    MUGWORT("Mugwort", PollenGroup.WEEDS, "Jul–Sep", lowMax = 5.0, moderateMax = 20.0, highMax = 50.0, veryHighRef = 100.0),
    RAGWEED("Ragweed", PollenGroup.WEEDS, "Aug–Oct", lowMax = 5.0, moderateMax = 20.0, highMax = 50.0, veryHighRef = 100.0),
}

/**
 * Optional personal allergy sensitivity scaling applied to a tracked species' sub-index.
 * [MODERATE] (1.0×) is the default when toggling a species on so users who do not know
 * their exact reactivity level still get accurate standard scaling immediately.
 */
@Serializable
enum class PollenSensitivity(
    val displayName: String,
    val multiplier: Double,
) {
    MILD("Mild", 0.7),
    MODERATE("Moderate", 1.0),
    SEVERE("Severe", 1.35),
}

/**
 * Ordered, toggleable forecast panels rendered on the main weather screen beneath the hero header.
 */
@Serializable
enum class WeatherPanelId(
    val displayName: String,
    val description: String,
) {
    WARNINGS(
        displayName = "Weather Warnings",
        description = "Official severe weather alerts when active",
    ),
    CORE_METRICS(
        displayName = "Current Conditions",
        description = "Humidity, UV index, wind, pressure & details",
    ),
    HOURLY(
        displayName = "Hourly Forecast",
        description = "24h and 48h ensemble forecast graph",
    ),
    DAILY(
        displayName = "7-Day Forecast",
        description = "Daily temperature, rain & wind ranges",
    ),
    RADAR(
        displayName = "Rain Radar",
        description = "Map preview opening the animated radar",
    ),
    AIR_QUALITY(
        displayName = "Air Quality",
        description = "AQI rating and 24-hour trend",
    ),
    POLLEN(
        displayName = "Pollen & Allergies",
        description = "Personal allergy index and pollen forecast",
    ),
    SUN_MOON(
        displayName = "Sun & Moon",
        description = "Daylight arc, twilight phases & moon",
    ),
}

@Serializable
data class UserSettings(
    val locationMode: LocationMode = LocationMode.FIXED_PLACE,
    val fixedPlaceId: String? = null,
    val providerWeights: Map<WeatherProviderId, Double> = DEFAULT_PROVIDER_WEIGHTS,
    val errorBandMode: ErrorBandMode = ErrorBandMode.MIN_MAX,
    val lineageBalancing: Boolean = true,
    val warningSource: WarningSourcePreference = WarningSourcePreference.AUTO,
    val units: UnitPreferences = UnitPreferences(),
    val pollenSensitivities: Map<PollenType, PollenSensitivity> = emptyMap(),
    val panelOrder: List<WeatherPanelId> = DEFAULT_PANEL_ORDER,
    val hiddenPanels: Set<WeatherPanelId> = emptySet(),
    val reducedMotion: Boolean = false,
    val backgroundRefreshEnabled: Boolean = true,
) {
    @kotlinx.serialization.Transient
    val activeProviderWeights: Map<WeatherProviderId, Double> =
        providerWeights.filterValues { it.isFinite() && it > 0.0 }.ifEmpty { DEFAULT_PROVIDER_WEIGHTS }

    @kotlinx.serialization.Transient
    val normalizedPanelOrder: List<WeatherPanelId> = normalizePanelOrder(panelOrder)

    @kotlinx.serialization.Transient
    val visiblePanels: List<WeatherPanelId> = normalizedPanelOrder.filterNot { it in hiddenPanels }

    @kotlinx.serialization.Transient
    val isDefaultPanelLayout: Boolean =
        (normalizedPanelOrder == DEFAULT_PANEL_ORDER) && hiddenPanels.isEmpty()

    @kotlinx.serialization.Transient
    val shouldFetchAirQualityData: Boolean =
        (WeatherPanelId.AIR_QUALITY !in hiddenPanels) || (WeatherPanelId.POLLEN !in hiddenPanels)

    @kotlinx.serialization.Transient
    val shouldFetchWarnings: Boolean = WeatherPanelId.WARNINGS !in hiddenPanels

    companion object {
        val DEFAULT_PANEL_ORDER: List<WeatherPanelId> = WeatherPanelId.entries

        /**
         * Preserves the caller's ordering without duplicates and appends any newly introduced or
         * missing [WeatherPanelId] entries in their canonical default order.
         */
        fun normalizePanelOrder(order: List<WeatherPanelId>): List<WeatherPanelId> {
            val result = LinkedHashSet<WeatherPanelId>(WeatherPanelId.entries.size)
            for (panel in order) {
                result.add(panel)
            }
            for (panel in WeatherPanelId.entries) {
                result.add(panel)
            }
            return result.toList()
        }

        /**
         * Returns a normalized panel order with the entry at [fromIndex] moved to [toIndex],
         * or the normalized input unchanged when indices are equal or out of bounds.
         */
        fun movePanel(
            order: List<WeatherPanelId>,
            fromIndex: Int,
            toIndex: Int,
        ): List<WeatherPanelId> {
            val normalized = normalizePanelOrder(order)
            if ((fromIndex == toIndex) ||
                (fromIndex !in normalized.indices) ||
                (toIndex !in normalized.indices)
            ) {
                return normalized
            }
            val mutable = normalized.toMutableList()
            val moved = mutable.removeAt(fromIndex)
            mutable.add(toIndex, moved)
            return mutable
        }

        /**
         * Returns a normalized panel order with [panel] shifted by [delta] slots relative to its
         * current index, avoiding stale-index swaps across rapid consecutive moves.
         */
        fun movePanel(
            order: List<WeatherPanelId>,
            panel: WeatherPanelId,
            delta: Int,
        ): List<WeatherPanelId> {
            val normalized = normalizePanelOrder(order)
            val fromIndex = normalized.indexOf(panel)
            if (fromIndex < 0) return normalized
            return movePanel(normalized, fromIndex, fromIndex + delta)
        }
        /**
         * Recommended multi-lineage ensemble enabled by default.
         * - Core global backbone: ECMWF IFS HRES (9 km), UKMO, DWD ICON, NOAA GFS, Canada GEM,
         *   and Météo-France (4 d) plus ECMWF AIFS (AI, shares ECMWF lineage when balanced).
         * - Regional / national sources (Bright Sky DWD with live SYNOP obs, MeteoSwiss ICON-CH,
         *   KNMI HARMONIE, MET Norway MEPS, SMHI SNOW1g, NOAA/NWS, JMA MSM) auto-filter by
         *   geographic coverage in [com.vortessence.weather.data.WeatherRepository].
         * - [WeatherProviderId.OPEN_METEO_AUTO] is left off by default so it does not
         *   double-count the explicit models above.
         */
        val DEFAULT_PROVIDER_WEIGHTS: Map<WeatherProviderId, Double> = linkedMapOf(
            WeatherProviderId.OPEN_METEO_ECMWF to 1.0,
            WeatherProviderId.OPEN_METEO_UKMO to 1.0,
            WeatherProviderId.OPEN_METEO_DWD_ICON to 1.0,
            WeatherProviderId.OPEN_METEO_GFS to 1.0,
            WeatherProviderId.OPEN_METEO_GEM to 1.0,
            WeatherProviderId.OPEN_METEO_METEOFRANCE to 1.0,
            WeatherProviderId.OPEN_METEO_ECMWF_AIFS to 1.0,
            WeatherProviderId.BRIGHT_SKY_DWD to 1.0,
            WeatherProviderId.OPEN_METEO_METEOSWISS to 1.0,
            WeatherProviderId.OPEN_METEO_KNMI_HARMONIE to 1.0,
            WeatherProviderId.MET_NORWAY to 1.0,
            WeatherProviderId.SMHI to 1.0,
            WeatherProviderId.NOAA_NWS to 1.0,
            WeatherProviderId.OPEN_METEO_JMA to 1.0,
        )
    }
}
