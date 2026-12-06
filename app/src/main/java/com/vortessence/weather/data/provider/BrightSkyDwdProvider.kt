package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.network.NetworkClient
import com.vortessence.weather.data.science.MeteorologyMath
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/**
 * Bright Sky open-source proxy for Deutscher Wetterdienst (DWD) MOSMIX forecasts
 * and real SYNOP/POI station measurements (`/current_weather`).
 * Best coverage across Germany and immediate Central European border regions.
 */
class BrightSkyDwdProvider(
    private val networkClient: NetworkClient,
) : WeatherProvider {

    override val supportedProviders: Set<WeatherProviderId> = setOf(WeatherProviderId.BRIGHT_SKY_DWD)

    override fun supportsLocation(providerId: WeatherProviderId, place: WeatherPlace): Boolean =
        isSupportedLocation(place)

    override suspend fun fetchForecast(
        providerId: WeatherProviderId,
        place: WeatherPlace,
    ): ProviderForecast = coroutineScope {
        val zone = runCatching { ZoneId.of(place.timezoneId) }.getOrDefault(ZoneId.of("Europe/Berlin"))
        val now = Instant.now()
        // Start 3 hours in the past so barometric pressure tendency is always available even near midnight.
        val startTimestamp = now.minus(3, ChronoUnit.HOURS).truncatedTo(ChronoUnit.HOURS)
        // Align the 10-day window to 23:00 in the place's local timezone so UTC+ offsets
        // do not spill a 00:00/01:00 stub record onto the 11th local calendar day.
        val endTimestamp = now.atZone(zone).toLocalDate().plusDays(10)
            .atStartOfDay(zone)
            .minusHours(1)
            .toInstant()

        val lat = String.format(Locale.US, "%.4f", place.latitude)
        val lon = String.format(Locale.US, "%.4f", place.longitude)
        val forecastUrl = "$BASE_URL/weather?lat=$lat&lon=$lon&date=$startTimestamp&last_date=$endTimestamp&units=dwd"
        val currentUrl = "$BASE_URL/current_weather?lat=$lat&lon=$lon&units=dwd"

        val forecastJob = async {
            val body = networkClient.getString(forecastUrl)
            networkClient.json.decodeFromString<BrightSkyWeatherResponseDto>(body)
        }
        // Best-effort live SYNOP observation: border areas without a nearby live station
        // still succeed cleanly using the MOSMIX forecast hourly series.
        val currentJob = async {
            try {
                val body = networkClient.getString(currentUrl)
                networkClient.json.decodeFromString<BrightSkyCurrentWeatherResponseDto>(body)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

        val dto = forecastJob.await()
        val currentDto = currentJob.await()
        mapResponse(dto, zone.id, now.epochSecond, currentDto = currentDto)
    }

    companion object {
        private const val BASE_URL = "https://api.brightsky.dev"
        private const val MAX_OBS_AGE_SEC = 3L * 3600L
        private const val MAX_OBS_FUTURE_SKEW_SEC = 1800L

        fun isSupportedLocation(place: WeatherPlace): Boolean {
            if (place.countryCode.equals("DE", ignoreCase = true)) return true
            return place.latitude in 46.5..55.5 && place.longitude in 5.0..16.0
        }

        internal fun mapCurrentWeather(
            dto: BrightSkyCurrentWeatherResponseDto?,
            nowEpochSec: Long,
        ): RawCurrentWeather? {
            val rec = dto?.weather ?: return null
            val epochSec = runCatching { OffsetDateTime.parse(rec.timestamp).toEpochSecond() }
                .getOrNull() ?: return null
            // Ignore stale station reports so outdated measurements never pull the ensemble.
            if (nowEpochSec - epochSec > MAX_OBS_AGE_SEC || epochSec - nowEpochSec > MAX_OBS_FUTURE_SKEW_SEC) {
                return null
            }
            val temp = rec.temperature?.takeIf(Double::isFinite) ?: return null
            val windSpeed = rec.windSpeed10 ?: rec.windSpeed30 ?: rec.windSpeed60
            val windGust = rec.windGustSpeed10 ?: rec.windGustSpeed30 ?: rec.windGustSpeed60
            val windDir = rec.windDirection10 ?: rec.windDirection30 ?: rec.windDirection60
            val precipMmPerHour = rec.precipitation60
                ?: rec.precipitation30?.times(2.0)
                ?: rec.precipitation10?.times(6.0)

            return RawCurrentWeather(
                epochSec = epochSec,
                condition = mapCondition(rec.condition, rec.icon, rec.cloudCover),
                isDay = parseIsDay(rec.icon),
                temperatureC = temp,
                apparentTemperatureC = MeteorologyMath.apparentTemperatureC(
                    temperatureC = temp,
                    relativeHumidityPercent = rec.relativeHumidity,
                    windSpeedKmh = windSpeed,
                ),
                relativeHumidityPercent = rec.relativeHumidity,
                dewPointC = rec.dewPoint,
                windSpeedKmh = windSpeed,
                windGustKmh = windGust,
                windDirectionDeg = windDir,
                surfacePressureHpa = rec.pressureMsl,
                visibilityMeters = rec.visibility,
                cloudCoverPercent = rec.cloudCover,
                precipitationMm = precipMmPerHour,
            )
        }

        internal fun mapResponse(
            dto: BrightSkyWeatherResponseDto,
            timezoneId: String,
            fetchedAtEpochSec: Long,
            currentDto: BrightSkyCurrentWeatherResponseDto? = null,
        ): ProviderForecast {
            val hourly = buildList {
                for (record in dto.weather) {
                    val epochSec = runCatching { OffsetDateTime.parse(record.timestamp).toEpochSecond() }
                        .getOrNull() ?: continue
                    val temp = record.temperature ?: continue
                    if (!temp.isFinite()) continue

                    add(
                        RawHourlyPoint(
                            epochSec = epochSec,
                            condition = mapCondition(record.condition, record.icon, record.cloudCover),
                            isDay = parseIsDay(record.icon),
                            temperatureC = temp,
                            apparentTemperatureC = MeteorologyMath.apparentTemperatureC(
                                temperatureC = temp,
                                relativeHumidityPercent = record.relativeHumidity,
                                windSpeedKmh = record.windSpeed,
                            ),
                            precipitationProbabilityPercent =
                                record.precipitationProbability ?: record.precipitationProbability6h,
                            precipitationMm = record.precipitation,
                            windSpeedKmh = record.windSpeed,
                            windGustKmh = record.windGustSpeed,
                            windDirectionDeg = record.windDirection,
                            surfacePressureHpa = record.pressureMsl,
                            relativeHumidityPercent = record.relativeHumidity,
                            dewPointC = record.dewPoint,
                            visibilityMeters = record.visibility,
                            cloudCoverPercent = record.cloudCover,
                        ),
                    )
                }
            }

            val daily = HourlyToDailyAggregator.aggregate(hourly, timezoneId)
            val current = mapCurrentWeather(currentDto, fetchedAtEpochSec)

            return ProviderForecast(
                providerId = WeatherProviderId.BRIGHT_SKY_DWD,
                timezoneId = timezoneId,
                utcOffsetSeconds = null,
                fetchedAtEpochSec = fetchedAtEpochSec,
                current = current,
                hourly = hourly,
                daily = daily,
            )
        }

        internal fun parseIsDay(icon: String?): Boolean? = when {
            icon == null -> null
            icon.endsWith("-day") -> true
            icon.endsWith("-night") -> false
            else -> null
        }

        internal fun mapCondition(
            condition: String?,
            icon: String?,
            cloudCover: Double?,
        ): WeatherCondition = when (condition?.lowercase(Locale.US)) {
            "thunderstorm" -> WeatherCondition.THUNDERSTORM
            "hail" -> WeatherCondition.THUNDERSTORM_WITH_HAIL
            "snow" -> WeatherCondition.MODERATE_SNOW
            "sleet" -> WeatherCondition.FREEZING_RAIN
            "rain" -> WeatherCondition.MODERATE_RAIN
            "fog" -> WeatherCondition.FOG
            "dry", null -> when (icon?.lowercase(Locale.US)) {
                "clear-day", "clear-night" -> WeatherCondition.CLEAR
                "partly-cloudy-day", "partly-cloudy-night" -> WeatherCondition.PARTLY_CLOUDY
                "cloudy" -> WeatherCondition.OVERCAST
                "fog" -> WeatherCondition.FOG
                "rain" -> WeatherCondition.MODERATE_RAIN
                "sleet" -> WeatherCondition.FREEZING_RAIN
                "snow" -> WeatherCondition.MODERATE_SNOW
                "hail" -> WeatherCondition.THUNDERSTORM_WITH_HAIL
                "thunderstorm" -> WeatherCondition.THUNDERSTORM
                else -> when {
                    cloudCover == null -> WeatherCondition.UNKNOWN
                    cloudCover < 15.0 -> WeatherCondition.CLEAR
                    cloudCover < 40.0 -> WeatherCondition.MAINLY_CLEAR
                    cloudCover < 75.0 -> WeatherCondition.PARTLY_CLOUDY
                    else -> WeatherCondition.OVERCAST
                }
            }
            else -> WeatherCondition.UNKNOWN
        }
    }
}

@Serializable
internal data class BrightSkyWeatherResponseDto(
    val weather: List<BrightSkyRecordDto> = emptyList(),
)

@Serializable
internal data class BrightSkyCurrentWeatherResponseDto(
    val weather: BrightSkyCurrentRecordDto? = null,
)

@Serializable
internal data class BrightSkyCurrentRecordDto(
    val timestamp: String,
    val temperature: Double? = null,
    @SerialName("relative_humidity") val relativeHumidity: Double? = null,
    @SerialName("dew_point") val dewPoint: Double? = null,
    @SerialName("precipitation_10") val precipitation10: Double? = null,
    @SerialName("precipitation_30") val precipitation30: Double? = null,
    @SerialName("precipitation_60") val precipitation60: Double? = null,
    @SerialName("wind_speed_10") val windSpeed10: Double? = null,
    @SerialName("wind_speed_30") val windSpeed30: Double? = null,
    @SerialName("wind_speed_60") val windSpeed60: Double? = null,
    @SerialName("wind_gust_speed_10") val windGustSpeed10: Double? = null,
    @SerialName("wind_gust_speed_30") val windGustSpeed30: Double? = null,
    @SerialName("wind_gust_speed_60") val windGustSpeed60: Double? = null,
    @SerialName("wind_direction_10") val windDirection10: Double? = null,
    @SerialName("wind_direction_30") val windDirection30: Double? = null,
    @SerialName("wind_direction_60") val windDirection60: Double? = null,
    @SerialName("pressure_msl") val pressureMsl: Double? = null,
    @SerialName("cloud_cover") val cloudCover: Double? = null,
    val visibility: Double? = null,
    val condition: String? = null,
    val icon: String? = null,
)

@Serializable
internal data class BrightSkyRecordDto(
    val timestamp: String,
    val temperature: Double? = null,
    @SerialName("relative_humidity") val relativeHumidity: Double? = null,
    @SerialName("dew_point") val dewPoint: Double? = null,
    val precipitation: Double? = null,
    @SerialName("precipitation_probability") val precipitationProbability: Double? = null,
    @SerialName("precipitation_probability_6h") val precipitationProbability6h: Double? = null,
    @SerialName("wind_speed") val windSpeed: Double? = null,
    @SerialName("wind_gust_speed") val windGustSpeed: Double? = null,
    @SerialName("wind_direction") val windDirection: Double? = null,
    @SerialName("pressure_msl") val pressureMsl: Double? = null,
    @SerialName("cloud_cover") val cloudCover: Double? = null,
    val visibility: Double? = null,
    val condition: String? = null,
    val icon: String? = null,
)
