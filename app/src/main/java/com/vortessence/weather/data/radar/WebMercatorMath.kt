package com.vortessence.weather.data.radar

import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Pure Web Mercator (EPSG:3857) slippy-tile coordinate projection utilities.
 * Zero Android dependencies so all geometry is directly JVM unit-testable.
 */
object WebMercatorMath {

    const val TILE_SIZE = 256
    const val MIN_LAT = -85.05112878
    const val MAX_LAT = 85.05112878
    const val MIN_ZOOM = 3
    const val MAX_ZOOM = 10

    /**
     * RainViewer free public radar tiles cap at zoom 7.
     * Above zoom 7 we seamlessly over-zoom by cropping the corresponding sub-quadrant
     * of the parent zoom-7 radar tile so precipitation layers never return 403/404.
     */
    const val MAX_RADAR_TILE_ZOOM = 7

    data class WorldPixel(val x: Double, val y: Double)

    data class LatLon(val latitude: Double, val longitude: Double)

    data class VisibleTile(
        val z: Int,
        val x: Int,
        val y: Int,
        val screenLeft: Float,
        val screenTop: Float,
        val drawSize: Float,
    )

    /**
     * Maps a basemap tile coordinate to a parent or radar tile coordinate and pixel crop window
     * inside the 256x256 source bitmap.
     */
    data class RadarTileSource(
        val zoom: Int,
        val x: Int,
        val y: Int,
        val srcLeft: Int,
        val srcTop: Int,
        val srcSize: Int,
    )

    fun clampLatitude(lat: Double): Double = lat.coerceIn(MIN_LAT, MAX_LAT)

    fun normalizeLongitude(lon: Double): Double {
        var normalized = ((((lon + 180.0) % 360.0) + 360.0) % 360.0) - 180.0
        if ((normalized == -180.0) && (lon > 0.0)) normalized = 180.0
        return normalized
    }

    /**
     * Converts geographic ([lat], [lon]) to Web Mercator world pixel coordinates at [zoom].
     * [tileDisplaySizePx] scales the logical rendered size of each 256px slippy tile on HiDPI screens.
     */
    fun latLonToWorldPixel(
        lat: Double,
        lon: Double,
        zoom: Double,
        tileDisplaySizePx: Double = TILE_SIZE.toDouble(),
    ): WorldPixel {
        val clampedLat = clampLatitude(lat)
        val normLon = normalizeLongitude(lon)
        val safeTilePx = tileDisplaySizePx.coerceAtLeast(64.0)
        val worldSize = safeTilePx * 2.0.pow(zoom)
        val x = ((normLon + 180.0) / 360.0) * worldSize
        val latRad = clampedLat * PI / 180.0
        val mercY = ln(tan(latRad) + 1.0 / cos(latRad))
        val y = (1.0 - mercY / PI) * 0.5 * worldSize
        return WorldPixel(x = x, y = y)
    }

    /**
     * Inverse of [latLonToWorldPixel]: converts world pixels at [zoom] back to geographic coordinates.
     */
    fun worldPixelToLatLon(
        px: Double,
        py: Double,
        zoom: Double,
        tileDisplaySizePx: Double = TILE_SIZE.toDouble(),
    ): LatLon {
        val safeTilePx = tileDisplaySizePx.coerceAtLeast(64.0)
        val worldSize = safeTilePx * 2.0.pow(zoom)
        val wrappedPx = ((px % worldSize) + worldSize) % worldSize
        val clampedPy = py.coerceIn(0.0, worldSize)
        val lon = (wrappedPx / worldSize) * 360.0 - 180.0
        val n = PI - (2.0 * PI * clampedPy) / worldSize
        val lat = (180.0 / PI) * atan(sinh(n))
        return LatLon(latitude = clampLatitude(lat), longitude = normalizeLongitude(lon))
    }

    fun wrapTileX(tileX: Int, zoom: Int): Int {
        val count = 1 shl zoom.coerceIn(0, 20)
        return ((tileX % count) + count) % count
    }

