package com.vortessence.weather.data.geocoding

import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.network.NetworkClient
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.util.Locale

class OpenMeteoGeocodingClient(
    private val networkClient: NetworkClient,
) {

    suspend fun search(
        query: String,
        limit: Int = 12,
        language: String = Locale.getDefault().language.ifBlank { "en" },
    ): List<WeatherPlace> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()

        val encoded = encodeQueryComponent(trimmed)
        val url = "$BASE_URL?name=$encoded&count=$limit&language=$language&format=json"
        val body = networkClient.getString(url)
        val dto = networkClient.json.decodeFromString<GeocodingResponseDto>(body)
        return mapResults(dto)
    }

    companion object {
        private const val BASE_URL = "https://geocoding-api.open-meteo.com/v1/search"

        internal fun mapResults(dto: GeocodingResponseDto): List<WeatherPlace> =
            dto.results.orEmpty().map { item ->
                WeatherPlace(
                    id = "om_${item.id}",
                    name = item.name,
                    adminRegion = item.admin1,
                    country = item.country,
                    countryCode = item.countryCode,
                    latitude = item.latitude,
                    longitude = item.longitude,
                    timezoneId = item.timezone ?: "UTC",
                )
            }

        /**
         * Pure RFC-3986 UTF-8 percent-encoder safe for API 30+ and JVM unit tests.
         */
        internal fun encodeQueryComponent(value: String): String {
            val bytes = value.encodeToByteArray()
            val out = StringBuilder(bytes.size * 2)
            for (b in bytes) {
                val c = b.toInt() and 0xFF
                val isUnreserved = (c in 'A'.code..'Z'.code) ||
                    (c in 'a'.code..'z'.code) ||
                    (c in '0'.code..'9'.code) ||
                    c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
                if (isUnreserved) {
                    out.append(c.toChar())
                } else {
                    out.append('%')
                    out.append(HEX_CHARS[c ushr 4])
                    out.append(HEX_CHARS[c and 0x0F])
                }
            }
            return out.toString()
        }

        private const val HEX_CHARS = "0123456789ABCDEF"
    }
}

@Serializable
internal data class GeocodingResponseDto(
    val results: List<GeocodingResultDto>? = null,
)

@Serializable
internal data class GeocodingResultDto(
    val id: Long,
    val name: String,
    val latitude: Double,
    val longitude: Double,
    val timezone: String? = null,
    @SerialName("country_code") val countryCode: String? = null,
    val country: String? = null,
    val admin1: String? = null,
)
