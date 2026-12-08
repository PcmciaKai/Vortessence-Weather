package com.vortessence.weather.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Underlying numerical or post-processed model lineage used by the ensemble combiner
 * to avoid double-counting variants derived from the same dynamical core / analysis.
 */
@Serializable
enum class ModelLineage {
    AUTO_MIX,
    ECMWF,
    UKMO,
    ICON,
    GFS,
    GEM,
    METEOFRANCE,
    HARMONIE,
    JMA,
    DWD_MOSMIX,
    SMHI_BLEND,
    NOAA_NDFD,
}

@Serializable
enum class ProviderCategory(val title: String) {
    GLOBAL("Global Physics Models"),
    AI_ML("AI / ML Global Models"),
    REGIONAL("Regional & National Sources"),
    FALLBACK("Single-Model Fallback"),
}

@Serializable
enum class WeatherProviderId(
    val id: String,
    val displayName: String,
    val shortName: String,
    val regionHint: String,
    val lineage: ModelLineage,
    val category: ProviderCategory,
    val supportsForecast: Boolean = true,
    val supportsWarnings: Boolean = false,
) {
    OPEN_METEO_ECMWF(
        id = "open_meteo_ecmwf",
        displayName = "ECMWF IFS HRES (9 km)",
        shortName = "ECMWF",
        regionHint = "Global • 10d • Open-Meteo",
        lineage = ModelLineage.ECMWF,
        category = ProviderCategory.GLOBAL,
    ),
    OPEN_METEO_UKMO(
        id = "open_meteo_ukmo",
        displayName = "UK Met Office",
        shortName = "UKMO",
        regionHint = "Global 10 km / UK 2 km • 7d • Open-Meteo",
        lineage = ModelLineage.UKMO,
        category = ProviderCategory.GLOBAL,
    ),
    OPEN_METEO_DWD_ICON(
        id = "open_meteo_dwd_icon",
        displayName = "DWD ICON",
        shortName = "ICON",
        regionHint = "Global 13 km / EU 2–6 km • 7.5d • Open-Meteo",
        lineage = ModelLineage.ICON,
        category = ProviderCategory.GLOBAL,
    ),
    OPEN_METEO_GFS(
        id = "open_meteo_gfs",
        displayName = "NOAA GFS",
        shortName = "GFS",
        regionHint = "Global 13 km / US 3 km • 10d • Open-Meteo",
        lineage = ModelLineage.GFS,
        category = ProviderCategory.GLOBAL,
    ),
    OPEN_METEO_GEM(
        id = "open_meteo_gem",
        displayName = "Canada GEM (ECCC)",
        shortName = "GEM",
        regionHint = "Global 15 km / CA 2.5 km • 10d • Open-Meteo",
        lineage = ModelLineage.GEM,
        category = ProviderCategory.GLOBAL,
    ),
    OPEN_METEO_METEOFRANCE(
        id = "open_meteo_meteofrance",
        displayName = "Météo-France (AROME / ARPEGE)",
        shortName = "ARPEGE",
        regionHint = "Global 25 km / FR 1.5 km • 4d • Open-Meteo",
        lineage = ModelLineage.METEOFRANCE,
        category = ProviderCategory.GLOBAL,
    ),
    OPEN_METEO_ECMWF_AIFS(
        id = "open_meteo_ecmwf_aifs",
        displayName = "ECMWF AIFS (AI)",
        shortName = "AIFS",
        regionHint = "Global 25 km • Shares ECMWF lineage",
        lineage = ModelLineage.ECMWF,
        category = ProviderCategory.AI_ML,
    ),
    OPEN_METEO_NOAA_AIGFS(
        id = "open_meteo_noaa_aigfs",
        displayName = "NOAA AIGFS (AI)",
        shortName = "AIGFS",
        regionHint = "Global 25 km • Shares GFS lineage",
        lineage = ModelLineage.GFS,
        category = ProviderCategory.AI_ML,
    ),
    BRIGHT_SKY_DWD(
        id = "bright_sky_dwd",
        displayName = "DWD MOSMIX (Bright Sky)",
        shortName = "DWD",
        regionHint = "Germany & Central EU • Live station obs",
        lineage = ModelLineage.DWD_MOSMIX,
        category = ProviderCategory.REGIONAL,
        supportsWarnings = true,
    ),
    OPEN_METEO_METEOSWISS(
        id = "open_meteo_meteoswiss",
        displayName = "MeteoSwiss ICON-CH",
        shortName = "ICON-CH",
        regionHint = "Alps 1–2 km • 5d • Shares ICON lineage",
        lineage = ModelLineage.ICON,
        category = ProviderCategory.REGIONAL,
    ),
    OPEN_METEO_KNMI_HARMONIE(
        id = "open_meteo_knmi_harmonie",
        displayName = "KNMI HARMONIE-AROME",
        shortName = "KNMI",
        regionHint = "W/N Europe 5.5 km • 60h • Open-Meteo",
        lineage = ModelLineage.HARMONIE,
        category = ProviderCategory.REGIONAL,
    ),
    MET_NORWAY(
        id = "met_norway",
        displayName = "MET Norway (MEPS)",
        shortName = "MET.no",
        regionHint = "Nordics & Arctic 1–2.5 km • Direct API",
        lineage = ModelLineage.HARMONIE,
        category = ProviderCategory.REGIONAL,
    ),
    SMHI(
        id = "smhi",
        displayName = "SMHI (SNOW1g)",
        shortName = "SMHI",
        regionHint = "Nordics & Baltics • 10d • Direct API",
        lineage = ModelLineage.SMHI_BLEND,
        category = ProviderCategory.REGIONAL,
    ),
    NOAA_NWS(
        id = "noaa_nws",
        displayName = "NOAA / NWS (NDFD)",
        shortName = "NWS",
        regionHint = "United States 2.5 km • Calibrated blend",
        lineage = ModelLineage.NOAA_NDFD,
        category = ProviderCategory.REGIONAL,
        supportsWarnings = true,
    ),
    OPEN_METEO_JMA(
        id = "open_meteo_jma",
        displayName = "JMA MSM",
        shortName = "JMA",
        regionHint = "Japan & Korea 5 km • 4d • Open-Meteo",
        lineage = ModelLineage.JMA,
        category = ProviderCategory.REGIONAL,
    ),
    OPEN_METEO_AUTO(
        id = "open_meteo_auto",
        displayName = "Open-Meteo (Best Match)",
        shortName = "OM Auto",
        regionHint = "Global cascade • Turn off when blending models",
        lineage = ModelLineage.AUTO_MIX,
        category = ProviderCategory.FALLBACK,
    );

    companion object {
        fun fromId(id: String): WeatherProviderId? = entries.firstOrNull { it.id == id }
    }
}

