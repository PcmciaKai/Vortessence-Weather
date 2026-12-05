package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId

data class RawCurrentWeather(
    val epochSec: Long,
    val condition: WeatherCondition,
    val isDay: Boolean?,
    val temperatureC: Double,
    val apparentTemperatureC: Double? = null,
    val relativeHumidityPercent: Double? = null,
    val dewPointC: Double? = null,
    val windSpeedKmh: Double? = null,
    val windGustKmh: Double? = null,
    val windDirectionDeg: Double? = null,
    val surfacePressureHpa: Double? = null,
    val visibilityMeters: Double? = null,
    val uvIndex: Double? = null,
    val cloudCoverPercent: Double? = null,
    val precipitationMm: Double? = null,
)

data class RawHourlyPoint(
    val epochSec: Long,
    val condition: WeatherCondition,
    val isDay: Boolean?,
    val temperatureC: Double,
    val apparentTemperatureC: Double? = null,
    val precipitationProbabilityPercent: Double? = null,
    val precipitationMm: Double? = null,
    val rainMm: Double? = null,
    val snowCm: Double? = null,
    val windSpeedKmh: Double? = null,
    val windGustKmh: Double? = null,
    val windDirectionDeg: Double? = null,
    val surfacePressureHpa: Double? = null,
    val relativeHumidityPercent: Double? = null,
    val dewPointC: Double? = null,
    val uvIndex: Double? = null,
    val visibilityMeters: Double? = null,
    val cloudCoverPercent: Double? = null,
)

data class RawDailyPoint(
    val localDateIso: String,
    val epochSec: Long,
    val condition: WeatherCondition,
    val temperatureMinC: Double,
    val temperatureMaxC: Double,
    val apparentTemperatureMinC: Double? = null,
    val apparentTemperatureMaxC: Double? = null,
    val precipitationProbabilityMaxPercent: Double? = null,
    val precipitationSumMm: Double? = null,
    val windSpeedMaxKmh: Double? = null,
    val windGustMaxKmh: Double? = null,
    val windDirectionDominantDeg: Double? = null,
    val uvIndexMax: Double? = null,
    val sunriseEpochSec: Long? = null,
    val sunsetEpochSec: Long? = null,
    val daylightDurationSec: Long? = null,
)

data class ProviderForecast(
    val providerId: WeatherProviderId,
    val timezoneId: String?,
    val utcOffsetSeconds: Int?,
    val fetchedAtEpochSec: Long,
    val current: RawCurrentWeather?,
    val hourly: List<RawHourlyPoint>,
    val daily: List<RawDailyPoint>,
)

interface WeatherProvider {
    val supportedProviders: Set<WeatherProviderId>

    fun supportsLocation(providerId: WeatherProviderId, place: WeatherPlace): Boolean = true

    suspend fun fetchForecast(
        providerId: WeatherProviderId,
        place: WeatherPlace,
    ): ProviderForecast
}
