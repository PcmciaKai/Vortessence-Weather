package com.vortessence.weather.widget

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetConfigAndMemoryTest {

    @Test
    fun hourlySlots_roundTripEncodesAndDecodesSanitizedValues() {
        val slots = listOf(
            WidgetHourlySlot("14:00", "21°C"),
            WidgetHourlySlot("15:00", "22°C"),
            WidgetHourlySlot("16:00", "20°C"),
            WidgetHourlySlot("17:00", "18°C"),
            WidgetHourlySlot("18:00", "17°C"), // truncated beyond 4
        )
        val encoded = WidgetPrefsKeys.encodeHourlySlots(slots)
        val decoded = WidgetPrefsKeys.decodeHourlySlots(encoded)
        assertEquals(4, decoded.size)
        assertEquals("14:00", decoded[0].timeLabel)
        assertEquals("21°C", decoded[0].tempLabel)
        assertEquals("17:00", decoded[3].timeLabel)
        assertEquals("18°C", decoded[3].tempLabel)
    }

    @Test
    fun widgetMemoryCap_clampsSquareAndRectBitmapDimensionsUnderAndroid17Limit() {
        // Standard 1080x2400 display cap = 6 * 1080 * 2400 = 15,552,000 bytes
        val standardCap = 6L * 1080L * 2400L
        val normalSide = WidgetBitmapRenderer.computeSafeSquareSizePx(
            desiredSidePx = 240,
            memoryCapBytes = standardCap,
            distinctImageCount = 3,
        )
        assertEquals(240, normalSide)

        // Tight constrained display cap (e.g. 200 KB total across 2 bitmaps -> 100 KB each)
        val tightSide = WidgetBitmapRenderer.computeSafeSquareSizePx(
            desiredSidePx = 240,
            memoryCapBytes = 200_000L,
            distinctImageCount = 2,
        )
        assertTrue(tightSide < 240)
        assertTrue((tightSide.toLong() * tightSide.toLong() * 4L) <= 100_000L)

        // Rectangular diagonal pill aspect ratio preserved and memory-bounded
        val rectNormal = WidgetBitmapRenderer.computeSafeRectSizePx(
            aspectWidth = 210f,
            aspectHeight = 140f,
            maxSidePx = 240,
            memoryCapBytes = standardCap,
            distinctImageCount = 3,
        )
        assertEquals(240, rectNormal.first)
        assertEquals(160, rectNormal.second)

        val rectTight = WidgetBitmapRenderer.computeSafeRectSizePx(
            aspectWidth = 210f,
            aspectHeight = 140f,
            maxSidePx = 240,
            memoryCapBytes = 120_000L,
            distinctImageCount = 3,
        )
        assertTrue((rectTight.first.toLong() * rectTight.second.toLong() * 4L) <= 40_000L)
    }

    @Test
    fun expressivePolygons_generateValidNormalizedBoundsForAllShapes() {
        for (shape in WidgetShapeStyle.entries) {
            val poly = WidgetBitmapRenderer.buildExpressivePolygon(shape)
            val bounds = poly.calculateBounds()
            assertTrue("Shape $shape left >= -0.01", bounds[0] >= -0.01f)
            assertTrue("Shape $shape top >= -0.01", bounds[1] >= -0.01f)
            assertTrue("Shape $shape right <= 1.01", bounds[2] <= 1.01f)
            assertTrue("Shape $shape bottom <= 1.01", bounds[3] <= 1.01f)
            assertTrue("Shape $shape non-empty width", bounds[2] - bounds[0] > 0.2f)
            assertTrue("Shape $shape non-empty height", bounds[3] - bounds[1] > 0.2f)
        }
    }

    @Test
    fun legacyThemePreferences_migrateCleanlyToSolidAndPinnedThemeMode() {
        val lightMigrated = WidgetPrefsKeys.resolveThemeAndMode(rawTheme = "LIGHT", rawThemeMode = null)
        assertEquals(WidgetBackgroundTheme.SURFACE, lightMigrated.first)
        assertEquals(WidgetThemeMode.LIGHT, lightMigrated.second)

        val darkMigrated = WidgetPrefsKeys.resolveThemeAndMode(rawTheme = "DARK", rawThemeMode = null)
        assertEquals(WidgetBackgroundTheme.SURFACE, darkMigrated.first)
        assertEquals(WidgetThemeMode.DARK, darkMigrated.second)

        val accentDark = WidgetPrefsKeys.resolveThemeAndMode(rawTheme = "ACCENT", rawThemeMode = "DARK")
        assertEquals(WidgetBackgroundTheme.ACCENT, accentDark.first)
        assertEquals(WidgetThemeMode.DARK, accentDark.second)

        val defaultPrefs = WidgetPrefsKeys.resolveThemeAndMode(rawTheme = null, rawThemeMode = null)
        assertEquals(WidgetBackgroundTheme.DYNAMIC, defaultPrefs.first)
        assertEquals(WidgetThemeMode.SYSTEM, defaultPrefs.second)
    }

    @Test
    fun sizePercent_clampsToSupportedRange() {
        assertEquals(WidgetPrefsKeys.DEFAULT_SIZE_PERCENT, WidgetPrefsKeys.clampSizePercent(null))
        assertEquals(WidgetPrefsKeys.MIN_SIZE_PERCENT, WidgetPrefsKeys.clampSizePercent(50))
        assertEquals(WidgetPrefsKeys.MAX_SIZE_PERCENT, WidgetPrefsKeys.clampSizePercent(160))
        assertEquals(95, WidgetPrefsKeys.clampSizePercent(95))
    }

    @Test
    fun diagonalPillGeometry_adaptsCleanlyAcrossArbitraryAspectRatiosAndSizeSliders() {
        val sizes = listOf(
            140f to 140f, // 2x2 square
            220f to 100f, // 2x1 / 3x1 wide diagonal
            210f to 140f, // 3x2 landscape
            140f to 210f, // 2x3 portrait
            280f to 140f, // 4x2 wide
        )
        val scales = listOf(75, 100, 115)

        for (dim in sizes) {
            val w = dim.first
            val h = dim.second
            for (scale in scales) {
                val geom = WidgetBitmapRenderer.computeDiagonalPillGeometry(w, h, scale)
                assertEquals(w * 0.5f, geom.centerX, 0.01f)
                assertEquals(h * 0.5f, geom.centerY, 0.01f)
                assertTrue("Length exceeds thickness for ${w}x$h @ $scale%", geom.length > geom.thickness)
                assertTrue("Angle tilts bottom-left to top-right", geom.rotationDegrees < 0f && geom.rotationDegrees > -90f)

                // Edge-anchored cap alignment: TopEnd box centered at (w - marginX - R, marginY + R)
                assertEquals(w - geom.marginX - geom.cornerRadius, geom.topRightLobeCenterX, 0.01f)
                assertEquals(geom.marginY + geom.cornerRadius, geom.topRightLobeCenterY, 0.01f)

                // Edge-anchored cap alignment: BottomStart box centered at (marginX + R, h - marginY - R)
                assertEquals(geom.marginX + geom.cornerRadius, geom.bottomLeftLobeCenterX, 0.01f)
                assertEquals(h - geom.marginY - geom.cornerRadius, geom.bottomLeftLobeCenterY, 0.01f)

                // Non-overlap separation guarantee between icon and temperature across all aspect ratios
                val iconSize = minOf(geom.thickness * 0.74f, geom.centerDistance * 0.70f)
                val tempSp = minOf(geom.thickness * 0.44f, geom.centerDistance * 0.40f)
                assertTrue(
                    "Non-overlapping clearance for ${w}x$h @ $scale%",
                    (iconSize * 0.50f) + (tempSp * 0.60f) < geom.centerDistance,
                )
            }
        }

        // Higher sizePercent produces a plumper pill filling more of the slot
        val compact = WidgetBitmapRenderer.computeDiagonalPillGeometry(140f, 140f, 75)
        val full = WidgetBitmapRenderer.computeDiagonalPillGeometry(140f, 140f, 100)
        val extraFull = WidgetBitmapRenderer.computeDiagonalPillGeometry(140f, 140f, 115)
        assertTrue(full.thickness > compact.thickness)
        assertTrue(extraFull.thickness > full.thickness)
        assertTrue(compact.marginX > full.marginX)
        assertTrue(full.marginX > extraFull.marginX)
    }
}