@Serializable
enum class WarningSourcePreference(val displayName: String) {
    AUTO("Automatic (by location)"),
    DWD("DWD (Bright Sky)"),
    METEO_ALARM("MeteoAlarm (Europe)"),
    NOAA_NWS("NOAA / NWS (US)"),
    OFF("Disabled"),
}

@Serializable
enum class WeatherCondition(
    val label: String,
    val isPrecipitation: Boolean = false,
    val isSevere: Boolean = false,
) {
    CLEAR("Clear"),
    MAINLY_CLEAR("Mainly clear"),
    PARTLY_CLOUDY("Partly cloudy"),
    OVERCAST("Overcast"),
    FOG("Fog"),
    DEPOSITING_RIME_FOG("Rime fog"),
    LIGHT_DRIZZLE("Light drizzle", isPrecipitation = true),
    MODERATE_DRIZZLE("Drizzle", isPrecipitation = true),
    DENSE_DRIZZLE("Dense drizzle", isPrecipitation = true),
    FREEZING_DRIZZLE("Freezing drizzle", isPrecipitation = true, isSevere = true),
    SLIGHT_RAIN("Light rain", isPrecipitation = true),
    MODERATE_RAIN("Rain", isPrecipitation = true),
    HEAVY_RAIN("Heavy rain", isPrecipitation = true, isSevere = true),
    FREEZING_RAIN("Freezing rain", isPrecipitation = true, isSevere = true),
    SLIGHT_SNOW("Light snow", isPrecipitation = true),
    MODERATE_SNOW("Snow", isPrecipitation = true),
    HEAVY_SNOW("Heavy snow", isPrecipitation = true, isSevere = true),
    SNOW_GRAINS("Snow grains", isPrecipitation = true),
    RAIN_SHOWERS("Rain showers", isPrecipitation = true),
    HEAVY_RAIN_SHOWERS("Heavy showers", isPrecipitation = true, isSevere = true),
    SNOW_SHOWERS("Snow showers", isPrecipitation = true),
    THUNDERSTORM("Thunderstorm", isPrecipitation = true, isSevere = true),
    THUNDERSTORM_WITH_HAIL("Thunderstorm & hail", isPrecipitation = true, isSevere = true),
    UNKNOWN("Unknown");

    companion object {
        fun fromWmoCode(code: Int?): WeatherCondition = when (code) {
            0 -> CLEAR
            1 -> MAINLY_CLEAR
            2 -> PARTLY_CLOUDY
            3 -> OVERCAST
            45 -> FOG
            48 -> DEPOSITING_RIME_FOG
            51 -> LIGHT_DRIZZLE
            53 -> MODERATE_DRIZZLE
            55 -> DENSE_DRIZZLE
            56, 57 -> FREEZING_DRIZZLE
            61 -> SLIGHT_RAIN
            63 -> MODERATE_RAIN
            65 -> HEAVY_RAIN
            66, 67 -> FREEZING_RAIN
            71 -> SLIGHT_SNOW
            73 -> MODERATE_SNOW
            75 -> HEAVY_SNOW
            77 -> SNOW_GRAINS
            80, 81 -> RAIN_SHOWERS
            82 -> HEAVY_RAIN_SHOWERS
            85, 86 -> SNOW_SHOWERS
            95 -> THUNDERSTORM
            96, 99 -> THUNDERSTORM_WITH_HAIL
            else -> UNKNOWN
        }
    }
}