    fun isValidTileY(tileY: Int, zoom: Int): Boolean {
        val count = 1 shl zoom.coerceIn(0, 20)
        return tileY in 0 until count
    }

    /**
     * Projects any basemap tile coordinate to its radar tile + source bitmap crop rect.
     */
    fun mapToRadarTileSource(
        basemapZ: Int,
        basemapX: Int,
        basemapY: Int,
        maxRadarZoom: Int = MAX_RADAR_TILE_ZOOM,
    ): RadarTileSource {
        if (basemapZ <= maxRadarZoom) {
            return RadarTileSource(
                zoom = basemapZ,
                x = wrapTileX(basemapX, basemapZ),
                y = basemapY,
                srcLeft = 0,
                srcTop = 0,
                srcSize = TILE_SIZE,
            )
        }
        val diff = (basemapZ - maxRadarZoom).coerceAtMost(4)
        val scale = 1 shl diff
        val radarX = wrapTileX(basemapX shr diff, maxRadarZoom)
        val radarY = basemapY shr diff
        val subX = basemapX and (scale - 1)
        val subY = basemapY and (scale - 1)
        val subSize = TILE_SIZE / scale
        return RadarTileSource(
            zoom = maxRadarZoom,
            x = radarX,
            y = radarY,
            srcLeft = subX * subSize,
            srcTop = subY * subSize,
            srcSize = subSize,
        )
    }

    /**
     * Computes the immediate parent tile `(z - 1)` and 128x128 quadrant crop window for fallback
     * rendering while a newly-zoomed tile is still downloading. Returns `null` at [MIN_ZOOM].
     */
    fun parentTileFallback(z: Int, x: Int, y: Int): RadarTileSource? {
        if (z <= MIN_ZOOM) return null
        val parentZ = z - 1
        val parentX = wrapTileX(x shr 1, parentZ)
        val parentY = y shr 1
        val half = TILE_SIZE / 2
        return RadarTileSource(
            zoom = parentZ,
            x = parentX,
            y = parentY,
            srcLeft = (x and 1) * half,
            srcTop = (y and 1) * half,
            srcSize = half,
        )
    }

    /**
     * Computes all slippy tiles intersecting a viewport centered at ([centerLat], [centerLon])
     * with fractional [zoomFloat] and size [viewportWidthPx] x [viewportHeightPx].
     */
    fun computeVisibleTiles(
        centerLat: Double,
        centerLon: Double,
        zoomFloat: Double,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        tileDisplaySizePx: Double = TILE_SIZE.toDouble(),
    ): List<VisibleTile> {
        if (viewportWidthPx <= 0f || viewportHeightPx <= 0f) return emptyList()

        val safeTilePx = tileDisplaySizePx.coerceAtLeast(64.0)
        val clampedZoom = zoomFloat.coerceIn(MIN_ZOOM.toDouble(), MAX_ZOOM.toDouble())
        val tileZoom = floor(clampedZoom).toInt().coerceIn(MIN_ZOOM, MAX_ZOOM)
        val scaleFactor = 2.0.pow(clampedZoom - tileZoom)
        val drawSize = (safeTilePx * scaleFactor).toFloat()

        // World pixel position of the viewport center at discrete tileZoom, then scaled by scaleFactor
        val centerAtTileZ = latLonToWorldPixel(centerLat, centerLon, tileZoom.toDouble(), safeTilePx)
        val centerScaledX = centerAtTileZ.x * scaleFactor
        val centerScaledY = centerAtTileZ.y * scaleFactor

        val leftScaledX = centerScaledX - (viewportWidthPx * 0.5)
        val topScaledY = centerScaledY - (viewportHeightPx * 0.5)
        val rightScaledX = centerScaledX + (viewportWidthPx * 0.5)
        val bottomScaledY = centerScaledY + (viewportHeightPx * 0.5)

        val minTileX = floor(leftScaledX / drawSize).toInt()
        val maxTileX = floor(rightScaledX / drawSize).toInt()
        val minTileY = floor(topScaledY / drawSize).toInt()
        val maxTileY = floor(bottomScaledY / drawSize).toInt()

        val tiles = ArrayList<VisibleTile>((maxTileX - minTileX + 1) * (maxTileY - minTileY + 1))
        for (ty in minTileY..maxTileY) {
            if (!isValidTileY(ty, tileZoom)) continue
            val screenTop = (ty * drawSize - topScaledY).toFloat()
            for (tx in minTileX..maxTileX) {
                val screenLeft = (tx * drawSize - leftScaledX).toFloat()
                tiles.add(
                    VisibleTile(
                        z = tileZoom,
                        x = wrapTileX(tx, tileZoom),
                        y = ty,
                        screenLeft = screenLeft,
                        screenTop = screenTop,
                        drawSize = drawSize,
                    ),
                )
            }
        }
        return tiles
    }

