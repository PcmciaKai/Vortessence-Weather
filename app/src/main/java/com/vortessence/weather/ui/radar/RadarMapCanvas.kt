package com.vortessence.weather.ui.radar

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.vortessence.weather.data.radar.RadarFrame
import com.vortessence.weather.data.radar.RainViewerRadarClient
import com.vortessence.weather.data.radar.SlippyTileCache
import com.vortessence.weather.data.radar.TileLayer
import com.vortessence.weather.data.radar.WebMercatorMath
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.ceil
import kotlin.math.roundToInt

private data class TileCoordKey(val z: Int, val x: Int, val y: Int)

/**
 * Computes the logical on-screen pixel size for a single 256px slippy tile so HiDPI phones
 * render readable map labels and fetch ~4x fewer tiles per viewport (matching standard @2x maps).
 */
internal fun radarTileDisplaySizePx(density: Float): Double =
    (WebMercatorMath.TILE_SIZE * density.coerceIn(1.0f, 2.0f)).toDouble()

/**
 * Lightweight, zero-SDK Compose slippy-tile renderer with:
 * 1. Simplified native light/dark Esri Gray Canvas basemap layer
 * 2. Color-enhanced RainViewer precipitation overlay
 * 3. Sparse international reference labels drawn ABOVE the rain so city names stay crisp
 */
