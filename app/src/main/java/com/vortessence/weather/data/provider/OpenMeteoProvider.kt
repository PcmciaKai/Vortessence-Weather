package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.network.NetworkClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

class OpenMeteoProvider(
    private val networkClient: NetworkClient,
) : WeatherProvider {

    override val supportedProviders: Set<WeatherProviderId> = setOf(
        WeatherProviderId.OPEN_METEO_AUTO,
        WeatherProviderId.OPEN_METEO_DWD_ICON,
        WeatherProviderId.OPEN_METEO_ECMWF,
        WeatherProviderId.OPEN_METEO_GFS,
        WeatherProviderId.OPEN_METEO_METEOFRANCE,
    )

    override suspend fun fetchForecast(
        providerId: WeatherProviderId,
        place: WeatherPlace,
    ): ProviderForecast {
        val url = buildForecastUrl(providerId, place.latitude, place.longitude)
        val body = networkClient.getString(url)
        val dto = networkClient.json.decodeFromString<OpenMeteoResponseDto>(body)
        return mapResponse(providerId, dto, Instant.now().epochSecond)
    }

    companion object {
        private const val BASE_URL = "https://api.open-meteo.com/v1/forecast"
        private const val CURRENT_FIELDS =
            "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,cloud_cover,surface_pressure,wind_speed_10m,wind_direction_10m,wind_gusts_10m"
        private const val HOURLY_FIELDS =
            "temperature_2m,relative_humidity_2m,dew_point_2m,apparent_temperature,precipitation_probability,precipitation,rain,snowfall,weather_code,surface_pressure,cloud_cover,visibility,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,is_day"
        private const val DAILY_FIELDS =
            "weather_code,temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min,sunrise,sunset,daylight_duration,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant"

        internal fun buildForecastUrl(
            providerId: WeatherProviderId,
            latitude: Double,
            longitude: Double,
        ): String {
            val lat = String.format(Locale.US, "%.4f", latitude)
            val lon = String.format(Locale.US, "%.4f", longitude)
            val modelParam = when (providerId) {
                WeatherProviderId.OPEN_METEO_AUTO -> ""
                WeatherProviderId.OPEN_METEO_DWD_ICON -> "&models=icon_seamless"
                WeatherProviderId.OPEN_METEO_ECMWF -> "&models=ecmwf_ifs025"
                WeatherProviderId.OPEN_METEO_GFS -> "&models=gfs_seamless"
                WeatherProviderId.OPEN_METEO_METEOFRANCE -> "&models=meteofrance_seamless"
                else -> ""
            }
            return "$BASE_URL?latitude=$lat&longitude=$lon" +
                "&current=$CURRENT_FIELDS" +
                "&hourly=$HOURLY_FIELDS" +
                "&daily=$DAILY_FIELDS" +
                "&timeformat=unixtime&timezone=auto&forecast_days=10&forecast_hours=72&past_hours=3" +
                modelParam
        }

        internal fun mapResponse(
            providerId: WeatherProviderId,
            dto: OpenMeteoResponseDto,
            fetchedAtEpochSec: Long,
        ): ProviderForecast {
            val timezoneId = dto.timezone ?: "UTC"
            val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))

            val hourlyPoints = buildList {
                val h = dto.hourly ?: return@buildList
                val times = h.time.orEmpty()
                for (i in times.indices) {
                    val temp = h.temperature2m?.getOrNull(i) ?: continue
                    if (!temp.isFinite()) continue
                    add(
                        RawHourlyPoint(
                            epochSec = times[i],
                            condition = WeatherCondition.fromWmoCode(h.weatherCode?.getOrNull(i)),
                            isDay = h.isDay?.getOrNull(i)?.let { it != 0 },
                            temperatureC = temp,
                            apparentTemperatureC = h.apparentTemperature?.getOrNull(i),
                            precipitationProbabilityPercent = h.precipitationProbability?.getOrNull(i),
                            precipitationMm = h.precipitation?.getOrNull(i),
                            rainMm = h.rain?.getOrNull(i),
                            snowCm = h.snowfall?.getOrNull(i),
                            windSpeedKmh = h.windSpeed10m?.getOrNull(i),
                            windGustKmh = h.windGusts10m?.getOrNull(i),
                            windDirectionDeg = h.windDirection10m?.getOrNull(i),
                            surfacePressureHpa = h.surfacePressure?.getOrNull(i),
                            relativeHumidityPercent = h.relativeHumidity2m?.getOrNull(i),
                            dewPointC = h.dewPoint2m?.getOrNull(i),
                            uvIndex = h.uvIndex?.getOrNull(i),
                            visibilityMeters = h.visibility?.getOrNull(i),
                            cloudCoverPercent = h.cloudCover?.getOrNull(i),
                        ),
                    )
                }
            }

            val currentWeather = dto.current?.let { c ->
                val temp = c.temperature2m ?: return@let null
                val ts = c.time ?: fetchedAtEpochSec
                val matchingHour = hourlyPoints.minByOrNull { abs(it.epochSec - ts) }
                RawCurrentWeather(
                    epochSec = ts,
                    condition = WeatherCondition.fromWmoCode(c.weatherCode),
                    isDay = c.isDay?.let { it != 0 } ?: matchingHour?.isDay,
                    temperatureC = temp,
                    apparentTemperatureC = c.apparentTemperature ?: matchingHour?.apparentTemperatureC,
                    relativeHumidityPercent = c.relativeHumidity2m ?: matchingHour?.relativeHumidityPercent,
                    dewPointC = matchingHour?.dewPointC,
                    windSpeedKmh = c.windSpeed10m ?: matchingHour?.windSpeedKmh,
                    windGustKmh = c.windGusts10m ?: matchingHour?.windGustKmh,
                    windDirectionDeg = c.windDirection10m ?: matchingHour?.windDirectionDeg,
                    surfacePressureHpa = c.surfacePressure ?: matchingHour?.surfacePressureHpa,
                    visibilityMeters = matchingHour?.visibilityMeters,
                    uvIndex = matchingHour?.uvIndex,
                    cloudCoverPercent = c.cloudCover ?: matchingHour?.cloudCoverPercent,
                    precipitationMm = c.precipitation ?: matchingHour?.precipitationMm,
                )
            }

            val dailyPoints = buildList {
                val d = dto.daily ?: return@buildList
                val times = d.time.orEmpty()
                for (i in times.indices) {
                    val tMin = d.temperature2mMin?.getOrNull(i) ?: continue
                    val tMax = d.temperature2mMax?.getOrNull(i) ?: continue
                    if (!tMin.isFinite() || !tMax.isFinite()) continue
                    val epoch = times[i]
                    val localDateIso = Instant.ofEpochSecond(epoch).atZone(zone).toLocalDate().toString()
                    add(
                        RawDailyPoint(
                            localDateIso = localDateIso,
                            epochSec = epoch,
                            condition = WeatherCondition.fromWmoCode(d.weatherCode?.getOrNull(i)),
                            temperatureMinC = tMin,
                            temperatureMaxC = tMax,
                            apparentTemperatureMinC = d.apparentTemperatureMin?.getOrNull(i),
                            apparentTemperatureMaxC = d.apparentTemperatureMax?.getOrNull(i),
                            precipitationProbabilityMaxPercent = d.precipitationProbabilityMax?.getOrNull(i),
                            precipitationSumMm = d.precipitationSum?.getOrNull(i),
                            windSpeedMaxKmh = d.windSpeed10mMax?.getOrNull(i),
                            windGustMaxKmh = d.windGusts10mMax?.getOrNull(i),
                            windDirectionDominantDeg = d.windDirection10mDominant?.getOrNull(i),
                            uvIndexMax = d.uvIndexMax?.getOrNull(i),
                            sunriseEpochSec = d.sunrise?.getOrNull(i),
                            sunsetEpochSec = d.sunset?.getOrNull(i),
                            daylightDurationSec = d.daylightDuration?.getOrNull(i)?.toLong(),
                        ),
                    )
                }
            }.ifEmpty { HourlyToDailyAggregator.aggregate(hourlyPoints, timezoneId) }

            return ProviderForecast(
                providerId = providerId,
                timezoneId = dto.timezone,
                utcOffsetSeconds = dto.utcOffsetSeconds,
                fetchedAtEpochSec = fetchedAtEpochSec,
                current = currentWeather,
                hourly = hourlyPoints,
                daily = dailyPoints,
            )
        }
    }
}

