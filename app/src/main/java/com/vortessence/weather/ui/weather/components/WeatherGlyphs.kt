package com.vortessence.weather.ui.weather.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

/**
 * Lightweight, zero-asset vector weather condition icons drawn on Compose [Canvas].
 */
@Composable
fun WeatherConditionGlyph(
    condition: WeatherCondition,
    isDay: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    tintOverride: Color? = null,
) {
    Canvas(modifier = modifier.size(size)) {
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
                    drawSun(Offset(w * 0.5f, h * 0.5f), w * 0.24f, sunTop, sunBottom)
                } else {
                    drawFilledCrescentMoon(
                        center = Offset(w * 0.48f, h * 0.52f),
                        radius = w * 0.34f,
                        topColor = moonTop,
                        bottomColor = moonBottom,
                    )
                    // Subtle clear-sky sparkle tucked inside the crescent's upper-right arc
                    drawSparkleStar(Offset(w * 0.72f, h * 0.28f), w * 0.085f, starColor)
                    drawCircle(starColor.copy(alpha = 0.78f), radius = w * 0.032f, center = Offset(w * 0.81f, h * 0.44f))
                }
            }
            WeatherCondition.MAINLY_CLEAR, WeatherCondition.PARTLY_CLOUDY -> {
                if (isDay) {
                    drawSun(Offset(w * 0.64f, h * 0.34f), w * 0.17f, sunTop, sunBottom)
                } else {
                    drawFilledCrescentMoon(
                        center = Offset(w * 0.66f, h * 0.34f),
                        radius = w * 0.25f,
                        topColor = moonTop,
                        bottomColor = moonBottom,
                    )
                    drawSparkleStar(Offset(w * 0.84f, h * 0.19f), w * 0.055f, starColor.copy(alpha = 0.88f))
                }
                drawCloud(Offset(w * 0.44f, h * 0.63f), w * 0.64f, cloudLightTop, cloudLightBottom)
            }
            WeatherCondition.OVERCAST -> {
                drawCloud(Offset(w * 0.58f, h * 0.44f), w * 0.52f, cloudDarkTop, cloudDarkBottom)
                drawCloud(Offset(w * 0.44f, h * 0.61f), w * 0.66f, cloudLightTop, cloudLightBottom)
            }
            WeatherCondition.FOG, WeatherCondition.DEPOSITING_RIME_FOG -> {
                drawCloud(Offset(w * 0.5f, h * 0.40f), w * 0.60f, cloudDarkTop, cloudDarkBottom)
                val stroke = (w * 0.07f).coerceAtLeast(1.6f)
                drawLine(cloudLightTop.copy(alpha = 0.92f), Offset(w * 0.18f, h * 0.64f), Offset(w * 0.82f, h * 0.64f), stroke, StrokeCap.Round)
                drawLine(cloudLightBottom.copy(alpha = 0.80f), Offset(w * 0.25f, h * 0.76f), Offset(w * 0.75f, h * 0.76f), stroke, StrokeCap.Round)
                drawLine(cloudDarkTop.copy(alpha = 0.68f), Offset(w * 0.33f, h * 0.88f), Offset(w * 0.67f, h * 0.88f), stroke, StrokeCap.Round)
            }
            WeatherCondition.LIGHT_DRIZZLE,
            WeatherCondition.MODERATE_DRIZZLE,
            WeatherCondition.DENSE_DRIZZLE,
            WeatherCondition.FREEZING_DRIZZLE,
            WeatherCondition.SLIGHT_RAIN,
            WeatherCondition.MODERATE_RAIN,
            WeatherCondition.RAIN_SHOWERS,
            -> {
                drawCloud(Offset(w * 0.5f, h * 0.42f), w * 0.64f, cloudLightTop, cloudLightBottom)
                drawRainDrops(w, h, rainColor, heavy = false)
            }
            WeatherCondition.HEAVY_RAIN,
            WeatherCondition.FREEZING_RAIN,
            WeatherCondition.HEAVY_RAIN_SHOWERS,
            -> {
                drawCloud(Offset(w * 0.5f, h * 0.40f), w * 0.66f, cloudDarkTop, cloudDarkBottom)
                drawRainDrops(w, h, rainColor, heavy = true)
            }
            WeatherCondition.SLIGHT_SNOW,
            WeatherCondition.MODERATE_SNOW,
            WeatherCondition.HEAVY_SNOW,
            WeatherCondition.SNOW_GRAINS,
            WeatherCondition.SNOW_SHOWERS,
            -> {
                drawCloud(Offset(w * 0.5f, h * 0.42f), w * 0.64f, cloudLightTop, cloudLightBottom)
                val flakeR = w * 0.075f
                drawSnowflake(Offset(w * 0.31f, h * 0.73f), flakeR, snowColor)
                drawSnowflake(Offset(w * 0.51f, h * 0.84f), flakeR, snowColor)
                drawSnowflake(Offset(w * 0.70f, h * 0.73f), flakeR, snowColor)
            }
            WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_WITH_HAIL -> {
                drawCloud(Offset(w * 0.5f, h * 0.38f), w * 0.66f, cloudDarkTop, cloudDarkBottom)
                val bolt = Path().apply {
                    moveTo(w * 0.54f, h * 0.50f)
                    lineTo(w * 0.37f, h * 0.71f)
                    lineTo(w * 0.49f, h * 0.71f)
                    lineTo(w * 0.42f, h * 0.93f)
                    lineTo(w * 0.65f, h * 0.65f)
                    lineTo(w * 0.53f, h * 0.65f)
                    close()
                }
                drawPath(
                    path = bolt,
                    brush = Brush.verticalGradient(
                        colors = listOf(boltTop, boltBottom),
                        startY = h * 0.50f,
                        endY = h * 0.93f,
                    ),
                )
                if (condition == WeatherCondition.THUNDERSTORM_WITH_HAIL) {
                    val hailR = w * 0.045f
                    drawCircle(snowColor, hailR, Offset(w * 0.28f, h * 0.77f))
                    drawCircle(snowColor, hailR, Offset(w * 0.73f, h * 0.77f))
                }
            }
            WeatherCondition.UNKNOWN -> {
                drawCloud(Offset(w * 0.5f, h * 0.54f), w * 0.62f, cloudDarkTop, cloudDarkBottom)
            }
        }
    }
}

