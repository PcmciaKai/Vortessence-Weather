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
    fun sizePercent_clampsToSupportedRangeAndMapsSlotFillMonotonically() {
        assertEquals(WidgetPrefsKeys.DEFAULT_SIZE_PERCENT, WidgetPrefsKeys.clampSizePercent(null))
        assertEquals(WidgetPrefsKeys.MIN_SIZE_PERCENT, WidgetPrefsKeys.clampSizePercent(20))
        assertEquals(WidgetPrefsKeys.MAX_SIZE_PERCENT, WidgetPrefsKeys.clampSizePercent(160))
        assertEquals(50, WidgetPrefsKeys.clampSizePercent(50))
        assertEquals(125, WidgetPrefsKeys.clampSizePercent(125))
        assertEquals(95, WidgetPrefsKeys.clampSizePercent(95))

        val fill50 = WidgetBitmapRenderer.computeSlotFillFraction(50)
        val fill75 = WidgetBitmapRenderer.computeSlotFillFraction(75)
        val fill100 = WidgetBitmapRenderer.computeSlotFillFraction(100)
        val fill125 = WidgetBitmapRenderer.computeSlotFillFraction(125)
        assertEquals(0.50f, fill50, 0.001f)
        assertEquals(0.88f, fill100, 0.001f)
        assertEquals(1.00f, fill125, 0.001f)
        assertTrue(fill50 < fill75 && fill75 < fill100 && fill100 < fill125)

        for (shape in WidgetShapeStyle.entries) {
            val safe = WidgetBitmapRenderer.shapeSafeContentBoxFractions(shape)
            assertTrue("Safe width fraction inside shape for $shape", safe.first in 0.55f..0.85f)
            assertTrue("Safe height fraction inside shape for $shape", safe.second in 0.55f..0.85f)
        }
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
        val scales = listOf(50, 75, 100, 125)

        for (dim in sizes) {
            val w = dim.first
            val h = dim.second
            for (scale in scales) {
                val fillFrac = WidgetBitmapRenderer.computeSlotFillFraction(scale)
                val innerW = w * fillFrac
                val innerH = h * fillFrac
                val geom = WidgetBitmapRenderer.computeDiagonalPillGeometry(innerW, innerH, scale)
                assertEquals(innerW * 0.5f, geom.centerX, 0.01f)
                assertEquals(innerH * 0.5f, geom.centerY, 0.01f)
                assertTrue("Length exceeds thickness for ${w}x$h @ $scale%", geom.length > geom.thickness)
                assertTrue("Angle tilts bottom-left to top-right", geom.rotationDegrees < 0f && geom.rotationDegrees > -90f)

                // Edge-anchored cap alignment: TopEnd box centered at (innerW - marginX - R, marginY + R)
                assertEquals(innerW - geom.marginX - geom.cornerRadius, geom.topRightLobeCenterX, 0.01f)
                assertEquals(geom.marginY + geom.cornerRadius, geom.topRightLobeCenterY, 0.01f)

                // Edge-anchored cap alignment: BottomStart box centered at (marginX + R, innerH - marginY - R)
                assertEquals(geom.marginX + geom.cornerRadius, geom.bottomLeftLobeCenterX, 0.01f)
                assertEquals(innerH - geom.marginY - geom.cornerRadius, geom.bottomLeftLobeCenterY, 0.01f)

                // Non-overlap separation guarantee between icon and temperature across all aspect ratios & sizes
                val iconSize = minOf(geom.thickness * 0.72f, geom.centerDistance * 0.68f)
                val tempSp = minOf(geom.thickness * 0.44f, geom.centerDistance * 0.40f)
                assertTrue(
                    "Non-overlapping clearance for ${w}x$h @ $scale%",
                    (iconSize * 0.50f) + (tempSp * 0.60f) < geom.centerDistance,
                )
            }
        }

        // Higher sizePercent produces a monotonically larger, symmetrically centered pill
        val small = WidgetBitmapRenderer.computeDiagonalPillGeometry(
            140f * WidgetBitmapRenderer.computeSlotFillFraction(50),
            140f * WidgetBitmapRenderer.computeSlotFillFraction(50),
            50,
        )
        val normal = WidgetBitmapRenderer.computeDiagonalPillGeometry(
            140f * WidgetBitmapRenderer.computeSlotFillFraction(100),
            140f * WidgetBitmapRenderer.computeSlotFillFraction(100),
            100,
        )
        val maxFill = WidgetBitmapRenderer.computeDiagonalPillGeometry(
            140f * WidgetBitmapRenderer.computeSlotFillFraction(125),
            140f * WidgetBitmapRenderer.computeSlotFillFraction(125),
            125,
        )
        assertTrue(normal.thickness > small.thickness)
        assertTrue(maxFill.thickness > normal.thickness)
    }

    @Test
    fun compactOneRowDiagonalPillAt50Percent_keepsLobeInsideScaledInnerHeight() {
        // Regression test: on a 2x1 1-row widget (160dp x 76dp) at 50%, inner box is 80dp x 38dp.
        val fillFrac = WidgetBitmapRenderer.computeSlotFillFraction(50)
        val innerW = (160f * fillFrac).coerceAtLeast(16f)
        val innerH = (76f * fillFrac).coerceAtLeast(16f)
        val geom = WidgetBitmapRenderer.computeDiagonalPillGeometry(innerW, innerH, 50)
        assertEquals(38f, innerH, 0.01f)
        assertTrue(
            "Lobe diameter (${geom.thickness}) must fit strictly inside innerH ($innerH)",
            geom.thickness < innerH,
        )
        assertTrue(
            "Top-right and bottom-left lobe centers stay inside inner box",
            (geom.topRightLobeCenterY > 0f) && (geom.bottomLeftLobeCenterY < innerH),
        )
    }

    @Test
    fun expressive1x1At50Percent_fitsIconAndTemperatureWithoutVerticalClipping() {
        val diameter50 = 72f * WidgetBitmapRenderer.computeSlotFillFraction(50) // 36dp
        for (shape in WidgetShapeStyle.entries) {
            val safeFracs = WidgetBitmapRenderer.shapeSafeContentBoxFractions(shape)
            val safeW = (diameter50 * safeFracs.first).coerceAtLeast(24f)
            val safeH = (diameter50 * safeFracs.second).coerceAtLeast(24f)
            val safeMin = minOf(safeW, safeH)
            val iconSize = (safeMin * 0.38f).coerceIn(9.5f, 30f)
            val tempSp = (safeMin * 0.25f).coerceIn(8.5f, 20f)
            // Account for Android TextView ~1.35x line height with font padding
            val estimatedContentHeight = iconSize + (tempSp * 1.35f)
            assertTrue(
                "Shape $shape @ 50% 1x1 needs $estimatedContentHeight <= safeH $safeH",
                estimatedContentHeight <= safeH,
            )
        }
    }
}