@Serializable
internal data class OpenMeteoResponseDto(
    val timezone: String? = null,
    @SerialName("utc_offset_seconds") val utcOffsetSeconds: Int? = null,
    val current: OpenMeteoCurrentDto? = null,
    val hourly: OpenMeteoHourlyDto? = null,
    val daily: OpenMeteoDailyDto? = null,
)

@Serializable
internal data class OpenMeteoCurrentDto(
    val time: Long? = null,
    @SerialName("temperature_2m") val temperature2m: Double? = null,
    @SerialName("relative_humidity_2m") val relativeHumidity2m: Double? = null,
    @SerialName("apparent_temperature") val apparentTemperature: Double? = null,
    @SerialName("is_day") val isDay: Int? = null,
    val precipitation: Double? = null,
    @SerialName("weather_code") val weatherCode: Int? = null,
    @SerialName("cloud_cover") val cloudCover: Double? = null,
    @SerialName("surface_pressure") val surfacePressure: Double? = null,
    @SerialName("wind_speed_10m") val windSpeed10m: Double? = null,
    @SerialName("wind_direction_10m") val windDirection10m: Double? = null,
    @SerialName("wind_gusts_10m") val windGusts10m: Double? = null,
)

@Serializable
internal data class OpenMeteoHourlyDto(
    val time: List<Long>? = null,
    @SerialName("temperature_2m") val temperature2m: List<Double?>? = null,
    @SerialName("relative_humidity_2m") val relativeHumidity2m: List<Double?>? = null,
    @SerialName("dew_point_2m") val dewPoint2m: List<Double?>? = null,
    @SerialName("apparent_temperature") val apparentTemperature: List<Double?>? = null,
    @SerialName("precipitation_probability") val precipitationProbability: List<Double?>? = null,
    val precipitation: List<Double?>? = null,
    val rain: List<Double?>? = null,
    val snowfall: List<Double?>? = null,
    @SerialName("weather_code") val weatherCode: List<Int?>? = null,
    @SerialName("surface_pressure") val surfacePressure: List<Double?>? = null,
    @SerialName("cloud_cover") val cloudCover: List<Double?>? = null,
    val visibility: List<Double?>? = null,
    @SerialName("wind_speed_10m") val windSpeed10m: List<Double?>? = null,
    @SerialName("wind_direction_10m") val windDirection10m: List<Double?>? = null,
    @SerialName("wind_gusts_10m") val windGusts10m: List<Double?>? = null,
    @SerialName("uv_index") val uvIndex: List<Double?>? = null,
    @SerialName("is_day") val isDay: List<Int?>? = null,
)