private fun DrawScope.drawSun(center: Offset, radius: Float, topColor: Color, bottomColor: Color) {
    val brush = Brush.linearGradient(
        colors = listOf(topColor, bottomColor),
        start = Offset(center.x - radius, center.y - radius),
        end = Offset(center.x + radius, center.y + radius),
    )
    drawCircle(brush = brush, radius = radius, center = center)
    val rayStart = radius * 1.30f
    val rayEnd = radius * 1.66f
    val stroke = (radius * 0.25f).coerceAtLeast(1.7f)
    for (i in 0 until 8) {
        val angle = ((i * 45.0) * PI) / 180.0
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()
        drawLine(
            brush = brush,
            start = Offset(center.x + cosA * rayStart, center.y + sinA * rayStart),
            end = Offset(center.x + cosA * rayEnd, center.y + sinA * rayEnd),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawFilledCrescentMoon(
    center: Offset,
    radius: Float,
    topColor: Color,
    bottomColor: Color,
) {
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
    drawPath(
        path = crescent,
        brush = Brush.linearGradient(
            colors = listOf(topColor, bottomColor),
            start = Offset(center.x - radius, center.y - radius),
            end = Offset(center.x + radius, center.y + radius),
        ),
    )
}

private fun DrawScope.drawSparkleStar(center: Offset, radius: Float, color: Color) {
    val inner = radius * 0.30f
    val path = Path().apply {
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
    drawPath(path = path, color = color)
}

private fun DrawScope.drawCloud(center: Offset, width: Float, topColor: Color, bottomColor: Color) {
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
    drawCircle(brush = brush, radius = mainPuffR, center = Offset(center.x - width * 0.13f, mainPuffCy))
    drawCircle(brush = brush, radius = rightPuffR, center = Offset(center.x + width * 0.18f, top + baseHeight * 0.16f))
    drawRoundRect(
        brush = brush,
        topLeft = Offset(left, top),
        size = Size(width, baseHeight),
        cornerRadius = CornerRadius(baseHeight * 0.5f, baseHeight * 0.5f),
    )
}

private fun DrawScope.drawRainDrops(w: Float, h: Float, color: Color, heavy: Boolean) {
    val stroke = (w * 0.072f).coerceAtLeast(1.6f)
    val cols = if (heavy) listOf(0.28f, 0.44f, 0.60f, 0.74f) else listOf(0.34f, 0.52f, 0.70f)
    val dropLen = if (heavy) 0.22f else 0.19f
    cols.forEachIndexed { idx, xFrac ->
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
        val angle = (i * 60.0) * PI / 180.0
        val dx = cos(angle).toFloat() * radius
        val dy = sin(angle).toFloat() * radius
        drawLine(
            color = color,
            start = Offset(center.x - dx, center.y - dy),
            end = Offset(center.x + dx, center.y + dy),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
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
