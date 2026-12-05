package com.vortessence.weather.ui.weather.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vortessence.weather.core.model.DailyPoint
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.UnitPreferences
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive swipeable multi-day forecast graph with High/Low ensemble curves,
 * min–max provider variation bands, and all days + weather condition icons aligned
 * directly underneath the x-axis.
 */
@Composable
fun DailyForecastCard(
    daily: List<DailyPoint>,
    todayDateIso: String,
    units: UnitPreferences,
    cardColor: Color,
    contentColor: Color,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
) {
    if (daily.isEmpty()) return

    var selectedIndex by remember(daily.size) { mutableIntStateOf(0) }
    val clampedIndex = selectedIndex.coerceIn(0, daily.lastIndex)
    val selectedDay = daily[clampedIndex]
    val haptics = LocalHapticFeedback.current
    val locale = LocalLocale.current.platformLocale

    val selectDay: (Int) -> Unit = { newIdx ->
        val safe = newIdx.coerceIn(0, daily.lastIndex)
        if (safe != clampedIndex) {
            selectedIndex = safe
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardColor),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${daily.size}-Day Forecast",
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                )
                if (clampedIndex != 0) {
                    Surface(
                        onClick = { selectDay(0) },
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Selected day scientific readout
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    WeatherConditionGlyph(
                        condition = selectedDay.condition,
                        isDay = true,
                        size = 30.dp,
                    )
                    Column {
                        Text(
                            text = "${TimeFormatHelper.formatDayLabel(selectedDay.localDateIso, todayDateIso, locale)}, ${TimeFormatHelper.formatDayShortDate(selectedDay.localDateIso, locale)} • ${selectedDay.condition.label}",
                            style = MaterialTheme.typography.labelLarge,
                            color = secondaryContentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        val hi = UnitFormatter.formatTemperature(selectedDay.temperatureMaxC.weightedMean, units.temperature, includeUnit = true)
                        val lo = UnitFormatter.formatTemperature(selectedDay.temperatureMinC.weightedMean, units.temperature, includeUnit = true)
                        Text(
                            text = "H: $hi  •  L: $lo",
                            style = MaterialTheme.typography.titleMedium,
                            color = contentColor,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    val prob = selectedDay.precipitationProbabilityMaxPercent?.weightedMean?.roundToInt()
                    val sum = selectedDay.precipitationSumMm?.weightedMean
                    if ((prob != null) || (sum != null)) {
                        Text(
                            text = listOfNotNull(
                                prob?.let { "$it%" },
                                sum?.let { UnitFormatter.formatPrecipitation(it, units.precipitation) },
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color(0xFF7CC4FF),
                        )
                    }
                    selectedDay.windSpeedMaxKmh?.let { wind ->
                        Text(
                            text = "Wind ${UnitFormatter.formatWindSpeed(wind.weightedMean, units.windSpeed)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryContentColor,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Swipeable daily high/low curve with plotted dots, temperature labels, and ensemble bands
            DailyChartCanvas(
                daily = daily,
                units = units,
                selectedIndex = clampedIndex,
                highColor = Color(0xFFFFB74D),
                lowColor = Color(0xFF64B5F6),
                gridColor = contentColor.copy(alpha = 0.14f),
                indicatorColor = contentColor,
                onSelectIndex = selectDay,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp),
            )

            // All days as tight x-axis labels with weather condition icons directly underneath
            DailyAxisAndIconStrip(
                daily = daily,
                todayDateIso = todayDateIso,
                selectedIndex = clampedIndex,
                locale = locale,
                contentColor = contentColor,
                secondaryContentColor = secondaryContentColor,
                onSelectIndex = selectDay,
            )

            // Provider spread for selected day's high temperature when multiple providers active
            if (selectedDay.temperatureMaxC.byProvider.size > 1) {
                Spacer(modifier = Modifier.height(10.dp))
                ProviderSpreadStrip(
                    ensemble = selectedDay.temperatureMaxC,
                    formatValue = { UnitFormatter.formatTemperature(it, units.temperature, decimals = 1) },
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                )
            }
        }
    }
}

@Composable
private fun DailyAxisAndIconStrip(
    daily: List<DailyPoint>,
    todayDateIso: String,
    selectedIndex: Int,
    locale: Locale,
    contentColor: Color,
    secondaryContentColor: Color,
    onSelectIndex: (Int) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        daily.forEachIndexed { idx, day ->
            val isSelected = idx == selectedIndex
            val shortLabel = if (idx == 0) {
                "Now"
            } else {
                TimeFormatHelper.formatDayLabel(day.localDateIso, todayDateIso, locale).take(3)
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (isSelected) contentColor.copy(alpha = 0.14f) else Color.Transparent,
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectIndex(idx) },
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) contentColor else secondaryContentColor,
                        maxLines = 1,
                        softWrap = false,
                    )
                    WeatherConditionGlyph(
                        condition = day.condition,
                        isDay = true,
                        size = 18.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyChartCanvas(
    daily: List<DailyPoint>,
    units: UnitPreferences,
    selectedIndex: Int,
    highColor: Color,
    lowColor: Color,
    gridColor: Color,
    indicatorColor: Color,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = daily.size
    val textMeasurer = rememberTextMeasurer()
    val latestOnSelect by rememberUpdatedState(onSelectIndex)

    Canvas(
        modifier = modifier.pointerInput(count) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startX = down.position.x
                val startY = down.position.y
                var lockedHorizontal = false

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    if (!change.pressed) {
                        latestOnSelect(dailyXToIndex(change.position.x, size.width.toFloat(), count))
                        break
                    }
                    val dx = change.position.x - startX
                    val dy = change.position.y - startY
                    if (!lockedHorizontal) {
                        val slop = viewConfiguration.touchSlop * 0.6f
                        if ((abs(dx) > slop) || (abs(dy) > slop)) {
                            if (abs(dx) >= abs(dy)) {
                                lockedHorizontal = true
                            } else {
                                break
                            }
                        }
                    }
                    if (lockedHorizontal) {
                        change.consume()
                        latestOnSelect(dailyXToIndex(change.position.x, size.width.toFloat(), count))
                    }
                }
            }
        },
    ) {
        if (count == 0) return@Canvas
        val gridPadH = 4.dp.toPx()
        val axisTopY = 8.dp.toPx()
        val axisBottomY = size.height - 4.dp.toPx()
        val curveTop = 22.dp.toPx()
        val curveBottom = (axisBottomY - 19.dp.toPx()).coerceAtLeast(curveTop + 1f)
        val curveH = (curveBottom - curveTop).coerceAtLeast(1f)

        // Subtle horizontal grid lines with bottom x-axis tightly aligned to the day labels below
        for (step in 0..2) {
            val y = axisTopY + (axisBottomY - axisTopY) * (step / 2f)
            drawLine(gridColor, Offset(gridPadH, y), Offset(size.width - gridPadH, y), 1.2f)
        }

        val allVals = daily.flatMap {
            listOf(it.temperatureMinC.min, it.temperatureMaxC.max)
        }
        val minVal = (allVals.minOrNull() ?: 0.0) - 1.0
        val maxVal = (allVals.maxOrNull() ?: 10.0) + 1.0
        val span = (maxVal - minVal).coerceAtLeast(2.0)

        // Column-centered X aligns every data point directly above its equal-width day column below
        fun xFor(index: Int): Float = ((index + 0.5f) / count.toFloat()) * size.width

        fun yFor(v: Double): Float {
            val norm = ((v - minVal) / span).coerceIn(0.0, 1.0)
            return curveTop + curveH * (1f - norm.toFloat())
        }

        if (count >= 2) {
            // High temperature min-max provider uncertainty band
            if (daily.any { it.temperatureMaxC.hasSpread }) {
                val band = Path().apply {
                    moveTo(xFor(0), yFor(daily[0].temperatureMaxC.max))
                    for (i in 1 until count) lineTo(xFor(i), yFor(daily[i].temperatureMaxC.max))
                    for (i in count - 1 downTo 0) lineTo(xFor(i), yFor(daily[i].temperatureMaxC.min))
                    close()
                }
                drawPath(band, highColor.copy(alpha = 0.22f))
            }

            // Low temperature min-max provider uncertainty band
            if (daily.any { it.temperatureMinC.hasSpread }) {
                val band = Path().apply {
                    moveTo(xFor(0), yFor(daily[0].temperatureMinC.max))
                    for (i in 1 until count) lineTo(xFor(i), yFor(daily[i].temperatureMinC.max))
                    for (i in count - 1 downTo 0) lineTo(xFor(i), yFor(daily[i].temperatureMinC.min))
                    close()
                }
                drawPath(band, lowColor.copy(alpha = 0.22f))
            }

            // High curve
            val highPath = Path().apply {
                moveTo(xFor(0), yFor(daily[0].temperatureMaxC.weightedMean))
                for (i in 1 until count) {
                    val x0 = xFor(i - 1)
                    val y0 = yFor(daily[i - 1].temperatureMaxC.weightedMean)
                    val x1 = xFor(i)
                    val y1 = yFor(daily[i].temperatureMaxC.weightedMean)
                    val cx = (x0 + x1) * 0.5f
                    cubicTo(cx, y0, cx, y1, x1, y1)
                }
            }
            drawPath(highPath, highColor, style = Stroke(4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))

            // Low curve
            val lowPath = Path().apply {
                moveTo(xFor(0), yFor(daily[0].temperatureMinC.weightedMean))
                for (i in 1 until count) {
                    val x0 = xFor(i - 1)
                    val y0 = yFor(daily[i - 1].temperatureMinC.weightedMean)
                    val x1 = xFor(i)
                    val y1 = yFor(daily[i].temperatureMinC.weightedMean)
                    val cx = (x0 + x1) * 0.5f
                    cubicTo(cx, y0, cx, y1, x1, y1)
                }
            }
            drawPath(lowPath, lowColor, style = Stroke(4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // Scrub vertical line
        val selX = xFor(selectedIndex)
        drawLine(
            color = indicatorColor.copy(alpha = 0.45f),
            start = Offset(selX, axisTopY),
            end = Offset(selX, axisBottomY),
            strokeWidth = 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        // Plotted points & temperature labels for every displayed day (sized cleanly for full °C/°F units)
        val labelFontSize = if (count >= 9) 8.5.sp else 9.5.sp
        val activeFontSize = if (count >= 9) 9.5.sp else 10.5.sp
        val normalHiStyle = TextStyle(color = highColor, fontSize = labelFontSize, fontWeight = FontWeight.Medium)
        val activeHiStyle = TextStyle(color = indicatorColor, fontSize = activeFontSize, fontWeight = FontWeight.Bold)
        val normalLoStyle = TextStyle(color = lowColor, fontSize = labelFontSize, fontWeight = FontWeight.Medium)
        val activeLoStyle = TextStyle(color = indicatorColor, fontSize = activeFontSize, fontWeight = FontWeight.Bold)

        for (i in 0 until count) {
            val day = daily[i]
            val cx = xFor(i)
            val hiY = yFor(day.temperatureMaxC.weightedMean)
            val loY = yFor(day.temperatureMinC.weightedMean)
            val isSelected = i == selectedIndex

            if (isSelected) {
                drawCircle(highColor.copy(alpha = 0.30f), 11f, Offset(cx, hiY))
                drawCircle(indicatorColor, 5f, Offset(cx, hiY))
                drawCircle(lowColor.copy(alpha = 0.30f), 11f, Offset(cx, loY))
                drawCircle(indicatorColor, 5f, Offset(cx, loY))
            } else {
                drawCircle(highColor, 3.8f, Offset(cx, hiY))
                drawCircle(lowColor, 3.8f, Offset(cx, loY))
            }

            val hiStr = UnitFormatter.formatTemperature(day.temperatureMaxC.weightedMean, units.temperature)
            val loStr = UnitFormatter.formatTemperature(day.temperatureMinC.weightedMean, units.temperature)

            val hiMeasured = textMeasurer.measure(hiStr, if (isSelected) activeHiStyle else normalHiStyle)
            val hiTextX = (cx - hiMeasured.size.width * 0.5f)
                .coerceIn(1f, (size.width - hiMeasured.size.width - 1f).coerceAtLeast(1f))
            val hiTextY = (hiY - hiMeasured.size.height - 5.dp.toPx()).coerceAtLeast(0f)
            drawText(hiMeasured, topLeft = Offset(hiTextX, hiTextY))

            val loMeasured = textMeasurer.measure(loStr, if (isSelected) activeLoStyle else normalLoStyle)
            val loTextX = (cx - loMeasured.size.width * 0.5f)
                .coerceIn(1f, (size.width - loMeasured.size.width - 1f).coerceAtLeast(1f))
            val loTextY = (loY + 5.dp.toPx())
                .coerceAtMost((axisBottomY - loMeasured.size.height - 1f).coerceAtLeast(0f))
            drawText(loMeasured, topLeft = Offset(loTextX, loTextY))
        }
    }
}

private fun dailyXToIndex(x: Float, width: Float, count: Int): Int {
    if (count <= 1 || width <= 0f) return 0
    return ((x / width).coerceIn(0f, 0.9999f) * count).toInt().coerceIn(0, count - 1)
}
