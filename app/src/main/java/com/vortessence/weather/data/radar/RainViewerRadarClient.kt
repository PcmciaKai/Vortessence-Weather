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
    @Volatile
    private var cachedTimeline: RadarTimeline? = null
    @Volatile
    private var cachedAtEpochSec: Long = 0L

    /**
     * Synchronously returns the currently cached radar timeline if still fresh, allowing
     * UI previews to render immediately on frame 0 without flashing blank during navigation.
     */
    fun peekCachedTimeline(): RadarTimeline? {
        val existing = cachedTimeline ?: return null
        val age = Instant.now().epochSecond - cachedAtEpochSec
        return if (age < TIMELINE_CACHE_TTL_SEC) existing else null
    }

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
         * Keyless, simplified, uncluttered World Light/Dark Gray Canvas basemap tiles (Esri ArcGIS
         * Online, `{z}/{y}/{x}` order). Native light and dark styles remove visual topographic
         * noise so precipitation overlays stand out clearly without client-side inversion.
         *
         * TODO(basemap-2029): Replace Esri's legacy World Light/Dark Gray Canvas raster services
         *  (in Mature Support, scheduled for retirement in December 2029) with a fully FOSS/open
         *  basemap well before sunset. Intentionally kept as of December 2026 to avoid adding
         *  ~10-13.5 MB/ABI for MapLibre Native; re-evaluate leaner FOSS vector renderers or open
         *  muted raster tiles when migrating. See root `AGENTS.md` for full context and files to
         *  update.
         */
        fun basemapTileUrl(z: Int, x: Int, y: Int, darkStyle: Boolean = false): String {
            val layer = if (darkStyle) "World_Dark_Gray_Base" else "World_Light_Gray_Base"
            return "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/$layer/MapServer/tile/$z/$y/$x"
        }

        /**
         * Sparse, international (English) transparent city & border reference labels drawn ABOVE
         * the precipitation radar layer so place names remain readable even under heavy rain.
         *
         * Uses the same legacy Esri Canvas service scheduled for retirement in December 2029;
         * see [basemapTileUrl] and root `AGENTS.md`.
         */
        fun labelsTileUrl(z: Int, x: Int, y: Int, darkStyle: Boolean = false): String {
            val layer = if (darkStyle) "World_Dark_Gray_Reference" else "World_Light_Gray_Reference"
            return "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/$layer/MapServer/tile/$z/$y/$x"
        }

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
