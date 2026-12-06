package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.network.HttpStatusException
import com.vortessence.weather.core.network.NetworkClient
import com.vortessence.weather.data.science.MeteorologyMath
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Swedish Meteorological and Hydrological Institute (SMHI) open `snow1g/version/1` API (CC BY 4.0).
 * Replaces the legacy `pmp3g/version/2` endpoint (retired March 2026) and provides post-processed
 * multi-model point forecasts across Sweden, Norway, Finland, Denmark, and the Baltic states.
 */
class SmhiProvider(
    private val networkClient: NetworkClient,
) : WeatherProvider {

    override val supportedProviders: Set<WeatherProviderId> = setOf(WeatherProviderId.SMHI)

    override fun supportsLocation(providerId: WeatherProviderId, place: WeatherPlace): Boolean =
        isSupportedLocation(place)

    override suspend fun fetchForecast(
        providerId: WeatherProviderId,
        place: WeatherPlace,
    ): ProviderForecast {
        val url = buildForecastUrl(place.latitude, place.longitude)
        val body = networkClient.getString(url)
        val dto = networkClient.json.decodeFromString<SmhiSnow1gResponseDto>(body)
        return mapResponse(dto, place.timezoneId, Instant.now().epochSecond)
    }

    override suspend fun fetchForecasts(
        providerIds: List<WeatherProviderId>,
        place: WeatherPlace,
    ): ProviderBatchResult {
        if (WeatherProviderId.SMHI !in providerIds) {
            return ProviderBatchResult(emptyList(), failedCount = 0)
        }
        return try {
            ProviderBatchResult(listOf(fetchForecast(WeatherProviderId.SMHI, place)), failedCount = 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpStatusException) {
            // SMHI returns HTTP 404 when a coordinate lies just outside its forecast polygon.
            if (e.code == 404) {
                ProviderBatchResult(emptyList(), failedCount = 0)
            } else {
                ProviderBatchResult(emptyList(), failedCount = 1)
            }
        } catch (_: Exception) {
            ProviderBatchResult(emptyList(), failedCount = 1)
        }
    }

    companion object {
        private const val BASE_URL =
            "https://opendata-download-metfcst.smhi.se/api/category/snow1g/version/1/geotype/point"
        private const val MISSING_SENTINEL = 9998.0
        private val NORDIC_BALTIC_COUNTRIES = setOf("SE", "NO", "FI", "DK", "EE", "LV", "LT", "AX")

        fun isSupportedLocation(place: WeatherPlace): Boolean {
            val cc = place.countryCode?.uppercase(Locale.US)
            if (cc in NORDIC_BALTIC_COUNTRIES) {
                // Guard against distant territories (e.g. Svalbard or Faroe Islands outside snow1g).
                return place.latitude in 52.5..71.5 && place.longitude in 2.5..32.5
            }
            return place.latitude in 54.0..70.5 && place.longitude in 4.0..31.5
        }

        internal fun buildForecastUrl(latitude: Double, longitude: Double): String {
            val lon = String.format(Locale.US, "%.4f", longitude)
            val lat = String.format(Locale.US, "%.4f", latitude)
            return "$BASE_URL/lon/$lon/lat/$lat/data.json"
        }

        internal fun mapResponse(
            dto: SmhiSnow1gResponseDto,
            timezoneId: String,
            fetchedAtEpochSec: Long,
        ): ProviderForecast {
            val hourly = buildList {
                for (entry in dto.timeSeries) {
                    val epochSec = runCatching { Instant.parse(entry.time).epochSecond }
                        .getOrNull() ?: continue
                    val d = entry.data ?: continue
                    val temp = d.airTemperature.validOrNull() ?: continue

                    val intervalHours = entry.intervalParametersStartTime
                        ?.let { runCatching { Instant.parse(it).epochSecond }.getOrNull() }
                        ?.let { startSec -> ((epochSec - startSec) / 3600.0).takeIf { it > 0.0 } }
                        ?.coerceIn(1.0, 12.0)
                        ?: 1.0

                    val windKmh = d.windSpeed.validOrNull()?.times(3.6)
                    val gustKmh = d.windSpeedOfGust.validOrNull()?.times(3.6)
                    val humidity = d.relativeHumidity.validOrNull()?.coerceIn(0.0, 100.0)
                    val pressureMsl = d.airPressureAtMeanSeaLevel.validOrNull()
                    val visibilityMeters = d.visibilityInAir.validOrNull()?.times(1000.0)
                    val cloudPercent = d.cloudAreaFraction.validOrNull()
                        ?.let { (it * 12.5).coerceIn(0.0, 100.0) } // oktas (0..8) -> %
                    val precipTotalInterval = d.precipitationAmountMean.validOrNull()
                        ?: d.precipitationAmountMeanDeterministic.validOrNull()
                    val precipMmPerHour = precipTotalInterval?.div(intervalHours)
                    val precipProb = d.probabilityOfPrecipitation.validOrNull()?.coerceIn(0.0, 100.0)
                    val windDir = d.windFromDirection.validOrNull()

                    add(
                        RawHourlyPoint(
                            epochSec = epochSec,
                            condition = mapSymbolCode(d.symbolCode.validOrNull()?.roundToInt()),
                            isDay = null,
                            temperatureC = temp,
                            apparentTemperatureC = MeteorologyMath.apparentTemperatureC(
                                temperatureC = temp,
                                relativeHumidityPercent = humidity,
                                windSpeedKmh = windKmh,
                            ),
                            precipitationProbabilityPercent = precipProb,
                            precipitationMm = precipMmPerHour,
                            precipitationIntervalHours = intervalHours,
                            windSpeedKmh = windKmh,
                            windGustKmh = gustKmh,
                            windDirectionDeg = windDir,
                            surfacePressureHpa = pressureMsl,
                            relativeHumidityPercent = humidity,
                            dewPointC = humidity?.let { MeteorologyMath.dewPointC(temp, it) },
                            visibilityMeters = visibilityMeters,
                            cloudCoverPercent = cloudPercent,
                        ),
                    )
                }
            }

            val daily = HourlyToDailyAggregator.aggregate(hourly, timezoneId)

            return ProviderForecast(
                providerId = WeatherProviderId.SMHI,
                timezoneId = timezoneId,
                utcOffsetSeconds = null,
                fetchedAtEpochSec = fetchedAtEpochSec,
                current = null,
                hourly = hourly,
                daily = daily,
            )
        }

        private fun Double?.validOrNull(): Double? =
            this?.takeIf { it.isFinite() && it < MISSING_SENTINEL }

        /** Maps SMHI `Wsymb2` integer codes (`1..27`) to normalized [WeatherCondition]. */
        internal fun mapSymbolCode(code: Int?): WeatherCondition = when (code) {
            1 -> WeatherCondition.CLEAR
            2 -> WeatherCondition.MAINLY_CLEAR
            3, 4 -> WeatherCondition.PARTLY_CLOUDY
            5, 6 -> WeatherCondition.OVERCAST
            7 -> WeatherCondition.FOG
            8, 9 -> WeatherCondition.RAIN_SHOWERS
            10 -> WeatherCondition.HEAVY_RAIN_SHOWERS
            11, 21 -> WeatherCondition.THUNDERSTORM
            12, 13, 14, 22, 23, 24 -> WeatherCondition.FREEZING_RAIN
            15, 16, 17 -> WeatherCondition.SNOW_SHOWERS
            18 -> WeatherCondition.SLIGHT_RAIN
            19 -> WeatherCondition.MODERATE_RAIN
            20 -> WeatherCondition.HEAVY_RAIN
            25 -> WeatherCondition.SLIGHT_SNOW
            26 -> WeatherCondition.MODERATE_SNOW
            27 -> WeatherCondition.HEAVY_SNOW
            else -> WeatherCondition.UNKNOWN
        }
    }
}

@Serializable
internal data class SmhiSnow1gResponseDto(
    val timeSeries: List<SmhiTimeSeriesEntryDto> = emptyList(),
)

@Serializable
internal data class SmhiTimeSeriesEntryDto(
    val time: String,
    val intervalParametersStartTime: String? = null,
    val data: SmhiDataDto? = null,
)

@Serializable
internal data class SmhiDataDto(
    @SerialName("air_temperature") val airTemperature: Double? = null,
    @SerialName("wind_from_direction") val windFromDirection: Double? = null,
    @SerialName("wind_speed") val windSpeed: Double? = null,
    @SerialName("wind_speed_of_gust") val windSpeedOfGust: Double? = null,
    @SerialName("relative_humidity") val relativeHumidity: Double? = null,
    @SerialName("air_pressure_at_mean_sea_level") val airPressureAtMeanSeaLevel: Double? = null,
    @SerialName("visibility_in_air") val visibilityInAir: Double? = null,
    @SerialName("cloud_area_fraction") val cloudAreaFraction: Double? = null,
    @SerialName("precipitation_amount_mean") val precipitationAmountMean: Double? = null,
    @SerialName("precipitation_amount_mean_deterministic") val precipitationAmountMeanDeterministic: Double? = null,
    @SerialName("probability_of_precipitation") val probabilityOfPrecipitation: Double? = null,
    @SerialName("symbol_code") val symbolCode: Double? = null,
)