@Serializable
enum class PressureTrend {
    RISING,
    STEADY,
    FALLING,
    UNKNOWN,
}

@Serializable
enum class WarningSeverity(val rank: Int) {
    UNKNOWN(0),
    MINOR(1),
    MODERATE(2),
    SEVERE(3),
    EXTREME(4),
}

/**
 * Represents a scalar meteorological value combined across one or more providers.
 * [weightedMean] holds the primary plotted/displayed central consensus value (weighted median
 * across contributing providers); kept under this name for cache JSON compatibility.
 * [min] and [max] form the raw min–max envelope, and [stdDev] holds the lineage-balanced weighted
 * standard deviation across contributing providers (`null` only in legacy cached snapshots, where
 * [resolvedStdDev] falls back to the unweighted standard deviation of [byProvider]).
 */
@Serializable
data class EnsembleValue(
    val weightedMean: Double,
    val min: Double,
    val max: Double,
    val byProvider: Map<WeatherProviderId, Double> = emptyMap(),
    val stdDev: Double? = null,
) {
    val hasSpread: Boolean
        get() = byProvider.size > 1 && min.isFinite() && max.isFinite() && abs(max - min) > 1e-6

    val resolvedStdDev: Double
        get() {
            val stored = stdDev
            if (stored != null && stored.isFinite() && stored >= 0.0) return stored
            if (byProvider.size <= 1) return 0.0
            var sum = 0.0
            var count = 0
            for (v in byProvider.values) {
                if (v.isFinite()) {
                    sum += v
                    count++
                }
            }
            if (count <= 1) return 0.0
            val mean = sum / count
            var sumSq = 0.0
            for (v in byProvider.values) {
                if (v.isFinite()) {
                    val delta = v - mean
                    sumSq += delta * delta
                }
            }
            return sqrt((sumSq / count).coerceAtLeast(0.0))
        }

    /**
     * Lower bound of the displayed error band for [mode].
     * For [ErrorBandMode.STANDARD_DEVIATION], `center - 1σ` is clamped to `[min, center]`
     * so skewed ensembles never extend below every contributing provider or physical bounds.
     */
    fun bandLower(mode: ErrorBandMode): Double = when (mode) {
        ErrorBandMode.MIN_MAX -> min
        ErrorBandMode.STANDARD_DEVIATION -> {
            if (!weightedMean.isFinite()) {
                min
            } else {
                val lowBound = if (min.isFinite()) minOf(min, weightedMean) else weightedMean
                val sigma = resolvedStdDev.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val raw = weightedMean - sigma
                if (raw.isFinite()) raw.coerceIn(lowBound, weightedMean) else lowBound
            }
        }
    }

    /**
     * Upper bound of the displayed error band for [mode].
     * For [ErrorBandMode.STANDARD_DEVIATION], `center + 1σ` is clamped to `[center, max]`
     * so skewed ensembles never extend above every contributing provider or physical bounds.
     */
    fun bandUpper(mode: ErrorBandMode): Double = when (mode) {
        ErrorBandMode.MIN_MAX -> max
        ErrorBandMode.STANDARD_DEVIATION -> {
            if (!weightedMean.isFinite()) {
                max
            } else {
                val highBound = if (max.isFinite()) maxOf(weightedMean, max) else weightedMean
                val sigma = resolvedStdDev.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
                val raw = weightedMean + sigma
                if (raw.isFinite()) raw.coerceIn(weightedMean, highBound) else highBound
            }
        }
    }

    companion object {
        fun single(provider: WeatherProviderId, value: Double): EnsembleValue = EnsembleValue(
            weightedMean = value,
            min = value,
            max = value,
            byProvider = mapOf(provider to value),
            stdDev = 0.0,
        )

        fun constant(value: Double): EnsembleValue = EnsembleValue(
            weightedMean = value,
            min = value,
            max = value,
            stdDev = 0.0,
        )
    }
}

