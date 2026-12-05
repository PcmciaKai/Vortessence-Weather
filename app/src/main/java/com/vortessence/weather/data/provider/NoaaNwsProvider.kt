package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.network.NetworkClient
import com.vortessence.weather.data.science.MeteorologyMath
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime
import java.util.Locale

/**
 * NOAA / National Weather Service keyless open API (United States coverage).
 */
class NoaaNwsProvider(
    private val networkClient: NetworkClient,
) : WeatherProvider {

    override val supportedProviders: Set<WeatherProviderId> = setOf(WeatherProviderId.NOAA_NWS)

    override fun supportsLocation(providerId: WeatherProviderId, place: WeatherPlace): Boolean {
        if (place.countryCode.equals("US", ignoreCase = true)) return true
        return place.latitude in 18.0..72.0 && place.longitude in -180.0..-65.0
    }

    override suspend fun fetchForecast(
        providerId: WeatherProviderId,
        place: WeatherPlace,
    ): ProviderForecast {
        val lat = String.format(Locale.US, "%.4f", place.latitude)
        val lon = String.format(Locale.US, "%.4f", place.longitude)
        val headers = mapOf("Accept" to "application/geo+json")

        val pointBody = networkClient.getString("$BASE_URL/points/$lat,$lon", headers)
        val pointDto = networkClient.json.decodeFromString<NwsPointResponseDto>(pointBody)
        val hourlyUrl = pointDto.properties?.forecastHourly
            ?: error("NOAA NWS did not return an hourly forecast URL for $lat,$lon")
        val timezoneId = pointDto.properties.timeZone ?: place.timezoneId

        val hourlyBody = networkClient.getString(hourlyUrl, headers)
        val hourlyDto = networkClient.json.decodeFromString<NwsHourlyResponseDto>(hourlyBody)
        return mapHourlyResponse(hourlyDto, timezoneId, Instant.now().epochSecond)
    }

    companion object {
        private const val BASE_URL = "https://api.weather.gov"
        private val WIND_NUMBER_REGEX = Regex("""\d+(?:\.\d+)?""")
        private val CARDINAL_TO_DEG = mapOf(
            "N" to 0.0, "NNE" to 22.5, "NE" to 45.0, "ENE" to 67.5,
            "E" to 90.0, "ESE" to 112.5, "SE" to 135.0, "SSE" to 157.5,
            "S" to 180.0, "SSW" to 202.5, "SW" to 225.0, "WSW" to 247.5,
            "W" to 270.0, "WNW" to 292.5, "NW" to 315.0, "NNW" to 337.5,
        )

        internal fun mapHourlyResponse(
            dto: NwsHourlyResponseDto,
            timezoneId: String,
            fetchedAtEpochSec: Long,
        ): ProviderForecast {
            val periods = dto.properties?.periods.orEmpty()
            val hourly = buildList {
                for (period in periods) {
                    val epochSec = runCatching { OffsetDateTime.parse(period.startTime).toEpochSecond() }
                        .getOrNull() ?: continue
                    val rawTemp = period.temperature ?: continue
                    val tempC = if (period.temperatureUnit.equals("F", ignoreCase = true)) {
                        (rawTemp - 32.0) * 5.0 / 9.0
                    } else {
                        rawTemp
                    }

                    val windKmh = parseWindSpeedKmh(period.windSpeed)
                    val humidity = period.relativeHumidity?.value
                    val dewPointC = period.dewpoint?.let { dp ->
                        val v = dp.value ?: return@let null
                        if (dp.unitCode?.contains("degF", ignoreCase = true) == true) {
                            (v - 32.0) * 5.0 / 9.0
                        } else {
                            v
                        }
                    }

                    add(
                        RawHourlyPoint(
                            epochSec = epochSec,
                            condition = mapShortForecast(period.shortForecast),
                            isDay = period.isDaytime,
                            temperatureC = tempC,
                            apparentTemperatureC = MeteorologyMath.apparentTemperatureC(
                                temperatureC = tempC,
                                relativeHumidityPercent = humidity,
                                windSpeedKmh = windKmh,
                            ),
                            precipitationProbabilityPercent = period.probabilityOfPrecipitation?.value,
                            windSpeedKmh = windKmh,
                            windDirectionDeg = parseCardinalDegrees(period.windDirection),
                            relativeHumidityPercent = humidity,
                            dewPointC = dewPointC,
                        ),
                    )
                }
            }

            val daily = HourlyToDailyAggregator.aggregate(hourly, timezoneId)

            return ProviderForecast(
                providerId = WeatherProviderId.NOAA_NWS,
                timezoneId = timezoneId,
                utcOffsetSeconds = null,
                fetchedAtEpochSec = fetchedAtEpochSec,
                current = null,
                hourly = hourly,
                daily = daily,
            )
        }

        internal fun parseWindSpeedKmh(raw: String?): Double? {
            if (raw.isNullOrBlank()) return null
            val numbers = WIND_NUMBER_REGEX.findAll(raw).mapNotNull { it.value.toDoubleOrNull() }.toList()
            if (numbers.isEmpty()) return null
            val mean = numbers.average()
            return when {
                raw.contains("km/h", ignoreCase = true) -> mean
                raw.contains("kt", ignoreCase = true) -> mean * 1.852
                else -> mean * 1.609344
            }
        }

        internal fun parseCardinalDegrees(cardinal: String?): Double? =
            CARDINAL_TO_DEG[cardinal?.trim()?.uppercase(Locale.US)]

        internal fun mapShortForecast(text: String?): WeatherCondition {
            if (text.isNullOrBlank()) return WeatherCondition.UNKNOWN
            val lower = text.lowercase(Locale.US)
            return when {
                "thunder" in lower && "hail" in lower -> WeatherCondition.THUNDERSTORM_WITH_HAIL
                "thunder" in lower || "t-storm" in lower -> WeatherCondition.THUNDERSTORM
                "freezing rain" in lower || "sleet" in lower -> WeatherCondition.FREEZING_RAIN
                "heavy snow" in lower || "blizzard" in lower -> WeatherCondition.HEAVY_SNOW
                "snow shower" in lower -> WeatherCondition.SNOW_SHOWERS
                "light snow" in lower || "flurries" in lower -> WeatherCondition.SLIGHT_SNOW
                "snow" in lower -> WeatherCondition.MODERATE_SNOW
                "heavy rain" in lower -> WeatherCondition.HEAVY_RAIN
                "shower" in lower -> WeatherCondition.RAIN_SHOWERS
                "drizzle" in lower -> WeatherCondition.LIGHT_DRIZZLE
                "light rain" in lower -> WeatherCondition.SLIGHT_RAIN
                "rain" in lower -> WeatherCondition.MODERATE_RAIN
                "fog" in lower || "mist" in lower -> WeatherCondition.FOG
                "overcast" in lower || ("cloudy" in lower && "partly" !in lower && "mostly" !in lower) -> WeatherCondition.OVERCAST
                "mostly cloudy" in lower || "partly" in lower -> WeatherCondition.PARTLY_CLOUDY
                "mostly sunny" in lower || "mostly clear" in lower -> WeatherCondition.MAINLY_CLEAR
                "sunny" in lower || "clear" in lower -> WeatherCondition.CLEAR
                else -> WeatherCondition.UNKNOWN
            }
        }
    }
}

@Serializable
internal data class NwsPointResponseDto(
    val properties: NwsPointPropertiesDto? = null,
)

@Serializable
internal data class NwsPointPropertiesDto(
    val forecastHourly: String? = null,
    val timeZone: String? = null,
)

@Serializable
internal data class NwsHourlyResponseDto(
    val properties: NwsHourlyPropertiesDto? = null,
)

@Serializable
internal data class NwsHourlyPropertiesDto(
    val periods: List<NwsPeriodDto> = emptyList(),
)

@Serializable
internal data class NwsPeriodDto(
    val startTime: String,
    val isDaytime: Boolean? = null,
    val temperature: Double? = null,
    val temperatureUnit: String? = null,
    val probabilityOfPrecipitation: NwsQuantitativeValueDto? = null,
    val dewpoint: NwsQuantitativeValueDto? = null,
    val relativeHumidity: NwsQuantitativeValueDto? = null,
    val windSpeed: String? = null,
    val windDirection: String? = null,
    val shortForecast: String? = null,
)

@Serializable
internal data class NwsQuantitativeValueDto(
    val unitCode: String? = null,
    val value: Double? = null,
)
