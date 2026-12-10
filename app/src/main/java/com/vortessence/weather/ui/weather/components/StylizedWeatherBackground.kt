package com.vortessence.weather.ui.weather.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import android.graphics.BlendMode as AndroidBlendMode
import android.graphics.ComposeShader
import android.graphics.RadialGradient as AndroidRadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient as AndroidSweepGradient
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.tooling.preview.Preview
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vortessence.weather.core.model.WeatherCondition
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

private const val TWO_PI = 2.0 * PI
private const val NANOS_PER_SECOND = 1_000_000_000.0
private const val MAX_FRAME_DELTA_NANOS = 50_000_000L
private const val INITIAL_SCENE_TIME_SEC = 18.0
private const val RADIAL_BASE_RADIUS = 128f
private const val CLOUD_EXTENT_X_MULTIPLIER = 1.42f
private const val MAX_STARS = 92
private const val BRIGHT_STAR_COUNT = 12
private const val MEDIUM_STAR_COUNT = 26
private const val GLINT_STAR_COUNT = 6
private const val MAX_CLOUDS = 13
private const val MAX_FOG_BANDS = 10
private const val MAX_RAIN_DROPS = 108
private const val MAX_SNOW_FLAKES = 96
private const val MAX_HAIL_PELLETS = 22
internal const val SHOOTING_STAR_CYCLE_SEC = 37.0
internal const val LIGHTNING_CYCLE_SEC = 29.0

@Immutable
data class WeatherSkyPalette(
    val top: Color,
    val middle: Color,
    val bottom: Color,
    val onSkyPrimary: Color,
    val onSkySecondary: Color,
    val cardScrim: Color,
)

// Card surfaces are pre-blended to opaque (0xFF) against each palette's middle sky stop so the
// fixed vertical gradient and animated backdrop don't shift pixel RGB values inside cards while
// scrolling (which breaks pixel-stitching scrolling screenshots such as Xiaomi Scrollshot).
private val NightThunderstormPalette = WeatherSkyPalette(
    top = Color(0xFF0B101E),
    middle = Color(0xFF161E34),
    bottom = Color(0xFF1E2842),
    onSkyPrimary = Color(0xFFF3F6FF),
    onSkySecondary = Color(0xFFC0CCE4),
    cardScrim = Color(0xFF161E31),
)

private val NightClearPalette = WeatherSkyPalette(
    top = Color(0xFF070F22),
    middle = Color(0xFF10203E),
    bottom = Color(0xFF172B4D),
    onSkyPrimary = Color(0xFFF3F7FF),
    onSkySecondary = Color(0xFFC2D4F0),
    cardScrim = Color(0xFF13223D),
)

private val NightCloudyPalette = WeatherSkyPalette(
    top = Color(0xFF131B28),
    middle = Color(0xFF1F2A3B),
    bottom = Color(0xFF283446),
    onSkyPrimary = Color(0xFFF3F6FC),
    onSkySecondary = Color(0xFFC3CEE0),
    cardScrim = Color(0xFF1C2636),
)

private val NightRainPalette = WeatherSkyPalette(
    top = Color(0xFF0E1726),
    middle = Color(0xFF1A283D),
    bottom = Color(0xFF22334A),
    onSkyPrimary = Color(0xFFF3F7FF),
    onSkySecondary = Color(0xFFC0D0E8),
    cardScrim = Color(0xFF182437),
)

private val NightSnowPalette = WeatherSkyPalette(
    top = Color(0xFF162235),
    middle = Color(0xFF24354E),
    bottom = Color(0xFF304460),
    onSkyPrimary = Color(0xFFF5F8FF),
    onSkySecondary = Color(0xFFC8D7EE),
    cardScrim = Color(0xFF213148),
)

private val ClearDayPalette = WeatherSkyPalette(
    top = Color(0xFF1E64B5),
    middle = Color(0xFF428BD9),
    bottom = Color(0xFF79B4EC),
    onSkyPrimary = Color(0xFFFFFFFF),
    onSkySecondary = Color(0xFFE7F2FF),
    cardScrim = Color(0xFF3676BB),
)

private val PartlyCloudyDayPalette = WeatherSkyPalette(
    top = Color(0xFF2E6AA6),
    middle = Color(0xFF568FC3),
    bottom = Color(0xFF8BB3D6),
    onSkyPrimary = Color(0xFFFFFFFF),
    onSkySecondary = Color(0xFFE6F0FA),
    cardScrim = Color(0xFF4677A5),
)

private val OvercastDayPalette = WeatherSkyPalette(
    top = Color(0xFF4B5B6E),
    middle = Color(0xFF67788B),
    bottom = Color(0xFF8393A5),
    onSkyPrimary = Color(0xFFFFFFFF),
    onSkySecondary = Color(0xFFE6ECF2),
    cardScrim = Color(0xFF536273),
)

private val FogDayPalette = WeatherSkyPalette(
    top = Color(0xFF4F5F6F),
    middle = Color(0xFF6A7B8B),
    bottom = Color(0xFF8798A7),
    onSkyPrimary = Color(0xFFFFFFFF),
    onSkySecondary = Color(0xFFE8EFF5),
    cardScrim = Color(0xFF566676),
)

private val SnowDayPalette = WeatherSkyPalette(
    top = Color(0xFF4C637C),
    middle = Color(0xFF6F88A1),
    bottom = Color(0xFF9CB1C6),
    onSkyPrimary = Color(0xFFFFFFFF),
    onSkySecondary = Color(0xFFEAF2FA),
    cardScrim = Color(0xFF5A7188),
)

private val ThunderstormDayPalette = WeatherSkyPalette(
    top = Color(0xFF1F2A40),
    middle = Color(0xFF33415C),
    bottom = Color(0xFF475570),
    onSkyPrimary = Color(0xFFF6F8FF),
    onSkySecondary = Color(0xFFD0DAEE),
    cardScrim = Color(0xFF2A364D),
)

private val RainDayPalette = WeatherSkyPalette(
    top = Color(0xFF2C4563),
    middle = Color(0xFF425E7D),
    bottom = Color(0xFF5D7896),
    onSkyPrimary = Color(0xFFFFFFFF),
    onSkySecondary = Color(0xFFE0ECF8),
    cardScrim = Color(0xFF364F6B),
)

private fun isSnowCondition(condition: WeatherCondition): Boolean = when (condition) {
    WeatherCondition.SLIGHT_SNOW,
    WeatherCondition.MODERATE_SNOW,
    WeatherCondition.HEAVY_SNOW,
    WeatherCondition.SNOW_GRAINS,
    WeatherCondition.SNOW_SHOWERS -> true
    else -> false
}

private fun isFogCondition(condition: WeatherCondition): Boolean =
    (condition == WeatherCondition.FOG) || (condition == WeatherCondition.DEPOSITING_RIME_FOG)

private fun isThunderstormCondition(condition: WeatherCondition): Boolean =
    (condition == WeatherCondition.THUNDERSTORM) || (condition == WeatherCondition.THUNDERSTORM_WITH_HAIL)

private fun isHeavyRainCondition(condition: WeatherCondition): Boolean = when (condition) {
    WeatherCondition.HEAVY_RAIN,
    WeatherCondition.FREEZING_RAIN,
    WeatherCondition.HEAVY_RAIN_SHOWERS,
    WeatherCondition.THUNDERSTORM,
    WeatherCondition.THUNDERSTORM_WITH_HAIL -> true
    else -> false
}

private fun isLightDrizzleCondition(condition: WeatherCondition): Boolean = when (condition) {
    WeatherCondition.LIGHT_DRIZZLE,
    WeatherCondition.MODERATE_DRIZZLE,
    WeatherCondition.FREEZING_DRIZZLE -> true
    else -> false
}

fun skyPaletteFor(condition: WeatherCondition, isDay: Boolean): WeatherSkyPalette = when {
    !isDay && isThunderstormCondition(condition) -> NightThunderstormPalette
    !isDay && isSnowCondition(condition) -> NightSnowPalette
    !isDay && condition.isPrecipitation -> NightRainPalette
    !isDay && ((condition == WeatherCondition.OVERCAST) || isFogCondition(condition)) -> NightCloudyPalette
    !isDay -> NightClearPalette
    (condition == WeatherCondition.CLEAR) || (condition == WeatherCondition.MAINLY_CLEAR) -> ClearDayPalette
    (condition == WeatherCondition.PARTLY_CLOUDY) || (condition == WeatherCondition.UNKNOWN) -> PartlyCloudyDayPalette
    isFogCondition(condition) -> FogDayPalette
    condition == WeatherCondition.OVERCAST -> OvercastDayPalette
    isSnowCondition(condition) -> SnowDayPalette
    isThunderstormCondition(condition) -> ThunderstormDayPalette
    else -> RainDayPalette
}

private enum class PrecipIntensity { NONE, LIGHT, MODERATE, HEAVY }

