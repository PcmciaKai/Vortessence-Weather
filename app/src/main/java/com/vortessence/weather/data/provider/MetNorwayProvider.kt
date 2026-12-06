package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.network.NetworkClient
import com.vortessence.weather.data.science.MeteorologyMath
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.Locale

/**
 * MET Norway Locationforecast 2.0 client (CC BY 4.0 / NLOD 2.0).
 *
 * Scoped to its Nordic / Baltic / Arctic domain where MET Norway runs heavily post-processed
 * MEPS (1 km) and AROME-Arctic (2.5 km) HARMONIE-AROME forecasts plus ECMWF ENS.
 * Outside that region, `api.met.no` redistributes raw ECMWF IFS HRES (9 km) with only adiabatic
 * elevation adjustment, which would double-count [WeatherProviderId.OPEN_METEO_ECMWF].
 */
class MetNorwayProvider(
    private val networkClient: NetworkClient,
) : WeatherProvider {

    override val supportedProviders: Set<WeatherProviderId> = setOf(WeatherProviderId.MET_NORWAY)

    override fun supportsLocation(providerId: WeatherProviderId, place: WeatherPlace): Boolean =
        isNordicOrArctic(place)

    override suspend fun fetchForecast(
        providerId: WeatherProviderId,
        place: WeatherPlace,
    ): ProviderForecast {
        val lat = String.format(Locale.US, "%.4f", place.latitude)
        val lon = String.format(Locale.US, "%.4f", place.longitude)
        val url = "$BASE_URL?lat=$lat&lon=$lon"
        val body = networkClient.getString(url)
        val dto = networkClient.json.decodeFromString<MetNorwayResponseDto>(body)
        return mapResponse(dto, place.timezoneId, Instant.now().epochSecond)
    }

    companion object {
        private const val BASE_URL = "https://api.met.no/weatherapi/locationforecast/2.0/complete"
        private val NORDIC_ARCTIC_COUNTRIES = setOf(
            "NO", "SE", "FI", "DK", "EE", "LV", "LT", "SJ", "AX", "FO", "IS",
        )

        fun isNordicOrArctic(place: WeatherPlace): Boolean {
            val cc = place.countryCode?.uppercase(Locale.US)
            if (cc in NORDIC_ARCTIC_COUNTRIES) return true
            return place.latitude in 53.5..82.0 && place.longitude in -2.0..38.0
        }

        internal fun mapResponse(
            dto: MetNorwayResponseDto,
            timezoneId: String,
            fetchedAtEpochSec: Long,
        ): ProviderForecast {
            val series = dto.properties?.timeseries.orEmpty()
            val hourly = buildList {
                for (entry in series) {
                    val epochSec = runCatching { Instant.parse(entry.time).epochSecond }.getOrNull() ?: continue
                    val instant = entry.data?.instant?.details ?: continue
                    val temp = instant.airTemperature ?: continue
                    if (!temp.isFinite()) continue

                    val next1 = entry.data.next1Hours
                    val next6 = entry.data.next6Hours
                    val symbol = next1?.summary?.symbolCode ?: next6?.summary?.symbolCode
                    val precip1h = next1?.details?.precipitationAmount
                    val precipAmount = precip1h
                        ?: next6?.details?.precipitationAmount?.div(6.0)
                    val precipIntervalHours = if (precip1h != null) 1.0 else null
                    val precipProb = next1?.details?.probabilityOfPrecipitation
                        ?: next6?.details?.probabilityOfPrecipitation

                    val windKmh = instant.windSpeed?.times(3.6)
                    val gustKmh = instant.windSpeedOfGust?.times(3.6)

                    add(
                        RawHourlyPoint(
                            epochSec = epochSec,
                            condition = mapSymbolCode(symbol),
                            isDay = parseIsDay(symbol),
                            temperatureC = temp,
                            apparentTemperatureC = instant.apparentAirTemperature?.takeIf(Double::isFinite)
                                ?: MeteorologyMath.apparentTemperatureC(
                                    temperatureC = temp,
                                    relativeHumidityPercent = instant.relativeHumidity,
                                    windSpeedKmh = windKmh,
                                ),
                            precipitationProbabilityPercent = precipProb,
                            precipitationMm = precipAmount,
                            precipitationIntervalHours = precipIntervalHours,
                            windSpeedKmh = windKmh,
                            windGustKmh = gustKmh,
                            windDirectionDeg = instant.windFromDirection,
                            surfacePressureHpa = instant.airPressureAtSeaLevel,
                            relativeHumidityPercent = instant.relativeHumidity,
                            dewPointC = instant.dewPointTemperature,
                            uvIndex = instant.ultravioletIndexClearSky,
                            cloudCoverPercent = instant.cloudAreaFraction,
                        ),
                    )
                }
            }

            val daily = HourlyToDailyAggregator.aggregate(hourly, timezoneId)

            return ProviderForecast(
                providerId = WeatherProviderId.MET_NORWAY,
                timezoneId = timezoneId,
                utcOffsetSeconds = null,
                fetchedAtEpochSec = fetchedAtEpochSec,
                current = null,
                hourly = hourly,
                daily = daily,
            )
        }

        internal fun parseIsDay(symbolCode: String?): Boolean? = when {
            symbolCode == null -> null
            symbolCode.endsWith("_day") -> true
            symbolCode.endsWith("_night") -> false
            symbolCode.endsWith("_polartwilight") -> false
            else -> null
        }

        internal fun mapSymbolCode(symbolCode: String?): WeatherCondition {
            if (symbolCode.isNullOrBlank()) return WeatherCondition.UNKNOWN
            val base = symbolCode
                .removeSuffix("_day")
                .removeSuffix("_night")
                .removeSuffix("_polartwilight")
            return when {
                base.contains("thunder") && base.contains("hail") -> WeatherCondition.THUNDERSTORM_WITH_HAIL
                base.contains("thunder") -> WeatherCondition.THUNDERSTORM
                base == "clearsky" -> WeatherCondition.CLEAR
                base == "fair" -> WeatherCondition.MAINLY_CLEAR
                base == "partlycloudy" -> WeatherCondition.PARTLY_CLOUDY
                base == "cloudy" -> WeatherCondition.OVERCAST
                base == "fog" -> WeatherCondition.FOG
                base == "lightrainshowers" || base == "rainshowers" -> WeatherCondition.RAIN_SHOWERS
                base == "heavyrainshowers" -> WeatherCondition.HEAVY_RAIN_SHOWERS
                base.contains("snowshowers") || base.contains("sleetshowers") -> WeatherCondition.SNOW_SHOWERS
                base == "lightrain" -> WeatherCondition.SLIGHT_RAIN
                base == "rain" -> WeatherCondition.MODERATE_RAIN
                base == "heavyrain" -> WeatherCondition.HEAVY_RAIN
                base == "lightsleet" || base == "sleet" || base == "heavysleet" -> WeatherCondition.FREEZING_RAIN
                base == "lightsnow" -> WeatherCondition.SLIGHT_SNOW
                base == "snow" -> WeatherCondition.MODERATE_SNOW
                base == "heavysnow" -> WeatherCondition.HEAVY_SNOW
                else -> WeatherCondition.UNKNOWN
            }
        }
    }
}

