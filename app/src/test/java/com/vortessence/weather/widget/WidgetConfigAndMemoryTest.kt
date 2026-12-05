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
    fun widgetMemoryCap_clampsBitmapDimensionsUnderAndroid17Limit() {
        // Standard 1080x2400 display cap = 6 * 1080 * 2400 = 15,552,000 bytes
        val standardCap = 6L * 1080L * 2400L
        val normalSide = WidgetBitmapRenderer.computeSafeSquareSizePx(
            desiredSidePx = 240,
            memoryCapBytes = standardCap,
            distinctImageCount = 2,
        )
        assertEquals(240, normalSide)

        // Tight constrained display cap (e.g. 200 KB total across 2 bitmaps -> 100 KB each)
        val tightSide = WidgetBitmapRenderer.computeSafeSquareSizePx(
            desiredSidePx = 240,
            memoryCapBytes = 200_000L,
            distinctImageCount = 2,
        )
        assertTrue(tightSide < 240)
        assertTrue(tightSide.toLong() * tightSide.toLong() * 4L <= 100_000L)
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
}