@Immutable
private data class SkySceneConfig(
    val isDay: Boolean,
    val sunGlowStrength: Float = 0f,
    val sunRayStrength: Float = 0f,
    val moonGlowStrength: Float = 0f,
    val showNightAirglow: Boolean = false,
    val starCount: Int = 0,
    val starAlphaScale: Float = 0f,
    val showShootingStars: Boolean = false,
    val cloudCount: Int = 0,
    val cloudAlphaScale: Float = 0f,
    val cloudSpeedScale: Float = 1f,
    val cloudBandTopFrac: Float = 0.06f,
    val cloudBandHeightFrac: Float = 0.34f,
    val cloudAspectScale: Float = 1f,
    val cloudLightColor: Color = Color.White,
    val cloudShadeColor: Color = Color(0xFFD5E4F5),
    val cloudShadeAlpha: Float = 0.14f,
    val fogCount: Int = 0,
    val fogAlphaScale: Float = 0f,
    val fogColor: Color = Color(0xFFEAF1F7),
    val rainIntensity: PrecipIntensity = PrecipIntensity.NONE,
    val snowIntensity: PrecipIntensity = PrecipIntensity.NONE,
    val hasHail: Boolean = false,
    val hasLightning: Boolean = false,
)

private fun skySceneFor(condition: WeatherCondition, isDay: Boolean): SkySceneConfig {
    val nightLightCloud = Color(0xFF7D97BC)
    val nightShadeCloud = Color(0xFF0A111F)
    val stormLightCloud = if (isDay) Color(0xFF9CB0C7) else Color(0xFF566B8B)
    val stormShadeCloud = if (isDay) Color(0xFF1A2438) else Color(0xFF070B16)

    return when {
        isThunderstormCondition(condition) -> SkySceneConfig(
            isDay = isDay,
            cloudCount = 12,
            cloudAlphaScale = if (isDay) 0.92f else 0.85f,
            cloudSpeedScale = 1.75f,
            cloudBandTopFrac = 0.01f,
            cloudBandHeightFrac = 0.31f,
            cloudAspectScale = 0.92f,
            cloudLightColor = stormLightCloud,
            cloudShadeColor = stormShadeCloud,
            cloudShadeAlpha = 0.42f,
            rainIntensity = PrecipIntensity.HEAVY,
            hasHail = condition == WeatherCondition.THUNDERSTORM_WITH_HAIL,
            hasLightning = true,
        )

        isSnowCondition(condition) -> {
            val intensity = when (condition) {
                WeatherCondition.HEAVY_SNOW -> PrecipIntensity.HEAVY
                WeatherCondition.SLIGHT_SNOW, WeatherCondition.SNOW_GRAINS -> PrecipIntensity.LIGHT
                else -> PrecipIntensity.MODERATE
            }
            SkySceneConfig(
                isDay = isDay,
                cloudCount = 10,
                cloudAlphaScale = if (isDay) 0.70f else 0.68f,
                cloudSpeedScale = 0.95f,
                cloudBandTopFrac = 0.02f,
                cloudBandHeightFrac = 0.34f,
                cloudLightColor = if (isDay) Color(0xFFE4EEF8) else Color(0xFF839AB8),
                cloudShadeColor = if (isDay) Color(0xFF5A7088) else Color(0xFF101928),
                cloudShadeAlpha = if (isDay) 0.28f else 0.34f,
                snowIntensity = intensity,
            )
        }

        condition.isPrecipitation -> {
            val intensity = when {
                isHeavyRainCondition(condition) -> PrecipIntensity.HEAVY
                isLightDrizzleCondition(condition) -> PrecipIntensity.LIGHT
                else -> PrecipIntensity.MODERATE
            }
            SkySceneConfig(
                isDay = isDay,
                cloudCount = if (intensity == PrecipIntensity.LIGHT) 9 else 11,
                cloudAlphaScale = if (isDay) 0.82f else 0.68f,
                cloudSpeedScale = when (intensity) {
                    PrecipIntensity.LIGHT -> 1.05f
                    PrecipIntensity.MODERATE -> 1.35f
                    else -> 1.65f
                },
                cloudBandTopFrac = 0.01f,
                cloudBandHeightFrac = 0.32f,
                cloudLightColor = if (isDay) Color(0xFFD0DFEE) else Color(0xFF6980A1),
                cloudShadeColor = if (isDay) Color(0xFF283C54) else Color(0xFF0A111E),
                cloudShadeAlpha = if (isDay) 0.32f else 0.36f,
                rainIntensity = intensity,
            )
        }

        isFogCondition(condition) -> {
            val isRime = condition == WeatherCondition.DEPOSITING_RIME_FOG
            SkySceneConfig(
                isDay = isDay,
                starCount = if (isDay) 0 else 18,
                starAlphaScale = if (isDay) 0f else 0.24f,
                cloudCount = 7,
                cloudAlphaScale = if (isDay) 0.48f else 0.36f,
                cloudSpeedScale = 0.72f,
                cloudBandTopFrac = 0.02f,
                cloudBandHeightFrac = 0.36f,
                cloudAspectScale = 0.74f,
                cloudLightColor = if (isDay) Color(0xFFEBF2F7) else Color(0xFF7B90AA),
                cloudShadeColor = if (isDay) Color(0xFF5D6E7E) else Color(0xFF141E2B),
                cloudShadeAlpha = 0.18f,
                fogCount = MAX_FOG_BANDS,
                fogAlphaScale = if (isDay) 1.0f else 0.72f,
                fogColor = when {
                    isDay && isRime -> Color(0xFFE7F3FC)
                    isDay -> Color(0xFFF0F4F8)
                    isRime -> Color(0xFF9EB9D4)
                    else -> Color(0xFF8CA1BA)
                },
            )
        }

        condition == WeatherCondition.OVERCAST -> SkySceneConfig(
            isDay = isDay,
            cloudCount = MAX_CLOUDS,
            cloudAlphaScale = if (isDay) 0.84f else 0.90f,
            cloudSpeedScale = 1.15f,
            cloudBandTopFrac = 0.02f,
            cloudBandHeightFrac = 0.46f,
            cloudAspectScale = 0.96f,
            cloudLightColor = if (isDay) Color(0xFFD8E2EC) else Color(0xFF7B93B3),
            cloudShadeColor = if (isDay) Color(0xFF394859) else Color(0xFF0A101C),
            cloudShadeAlpha = if (isDay) 0.36f else 0.42f,
        )

        condition == WeatherCondition.CLEAR -> if (isDay) {
            SkySceneConfig(
                isDay = true,
                sunGlowStrength = 1.0f,
                sunRayStrength = 1.0f,
                cloudCount = 4,
                cloudAlphaScale = 0.46f,
                cloudSpeedScale = 0.72f,
                cloudBandTopFrac = 0.08f,
                cloudBandHeightFrac = 0.28f,
                cloudAspectScale = 0.56f,
                cloudLightColor = Color(0xFFFFFDF7),
                cloudShadeColor = Color(0xFFD6E9FA),
                cloudShadeAlpha = 0.06f,
            )
        } else {
            SkySceneConfig(
                isDay = false,
                moonGlowStrength = 1.0f,
                showNightAirglow = true,
                starCount = MAX_STARS,
                starAlphaScale = 1.0f,
                showShootingStars = true,
            )
        }

        condition == WeatherCondition.MAINLY_CLEAR -> if (isDay) {
            SkySceneConfig(
                isDay = true,
                sunGlowStrength = 0.92f,
                sunRayStrength = 0.78f,
                cloudCount = 7,
                cloudAlphaScale = 0.76f,
                cloudSpeedScale = 0.88f,
                cloudBandTopFrac = 0.06f,
                cloudBandHeightFrac = 0.34f,
                cloudAspectScale = 0.82f,
                cloudLightColor = Color(0xFFFFFFFF),
                cloudShadeColor = Color(0xFFC2DCF5),
                cloudShadeAlpha = 0.14f,
            )
        } else {
            SkySceneConfig(
                isDay = false,
                moonGlowStrength = 0.88f,
                showNightAirglow = true,
                starCount = 74,
                starAlphaScale = 0.94f,
                showShootingStars = true,
                cloudCount = 5,
                cloudAlphaScale = 0.56f,
                cloudSpeedScale = 0.78f,
                cloudBandTopFrac = 0.08f,
                cloudBandHeightFrac = 0.34f,
                cloudAspectScale = 0.76f,
                cloudLightColor = nightLightCloud,
                cloudShadeColor = nightShadeCloud,
                cloudShadeAlpha = 0.24f,
            )
        }

        else -> if (isDay) {
            // PARTLY_CLOUDY / UNKNOWN
            SkySceneConfig(
                isDay = true,
                sunGlowStrength = 0.76f,
                sunRayStrength = 0.54f,
                cloudCount = 10,
                cloudAlphaScale = 0.88f,
                cloudSpeedScale = 1.02f,
                cloudBandTopFrac = 0.05f,
                cloudBandHeightFrac = 0.38f,
                cloudAspectScale = 0.94f,
                cloudLightColor = Color(0xFFFFFFFF),
                cloudShadeColor = Color(0xFF8BB2D6),
                cloudShadeAlpha = 0.28f,
            )
        } else {
            SkySceneConfig(
                isDay = false,
                moonGlowStrength = 0.62f,
                showNightAirglow = true,
                starCount = 50,
                starAlphaScale = 0.80f,
                cloudCount = 8,
                cloudAlphaScale = 0.74f,
                cloudSpeedScale = 0.94f,
                cloudBandTopFrac = 0.06f,
                cloudBandHeightFrac = 0.38f,
                cloudAspectScale = 0.88f,
                cloudLightColor = nightLightCloud,
                cloudShadeColor = nightShadeCloud,
                cloudShadeAlpha = 0.32f,
            )
        }
    }
}