@Composable
fun RadarMapCanvas(
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    pinLat: Double,
    pinLon: Double,
    radarHost: String?,
    radarFrame: RadarFrame?,
    tileCache: SlippyTileCache,
    darkBasemap: Boolean,
    modifier: Modifier = Modifier,
    radarAlpha: Float = 0.78f,
    interactive: Boolean = true,
    reloadNonce: Int = 0,
    onTransform: ((newCenterLat: Double, newCenterLon: Double, newZoom: Double) -> Unit)? = null,
) {
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    // Read cacheRevisionState.value ONLY inside Canvas { } draw phase so tile completions
    // trigger lightweight GPU redraws without recomposing the entire screen.
    val cacheRevisionState = tileCache.cacheRevision.collectAsState()

    val density = LocalDensity.current.density
    val tileDisplaySizePx = remember(density) { radarTileDisplaySizePx(density) }

    val latestCenterLat by rememberUpdatedState(centerLat)
    val latestCenterLon by rememberUpdatedState(centerLon)
    val latestZoom by rememberUpdatedState(zoom)
    val latestViewportSize by rememberUpdatedState(viewportSize)
    val latestOnTransform by rememberUpdatedState(onTransform)
    val latestTileDisplaySizePx by rememberUpdatedState(tileDisplaySizePx)

    val visibleTiles = remember(centerLat, centerLon, zoom, viewportSize, tileDisplaySizePx) {
        if ((viewportSize.width <= 0) || (viewportSize.height <= 0)) {
            emptyList()
        } else {
            WebMercatorMath.computeVisibleTiles(
                centerLat = centerLat,
                centerLon = centerLon,
                zoomFloat = zoom,
                viewportWidthPx = viewportSize.width.toFloat(),
                viewportHeightPx = viewportSize.height.toFloat(),
                tileDisplaySizePx = tileDisplaySizePx,
            )
        }
    }

    // Key fetch effects ONLY on discrete integer (z, x, y) tile coordinates, NOT on pixel screen
    // offsets, so smooth panning does not needlessly cancel and restart in-flight tile fetches.
    val basemapTileKeys = remember(visibleTiles) {
        visibleTiles.asSequence().map { TileCoordKey(it.z, it.x, it.y) }.distinct().toList()
    }
    val radarTileKeys = remember(visibleTiles) {
        visibleTiles.asSequence()
            .map { tile ->
                val src = WebMercatorMath.mapToRadarTileSource(tile.z, tile.x, tile.y)
                TileCoordKey(src.zoom, src.x, src.y)
            }
            .distinct()
            .toList()
    }

    // 1. Basemap + sparse international labels fetcher (independent of radarFrame playback)
    LaunchedEffect(basemapTileKeys, darkBasemap, reloadNonce) {
        if (basemapTileKeys.isEmpty()) return@LaunchedEffect
        coroutineScope {
            for (key in basemapTileKeys) {
                val baseUrl = RainViewerRadarClient.basemapTileUrl(key.z, key.x, key.y, darkBasemap)
                if (tileCache.getCached(baseUrl, TileLayer.BASEMAP) == null) {
                    launch { tileCache.fetchTile(baseUrl, TileLayer.BASEMAP) }
                }
                val labelUrl = RainViewerRadarClient.labelsTileUrl(key.z, key.x, key.y, darkBasemap)
                if (tileCache.getCached(labelUrl, TileLayer.LABELS) == null) {
                    launch { tileCache.fetchTile(labelUrl, TileLayer.LABELS) }
                }
            }
        }
    }

    // 2. Radar overlay tile fetcher
    LaunchedEffect(radarTileKeys, radarHost, radarFrame?.path, reloadNonce) {
        if (radarTileKeys.isEmpty() || (radarHost == null) || (radarFrame == null)) return@LaunchedEffect
        coroutineScope {
            for (key in radarTileKeys) {
                val url = RainViewerRadarClient.radarTileUrl(radarHost, radarFrame, key.z, key.x, key.y)
                if (tileCache.getCached(url, TileLayer.RADAR) == null) {
                    launch { tileCache.fetchTile(url, TileLayer.RADAR) }
                }
            }
        }
    }

    val gestureModifier = if (interactive && (onTransform != null)) {
        Modifier.pointerInput(Unit) {
            detectTransformGestures { centroid, pan, zoomChange, _ ->
                val vp = latestViewportSize
                if ((vp.width <= 0) || (vp.height <= 0)) return@detectTransformGestures
                val result = WebMercatorMath.panAndZoomAroundFocalPoint(
                    centerLat = latestCenterLat,
                    centerLon = latestCenterLon,
                    currentZoom = latestZoom,
                    zoomScaleFactor = zoomChange.toDouble(),
                    panDx = pan.x.toDouble(),
                    panDy = pan.y.toDouble(),
                    focalX = centroid.x.toDouble(),
                    focalY = centroid.y.toDouble(),
                    viewportWidthPx = vp.width.toDouble(),
                    viewportHeightPx = vp.height.toDouble(),
                    tileDisplaySizePx = latestTileDisplaySizePx,
                )
                latestOnTransform?.invoke(result.first, result.second, result.third)
            }
        }
    } else {
        Modifier
    }

    // Seamless ocean backdrop matching Esri Dark/Light Gray Canvas while tiles decode
    val backdropColor = if (darkBasemap) Color(0xFF1E2226) else Color(0xFFD0D5DB)

    Canvas(
        modifier = modifier
            .clipToBounds()
            .onSizeChanged { viewportSize = it }
            .then(gestureModifier),
    ) {
        // Deferred state read inside draw phase invalidates ONLY the Canvas as tiles arrive
        if (cacheRevisionState.value < 0L) return@Canvas

        drawRect(color = backdropColor)

        // 1. Simplified basemap tiles with seamless (z - 1) parent-tile fallback while zooming in
        for (tile in visibleTiles) {
            val leftPx = tile.screenLeft.roundToInt()
            val topPx = tile.screenTop.roundToInt()
            val sizePx = ceil(tile.drawSize).toInt() + 1
            val dstOffset = IntOffset(leftPx, topPx)
            val dstSize = IntSize(sizePx, sizePx)

            val baseUrl = RainViewerRadarClient.basemapTileUrl(tile.z, tile.x, tile.y, darkBasemap)
            val baseBitmap = tileCache.getCached(baseUrl, TileLayer.BASEMAP)
            if (baseBitmap != null) {
                drawImage(
                    image = baseBitmap.asImageBitmap(),
                    dstOffset = dstOffset,
                    dstSize = dstSize,
                    filterQuality = FilterQuality.Medium,
                )
            } else {
                val parent = WebMercatorMath.parentTileFallback(tile.z, tile.x, tile.y)
                if (parent != null) {
                    val parentUrl = RainViewerRadarClient.basemapTileUrl(parent.zoom, parent.x, parent.y, darkBasemap)
                    tileCache.getCached(parentUrl, TileLayer.BASEMAP)?.let { parentBitmap ->
                        val safeSrcLeft = parent.srcLeft.coerceIn(0, (parentBitmap.width - 1).coerceAtLeast(0))
                        val safeSrcTop = parent.srcTop.coerceIn(0, (parentBitmap.height - 1).coerceAtLeast(0))
                        val safeSrcW = parent.srcSize.coerceIn(1, (parentBitmap.width - safeSrcLeft).coerceAtLeast(1))
                        val safeSrcH = parent.srcSize.coerceIn(1, (parentBitmap.height - safeSrcTop).coerceAtLeast(1))
                        drawImage(
                            image = parentBitmap.asImageBitmap(),
                            srcOffset = IntOffset(safeSrcLeft, safeSrcTop),
                            srcSize = IntSize(safeSrcW, safeSrcH),
                            dstOffset = dstOffset,
                            dstSize = dstSize,
                            filterQuality = FilterQuality.Low,
                        )
                    }
                }
            }
        }

        // 2. Precipitation radar overlay tiles (with automatic sub-tile crop for zoom > 7)
        if ((radarHost != null) && (radarFrame != null)) {
            for (tile in visibleTiles) {
                val src = WebMercatorMath.mapToRadarTileSource(tile.z, tile.x, tile.y)
                val radarUrl = RainViewerRadarClient.radarTileUrl(radarHost, radarFrame, src.zoom, src.x, src.y)
                val radarBitmap = tileCache.getCached(radarUrl, TileLayer.RADAR) ?: continue
                if (tileCache.isEmptyRadarTile(radarBitmap)) continue

                val leftPx = tile.screenLeft.roundToInt()
                val topPx = tile.screenTop.roundToInt()
                val sizePx = ceil(tile.drawSize).toInt() + 1

                val safeSrcLeft = src.srcLeft.coerceIn(0, (radarBitmap.width - 1).coerceAtLeast(0))
                val safeSrcTop = src.srcTop.coerceIn(0, (radarBitmap.height - 1).coerceAtLeast(0))
                val safeSrcW = src.srcSize.coerceIn(1, (radarBitmap.width - safeSrcLeft).coerceAtLeast(1))
                val safeSrcH = src.srcSize.coerceIn(1, (radarBitmap.height - safeSrcTop).coerceAtLeast(1))

                drawImage(
                    image = radarBitmap.asImageBitmap(),
                    srcOffset = IntOffset(safeSrcLeft, safeSrcTop),
                    srcSize = IntSize(safeSrcW, safeSrcH),
                    dstOffset = IntOffset(leftPx, topPx),
                    dstSize = IntSize(sizePx, sizePx),
                    alpha = radarAlpha,
                    filterQuality = FilterQuality.Medium,
                )
            }
        }

        // 3. Sparse international reference labels drawn ABOVE precipitation for crisp readability
        for (tile in visibleTiles) {
            val labelUrl = RainViewerRadarClient.labelsTileUrl(tile.z, tile.x, tile.y, darkBasemap)
            val labelBitmap = tileCache.getCached(labelUrl, TileLayer.LABELS) ?: continue
            if (tileCache.isEmptyTile(labelBitmap)) continue
            val leftPx = tile.screenLeft.roundToInt()
            val topPx = tile.screenTop.roundToInt()
            val sizePx = ceil(tile.drawSize).toInt() + 1
            drawImage(
                image = labelBitmap.asImageBitmap(),
                dstOffset = IntOffset(leftPx, topPx),
                dstSize = IntSize(sizePx, sizePx),
                filterQuality = FilterQuality.Medium,
            )
        }

        // 4. Location marker pin for the viewed city
        val pinOffset = WebMercatorMath.latLonToScreenOffset(
            targetLat = pinLat,
            targetLon = pinLon,
            centerLat = centerLat,
            centerLon = centerLon,
            zoomFloat = zoom,
            viewportWidthPx = size.width,
            viewportHeightPx = size.height,
            tileDisplaySizePx = tileDisplaySizePx,
        )
        val pinX = pinOffset.first
        val pinY = pinOffset.second
        if ((pinX in -24f..(size.width + 24f)) && (pinY in -24f..(size.height + 24f))) {
            val pinCenter = Offset(pinX, pinY)
            drawCircle(color = Color(0x402196F3), radius = 20f, center = pinCenter)
            drawCircle(color = Color.White, radius = 9.5f, center = pinCenter)
            drawCircle(color = Color(0xFF1A73E8), radius = 6.5f, center = pinCenter)
            drawCircle(color = Color.White, radius = 9.5f, center = pinCenter, style = Stroke(width = 2f))
        }
    }
}