@Serializable
internal data class OpenMeteoDailyDto(
    val time: List<Long>? = null,
    @SerialName("weather_code") val weatherCode: List<Int?>? = null,
    @SerialName("temperature_2m_max") val temperature2mMax: List<Double?>? = null,
    @SerialName("temperature_2m_min") val temperature2mMin: List<Double?>? = null,
    @SerialName("apparent_temperature_max") val apparentTemperatureMax: List<Double?>? = null,
    @SerialName("apparent_temperature_min") val apparentTemperatureMin: List<Double?>? = null,
    val sunrise: List<Long?>? = null,
    val sunset: List<Long?>? = null,
    @SerialName("daylight_duration") val daylightDuration: List<Double?>? = null,
    @SerialName("uv_index_max") val uvIndexMax: List<Double?>? = null,
    @SerialName("precipitation_sum") val precipitationSum: List<Double?>? = null,
    @SerialName("precipitation_probability_max") val precipitationProbabilityMax: List<Double?>? = null,
    @SerialName("wind_speed_10m_max") val windSpeed10mMax: List<Double?>? = null,
    @SerialName("wind_gusts_10m_max") val windGusts10mMax: List<Double?>? = null,
    @SerialName("wind_direction_10m_dominant") val windDirection10mDominant: List<Double?>? = null,
)