internal data class StarSpec(
    val xFrac: Float,
    val yFrac: Float,
    val radiusDp: Float,
    val baseAlpha: Float,
    val haloScale: Float,
    val haloAlpha: Float,
    val hasGlint: Boolean,
    val twinkleSpeedRad: Double,
    val twinkleDepth: Float,
    val phaseA: Double,
    val phaseB: Double,
    val driftSpeedFrac: Double,
    val tint: Color,
)

private data class CloudSpec(
    val xFrac: Double,
    val yFrac: Float,
    val radiusWFrac: Float,
    val aspectY: Float,
    val speedFracPerSec: Double,
    val bobAmpDp: Float,
    val bobSpeedRad: Double,
    val phase: Double,
    val layer: Int,
    val baseAlpha: Float,
    val leftLobeScale: Float,
    val rightLobeScale: Float,
)

private data class FogBandSpec(
    val xFrac: Double,
    val yFrac: Float,
    val radiusWFrac: Float,
    val aspectY: Float,
    val speedFracPerSec: Double,
    val bobAmpDp: Float,
    val bobSpeedRad: Double,
    val breatheSpeedRad: Double,
    val phase: Double,
    val baseAlpha: Float,
)

internal data class RainSpec(
    val xFrac: Double,
    val yFrac: Double,
    val depth: Float,
)

internal data class SnowSpec(
    val xFrac: Double,
    val yFrac: Double,
    val depth: Float,
    val swayAmpDp: Float,
    val swaySpeedRad: Double,
    val phaseA: Double,
    val phaseB: Double,
    val windJitter: Double,
)

private data class HailSpec(
    val xFrac: Double,
    val yFrac: Double,
    val speedFracPerSec: Double,
    val lengthDp: Float,
    val widthDp: Float,
    val alpha: Float,
)

private data class SunRaySpec(
    val baseAngleDeg: Float,
    val halfSpreadDeg: Float,
    val lengthFrac: Float,
    val swayAmpDeg: Float,
    val swaySpeedRad: Double,
    val pulseSpeedRad: Double,
    val phase: Double,
    val minAlpha: Float,
    val maxAlpha: Float,
)

internal data class ShootingStarEvent(
    val startSec: Double,
    val durationSec: Double,
    val startXFrac: Float,
    val startYFrac: Float,
    val deltaXFrac: Float,
    val deltaYFrac: Float,
    val tailFrac: Float,
)

internal data class LightningEvent(
    val startSec: Double,
    val durationSec: Double,
    val anchorXFrac: Float,
    val anchorYFrac: Float,
    val peakStrength: Float,
    val doublePulse: Boolean,
)

private data class RainParams(
    val count: Int,
    val speedMult: Double,
    val windSlope: Double,
    val minLengthDp: Float,
    val maxLengthDp: Float,
    val widthScale: Float,
    val alphaScale: Float,
)

private data class SnowParams(
    val count: Int,
    val speedMult: Double,
    val windMult: Double,
    val alphaScale: Float,
)

internal fun positiveMod(value: Double, span: Double): Double {
    if (span <= 0.0) return 0.0
    val rem = value % span
    return if (rem < 0.0) rem + span else rem
}

private fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction

private fun lerpDouble(start: Double, end: Double, fraction: Double): Double = start + (end - start) * fraction

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Deterministic SplitMix32/Murmur3 finalizer returning a uniform float in [0, 1). */
private fun hashUnit(seed: Int): Float {
    var z = seed + 0x9E3779B9.toInt()
    z = (z xor (z ushr 16)) * 0x85EBCA6B.toInt()
    z = (z xor (z ushr 13)) * 0xC2B2AE35.toInt()
    z = z xor (z ushr 16)
    return (z ushr 8) / 16_777_216f
}

private val StarWhite = Color(0xFFF6F9FF)
private val StarCoolBlue = Color(0xFFC8E0FF)
private val StarWarmCream = Color(0xFFFFE6BF)

/**
 * Generates an organic blue-noise-style starfield using Mitchell's best-candidate sampling.
 * Bright anchor stars use more candidates for even framing; faint field stars use fewer so loose
 * natural clusters and darker voids form without diagonals or grid artifacts.
 */
internal fun generateStarPool(count: Int = MAX_STARS): List<StarSpec> {
    val xs = FloatArray(count)
    val ys = FloatArray(count)
    val result = ArrayList<StarSpec>(count)

    for (i in 0 until count) {
        val candidates = when {
            i < BRIGHT_STAR_COUNT -> 12
            i < BRIGHT_STAR_COUNT + MEDIUM_STAR_COUNT -> 5
            else -> 2
        }
        var bestX = 0.5f
        var bestY = 0.5f
        var bestMinDistSq = -1f

        for (c in 0 until candidates) {
            val baseSeed = i * 97 + c * 31 + 104_729
            val cx = 0.015f + hashUnit(baseSeed) * 0.97f
            val rawY = hashUnit(baseSeed + 17)
            val cy = 0.015f + rawY.pow(1.16f) * 0.965f

            if (i == 0) {
                bestX = cx
                bestY = cy
                break
            }
            var minDistSq = Float.MAX_VALUE
            for (j in 0 until i) {
                var dx = kotlin.math.abs(cx - xs[j])
                if (dx > 0.5f) dx = 1f - dx // wrap-aware spacing across left/right drift seam
                val dy = (cy - ys[j]) * 1.15f
                val distSq = dx * dx + dy * dy
                if (distSq < minDistSq) minDistSq = distSq
            }
            if (minDistSq > bestMinDistSq) {
                bestMinDistSq = minDistSq
                bestX = cx
                bestY = cy
            }
        }

        xs[i] = bestX
        ys[i] = bestY

        val attrSeed = i * 131 + 313_337
        val uSize = hashUnit(attrSeed)
        val uAlpha = hashUnit(attrSeed + 3)
        val uPeriod = hashUnit(attrSeed + 7)
        val uDepth = hashUnit(attrSeed + 11)
        val uPhaseA = hashUnit(attrSeed + 19)
        val uPhaseB = hashUnit(attrSeed + 23)
        val uTint = hashUnit(attrSeed + 29)
        val uDrift = hashUnit(attrSeed + 37)

        val isBright = i < BRIGHT_STAR_COUNT
        val isMedium = !isBright && (i < BRIGHT_STAR_COUNT + MEDIUM_STAR_COUNT)
        val periodSec = when {
            isBright -> lerp(2.1f, 4.1f, uPeriod).toDouble()
            isMedium -> lerp(2.3f, 4.8f, uPeriod).toDouble()
            else -> lerp(1.9f, 5.2f, uPeriod).toDouble()
        }

        val tint = when {
            uTint < 0.60f -> StarWhite
            uTint < 0.82f -> StarCoolBlue
            else -> StarWarmCream
        }

        result.add(
            StarSpec(
                xFrac = bestX,
                yFrac = bestY,
                radiusDp = when {
                    isBright -> lerp(1.60f, 2.30f, uSize)
                    isMedium -> lerp(1.05f, 1.48f, uSize)
                    else -> lerp(0.62f, 0.98f, uSize)
                },
                baseAlpha = when {
                    isBright -> lerp(0.82f, 0.98f, uAlpha)
                    isMedium -> lerp(0.54f, 0.78f, uAlpha)
                    else -> lerp(0.28f, 0.54f, uAlpha)
                },
                haloScale = when {
                    isBright -> 4.6f
                    isMedium -> 2.9f
                    else -> 0f
                },
                haloAlpha = when {
                    isBright -> 0.36f
                    isMedium -> 0.20f
                    else -> 0f
                },
                hasGlint = i < GLINT_STAR_COUNT,
                twinkleSpeedRad = TWO_PI / periodSec,
                twinkleDepth = when {
                    isBright -> lerp(0.46f, 0.68f, uDepth)
                    isMedium -> lerp(0.54f, 0.78f, uDepth)
                    else -> lerp(0.58f, 0.84f, uDepth)
                },
                phaseA = uPhaseA * TWO_PI,
                phaseB = uPhaseB * TWO_PI,
                driftSpeedFrac = when {
                    isBright -> lerpDouble(0.0029, 0.0038, uDrift.toDouble())
                    isMedium -> lerpDouble(0.0022, 0.0030, uDrift.toDouble())
                    else -> lerpDouble(0.0015, 0.0023, uDrift.toDouble())
                },
                tint = tint,
            ),
        )
    }
    return result
}

private val StarPool: List<StarSpec> = generateStarPool(MAX_STARS)

