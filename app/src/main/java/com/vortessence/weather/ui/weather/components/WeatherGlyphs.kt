package com.vortessence.weather.ui.weather.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.vortessence.weather.core.model.WeatherCondition
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val SunRayCos = FloatArray(8) { i -> cos(((i * 45.0) * PI) / 180.0).toFloat() }
private val SunRaySin = FloatArray(8) { i -> sin(((i * 45.0) * PI) / 180.0).toFloat() }
private val SnowflakeCos = FloatArray(3) { i -> cos(((i * 60.0) * PI) / 180.0).toFloat() }
private val SnowflakeSin = FloatArray(3) { i -> sin(((i * 60.0) * PI) / 180.0).toFloat() }
private val HeavyRainCols = floatArrayOf(0.28f, 0.44f, 0.60f, 0.74f)
private val LightRainCols = floatArrayOf(0.34f, 0.52f, 0.70f)

private class CachedCloud(
    val brush: Brush,
    val mainPuffCenter: Offset,
    val mainPuffRadius: Float,
    val rightPuffCenter: Offset,
    val rightPuffRadius: Float,
    val baseTopLeft: Offset,
    val baseSize: Size,
    val cornerRadius: CornerRadius,
) {
    fun draw(scope: DrawScope) {
        scope.drawCircle(brush = brush, radius = mainPuffRadius, center = mainPuffCenter)
        scope.drawCircle(brush = brush, radius = rightPuffRadius, center = rightPuffCenter)
        scope.drawRoundRect(
            brush = brush,
            topLeft = baseTopLeft,
            size = baseSize,
            cornerRadius = cornerRadius,
        )
    }
}

private fun buildCachedCloud(center: Offset, width: Float, topColor: Color, bottomColor: Color): CachedCloud {
    val baseHeight = width * 0.36f
    val left = center.x - width * 0.5f
    val top = center.y - baseHeight * 0.30f
    val mainPuffR = width * 0.255f
    val rightPuffR = width * 0.20f
    val mainPuffCy = top + baseHeight * 0.06f
    val brush = Brush.verticalGradient(
        colors = listOf(topColor, bottomColor),
        startY = mainPuffCy - mainPuffR,
        endY = top + baseHeight,
    )
    return CachedCloud(
        brush = brush,
        mainPuffCenter = Offset(center.x - width * 0.13f, mainPuffCy),
        mainPuffRadius = mainPuffR,
        rightPuffCenter = Offset(center.x + width * 0.18f, top + baseHeight * 0.16f),
        rightPuffRadius = rightPuffR,
        baseTopLeft = Offset(left, top),
        baseSize = Size(width, baseHeight),
        cornerRadius = CornerRadius(baseHeight * 0.5f, baseHeight * 0.5f),
    )
}

