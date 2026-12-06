package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.network.HttpStatusException
import com.vortessence.weather.core.network.NetworkClient
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs

/**
 * Multi-model client for the Open-Meteo Forecast API.
 *
 * Key properties:
 * - Batches all enabled Open-Meteo models into a single HTTPS request via `&models=a,b,c`.
 * - Requests `pressure_msl` (sea-level pressure) so values match Bright Sky, MET Norway, and SMHI.
 * - Uses `ecmwf_ifs` (9 km HRES, open CC-BY 4.0 since Oct 2025) instead of delayed 0.25° `ecmwf_ifs025`.
 * - Omits `&current=` on multi-model batch requests because Open-Meteo returns only one unsuffixed
 *   `current` block per request; each model instead contributes its own nearest hourly point to the
 *   current-conditions ensemble, preserving genuine inter-model spread and saving API call weight.
 */
class OpenMeteoProvider(
    private val networkClient: NetworkClient,
) : WeatherProvider {

    override val supportedProviders: Set<WeatherProviderId> = setOf(
        WeatherProviderId.OPEN_METEO_AUTO,
        WeatherProviderId.OPEN_METEO_ECMWF,
        WeatherProviderId.OPEN_METEO_UKMO,
        WeatherProviderId.OPEN_METEO_DWD_ICON,
        WeatherProviderId.OPEN_METEO_GFS,
        WeatherProviderId.OPEN_METEO_GEM,
        WeatherProviderId.OPEN_METEO_METEOFRANCE,
        WeatherProviderId.OPEN_METEO_ECMWF_AIFS,
        WeatherProviderId.OPEN_METEO_NOAA_AIGFS,
        WeatherProviderId.OPEN_METEO_METEOSWISS,
        WeatherProviderId.OPEN_METEO_KNMI_HARMONIE,
        WeatherProviderId.OPEN_METEO_JMA,
    )

    override fun supportsLocation(providerId: WeatherProviderId, place: WeatherPlace): Boolean =
        isSupportedLocation(providerId, place)

    override suspend fun fetchForecast(
        providerId: WeatherProviderId,
        place: WeatherPlace,
    ): ProviderForecast {
        val url = buildForecastUrl(providerId, place.latitude, place.longitude)
        val body = networkClient.getString(url)
        val root = networkClient.json.parseToJsonElement(body).jsonObject
        val now = Instant.now().epochSecond
        return mapBatchResponse(listOf(providerId), root, now).firstOrNull()
            ?: error("Open-Meteo returned no data for ${providerId.id} at ${place.latitude},${place.longitude}")
    }

    override suspend fun fetchForecasts(
        providerIds: List<WeatherProviderId>,
        place: WeatherPlace,
    ): ProviderBatchResult {
        val distinctIds = providerIds.distinct().filter { it in supportedProviders }
        if (distinctIds.isEmpty()) return ProviderBatchResult(emptyList(), failedCount = 0)

        return try {
            val url = buildBatchForecastUrl(distinctIds, place.latitude, place.longitude)
            val body = networkClient.getString(url)
            val root = networkClient.json.parseToJsonElement(body).jsonObject
            val forecasts = mapBatchResponse(distinctIds, root, Instant.now().epochSecond)
            ProviderBatchResult(forecasts = forecasts, failedCount = 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpStatusException) {
            // A regional model sitting just outside a rotated Open-Meteo grid can return HTTP 400
            // when requested alone (or in an all-regional batch). Retry with global models if any.
            if (e.code == 400) {
                val globalOnly = distinctIds.filterNot { it in REGIONAL_MODELS }
                if (globalOnly.isEmpty()) {
                    return ProviderBatchResult(emptyList(), failedCount = 0)
                }
                if (globalOnly.size < distinctIds.size) {
                    return try {
                        val retryUrl = buildBatchForecastUrl(globalOnly, place.latitude, place.longitude)
                        val retryBody = networkClient.getString(retryUrl)
                        val retryRoot = networkClient.json.parseToJsonElement(retryBody).jsonObject
                        val forecasts = mapBatchResponse(globalOnly, retryRoot, Instant.now().epochSecond)
                        ProviderBatchResult(forecasts = forecasts, failedCount = 0)
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        ProviderBatchResult(emptyList(), failedCount = globalOnly.size)
                    }
                }
            }
            ProviderBatchResult(emptyList(), failedCount = distinctIds.size)
        } catch (_: Exception) {
            ProviderBatchResult(emptyList(), failedCount = distinctIds.size)
        }
    }

    companion object {
        private const val BASE_URL = "https://api.open-meteo.com/v1/forecast"
        private const val CURRENT_FIELDS =
            "temperature_2m,relative_humidity_2m,apparent_temperature,is_day,precipitation,weather_code,cloud_cover,pressure_msl,wind_speed_10m,wind_direction_10m,wind_gusts_10m"
        private const val HOURLY_FIELDS =
            "temperature_2m,relative_humidity_2m,dew_point_2m,apparent_temperature,precipitation_probability,precipitation,rain,snowfall,weather_code,pressure_msl,cloud_cover,visibility,wind_speed_10m,wind_direction_10m,wind_gusts_10m,uv_index,is_day"
        private const val DAILY_FIELDS =
            "weather_code,temperature_2m_max,temperature_2m_min,apparent_temperature_max,apparent_temperature_min,sunrise,sunset,daylight_duration,uv_index_max,precipitation_sum,precipitation_probability_max,wind_speed_10m_max,wind_gusts_10m_max,wind_direction_10m_dominant"

        internal val REGIONAL_MODELS: Set<WeatherProviderId> = setOf(
            WeatherProviderId.OPEN_METEO_METEOSWISS,
            WeatherProviderId.OPEN_METEO_KNMI_HARMONIE,
            WeatherProviderId.OPEN_METEO_JMA,
        )

        internal fun apiModelKey(providerId: WeatherProviderId): String = when (providerId) {
            WeatherProviderId.OPEN_METEO_AUTO -> "best_match"
            WeatherProviderId.OPEN_METEO_ECMWF -> "ecmwf_ifs"
            WeatherProviderId.OPEN_METEO_UKMO -> "ukmo_seamless"
            WeatherProviderId.OPEN_METEO_DWD_ICON -> "icon_seamless"
            WeatherProviderId.OPEN_METEO_GFS -> "gfs_seamless"
            WeatherProviderId.OPEN_METEO_GEM -> "gem_seamless"
            WeatherProviderId.OPEN_METEO_METEOFRANCE -> "meteofrance_seamless"
            WeatherProviderId.OPEN_METEO_ECMWF_AIFS -> "ecmwf_aifs025_single"
            WeatherProviderId.OPEN_METEO_NOAA_AIGFS -> "ncep_aigfs025"
            WeatherProviderId.OPEN_METEO_METEOSWISS -> "meteoswiss_icon_seamless"
            WeatherProviderId.OPEN_METEO_KNMI_HARMONIE -> "knmi_harmonie_arome_europe"
            WeatherProviderId.OPEN_METEO_JMA -> "jma_msm"
            else -> "best_match"
        }

        fun isSupportedLocation(providerId: WeatherProviderId, place: WeatherPlace): Boolean {
            val cc = place.countryCode?.uppercase(Locale.US)
            return when (providerId) {
                // MeteoSwiss ICON-CH1/CH2 rotated Alpine domain (~43–50°N, 2–17°E)
                WeatherProviderId.OPEN_METEO_METEOSWISS ->
                    cc in setOf("CH", "LI", "AT") ||
                        (place.latitude in 43.2..49.8 && place.longitude in 2.5..16.5)

                // KNMI HARMONIE-AROME Europe 5.5 km domain (~43.5–64°N, 10°W–22°E)
                WeatherProviderId.OPEN_METEO_KNMI_HARMONIE ->
                    cc in setOf("NL", "BE", "LU", "DK", "GB", "IE", "DE") ||
                        (place.latitude in 44.0..63.5 && place.longitude in -9.5..21.5)

                // JMA MSM 5 km mesoscale domain (Japan & Korea)
                WeatherProviderId.OPEN_METEO_JMA ->
                    cc in setOf("JP", "KR") ||
                        (place.latitude in 23.0..47.0 && place.longitude in 121.0..149.0)

                else -> true
            }
        }

        internal fun buildForecastUrl(
            providerId: WeatherProviderId,
            latitude: Double,
            longitude: Double,
        ): String = buildBatchForecastUrl(listOf(providerId), latitude, longitude)

        internal fun buildBatchForecastUrl(
            providerIds: List<WeatherProviderId>,
            latitude: Double,
            longitude: Double,
        ): String {
            require(providerIds.isNotEmpty()) { "At least one Open-Meteo provider is required." }
            val lat = String.format(Locale.US, "%.4f", latitude)
            val lon = String.format(Locale.US, "%.4f", longitude)
            val isSingle = providerIds.size == 1
            val currentParam = if (isSingle) "&current=$CURRENT_FIELDS" else ""
            val modelParam = when {
                isSingle && providerIds.first() == WeatherProviderId.OPEN_METEO_AUTO -> ""
                else -> "&models=" + providerIds.joinToString(",") { apiModelKey(it) }
            }
            return "$BASE_URL?latitude=$lat&longitude=$lon" +
                currentParam +
                "&hourly=$HOURLY_FIELDS" +
                "&daily=$DAILY_FIELDS" +
                "&timeformat=unixtime&timezone=auto&forecast_days=10&forecast_hours=72&past_hours=3" +
                modelParam
        }

        internal fun mapResponse(
            providerId: WeatherProviderId,
            root: JsonObject,
            fetchedAtEpochSec: Long,
        ): ProviderForecast = mapBatchResponse(listOf(providerId), root, fetchedAtEpochSec).first()

        internal fun mapBatchResponse(
            requestedProviders: List<WeatherProviderId>,
            root: JsonObject,
            fetchedAtEpochSec: Long,
        ): List<ProviderForecast> {
            val distinct = requestedProviders.distinct()
            if (distinct.isEmpty()) return emptyList()

            val timezoneId = root.stringOrNull("timezone") ?: "UTC"
            val utcOffsetSeconds = root.intOrNull("utc_offset_seconds")
            val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
            val currentObj = root["current"] as? JsonObject
            val hourlyObj = root["hourly"] as? JsonObject
            val dailyObj = root["daily"] as? JsonObject

            val hasSuffixedHourly = hourlyObj?.keys?.any { it.startsWith("temperature_2m_") } == true
            val hasSuffixedDaily = dailyObj?.keys?.any { it.startsWith("temperature_2m_max_") } == true
            val isBareSingleResponse = !hasSuffixedHourly && !hasSuffixedDaily

            // When multiple models are requested and Open-Meteo drops all out-of-coverage regional
            // models leaving exactly one model, Open-Meteo returns unsuffixed (bare) variable keys.
            // Assign bare keys only if the surviving provider is unambiguous.
            val bareOwner: WeatherProviderId? = if (isBareSingleResponse) {
                when {
                    distinct.size == 1 -> distinct.first()
                    else -> distinct.filterNot { it in REGIONAL_MODELS }.singleOrNull()
                }
            } else {
                null
            }

            return buildList {
                for (providerId in distinct) {
                    val modelKey = apiModelKey(providerId)
                    val useBare = (bareOwner == providerId)
                    val suffix = if (useBare) "" else "_$modelKey"

                    val hourlyPoints = parseHourly(hourlyObj, suffix)
                    val dailyPoints = parseDaily(dailyObj, suffix, zone)
                        .ifEmpty { HourlyToDailyAggregator.aggregate(hourlyPoints, timezoneId) }

                    // Only attach unsuffixed `current` for single-model responses; never clone one
                    // model's `current` snapshot onto sibling models in a batch.
                    val currentWeather = parseCurrent(
                        currentObj = currentObj,
                        suffix = suffix,
                        allowBareCurrent = useBare && distinct.size == 1,
                        hourlyPoints = hourlyPoints,
                        fetchedAtEpochSec = fetchedAtEpochSec,
                    )

                    if (hourlyPoints.isEmpty() && dailyPoints.isEmpty() && currentWeather == null) {
                        continue
                    }

                    add(
                        ProviderForecast(
                            providerId = providerId,
                            timezoneId = timezoneId,
                            utcOffsetSeconds = utcOffsetSeconds,
                            fetchedAtEpochSec = fetchedAtEpochSec,
                            current = currentWeather,
                            hourly = hourlyPoints,
                            daily = dailyPoints,
                        ),
                    )
                }
            }
        }

        private fun parseHourly(
            h: JsonObject?,
            suffix: String,
        ): List<RawHourlyPoint> {
            if (h == null) return emptyList()
            val times = h.longList("time") ?: return emptyList()
            val temps = h.doubleList("temperature_2m$suffix") ?: return emptyList()

            val weatherCodes = h.intList("weather_code$suffix")
            val isDays = h.intList("is_day$suffix") ?: h.intList("is_day")
            val apparent = h.doubleList("apparent_temperature$suffix")
            val precipProb = h.doubleList("precipitation_probability$suffix")
            val precip = h.doubleList("precipitation$suffix")
            val rain = h.doubleList("rain$suffix")
            val snow = h.doubleList("snowfall$suffix")
            val windSpeed = h.doubleList("wind_speed_10m$suffix")
            val windGust = h.doubleList("wind_gusts_10m$suffix")
            val windDir = h.doubleList("wind_direction_10m$suffix")
            val pressureMsl = h.doubleList("pressure_msl$suffix")
            val humidity = h.doubleList("relative_humidity_2m$suffix")
            val dewPoint = h.doubleList("dew_point_2m$suffix")
            val uv = h.doubleList("uv_index$suffix")
            val visibility = h.doubleList("visibility$suffix")
            val cloud = h.doubleList("cloud_cover$suffix")

            return buildList(times.size) {
                for (i in times.indices) {
                    val temp = temps.getOrNull(i) ?: continue
                    if (!temp.isFinite()) continue
                    val epoch = times[i] ?: continue
                    add(
                        RawHourlyPoint(
                            epochSec = epoch,
                            condition = WeatherCondition.fromWmoCode(weatherCodes?.getOrNull(i)),
                            isDay = isDays?.getOrNull(i)?.let { it != 0 },
                            temperatureC = temp,
                            apparentTemperatureC = apparent?.getOrNull(i),
                            precipitationProbabilityPercent = precipProb?.getOrNull(i),
                            precipitationMm = precip?.getOrNull(i),
                            rainMm = rain?.getOrNull(i),
                            snowCm = snow?.getOrNull(i),
                            windSpeedKmh = windSpeed?.getOrNull(i),
                            windGustKmh = windGust?.getOrNull(i),
                            windDirectionDeg = windDir?.getOrNull(i),
                            surfacePressureHpa = pressureMsl?.getOrNull(i),
                            relativeHumidityPercent = humidity?.getOrNull(i),
                            dewPointC = dewPoint?.getOrNull(i),
                            uvIndex = uv?.getOrNull(i),
                            visibilityMeters = visibility?.getOrNull(i),
                            cloudCoverPercent = cloud?.getOrNull(i),
                        ),
                    )
                }
            }
        }

        private fun parseCurrent(
            currentObj: JsonObject?,
            suffix: String,
            allowBareCurrent: Boolean,
            hourlyPoints: List<RawHourlyPoint>,
            fetchedAtEpochSec: Long,
        ): RawCurrentWeather? {
            if (currentObj == null) return null
            val keySuffix = when {
                suffix.isNotEmpty() && currentObj.containsKey("temperature_2m$suffix") -> suffix
                allowBareCurrent -> ""
                else -> return null
            }
            val temp = currentObj.doubleOrNull("temperature_2m$keySuffix") ?: return null
            if (!temp.isFinite()) return null
            val ts = currentObj.longOrNull("time") ?: fetchedAtEpochSec
            val matchingHour = hourlyPoints.minByOrNull { abs(it.epochSec - ts) }
            return RawCurrentWeather(
                epochSec = ts,
                condition = WeatherCondition.fromWmoCode(currentObj.intOrNull("weather_code$keySuffix")),
                isDay = (currentObj.intOrNull("is_day$keySuffix") ?: currentObj.intOrNull("is_day"))
                    ?.let { it != 0 } ?: matchingHour?.isDay,
                temperatureC = temp,
                apparentTemperatureC = currentObj.doubleOrNull("apparent_temperature$keySuffix")
                    ?: matchingHour?.apparentTemperatureC,
                relativeHumidityPercent = currentObj.doubleOrNull("relative_humidity_2m$keySuffix")
                    ?: matchingHour?.relativeHumidityPercent,
                dewPointC = matchingHour?.dewPointC,
                windSpeedKmh = currentObj.doubleOrNull("wind_speed_10m$keySuffix")
                    ?: matchingHour?.windSpeedKmh,
                windGustKmh = currentObj.doubleOrNull("wind_gusts_10m$keySuffix")
                    ?: matchingHour?.windGustKmh,
                windDirectionDeg = currentObj.doubleOrNull("wind_direction_10m$keySuffix")
                    ?: matchingHour?.windDirectionDeg,
                surfacePressureHpa = currentObj.doubleOrNull("pressure_msl$keySuffix")
                    ?: matchingHour?.surfacePressureHpa,
                visibilityMeters = matchingHour?.visibilityMeters,
                uvIndex = matchingHour?.uvIndex,
                cloudCoverPercent = currentObj.doubleOrNull("cloud_cover$keySuffix")
                    ?: matchingHour?.cloudCoverPercent,
                precipitationMm = currentObj.doubleOrNull("precipitation$keySuffix")
                    ?: matchingHour?.precipitationMm,
            )
        }

        private fun parseDaily(
            d: JsonObject?,
            suffix: String,
            zone: ZoneId,
        ): List<RawDailyPoint> {
            if (d == null) return emptyList()
            val times = d.longList("time") ?: return emptyList()
            val tMins = d.doubleList("temperature_2m_min$suffix") ?: return emptyList()
            val tMaxs = d.doubleList("temperature_2m_max$suffix") ?: return emptyList()

            val weatherCodes = d.intList("weather_code$suffix")
            val appMin = d.doubleList("apparent_temperature_min$suffix")
            val appMax = d.doubleList("apparent_temperature_max$suffix")
            val precipProbMax = d.doubleList("precipitation_probability_max$suffix")
            val precipSum = d.doubleList("precipitation_sum$suffix")
            val windMax = d.doubleList("wind_speed_10m_max$suffix")
            val gustMax = d.doubleList("wind_gusts_10m_max$suffix")
            val windDir = d.doubleList("wind_direction_10m_dominant$suffix")
            val uvMax = d.doubleList("uv_index_max$suffix")
            val sunrise = d.longList("sunrise$suffix") ?: d.longList("sunrise")
            val sunset = d.longList("sunset$suffix") ?: d.longList("sunset")
            val daylight = d.doubleList("daylight_duration$suffix") ?: d.doubleList("daylight_duration")

            return buildList(times.size) {
                for (i in times.indices) {
                    val tMin = tMins.getOrNull(i) ?: continue
                    val tMax = tMaxs.getOrNull(i) ?: continue
                    if (!tMin.isFinite() || !tMax.isFinite()) continue
                    val epoch = times[i] ?: continue
                    val localDateIso = Instant.ofEpochSecond(epoch).atZone(zone).toLocalDate().toString()
                    add(
                        RawDailyPoint(
                            localDateIso = localDateIso,
                            epochSec = epoch,
                            condition = WeatherCondition.fromWmoCode(weatherCodes?.getOrNull(i)),
                            temperatureMinC = tMin,
                            temperatureMaxC = tMax,
                            apparentTemperatureMinC = appMin?.getOrNull(i),
                            apparentTemperatureMaxC = appMax?.getOrNull(i),
                            precipitationProbabilityMaxPercent = precipProbMax?.getOrNull(i),
                            precipitationSumMm = precipSum?.getOrNull(i),
                            windSpeedMaxKmh = windMax?.getOrNull(i),
                            windGustMaxKmh = gustMax?.getOrNull(i),
                            windDirectionDominantDeg = windDir?.getOrNull(i),
                            uvIndexMax = uvMax?.getOrNull(i),
                            sunriseEpochSec = sunrise?.getOrNull(i),
                            sunsetEpochSec = sunset?.getOrNull(i),
                            daylightDurationSec = daylight?.getOrNull(i)?.toLong(),
                        ),
                    )
                }
            }
        }

        private fun JsonElement.asPrimitiveOrNull(): JsonPrimitive? =
            if (this is JsonNull) null else this as? JsonPrimitive

        private fun JsonObject.stringOrNull(key: String): String? =
            this[key]?.asPrimitiveOrNull()?.takeIf { it.isString }?.content

        private fun JsonObject.intOrNull(key: String): Int? =
            this[key]?.asPrimitiveOrNull()?.intOrNull

        private fun JsonObject.longOrNull(key: String): Long? =
            this[key]?.asPrimitiveOrNull()?.longOrNull

        private fun JsonObject.doubleOrNull(key: String): Double? =
            this[key]?.asPrimitiveOrNull()?.doubleOrNull?.takeIf { it.isFinite() }

        private fun JsonObject.doubleList(key: String): List<Double?>? {
            val arr = this[key] as? JsonArray ?: return null
            return arr.map { it.asPrimitiveOrNull()?.doubleOrNull?.takeIf(Double::isFinite) }
        }

        private fun JsonObject.intList(key: String): List<Int?>? {
            val arr = this[key] as? JsonArray ?: return null
            return arr.map { it.asPrimitiveOrNull()?.intOrNull }
        }

        private fun JsonObject.longList(key: String): List<Long?>? {
            val arr = this[key] as? JsonArray ?: return null
            return arr.map { it.asPrimitiveOrNull()?.longOrNull }
        }
    }
}
