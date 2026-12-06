package com.vortessence.weather.data.radar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.createBitmap
import com.vortessence.weather.core.network.HttpStatusException
import com.vortessence.weather.core.network.NetworkClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds

enum class TileLayer {
    /** Opaque basemap terrain/canvas tile (decoded as compact RGB_565). */
    BASEMAP,

    /** Transparent reference label overlay tile (decoded as unenhanced ARGB_8888). */
    LABELS,

    /** Transparent precipitation radar tile (decoded as ARGB_8888 + color-enhanced). */
    RADAR,
}

class CachedTile(
    val bitmap: Bitmap,
    val imageBitmap: ImageBitmap,
    val isEmpty: Boolean,
)

/**
 * Memory-bounded LRU cache for slippy map, reference label, and rain radar tiles.
 *
 * Key properties:
 * - Cache budgets scale dynamically with heap size (4–16 MB basemap+labels, 4–14 MB radar) so
 *   low-RAM smartphones avoid GC thrashing while larger devices retain smooth playback history.
 * - Separate basemap+labels and radar caches ensure radar playback frames never evict underlying
 *   map or label tiles and cause missing squares / flicker.
 * - Caches Compose [ImageBitmap] alongside [Bitmap] so Canvas renderers never re-wrap bitmaps on
 *   every frame.
 * - Uses RGB_565 for opaque basemap tiles (50% less RAM) and ARGB_8888 for labels/radar overlays.
 * - Enhances RainViewer radar pixels once on the background IO thread (remapping murky beige-grey
 *   drizzle into crisp cyan) and collapses fully transparent radar or empty ocean label tiles into
 *   a 1x1 sentinel bitmap (~4 bytes instead of 256 KB), drastically reducing RAM and draw calls.
 * - Exposes [cacheRevision] so Canvas renderers always redraw when any in-flight tile completes,
 *   even if a caller coroutine was cancelled during pan/zoom.
 */