@Serializable
data class TimestampValue(
    val epochSec: Long,
    val value: Double,
)

@Serializable
data class CurrentWeather(
    val epochSec: Long,
    val condition: WeatherCondition,
    val isDay: Boolean,
    val temperatureC: EnsembleValue,
    val apparentTemperatureC: EnsembleValue,
    val relativeHumidityPercent: EnsembleValue? = null,
    val dewPointC: EnsembleValue? = null,
    val windSpeedKmh: EnsembleValue? = null,
    val windGustKmh: EnsembleValue? = null,
    val windDirectionDeg: Double? = null,
    val surfacePressureHpa: EnsembleValue? = null,
    val pressureTrend: PressureTrend = PressureTrend.UNKNOWN,
    val visibilityMeters: EnsembleValue? = null,
    val uvIndex: EnsembleValue? = null,
    val cloudCoverPercent: EnsembleValue? = null,
    val precipitationMm: EnsembleValue? = null,
)

@Serializable
data class HourlyPoint(
    val epochSec: Long,
    val condition: WeatherCondition,
    val isDay: Boolean,
    val temperatureC: EnsembleValue,
    val apparentTemperatureC: EnsembleValue? = null,
    val precipitationProbabilityPercent: EnsembleValue? = null,
    val precipitationMm: EnsembleValue? = null,
    val rainMm: Double? = null,
    val snowCm: Double? = null,
    val windSpeedKmh: EnsembleValue? = null,
    val windGustKmh: EnsembleValue? = null,
    val windDirectionDeg: Double? = null,
    val surfacePressureHpa: EnsembleValue? = null,
    val relativeHumidityPercent: EnsembleValue? = null,
    val dewPointC: EnsembleValue? = null,
    val uvIndex: EnsembleValue? = null,
    val visibilityMeters: EnsembleValue? = null,
    val cloudCoverPercent: EnsembleValue? = null,
)

