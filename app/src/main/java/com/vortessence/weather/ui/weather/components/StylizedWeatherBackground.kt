package com.vortessence.weather.ui.weather.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.translate
import com.vortessence.weather.core.model.WeatherCondition
import kotlin.math.sin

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
    top = Color(0xFF0E1324),
    middle = Color(0xFF1A223B),
    bottom = Color(0xFF121826),
    onSkyPrimary = Color(0xFFF3F6FF),
    onSkySecondary = Color(0xFFC0CCE4),
    cardScrim = Color(0xFF192135),
)

private val NightSkyPalette = WeatherSkyPalette(
    top = Color(0xFF0A1429),
    middle = Color(0xFF142648),
    bottom = Color(0xFF0E1726),
    onSkyPrimary = Color(0xFFF3F7FF),
    onSkySecondary = Color(0xFFBDD0EE),
    cardScrim = Color(0xFF152239),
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

fun skyPaletteFor(condition: WeatherCondition, isDay: Boolean): WeatherSkyPalette = when {
    (!isDay) && ((condition == WeatherCondition.THUNDERSTORM) || (condition == WeatherCondition.THUNDERSTORM_WITH_HAIL)) ->
        NightThunderstormPalette
    !isDay -> NightSkyPalette
    (condition == WeatherCondition.CLEAR) || (condition == WeatherCondition.MAINLY_CLEAR) ->
        ClearDayPalette
    condition == WeatherCondition.PARTLY_CLOUDY -> PartlyCloudyDayPalette
    (condition == WeatherCondition.OVERCAST) ||
        (condition == WeatherCondition.FOG) ||
        (condition == WeatherCondition.DEPOSITING_RIME_FOG) -> OvercastDayPalette
    isSnowCondition(condition) -> SnowDayPalette
    (condition == WeatherCondition.THUNDERSTORM) || (condition == WeatherCondition.THUNDERSTORM_WITH_HAIL) ->
        ThunderstormDayPalette
    else -> RainDayPalette
}

private data class AtmosphericParticle(
    val xFrac: Float,
    val yFrac: Float,
    val speed: Float,
    val size: Float,
    val alpha: Float,
)

private val WispGradientColors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent)
private val SunHaloColors = listOf(Color(0x55FFF4C2), Color(0x1EFFE399), Color.Transparent)

/**
 * Low-CPU stylized atmospheric sky backdrop with gentle procedural particles.
 * Defers animation phase reads strictly to the Draw phase ([drawWithCache]) so recomposition count
 * stays at zero, and caches all gradient [Brush]es across frames.
 * Respects [reducedMotion] by freezing animation cleanly with zero frame loop overhead.
 */
