package com.vortessence.weather.data.airquality

import com.vortessence.weather.core.model.AirQualityData
import com.vortessence.weather.core.model.HourlyPollutantPoint
import com.vortessence.weather.core.model.PollenData
import com.vortessence.weather.core.model.TimestampValue
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.network.NetworkClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.time.Instant
import java.util.Locale

data class AirQualityBundle(
    val airQuality: AirQualityData?,
    val pollen: PollenData?,
)

class OpenMeteoAirQualityClient(
    private val networkClient: NetworkClient,
) {

    suspend fun fetch(place: WeatherPlace): AirQualityBundle {
        val lat = String.format(Locale.US, "%.4f", place.latitude)
        val lon = String.format(Locale.US, "%.4f", place.longitude)
        val url = "$BASE_URL?latitude=$lat&longitude=$lon" +
            "&current=$CURRENT_FIELDS" +
            "&hourly=$HOURLY_FIELDS" +
            "&timeformat=unixtime&timezone=auto&forecast_days=2"
        val body = networkClient.getString(url)
        val dto = networkClient.json.decodeFromString<OpenMeteoAqiResponseDto>(body)
        return mapResponse(dto, Instant.now().epochSecond)
    }

    companion object {
        private const val BASE_URL = "https://air-quality-api.open-meteo.com/v1/air-quality"
        private const val CURRENT_FIELDS =
            "european_aqi,us_aqi,pm10,pm2_5,carbon_monoxide,nitrogen_dioxide,sulphur_dioxide,ozone," +
                "alder_pollen,birch_pollen,grass_pollen,mugwort_pollen,olive_pollen,ragweed_pollen"
        private const val HOURLY_FIELDS =
            "european_aqi,us_aqi,pm10,pm2_5,carbon_monoxide,nitrogen_dioxide,sulphur_dioxide,ozone"

        internal fun mapResponse(
            dto: OpenMeteoAqiResponseDto,
            fetchedAtEpochSec: Long,
        ): AirQualityBundle {
            val c = dto.current
            val hourlyEuAqi = buildList {
                val h = dto.hourly ?: return@buildList
                val times = h.time.orEmpty()
                val values = h.europeanAqi.orEmpty()
                for (i in times.indices) {
                    val value = values.getOrNull(i) ?: continue
                    if (value.isFinite()) {
                        add(TimestampValue(epochSec = times[i], value = value))
                    }
                }
            }
            val hourlyUsAqi = buildList {
                val h = dto.hourly ?: return@buildList
                val times = h.time.orEmpty()
                val values = h.usAqi.orEmpty()
                for (i in times.indices) {
                    val value = values.getOrNull(i) ?: continue
                    if (value.isFinite()) {
                        add(TimestampValue(epochSec = times[i], value = value))
                    }
                }
            }
            val hourlyPollutants = buildList {
                val h = dto.hourly ?: return@buildList
                val times = h.time.orEmpty()
                val pm25List = h.pm25.orEmpty()
                val pm10List = h.pm10.orEmpty()
                val no2List = h.nitrogenDioxide.orEmpty()
                val o3List = h.ozone.orEmpty()
                val so2List = h.sulphurDioxide.orEmpty()
                val coList = h.carbonMonoxide.orEmpty()
                for (i in times.indices) {
                    val pm25 = pm25List.getOrNull(i)?.takeIf { it.isFinite() }
                    val pm10 = pm10List.getOrNull(i)?.takeIf { it.isFinite() }
                    val no2 = no2List.getOrNull(i)?.takeIf { it.isFinite() }
                    val o3 = o3List.getOrNull(i)?.takeIf { it.isFinite() }
                    val so2 = so2List.getOrNull(i)?.takeIf { it.isFinite() }
                    val co = coList.getOrNull(i)?.takeIf { it.isFinite() }
                    if ((pm25 != null) || (pm10 != null) || (no2 != null) || (o3 != null) || (so2 != null) || (co != null)) {
                        add(
                            HourlyPollutantPoint(
                                epochSec = times[i],
                                pm25 = pm25,
                                pm10 = pm10,
                                nitrogenDioxide = no2,
                                ozone = o3,
                                sulphurDioxide = so2,
                                carbonMonoxide = co,
                            ),
                        )
                    }
                }
            }

            val aqi = if (c != null && (c.europeanAqi != null || c.usAqi != null || c.pm25 != null || c.pm10 != null)) {
                AirQualityData(
                    fetchedAtEpochSec = c.time ?: fetchedAtEpochSec,
                    europeanAqi = c.europeanAqi?.toInt(),
                    usAqi = c.usAqi?.toInt(),
                    pm25 = c.pm25,
                    pm10 = c.pm10,
                    nitrogenDioxide = c.nitrogenDioxide,
                    ozone = c.ozone,
                    sulphurDioxide = c.sulphurDioxide,
                    carbonMonoxide = c.carbonMonoxide,
                    hourlyEuropeanAqi = hourlyEuAqi,
                    hourlyUsAqi = hourlyUsAqi,
                    hourlyPollutants = hourlyPollutants,
                    sourceName = "Open-Meteo",
                )
            } else {
                null
            }

            val pollen = c?.let {
                PollenData(
                    fetchedAtEpochSec = it.time ?: fetchedAtEpochSec,
                    alder = it.alderPollen,
                    birch = it.birchPollen,
                    grass = it.grassPollen,
                    mugwort = it.mugwortPollen,
                    olive = it.olivePollen,
                    ragweed = it.ragweedPollen,
                    sourceName = "Open-Meteo",
                ).takeIf { p -> p.hasAnyMeasurement }
            }

            return AirQualityBundle(airQuality = aqi, pollen = pollen)
        }
    }
}

