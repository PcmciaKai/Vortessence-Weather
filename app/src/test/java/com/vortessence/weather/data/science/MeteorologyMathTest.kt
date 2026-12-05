package com.vortessence.weather.data.science

import com.vortessence.weather.core.model.PressureTrend
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MeteorologyMathTest {

    @Test
    fun dewPointMatchesPhysicalValues() {
        val saturated = MeteorologyMath.dewPointC(20.0, 100.0)!!
        assertEquals(20.0, saturated, 0.05)

        val moderate = MeteorologyMath.dewPointC(20.0, 50.0)!!
        assertEquals(9.3, moderate, 0.2)

        assertNull(MeteorologyMath.dewPointC(Double.NaN, 50.0))
    }

    @Test
    fun apparentTemperatureRespondsToHumidityAndWind() {
        val warmHumid = MeteorologyMath.apparentTemperatureC(30.0, 80.0, 5.0)
        assertTrue("Expected warm humid feels-like > 30°C, was $warmHumid", warmHumid > 30.0)

        val coldWindy = MeteorologyMath.apparentTemperatureC(2.0, 40.0, 36.0)
        assertTrue("Expected cold windy feels-like < 2°C, was $coldWindy", coldWindy < 2.0)
    }

    @Test
    fun circularMeanWrapsAroundNorthCleanly() {
        val north = MeteorologyMath.weightedCircularMeanDeg(listOf(355.0 to 1.0, 5.0 to 1.0))!!
        assertTrue("Expected ~0°, was $north", north < 0.5 || north > 359.5)

        val weighted = MeteorologyMath.weightedCircularMeanDeg(listOf(0.0 to 3.0, 90.0 to 1.0))!!
        assertTrue("Expected angle closer to 0° than 45°, was $weighted", weighted in 15.0..25.0)

        val opposing = MeteorologyMath.weightedCircularMeanDeg(listOf(0.0 to 1.0, 180.0 to 1.0))
        assertNull(opposing)
    }

    @Test
    fun pressureTrendDetectsRisingFallingAndSteady() {
        assertEquals(PressureTrend.RISING, MeteorologyMath.pressureTrend(1010.0, 1011.5))
        assertEquals(PressureTrend.FALLING, MeteorologyMath.pressureTrend(1010.0, 1008.8))
        assertEquals(PressureTrend.STEADY, MeteorologyMath.pressureTrend(1010.0, 1010.4))
        assertEquals(PressureTrend.UNKNOWN, MeteorologyMath.pressureTrend(null, 1010.0))
    }

    @Test
    fun moonPhaseMatchesKnownNewAndFullMoons() {
        val refNewMoon = 947_182_440L
        val phaseNew = MeteorologyMath.moonPhaseFraction(refNewMoon)
        assertEquals(0.0, phaseNew, 0.001)
        assertEquals(0.0, MeteorologyMath.moonIlluminationPercent(phaseNew), 0.1)
        assertEquals("New Moon", MeteorologyMath.moonPhaseName(phaseNew))

        val halfMonthSec = (29.530588853 / 2.0 * 86400.0).toLong()
        val phaseFull = MeteorologyMath.moonPhaseFraction(refNewMoon + halfMonthSec)
        assertEquals(0.5, phaseFull, 0.01)
        assertEquals(100.0, MeteorologyMath.moonIlluminationPercent(phaseFull), 0.5)
        assertEquals("Full Moon", MeteorologyMath.moonPhaseName(phaseFull))
    }

    @Test
    fun buildSunMoonDataComputesSolarNoonAndDaylightDelta() {
        val data = MeteorologyMath.buildSunMoonData(
            nowEpochSec = 1_764_850_000L,
            sunriseEpochSec = 1_764_830_000L,
            sunsetEpochSec = 1_764_860_000L,
            daylightDurationSec = 30_000L,
            tomorrowDaylightDurationSec = 29_900L,
        )
        assertNotNull(data)
        assertEquals(1_764_845_000L, data!!.solarNoonEpochSec)
        assertEquals(-100L, data.daylightDeltaFromYesterdaySec)
        assertNotNull(data.nextMajorMoonPhaseName)
        assertNotNull(data.nextMajorMoonPhaseEpochSec)
    }

    @Test
    fun buildSunMoonDataComputesBerlinWinterGoldenHourFullDarkAndMoonrise() {
        // 2026-12-04 in Berlin (52.52°N, 13.405°E, Europe/Berlin UTC+1)
        // Sunrise ~07:57 CET (06:57 UTC = 1796367420), Sunset ~15:54 CET (14:54 UTC = 1796396040)
        val sunrise = 1_796_367_420L
        val sunset = 1_796_396_040L
        val noon = 1_796_381_730L
        val data = MeteorologyMath.buildSunMoonData(
            nowEpochSec = noon,
            sunriseEpochSec = sunrise,
            sunsetEpochSec = sunset,
            daylightDurationSec = sunset - sunrise,
            tomorrowDaylightDurationSec = sunset - sunrise - 120L,
            latitude = 52.52,
            longitude = 13.405,
            timezoneId = "Europe/Berlin",
        )!!

        // Morning Blue Hour (-12° to -6°) and Morning Golden Hour (-6° to +6°)
        val astroDawn = data.astronomicalDawnEpochSec
        val nauticalDawn = data.nauticalDawnEpochSec
        val civilDawn = data.civilDawnEpochSec
        val morningGoldenEnd = data.morningGoldenHourEndEpochSec
        assertNotNull("Expected astronomical dawn in Berlin winter", astroDawn)
        assertNotNull("Expected nautical dawn (morning blue hour start)", nauticalDawn)
        assertNotNull("Expected civil dawn (morning blue/golden boundary)", civilDawn)
        assertNotNull("Expected morning golden hour end (+6°)", morningGoldenEnd)
        assertTrue(
            "Expected strict morning sequence: astroDawn < nauticalDawn < civilDawn < sunrise < morningGoldenEnd < noon",
            astroDawn!! < nauticalDawn!! &&
                nauticalDawn < civilDawn!! &&
                civilDawn < sunrise &&
                sunrise < morningGoldenEnd!! &&
                morningGoldenEnd < noon,
        )

        // Evening Golden Hour (+6° to -6°), Evening Blue Hour (-6° to -12°), and Full Dark (-18°)
        val goldenStart = data.eveningGoldenHourStartEpochSec!!
        val civilDusk = data.civilDuskEpochSec!!
        val nauticalDusk = data.nauticalDuskEpochSec!!
        val fullDark = data.astronomicalDuskEpochSec!!
        assertTrue(
            "Expected strict evening sequence: noon < goldenStart < sunset < civilDusk < nauticalDusk < fullDark",
            noon < goldenStart &&
                goldenStart < sunset &&
                sunset < civilDusk &&
                civilDusk < nauticalDusk &&
                nauticalDusk < fullDark,
        )
        assertTrue("Full darkness within 3h of sunset", fullDark - sunset in 3600L..10_800L)

        // Moonrise or moonset should be computed for a normal day
        assertTrue(
            "Expected moonrise or moonset on Dec 4, 2026",
            data.moonriseEpochSec != null || data.moonsetEpochSec != null,
        )
    }

    @Test
    fun buildSunMoonDataHandlesBerlinMidsummerWhiteNights() {
        // 2026-06-21 summer solstice in Berlin: sun stays above -18° all night
        val sunrise = 1_782_009_780L // ~04:43 CEST
        val sunset = 1_782_070_440L  // ~21:34 CEST
        val data = MeteorologyMath.buildSunMoonData(
            nowEpochSec = (sunrise + sunset) / 2L,
            sunriseEpochSec = sunrise,
            sunsetEpochSec = sunset,
            daylightDurationSec = sunset - sunrise,
            tomorrowDaylightDurationSec = sunset - sunrise,
            latitude = 52.52,
            longitude = 13.405,
            timezoneId = "Europe/Berlin",
        )!!
        assertNotNull("Expected civil dusk on summer solstice", data.civilDuskEpochSec)
        assertNull("Expected no astronomical full darkness on Berlin summer solstice", data.astronomicalDuskEpochSec)
    }

    @Test
    fun nextMajorMoonPhaseAlternatesBetweenFullAndNewMoon() {
        val refNewMoon = 947_182_440L
        // 3 days after New Moon -> next major phase is Full Moon (~11.8 days away)
        val afterNew = MeteorologyMath.nextMajorMoonPhase(refNewMoon + 3 * 86_400L)
        assertEquals("Full Moon", afterNew.first)
        assertTrue(afterNew.second > refNewMoon + 10 * 86_400L)

        // 20 days after New Moon (past Full Moon) -> next major phase is New Moon (~9.5 days away)
        val afterFull = MeteorologyMath.nextMajorMoonPhase(refNewMoon + 20 * 86_400L)
        assertEquals("New Moon", afterFull.first)
        assertTrue(afterFull.second > refNewMoon + 28 * 86_400L)
    }
}
