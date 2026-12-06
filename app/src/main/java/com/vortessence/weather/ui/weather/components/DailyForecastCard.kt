package com.vortessence.weather.ui.weather.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.UnitPreferences
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DailyMetricTab(val label: String) {
    TEMPERATURE("Temp"),
    PRECIPITATION("Precip"),
    WIND("Wind"),
    UV("UV"),
}

/**
 * Interactive swipeable multi-day forecast graph with selectable metric pills
 * (Temp, Precip, Wind, UV), ensemble provider variation bands, and all days +
 * weather condition icons aligned directly underneath the x-axis.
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

    val availableTabs = remember(daily) {
        buildList {
            add(DailyMetricTab.TEMPERATURE)
            add(DailyMetricTab.PRECIPITATION)
            if (daily.any { it.windSpeedMaxKmh != null }) add(DailyMetricTab.WIND)
            if (daily.any { it.uvIndexMax != null }) add(DailyMetricTab.UV)
        }
    }

    var selectedTab by remember { mutableStateOf(DailyMetricTab.TEMPERATURE) }
    val activeTab = if (selectedTab in availableTabs) selectedTab else DailyMetricTab.TEMPERATURE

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

    val highColor = Color(0xFFFFB74D)
    val lowColor = Color(0xFF64B5F6)
    val primaryColor = when (activeTab) {
        DailyMetricTab.TEMPERATURE -> highColor
        DailyMetricTab.PRECIPITATION -> Color(0xFF66B8FF)
        DailyMetricTab.WIND -> Color(0xFF7CE8C8)
        DailyMetricTab.UV -> Color(0xFFCE93D8)
    }
    val secondaryLineColor = contentColor.copy(alpha = 0.58f)

    val hasAnySpread = remember(daily, activeTab) {
        when (activeTab) {
            DailyMetricTab.TEMPERATURE -> daily.any { it.temperatureMaxC.hasSpread || it.temperatureMinC.hasSpread }
            else -> daily.any { dailyEnsembleForTab(it, activeTab)?.hasSpread == true }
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

            // Metric selector pills matching HourlyEnsembleGraphCard
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                availableTabs.forEach { tab ->
                    val selected = activeTab == tab
                    FilterChip(
                        selected = selected,
                        onClick = { selectedTab = tab },
                        label = { Text(tab.label) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = contentColor.copy(alpha = 0.08f),
                            labelColor = secondaryContentColor,
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        ),
                        border = null,
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Selected day scientific readout tailored to the active metric pill
            DailyScrubbedReadout(
                day = selectedDay,
                tab = activeTab,
                todayDateIso = todayDateIso,
                locale = locale,
                units = units,
                contentColor = contentColor,
                secondaryContentColor = secondaryContentColor,
            )

            Spacer(modifier = Modifier.height(8.dp))

            // Self-explanatory chart legend matching HourlyEnsembleGraphCard
            DailyGraphLegendRow(
                tab = activeTab,
                highColor = highColor,
                lowColor = lowColor,
                primaryColor = primaryColor,
                secondaryColor = secondaryLineColor,
                hasSpread = hasAnySpread,
                hasGusts = daily.any { it.windGustMaxKmh != null },
                secondaryContentColor = secondaryContentColor,
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Interactive swipeable daily graph for the selected metric
            DailyChartCanvas(
                daily = daily,
                tab = activeTab,
                units = units,
                selectedIndex = clampedIndex,
                highColor = highColor,
                lowColor = lowColor,
                primaryColor = primaryColor,
                secondaryColor = secondaryLineColor,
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

            // Provider spread for the selected day's active metric when multiple providers contribute
            val activeEnsemble = dailyEnsembleForTab(selectedDay, activeTab)
            if ((activeEnsemble != null) && (activeEnsemble.byProvider.size > 1)) {
                Spacer(modifier = Modifier.height(10.dp))
                ProviderSpreadStrip(
                    ensemble = activeEnsemble,
                    formatValue = { value -> formatDailyTabValue(value, activeTab, units, locale) },
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                )
            }
        }
    }
}

@Composable
private fun DailyScrubbedReadout(
    day: DailyPoint,
    tab: DailyMetricTab,
    todayDateIso: String,
    locale: Locale,
    units: UnitPreferences,
    contentColor: Color,
    secondaryContentColor: Color,
) {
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
                condition = day.condition,
                isDay = true,
                size = 30.dp,
            )
            Column {
                Text(
                    text = "${TimeFormatHelper.formatDayLabel(day.localDateIso, todayDateIso, locale)}, ${TimeFormatHelper.formatDayShortDate(day.localDateIso, locale)} • ${day.condition.label}",
                    style = MaterialTheme.typography.labelLarge,
                    color = secondaryContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val primaryText = when (tab) {
                    DailyMetricTab.TEMPERATURE -> {
                        val hi = UnitFormatter.formatTemperature(day.temperatureMaxC.weightedMean, units.temperature, includeUnit = true)
                        val lo = UnitFormatter.formatTemperature(day.temperatureMinC.weightedMean, units.temperature, includeUnit = true)
                        "H: $hi  •  L: $lo"
                    }
                    DailyMetricTab.PRECIPITATION -> {
                        val prob = day.precipitationProbabilityMaxPercent?.weightedMean?.roundToInt()?.let { "$it%" } ?: "--%"
                        val sum = day.precipitationSumMm?.let {
                            UnitFormatter.formatPrecipitation(it.weightedMean, units.precipitation, locale)
                        } ?: "0 ${units.precipitation.symbol}"
                        "$prob • $sum"
                    }
                    DailyMetricTab.WIND -> {
                        val spd = day.windSpeedMaxKmh?.let { UnitFormatter.formatWindSpeed(it.weightedMean, units.windSpeed, locale = locale) } ?: "--"
                        val dir = day.windDirectionDominantDeg?.let { " ${UnitFormatter.formatWindCardinal(it)}" }.orEmpty()
                        val gust = day.windGustMaxKmh?.let {
                            " • Gusts ${UnitFormatter.formatWindSpeed(it.weightedMean, units.windSpeed, locale = locale)}"
                        }.orEmpty()
                        "$spd$dir$gust"
                    }
                    DailyMetricTab.UV -> {
                        val uv = day.uvIndexMax?.weightedMean
                        if (uv != null) {
                            "UV ${String.format(locale, "%.1f", uv)} • ${uvSeverityLabel(uv)}"
                        } else {
                            "UV --"
                        }
                    }
                }
                Text(
                    text = primaryText,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        if (tab == DailyMetricTab.TEMPERATURE) {
            Column(horizontalAlignment = Alignment.End) {
                val prob = day.precipitationProbabilityMaxPercent?.weightedMean?.roundToInt()
                val sum = day.precipitationSumMm?.weightedMean
                if ((prob != null) || (sum != null)) {
                    Text(
                        text = listOfNotNull(
                            prob?.let { "$it%" },
                            sum?.let { UnitFormatter.formatPrecipitation(it, units.precipitation, locale) },
                        ).joinToString(" • "),
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFF7CC4FF),
                    )
                }
                day.windSpeedMaxKmh?.let { wind ->
                    Text(
                        text = "Wind ${UnitFormatter.formatWindSpeed(wind.weightedMean, units.windSpeed, locale = locale)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor,
                    )
                }
            }
        } else {
            val ensemble = dailyEnsembleForTab(day, tab)
            if ((ensemble != null) && ensemble.hasSpread) {
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "Range",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor,
                    )
                    Text(
                        text = "${formatDailyTabValue(ensemble.min, tab, units, locale)} – ${formatDailyTabValue(ensemble.max, tab, units, locale)}",
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor,
                    )
                }
            }
        }
    }
}

@Composable
private fun DailyGraphLegendRow(
    tab: DailyMetricTab,
    highColor: Color,
    lowColor: Color,
    primaryColor: Color,
    secondaryColor: Color,
    hasSpread: Boolean,
    hasGusts: Boolean,
    secondaryContentColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (tab) {
            DailyMetricTab.TEMPERATURE -> {
                LegendLineItem("High", highColor, dashed = false, labelColor = secondaryContentColor)
                LegendLineItem("Low", lowColor, dashed = false, labelColor = secondaryContentColor)
            }
            DailyMetricTab.PRECIPITATION -> {
                LegendLineItem("Max chance %", primaryColor, dashed = false, labelColor = secondaryContentColor)
                LegendBandItem("Total", primaryColor.copy(alpha = 0.50f), labelColor = secondaryContentColor)
            }
            DailyMetricTab.WIND -> {
                LegendLineItem("Max wind", primaryColor, dashed = false, labelColor = secondaryContentColor)
                if (hasGusts) {
                    LegendLineItem("Gusts", secondaryColor, dashed = true, labelColor = secondaryContentColor)
                }
            }
            DailyMetricTab.UV -> {
                LegendLineItem("Max UV", primaryColor, dashed = false, labelColor = secondaryContentColor)
            }
        }
        if (hasSpread) {
            LegendBandItem("Model range", primaryColor.copy(alpha = 0.28f), labelColor = secondaryContentColor)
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
    tab: DailyMetricTab,
    units: UnitPreferences,
    selectedIndex: Int,
    highColor: Color,
    lowColor: Color,
    primaryColor: Color,
    secondaryColor: Color,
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
        val hasBottomCurveLabels = (tab == DailyMetricTab.TEMPERATURE) || (tab == DailyMetricTab.WIND)
        val curveBottom = (if (hasBottomCurveLabels) axisBottomY - 19.dp.toPx() else axisBottomY - 2.dp.toPx())
            .coerceAtLeast(curveTop + 1f)
        val curveH = (curveBottom - curveTop).coerceAtLeast(1f)
        val axisH = (axisBottomY - axisTopY).coerceAtLeast(1f)

        // Subtle horizontal grid lines with bottom x-axis tightly aligned to the day labels below
        for (step in 0..2) {
            val y = axisTopY + axisH * (step / 2f)
            drawLine(gridColor, Offset(gridPadH, y), Offset(size.width - gridPadH, y), 1.2f)
        }

        // Column-centered X aligns every data point directly above its equal-width day column below
        fun xFor(index: Int): Float = ((index + 0.5f) / count.toFloat()) * size.width

        // Vertical scrub line for selected day
        val selX = xFor(selectedIndex)
        drawLine(
            color = indicatorColor.copy(alpha = 0.45f),
            start = Offset(selX, axisTopY),
            end = Offset(selX, axisBottomY),
            strokeWidth = 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )

        val labelFontSize = if (count >= 9) 8.5.sp else 9.5.sp
        val activeFontSize = if (count >= 9) 9.5.sp else 10.5.sp

        if (tab == DailyMetricTab.TEMPERATURE) {
            val allVals = daily.flatMap {
                listOf(it.temperatureMinC.min, it.temperatureMaxC.max)
            }
            val minVal = (allVals.minOrNull() ?: 0.0) - 1.0
            val maxVal = (allVals.maxOrNull() ?: 10.0) + 1.0
            val span = (maxVal - minVal).coerceAtLeast(2.0)

            fun yFor(v: Double): Float {
                val norm = ((v - minVal) / span).coerceIn(0.0, 1.0)
                return curveTop + curveH * (1f - norm.toFloat())
            }

            if (count >= 2) {
                if (daily.any { it.temperatureMaxC.hasSpread }) {
                    val band = Path().apply {
                        moveTo(xFor(0), yFor(daily[0].temperatureMaxC.max))
                        for (i in 1 until count) lineTo(xFor(i), yFor(daily[i].temperatureMaxC.max))
                        for (i in count - 1 downTo 0) lineTo(xFor(i), yFor(daily[i].temperatureMaxC.min))
                        close()
                    }
                    drawPath(band, highColor.copy(alpha = 0.22f))
                }
                if (daily.any { it.temperatureMinC.hasSpread }) {
                    val band = Path().apply {
                        moveTo(xFor(0), yFor(daily[0].temperatureMinC.max))
                        for (i in 1 until count) lineTo(xFor(i), yFor(daily[i].temperatureMinC.max))
                        for (i in count - 1 downTo 0) lineTo(xFor(i), yFor(daily[i].temperatureMinC.min))
                        close()
                    }
                    drawPath(band, lowColor.copy(alpha = 0.22f))
                }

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
            return@Canvas
        }

        // Single-metric daily modes: Precipitation (% + total bars), Wind (max + gusts), UV (max index)
        val ensembles: List<EnsembleValue?> = daily.map { dailyEnsembleForTab(it, tab) }
        val secondaryValues: List<Double?> = if (tab == DailyMetricTab.WIND) {
            daily.map { it.windGustMaxKmh?.weightedMean }
        } else {
            List(count) { null }
        }

        val allValues = buildList {
            for (ev in ensembles) {
                if (ev != null) {
                    add(ev.min)
                    add(ev.max)
                    add(ev.weightedMean)
                }
            }
            for (sv in secondaryValues) {
                if ((sv != null) && sv.isFinite()) add(sv)
            }
        }

        val (minYVal, maxYVal) = when (tab) {
            DailyMetricTab.PRECIPITATION -> 0.0 to 100.0
            DailyMetricTab.UV -> 0.0 to maxOf(11.0, (allValues.maxOrNull() ?: 6.0) * 1.15)
            DailyMetricTab.WIND -> {
                val hi = (allValues.maxOrNull() ?: 20.0).coerceAtLeast(10.0)
                0.0 to (hi * 1.15)
            }
            DailyMetricTab.TEMPERATURE -> 0.0 to 1.0
        }

        fun yFor(v: Double): Float {
            val norm = ((v - minYVal) / (maxYVal - minYVal).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
            return curveTop + curveH * (1f - norm.toFloat())
        }

        // Precipitation total bars (mm/in) rendered behind the probability curve
        if (tab == DailyMetricTab.PRECIPITATION) {
            val maxMm = daily.asSequence()
                .mapNotNull { it.precipitationSumMm?.weightedMean }
                .maxOrNull()?.coerceAtLeast(5.0) ?: 5.0
            val colW = size.width / count.coerceAtLeast(1).toFloat()
            val barWidth = (colW * 0.42f).coerceIn(6f, 24f)
            daily.forEachIndexed { idx, day ->
                val mm = day.precipitationSumMm?.weightedMean?.coerceAtLeast(0.0) ?: 0.0
                if (mm > 0.05) {
                    val barH = ((mm / maxMm).coerceIn(0.0, 1.0) * axisH * 0.78).toFloat().coerceAtLeast(5f)
                    val cx = xFor(idx)
                    drawRoundRect(
                        color = primaryColor.copy(alpha = if (idx == selectedIndex) 0.68f else 0.34f),
                        topLeft = Offset(cx - barWidth * 0.5f, axisBottomY - barH),
                        size = Size(barWidth, barH),
                        cornerRadius = CornerRadius(barWidth * 0.4f, barWidth * 0.4f),
                    )
                }
            }
        }

        // Provider uncertainty band
        val validIndices = ensembles.indices.filter { ensembles[it] != null }
        if ((validIndices.size >= 2) && validIndices.any { ensembles[it]!!.hasSpread }) {
            val band = Path().apply {
                val first = validIndices.first()
                moveTo(xFor(first), yFor(ensembles[first]!!.max))
                for (i in 1 until validIndices.size) {
                    val idx = validIndices[i]
                    lineTo(xFor(idx), yFor(ensembles[idx]!!.max))
                }
                for (i in validIndices.lastIndex downTo 0) {
                    val idx = validIndices[i]
                    lineTo(xFor(idx), yFor(ensembles[idx]!!.min))
                }
                close()
            }
            drawPath(band, primaryColor.copy(alpha = 0.22f))
        }

        // Dashed secondary curve (Wind gusts)
        val dashedIndices = secondaryValues.indices.filter { secondaryValues[it] != null }
        if (dashedIndices.size >= 2) {
            val secPath = Path().apply {
                val first = dashedIndices.first()
                moveTo(xFor(first), yFor(secondaryValues[first]!!))
                for (i in 1 until dashedIndices.size) {
                    val idx = dashedIndices[i]
                    lineTo(xFor(idx), yFor(secondaryValues[idx]!!))
                }
            }
            drawPath(
                path = secPath,
                color = secondaryColor,
                style = Stroke(
                    width = 3f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
                ),
            )
        }

        // Primary smooth curve
        if (validIndices.size >= 2) {
            val linePath = Path().apply {
                val first = validIndices.first()
                moveTo(xFor(first), yFor(ensembles[first]!!.weightedMean))
                for (i in 1 until validIndices.size) {
                    val prevIdx = validIndices[i - 1]
                    val currIdx = validIndices[i]
                    val x0 = xFor(prevIdx)
                    val y0 = yFor(ensembles[prevIdx]!!.weightedMean)
                    val x1 = xFor(currIdx)
                    val y1 = yFor(ensembles[currIdx]!!.weightedMean)
                    val cx = (x0 + x1) * 0.5f
                    cubicTo(cx, y0, cx, y1, x1, y1)
                }
            }
            drawPath(linePath, primaryColor, style = Stroke(4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }

        // Data points & compact value labels for every day
        val normalStyle = TextStyle(color = indicatorColor.copy(alpha = 0.88f), fontSize = labelFontSize, fontWeight = FontWeight.Medium)
        val activeStyle = TextStyle(color = indicatorColor, fontSize = activeFontSize, fontWeight = FontWeight.Bold)
        val secondaryStyle = TextStyle(color = secondaryColor.copy(alpha = 0.90f), fontSize = (labelFontSize.value - 0.5f).sp, fontWeight = FontWeight.Medium)

        for (i in 0 until count) {
            val ev = ensembles.getOrNull(i) ?: continue
            val cx = xFor(i)
            val cy = yFor(ev.weightedMean)
            val isSelected = i == selectedIndex
            val pointColor = if (tab == DailyMetricTab.UV) uvColor(ev.weightedMean) else primaryColor
            val secVal = secondaryValues.getOrNull(i)?.takeIf { it.isFinite() }
            val secY = secVal?.let { yFor(it) }

            if (isSelected) {
                drawCircle(pointColor.copy(alpha = 0.30f), 11.5f, Offset(cx, cy))
                drawCircle(indicatorColor, 5.2f, Offset(cx, cy))
                drawCircle(pointColor, 3.2f, Offset(cx, cy))
            } else {
                drawCircle(pointColor, 4.0f, Offset(cx, cy))
                drawCircle(indicatorColor.copy(alpha = 0.85f), 1.8f, Offset(cx, cy))
            }
            if (secY != null) {
                drawCircle(secondaryColor, 2.8f, Offset(cx, secY))
            }

            val valueStr = formatDailyCompactGraphValue(ev.weightedMean, tab, units)
            val measured = textMeasurer.measure(valueStr, if (isSelected) activeStyle else normalStyle)

            if ((secVal != null) && (secY != null)) {
                // Place gusts above (higher speed) and max wind below so labels stay crisp
                val gustStr = formatDailyCompactGraphValue(secVal, tab, units)
                val gustMeasured = textMeasurer.measure(gustStr, secondaryStyle)
                val gustAbove = secY <= cy
                val bottomLimit = (axisBottomY - 1.dp.toPx()).coerceAtLeast(curveTop)
                if (gustAbove) {
                    val gY = (secY - gustMeasured.size.height - 4.dp.toPx()).coerceAtLeast(0f)
                    val pY = (cy + 5.dp.toPx())
                        .coerceAtLeast(gY + gustMeasured.size.height + 1.dp.toPx())
                        .coerceAtMost((bottomLimit - measured.size.height).coerceAtLeast(0f))
                    val gX = (cx - gustMeasured.size.width * 0.5f)
                        .coerceIn(1f, (size.width - gustMeasured.size.width - 1f).coerceAtLeast(1f))
                    val pX = (cx - measured.size.width * 0.5f)
                        .coerceIn(1f, (size.width - measured.size.width - 1f).coerceAtLeast(1f))
                    drawText(gustMeasured, topLeft = Offset(gX, gY))
                    drawText(measured, topLeft = Offset(pX, pY))
                } else {
                    val pY = (cy - measured.size.height - 5.dp.toPx()).coerceAtLeast(0f)
                    val gY = (secY + 4.dp.toPx())
                        .coerceAtLeast(pY + measured.size.height + 1.dp.toPx())
                        .coerceAtMost((bottomLimit - gustMeasured.size.height).coerceAtLeast(0f))
                    val pX = (cx - measured.size.width * 0.5f)
                        .coerceIn(1f, (size.width - measured.size.width - 1f).coerceAtLeast(1f))
                    val gX = (cx - gustMeasured.size.width * 0.5f)
                        .coerceIn(1f, (size.width - gustMeasured.size.width - 1f).coerceAtLeast(1f))
                    drawText(measured, topLeft = Offset(pX, pY))
                    drawText(gustMeasured, topLeft = Offset(gX, gY))
                }
            } else {
                val textX = (cx - measured.size.width * 0.5f)
                    .coerceIn(1f, (size.width - measured.size.width - 1f).coerceAtLeast(1f))
                val textY = (cy - measured.size.height - 5.dp.toPx()).coerceAtLeast(0f)
                drawText(measured, topLeft = Offset(textX, textY))
            }
        }
    }
}

private fun dailyXToIndex(x: Float, width: Float, count: Int): Int {
    if (count <= 1 || width <= 0f) return 0
    return ((x / width).coerceIn(0f, 0.9999f) * count).toInt().coerceIn(0, count - 1)
}

private fun dailyEnsembleForTab(day: DailyPoint, tab: DailyMetricTab): EnsembleValue? = when (tab) {
    DailyMetricTab.TEMPERATURE -> day.temperatureMaxC
    DailyMetricTab.PRECIPITATION -> day.precipitationProbabilityMaxPercent
    DailyMetricTab.WIND -> day.windSpeedMaxKmh
    DailyMetricTab.UV -> day.uvIndexMax
}

private fun formatDailyTabValue(
    value: Double,
    tab: DailyMetricTab,
    units: UnitPreferences,
    locale: Locale,
): String = when (tab) {
    DailyMetricTab.TEMPERATURE -> UnitFormatter.formatTemperature(value, units.temperature, decimals = 1, locale = locale)
    DailyMetricTab.PRECIPITATION -> "${value.roundToInt()}%"
    DailyMetricTab.WIND -> UnitFormatter.formatWindSpeed(value, units.windSpeed, locale = locale)
    DailyMetricTab.UV -> String.format(locale, "%.1f", value)
}

private fun formatDailyCompactGraphValue(
    value: Double,
    tab: DailyMetricTab,
    units: UnitPreferences,
): String = when (tab) {
    DailyMetricTab.TEMPERATURE -> UnitFormatter.formatTemperature(value, units.temperature)
    DailyMetricTab.PRECIPITATION -> "${value.roundToInt()}%"
    DailyMetricTab.WIND -> "${UnitFormatter.convertWindSpeed(value, units.windSpeed).roundToInt()}"
    DailyMetricTab.UV -> "${value.roundToInt()}"
}

private fun uvSeverityLabel(uv: Double): String = when {
    uv < 3.0 -> "Low"
    uv < 6.0 -> "Moderate"
    uv < 8.0 -> "High"
    uv < 11.0 -> "Very High"
    else -> "Extreme"
}