@Serializable
internal data class OpenMeteoAqiResponseDto(
    val current: OpenMeteoAqiCurrentDto? = null,
    val hourly: OpenMeteoAqiHourlyDto? = null,
)

@Serializable
internal data class OpenMeteoAqiCurrentDto(
    val time: Long? = null,
    @SerialName("european_aqi") val europeanAqi: Double? = null,
    @SerialName("us_aqi") val usAqi: Double? = null,
    @SerialName("pm10") val pm10: Double? = null,
    @SerialName("pm2_5") val pm25: Double? = null,
    @SerialName("carbon_monoxide") val carbonMonoxide: Double? = null,
    @SerialName("nitrogen_dioxide") val nitrogenDioxide: Double? = null,
    @SerialName("sulphur_dioxide") val sulphurDioxide: Double? = null,
    val ozone: Double? = null,
    @SerialName("alder_pollen") val alderPollen: Double? = null,
    @SerialName("birch_pollen") val birchPollen: Double? = null,
    @SerialName("grass_pollen") val grassPollen: Double? = null,
    @SerialName("mugwort_pollen") val mugwortPollen: Double? = null,
    @SerialName("olive_pollen") val olivePollen: Double? = null,
    @SerialName("ragweed_pollen") val ragweedPollen: Double? = null,
)

@Serializable
internal data class OpenMeteoAqiHourlyDto(
    val time: List<Long>? = null,
    @SerialName("european_aqi") val europeanAqi: List<Double?>? = null,
    @SerialName("us_aqi") val usAqi: List<Double?>? = null,
    @SerialName("pm10") val pm10: List<Double?>? = null,
    @SerialName("pm2_5") val pm25: List<Double?>? = null,
    @SerialName("carbon_monoxide") val carbonMonoxide: List<Double?>? = null,
    @SerialName("nitrogen_dioxide") val nitrogenDioxide: List<Double?>? = null,
    @SerialName("sulphur_dioxide") val sulphurDioxide: List<Double?>? = null,
    val ozone: List<Double?>? = null,
)