@Serializable
data class DailyPoint(
    val localDateIso: String,
    val epochSec: Long,
    val condition: WeatherCondition,
    val temperatureMinC: EnsembleValue,
    val temperatureMaxC: EnsembleValue,
    val apparentTemperatureMinC: EnsembleValue? = null,
    val apparentTemperatureMaxC: EnsembleValue? = null,
    val precipitationProbabilityMaxPercent: EnsembleValue? = null,
    val precipitationSumMm: EnsembleValue? = null,
    val windSpeedMaxKmh: EnsembleValue? = null,
    val windGustMaxKmh: EnsembleValue? = null,
    val windDirectionDominantDeg: Double? = null,
    val uvIndexMax: EnsembleValue? = null,
    val sunriseEpochSec: Long? = null,
    val sunsetEpochSec: Long? = null,
    val daylightDurationSec: Long? = null,
    val moonPhaseFraction: Double? = null,
)

@Serializable
data class HourlyPollutantPoint(
    val epochSec: Long,
    val pm25: Double? = null,
    val pm10: Double? = null,
    val nitrogenDioxide: Double? = null,
    val ozone: Double? = null,
    val sulphurDioxide: Double? = null,
    val carbonMonoxide: Double? = null,
)

@Serializable
data class AirQualityData(
    val fetchedAtEpochSec: Long,
    val europeanAqi: Int? = null,
    val usAqi: Int? = null,
    val pm25: Double? = null,
    val pm10: Double? = null,
    val nitrogenDioxide: Double? = null,
    val ozone: Double? = null,
    val sulphurDioxide: Double? = null,
    val carbonMonoxide: Double? = null,
    val hourlyEuropeanAqi: List<TimestampValue> = emptyList(),
    val hourlyUsAqi: List<TimestampValue> = emptyList(),
    val hourlyPollutants: List<HourlyPollutantPoint> = emptyList(),
    val sourceName: String = "Open-Meteo",
)

@Serializable
data class HourlyPollenPoint(
    val epochSec: Long,
    val alder: Double? = null,
    val birch: Double? = null,
    val grass: Double? = null,
    val mugwort: Double? = null,
    val olive: Double? = null,
    val ragweed: Double? = null,
) {
    fun valueFor(type: PollenType): Double? = when (type) {
        PollenType.ALDER -> alder
        PollenType.BIRCH -> birch
        PollenType.GRASS -> grass
        PollenType.MUGWORT -> mugwort
        PollenType.OLIVE -> olive
        PollenType.RAGWEED -> ragweed
    }

    fun measuredMap(): Map<PollenType, Double> = buildMap {
        alder?.takeIf { it.isFinite() }?.let { put(PollenType.ALDER, it.coerceAtLeast(0.0)) }
        birch?.takeIf { it.isFinite() }?.let { put(PollenType.BIRCH, it.coerceAtLeast(0.0)) }
        olive?.takeIf { it.isFinite() }?.let { put(PollenType.OLIVE, it.coerceAtLeast(0.0)) }
        grass?.takeIf { it.isFinite() }?.let { put(PollenType.GRASS, it.coerceAtLeast(0.0)) }
        mugwort?.takeIf { it.isFinite() }?.let { put(PollenType.MUGWORT, it.coerceAtLeast(0.0)) }
        ragweed?.takeIf { it.isFinite() }?.let { put(PollenType.RAGWEED, it.coerceAtLeast(0.0)) }
    }
}