class SlippyTileCache(
    private val networkClient: NetworkClient,
) {
    private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val emptyBitmap: Bitmap by lazy {
        createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    private val emptyCachedTile: CachedTile by lazy {
        CachedTile(bitmap = emptyBitmap, imageBitmap = emptyBitmap.asImageBitmap(), isEmpty = true)
    }

    private val basemapCache = object : LruCache<String, CachedTile>(computeBasemapCacheKb()) {
        override fun sizeOf(key: String, value: CachedTile): Int =
            if (value.isEmpty) 1 else (value.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val radarCache = object : LruCache<String, CachedTile>(computeRadarCacheKb()) {
        override fun sizeOf(key: String, value: CachedTile): Int =
            if (value.isEmpty) 1 else (value.bitmap.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()

    private val _cacheRevision = MutableStateFlow(0L)
    val cacheRevision: StateFlow<Long> = _cacheRevision.asStateFlow()

    fun getCachedTile(url: String, layer: TileLayer): CachedTile? = when (layer) {
        TileLayer.BASEMAP, TileLayer.LABELS -> basemapCache[url]
        TileLayer.RADAR -> radarCache[url]
    }

    fun getCached(url: String, layer: TileLayer): Bitmap? = getCachedTile(url, layer)?.bitmap

    fun isEmptyTile(bitmap: Bitmap): Boolean = (bitmap.width <= 1) && (bitmap.height <= 1)

    fun isEmptyRadarTile(bitmap: Bitmap): Boolean = isEmptyTile(bitmap)

    suspend fun fetchTile(url: String, layer: TileLayer): Bitmap? {
        getCached(url, layer)?.let { return it }

        inFlight[url]?.let { return it.await() }

        val deferred = CompletableDeferred<Bitmap?>()
        val raced = inFlight.putIfAbsent(url, deferred)
        if (raced != null) {
            return raced.await()
        }

        fetchScope.launch {
            try {
                val bytes = fetchBytesWithSingleRetry(url)
                val decoded = when (layer) {
                    TileLayer.BASEMAP -> decodeBasemapTile(bytes)
                    TileLayer.LABELS -> decodeTransparentOverlayTile(bytes)
                    TileLayer.RADAR -> decodeAndEnhanceRadarTile(bytes)
                }
                if (decoded != null) {
                    val entry = if (isEmptyTile(decoded)) {
                        emptyCachedTile
                    } else {
                        CachedTile(
                            bitmap = decoded,
                            imageBitmap = decoded.asImageBitmap(),
                            isEmpty = false,
                        )
                    }
                    putInLayerCache(url, layer, entry)
                    _cacheRevision.update { it + 1L }
                }
                deferred.complete(decoded)
            } catch (e: HttpStatusException) {
                if ((e.code == 404) && (layer != TileLayer.BASEMAP)) {
                    putInLayerCache(url, layer, emptyCachedTile)
                    deferred.complete(emptyBitmap)
                } else {
                    deferred.complete(null)
                }
            } catch (_: Exception) {
                deferred.complete(null)
            } finally {
                inFlight.remove(url, deferred)
            }
        }

        return deferred.await()
    }

    private fun putInLayerCache(url: String, layer: TileLayer, entry: CachedTile) {
        when (layer) {
            TileLayer.BASEMAP, TileLayer.LABELS -> basemapCache.put(url, entry)
            TileLayer.RADAR -> radarCache.put(url, entry)
        }
    }

    private suspend fun fetchBytesWithSingleRetry(url: String): ByteArray {
        return try {
            networkClient.getBytes(url)
        } catch (e: HttpStatusException) {
            if ((e.code == 403) || (e.code == 404) || (e.code == 429)) throw e
            delay(RETRY_DELAY)
            networkClient.getBytes(url)
        } catch (_: Exception) {
            delay(RETRY_DELAY)
            networkClient.getBytes(url)
        }
    }

    private fun decodeBasemapTile(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.RGB_565
            inMutable = false
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
    }

    private fun decodeTransparentOverlayTile(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = false
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val w = decoded.width
        val h = decoded.height
        if (w <= 0 || h <= 0) {
            decoded.recycle()
            return emptyBitmap
        }
        // Collapse fully transparent ocean/rural reference label tiles into the 1x1 sentinel
        // so they take ~4 bytes instead of 256 KB and skip GPU draws on every frame.
        val pixels = IntArray(w * h)
        decoded.getPixels(pixels, 0, w, 0, 0, w, h)
        var hasVisiblePixel = false
        for (px in pixels) {
            if ((px ushr 24) != 0) {
                hasVisiblePixel = true
                break
            }
        }
        if (!hasVisiblePixel) {
            decoded.recycle()
            return emptyBitmap
        }
        return decoded
    }

    private fun decodeAndEnhanceRadarTile(bytes: ByteArray): Bitmap? {
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        val w = decoded.width
        val h = decoded.height
        if (w <= 0 || h <= 0) {
            decoded.recycle()
            return emptyBitmap
        }

        val pixels = IntArray(w * h)
        decoded.getPixels(pixels, 0, w, 0, 0, w, h)
        val hasPrecipitation = RadarColorEnhancer.enhancePixelsInPlace(pixels)
        if (!hasPrecipitation) {
            decoded.recycle()
            return emptyBitmap
        }
        decoded.setPixels(pixels, 0, w, 0, 0, w, h)
        return decoded
    }

    fun clear() {
        basemapCache.evictAll()
        radarCache.evictAll()
        _cacheRevision.update { it + 1L }
    }

    companion object {
        private const val MIN_BASEMAP_CACHE_KB = 4 * 1024
        private const val MAX_BASEMAP_CACHE_KB = 16 * 1024 // basemap + transparent reference labels
        private const val MIN_RADAR_CACHE_KB = 4 * 1024
        private const val MAX_RADAR_CACHE_KB = 14 * 1024   // ~55 non-empty radar tiles + empty sentinels
        private val RETRY_DELAY = 350.milliseconds

        private fun computeBasemapCacheKb(): Int {
            val maxHeapKb = (Runtime.getRuntime().maxMemory() / 1024L).coerceAtLeast(32_768L)
            return ((maxHeapKb * 6L) / 100L).toInt().coerceIn(MIN_BASEMAP_CACHE_KB, MAX_BASEMAP_CACHE_KB)
        }

        private fun computeRadarCacheKb(): Int {
            val maxHeapKb = (Runtime.getRuntime().maxMemory() / 1024L).coerceAtLeast(32_768L)
            return ((maxHeapKb * 5L) / 100L).toInt().coerceIn(MIN_RADAR_CACHE_KB, MAX_RADAR_CACHE_KB)
        }
    }
}
