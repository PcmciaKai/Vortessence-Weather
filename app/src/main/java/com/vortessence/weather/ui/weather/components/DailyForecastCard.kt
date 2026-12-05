package com.vortessence.weather.ui.weather.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vortessence.weather.core.model.DailyPoint
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.UnitPreferences
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive swipeable daily forecast combining a scrubbable High/Low ensemble graph
 * (with per-day condition icons, plotted temperature points, and min–max provider bands)
 * and Pixel-Weather-style scannable daily range rows.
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

    val weekMin = remember(daily) { daily.minOf { it.temperatureMinC.weightedMean } }
    val weekMax = remember(daily) { daily.maxOf { it.temperatureMaxC.weightedMean } }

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
                } else {
                    Text(
                        text = "Tap or swipe days",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor,
                    )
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

            Spacer(modifier = Modifier.height(10.dp))

            // Per-day condition icon + day abbreviation header aligned directly over graph columns
            DailyIconHeaderStrip(
                daily = daily,
                todayDateIso = todayDateIso,
                selectedIndex = clampedIndex,
                locale = locale,
                contentColor = contentColor,
                secondaryContentColor = secondaryContentColor,
                onSelectIndex = selectDay,
            )

            Spacer(modifier = Modifier.height(2.dp))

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
                    .height(152.dp),
            )

            // Provider spread for selected day's high temperature when multiple providers active
            if (selectedDay.temperatureMaxC.byProvider.size > 1) {
                Spacer(modifier = Modifier.height(8.dp))
                ProviderSpreadStrip(
                    ensemble = selectedDay.temperatureMaxC,
                    formatValue = { UnitFormatter.formatTemperature(it, units.temperature, decimals = 1) },
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider(color = contentColor.copy(alpha = 0.12f))
            Spacer(modifier = Modifier.height(8.dp))

            // Scannable Pixel-Weather-style daily rows
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                daily.forEachIndexed { idx, day ->
                    val isSelected = idx == clampedIndex
                    Surface(
                        color = if (isSelected) contentColor.copy(alpha = 0.12f) else Color.Transparent,
                        shape = MaterialTheme.shapes.small,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { selectDay(idx) },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = TimeFormatHelper.formatDayLabel(day.localDateIso, todayDateIso, locale),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                color = contentColor,
                                modifier = Modifier.width(74.dp),
                            )
                            WeatherConditionGlyph(
                                condition = day.condition,
                                isDay = true,
                                size = 22.dp,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            val precipProb = day.precipitationProbabilityMaxPercent?.weightedMean?.roundToInt()
                            Text(
                                text = if (precipProb != null && precipProb >= 15) "$precipProb%" else "",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF7CC4FF),
                                modifier = Modifier.width(34.dp),
                            )
                            Text(
                                text = UnitFormatter.formatTemperature(day.temperatureMinC.weightedMean, units.temperature),
                                style = MaterialTheme.typography.bodyMedium,
                                color = secondaryContentColor,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.width(40.dp),
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(8.dp)
                                    .padding(horizontal = 6.dp),
                            ) {
                                DailyRangeBar(
                                    dayMin = day.temperatureMinC.weightedMean,
                                    dayMax = day.temperatureMaxC.weightedMean,
                                    weekMin = weekMin,
                                    weekMax = weekMax,
                                    trackColor = contentColor.copy(alpha = 0.16f),
                                )
                            }
                            Text(
                                text = UnitFormatter.formatTemperature(day.temperatureMaxC.weightedMean, units.temperature),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = contentColor,
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.width(40.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DailyIconHeaderStrip(
    daily: List<DailyPoint>,
    todayDateIso: String,
    selectedIndex: Int,
    locale: Locale,
    contentColor: Color,
    secondaryContentColor: Color,
    onSelectIndex: (Int) -> Unit,
) {
    val count = daily.size
    val displayIndices = remember(count) {
        if (count <= 7) (0 until count).toList() else computeAnchorIndices(count, desiredCount = 7)
    }
    val density = LocalDensity.current
    val padPx = with(density) { DAILY_CHART_PAD_DP.toPx() }
    val slotWidthPx = with(density) { 40.dp.toPx() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(42.dp),
    ) {
        val totalW = with(density) { maxWidth.toPx() }
        val chartW = (totalW - (padPx * 2f)).coerceAtLeast(1f)
        displayIndices.forEach { idx ->
            val day = daily[idx]
            val frac = if (count <= 1) 0.5f else idx.toFloat() / (count - 1).toFloat()
            val cx = padPx + (frac * chartW)
            val leftPx = (cx - slotWidthPx * 0.5f).coerceIn(0f, (totalW - slotWidthPx).coerceAtLeast(0f))
            val isSelected = idx == selectedIndex
            val shortLabel = if (idx == 0) {
                "Now"
            } else {
                TimeFormatHelper.formatDayLabel(day.localDateIso, todayDateIso, locale).take(3)
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (isSelected) contentColor.copy(alpha = 0.16f) else Color.Transparent,
                modifier = Modifier
                    .offset { IntOffset(leftPx.roundToInt(), 0) }
                    .width(40.dp)
                    .clickable { onSelectIndex(idx) },
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) contentColor else secondaryContentColor,
                        maxLines = 1,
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
    val density = LocalDensity.current
    val padHPx = with(density) { DAILY_CHART_PAD_DP.toPx() }
    val latestOnSelect by rememberUpdatedState(onSelectIndex)

    Canvas(
        modifier = modifier.pointerInput(count, padHPx) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startX = down.position.x
                val startY = down.position.y
                var lockedHorizontal = false

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    if (!change.pressed) {
                        latestOnSelect(dailyXToIndex(change.position.x, size.width.toFloat(), padHPx, count))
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
                        latestOnSelect(dailyXToIndex(change.position.x, size.width.toFloat(), padHPx, count))
                    }
                }
            }
        },
    ) {
        if (count == 0) return@Canvas
        val padTop = 24.dp.toPx()
        val padBottom = 24.dp.toPx()
        val chartW = (size.width - padHPx * 2f).coerceAtLeast(1f)
        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)

        for (step in 0..2) {
            val y = padTop + chartH * (step / 2f)
            drawLine(gridColor, Offset(padHPx, y), Offset(padHPx + chartW, y), 1.2f)
        }

        val allVals = daily.flatMap {
            listOf(it.temperatureMinC.min, it.temperatureMaxC.max)
        }
        val minVal = (allVals.minOrNull() ?: 0.0) - 1.5
        val maxVal = (allVals.maxOrNull() ?: 10.0) + 1.5
        val span = (maxVal - minVal).coerceAtLeast(2.0)

        fun xFor(index: Int): Float = if (count <= 1) {
            padHPx + chartW * 0.5f
        } else {
            padHPx + (index.toFloat() / (count - 1).toFloat()) * chartW
        }

        fun yFor(v: Double): Float {
            val norm = ((v - minVal) / span).coerceIn(0.0, 1.0)
            return padTop + chartH * (1f - norm.toFloat())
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
            start = Offset(selX, padTop),
            end = Offset(selX, padTop + chartH),
            strokeWidth = 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        // Plotted points & temperature labels for each day
        val labelIndices = if (count <= 7) (0 until count).toList() else computeAnchorIndices(count, desiredCount = 7)
        val normalHiStyle = TextStyle(color = highColor, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        val activeHiStyle = TextStyle(color = indicatorColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        val normalLoStyle = TextStyle(color = lowColor, fontSize = 10.sp, fontWeight = FontWeight.Medium)
        val activeLoStyle = TextStyle(color = indicatorColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)

        for (i in 0 until count) {
            val day = daily[i]
            val cx = xFor(i)
            val hiY = yFor(day.temperatureMaxC.weightedMean)
            val loY = yFor(day.temperatureMinC.weightedMean)
            val isSelected = i == selectedIndex

            if (isSelected) {
                drawCircle(highColor.copy(alpha = 0.30f), 12f, Offset(cx, hiY))
                drawCircle(indicatorColor, 5.5f, Offset(cx, hiY))
                drawCircle(lowColor.copy(alpha = 0.30f), 12f, Offset(cx, loY))
                drawCircle(indicatorColor, 5.5f, Offset(cx, loY))
            } else {
                drawCircle(highColor, 4.2f, Offset(cx, hiY))
                drawCircle(lowColor, 4.2f, Offset(cx, loY))
            }

            if (i in labelIndices) {
                val hiStr = UnitFormatter.formatTemperature(day.temperatureMaxC.weightedMean, units.temperature)
                val loStr = UnitFormatter.formatTemperature(day.temperatureMinC.weightedMean, units.temperature)

                val hiMeasured = textMeasurer.measure(hiStr, if (isSelected) activeHiStyle else normalHiStyle)
                val hiTextX = (cx - hiMeasured.size.width * 0.5f)
                    .coerceIn(2f, (size.width - hiMeasured.size.width - 2f).coerceAtLeast(2f))
                val hiTextY = (hiY - hiMeasured.size.height - 6.dp.toPx()).coerceAtLeast(1f)
                drawText(hiMeasured, topLeft = Offset(hiTextX, hiTextY))

                val loMeasured = textMeasurer.measure(loStr, if (isSelected) activeLoStyle else normalLoStyle)
                val loTextX = (cx - loMeasured.size.width * 0.5f)
                    .coerceIn(2f, (size.width - loMeasured.size.width - 2f).coerceAtLeast(2f))
                val loTextY = (loY + 6.dp.toPx())
                    .coerceAtMost((size.height - loMeasured.size.height - 1f).coerceAtLeast(0f))
                drawText(loMeasured, topLeft = Offset(loTextX, loTextY))
            }
        }
    }
}

@Composable
private fun DailyRangeBar(
    dayMin: Double,
    dayMax: Double,
    weekMin: Double,
    weekMax: Double,
    trackColor: Color,
) {
    Canvas(modifier = Modifier.fillMaxWidth().height(8.dp)) {
        val w = size.width
        val h = size.height
        val r = CornerRadius(h / 2f, h / 2f)
        drawRoundRect(color = trackColor, size = size, cornerRadius = r)

        val span = (weekMax - weekMin).coerceAtLeast(1.0)
        val startFrac = ((dayMin - weekMin) / span).coerceIn(0.0, 1.0).toFloat()
        val endFrac = ((dayMax - weekMin) / span).coerceIn(startFrac.toDouble(), 1.0).toFloat()
        val barLeft = startFrac * w
        val barWidth = ((endFrac - startFrac) * w).coerceAtLeast(h)
        val clampedLeft = barLeft.coerceAtMost((w - barWidth).coerceAtLeast(0f))

        drawRoundRect(
            brush = Brush.horizontalGradient(
                colors = listOf(Color(0xFF64B5F6), Color(0xFFFFB74D)),
                startX = clampedLeft,
                endX = clampedLeft + barWidth,
            ),
            topLeft = Offset(clampedLeft, 0f),
            size = Size(barWidth, h),
            cornerRadius = r,
        )
    }
}

private val DAILY_CHART_PAD_DP = 22.dp

private fun dailyXToIndex(x: Float, width: Float, padHPx: Float, count: Int): Int {
    val chartW = width - (padHPx * 2f)
    if (count <= 1 || chartW <= 0f) return 0
    return (((x - padHPx) / chartW).coerceIn(0f, 1f) * (count - 1)).roundToInt().coerceIn(0, count - 1)
}
