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
}
