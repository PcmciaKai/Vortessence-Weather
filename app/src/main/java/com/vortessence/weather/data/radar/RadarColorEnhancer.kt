package com.vortessence.weather.data.radar

import kotlin.math.roundToInt

/**
 * Pure-Kotlin pixel color enhancer for RainViewer Universal Blue (scheme 2) radar tiles.
 *
 * RainViewer's free 2026 Universal Blue palette renders very light precipitation / drizzle
 * (5–19 dBZ) in desaturated beige-grey (`#636159`–`#DED097`, alpha 20–190), which appears
 * almost grayscale when alpha-blended over dark basemaps. It also uses dark navy (`#004768`)
 * for moderate-heavy rain that can blend into dark-mode map backgrounds.
 *
 * This enhancer remaps:
 * 1. The desaturated beige-grey light-rain band into a smooth, vivid sky-cyan ramp
 *    (`#78D7FF` -> `#88E0F5`) that transitions seamlessly into RainViewer's `#88DDEE` band.
 * 2. Deep navy (`#004768`..`#0077AA`) into higher-contrast cobalt/azure blue so heavy rain
 *    remains unmistakable over dark basemaps.
 * 3. Preserves yellow, orange, red, and magenta storm cores intact.
 *
 * Also detects completely transparent tiles in the same single pass so the cache can store a
 * tiny 1x1 sentinel bitmap instead of wasting 256 KB on empty tiles.
 */
object RadarColorEnhancer {

    /**
     * Enhances a single ARGB_8888 pixel value.
     */
    fun enhanceArgb(argb: Int): Int {
        val a = (argb ushr 24) and 0xFF
        if (a == 0) return 0

        val r = (argb ushr 16) and 0xFF
        val g = (argb ushr 8) and 0xFF
        val b = argb and 0xFF

        // 1. Murky beige-grey drizzle / light-rain band (a = 20..190, R >= G >= B, low saturation)
        if ((a <= 205) && (r >= g) && (g >= b) && ((r - b) <= 85)) {
            val t = ((a - 20f) / 170f).coerceIn(0f, 1f)
            val outR = lerpInt(112, 136, t)
            val outG = lerpInt(212, 224, t)
            val outB = lerpInt(255, 245, t)
            val outA = lerpInt(100, 228, t)
            return packArgb(outA, outR, outG, outB)
        }

        // 2. Deep-to-medium blue rain (#004768..#00A3E0): smooth monotonic luminance lift
        //    so deep cobalt (#004768) pops clearly over dark basemaps and transitions seamlessly
        //    into RainViewer's bright cyan-blue (#00A3E0..#88DDEE) with zero banding.
        if ((a == 255) && (r <= 12) && (b > g) && (b in 95..225)) {
            val t = ((b - 104f) / (224f - 104f)).coerceIn(0f, 1f)
            val outR = lerpInt(14, 0, t)
            val outG = lerpInt(96, 163, t)
            val outB = lerpInt(168, 224, t)
            return packArgb(255, outR, outG, outB)
        }

        return argb
    }

    /**
     * Enhances all pixels of an ARGB_8888 pixel buffer in place.
     *
     * @return `true` if at least one non-transparent precipitation pixel exists, `false` if empty.
     */
    fun enhancePixelsInPlace(pixels: IntArray): Boolean {
        var hasVisiblePixels = false
        for (i in pixels.indices) {
            val raw = pixels[i]
            if ((raw ushr 24) != 0) {
                hasVisiblePixels = true
                pixels[i] = enhanceArgb(raw)
            }
        }
        return hasVisiblePixels
    }

    private fun lerpInt(start: Int, end: Int, t: Float): Int =
        (start + (end - start) * t).roundToInt().coerceIn(0, 255)

    private fun packArgb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a and 0xFF) shl 24) or ((r and 0xFF) shl 16) or ((g and 0xFF) shl 8) or (b and 0xFF)
}
