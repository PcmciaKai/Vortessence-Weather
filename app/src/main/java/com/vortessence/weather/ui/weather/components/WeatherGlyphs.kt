package com.vortessence.weather.ui.weather.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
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
        val sunColor = tintOverride ?: Color(0xFFFFC446)
        val moonColor = tintOverride ?: Color(0xFFD6E4FF)
        val cloudLight = tintOverride ?: Color(0xFFF3F6FC)
        val cloudDark = tintOverride ?: Color(0xFFB5C4D8)
        val rainColor = tintOverride ?: Color(0xFF63B3FF)
        val snowColor = tintOverride ?: Color(0xFFE3F2FF)
        val boltColor = tintOverride ?: Color(0xFFFFD54F)

        when (condition) {
            WeatherCondition.CLEAR -> {
                if (isDay) drawSun(Offset(w * 0.5f, h * 0.5f), w * 0.24f, sunColor)
                else drawCrescentMoon(Offset(w * 0.5f, h * 0.5f), w * 0.28f, moonColor)
            }
            WeatherCondition.MAINLY_CLEAR, WeatherCondition.PARTLY_CLOUDY -> {
                if (isDay) drawSun(Offset(w * 0.64f, h * 0.34f), w * 0.17f, sunColor)
                else drawCrescentMoon(Offset(w * 0.66f, h * 0.34f), w * 0.18f, moonColor)
                drawCloud(Offset(w * 0.44f, h * 0.62f), w * 0.62f, cloudLight)
            }
            WeatherCondition.OVERCAST -> {
                drawCloud(Offset(w * 0.58f, h * 0.44f), w * 0.52f, cloudDark)
                drawCloud(Offset(w * 0.45f, h * 0.60f), w * 0.66f, cloudLight)
            }
            WeatherCondition.FOG, WeatherCondition.DEPOSITING_RIME_FOG -> {
                drawCloud(Offset(w * 0.5f, h * 0.42f), w * 0.60f, cloudDark)
                val stroke = w * 0.08f
                drawLine(cloudLight, Offset(w * 0.2f, h * 0.68f), Offset(w * 0.8f, h * 0.68f), stroke, StrokeCap.Round)
                drawLine(cloudDark, Offset(w * 0.28f, h * 0.83f), Offset(w * 0.72f, h * 0.83f), stroke, StrokeCap.Round)
            }
            WeatherCondition.LIGHT_DRIZZLE,
            WeatherCondition.MODERATE_DRIZZLE,
            WeatherCondition.DENSE_DRIZZLE,
            WeatherCondition.FREEZING_DRIZZLE,
            WeatherCondition.SLIGHT_RAIN,
            WeatherCondition.MODERATE_RAIN,
            WeatherCondition.RAIN_SHOWERS -> {
                drawCloud(Offset(w * 0.5f, h * 0.42f), w * 0.64f, cloudLight)
                drawRainDrops(w, h, rainColor, heavy = false)
            }
            WeatherCondition.HEAVY_RAIN,
            WeatherCondition.FREEZING_RAIN,
            WeatherCondition.HEAVY_RAIN_SHOWERS -> {
                drawCloud(Offset(w * 0.5f, h * 0.40f), w * 0.66f, cloudDark)
                drawRainDrops(w, h, rainColor, heavy = true)
            }
            WeatherCondition.SLIGHT_SNOW,
            WeatherCondition.MODERATE_SNOW,
            WeatherCondition.HEAVY_SNOW,
            WeatherCondition.SNOW_GRAINS,
            WeatherCondition.SNOW_SHOWERS -> {
                drawCloud(Offset(w * 0.5f, h * 0.42f), w * 0.64f, cloudLight)
                val r = w * 0.06f
                drawCircle(snowColor, r, Offset(w * 0.32f, h * 0.74f))
                drawCircle(snowColor, r, Offset(w * 0.50f, h * 0.82f))
                drawCircle(snowColor, r, Offset(w * 0.68f, h * 0.74f))
            }
            WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_WITH_HAIL -> {
                drawCloud(Offset(w * 0.5f, h * 0.38f), w * 0.66f, cloudDark)
                val bolt = Path().apply {
                    moveTo(w * 0.54f, h * 0.52f)
                    lineTo(w * 0.38f, h * 0.72f)
                    lineTo(w * 0.50f, h * 0.72f)
                    lineTo(w * 0.42f, h * 0.92f)
                    lineTo(w * 0.65f, h * 0.66f)
                    lineTo(w * 0.52f, h * 0.66f)
                    close()
                }
                drawPath(bolt, boltColor)
            }
            WeatherCondition.UNKNOWN -> {
                drawCloud(Offset(w * 0.5f, h * 0.54f), w * 0.62f, cloudDark)
            }
        }
    }
}

private fun DrawScope.drawSun(center: Offset, radius: Float, color: Color) {
    drawCircle(color = color, radius = radius, center = center)
    val rayStart = radius * 1.32f
    val rayEnd = radius * 1.72f
    val stroke = (radius * 0.28f).coerceAtLeast(1.8f)
    for (i in 0 until 8) {
        val angle = ((i * 45.0) * PI) / 180.0
        val cosA = cos(angle).toFloat()
        val sinA = sin(angle).toFloat()
        drawLine(
            color = color,
            start = Offset(center.x + cosA * rayStart, center.y + sinA * rayStart),
            end = Offset(center.x + cosA * rayEnd, center.y + sinA * rayEnd),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}

private fun DrawScope.drawCrescentMoon(center: Offset, radius: Float, color: Color) {
    // Draw a crisp crescent arc without expensive offscreen compositing layers
    drawArc(
        color = color,
        startAngle = 35f,
        sweepAngle = 235f,
        useCenter = false,
        topLeft = Offset(center.x - radius * 0.78f, center.y - radius * 0.78f),
        size = Size(radius * 1.56f, radius * 1.56f),
        style = Stroke(width = radius * 0.44f, cap = StrokeCap.Round),
    )
}

private fun DrawScope.drawCloud(center: Offset, width: Float, color: Color) {
    val baseHeight = width * 0.36f
    val left = center.x - width * 0.5f
    val top = center.y - baseHeight * 0.3f
    drawRoundRect(
        color = color,
        topLeft = Offset(left, top),
        size = Size(width, baseHeight),
        cornerRadius = CornerRadius(baseHeight * 0.5f, baseHeight * 0.5f),
    )
    drawCircle(color = color, radius = width * 0.25f, center = Offset(center.x - width * 0.14f, top + baseHeight * 0.08f))
    drawCircle(color = color, radius = width * 0.20f, center = Offset(center.x + width * 0.18f, top + baseHeight * 0.18f))
}

private fun DrawScope.drawRainDrops(w: Float, h: Float, color: Color, heavy: Boolean) {
    val stroke = w * 0.075f
    val cols = if (heavy) listOf(0.28f, 0.44f, 0.60f, 0.74f) else listOf(0.34f, 0.52f, 0.70f)
    cols.forEachIndexed { idx, xFrac ->
        val yOffset = if (idx % 2 == 0) 0f else h * 0.07f
        drawLine(
            color = color,
            start = Offset(w * xFrac, h * 0.64f + yOffset),
            end = Offset(w * (xFrac - 0.06f), h * 0.84f + yOffset),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
