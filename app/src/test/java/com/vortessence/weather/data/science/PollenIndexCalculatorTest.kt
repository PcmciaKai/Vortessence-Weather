package com.vortessence.weather.data.science

import com.vortessence.weather.core.model.HourlyPollenPoint
import com.vortessence.weather.core.model.PollenData
import com.vortessence.weather.core.model.PollenGroup
import com.vortessence.weather.core.model.PollenSensitivity
import com.vortessence.weather.core.model.PollenType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class PollenIndexCalculatorTest {

    @Test
    fun speciesThresholdsReflectBiologicalPotency() {
        // 0 grains/m³ is always None (0); trace positive value is at least 1 (Low)
        assertEquals(0, PollenIndexCalculator.subIndex(PollenType.BIRCH, 0.0))
        assertEquals(PollenRiskBand.NONE, PollenIndexCalculator.bandForIndex(0))
        assertTrue(PollenIndexCalculator.subIndex(PollenType.BIRCH, 0.4) >= 1)

        // Same 25 grains/m³: Ragweed is HIGH (>20), Grass is MODERATE (11..30), Birch is MODERATE (16..60)
        val ragweedIdx = PollenIndexCalculator.subIndex(PollenType.RAGWEED, 25.0)
        val grassIdx = PollenIndexCalculator.subIndex(PollenType.GRASS, 25.0)
        val birchIdx = PollenIndexCalculator.subIndex(PollenType.BIRCH, 25.0)

        assertTrue("Expected ragweed ($ragweedIdx) > grass ($grassIdx)", ragweedIdx > grassIdx)
        assertTrue("Expected grass ($grassIdx) > birch ($birchIdx)", grassIdx > birchIdx)
        assertEquals(PollenRiskBand.HIGH, PollenIndexCalculator.bandForIndex(ragweedIdx))
        assertEquals(PollenRiskBand.MODERATE, PollenIndexCalculator.bandForIndex(grassIdx))
        assertEquals(PollenRiskBand.MODERATE, PollenIndexCalculator.bandForIndex(birchIdx))
    }

    @Test
    fun sensitivityScalingAdjustsNonZeroCountsAndPreservesZero() {
        // 0 grains/m³ stays 0 even for SEVERE sensitivity
        assertEquals(0, PollenIndexCalculator.subIndex(PollenType.BIRCH, 0.0, PollenSensitivity.SEVERE))

        val moderate = PollenIndexCalculator.subIndex(PollenType.BIRCH, 60.0, PollenSensitivity.MODERATE)
        val mild = PollenIndexCalculator.subIndex(PollenType.BIRCH, 60.0, PollenSensitivity.MILD)
        val severe = PollenIndexCalculator.subIndex(PollenType.BIRCH, 60.0, PollenSensitivity.SEVERE)

        assertEquals(50, moderate)
        assertEquals(35, mild)
        assertEquals(68, severe)

        // Very high values clamp cleanly at 100
        assertEquals(100, PollenIndexCalculator.subIndex(PollenType.RAGWEED, 500.0, PollenSensitivity.SEVERE))
    }

    @Test
    fun personalModeUsesTrackedAllergensAndFlagsUntrackedActivity() {
        val values = mapOf(
            PollenType.BIRCH to 180.0, // High tree pollen
            PollenType.GRASS to 0.0,
            PollenType.RAGWEED to 0.0,
        )
        val profile = mapOf(PollenType.GRASS to PollenSensitivity.MODERATE)

        val personal = PollenIndexCalculator.computeComposite(values, profile, personalMode = true)
        assertTrue(personal.isPersonalMode)
        assertEquals(0, personal.index)
        assertEquals(PollenRiskBand.NONE, personal.band)
        assertTrue(personal.dominantTypes.isEmpty())
        assertTrue(personal.hasActiveUntracked)
        assertEquals(PollenType.BIRCH, personal.highestUntrackedType)

        // Switching to All mode immediately surfaces Birch as dominant allergen
        val all = PollenIndexCalculator.computeComposite(values, profile, personalMode = false)
        assertFalse(all.isPersonalMode)
        assertEquals(PollenRiskBand.HIGH, all.band)
        assertEquals(listOf(PollenType.BIRCH), all.dominantTypes)
    }

    @Test
    fun emptyProfileFallsBackToGeneralModeAndMaxDominantScore() {
        val values = mapOf(
            PollenType.ALDER to 0.0,
            PollenType.BIRCH to 120.0,
            PollenType.GRASS to 0.0,
            PollenType.MUGWORT to 0.0,
            PollenType.OLIVE to 0.0,
            PollenType.RAGWEED to 0.0,
        )
        val summary = PollenIndexCalculator.computeComposite(values, emptyMap(), personalMode = true)
        assertFalse(summary.isPersonalMode)
        assertEquals(PollenIndexCalculator.subIndex(PollenType.BIRCH, 120.0), summary.index)
        assertEquals(listOf(PollenType.BIRCH), summary.dominantTypes)
    }

    @Test
    fun groupSummariesReturnThreeCanonicalGroupsWithTrackingFlags() {
        val values = mapOf(
            PollenType.ALDER to 5.0,
            PollenType.BIRCH to 90.0,
            PollenType.GRASS to 25.0,
            PollenType.RAGWEED to 30.0,
        )
        val profile = mapOf(
            PollenType.BIRCH to PollenSensitivity.MODERATE,
            PollenType.GRASS to PollenSensitivity.SEVERE,
        )

        val groups = PollenIndexCalculator.computeGroupSummaries(values, profile, personalMode = true)
        assertEquals(listOf(PollenGroup.TREES, PollenGroup.GRASS, PollenGroup.WEEDS), groups.map { it.group })

        assertTrue(groups[0].isTracked)
        assertEquals(PollenType.BIRCH, groups[0].dominantType)

        assertTrue(groups[1].isTracked)
        assertEquals(PollenType.GRASS, groups[1].dominantType)
        assertEquals(
            PollenIndexCalculator.subIndex(PollenType.GRASS, 25.0, PollenSensitivity.SEVERE),
            groups[1].index,
        )

        assertFalse(groups[2].isTracked)
        assertEquals(0, groups[2].index)
        assertNull(groups[2].dominantType)
    }

    @Test
    fun dailyOutlookComputesPeakPerLocalDayAndCapsAtFourDays() {
        val zone = ZoneId.of("Europe/Berlin")
        val startDay = LocalDate.of(2026, 4, 15)
        val hourly = (-1..4).flatMap { dayOffset ->
            val date = startDay.plusDays(dayOffset.toLong())
            val midday = date.atTime(14, 0).atZone(zone).toEpochSecond()
            val night = date.atTime(3, 0).atZone(zone).toEpochSecond()
            val peakBirch = when (dayOffset) {
                0 -> 60.0   // idx 50
                1 -> 200.0  // idx 75
                2 -> 15.0   // idx 25
                else -> 0.0
            }
            listOf(
                HourlyPollenPoint(night, birch = peakBirch * 0.2),
                HourlyPollenPoint(midday, birch = peakBirch),
            )
        }

        val outlook = PollenIndexCalculator.computeDailyOutlook(
            hourly = hourly,
            timezoneId = "Europe/Berlin",
            todayDateIso = "2026-04-15",
            sensitivities = emptyMap(),
            personalMode = false,
            maxDays = 4,
        )

        assertEquals(4, outlook.size)
        assertEquals(listOf("2026-04-15", "2026-04-16", "2026-04-17", "2026-04-18"), outlook.map { it.localDateIso })
        assertEquals(50, outlook[0].peakIndex)
        assertEquals(75, outlook[1].peakIndex)
        assertEquals(25, outlook[2].peakIndex)
        assertEquals(0, outlook[3].peakIndex)
        assertNull(outlook[3].dominantType)
    }

    @Test
    fun offSeasonDetectionChecksBothCurrentAndNext24Hours() {
        val zeroCurrent = PollenData(
            fetchedAtEpochSec = 1_000L,
            alder = 0.0,
            birch = 0.0,
            grass = 0.0,
            mugwort = 0.0,
            olive = 0.0,
            ragweed = 0.0,
        )
        val zeroHourly = listOf(
            HourlyPollenPoint(1_000L, birch = 0.0, grass = 0.0),
            HourlyPollenPoint(4_600L, birch = 0.0, grass = 0.0),
        )
        assertTrue(PollenIndexCalculator.isOffSeason(zeroCurrent, zeroHourly))

        val risingLater = listOf(
            HourlyPollenPoint(1_000L, birch = 0.0),
            HourlyPollenPoint(4_600L, birch = 8.0),
        )
        assertFalse(PollenIndexCalculator.isOffSeason(zeroCurrent, risingLater))
    }

    @Test
    fun clampedIndexTiesBreakByUnroundedSeverityAndPeakNeverDropsBelowCurrent() {
        // Both Alder and Birch clamp to 100, but Birch is far higher concentration
        val extreme = mapOf(
            PollenType.ALDER to 410.0,
            PollenType.BIRCH to 900.0,
        )
        val composite = PollenIndexCalculator.computeComposite(extreme, emptyMap(), personalMode = false)
        assertEquals(100, composite.index)
        assertEquals(listOf(PollenType.BIRCH, PollenType.ALDER), composite.dominantTypes)

        val groups = PollenIndexCalculator.computeGroupSummaries(extreme, emptyMap(), personalMode = false)
        assertEquals(PollenType.BIRCH, groups.first { it.group == PollenGroup.TREES }.dominantType)

        // When current reading (115) exceeds all hourly points (110), 24h peak must reflect 115
        val readings = PollenIndexCalculator.computeSpeciesReadings(
            values = mapOf(PollenType.BIRCH to 115.0),
            upcoming24h = listOf(
                HourlyPollenPoint(1_000L, birch = 110.0),
                HourlyPollenPoint(4_600L, birch = 95.0),
            ),
            sensitivities = emptyMap(),
            personalMode = false,
            referenceEpochSec = 1_000L,
        )
        assertEquals(115.0, readings.single().peakGrains24h!!, 1e-6)
        assertEquals(1_000L, readings.single().peakEpoch24h)

        // Non-finite NaN measurement alone must not mark PollenData as having valid measurements
        assertFalse(PollenData(fetchedAtEpochSec = 1_000L, birch = Double.NaN).hasAnyMeasurement)
    }
}
