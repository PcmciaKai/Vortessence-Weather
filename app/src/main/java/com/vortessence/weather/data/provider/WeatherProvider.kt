package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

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
    /** Mean sea-level atmospheric pressure (hPa). Named `surfacePressureHpa` for snapshot compatibility. */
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
    /**
     * Exact non-overlapping accumulation window (hours) corresponding to [precipitationMm] when
     * reported explicitly by the provider (e.g., SMHI backward `[intervalParametersStartTime, time]`
     * or MET Norway `next_1_hours`). Prevents transition-hour inflation during daily summation.
     */
    val precipitationIntervalHours: Double? = null,
    val rainMm: Double? = null,
    val snowCm: Double? = null,
    val windSpeedKmh: Double? = null,
    val windGustKmh: Double? = null,
    val windDirectionDeg: Double? = null,
    /** Mean sea-level atmospheric pressure (hPa). Named `surfacePressureHpa` for snapshot compatibility. */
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

/**
 * Result of fetching one or more logical [WeatherProviderId] entries from a [WeatherProvider].
 * [failedCount] counts genuine network/HTTP/parse errors (not clean out-of-coverage omissions).
 */
data class ProviderBatchResult(
    val forecasts: List<ProviderForecast>,
    val failedCount: Int = 0,
)

interface WeatherProvider {
    val supportedProviders: Set<WeatherProviderId>

    fun supportsLocation(providerId: WeatherProviderId, place: WeatherPlace): Boolean = true

    suspend fun fetchForecast(
        providerId: WeatherProviderId,
        place: WeatherPlace,
    ): ProviderForecast

    /**
     * Fetches multiple [providerIds] supported by this implementation. Multi-model backends
     * such as [OpenMeteoProvider] override this to batch models into a single HTTPS request.
     */
    suspend fun fetchForecasts(
        providerIds: List<WeatherProviderId>,
        place: WeatherPlace,
    ): ProviderBatchResult = coroutineScope {
        var failures = 0
        val results = providerIds.map { id ->
            async {
                try {
                    fetchForecast(id, place)
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    null
                }
            }
        }.awaitAll()
        val forecasts = buildList {
            for (item in results) {
                if (item != null) add(item) else failures++
            }
        }
        ProviderBatchResult(forecasts = forecasts, failedCount = failures)
    }
}