private val CloudPool: List<CloudSpec> = List(MAX_CLOUDS) { i ->
    val s = i * 163 + 51_419
    val layer = when (i % 3) {
        0 -> 0
        1 -> 1
        else -> 2
    }
    val xFrac = ((i + 0.18 + hashUnit(s) * 0.64) / MAX_CLOUDS.toDouble())
    val yFrac = when (layer) {
        0 -> 0.06f + hashUnit(s + 5) * 0.42f
        1 -> 0.24f + hashUnit(s + 5) * 0.48f
        else -> 0.40f + hashUnit(s + 5) * 0.56f
    }
    CloudSpec(
        xFrac = xFrac,
        yFrac = yFrac,
        radiusWFrac = when (layer) {
            0 -> lerp(0.28f, 0.40f, hashUnit(s + 11))
            1 -> lerp(0.24f, 0.36f, hashUnit(s + 11))
            else -> lerp(0.20f, 0.32f, hashUnit(s + 11))
        },
        aspectY = lerp(0.35f, 0.50f, hashUnit(s + 17)),
        speedFracPerSec = when (layer) {
            0 -> lerpDouble(0.022, 0.033, hashUnit(s + 23).toDouble())
            1 -> lerpDouble(0.039, 0.056, hashUnit(s + 23).toDouble())
            else -> lerpDouble(0.062, 0.086, hashUnit(s + 23).toDouble())
        },
        bobAmpDp = lerp(4f, 11f, hashUnit(s + 29)),
        bobSpeedRad = TWO_PI / lerp(9.0f, 17.0f, hashUnit(s + 31)).toDouble(),
        phase = hashUnit(s + 37) * TWO_PI,
        layer = layer,
        baseAlpha = when (layer) {
            0 -> lerp(0.15f, 0.22f, hashUnit(s + 41))
            1 -> lerp(0.19f, 0.27f, hashUnit(s + 41))
            else -> lerp(0.16f, 0.24f, hashUnit(s + 41))
        },
        leftLobeScale = lerp(0.66f, 0.80f, hashUnit(s + 43)),
        rightLobeScale = lerp(0.68f, 0.82f, hashUnit(s + 47)),
    )
}

private val FogBandPool: List<FogBandSpec> = List(MAX_FOG_BANDS) { i ->
    val s = i * 191 + 88_211
    val counterDrift = (i % 4) == 3
    val baseSpeed = if (counterDrift) {
        -lerpDouble(0.018, 0.030, hashUnit(s + 19).toDouble())
    } else {
        lerpDouble(0.032, 0.072, hashUnit(s + 19).toDouble())
    }
    FogBandSpec(
        xFrac = (i + hashUnit(s) * 0.85) / MAX_FOG_BANDS.toDouble(),
        yFrac = 0.07f + (i / (MAX_FOG_BANDS - 1f)) * 0.74f + (hashUnit(s + 7) - 0.5f) * 0.05f,
        radiusWFrac = lerp(0.56f, 0.92f, hashUnit(s + 11)),
        aspectY = lerp(0.15f, 0.23f, hashUnit(s + 13)),
        speedFracPerSec = baseSpeed,
        bobAmpDp = lerp(6f, 15f, hashUnit(s + 23)),
        bobSpeedRad = TWO_PI / lerp(7.5f, 14.5f, hashUnit(s + 29)).toDouble(),
        breatheSpeedRad = TWO_PI / lerp(6.0f, 12.0f, hashUnit(s + 31)).toDouble(),
        phase = hashUnit(s + 37) * TWO_PI,
        baseAlpha = lerp(0.22f, 0.35f, hashUnit(s + 41)),
    )
}

internal val RainPool: List<RainSpec> = List(MAX_RAIN_DROPS) { i ->
    val s = i * 211 + 42_071
    RainSpec(
        xFrac = hashUnit(s).toDouble(),
        yFrac = hashUnit(s + 13).toDouble(),
        depth = hashUnit(s + 29).pow(1.18f),
    )
}

internal val SnowPool: List<SnowSpec> = List(MAX_SNOW_FLAKES) { i ->
    val s = i * 227 + 73_907
    val depth = hashUnit(s + 17).pow(1.12f)
    SnowSpec(
        xFrac = hashUnit(s).toDouble(),
        yFrac = hashUnit(s + 11).toDouble(),
        depth = depth,
        swayAmpDp = lerp(12f, 34f, depth * 0.65f + hashUnit(s + 23) * 0.35f),
        swaySpeedRad = TWO_PI / lerp(3.8f, 8.2f, hashUnit(s + 31)).toDouble(),
        phaseA = hashUnit(s + 37) * TWO_PI,
        phaseB = hashUnit(s + 43) * TWO_PI,
        windJitter = lerpDouble(0.75, 1.30, hashUnit(s + 53).toDouble()),
    )
}

private val HailPool: List<HailSpec> = List(MAX_HAIL_PELLETS) { i ->
    val s = i * 251 + 91_373
    HailSpec(
        xFrac = hashUnit(s).toDouble(),
        yFrac = hashUnit(s + 7).toDouble(),
        speedFracPerSec = lerpDouble(1.55, 2.05, hashUnit(s + 13).toDouble()),
        lengthDp = lerp(6f, 10.5f, hashUnit(s + 19)),
        widthDp = lerp(2.1f, 3.3f, hashUnit(s + 23)),
        alpha = lerp(0.60f, 0.88f, hashUnit(s + 29)),
    )
}

private val SunRaySpecs = listOf(
    SunRaySpec(98f, 16.5f, 0.86f, 2.2f, TWO_PI / 8.7, TWO_PI / 6.4, 5.4, 0.020f, 0.105f),
    SunRaySpec(117f, 19.0f, 1.02f, 2.6f, TWO_PI / 10.3, TWO_PI / 7.3, 0.5, 0.028f, 0.130f),
    SunRaySpec(136f, 22.0f, 1.14f, 3.0f, TWO_PI / 12.1, TWO_PI / 8.5, 2.1, 0.025f, 0.128f),
    SunRaySpec(154f, 19.5f, 1.04f, 2.4f, TWO_PI / 9.7, TWO_PI / 6.9, 3.6, 0.028f, 0.132f),
    SunRaySpec(170f, 17.5f, 0.92f, 2.3f, TWO_PI / 11.9, TWO_PI / 8.9, 4.8, 0.018f, 0.100f),
)

private const val SUN_RAY_SWEEP_SEGMENTS = 16
private const val SUN_RAY_CENTER_DEG = 180f
private const val SUN_RAY_CENTER_FRAC = 0.5f

private val SunRayRadialPositions = floatArrayOf(
    0.00f, 0.08f, 0.16f, 0.28f, 0.42f, 0.58f, 0.74f, 0.88f, 1.00f,
)
private val SunRayRadialColors = intArrayOf(
    0x2EFFFBE6,
    0xB8FFF9DD.toInt(),
    0xFFFFF7D4.toInt(),
    0xC4FFF3C9.toInt(),
    0x78FFEEC0,
    0x3DFFEBB4,
    0x1AFFEAAC,
    0x07FFE8A4,
    0x00FFE69E,
)

internal val ShootingStarSchedule = listOf(
    ShootingStarEvent(startSec = 3.2, durationSec = 0.95, startXFrac = 0.86f, startYFrac = 0.06f, deltaXFrac = -0.44f, deltaYFrac = 0.17f, tailFrac = 0.34f),
    ShootingStarEvent(startSec = 10.8, durationSec = 0.88, startXFrac = 0.62f, startYFrac = 0.09f, deltaXFrac = -0.38f, deltaYFrac = 0.14f, tailFrac = 0.30f),
    ShootingStarEvent(startSec = 19.6, durationSec = 1.08, startXFrac = 0.22f, startYFrac = 0.07f, deltaXFrac = 0.42f, deltaYFrac = 0.16f, tailFrac = 0.35f),
    ShootingStarEvent(startSec = 26.4, durationSec = 0.92, startXFrac = 0.92f, startYFrac = 0.14f, deltaXFrac = -0.40f, deltaYFrac = 0.13f, tailFrac = 0.32f),
    ShootingStarEvent(startSec = 33.1, durationSec = 0.86, startXFrac = 0.48f, startYFrac = 0.04f, deltaXFrac = -0.34f, deltaYFrac = 0.16f, tailFrac = 0.28f),
)

internal val LightningSchedule = listOf(
    LightningEvent(startSec = 2.6, durationSec = 0.62, anchorXFrac = 0.26f, anchorYFrac = 0.14f, peakStrength = 0.95f, doublePulse = true),
    LightningEvent(startSec = 10.9, durationSec = 0.38, anchorXFrac = 0.76f, anchorYFrac = 0.11f, peakStrength = 0.72f, doublePulse = false),
    LightningEvent(startSec = 17.8, durationSec = 0.70, anchorXFrac = 0.52f, anchorYFrac = 0.16f, peakStrength = 1.00f, doublePulse = true),
    LightningEvent(startSec = 24.7, durationSec = 0.34, anchorXFrac = 0.84f, anchorYFrac = 0.20f, peakStrength = 0.62f, doublePulse = false),
)

internal fun starTwinkleFactor(star: StarSpec, elapsedSec: Double): Float {
    val waveA = sin(elapsedSec * star.twinkleSpeedRad + star.phaseA)
    val waveB = sin(elapsedSec * star.twinkleSpeedRad * 1.6180339887 + star.phaseB)
    val normalized = ((0.70 * waveA + 0.30 * waveB + 1.0) * 0.5).toFloat().coerceIn(0f, 1f)
    return (1f - star.twinkleDepth) + star.twinkleDepth * normalized
}

internal fun wrappedCoordinate(
    initialFrac: Double,
    elapsedSec: Double,
    velocityPxPerSec: Double,
    viewportPx: Float,
    marginPx: Float,
): Float {
    val span = viewportPx.toDouble() + marginPx.toDouble() * 2.0
    return (positiveMod(initialFrac * span + elapsedSec * velocityPxPerSec, span) - marginPx).toFloat()
}

