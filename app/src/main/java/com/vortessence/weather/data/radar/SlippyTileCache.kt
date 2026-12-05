package com.vortessence.weather.data.radar

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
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

/**
 * Memory-bounded LRU cache for slippy map, reference label, and rain radar tiles.
 *
 * Key properties:
 * - Separate basemap+labels (12 MB) and radar (14 MB) caches so radar playback frames never evict
 *   underlying map or label tiles and cause missing squares / flicker.
 * - Uses RGB_565 for opaque basemap tiles (50% less RAM) and ARGB_8888 for labels/radar overlays.
 * - Enhances RainViewer radar pixels once on the background IO thread (remapping murky beige-grey
 *   drizzle into crisp cyan) and collapses fully transparent radar tiles into a 1x1 sentinel
 *   bitmap (~4 bytes instead of 256 KB), drastically reducing RAM during animation.
 * - Exposes [cacheRevision] so Canvas renderers always redraw when any in-flight tile completes,
 *   even if a caller coroutine was cancelled during pan/zoom.
 */
class SlippyTileCache(
    private val networkClient: NetworkClient,
) {
    private val fetchScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val emptyRadarTile: Bitmap by lazy {
        createBitmap(1, 1, Bitmap.Config.ARGB_8888)
    }

    private val basemapCache = object : LruCache<String, Bitmap>(BASEMAP_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val radarCache = object : LruCache<String, Bitmap>(RADAR_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            if (isEmptyRadarTile(value)) 1 else (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val inFlight = ConcurrentHashMap<String, CompletableDeferred<Bitmap?>>()

    private val _cacheRevision = MutableStateFlow(0L)
    val cacheRevision: StateFlow<Long> = _cacheRevision.asStateFlow()

    fun getCached(url: String, layer: TileLayer): Bitmap? = when (layer) {
        TileLayer.BASEMAP, TileLayer.LABELS -> basemapCache[url]
        TileLayer.RADAR -> radarCache[url]
    }

    fun isEmptyRadarTile(bitmap: Bitmap): Boolean = (bitmap.width <= 1) && (bitmap.height <= 1)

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
                    when (layer) {
                        TileLayer.BASEMAP, TileLayer.LABELS -> basemapCache.put(url, decoded)
                        TileLayer.RADAR -> radarCache.put(url, decoded)
                    }
                    _cacheRevision.update { it + 1L }
                }
                deferred.complete(decoded)
            } catch (_: Exception) {
                deferred.complete(null)
            } finally {
                inFlight.remove(url, deferred)
            }
        }

        return deferred.await()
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
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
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
            return emptyRadarTile
        }

        val pixels = IntArray(w * h)
        decoded.getPixels(pixels, 0, w, 0, 0, w, h)
        val hasPrecipitation = RadarColorEnhancer.enhancePixelsInPlace(pixels)
        if (!hasPrecipitation) {
            decoded.recycle()
            return emptyRadarTile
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
        private const val BASEMAP_CACHE_KB = 12 * 1024 // basemap + transparent reference labels
        private const val RADAR_CACHE_KB = 14 * 1024   // ~55 non-empty radar tiles + empty sentinels
        private val RETRY_DELAY = 350.milliseconds
    }
}
