package com.vortessence.weather.data.radar

import com.vortessence.weather.core.network.NetworkClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.time.Instant

enum class RadarFrameKind {
    PAST,
    FORECAST,
}

data class RadarFrame(
    val epochSec: Long,
    val path: String,
    val kind: RadarFrameKind,
)

data class RadarTimeline(
    val host: String,
    val generatedEpochSec: Long,
    val frames: List<RadarFrame>,
    val latestObservedIndex: Int,
) {
    val hasForecastFrames: Boolean
        get() = frames.any { it.kind == RadarFrameKind.FORECAST }

    val latestObservedFrame: RadarFrame?
        get() = frames.getOrNull(latestObservedIndex)
}

/**
 * Fetches keyless global rain radar timelines from RainViewer (`weather-maps.json`),
 * supporting past ~2h observed radar and short-term forecast/nowcast frames when provided.
 */
class RainViewerRadarClient(
    private val networkClient: NetworkClient,
) {
    private val mutex = Mutex()
    private var cachedTimeline: RadarTimeline? = null
    private var cachedAtEpochSec: Long = 0L

    suspend fun getTimeline(forceRefresh: Boolean = false): RadarTimeline = mutex.withLock {
        val now = Instant.now().epochSecond
        val existing = cachedTimeline
        if ((!forceRefresh) && (existing != null) && ((now - cachedAtEpochSec) < TIMELINE_CACHE_TTL_SEC)) {
            return@withLock existing
        }

        val raw = networkClient.getString(WEATHER_MAPS_URL)
        val parsed = parseTimeline(raw, networkClient.json)
        cachedTimeline = parsed
        cachedAtEpochSec = now
        parsed
    }

    companion object {
        private const val WEATHER_MAPS_URL = "https://api.rainviewer.com/public/weather-maps.json"
        private const val TIMELINE_CACHE_TTL_SEC = 5 * 60L

        /**
         * Color scheme 2 = Universal Blue; options "1_0" = smooth rendering with unified
         * precipitation intensity ramp (avoids washed-out greyish-white snow wisps on dark maps).
         */
        private const val COLOR_SCHEME_UNIVERSAL_BLUE = 2
        private const val TILE_OPTIONS = "1_0"

        fun radarTileUrl(host: String, frame: RadarFrame, z: Int, x: Int, y: Int): String {
            val cleanHost = host.trimEnd('/')
            val cleanPath = if (frame.path.startsWith("/")) frame.path else "/${frame.path}"
            return "$cleanHost$cleanPath/${WebMercatorMath.TILE_SIZE}/$z/$x/$y/$COLOR_SCHEME_UNIVERSAL_BLUE/$TILE_OPTIONS.png"
        }

        /**
         * Keyless global open-data greyscale basemap tiles from BKG TopPlusOpen (dl-de/by-2-0,
         * combining official German geodata with OpenStreetMap globally; zero API key required).
         * Note: WMTS coordinate order is `{z}/{y}/{x}`. Dark mode is applied client-side via a
         * Canvas ColorMatrix filter so both light and dark styles work with one keyless tile cache.
         */
        @Suppress("UNUSED_PARAMETER")
        fun basemapTileUrl(z: Int, x: Int, y: Int, darkStyle: Boolean = false): String =
            "https://sgx.geodatenzentrum.de/wmts_topplus_open/tile/1.0.0/web_grau/default/WEBMERCATOR/$z/$y/$x.png"

        internal fun parseTimeline(rawJson: String, json: Json): RadarTimeline {
            val dto = json.decodeFromString<RainViewerMapsDto>(rawJson)
            val host = dto.host.ifBlank { "https://tilecache.rainviewer.com" }
            val pastFrames = dto.radar?.past.orEmpty()
                .asSequence()
                .filter { it.path.isNotBlank() && (it.time > 0L) }
                .sortedBy { it.time }
                .map { RadarFrame(epochSec = it.time, path = it.path, kind = RadarFrameKind.PAST) }
                .toList()

            val nowcastFrames = dto.radar?.nowcast.orEmpty()
                .asSequence()
                .filter { it.path.isNotBlank() && (it.time > 0L) }
                .sortedBy { it.time }
                .map { RadarFrame(epochSec = it.time, path = it.path, kind = RadarFrameKind.FORECAST) }
                .toList()

            val combined = pastFrames + nowcastFrames
            val latestObservedIndex = (pastFrames.size - 1).coerceAtLeast(0)
                .coerceAtMost((combined.size - 1).coerceAtLeast(0))

            return RadarTimeline(
                host = host,
                generatedEpochSec = dto.generated,
                frames = combined,
                latestObservedIndex = latestObservedIndex,
            )
        }
    }
}

@Serializable
private data class RainViewerMapsDto(
    val host: String = "https://tilecache.rainviewer.com",
    val generated: Long = 0L,
    val radar: RainViewerRadarSectionDto? = null,
)

@Serializable
private data class RainViewerRadarSectionDto(
    val past: List<RainViewerFrameDto> = emptyList(),
    val nowcast: List<RainViewerFrameDto> = emptyList(),
)

@Serializable
private data class RainViewerFrameDto(
    val time: Long = 0L,
    val path: String = "",
)