internal fun shootingStarEnvelope(localProgress: Float): Float {
    if ((localProgress <= 0f) || (localProgress >= 1f)) return 0f
    return if (localProgress < 0.22f) {
        val t = localProgress / 0.22f
        t * t
    } else {
        val t = 1f - (localProgress - 0.22f) / 0.78f
        t * t * t
    }
}

internal fun lightningIntensity(event: LightningEvent, cycleTimeSec: Double): Float {
    val localSec = cycleTimeSec - event.startSec
    if ((localSec <= 0.0) || (localSec >= event.durationSec)) return 0f
    val t = (localSec / event.durationSec).toFloat()
    val pulse = if (event.doublePulse) {
        val first = singleFlashPulse(t / 0.48f)
        val second = singleFlashPulse((t - 0.42f) / 0.58f) * 0.82f
        maxOf(first, second)
    } else {
        singleFlashPulse(t)
    }
    return (pulse * event.peakStrength).coerceIn(0f, 1f)
}

private fun singleFlashPulse(t: Float): Float {
    if ((t <= 0f) || (t >= 1f)) return 0f
    return if (t < 0.14f) {
        t / 0.14f
    } else {
        val decay = 1f - (t - 0.14f) / 0.86f
        decay * decay
    }
}

private fun rainParamsFor(intensity: PrecipIntensity): RainParams? = when (intensity) {
    PrecipIntensity.NONE -> null
    PrecipIntensity.LIGHT -> RainParams(
        count = 50,
        speedMult = 0.72,
        windSlope = 0.11,
        minLengthDp = 14f,
        maxLengthDp = 26f,
        widthScale = 0.82f,
        alphaScale = 0.78f,
    )
    PrecipIntensity.MODERATE -> RainParams(
        count = 78,
        speedMult = 1.04,
        windSlope = 0.17,
        minLengthDp = 20f,
        maxLengthDp = 38f,
        widthScale = 1.02f,
        alphaScale = 0.96f,
    )
    PrecipIntensity.HEAVY -> RainParams(
        count = MAX_RAIN_DROPS,
        speedMult = 1.38,
        windSlope = 0.24,
        minLengthDp = 28f,
        maxLengthDp = 52f,
        widthScale = 1.20f,
        alphaScale = 1.12f,
    )
}

private fun snowParamsFor(intensity: PrecipIntensity): SnowParams? = when (intensity) {
    PrecipIntensity.NONE -> null
    PrecipIntensity.LIGHT -> SnowParams(count = 48, speedMult = 0.80, windMult = 0.78, alphaScale = 0.86f)
    PrecipIntensity.MODERATE -> SnowParams(count = 72, speedMult = 1.05, windMult = 1.00, alphaScale = 0.96f)
    PrecipIntensity.HEAVY -> SnowParams(count = MAX_SNOW_FLAKES, speedMult = 1.36, windMult = 1.28, alphaScale = 1.05f)
}

private fun buildRadialBrush(colors: List<Color>, stops: List<Float>? = null): Brush =
    if (stops != null) {
        Brush.radialGradient(
            colorStops = Array(colors.size) { i -> stops[i] to colors[i] },
            center = Offset.Zero,
            radius = RADIAL_BASE_RADIUS,
        )
    } else {
        Brush.radialGradient(
            colors = colors,
            center = Offset.Zero,
            radius = RADIAL_BASE_RADIUS,
        )
    }

private class CachedSunRay(
    val brush: ShaderBrush,
    val path: Path,
)

/** C2-continuous angular envelope (`cos^3`) so sunbeams dissolve into the sky with no hard edges. */
internal fun sunRayAngularFalloff(normalizedOffset: Float): Float {
    val clamped = kotlin.math.abs(normalizedOffset).coerceIn(0f, 1f)
    val c = cos(clamped * (PI * 0.5)).toFloat()
    return c * c * c
}

private fun buildSoftSunRay(spec: SunRaySpec, maxExtent: Float): CachedSunRay {
    val length = (maxExtent * spec.lengthFrac).coerceAtLeast(1f)
    val halfSpreadFrac = (spec.halfSpreadDeg / 360f).coerceIn(0.01f, 0.22f)
    val stopCount = SUN_RAY_SWEEP_SEGMENTS + 3
    val sweepColors = IntArray(stopCount)
    val sweepPositions = FloatArray(stopCount)

    // Center the beam at 180° (0.5) far from the 0°/360° sweep wrap seam.
    sweepPositions[0] = 0f
    sweepColors[0] = 0x00FFFFFF
    for (i in 0..SUN_RAY_SWEEP_SEGMENTS) {
        val u = -1f + (2f * i) / SUN_RAY_SWEEP_SEGMENTS
        val alphaByte = (sunRayAngularFalloff(u) * 255f + 0.5f).toInt().coerceIn(0, 255)
        sweepPositions[i + 1] = SUN_RAY_CENTER_FRAC + u * halfSpreadFrac
        sweepColors[i + 1] = (alphaByte shl 24) or 0x00FFFFFF
    }
    sweepPositions[stopCount - 1] = 1f
    sweepColors[stopCount - 1] = 0x00FFFFFF

    val radialShader = AndroidRadialGradient(
        0f,
        0f,
        length,
        SunRayRadialColors,
        SunRayRadialPositions,
        Shader.TileMode.CLAMP,
    )
    val sweepShader = AndroidSweepGradient(0f, 0f, sweepColors, sweepPositions)
    val brush = ShaderBrush(ComposeShader(radialShader, sweepShader, AndroidBlendMode.DST_IN))

    // Pad the bounding sector past the zero-alpha sweep and radial radii to limit GPU overdraw
    // without ever clipping a visible edge.
    val padHalfDeg = spec.halfSpreadDeg + 2.5f
    val padHalfRad = Math.toRadians(padHalfDeg.toDouble())
    val outerRadius = (length / cos(padHalfRad).coerceAtLeast(0.5)).toFloat()
    val radLeft = Math.toRadians((SUN_RAY_CENTER_DEG - padHalfDeg).toDouble())
    val radRight = Math.toRadians((SUN_RAY_CENTER_DEG + padHalfDeg).toDouble())
    val path = Path().apply {
        moveTo(0f, 0f)
        lineTo((cos(radLeft) * outerRadius).toFloat(), (sin(radLeft) * outerRadius).toFloat())
        lineTo((cos(radRight) * outerRadius).toFloat(), (sin(radRight) * outerRadius).toFloat())
        close()
    }
    return CachedSunRay(brush = brush, path = path)
}

private fun DrawScope.drawScaledRadial(
    brush: Brush,
    centerX: Float,
    centerY: Float,
    radiusX: Float,
    radiusY: Float = radiusX,
    alpha: Float = 1f,
) {
    if ((alpha <= 0.002f) || (radiusX <= 0.5f) || (radiusY <= 0.5f)) return
    withTransform({
        translate(left = centerX, top = centerY)
        scale(
            scaleX = radiusX / RADIAL_BASE_RADIUS,
            scaleY = radiusY / RADIAL_BASE_RADIUS,
            pivot = Offset.Zero,
        )
    }) {
        drawCircle(
            brush = brush,
            radius = RADIAL_BASE_RADIUS,
            center = Offset.Zero,
            alpha = alpha.coerceIn(0f, 1f),
        )
    }
}

private fun DrawScope.drawCloudLayer(
    scene: SkySceneConfig,
    targetLayer: Int,
    elapsedSec: Double,
    w: Float,
    h: Float,
    density: Float,
    lightBrush: Brush,
    shadeBrush: Brush,
) {
    for (i in 0 until scene.cloudCount) {
        val cloud = CloudPool[i]
        if (cloud.layer != targetLayer) continue

        val rx = w * cloud.radiusWFrac
        val ry = rx * cloud.aspectY * scene.cloudAspectScale
        val marginX = rx * CLOUD_EXTENT_X_MULTIPLIER
        val cx = wrappedCoordinate(
            initialFrac = cloud.xFrac,
            elapsedSec = elapsedSec,
            velocityPxPerSec = cloud.speedFracPerSec * w * scene.cloudSpeedScale,
            viewportPx = w,
            marginPx = marginX,
        )
        val bobPx = sin(elapsedSec * cloud.bobSpeedRad + cloud.phase).toFloat() * cloud.bobAmpDp * density
        val cy = h * (scene.cloudBandTopFrac + cloud.yFrac * scene.cloudBandHeightFrac) + bobPx

        val mainAlpha = (cloud.baseAlpha * scene.cloudAlphaScale).coerceIn(0f, 0.68f)
        val shadeAlpha = (scene.cloudShadeAlpha * scene.cloudAlphaScale).coerceIn(0f, 0.60f)

        if (shadeAlpha > 0.01f) {
            drawScaledRadial(
                brush = shadeBrush,
                centerX = cx + rx * 0.04f,
                centerY = cy + ry * 0.28f,
                radiusX = rx * 0.98f,
                radiusY = ry * 0.78f,
                alpha = shadeAlpha,
            )
        }
        drawScaledRadial(
            brush = lightBrush,
            centerX = cx - rx * 0.54f,
            centerY = cy + ry * 0.08f,
            radiusX = rx * cloud.leftLobeScale,
            radiusY = ry * (cloud.leftLobeScale * 0.96f),
            alpha = mainAlpha * 0.86f,
        )
        drawScaledRadial(
            brush = lightBrush,
            centerX = cx + rx * 0.56f,
            centerY = cy + ry * 0.06f,
            radiusX = rx * cloud.rightLobeScale,
            radiusY = ry * (cloud.rightLobeScale * 0.94f),
            alpha = mainAlpha * 0.84f,
        )
        drawScaledRadial(
            brush = lightBrush,
            centerX = cx,
            centerY = cy - ry * 0.08f,
            radiusX = rx,
            radiusY = ry,
            alpha = mainAlpha,
        )
    }
}