@Serializable
data class PollenData(
    val fetchedAtEpochSec: Long,
    val alder: Double? = null,
    val birch: Double? = null,
    val grass: Double? = null,
    val mugwort: Double? = null,
    val olive: Double? = null,
    val ragweed: Double? = null,
    val hourly: List<HourlyPollenPoint> = emptyList(),
    val sourceName: String = "Open-Meteo",
) {
    val hasAnyMeasurement: Boolean
        get() = listOf(alder, birch, grass, mugwort, olive, ragweed).any { it != null && it.isFinite() } ||
            hourly.isNotEmpty()

    fun valueFor(type: PollenType): Double? = when (type) {
        PollenType.ALDER -> alder
        PollenType.BIRCH -> birch
        PollenType.GRASS -> grass
        PollenType.MUGWORT -> mugwort
        PollenType.OLIVE -> olive
        PollenType.RAGWEED -> ragweed
    }

    fun currentMeasuredMap(): Map<PollenType, Double> = buildMap {
        alder?.takeIf { it.isFinite() }?.let { put(PollenType.ALDER, it.coerceAtLeast(0.0)) }
        birch?.takeIf { it.isFinite() }?.let { put(PollenType.BIRCH, it.coerceAtLeast(0.0)) }
        olive?.takeIf { it.isFinite() }?.let { put(PollenType.OLIVE, it.coerceAtLeast(0.0)) }
        grass?.takeIf { it.isFinite() }?.let { put(PollenType.GRASS, it.coerceAtLeast(0.0)) }
        mugwort?.takeIf { it.isFinite() }?.let { put(PollenType.MUGWORT, it.coerceAtLeast(0.0)) }
        ragweed?.takeIf { it.isFinite() }?.let { put(PollenType.RAGWEED, it.coerceAtLeast(0.0)) }
    }
}

@Serializable
data class SunMoonData(
    val sunriseEpochSec: Long,
    val sunsetEpochSec: Long,
    val solarNoonEpochSec: Long,
    val daylightDurationSec: Long,
    val daylightDeltaFromYesterdaySec: Long? = null,
    val astronomicalDawnEpochSec: Long? = null,
    val nauticalDawnEpochSec: Long? = null,
    val morningBlueHourStartEpochSec: Long? = null,
    val civilDawnEpochSec: Long? = null,
    val morningGoldenHourStartEpochSec: Long? = null,
    val morningGoldenHourEndEpochSec: Long? = null,
    val eveningGoldenHourStartEpochSec: Long? = null,
    val eveningGoldenHourEndEpochSec: Long? = null,
    val civilDuskEpochSec: Long? = null,
    val eveningBlueHourEndEpochSec: Long? = null,
    val nauticalDuskEpochSec: Long? = null,
    val astronomicalDuskEpochSec: Long? = null,
    val moonPhaseFraction: Double,
    val moonIlluminationPercent: Double,
    val moonPhaseName: String,
    val moonriseEpochSec: Long? = null,
    val moonsetEpochSec: Long? = null,
    val nextMajorMoonPhaseName: String? = null,
    val nextMajorMoonPhaseEpochSec: Long? = null,
)

@Serializable
data class WeatherWarning(
    val id: String,
    val title: String,
    val headline: String,
    val description: String,
    val instruction: String? = null,
    val severity: WarningSeverity = WarningSeverity.UNKNOWN,
    val eventType: String = "",
    val issuer: String = "",
    val effectiveEpochSec: Long? = null,
    val onsetEpochSec: Long? = null,
    val expiresEpochSec: Long? = null,
    val webUrl: String? = null,
)

@Serializable
data class WeatherSnapshot(
    val placeId: String,
    val timezoneId: String,
    val utcOffsetSeconds: Int,
    val fetchedAtEpochSec: Long,
    val activeProviders: List<WeatherProviderId>,
    val current: CurrentWeather,
    val hourly: List<HourlyPoint>,
    val daily: List<DailyPoint>,
    val airQuality: AirQualityData? = null,
    val pollen: PollenData? = null,
    val sunMoon: SunMoonData? = null,
    val warnings: List<WeatherWarning> = emptyList(),
)
