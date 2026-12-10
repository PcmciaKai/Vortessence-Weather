package com.vortessence.weather.ui.weather.components

import com.vortessence.weather.core.model.WeatherCondition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class StylizedWeatherBackgroundTest {

    @Test
    fun starPoolHasNoDiagonalAlignmentAndCoversSkyEvenly() {
        val stars = generateStarPool()
        assertTrue("Expected rich starfield", stars.size >= 80)

        val meanX = stars.map { it.xFrac.toDouble() }.average()
        val meanY = stars.map { it.yFrac.toDouble() }.average()
        var cov = 0.0
        var varX = 0.0
        var varY = 0.0
        for (star in stars) {
            val dx = star.xFrac - meanX
            val dy = star.yFrac - meanY
            cov += dx * dy
            varX += dx * dx
            varY += dy * dy
        }
        val correlation = cov / sqrt(varX * varY)
        assertTrue("Stars should not correlate diagonally (r=$correlation)", abs(correlation) < 0.25)

        // Previously x + y mod 1 collapsed onto a single line (0.13); ensure wide histogram coverage.
        val buckets = IntArray(8)
        for (star in stars) {
            val diagSum = positiveMod((star.xFrac + star.yFrac).toDouble(), 1.0)
            buckets[(diagSum * buckets.size).toInt().coerceIn(0, buckets.lastIndex)]++
        }
        assertTrue(
            "Diagonal sum buckets should all be populated: ${buckets.contentToString()}",
            buckets.all { it >= 3 },
        )
    }

    @Test
    fun brightAnchorStarsKeepVisualSeparation() {
        val anchors = generateStarPool().take(12)
        for (i in anchors.indices) {
            for (j in i + 1 until anchors.size) {
                var dx = abs(anchors[i].xFrac - anchors[j].xFrac)
                if (dx > 0.5f) dx = 1f - dx
                val dy = anchors[i].yFrac - anchors[j].yFrac
                val dist = sqrt(dx * dx + dy * dy)
                assertTrue("Anchor stars $i and $j overlap too closely (dist=$dist)", dist >= 0.14f)
            }
        }
    }

    @Test
    fun wrappedCoordinateMovesContinuouslyAcrossOldTwelveSecondBoundaries() {
        val viewport = 1080f
        val margin = 140f
        val span = viewport + margin * 2f
        val velocity = 423.7
        val dt = 1.0 / 60.0
        val checkpoints = listOf(11.98, 23.98, 59.98, 3600.0, 86_400.0)

        for (start in checkpoints) {
            var prev = wrappedCoordinate(0.37, start, velocity, viewport, margin)
            for (step in 1..5) {
                val curr = wrappedCoordinate(0.37, start + step * dt, velocity, viewport, margin)
                var toroidalDelta = abs(curr - prev)
                if (toroidalDelta > span * 0.5f) toroidalDelta = span - toroidalDelta
                assertEquals(velocity * dt, toroidalDelta.toDouble(), 0.25)
                prev = curr
            }
        }
    }

    @Test
    fun starTwinkleIsSmoothAcrossArbitraryTimestamps() {
        val stars = generateStarPool()
        val dt = 1.0 / 60.0
        val checkpoints = listOf(0.0, 12.0 - dt, 24.0 - dt, 37.0 - dt, 1000.0)
        for (star in stars) {
            for (t in checkpoints) {
                val a = starTwinkleFactor(star, t)
                val b = starTwinkleFactor(star, t + dt)
                assertTrue("Twinkle out of range: $a", a in 0f..1f)
                assertTrue("Twinkle out of range: $b", b in 0f..1f)
                assertTrue("Twinkle jumped discontinuously (${abs(b - a)}) at t=$t", abs(b - a) < 0.08f)
            }
        }
    }

    @Test
    fun shootingStarAndLightningEnvelopesStayBoundedAndSilentAtCycleSeam() {
        assertEquals(0f, shootingStarEnvelope(0f), 1e-6f)
        assertEquals(0f, shootingStarEnvelope(1f), 1e-6f)
        assertEquals(1f, shootingStarEnvelope(0.22f), 1e-4f)

        for (event in ShootingStarSchedule) {
            assertTrue(event.startSec > 0.5)
            assertTrue(event.startSec + event.durationSec < SHOOTING_STAR_CYCLE_SEC - 0.5)
        }
        for (event in LightningSchedule) {
            assertEquals(0f, lightningIntensity(event, 0.0), 1e-6f)
            assertEquals(0f, lightningIntensity(event, LIGHTNING_CYCLE_SEC), 1e-6f)
            var peak = 0f
            for (step in 0..100) {
                val t = event.startSec + (event.durationSec * step) / 100.0
                val v = lightningIntensity(event, t)
                assertTrue("Lightning intensity out of range: $v", v in 0f..1f)
                if (v > peak) peak = v
            }
            assertTrue("Expected visible flash peak for $event, got $peak", peak > 0.5f)
        }
    }

    @Test
    fun sunRayAngularFalloffIsSymmetricAndFeathersSmoothlyToZero() {
        assertEquals(1f, sunRayAngularFalloff(0f), 1e-6f)
        assertEquals(0f, sunRayAngularFalloff(-1f), 1e-6f)
        assertEquals(0f, sunRayAngularFalloff(1f), 1e-6f)
        assertEquals(0f, sunRayAngularFalloff(1.5f), 1e-6f)

        var prev = sunRayAngularFalloff(0f)
        for (step in 1..10) {
            val u = step / 10f
            val pos = sunRayAngularFalloff(u)
            val neg = sunRayAngularFalloff(-u)
            assertEquals("Falloff must be symmetric at u=$u", pos, neg, 1e-6f)
            assertTrue("Falloff must strictly decrease at u=$u ($pos >= $prev)", pos < prev)
            prev = pos
        }
        assertTrue("Outer flank should already be nearly invisible", sunRayAngularFalloff(0.85f) < 0.02f)
    }

    @Test
    fun allSkyPalettesUseOpaqueCardScrim() {
        for (condition in WeatherCondition.entries) {
            for (isDay in listOf(true, false)) {
                val palette = skyPaletteFor(condition, isDay)
                assertEquals(
                    "cardScrim must stay opaque for $condition (isDay=$isDay)",
                    1f,
                    palette.cardScrim.alpha,
                    0f,
                )
            }
        }
    }
}
