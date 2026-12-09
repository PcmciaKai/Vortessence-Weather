package com.vortessence.weather.ui.radar

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Paint as AndroidPaint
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.core.graphics.createBitmap
import com.vortessence.weather.data.radar.RadarFrame
import com.vortessence.weather.data.radar.RainViewerRadarClient
import com.vortessence.weather.data.radar.SlippyTileCache
import com.vortessence.weather.data.radar.TileLayer
import com.vortessence.weather.data.radar.WebMercatorMath
import com.vortessence.weather.ui.adaptive.GrabPointerIcon
import com.vortessence.weather.ui.adaptive.GrabbingPointerIcon
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.pow
import kotlin.math.roundToInt

internal const val DEFAULT_RADAR_ZOOM: Double = WebMercatorMath.MAX_ZOOM.toDouble()

private const val MAX_RADAR_MOSAIC_TILES = 6

private data class TileCoordKey(val z: Int, val x: Int, val y: Int)

private class PreparedBasemapTile(
    val dstOffset: IntOffset,
    val baseDstSize: IntSize,
    val exactDstSize: IntSize,
    val baseUrl: String,
    val parentBaseUrl: String?,
    val parentSrc: WebMercatorMath.RadarTileSource?,
    val labelUrl: String,
)

private class PreparedRadarOverlayTile(
    val z: Int,
    val x: Int,
    val y: Int,
    val dstOffset: IntOffset,
    val dstSize: IntSize,
    val url: String,
)

private val PinStroke = Stroke(width = 2f)

private val MosaicCopyPaint = AndroidPaint().apply {
    isFilterBitmap = false
    isAntiAlias = false
}

/**
 * Caches a stitched native-resolution [ImageBitmap] of the currently visible radar tile grid
 * (when small, e.g. zoomed-in viewports straddling 2..6 zoom-7 tiles) so bilinear upscaling
 * interpolates smoothly across adjacent tile boundaries with zero clamping seams.
 *
 * Rebuilt only when the discrete tile grid, frame path, or loaded [Bitmap] references change —
 * zero allocations during smooth panning or zooming.
 */
private class RadarMosaicCache {
    private var cachedZ: Int = -1
    private var cachedMinX: Int = -1
    private var cachedMinY: Int = -1
    private var cachedCols: Int = 0
    private var cachedRows: Int = 0
    private var cachedFramePath: String? = null
    private var cachedBitmaps: Array<Bitmap?> = emptyArray()
    private var cachedImage: ImageBitmap? = null

    fun clear() {
        if ((cachedImage != null) || cachedBitmaps.isNotEmpty()) {
            cachedZ = -1
            cachedMinX = -1
            cachedMinY = -1
            cachedCols = 0
            cachedRows = 0
            cachedFramePath = null
            cachedBitmaps = emptyArray()
            cachedImage = null
        }
    }

