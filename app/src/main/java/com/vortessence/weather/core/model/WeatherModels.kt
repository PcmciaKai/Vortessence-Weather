package com.vortessence.weather.core.model

import kotlinx.serialization.Serializable
import kotlin.math.abs

@Serializable
enum class WeatherProviderId(
    val id: String,
    val displayName: String,
    val shortName: String,
    val regionHint: String,
    val supportsForecast: Boolean = true,
    val supportsWarnings: Boolean = false,
) {
    OPEN_METEO_AUTO(
        id = "open_meteo_auto",
        displayName = "Open-Meteo (Best Match)",
        shortName = "OM Auto",
        regionHint = "Global",
    ),
    OPEN_METEO_DWD_ICON(
        id = "open_meteo_dwd_icon",
        displayName = "Open-Meteo (DWD ICON)",
        shortName = "ICON",
        regionHint = "Europe & Global",
    ),
    OPEN_METEO_ECMWF(
        id = "open_meteo_ecmwf",
        displayName = "Open-Meteo (ECMWF)",
        shortName = "ECMWF",
        regionHint = "Global",
    ),
    OPEN_METEO_GFS(
        id = "open_meteo_gfs",
        displayName = "Open-Meteo (NOAA GFS)",
        shortName = "GFS",
        regionHint = "Global",
    ),
    OPEN_METEO_METEOFRANCE(
        id = "open_meteo_meteofrance",
        displayName = "Open-Meteo (Météo-France)",
        shortName = "ARPEGE",
        regionHint = "Europe & Global",
    ),
    BRIGHT_SKY_DWD(
        id = "bright_sky_dwd",
        displayName = "DWD (Bright Sky)",
        shortName = "DWD",
        regionHint = "Germany & Central Europe",
        supportsWarnings = true,
    ),
    MET_NORWAY(
        id = "met_norway",
        displayName = "MET Norway",
        shortName = "MET.no",
        regionHint = "Global",
    ),
    NOAA_NWS(
        id = "noaa_nws",
        displayName = "NOAA / NWS",
        shortName = "NWS",
        regionHint = "United States",
        supportsWarnings = true,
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
 * [weightedMean] is the primary plotted/displayed value; [min] and [max] form the
 * variation envelope across contributing providers.
 */
@Serializable
data class EnsembleValue(
    val weightedMean: Double,
    val min: Double,
    val max: Double,
    val byProvider: Map<WeatherProviderId, Double> = emptyMap(),
) {
    val hasSpread: Boolean
        get() = byProvider.size > 1 && abs(max - min) > 1e-6

    companion object {
        fun single(provider: WeatherProviderId, value: Double): EnsembleValue = EnsembleValue(
            weightedMean = value,
            min = value,
            max = value,
            byProvider = mapOf(provider to value),
        )

        fun constant(value: Double): EnsembleValue = EnsembleValue(
            weightedMean = value,
            min = value,
            max = value,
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
data class PollenData(
    val fetchedAtEpochSec: Long,
    val alder: Double? = null,
    val birch: Double? = null,
    val grass: Double? = null,
    val mugwort: Double? = null,
    val olive: Double? = null,
    val ragweed: Double? = null,
    val sourceName: String = "Open-Meteo",
) {
    val hasAnyMeasurement: Boolean
        get() = listOf(alder, birch, grass, mugwort, olive, ragweed).any { it != null }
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