/**
 * Low-CPU stylized atmospheric sky backdrop with continuous, seamless procedural animations.
 *
 * Uses a monotonic lifecycle-aware double-precision clock (saved across navigation and
 * configuration changes) read strictly inside the Draw phase ([drawWithCache]) so recomposition
 * count stays at zero, gradients are cached across frames, and wrapped layers never visibly snap
 * or restart. Respects [reducedMotion] by freezing the clock cleanly with zero frame loop overhead.
 */
@Composable
fun StylizedWeatherBackground(
    condition: WeatherCondition,
    isDay: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val scene = remember(condition, isDay) { skySceneFor(condition, isDay) }
    val targetPalette = remember(condition, isDay) { skyPaletteFor(condition, isDay) }
    val paletteAnimSpec = remember(reducedMotion) {
        tween<Color>(durationMillis = if (reducedMotion) 180 else 650)
    }
    val topColorState: State<Color> = animateColorAsState(
        targetValue = targetPalette.top,
        animationSpec = paletteAnimSpec,
        label = "sky_top",
    )
    val middleColorState: State<Color> = animateColorAsState(
        targetValue = targetPalette.middle,
        animationSpec = paletteAnimSpec,
        label = "sky_middle",
    )
    val bottomColorState: State<Color> = animateColorAsState(
        targetValue = targetPalette.bottom,
        animationSpec = paletteAnimSpec,
        label = "sky_bottom",
    )

    // Preserve monotonic scene time across NavDisplay backstack visits and config changes.
    // Never read .doubleValue in Composition so ticks invalidate only the Draw phase.
    val elapsedSecState = rememberSaveable { mutableDoubleStateOf(INITIAL_SCENE_TIME_SEC) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(reducedMotion, lifecycleOwner) {
        if (reducedMotion) return@LaunchedEffect
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var lastFrameNanos = 0L
            while (true) {
                withFrameNanos { frameNanos ->
                    if (lastFrameNanos != 0L) {
                        val deltaNanos = (frameNanos - lastFrameNanos).coerceIn(0L, MAX_FRAME_DELTA_NANOS)
                        elapsedSecState.doubleValue += deltaNanos / NANOS_PER_SECOND
                    }
                    lastFrameNanos = frameNanos
                }
            }
        }
    }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height
                val d = density
                val sunCenter = Offset(w * 0.84f, h * 0.11f)
                val moonCenter = Offset(w * 0.80f, h * 0.13f)
                val maxExtent = hypot(w.toDouble(), h.toDouble()).toFloat().coerceAtLeast(1f)

                var cachedTop = Color.Unspecified
                var cachedMiddle = Color.Unspecified
                var cachedBottom = Color.Unspecified
                var cachedSkyBrush = Brush.verticalGradient(
                    0f to targetPalette.top,
                    0.48f to targetPalette.middle,
                    1f to targetPalette.bottom,
                )

                val sunWashBrush = if (scene.sunGlowStrength > 0f) {
                    buildRadialBrush(
                        colors = listOf(Color(0x68FFF6CC), Color(0x2EFFDF8E), Color.Transparent),
                        stops = listOf(0f, 0.45f, 1f),
                    )
                } else {
                    null
                }
                val sunCoreBrush = if (scene.sunGlowStrength > 0f) {
                    buildRadialBrush(
                        colors = listOf(Color(0xA8FFFBE6), Color(0x44FFEAAD), Color.Transparent),
                        stops = listOf(0f, 0.38f, 1f),
                    )
                } else {
                    null
                }
                val sunRays = if (scene.sunRayStrength > 0f) {
                    Array(SunRaySpecs.size) { i -> buildSoftSunRay(SunRaySpecs[i], maxExtent) }
                } else {
                    null
                }

                val moonWashBrush = if (scene.moonGlowStrength > 0f) {
                    buildRadialBrush(
                        colors = listOf(Color(0x46CFE4FF), Color(0x1D89B2E8), Color.Transparent),
                        stops = listOf(0f, 0.46f, 1f),
                    )
                } else {
                    null
                }
                val moonCoreBrush = if (scene.moonGlowStrength > 0f) {
                    buildRadialBrush(
                        colors = listOf(Color(0x7AF2F7FF), Color(0x30BDD8FA), Color.Transparent),
                        stops = listOf(0f, 0.36f, 1f),
                    )
                } else {
                    null
                }
                val nightAirglowBrush = if (scene.showNightAirglow) {
                    buildRadialBrush(
                        colors = listOf(Color(0x2836689E), Color(0x14264E7A), Color.Transparent),
                        stops = listOf(0f, 0.50f, 1f),
                    )
                } else {
                    null
                }

                val starHaloBrushWhite = if (scene.starCount > 0) {
                    buildRadialBrush(
                        colors = listOf(StarWhite, StarWhite.copy(alpha = 0.28f), Color.Transparent),
                        stops = listOf(0f, 0.34f, 1f),
                    )
                } else {
                    null
                }
                val starHaloBrushBlue = if (scene.starCount > 0) {
                    buildRadialBrush(
                        colors = listOf(StarCoolBlue, StarCoolBlue.copy(alpha = 0.28f), Color.Transparent),
                        stops = listOf(0f, 0.34f, 1f),
                    )
                } else {
                    null
                }
                val starHaloBrushWarm = if (scene.starCount > 0) {
                    buildRadialBrush(
                        colors = listOf(StarWarmCream, StarWarmCream.copy(alpha = 0.28f), Color.Transparent),
                        stops = listOf(0f, 0.34f, 1f),
                    )
                } else {
                    null
                }

                val lightCloudBrush = if (scene.cloudCount > 0) {
                    buildRadialBrush(
                        colors = listOf(
                            scene.cloudLightColor,
                            scene.cloudLightColor.copy(alpha = 0.58f),
                            scene.cloudLightColor.copy(alpha = 0.16f),
                            Color.Transparent,
                        ),
                        stops = listOf(0f, 0.42f, 0.74f, 1f),
                    )
                } else {
                    null
                }
                val shadeCloudBrush = if (scene.cloudCount > 0) {
                    buildRadialBrush(
                        colors = listOf(
                            scene.cloudShadeColor,
                            scene.cloudShadeColor.copy(alpha = 0.52f),
                            Color.Transparent,
                        ),
                        stops = listOf(0f, 0.55f, 1f),
                    )
                } else {
                    null
                }
                val fogBrush = if (scene.fogCount > 0) {
                    buildRadialBrush(
                        colors = listOf(
                            scene.fogColor,
                            scene.fogColor.copy(alpha = 0.62f),
                            scene.fogColor.copy(alpha = 0.18f),
                            Color.Transparent,
                        ),
                        stops = listOf(0f, 0.45f, 0.76f, 1f),
                    )
                } else {
                    null
                }
                val lightningBrush = if (scene.hasLightning) {
                    buildRadialBrush(
                        colors = listOf(Color(0xFFEAF0FF), Color(0x99B6CCFF), Color.Transparent),
                        stops = listOf(0f, 0.42f, 1f),
                    )
                } else {
                    null
                }

                val rainParams = rainParamsFor(scene.rainIntensity)
                val rainOrder = rainParams?.let { params ->
                    (0 until params.count).sortedBy { RainPool[it].depth }.toIntArray()
                }
                val rainColor = if (scene.isDay) Color(0xFFF2F7FF) else Color(0xFFD6E6FF)

                val snowParams = snowParamsFor(scene.snowIntensity)
                val snowOrder = snowParams?.let { params ->
                    (0 until params.count).sortedBy { SnowPool[it].depth }.toIntArray()
                }
                val softFlakeBrush = if (snowParams != null) {
                    buildRadialBrush(
                        colors = listOf(Color.White, Color.White.copy(alpha = 0.68f), Color.Transparent),
                        stops = listOf(0f, 0.48f, 1f),
                    )
                } else {
                    null
                }

                val starZoneHeight = h * 0.68f
                val starMarginPx = 12f * d

                onDrawBehind {
                    val elapsedSec = elapsedSecState.doubleValue
                    val top = topColorState.value
                    val middle = middleColorState.value
                    val bottom = bottomColorState.value
                    if ((top != cachedTop) || (middle != cachedMiddle) || (bottom != cachedBottom)) {
                        cachedTop = top
                        cachedMiddle = middle
                        cachedBottom = bottom
                        cachedSkyBrush = Brush.verticalGradient(
                            0f to top,
                            0.48f to middle,
                            1f to bottom,
                        )
                    }
                    drawRect(brush = cachedSkyBrush)

                    // 1. Solar aura and gently sweeping diagonal rays (day)
                    if ((sunWashBrush != null) && (sunCoreBrush != null)) {
                        val pulseA = sin(elapsedSec * (TWO_PI / 7.8)).toFloat()
                        val pulseB = sin(elapsedSec * (TWO_PI / 12.6) + 1.4).toFloat()
                        val washScale = 1.0f + pulseA * 0.065f + pulseB * 0.035f
                        val coreScale = 1.0f - pulseA * 0.05f + pulseB * 0.06f
                        val strength = scene.sunGlowStrength

                        drawScaledRadial(
                            brush = sunWashBrush,
                            centerX = sunCenter.x,
                            centerY = sunCenter.y,
                            radiusX = w * 0.78f * washScale,
                            alpha = (strength * (0.86f + 0.14f * pulseA)).coerceIn(0f, 1f),
                        )
                        drawScaledRadial(
                            brush = sunCoreBrush,
                            centerX = sunCenter.x,
                            centerY = sunCenter.y,
                            radiusX = w * 0.30f * coreScale,
                            alpha = (strength * (0.84f + 0.16f * pulseB)).coerceIn(0f, 1f),
                        )
                    }
                    if (sunRays != null) {
                        for (i in SunRaySpecs.indices) {
                            val ray = SunRaySpecs[i]
                            val angleDeg = (ray.baseAngleDeg - SUN_RAY_CENTER_DEG) +
                                sin(elapsedSec * ray.swaySpeedRad + ray.phase).toFloat() * ray.swayAmpDeg
                            val pulse = ((sin(elapsedSec * ray.pulseSpeedRad + ray.phase * 1.7) + 1.0) * 0.5).toFloat()
                            val rayAlpha = lerp(ray.minAlpha, ray.maxAlpha, pulse) * scene.sunRayStrength
                            if (rayAlpha <= 0.002f) continue
                            val cached = sunRays[i]
                            withTransform({
                                translate(left = sunCenter.x, top = sunCenter.y)
                                rotate(degrees = angleDeg, pivot = Offset.Zero)
                            }) {
                                drawPath(
                                    path = cached.path,
                                    brush = cached.brush,
                                    alpha = rayAlpha.coerceIn(0f, 0.25f),
                                )
                            }
                        }
                    }

                    // 2. Ambient night airglow and breathing moonlight halo (night)
                    if (nightAirglowBrush != null) {
                        val driftX = w * (0.28f + 0.12f * sin(elapsedSec * (TWO_PI / 23.0)).toFloat())
                        val driftY = h * (0.27f + 0.04f * cos(elapsedSec * (TWO_PI / 17.5) + 0.8).toFloat())
                        val airglowPulse = 0.78f + 0.22f * sin(elapsedSec * (TWO_PI / 13.0) + 2.1).toFloat()
                        drawScaledRadial(
                            brush = nightAirglowBrush,
                            centerX = driftX,
                            centerY = driftY,
                            radiusX = w * 0.82f,
                            radiusY = h * 0.34f,
                            alpha = airglowPulse,
                        )
                    }
                    if ((moonWashBrush != null) && (moonCoreBrush != null)) {
                        val pulseA = sin(elapsedSec * (TWO_PI / 9.2)).toFloat()
                        val pulseB = sin(elapsedSec * (TWO_PI / 14.8) + 1.1).toFloat()
                        val strength = scene.moonGlowStrength
                        drawScaledRadial(
                            brush = moonWashBrush,
                            centerX = moonCenter.x,
                            centerY = moonCenter.y,
                            radiusX = w * 0.64f * (1f + pulseA * 0.06f),
                            alpha = (strength * (0.82f + 0.18f * pulseA)).coerceIn(0f, 1f),
                        )
                        drawScaledRadial(
                            brush = moonCoreBrush,
                            centerX = moonCenter.x,
                            centerY = moonCenter.y,
                            radiusX = w * 0.21f * (1f + pulseB * 0.07f),
                            alpha = (strength * (0.80f + 0.20f * pulseB)).coerceIn(0f, 1f),
                        )
                    }

                    // 3. Natural twinkling starfield with soft horizon fade & subtle sidereal drift
                    if (scene.starCount > 0) {
                        for (i in 0 until scene.starCount) {
                            val star = StarPool[i]
                            val x = wrappedCoordinate(
                                initialFrac = star.xFrac.toDouble(),
                                elapsedSec = elapsedSec,
                                velocityPxPerSec = -star.driftSpeedFrac * w,
                                viewportPx = w,
                                marginPx = starMarginPx,
                            )
                            val y = star.yFrac * starZoneHeight
                            val horizonFade = 1f - smoothstep(0.50f, 1.0f, star.yFrac)
                            if (horizonFade <= 0.01f) continue

                            // Slightly soften stars right behind the centered hero temperature text
                            val heroDx = (x / w.coerceAtLeast(1f) - 0.50f) / 0.28f
                            val heroDy = (y / h.coerceAtLeast(1f) - 0.19f) / 0.11f
                            val heroClearance = lerp(0.62f, 1.0f, smoothstep(0.2f, 1.15f, heroDx * heroDx + heroDy * heroDy))

                            val twinkle = starTwinkleFactor(star, elapsedSec)
                            val alpha = (star.baseAlpha * twinkle * horizonFade * heroClearance * scene.starAlphaScale)
                                .coerceIn(0f, 1f)
                            if (alpha <= 0.015f) continue

                            val radiusPx = star.radiusDp * d * (0.86f + 0.24f * twinkle)
                            if (star.haloScale > 0f) {
                                val haloBrush = when (star.tint) {
                                    StarCoolBlue -> starHaloBrushBlue
                                    StarWarmCream -> starHaloBrushWarm
                                    else -> starHaloBrushWhite
                                }
                                if (haloBrush != null) {
                                    drawScaledRadial(
                                        brush = haloBrush,
                                        centerX = x,
                                        centerY = y,
                                        radiusX = radiusPx * star.haloScale,
                                        alpha = alpha * star.haloAlpha,
                                    )
                                }
                            }
                            drawCircle(
                                color = star.tint.copy(alpha = alpha),
                                radius = radiusPx,
                                center = Offset(x, y),
                            )
                            if (star.hasGlint && (twinkle > 0.58f)) {
                                val glintStrength = ((twinkle - 0.58f) / 0.42f).coerceIn(0f, 1f)
                                val armLen = radiusPx * (2.6f + 2.2f * glintStrength)
                                val glintColor = star.tint.copy(alpha = alpha * 0.58f * glintStrength)
                                val glintStroke = (0.85f * d).coerceAtLeast(1f)
                                drawLine(
                                    color = glintColor,
                                    start = Offset(x - armLen, y),
                                    end = Offset(x + armLen, y),
                                    strokeWidth = glintStroke,
                                    cap = StrokeCap.Round,
                                )
                                drawLine(
                                    color = glintColor,
                                    start = Offset(x, y - armLen),
                                    end = Offset(x, y + armLen),
                                    strokeWidth = glintStroke,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                    }

                    // 4. Occasional gliding shooting stars on clear/mainly clear nights
                    if (scene.showShootingStars && !reducedMotion) {
                        val cycleTime = positiveMod(elapsedSec, SHOOTING_STAR_CYCLE_SEC)
                        for (i in ShootingStarSchedule.indices) {
                            val meteor = ShootingStarSchedule[i]
                            val localProgress = ((cycleTime - meteor.startSec) / meteor.durationSec).toFloat()
                            val env = shootingStarEnvelope(localProgress)
                            if (env <= 0.005f) continue

                            val eased = 1f - (1f - localProgress) * (1f - localProgress)
                            val headX = (meteor.startXFrac + meteor.deltaXFrac * eased) * w
                            val headY = (meteor.startYFrac + meteor.deltaYFrac * eased) * h
                            val tailSpan = meteor.tailFrac * (0.45f + 0.55f * (1f - localProgress * 0.4f))
                            val tailX = headX - meteor.deltaXFrac * tailSpan * w
                            val tailY = headY - meteor.deltaYFrac * tailSpan * h

                            val mid1X = lerp(headX, tailX, 0.28f)
                            val mid1Y = lerp(headY, tailY, 0.28f)
                            val mid2X = lerp(headX, tailX, 0.62f)
                            val mid2Y = lerp(headY, tailY, 0.62f)

                            drawLine(
                                color = Color(0xFFBBD8FF).copy(alpha = env * 0.24f),
                                start = Offset(mid2X, mid2Y),
                                end = Offset(tailX, tailY),
                                strokeWidth = 0.9f * d,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = Color(0xFFDCEBFF).copy(alpha = env * 0.56f),
                                start = Offset(mid1X, mid1Y),
                                end = Offset(mid2X, mid2Y),
                                strokeWidth = 1.35f * d,
                                cap = StrokeCap.Round,
                            )
                            drawLine(
                                color = Color.White.copy(alpha = env * 0.92f),
                                start = Offset(headX, headY),
                                end = Offset(mid1X, mid1Y),
                                strokeWidth = 1.85f * d,
                                cap = StrokeCap.Round,
                            )
                            if (starHaloBrushWhite != null) {
                                drawScaledRadial(
                                    brush = starHaloBrushWhite,
                                    centerX = headX,
                                    centerY = headY,
                                    radiusX = 7.5f * d,
                                    alpha = env * 0.80f,
                                )
                            }
                        }
                    }

                    // 5. Distant drifting cloud layer
                    if ((scene.cloudCount > 0) && (lightCloudBrush != null) && (shadeCloudBrush != null)) {
                        drawCloudLayer(scene, 0, elapsedSec, w, h, d, lightCloudBrush, shadeCloudBrush)
                    }

                    // 6. Localized sheet-lightning storm burst nestled inside the cloud deck
                    var totalLightning = 0f
                    if (scene.hasLightning && !reducedMotion && (lightningBrush != null)) {
                        val cycleTime = positiveMod(elapsedSec, LIGHTNING_CYCLE_SEC)
                        for (i in LightningSchedule.indices) {
                            val event = LightningSchedule[i]
                            val intensity = lightningIntensity(event, cycleTime)
                            if (intensity <= 0.005f) continue
                            totalLightning = maxOf(totalLightning, intensity)
                            drawScaledRadial(
                                brush = lightningBrush,
                                centerX = w * event.anchorXFrac,
                                centerY = h * event.anchorYFrac,
                                radiusX = w * 0.72f,
                                radiusY = h * 0.30f,
                                alpha = (intensity * 0.42f).coerceIn(0f, 0.48f),
                            )
                        }
                    }

                    // 7. Mid & foreground drifting cloud layers
                    if ((scene.cloudCount > 0) && (lightCloudBrush != null) && (shadeCloudBrush != null)) {
                        drawCloudLayer(scene, 1, elapsedSec, w, h, d, lightCloudBrush, shadeCloudBrush)
                        drawCloudLayer(scene, 2, elapsedSec, w, h, d, lightCloudBrush, shadeCloudBrush)
                    }

                    // 8. Layered horizontal drifting fog / mist veils
                    if ((scene.fogCount > 0) && (fogBrush != null)) {
                        for (i in 0 until scene.fogCount) {
                            val band = FogBandPool[i]
                            val rx = w * band.radiusWFrac
                            val ry = rx * band.aspectY
                            val cx = wrappedCoordinate(
                                initialFrac = band.xFrac,
                                elapsedSec = elapsedSec,
                                velocityPxPerSec = band.speedFracPerSec * w,
                                viewportPx = w,
                                marginPx = rx,
                            )
                            val bobPx = sin(elapsedSec * band.bobSpeedRad + band.phase).toFloat() * band.bobAmpDp * d
                            val cy = h * band.yFrac + bobPx
                            val breathe = 0.78f + 0.22f * sin(elapsedSec * band.breatheSpeedRad + band.phase * 1.3).toFloat()
                            drawScaledRadial(
                                brush = fogBrush,
                                centerX = cx,
                                centerY = cy,
                                radiusX = rx,
                                radiusY = ry,
                                alpha = (band.baseAlpha * scene.fogAlphaScale * breathe).coerceIn(0f, 0.48f),
                            )
                        }
                    }

                    // 9. Multi-depth velocity-aligned rain streaks
                    if ((rainParams != null) && (rainOrder != null)) {
                        val invNorm = 1.0 / hypot(-rainParams.windSlope, 1.0)
                        val dirX = (-rainParams.windSlope * invNorm).toFloat()
                        val dirY = invNorm.toFloat()
                        val maxStreakPx = rainParams.maxLengthDp * d
                        for (idx in rainOrder.indices) {
                            val drop = RainPool[rainOrder[idx]]
                            val vy = lerpDouble(0.58, 1.18, drop.depth.toDouble()) * rainParams.speedMult * h
                            val vx = -vy * rainParams.windSlope
                            val x = wrappedCoordinate(drop.xFrac, elapsedSec, vx, w, maxStreakPx)
                            val y = wrappedCoordinate(drop.yFrac, elapsedSec, vy, h, maxStreakPx)
                            val streakLen = lerp(rainParams.minLengthDp, rainParams.maxLengthDp, drop.depth) * d
                            val strokeW = lerp(0.75f, 1.85f, drop.depth) * rainParams.widthScale * d
                            val alpha = (lerp(0.20f, 0.62f, drop.depth) * rainParams.alphaScale).coerceIn(0f, 0.74f)
                            drawLine(
                                color = rainColor.copy(alpha = alpha),
                                start = Offset(x, y),
                                end = Offset(x - dirX * streakLen, y - dirY * streakLen),
                                strokeWidth = strokeW,
                                cap = StrokeCap.Round,
                            )
                        }
                    }

                    // 10. Crisp tumbling ice pellets for thunderstorm with hail
                    if (scene.hasHail) {
                        val hailSlope = 0.14
                        val invNorm = 1.0 / hypot(-hailSlope, 1.0)
                        val dirX = (-hailSlope * invNorm).toFloat()
                        val dirY = invNorm.toFloat()
                        val margin = 16f * d
                        for (i in HailPool.indices) {
                            val pellet = HailPool[i]
                            val vy = pellet.speedFracPerSec * h
                            val vx = -vy * hailSlope
                            val x = wrappedCoordinate(pellet.xFrac, elapsedSec, vx, w, margin)
                            val y = wrappedCoordinate(pellet.yFrac, elapsedSec, vy, h, margin)
                            val len = pellet.lengthDp * d
                            drawLine(
                                color = Color(0xFFEFF6FF).copy(alpha = pellet.alpha),
                                start = Offset(x, y),
                                end = Offset(x - dirX * len, y - dirY * len),
                                strokeWidth = pellet.widthDp * d,
                                cap = StrokeCap.Round,
                            )
                        }
                    }

                    // 11. Layered fluttering snowflakes with edge-safe off-screen wrapping
                    if ((snowParams != null) && (snowOrder != null)) {
                        val maxMarginPx = (36f + 7f) * d
                        for (idx in snowOrder.indices) {
                            val flake = SnowPool[snowOrder[idx]]
                            val vy = lerpDouble(0.065, 0.175, flake.depth.toDouble()) * snowParams.speedMult * h
                            val vx = lerpDouble(0.014, 0.038, flake.depth.toDouble()) * snowParams.windMult * flake.windJitter * w
                            val baseX = wrappedCoordinate(flake.xFrac, elapsedSec, vx, w, maxMarginPx)
                            val y = wrappedCoordinate(flake.yFrac, elapsedSec, vy, h, 10f * d)
                            val swayWave = 0.72 * sin(elapsedSec * flake.swaySpeedRad + flake.phaseA) +
                                0.28 * sin(elapsedSec * flake.swaySpeedRad * 1.7320508 + flake.phaseB)
                            val x = baseX + (swayWave.toFloat() * flake.swayAmpDp * d)
                            val alpha = (lerp(0.36f, 0.88f, flake.depth) * snowParams.alphaScale).coerceIn(0f, 0.94f)

                            if ((flake.depth >= 0.36f) && (softFlakeBrush != null)) {
                                val radiusPx = lerp(2.5f, 5.6f, (flake.depth - 0.36f) / 0.64f) * d
                                drawScaledRadial(
                                    brush = softFlakeBrush,
                                    centerX = x,
                                    centerY = y,
                                    radiusX = radiusPx,
                                    alpha = alpha,
                                )
                            } else {
                                val radiusPx = lerp(1.25f, 2.3f, flake.depth / 0.36f) * d
                                drawCircle(
                                    color = Color.White.copy(alpha = alpha),
                                    radius = radiusPx,
                                    center = Offset(x, y),
                                )
                            }
                        }
                    }

                    // 12. Subtle ambient sheet-lightning flash wash across the sky
                    if (totalLightning > 0.005f) {
                        drawRect(color = Color(0xFFDCE6FF).copy(alpha = (totalLightning * 0.12f).coerceIn(0f, 0.14f)))
                    }
                }
            },
    )
}

@Preview(name = "Clear Night", widthDp = 390, heightDp = 844)
@Composable
private fun ClearNightBackgroundPreview() {
    StylizedWeatherBackground(
        condition = WeatherCondition.CLEAR,
        isDay = false,
        reducedMotion = true,
    )
}

@Preview(name = "Partly Cloudy Day", widthDp = 390, heightDp = 844)
@Composable
private fun PartlyCloudyDayBackgroundPreview() {
    StylizedWeatherBackground(
        condition = WeatherCondition.PARTLY_CLOUDY,
        isDay = true,
        reducedMotion = true,
    )
}

@Preview(name = "Clear Day", widthDp = 390, heightDp = 844)
@Composable
private fun ClearDayBackgroundPreview() {
    StylizedWeatherBackground(
        condition = WeatherCondition.CLEAR,
        isDay = true,
        reducedMotion = true,
    )
}

@Preview(name = "Heavy Rain Night", widthDp = 390, heightDp = 844)
@Composable
private fun HeavyRainNightBackgroundPreview() {
    StylizedWeatherBackground(
        condition = WeatherCondition.HEAVY_RAIN,
        isDay = false,
        reducedMotion = true,
    )
}

@Preview(name = "Moderate Snow Day", widthDp = 390, heightDp = 844)
@Composable
private fun ModerateSnowDayBackgroundPreview() {
    StylizedWeatherBackground(
        condition = WeatherCondition.MODERATE_SNOW,
        isDay = true,
        reducedMotion = true,
    )
}

@Preview(name = "Fog Day", widthDp = 390, heightDp = 844)
@Composable
private fun FogDayBackgroundPreview() {
    StylizedWeatherBackground(
        condition = WeatherCondition.FOG,
        isDay = true,
        reducedMotion = true,
    )
}