private class CachedSun(
    val brush: Brush,
    val center: Offset,
    val radius: Float,
    val strokeWidth: Float,
    val rayStarts: Array<Offset>,
    val rayEnds: Array<Offset>,
) {
    fun draw(scope: DrawScope) {
        scope.drawCircle(brush = brush, radius = radius, center = center)
        for (i in rayStarts.indices) {
            scope.drawLine(
                brush = brush,
                start = rayStarts[i],
                end = rayEnds[i],
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun buildCachedSun(center: Offset, radius: Float, topColor: Color, bottomColor: Color): CachedSun {
    val brush = Brush.linearGradient(
        colors = listOf(topColor, bottomColor),
        start = Offset(center.x - radius, center.y - radius),
        end = Offset(center.x + radius, center.y + radius),
    )
    val rayStart = radius * 1.30f
    val rayEnd = radius * 1.66f
    val stroke = (radius * 0.25f).coerceAtLeast(1.7f)
    val starts = Array(8) { i ->
        Offset(center.x + SunRayCos[i] * rayStart, center.y + SunRaySin[i] * rayStart)
    }
    val ends = Array(8) { i ->
        Offset(center.x + SunRayCos[i] * rayEnd, center.y + SunRaySin[i] * rayEnd)
    }
    return CachedSun(brush, center, radius, stroke, starts, ends)
}

private class CachedCrescentMoon(
    val path: Path,
    val brush: Brush,
) {
    fun draw(scope: DrawScope) {
        scope.drawPath(path = path, brush = brush)
    }
}

private fun buildCachedCrescentMoon(
    center: Offset,
    radius: Float,
    topColor: Color,
    bottomColor: Color,
): CachedCrescentMoon {
    val outer = Path().apply {
        addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
    }
    val cutCx = center.x + radius * 0.42f
    val cutCy = center.y - radius * 0.34f
    val cutR = radius * 0.88f
    val cutout = Path().apply {
        addOval(Rect(cutCx - cutR, cutCy - cutR, cutCx + cutR, cutCy + cutR))
    }
    val crescent = Path.combine(PathOperation.Difference, outer, cutout)
    val brush = Brush.linearGradient(
        colors = listOf(topColor, bottomColor),
        start = Offset(center.x - radius, center.y - radius),
        end = Offset(center.x + radius, center.y + radius),
    )
    return CachedCrescentMoon(crescent, brush)
}

private fun buildSparkleStarPath(center: Offset, radius: Float): Path {
    val inner = radius * 0.30f
    return Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + inner, center.y - inner)
        lineTo(center.x + radius, center.y)
        lineTo(center.x + inner, center.y + inner)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - inner, center.y + inner)
        lineTo(center.x - radius, center.y)
        lineTo(center.x - inner, center.y - inner)
        close()
    }
}

private fun DrawScope.drawRainDrops(w: Float, h: Float, color: Color, heavy: Boolean) {
    val stroke = (w * 0.072f).coerceAtLeast(1.6f)
    val cols = if (heavy) HeavyRainCols else LightRainCols
    val dropLen = if (heavy) 0.22f else 0.19f
    for (idx in cols.indices) {
        val xFrac = cols[idx]
        val yOffset = if (idx % 2 == 0) 0f else h * 0.07f
        drawLine(
            color = color,
            start = Offset(w * xFrac, h * 0.64f + yOffset),
            end = Offset(w * (xFrac - 0.06f), h * (0.64f + dropLen) + yOffset),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawSnowflake(center: Offset, radius: Float, color: Color) {
    val stroke = (radius * 0.36f).coerceAtLeast(1.2f)
    for (i in 0 until 3) {
        val dx = SnowflakeCos[i] * radius
        val dy = SnowflakeSin[i] * radius
        drawLine(
            color = color,
            start = Offset(center.x - dx, center.y - dy),
            end = Offset(center.x + dx, center.y + dy),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

/**
 * Lightweight, zero-asset vector weather condition icons drawn with [drawWithCache] so all
 * [Path]s (including boolean crescent moon cutouts) and gradient [Brush]es are allocated once
 * per size/condition change instead of on every redraw.
 */
@Composable
fun WeatherConditionGlyph(
    condition: WeatherCondition,
    isDay: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    tintOverride: Color? = null,
) {
    Spacer(
        modifier = modifier
            .size(size)
            .drawWithCache {
                val w = this.size.width
                val h = this.size.height

                val sunTop = tintOverride ?: Color(0xFFFFDE59)
                val sunBottom = tintOverride ?: Color(0xFFFFA726)
                val moonTop = tintOverride ?: Color(0xFFDBE8FF)
                val moonBottom = tintOverride ?: Color(0xFF8AB2F5)
                val starColor = tintOverride ?: Color(0xFFE3EDFF)
                val cloudLightTop = tintOverride ?: Color(0xFFFFFFFF)
                val cloudLightBottom = tintOverride ?: Color(0xFFDCE6F4)
                val cloudDarkTop = tintOverride ?: Color(0xFFC5D3E5)
                val cloudDarkBottom = tintOverride ?: Color(0xFF93A7C2)
                val rainColor = tintOverride ?: Color(0xFF5EB4FF)
                val snowColor = tintOverride ?: Color(0xFFE8F4FF)
                val boltTop = tintOverride ?: Color(0xFFFFE566)
                val boltBottom = tintOverride ?: Color(0xFFFFA726)

                when (condition) {
                    WeatherCondition.CLEAR -> {
                        if (isDay) {
                            val sun = buildCachedSun(Offset(w * 0.5f, h * 0.5f), w * 0.24f, sunTop, sunBottom)
                            onDrawBehind { sun.draw(this) }
                        } else {
                            val moon = buildCachedCrescentMoon(
                                center = Offset(w * 0.48f, h * 0.52f),
                                radius = w * 0.34f,
                                topColor = moonTop,
                                bottomColor = moonBottom,
                            )
                            val sparkle = buildSparkleStarPath(Offset(w * 0.72f, h * 0.28f), w * 0.085f)
                            val dotColor = starColor.copy(alpha = 0.78f)
                            val dotCenter = Offset(w * 0.81f, h * 0.44f)
                            val dotRadius = w * 0.032f
                            onDrawBehind {
                                moon.draw(this)
                                drawPath(path = sparkle, color = starColor)
                                drawCircle(dotColor, radius = dotRadius, center = dotCenter)
                            }
                        }
                    }
                    WeatherCondition.MAINLY_CLEAR, WeatherCondition.PARTLY_CLOUDY -> {
                        val cloud = buildCachedCloud(Offset(w * 0.44f, h * 0.63f), w * 0.64f, cloudLightTop, cloudLightBottom)
                        if (isDay) {
                            val sun = buildCachedSun(Offset(w * 0.64f, h * 0.34f), w * 0.17f, sunTop, sunBottom)
                            onDrawBehind {
                                sun.draw(this)
                                cloud.draw(this)
                            }
                        } else {
                            val moon = buildCachedCrescentMoon(
                                center = Offset(w * 0.66f, h * 0.34f),
                                radius = w * 0.25f,
                                topColor = moonTop,
                                bottomColor = moonBottom,
                            )
                            val sparkle = buildSparkleStarPath(Offset(w * 0.84f, h * 0.19f), w * 0.055f)
                            val sparkleColor = starColor.copy(alpha = 0.88f)
                            onDrawBehind {
                                moon.draw(this)
                                drawPath(path = sparkle, color = sparkleColor)
                                cloud.draw(this)
                            }
                        }
                    }
                    WeatherCondition.OVERCAST -> {
                        val backCloud = buildCachedCloud(Offset(w * 0.58f, h * 0.44f), w * 0.52f, cloudDarkTop, cloudDarkBottom)
                        val frontCloud = buildCachedCloud(Offset(w * 0.44f, h * 0.61f), w * 0.66f, cloudLightTop, cloudLightBottom)
                        onDrawBehind {
                            backCloud.draw(this)
                            frontCloud.draw(this)
                        }
                    }
                    WeatherCondition.FOG, WeatherCondition.DEPOSITING_RIME_FOG -> {
                        val cloud = buildCachedCloud(Offset(w * 0.5f, h * 0.40f), w * 0.60f, cloudDarkTop, cloudDarkBottom)
                        val stroke = (w * 0.07f).coerceAtLeast(1.6f)
                        val c1 = cloudLightTop.copy(alpha = 0.92f)
                        val c2 = cloudLightBottom.copy(alpha = 0.80f)
                        val c3 = cloudDarkTop.copy(alpha = 0.68f)
                        onDrawBehind {
                            cloud.draw(this)
                            drawLine(c1, Offset(w * 0.18f, h * 0.64f), Offset(w * 0.82f, h * 0.64f), stroke, StrokeCap.Round)
                            drawLine(c2, Offset(w * 0.25f, h * 0.76f), Offset(w * 0.75f, h * 0.76f), stroke, StrokeCap.Round)
                            drawLine(c3, Offset(w * 0.33f, h * 0.88f), Offset(w * 0.67f, h * 0.88f), stroke, StrokeCap.Round)
                        }
                    }
                    WeatherCondition.LIGHT_DRIZZLE,
                    WeatherCondition.MODERATE_DRIZZLE,
                    WeatherCondition.DENSE_DRIZZLE,
                    WeatherCondition.FREEZING_DRIZZLE,
                    WeatherCondition.SLIGHT_RAIN,
                    WeatherCondition.MODERATE_RAIN,
                    WeatherCondition.RAIN_SHOWERS,
                    -> {
                        val cloud = buildCachedCloud(Offset(w * 0.5f, h * 0.42f), w * 0.64f, cloudLightTop, cloudLightBottom)
                        onDrawBehind {
                            cloud.draw(this)
                            drawRainDrops(w, h, rainColor, heavy = false)
                        }
                    }
                    WeatherCondition.HEAVY_RAIN,
                    WeatherCondition.FREEZING_RAIN,
                    WeatherCondition.HEAVY_RAIN_SHOWERS,
                    -> {
                        val cloud = buildCachedCloud(Offset(w * 0.5f, h * 0.40f), w * 0.66f, cloudDarkTop, cloudDarkBottom)
                        onDrawBehind {
                            cloud.draw(this)
                            drawRainDrops(w, h, rainColor, heavy = true)
                        }
                    }
                    WeatherCondition.SLIGHT_SNOW,
                    WeatherCondition.MODERATE_SNOW,
                    WeatherCondition.HEAVY_SNOW,
                    WeatherCondition.SNOW_GRAINS,
                    WeatherCondition.SNOW_SHOWERS,
                    -> {
                        val cloud = buildCachedCloud(Offset(w * 0.5f, h * 0.42f), w * 0.64f, cloudLightTop, cloudLightBottom)
                        val flakeR = w * 0.075f
                        val p1 = Offset(w * 0.31f, h * 0.73f)
                        val p2 = Offset(w * 0.51f, h * 0.84f)
                        val p3 = Offset(w * 0.70f, h * 0.73f)
                        onDrawBehind {
                            cloud.draw(this)
                            drawSnowflake(p1, flakeR, snowColor)
                            drawSnowflake(p2, flakeR, snowColor)
                            drawSnowflake(p3, flakeR, snowColor)
                        }
                    }
                    WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_WITH_HAIL -> {
                        val cloud = buildCachedCloud(Offset(w * 0.5f, h * 0.38f), w * 0.66f, cloudDarkTop, cloudDarkBottom)
                        val bolt = Path().apply {
                            moveTo(w * 0.54f, h * 0.50f)
                            lineTo(w * 0.37f, h * 0.71f)
                            lineTo(w * 0.49f, h * 0.71f)
                            lineTo(w * 0.42f, h * 0.93f)
                            lineTo(w * 0.65f, h * 0.65f)
                            lineTo(w * 0.53f, h * 0.65f)
                            close()
                        }
                        val boltBrush = Brush.verticalGradient(
                            colors = listOf(boltTop, boltBottom),
                            startY = h * 0.50f,
                            endY = h * 0.93f,
                        )
                        val withHail = condition == WeatherCondition.THUNDERSTORM_WITH_HAIL
                        val hailR = w * 0.045f
                        val hailLeft = Offset(w * 0.28f, h * 0.77f)
                        val hailRight = Offset(w * 0.73f, h * 0.77f)
                        onDrawBehind {
                            cloud.draw(this)
                            drawPath(path = bolt, brush = boltBrush)
                            if (withHail) {
                                drawCircle(snowColor, hailR, hailLeft)
                                drawCircle(snowColor, hailR, hailRight)
                            }
                        }
                    }
                    WeatherCondition.UNKNOWN -> {
                        val cloud = buildCachedCloud(Offset(w * 0.5f, h * 0.54f), w * 0.62f, cloudDarkTop, cloudDarkBottom)
                        onDrawBehind { cloud.draw(this) }
                    }
                }
            },
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF101A2C)
@Composable
private fun WeatherGlyphGalleryPreview() {
    Column(
        modifier = Modifier
            .background(Color(0xFF101A2C))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeatherConditionGlyph(WeatherCondition.CLEAR, isDay = true, size = 44.dp)
            WeatherConditionGlyph(WeatherCondition.CLEAR, isDay = false, size = 44.dp)
            WeatherConditionGlyph(WeatherCondition.PARTLY_CLOUDY, isDay = true, size = 44.dp)
            WeatherConditionGlyph(WeatherCondition.PARTLY_CLOUDY, isDay = false, size = 44.dp)
            WeatherConditionGlyph(WeatherCondition.OVERCAST, isDay = true, size = 44.dp)
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            WeatherConditionGlyph(WeatherCondition.FOG, isDay = true, size = 44.dp)
            WeatherConditionGlyph(WeatherCondition.MODERATE_RAIN, isDay = true, size = 44.dp)
            WeatherConditionGlyph(WeatherCondition.HEAVY_RAIN, isDay = true, size = 44.dp)
            WeatherConditionGlyph(WeatherCondition.MODERATE_SNOW, isDay = true, size = 44.dp)
            WeatherConditionGlyph(WeatherCondition.THUNDERSTORM_WITH_HAIL, isDay = true, size = 44.dp)
        }
    }
}
