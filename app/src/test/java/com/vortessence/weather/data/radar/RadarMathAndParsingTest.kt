package com.vortessence.weather.data.radar

import com.vortessence.weather.ui.radar.DEFAULT_RADAR_ZOOM
import com.vortessence.weather.ui.radar.formatRelativeRadarOffset
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.roundToInt

class RadarMathAndParsingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        isLenient = true
    }

    @Test
    fun webMercator_roundTripPreservesCoordinates() {
        val berlinLat = 52.5200
        val berlinLon = 13.4050
        val zoom = 7.5
        val px = WebMercatorMath.latLonToWorldPixel(berlinLat, berlinLon, zoom)
        val back = WebMercatorMath.worldPixelToLatLon(px.x, px.y, zoom)
        assertEquals(berlinLat, back.latitude, 1e-5)
        assertEquals(berlinLon, back.longitude, 1e-5)
    }

    @Test
    fun webMercator_mapToRadarTileSourceCropsParentWhenOverZoomed() {
        // At zoom 7 (<= MAX_RADAR_TILE_ZOOM), returns full 256x256 tile
        val native = WebMercatorMath.mapToRadarTileSource(basemapZ = 7, basemapX = 68, basemapY = 41)
        assertEquals(7, native.zoom)
        assertEquals(68, native.x)
        assertEquals(41, native.y)
        assertEquals(0, native.srcLeft)
        assertEquals(0, native.srcTop)
        assertEquals(256, native.srcSize)

        // At zoom 9 (2 levels above 7 -> 4x4 sub-quadrants of 64px each)
        // basemapX = 68*4 + 3 = 275, basemapY = 41*4 + 2 = 166
        val cropped = WebMercatorMath.mapToRadarTileSource(basemapZ = 9, basemapX = 275, basemapY = 166)
        assertEquals(7, cropped.zoom)
        assertEquals(68, cropped.x)
        assertEquals(41, cropped.y)
        assertEquals(192, cropped.srcLeft)
        assertEquals(128, cropped.srcTop)
        assertEquals(64, cropped.srcSize)
    }

    @Test
    fun webMercator_parentTileFallbackComputesCorrectQuadrant() {
        assertNull(WebMercatorMath.parentTileFallback(WebMercatorMath.MIN_ZOOM, 4, 2))

        val fallback = WebMercatorMath.parentTileFallback(z = 7, x = 67, y = 43)
        assertNotNull(fallback)
        assertEquals(6, fallback!!.zoom)
        assertEquals(33, fallback.x)
        assertEquals(21, fallback.y)
        assertEquals(128, fallback.srcLeft)
        assertEquals(128, fallback.srcTop)
        assertEquals(128, fallback.srcSize)
    }

    @Test
    fun webMercator_strictBorderClampingPreventsPanningPastWorldEdges() {
        val vpW = 1080.0
        val vpH = 2200.0
        val tilePx = 512.0

        // Dragging aggressively North-West (panDx = +50_000, panDy = +50_000) stops at top-left border
        val nw = WebMercatorMath.panAndZoomAroundFocalPoint(
            centerLat = 50.0,
            centerLon = 8.0,
            currentZoom = 5.0,
            zoomScaleFactor = 1.0,
            panDx = 50_000.0,
            panDy = 50_000.0,
            focalX = vpW * 0.5,
            focalY = vpH * 0.5,
            viewportWidthPx = vpW,
            viewportHeightPx = vpH,
            tileDisplaySizePx = tilePx,
        )
        val nwCenterPx = WebMercatorMath.latLonToWorldPixel(nw.first, nw.second, nw.third, tilePx)
        assertEquals(vpW * 0.5, nwCenterPx.x, 1.0)
        assertEquals(vpH * 0.5, nwCenterPx.y, 1.0)

        // Dragging aggressively South-East (panDx = -50_000, panDy = -50_000) stops at bottom-right border
        val se = WebMercatorMath.panAndZoomAroundFocalPoint(
            centerLat = -20.0,
            centerLon = 100.0,
            currentZoom = 5.0,
            zoomScaleFactor = 1.0,
            panDx = -50_000.0,
            panDy = -50_000.0,
            focalX = vpW * 0.5,
            focalY = vpH * 0.5,
            viewportWidthPx = vpW,
            viewportHeightPx = vpH,
            tileDisplaySizePx = tilePx,
        )
        val worldSize = tilePx * Math.pow(2.0, se.third)
        val seCenterPx = WebMercatorMath.latLonToWorldPixel(se.first, se.second, se.third, tilePx)
        assertEquals(worldSize - vpW * 0.5, seCenterPx.x, 1.0)
        assertEquals(worldSize - vpH * 0.5, seCenterPx.y, 1.0)

        // All visible tiles remain strictly inside [0, 2^z) and cover the full viewport
        val tiles = WebMercatorMath.computeVisibleTiles(
            centerLat = nw.first,
            centerLon = nw.second,
            zoomFloat = nw.third,
            viewportWidthPx = vpW.toFloat(),
            viewportHeightPx = vpH.toFloat(),
            tileDisplaySizePx = tilePx,
        )
        assertTrue(tiles.isNotEmpty())
        assertTrue(tiles.all { it.x in 0 until 32 && it.y in 0 until 32 })
        assertTrue(tiles.minOf { it.screenLeft } <= 1f)
        assertTrue(tiles.minOf { it.screenTop } <= 1f)

        // Effective min zoom always ensures worldSize >= max(vpW, vpH) even at 256px tile size
        val minZ = WebMercatorMath.effectiveMinZoom(vpW, vpH, 256.0)
        assertTrue(256.0 * Math.pow(2.0, minZ) >= vpH - 0.1)
    }

    @Test
    fun webMercator_hiDpiTileDisplaySizeReducesVisibleTileCountAndPreservesFocalZoom() {
        val rawTiles = WebMercatorMath.computeVisibleTiles(
            centerLat = 50.13,
            centerLon = 8.92,
            zoomFloat = 7.0,
            viewportWidthPx = 1200f,
            viewportHeightPx = 2670f,
            tileDisplaySizePx = 256.0,
        )
        val scaledTiles = WebMercatorMath.computeVisibleTiles(
            centerLat = 50.13,
            centerLon = 8.92,
            zoomFloat = 6.0,
            viewportWidthPx = 1200f,
            viewportHeightPx = 2670f,
            tileDisplaySizePx = 512.0,
        )
        assertTrue("Expected ~4x fewer tiles at 512px display size", scaledTiles.size * 3 <= rawTiles.size)

        // Focal-point pinch zoom at 512px display size keeps geo point stationary under fingers
        val vpW = 1200.0
        val vpH = 2670.0
        val focalX = 320.0
        val focalY = 740.0
        val oldCenterPx = WebMercatorMath.latLonToWorldPixel(50.13, 8.92, 6.0, 512.0)
        val geoUnderFinger = WebMercatorMath.worldPixelToLatLon(
            oldCenterPx.x + (focalX - vpW * 0.5),
            oldCenterPx.y + (focalY - vpH * 0.5),
            6.0,
            512.0,
        )
        val (newLat, newLon, newZoom) = WebMercatorMath.panAndZoomAroundFocalPoint(
            centerLat = 50.13,
            centerLon = 8.92,
            currentZoom = 6.0,
            zoomScaleFactor = 1.5,
            panDx = 0.0,
            panDy = 0.0,
            focalX = focalX,
            focalY = focalY,
            viewportWidthPx = vpW,
            viewportHeightPx = vpH,
            tileDisplaySizePx = 512.0,
        )
        val (screenXAfter, screenYAfter) = WebMercatorMath.latLonToScreenOffset(
            targetLat = geoUnderFinger.latitude,
            targetLon = geoUnderFinger.longitude,
            centerLat = newLat,
            centerLon = newLon,
            zoomFloat = newZoom,
            viewportWidthPx = vpW.toFloat(),
            viewportHeightPx = vpH.toFloat(),
            tileDisplaySizePx = 512.0,
        )
        assertEquals(focalX.toFloat(), screenXAfter, 0.5f)
        assertEquals(focalY.toFloat(), screenYAfter, 0.5f)
    }

    @Test
    fun rainViewerParseTimeline_ordersPastAndNowcastAndSelectsLatestObserved() {
        val sample = """
            {
              "version": "2.0",
              "generated": 1781524800,
              "host": "https://tilecache.rainviewer.com",
              "radar": {
                "past": [
                  {"time": 1781523600, "path": "/v2/radar/1781523600"},
                  {"time": 1781523000, "path": "/v2/radar/1781523000"},
                  {"time": 1781524200, "path": "/v2/radar/1781524200"}
                ],
                "nowcast": [
                  {"time": 1781524800, "path": "/v2/radar/nowcast_1"},
                  {"time": 1781525400, "path": "/v2/radar/nowcast_2"}
                ]
              }
            }
        """.trimIndent()

        val timeline = RainViewerRadarClient.parseTimeline(sample, json)
        assertEquals(5, timeline.frames.size)
        assertEquals(2, timeline.latestObservedIndex)
        assertEquals(1781524200L, timeline.latestObservedFrame?.epochSec)
        assertEquals(RadarFrameKind.PAST, timeline.frames[0].kind)
        assertEquals(RadarFrameKind.PAST, timeline.frames[2].kind)
        assertEquals(RadarFrameKind.FORECAST, timeline.frames[3].kind)
        assertTrue(timeline.hasForecastFrames)

        val tileUrl = RainViewerRadarClient.radarTileUrl(timeline.host, timeline.frames[2], 7, 68, 41)
        assertEquals(
            "https://tilecache.rainviewer.com/v2/radar/1781524200/256/7/68/41/2/1_0.png",
            tileUrl,
        )
    }

    @Test
    fun rainViewerParseTimeline_handlesMissingNowcastGracefully() {
        val sample = """
            {
              "generated": 1781524800,
              "host": "https://tilecache.rainviewer.com",
              "radar": {
                "past": [
                  {"time": 1781523600, "path": "/v2/radar/1781523600"},
                  {"time": 1781524200, "path": "/v2/radar/1781524200"}
                ]
              }
            }
        """.trimIndent()

        val timeline = RainViewerRadarClient.parseTimeline(sample, json)
        assertEquals(2, timeline.frames.size)
        assertEquals(1, timeline.latestObservedIndex)
        assertFalse(timeline.hasForecastFrames)
    }

    @Test
    fun formatRelativeRadarOffset_formatsPastLatestAndForecastLabels() {
        val latest = 1781524200L
        assertEquals(
            "-20m ago",
            formatRelativeRadarOffset(RadarFrame(latest - 1200L, "/p", RadarFrameKind.PAST), latest),
        )
        assertEquals(
            "Latest observed",
            formatRelativeRadarOffset(RadarFrame(latest, "/p", RadarFrameKind.PAST), latest),
        )
        assertEquals(
            "+30m forecast",
            formatRelativeRadarOffset(RadarFrame(latest + 1800L, "/f", RadarFrameKind.FORECAST), latest),
        )
    }

    @Test
    fun webMercator_pinchZoomKeepsGeographicPointUnderFocalPointStationary() {
        val vpW = 1000.0
        val vpH = 1600.0
        val focalX = 250.0
        val focalY = 400.0
        val initialLat = 52.52
        val initialLon = 13.405
        val initialZoom = 6.0

        // Geographic location under focal point BEFORE zooming 2x
        val oldCenterPx = WebMercatorMath.latLonToWorldPixel(initialLat, initialLon, initialZoom)
        val geoUnderFinger = WebMercatorMath.worldPixelToLatLon(
            oldCenterPx.x + (focalX - vpW * 0.5),
            oldCenterPx.y + (focalY - vpH * 0.5),
            initialZoom,
        )

        val (newLat, newLon, newZoom) = WebMercatorMath.panAndZoomAroundFocalPoint(
            centerLat = initialLat,
            centerLon = initialLon,
            currentZoom = initialZoom,
            zoomScaleFactor = 2.0,
            panDx = 0.0,
            panDy = 0.0,
            focalX = focalX,
            focalY = focalY,
            viewportWidthPx = vpW,
            viewportHeightPx = vpH,
        )

        assertEquals(7.0, newZoom, 1e-6)
        val (screenXAfter, screenYAfter) = WebMercatorMath.latLonToScreenOffset(
            targetLat = geoUnderFinger.latitude,
            targetLon = geoUnderFinger.longitude,
            centerLat = newLat,
            centerLon = newLon,
            zoomFloat = newZoom,
            viewportWidthPx = vpW.toFloat(),
            viewportHeightPx = vpH.toFloat(),
        )
        assertEquals(focalX.toFloat(), screenXAfter, 0.5f)
        assertEquals(focalY.toFloat(), screenYAfter, 0.5f)
    }

    @Test
    fun basemapAndLabelsTileUrls_useKeylessEsriGrayCanvasWithZYXOrder() {
        val lightBase = RainViewerRadarClient.basemapTileUrl(z = 6, x = 34, y = 21, darkStyle = false)
        assertEquals(
            "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Light_Gray_Base/MapServer/tile/6/21/34",
            lightBase,
        )
        val darkBase = RainViewerRadarClient.basemapTileUrl(z = 6, x = 34, y = 21, darkStyle = true)
        assertEquals(
            "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/6/21/34",
            darkBase,
        )
        val darkLabels = RainViewerRadarClient.labelsTileUrl(z = 6, x = 34, y = 21, darkStyle = true)
        assertEquals(
            "https://services.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Reference/MapServer/tile/6/21/34",
            darkLabels,
        )
        assertFalse(lightBase.contains("cartocdn"))
        assertFalse(lightBase.contains("geodatenzentrum"))
    }

    @Test
    fun radarColorEnhancer_remapsBeigeDrizzleToVividCyanAndDetectsEmptyTiles() {
        // Transparent tile -> false
        val empty = IntArray(16) { 0 }
        assertFalse(RadarColorEnhancer.enhancePixelsInPlace(empty))

        // RainViewer murky beige-grey light rain: (146, 136, 113, a=100) -> vivid sky-cyan (B > G > R)
        val beigeLightRain = (100 shl 24) or (146 shl 16) or (136 shl 8) or 113
        val enhancedLight = RadarColorEnhancer.enhanceArgb(beigeLightRain)
        val outA = (enhancedLight ushr 24) and 0xFF
        val outR = (enhancedLight ushr 16) and 0xFF
        val outG = (enhancedLight ushr 8) and 0xFF
        val outB = enhancedLight and 0xFF
        assertTrue("Alpha should be boosted for legibility: $outA", outA > 130)
        assertTrue("Remapped light rain should be vivid cyan-blue (B > G > R), got ($outR,$outG,$outB)", outB > outG && outG > outR)

        // Heavy storm yellow (#FFEE00, a=255) -> preserved untouched
        val stormYellow = (0xFF shl 24) or (0xFF shl 16) or (0xEE shl 8) or 0x00
        assertEquals(stormYellow, RadarColorEnhancer.enhanceArgb(stormYellow))

        // Deep navy (#004768) -> brighter cobalt, monotonically approaching bright azure (#00A3E0)
        val deepNavy = (0xFF shl 24) or (0x00 shl 16) or (0x47 shl 8) or 0x68
        val midBlue = (0xFF shl 24) or (0x00 shl 16) or (0x77 shl 8) or 0xAA
        val brightAzure = (0xFF shl 24) or (0x00 shl 16) or (0xA3 shl 8) or 0xE0
        val enhancedNavy = RadarColorEnhancer.enhanceArgb(deepNavy)
        val enhancedMid = RadarColorEnhancer.enhanceArgb(midBlue)
        val enhancedAzure = RadarColorEnhancer.enhanceArgb(brightAzure)
        assertTrue((enhancedNavy and 0xFF) > 0x80)
        assertTrue((enhancedNavy and 0xFF) < (enhancedMid and 0xFF))
        assertTrue((enhancedMid and 0xFF) < (enhancedAzure and 0xFF))
        assertEquals(brightAzure, enhancedAzure)
    }

    @Test
    fun webMercator_adjacentVisibleTilesShareExactEdgesAcrossFractionalZooms() {
        val testZooms = listOf(5.5, 6.0, 6.37, 7.0, 7.83, 8.42, 9.19, 10.0)
        for (zoom in testZooms) {
            val tiles = WebMercatorMath.computeVisibleTiles(
                centerLat = 50.1109,
                centerLon = 8.6821,
                zoomFloat = zoom,
                viewportWidthPx = 1080f,
                viewportHeightPx = 2400f,
                tileDisplaySizePx = 512.0,
            )
            assertTrue("Expected non-empty tiles at zoom $zoom", tiles.isNotEmpty())
            val byCoord = tiles.associateBy { it.x to it.y }
            for (tile in tiles) {
                byCoord[(tile.x + 1) to tile.y]?.let { rightNeighbor ->
                    assertEquals(
                        "Horizontal edge mismatch at zoom $zoom for (${tile.x},${tile.y})",
                        tile.screenRight,
                        rightNeighbor.screenLeft,
                        0f,
                    )
                    assertEquals(
                        "Rounded horizontal seam gap/overlap at zoom $zoom",
                        tile.screenRight.roundToInt(),
                        rightNeighbor.screenLeft.roundToInt(),
                    )
                }
                byCoord[tile.x to (tile.y + 1)]?.let { bottomNeighbor ->
                    assertEquals(
                        "Vertical edge mismatch at zoom $zoom for (${tile.x},${tile.y})",
                        tile.screenBottom,
                        bottomNeighbor.screenTop,
                        0f,
                    )
                    assertEquals(
                        "Rounded vertical seam gap/overlap at zoom $zoom",
                        tile.screenBottom.roundToInt(),
                        bottomNeighbor.screenTop.roundToInt(),
                    )
                }
            }
        }
    }

    @Test
    fun webMercator_maxTileZoomEmitsWholeOverZoomedRadarTilesAlignedToBasemap() {
        // Frankfurt (50.1109, 8.6821) sits just east of the z=7 x=66/67 seam at lon=8.4375
        val basemapTiles = WebMercatorMath.computeVisibleTiles(
            centerLat = 50.1109,
            centerLon = 8.6821,
            zoomFloat = 10.0,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            tileDisplaySizePx = 512.0,
        )
        val radarTiles = WebMercatorMath.computeVisibleTiles(
            centerLat = 50.1109,
            centerLon = 8.6821,
            zoomFloat = 10.0,
            viewportWidthPx = 1080f,
            viewportHeightPx = 2400f,
            tileDisplaySizePx = 512.0,
            maxTileZoom = WebMercatorMath.MAX_RADAR_TILE_ZOOM,
        )

        assertTrue(basemapTiles.all { it.z == 10 })
        assertTrue(radarTiles.all { it.z == WebMercatorMath.MAX_RADAR_TILE_ZOOM })
        assertTrue(
            "Expected far fewer native radar tiles (${radarTiles.size}) than z=10 basemap tiles (${basemapTiles.size})",
            radarTiles.size < basemapTiles.size,
        )
        // Each z=7 tile at z=10 with 512px display size spans exactly 8 * 512 = 4096px
        assertTrue(radarTiles.all { it.drawSize == 4096f })

        // Every basemap tile's bounds must fall inside its parent zoom-7 radar tile bounds
        val radarByCoord = radarTiles.associateBy { it.x to it.y }
        for (bt in basemapTiles) {
            val parent = radarByCoord[(bt.x shr 3) to (bt.y shr 3)]
            assertNotNull("Missing parent radar tile for (${bt.x},${bt.y})", parent)
            assertTrue(bt.screenLeft >= parent!!.screenLeft - 0.5f)
            assertTrue(bt.screenRight <= parent.screenRight + 0.5f)
            assertTrue(bt.screenTop >= parent.screenTop - 0.5f)
            assertTrue(bt.screenBottom <= parent.screenBottom + 0.5f)
        }
        // Adjacent zoom-7 radar tiles share exact edges with zero overlap
        for (rt in radarTiles) {
            radarByCoord[(rt.x + 1) to rt.y]?.let { rightNeighbor ->
                assertEquals(rt.screenRight.roundToInt(), rightNeighbor.screenLeft.roundToInt())
            }
        }
    }

    @Test
    fun defaultRadarZoom_matchesMaxZoom() {
        assertEquals(WebMercatorMath.MAX_ZOOM.toDouble(), DEFAULT_RADAR_ZOOM, 0.0)
    }
}