    /**
     * Converts a geographic coordinate to screen pixels relative to the viewport center.
     */
    fun latLonToScreenOffset(
        targetLat: Double,
        targetLon: Double,
        centerLat: Double,
        centerLon: Double,
        zoomFloat: Double,
        viewportWidthPx: Float,
        viewportHeightPx: Float,
        tileDisplaySizePx: Double = TILE_SIZE.toDouble(),
    ): Pair<Float, Float> {
        val safeTilePx = tileDisplaySizePx.coerceAtLeast(64.0)
        val clampedZoom = zoomFloat.coerceIn(MIN_ZOOM.toDouble(), MAX_ZOOM.toDouble())
        val centerPx = latLonToWorldPixel(centerLat, centerLon, clampedZoom, safeTilePx)
        val targetPx = latLonToWorldPixel(targetLat, targetLon, clampedZoom, safeTilePx)
        val worldSize = safeTilePx * 2.0.pow(clampedZoom)
        var dx = targetPx.x - centerPx.x
        // Shortest horizontal wrap across the antimeridian
        if (dx > worldSize * 0.5) dx -= worldSize
        if (dx < -worldSize * 0.5) dx += worldSize
        val dy = targetPx.y - centerPx.y
        return Pair(
            (viewportWidthPx * 0.5 + dx).toFloat(),
            (viewportHeightPx * 0.5 + dy).toFloat(),
        )
    }

    /**
     * Applies a simultaneous pan + pinch-zoom transform anchored at [focalX]/[focalY] in viewport pixels,
     * keeping the geographic location under the user's fingers stationary while zooming.
     */
    fun panAndZoomAroundFocalPoint(
        centerLat: Double,
        centerLon: Double,
        currentZoom: Double,
        zoomScaleFactor: Double,
        panDx: Double,
        panDy: Double,
        focalX: Double,
        focalY: Double,
        viewportWidthPx: Double,
        viewportHeightPx: Double,
        tileDisplaySizePx: Double = TILE_SIZE.toDouble(),
    ): Triple<Double, Double, Double> {
        val safeTilePx = tileDisplaySizePx.coerceAtLeast(64.0)
        val zoomDelta = if (zoomScaleFactor > 0.0 && zoomScaleFactor != 1.0) {
            ln(zoomScaleFactor) / ln(2.0)
        } else {
            0.0
        }
        val nextZoom = (currentZoom + zoomDelta).coerceIn(MIN_ZOOM.toDouble(), MAX_ZOOM.toDouble())
        val appliedScale = 2.0.pow(nextZoom - currentZoom)

        val oldCenterPx = latLonToWorldPixel(centerLat, centerLon, currentZoom, safeTilePx)
        val dxFromCenter = focalX - (viewportWidthPx * 0.5)
        val dyFromCenter = focalY - (viewportHeightPx * 0.5)

        val focalWorldNewX = (oldCenterPx.x + dxFromCenter) * appliedScale
        val focalWorldNewY = (oldCenterPx.y + dyFromCenter) * appliedScale

        val newCenterPxX = focalWorldNewX - (dxFromCenter + panDx)
        val newCenterPxY = focalWorldNewY - (dyFromCenter + panDy)
        val newCenter = worldPixelToLatLon(newCenterPxX, newCenterPxY, nextZoom, safeTilePx)
        return Triple(newCenter.latitude, newCenter.longitude, nextZoom)
    }
}