    /**
     * Draws the visible radar tiles as one stitched bitmap when possible.
     *
     * @return `true` if handled (either drawn or all visible tiles are missing/empty),
     *         `false` if the caller should fall back to individual tile draws.
     */
    fun tryDrawStitched(
        scope: DrawScope,
        radarTiles: List<PreparedRadarOverlayTile>,
        framePath: String,
        tileCache: SlippyTileCache,
        alpha: Float,
    ): Boolean {
        val count = radarTiles.size
        if (count !in 2..MAX_RADAR_MOSAIC_TILES) {
            clear()
            return false
        }
        val first = radarTiles[0]
        val last = radarTiles[count - 1]
        val cols = last.x - first.x + 1
        val rows = last.y - first.y + 1
        if ((cols <= 0) || (rows <= 0) || (cols * rows != count)) {
            clear()
            return false
        }

        var hasNonEmpty = false
        var tileSize = 0
        var matches = (cachedImage != null) &&
            (cachedZ == first.z) &&
            (cachedMinX == first.x) &&
            (cachedMinY == first.y) &&
            (cachedCols == cols) &&
            (cachedRows == rows) &&
            (cachedFramePath == framePath) &&
            (cachedBitmaps.size == count)

        for (i in 0 until count) {
            val entry = tileCache.getCachedTile(radarTiles[i].url, TileLayer.RADAR)
            val bmp = if ((entry != null) && (!entry.isEmpty)) entry.bitmap else null
            if (bmp != null) {
                hasNonEmpty = true
                if (tileSize == 0) {
                    if ((bmp.width <= 0) || (bmp.width != bmp.height)) {
                        clear()
                        return false
                    }
                    tileSize = bmp.width
                } else if ((bmp.width != tileSize) || (bmp.height != tileSize)) {
                    clear()
                    return false
                }
            }
            if (matches && (cachedBitmaps[i] !== bmp)) {
                matches = false
            }
        }

        if (!hasNonEmpty) {
            clear()
            return true
        }

        val image = if (matches) {
            cachedImage ?: return false
        } else {
            val refs = arrayOfNulls<Bitmap>(count)
            val composite = createBitmap(cols * tileSize, rows * tileSize, Bitmap.Config.ARGB_8888)
            val canvas = AndroidCanvas(composite)
            for (i in 0 until count) {
                val tile = radarTiles[i]
                val entry = tileCache.getCachedTile(tile.url, TileLayer.RADAR)
                val bmp = if ((entry != null) && (!entry.isEmpty)) entry.bitmap else null
                refs[i] = bmp
                if (bmp != null) {
                    val col = tile.x - first.x
                    val row = tile.y - first.y
                    canvas.drawBitmap(
                        bmp,
                        (col * tileSize).toFloat(),
                        (row * tileSize).toFloat(),
                        MosaicCopyPaint,
                    )
                }
            }
            val built = composite.asImageBitmap()
            cachedZ = first.z
            cachedMinX = first.x
            cachedMinY = first.y
            cachedCols = cols
            cachedRows = rows
            cachedFramePath = framePath
            cachedBitmaps = refs
            cachedImage = built
            built
        }

        val dstWidth = (last.dstOffset.x + last.dstSize.width - first.dstOffset.x).coerceAtLeast(1)
        val dstHeight = (last.dstOffset.y + last.dstSize.height - first.dstOffset.y).coerceAtLeast(1)
        scope.drawImage(
            image = image,
            dstOffset = first.dstOffset,
            dstSize = IntSize(dstWidth, dstHeight),
            alpha = alpha,
            filterQuality = FilterQuality.Medium,
        )
        return true
    }
}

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
    val radarMosaicCache = remember { RadarMosaicCache() }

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

    // Compute visible radar tiles directly at <= MAX_RADAR_TILE_ZOOM so over-zoomed radar tiles
    // render once at full resolution instead of being sliced into cropped sub-quadrants.
    val visibleRadarTiles = remember(centerLat, centerLon, zoom, viewportSize, tileDisplaySizePx) {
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
                maxTileZoom = WebMercatorMath.MAX_RADAR_TILE_ZOOM,
            )
        }
    }

    // Precompute per-tile destination geometry and URLs outside the Canvas draw loop so
    // tile-arrival redraws allocate zero strings, ImageBitmaps, or IntOffset/IntSize objects.
    // Adjacent tiles share exact screenRight/screenLeft edges so transparent overlays (labels,
    // radar) abut with zero gap and zero double-blended overlap.
    val preparedBasemapTiles = remember(visibleTiles, darkBasemap) {
        List(visibleTiles.size) { i ->
            val tile = visibleTiles[i]
            val leftPx = tile.screenLeft.roundToInt()
            val topPx = tile.screenTop.roundToInt()
            val widthPx = (tile.screenRight.roundToInt() - leftPx).coerceAtLeast(1)
            val heightPx = (tile.screenBottom.roundToInt() - topPx).coerceAtLeast(1)
            val parent = WebMercatorMath.parentTileFallback(tile.z, tile.x, tile.y)
            PreparedBasemapTile(
                dstOffset = IntOffset(leftPx, topPx),
                // Opaque basemap keeps +1px overdraw so sub-pixel host animations never reveal cracks.
                baseDstSize = IntSize(widthPx + 1, heightPx + 1),
                exactDstSize = IntSize(widthPx, heightPx),
                baseUrl = RainViewerRadarClient.basemapTileUrl(tile.z, tile.x, tile.y, darkBasemap),
                parentBaseUrl = parent?.let {
                    RainViewerRadarClient.basemapTileUrl(it.zoom, it.x, it.y, darkBasemap)
                },
                parentSrc = parent,
                labelUrl = RainViewerRadarClient.labelsTileUrl(tile.z, tile.x, tile.y, darkBasemap),
            )
        }
    }

    val preparedRadarTiles = remember(visibleRadarTiles, radarHost, radarFrame?.path) {
        if ((radarHost == null) || (radarFrame == null)) {
            emptyList()
        } else {
            List(visibleRadarTiles.size) { i ->
                val tile = visibleRadarTiles[i]
                val leftPx = tile.screenLeft.roundToInt()
                val topPx = tile.screenTop.roundToInt()
                val widthPx = (tile.screenRight.roundToInt() - leftPx).coerceAtLeast(1)
                val heightPx = (tile.screenBottom.roundToInt() - topPx).coerceAtLeast(1)
                PreparedRadarOverlayTile(
                    z = tile.z,
                    x = tile.x,
                    y = tile.y,
                    dstOffset = IntOffset(leftPx, topPx),
                    dstSize = IntSize(widthPx, heightPx),
                    url = RainViewerRadarClient.radarTileUrl(radarHost, radarFrame, tile.z, tile.x, tile.y),
                )
            }
        }
    }

    // Key fetch effects ONLY on discrete integer (z, x, y) tile coordinates, NOT on pixel screen
    // offsets, so smooth panning does not needlessly cancel and restart in-flight tile fetches.
    val basemapTileKeys = remember(visibleTiles) {
        visibleTiles.asSequence().map { TileCoordKey(it.z, it.x, it.y) }.distinct().toList()
    }
    val radarTileKeys = remember(visibleRadarTiles) {
        visibleRadarTiles.map { TileCoordKey(it.z, it.x, it.y) }
    }

    // 1. Basemap + sparse international labels fetcher (independent of radarFrame playback)
    LaunchedEffect(basemapTileKeys, darkBasemap, reloadNonce) {
        if (basemapTileKeys.isEmpty()) return@LaunchedEffect
        coroutineScope {
            for (key in basemapTileKeys) {
                val baseUrl = RainViewerRadarClient.basemapTileUrl(key.z, key.x, key.y, darkBasemap)
                if (tileCache.getCachedTile(baseUrl, TileLayer.BASEMAP) == null) {
                    launch { tileCache.fetchTile(baseUrl, TileLayer.BASEMAP) }
                }
                val labelUrl = RainViewerRadarClient.labelsTileUrl(key.z, key.x, key.y, darkBasemap)
                if (tileCache.getCachedTile(labelUrl, TileLayer.LABELS) == null) {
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
                if (tileCache.getCachedTile(url, TileLayer.RADAR) == null) {
                    launch { tileCache.fetchTile(url, TileLayer.RADAR) }
                }
            }
        }
    }

    var isDragging by remember { mutableStateOf(false) }

    val gestureModifier = if (interactive && (onTransform != null)) {
        Modifier
            .pointerHoverIcon(if (isDragging) GrabbingPointerIcon else GrabPointerIcon)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pressed = event.changes.any { it.pressed }
                        if (isDragging != pressed) {
                            isDragging = pressed
                        }
                    }
                }
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        if (event.type == PointerEventType.Scroll) {
                            val change = event.changes.firstOrNull() ?: continue
                            val deltaY = change.scrollDelta.y
                            if (deltaY != 0f) {
                                val vp = latestViewportSize
                                if ((vp.width > 0) && (vp.height > 0)) {
                                    val zoomScale = 2.0.pow(-deltaY * 0.25)
                                    val result = WebMercatorMath.panAndZoomAroundFocalPoint(
                                        centerLat = latestCenterLat,
                                        centerLon = latestCenterLon,
                                        currentZoom = latestZoom,
                                        zoomScaleFactor = zoomScale,
                                        panDx = 0.0,
                                        panDy = 0.0,
                                        focalX = change.position.x.toDouble(),
                                        focalY = change.position.y.toDouble(),
                                        viewportWidthPx = vp.width.toDouble(),
                                        viewportHeightPx = vp.height.toDouble(),
                                        tileDisplaySizePx = latestTileDisplaySizePx,
                                    )
                                    latestOnTransform?.invoke(result.first, result.second, result.third)
                                    change.consume()
                                }
                            }
                        }
                    }
                }
            }
            .pointerInput(Unit) {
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
        for (i in preparedBasemapTiles.indices) {
            val tile = preparedBasemapTiles[i]
            val baseTile = tileCache.getCachedTile(tile.baseUrl, TileLayer.BASEMAP)
            if (baseTile != null) {
                drawImage(
                    image = baseTile.imageBitmap,
                    dstOffset = tile.dstOffset,
                    dstSize = tile.baseDstSize,
                    filterQuality = FilterQuality.Medium,
                )
            } else {
                val parentUrl = tile.parentBaseUrl
                val parent = tile.parentSrc
                if ((parentUrl != null) && (parent != null)) {
                    tileCache.getCachedTile(parentUrl, TileLayer.BASEMAP)?.let { parentTile ->
                        val bw = parentTile.bitmap.width
                        val bh = parentTile.bitmap.height
                        val safeSrcLeft = parent.srcLeft.coerceIn(0, (bw - 1).coerceAtLeast(0))
                        val safeSrcTop = parent.srcTop.coerceIn(0, (bh - 1).coerceAtLeast(0))
                        val safeSrcW = parent.srcSize.coerceIn(1, (bw - safeSrcLeft).coerceAtLeast(1))
                        val safeSrcH = parent.srcSize.coerceIn(1, (bh - safeSrcTop).coerceAtLeast(1))
                        drawImage(
                            image = parentTile.imageBitmap,
                            srcOffset = IntOffset(safeSrcLeft, safeSrcTop),
                            srcSize = IntSize(safeSrcW, safeSrcH),
                            dstOffset = tile.dstOffset,
                            dstSize = tile.baseDstSize,
                            filterQuality = FilterQuality.Low,
                        )
                    }
                }
            }
        }

        // 2. Precipitation radar overlay tiles drawn at native radar zoom (<= 7) with exact
        //    abutting bounds (and stitched mosaic when zoomed in across a few tiles) so bilinear
        //    upscaling and alpha blending never produce stitching lines.
        val activeFramePath = radarFrame?.path
        if ((radarHost != null) && (activeFramePath != null) && preparedRadarTiles.isNotEmpty()) {
            val drawnStitched = radarMosaicCache.tryDrawStitched(
                scope = this,
                radarTiles = preparedRadarTiles,
                framePath = activeFramePath,
                tileCache = tileCache,
                alpha = radarAlpha,
            )
            if (!drawnStitched) {
                for (i in preparedRadarTiles.indices) {
                    val tile = preparedRadarTiles[i]
                    val radarTile = tileCache.getCachedTile(tile.url, TileLayer.RADAR) ?: continue
                    if (radarTile.isEmpty) continue
                    drawImage(
                        image = radarTile.imageBitmap,
                        dstOffset = tile.dstOffset,
                        dstSize = tile.dstSize,
                        alpha = radarAlpha,
                        filterQuality = FilterQuality.Medium,
                    )
                }
            }
        } else {
            radarMosaicCache.clear()
        }

        // 3. Sparse international reference labels drawn ABOVE precipitation for crisp readability
        for (i in preparedBasemapTiles.indices) {
            val tile = preparedBasemapTiles[i]
            val labelTile = tileCache.getCachedTile(tile.labelUrl, TileLayer.LABELS) ?: continue
            if (labelTile.isEmpty) continue
            drawImage(
                image = labelTile.imageBitmap,
                dstOffset = tile.dstOffset,
                dstSize = tile.exactDstSize,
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
            drawCircle(color = Color.White, radius = 9.5f, center = pinCenter, style = PinStroke)
        }
    }
}
