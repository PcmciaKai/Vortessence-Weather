package com.vortessence.weather.ui.weather.components

import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.ErrorBandMode
import com.vortessence.weather.core.model.PrecipitationUnit
import com.vortessence.weather.core.model.WeatherProviderId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class PrecipWhiskerHelpersTest {

    private fun spreading(
        median: Double,
        min: Double,
        max: Double,
        stdDev: Double? = null,
    ): EnsembleValue = EnsembleValue(
        weightedMean = median,
        min = min,
        max = max,
        byProvider = mapOf(
            WeatherProviderId.OPEN_METEO_ECMWF to min,
            WeatherProviderId.OPEN_METEO_GFS to max,
        ),
        stdDev = stdDev,
    )

    @Test
    fun computePrecipMaxMmIgnoresNonFiniteValuesAndRespectsFloor() {
        val poisoned = EnsembleValue(
            weightedMean = Double.NaN,
            min = 0.0,
            max = Double.POSITIVE_INFINITY,
            byProvider = mapOf(
                WeatherProviderId.MET_NORWAY to Double.NaN,
                WeatherProviderId.BRIGHT_SKY_DWD to 1.0,
            ),
        )
        val valid = spreading(median = 3.5, min = 1.0, max = 7.2)

        assertEquals(
            7.2,
            computePrecipMaxMm(sequenceOf(poisoned, valid, null), ErrorBandMode.MIN_MAX, minFloorMm = 2.0),
            1e-6,
        )
        assertEquals(
            5.0,
            computePrecipMaxMm(sequenceOf(poisoned, null), ErrorBandMode.MIN_MAX, minFloorMm = 5.0),
            1e-6,
        )
    }

    @Test
    fun whiskerVisibilityMatchesRenderedBarsAndAvoidsTraceDryInflation() {
        val traceDry = spreading(median = 0.0, min = 0.0, max = 0.06)
        val stormDay = spreading(median = 18.0, min = 15.0, max = 20.0)

        // Quiet day (maxMm = 2.0): 0.06 / 2.0 = 0.03 >= 0.012 -> visible, drawn to true scale (not minBarPx)
        assertTrue(hasVisiblePrecipWhisker(traceDry, ErrorBandMode.MIN_MAX, minUpperMm = 0.05, maxMm = 2.0))
        val quietBars = buildCachedPrecipBars(
            count = 1,
            maxMm = 2.0,
            maxBarPx = 100f,
            minBarPx = 4f,
            barMinMm = 0.01,
            whiskerMinUpperMm = 0.05,
            errorBandMode = ErrorBandMode.MIN_MAX,
            ensembleAt = { traceDry },
        )
        assertTrue(quietBars.hasWhisker(0))
        assertEquals(0f, quietBars.whiskerLowHeights[0], 1e-4f)
        assertEquals(3f, quietBars.whiskerHighHeights[0], 1e-4f)

        // Storm day (maxMm = 20.0): 0.06 / 20.0 = 0.003 < 0.012 -> suppressed (matches legend predicate)
        assertFalse(hasVisiblePrecipWhisker(traceDry, ErrorBandMode.MIN_MAX, minUpperMm = 0.05, maxMm = 20.0))
        assertTrue(hasVisiblePrecipWhisker(stormDay, ErrorBandMode.MIN_MAX, minUpperMm = 0.05, maxMm = 20.0))
        val stormBars = buildCachedPrecipBars(
            count = 2,
            maxMm = 20.0,
            maxBarPx = 100f,
            minBarPx = 4f,
            barMinMm = 0.01,
            whiskerMinUpperMm = 0.05,
            errorBandMode = ErrorBandMode.MIN_MAX,
            ensembleAt = { if (it == 0) traceDry else stormDay },
        )
        assertFalse(stormBars.hasWhisker(0))
        assertTrue(stormBars.hasWhisker(1))
    }

    @Test
    fun formatPrecipSpreadRangeSuppressesDuplicateRoundedLabelsAndHonorsLocale() {
        // 0.0 mm and 0.08 mm both round to "0.00 in"
        val tinyInches = spreading(median = 0.02, min = 0.0, max = 0.08)
        assertNull(
            formatPrecipSpreadRange(tinyInches, ErrorBandMode.MIN_MAX, 0.05, PrecipitationUnit.INCHES, Locale.US),
        )

        // 10.1 mm and 10.4 mm both round to "10 mm"
        val sameWholeMm = spreading(median = 10.2, min = 10.1, max = 10.4)
        assertNull(
            formatPrecipSpreadRange(sameWholeMm, ErrorBandMode.MIN_MAX, 0.05, PrecipitationUnit.MM, Locale.US),
        )

        // Distinct values honor locale decimal separator
        val distinct = spreading(median = 0.3, min = 0.0, max = 0.5)
        assertEquals(
            "0 mm – 0.5 mm",
            formatPrecipSpreadRange(distinct, ErrorBandMode.MIN_MAX, 0.05, PrecipitationUnit.MM, Locale.US),
        )
        assertEquals(
            "0 mm – 0,5 mm",
            formatPrecipSpreadRange(distinct, ErrorBandMode.MIN_MAX, 0.05, PrecipitationUnit.MM, Locale.GERMANY),
        )
    }

    @Test
    fun buildCachedPrecipBarsClampsToMaxBarPxAndPreservesTrueWhiskerScale() {
        val tinyBarWithSpread = spreading(median = 0.02, min = 0.0, max = 0.06)
        val tinyCanvas = buildCachedPrecipBars(
            count = 1,
            maxMm = 2.0,
            maxBarPx = 2f,
            minBarPx = 4f,
            barMinMm = 0.01,
            whiskerMinUpperMm = 0.05,
            errorBandMode = ErrorBandMode.MIN_MAX,
            ensembleAt = { tinyBarWithSpread },
        )
        assertEquals(2f, tinyCanvas.medianHeights[0], 1e-4f)
        assertTrue(tinyCanvas.whiskerHighHeights[0] <= 2f)

        // When bar height is lifted to minBarPx (4px), whisker stays at true scale (0.06 / 2.0 * 100 = 3px)
        val normalCanvas = buildCachedPrecipBars(
            count = 1,
            maxMm = 2.0,
            maxBarPx = 100f,
            minBarPx = 4f,
            barMinMm = 0.01,
            whiskerMinUpperMm = 0.05,
            errorBandMode = ErrorBandMode.MIN_MAX,
            ensembleAt = { tinyBarWithSpread },
        )
        assertEquals(4f, normalCanvas.medianHeights[0], 1e-4f)
        assertEquals(0f, normalCanvas.whiskerLowHeights[0], 1e-4f)
        assertEquals(3f, normalCanvas.whiskerHighHeights[0], 1e-4f)
    }

    @Test
    fun precipBarWidthsStayWithinSpacingAndEdgeBounds() {
        val chartW = 136f
        val count = 48
        val step = chartW / (count - 1)
        val hourlyNarrow = computeHourlyPrecipBarWidth(chartWidthPx = chartW, count = count, padHPx = 22f)
        assertTrue(hourlyNarrow > 0f)
        assertTrue(hourlyNarrow < step)
        assertTrue(hourlyNarrow <= 44f)

        val totalW = 200f
        val days = 16
        val gridPad = 4f
        val colW = totalW / days
        val dailyNarrow = computeDailyPrecipBarWidth(totalWidthPx = totalW, count = days, gridPadHPx = gridPad)
        assertTrue(dailyNarrow > 0f)
        assertTrue(colW * 0.5f - dailyNarrow * 0.5f >= gridPad - 1e-4f)
        assertEquals(0f, computeDailyPrecipBarWidth(totalWidthPx = 80f, count = 16, gridPadHPx = 4f), 1e-4f)
    }

    @Test
    fun uvRoundingMatchesSeverityLabelAndColorAtBoundaries() {
        assertEquals("0.0", formatUvValue(-0.02, Locale.US))
        assertEquals("Low", uvSeverityLabel(2.94))
        assertEquals("3.0", formatUvValue(2.95, Locale.US))
        assertEquals("Moderate", uvSeverityLabel(2.95))
        assertEquals(uvColor(3.0), uvColor(2.95))
        assertEquals("High", uvSeverityLabel(5.96))
        assertEquals(uvColor(6.0), uvColor(5.96))
        assertEquals("Very High", uvSeverityLabel(7.95))
        assertEquals(uvColor(8.0), uvColor(7.95))
        assertEquals("Extreme", uvSeverityLabel(10.95))
        assertEquals(uvColor(11.0), uvColor(10.95))
        assertEquals(uvColor(null), uvColor(Double.NaN))
    }

    @Test
    fun formatEnsembleSpreadRangeSuppressesIdenticalRoundedBounds() {
        val tinyUvSpread = spreading(median = 0.02, min = 0.01, max = 0.04)
        assertNull(formatEnsembleSpreadRange(tinyUvSpread, ErrorBandMode.MIN_MAX) { formatUvValue(it, Locale.US) })

        val realUvSpread = spreading(median = 2.4, min = 2.1, max = 2.8)
        assertEquals(
            "2.1 – 2.8",
            formatEnsembleSpreadRange(realUvSpread, ErrorBandMode.MIN_MAX) { formatUvValue(it, Locale.US) },
        )
    }
}