@Composable
fun StylizedWeatherBackground(
    condition: WeatherCondition,
    isDay: Boolean,
    reducedMotion: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = remember(condition, isDay) { skyPaletteFor(condition, isDay) }

    val particles = remember(condition, isDay) {
        val count = when {
            condition.isPrecipitation -> 28
            !isDay -> 32
            else -> 6
        }
        List(count) { i ->
            // Deterministic golden-ratio spread (no Random allocations)
            val x = ((i * 0.6180339f) % 1f)
            val y = ((i * 0.3819660f + 0.13f) % 1f)
            AtmosphericParticle(
                xFrac = x,
                yFrac = y,
                speed = 0.65f + (i % 5) * 0.14f,
                size = 1.5f + (i % 4) * 1.1f,
                alpha = 0.20f + (i % 4) * 0.12f,
            )
        }
    }

    // Keep State<Float> without reading .value during Composition so animation only triggers Draw.
    val progressState: State<Float> = if (reducedMotion) {
        remember { mutableFloatStateOf(0.25f) }
    } else {
        val transition = rememberInfiniteTransition(label = "sky_motion")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "sky_phase",
        )
    }

    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawWithCache {
                val w = size.width
                val h = size.height

                val skyBrush = Brush.verticalGradient(
                    0f to palette.top,
                    0.48f to palette.middle,
                    1f to palette.bottom,
                )

                val isSnow = isSnowCondition(condition)
                val isRain = condition.isPrecipitation && !isSnow
                val showSunHalo = isDay && (
                    (condition == WeatherCondition.CLEAR) ||
                        (condition == WeatherCondition.MAINLY_CLEAR) ||
                        (condition == WeatherCondition.PARTLY_CLOUDY)
                    )

                val sunCenter = Offset(w * 0.82f, h * 0.14f)
                val glowRadius = (w * 0.62f).coerceAtLeast(1f)
                val sunHaloBrush = if (showSunHalo) {
                    Brush.radialGradient(
                        colors = SunHaloColors,
                        center = sunCenter,
                        radius = glowRadius,
                    )
                } else {
                    null
                }

                val isCloudWisps = !isRain && !isSnow && isDay
                val wispRadii = if (isCloudWisps) {
                    FloatArray(particles.size) { i ->
                        (w * (0.22f + particles[i].size * 0.04f)).coerceAtLeast(1f)
                    }
                } else {
                    null
                }
                val wispBrushes = if (isCloudWisps && (wispRadii != null)) {
                    Array(particles.size) { i ->
                        Brush.radialGradient(
                            colors = WispGradientColors,
                            center = Offset.Zero,
                            radius = wispRadii[i],
                        )
                    }
                } else {
                    null
                }

                val streakLen = h * 0.032f
                val slant = w * 0.015f
                val starZoneHeight = h * 0.52f

                onDrawBehind {
                    val progress = progressState.value
                    drawRect(brush = skyBrush)

                    if (sunHaloBrush != null) {
                        drawCircle(
                            brush = sunHaloBrush,
                            radius = glowRadius,
                            center = sunCenter,
                        )
                    }

                    when {
                        isRain -> {
                            for (i in particles.indices) {
                                val p = particles[i]
                                val y = ((p.yFrac + progress * p.speed * 4f) % 1f) * h
                                val x = ((p.xFrac - progress * 0.35f + 1f) % 1f) * w
                                drawLine(
                                    color = Color.White.copy(alpha = p.alpha * 0.7f),
                                    start = Offset(x, y),
                                    end = Offset(x - slant, y + streakLen),
                                    strokeWidth = p.size * 0.75f,
                                    cap = StrokeCap.Round,
                                )
                            }
                        }
                        isSnow -> {
                            for (i in particles.indices) {
                                val p = particles[i]
                                val y = ((p.yFrac + progress * p.speed * 1.5f) % 1f) * h
                                val drift = sin((progress * 6.283f + p.xFrac * 12f).toDouble()).toFloat() * w * 0.025f
                                val x = (p.xFrac * w + drift).coerceIn(0f, w)
                                drawCircle(
                                    color = Color.White.copy(alpha = p.alpha),
                                    radius = p.size * 1.4f,
                                    center = Offset(x, y),
                                )
                            }
                        }
                        !isDay -> {
                            // Subtle starfield in upper sky
                            for (i in particles.indices) {
                                val p = particles[i]
                                val twinkle = 0.55f + 0.45f * sin(
                                    ((progress * 6.283f * p.speed) + p.xFrac * 18f).toDouble(),
                                ).toFloat()
                                drawCircle(
                                    color = Color.White.copy(alpha = p.alpha * twinkle),
                                    radius = p.size * 0.85f,
                                    center = Offset(p.xFrac * w, p.yFrac * starZoneHeight),
                                )
                            }
                        }
                        (wispBrushes != null) && (wispRadii != null) -> {
                            // Soft drifting cloud wisps using pre-cached origin-centered radial brushes
                            for (i in particles.indices) {
                                val p = particles[i]
                                val x = ((p.xFrac + progress * p.speed * 0.35f) % 1.3f - 0.15f) * w
                                val y = h * (0.08f + p.yFrac * 0.36f)
                                translate(left = x, top = y) {
                                    drawCircle(
                                        brush = wispBrushes[i],
                                        radius = wispRadii[i],
                                        center = Offset.Zero,
                                    )
                                }
                            }
                        }
                    }
                }
            },
    )
}