@Serializable
internal data class MetNorwayResponseDto(
    val properties: MetNorwayPropertiesDto? = null,
)

@Serializable
internal data class MetNorwayPropertiesDto(
    val timeseries: List<MetNorwayTimeseriesEntryDto> = emptyList(),
)

@Serializable
internal data class MetNorwayTimeseriesEntryDto(
    val time: String,
    val data: MetNorwayDataDto? = null,
)

@Serializable
internal data class MetNorwayDataDto(
    val instant: MetNorwayInstantDto? = null,
    @SerialName("next_1_hours") val next1Hours: MetNorwayPeriodDto? = null,
    @SerialName("next_6_hours") val next6Hours: MetNorwayPeriodDto? = null,
)

@Serializable
internal data class MetNorwayInstantDto(
    val details: MetNorwayInstantDetailsDto? = null,
)

@Serializable
internal data class MetNorwayInstantDetailsDto(
    @SerialName("air_pressure_at_sea_level") val airPressureAtSeaLevel: Double? = null,
    @SerialName("air_temperature") val airTemperature: Double? = null,
    @SerialName("apparent_air_temperature") val apparentAirTemperature: Double? = null,
    @SerialName("cloud_area_fraction") val cloudAreaFraction: Double? = null,
    @SerialName("dew_point_temperature") val dewPointTemperature: Double? = null,
    @SerialName("relative_humidity") val relativeHumidity: Double? = null,
    @SerialName("ultraviolet_index_clear_sky") val ultravioletIndexClearSky: Double? = null,
    @SerialName("wind_from_direction") val windFromDirection: Double? = null,
    @SerialName("wind_speed") val windSpeed: Double? = null,
    @SerialName("wind_speed_of_gust") val windSpeedOfGust: Double? = null,
)

@Serializable
internal data class MetNorwayPeriodDto(
    val summary: MetNorwaySummaryDto? = null,
    val details: MetNorwayPeriodDetailsDto? = null,
)

@Serializable
internal data class MetNorwaySummaryDto(
    @SerialName("symbol_code") val symbolCode: String? = null,
)

@Serializable
internal data class MetNorwayPeriodDetailsDto(
    @SerialName("precipitation_amount") val precipitationAmount: Double? = null,
    @SerialName("probability_of_precipitation") val probabilityOfPrecipitation: Double? = null,
)
