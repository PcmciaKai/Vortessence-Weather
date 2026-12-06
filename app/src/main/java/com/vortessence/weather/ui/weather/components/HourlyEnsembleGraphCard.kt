package com.vortessence.weather.ui.weather.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.HourlyPoint
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.core.model.WeatherProviderId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class HourlyMetricTab(val label: String) {
    TEMPERATURE("Temp"),
    PRECIPITATION("Precip"),
    WIND("Wind"),
    PRESSURE("Pressure"),
}

@Composable
fun HourlyEnsembleGraphCard(
    hourly: List<HourlyPoint>,
    nowEpochSec: Long,
    timezoneId: String,
    units: UnitPreferences,
    cardColor: Color,
    contentColor: Color,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
) {
    var selectedTab by remember { mutableStateOf(HourlyMetricTab.TEMPERATURE) }
    var horizonHours by remember { mutableIntStateOf(24) }

    val visiblePoints = remember(hourly, nowEpochSec, horizonHours) {
        val currentBucket = Math.floorDiv(nowEpochSec, 3600L) * 3600L
        val upcoming = hourly.filter { it.epochSec >= currentBucket }
        upcoming.ifEmpty { hourly }.take(horizonHours)
    }

    if (visiblePoints.isEmpty()) return

    var selectedIndex by remember(visiblePoints.size, selectedTab) { mutableIntStateOf(0) }
    val clampedIndex = selectedIndex.coerceIn(0, visiblePoints.lastIndex)
    val selectedPoint = visiblePoints[clampedIndex]

    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val use24Hour = remember(units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }
    val haptics = LocalHapticFeedback.current

    val anchorIndices = remember(visiblePoints.size) {
        computeAnchorIndices(visiblePoints.size, desiredCount = 6)
    }

    val selectIndex: (Int) -> Unit = { newIdx ->
        val safe = newIdx.coerceIn(0, visiblePoints.lastIndex)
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
                    text = "Hourly Forecast",
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (clampedIndex != 0) {
                        Surface(
                            onClick = { selectIndex(0) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = "Now",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                    listOf(24, 48).forEach { hours ->
                        val active = horizonHours == hours
                        Surface(
                            onClick = { horizonHours = hours },
                            shape = MaterialTheme.shapes.small,
                            color = if (active) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                contentColor.copy(alpha = 0.10f)
                            },
                        ) {
                            Text(
                                text = "${hours}h",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (active) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    secondaryContentColor
                                },
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Metric selector tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                HourlyMetricTab.entries.forEach { tab ->
                    val selected = selectedTab == tab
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

            // Live scrubbed scientific readout
            HourlyScrubbedReadout(
                point = selectedPoint,
                tab = selectedTab,
                isNow = clampedIndex == 0,
                timezoneId = timezoneId,
                use24Hour = use24Hour,
                locale = locale,
                units = units,
                contentColor = contentColor,
                secondaryContentColor = secondaryContentColor,
            )

            Spacer(modifier = Modifier.height(8.dp))

            val primaryLineColor = when (selectedTab) {
                HourlyMetricTab.TEMPERATURE -> Color(0xFFFFCA62)
                HourlyMetricTab.PRECIPITATION -> Color(0xFF66B8FF)
                HourlyMetricTab.WIND -> Color(0xFF7CE8C8)
                HourlyMetricTab.PRESSURE -> Color(0xFFD5A6FF)
            }
            val secondaryLineColor = contentColor.copy(alpha = 0.58f)
            val hasAnySpread = remember(visiblePoints, selectedTab) {
                visiblePoints.any { ensembleForTab(it, selectedTab)?.hasSpread == true }
            }

            // Self-explanatory chart legend (clarifies solid line, dashed line, and variation band)
            HourlyGraphLegendRow(
                tab = selectedTab,
                primaryColor = primaryLineColor,
                secondaryColor = secondaryLineColor,
                hasSpread = hasAnySpread,
                secondaryContentColor = secondaryContentColor,
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Interactive Canvas graph with plotted point values + wind direction arrows
            HourlyChartCanvas(
                points = visiblePoints,
                anchorIndices = anchorIndices,
                tab = selectedTab,
                units = units,
                selectedIndex = clampedIndex,
                primaryColor = primaryLineColor,
                secondaryColor = secondaryLineColor,
                gridColor = contentColor.copy(alpha = 0.14f),
                indicatorColor = contentColor,
                onSelectIndex = selectIndex,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp),
            )

            // Tightly-spaced clickable time axis labels with weather icons directly underneath
            HourlyAxisAndIconStrip(
                points = visiblePoints,
                anchorIndices = anchorIndices,
                selectedIndex = clampedIndex,
                timezoneId = timezoneId,
                use24Hour = use24Hour,
                locale = locale,
                contentColor = contentColor,
                secondaryContentColor = secondaryContentColor,
                onSelectIndex = selectIndex,
            )

            // Provider breakdown when multiple providers contribute to this metric
            val activeEnsemble = ensembleForTab(selectedPoint, selectedTab)
            if ((activeEnsemble != null) && (activeEnsemble.byProvider.size > 1)) {
                Spacer(modifier = Modifier.height(10.dp))
                ProviderSpreadStrip(
                    ensemble = activeEnsemble,
                    formatValue = { value -> formatTabValue(value, selectedTab, units) },
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                )
            }
        }
    }
}

@Composable
private fun HourlyGraphLegendRow(
    tab: HourlyMetricTab,
    primaryColor: Color,
    secondaryColor: Color,
    hasSpread: Boolean,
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
            HourlyMetricTab.TEMPERATURE -> {
                LegendLineItem("Temp", primaryColor, dashed = false, labelColor = secondaryContentColor)
                LegendLineItem("Feels like", secondaryColor, dashed = true, labelColor = secondaryContentColor)
            }
            HourlyMetricTab.PRECIPITATION -> {
                LegendLineItem("Chance %", primaryColor, dashed = false, labelColor = secondaryContentColor)
                LegendBandItem("Amount", primaryColor.copy(alpha = 0.50f), labelColor = secondaryContentColor)
            }
            HourlyMetricTab.WIND -> {
                LegendLineItem("Wind", primaryColor, dashed = false, labelColor = secondaryContentColor)
                LegendLineItem("Gusts", secondaryColor, dashed = true, labelColor = secondaryContentColor)
            }
            HourlyMetricTab.PRESSURE -> {
                LegendLineItem("Pressure", primaryColor, dashed = false, labelColor = secondaryContentColor)
            }
        }
        if (hasSpread) {
            LegendBandItem("Model range", primaryColor.copy(alpha = 0.28f), labelColor = secondaryContentColor)
        }
    }
}

@Composable
internal fun LegendLineItem(
    label: String,
    color: Color,
    dashed: Boolean,
    labelColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(modifier = Modifier.width(16.dp).height(6.dp)) {
            val y = size.height * 0.5f
            drawLine(
                color = color,
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 3f,
                cap = StrokeCap.Round,
                pathEffect = if (dashed) PathEffect.dashPathEffect(floatArrayOf(5f, 5f)) else null,
            )
        }
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = labelColor)
    }
}

@Composable
internal fun LegendBandItem(
    label: String,
    color: Color,
    labelColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(modifier = Modifier.size(width = 12.dp, height = 8.dp)) {
            drawRoundRect(color = color, cornerRadius = CornerRadius(3f, 3f))
        }
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = labelColor)
    }
}

@Composable
private fun HourlyAxisAndIconStrip(
    points: List<HourlyPoint>,
    anchorIndices: List<Int>,
    selectedIndex: Int,
    timezoneId: String,
    use24Hour: Boolean,
    locale: Locale,
    contentColor: Color,
    secondaryContentColor: Color,
    onSelectIndex: (Int) -> Unit,
) {
    val count = points.size
    val density = LocalDensity.current
    val slotWidth = 44.dp
    val slotWidthPx = with(density) { slotWidth.toPx() }
    val padPx = with(density) { HOURLY_CHART_PAD_DP.toPx() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
    ) {
        val totalW = with(density) { maxWidth.toPx() }
        val chartW = (totalW - (padPx * 2f)).coerceAtLeast(1f)
        anchorIndices.forEach { idx ->
            val pt = points[idx]
            val frac = if (count <= 1) 0.5f else idx.toFloat() / (count - 1).toFloat()
            val cx = padPx + (frac * chartW)
            val leftPx = (cx - slotWidthPx * 0.5f).coerceIn(0f, (totalW - slotWidthPx).coerceAtLeast(0f))
            val isSelected = idx == selectedIndex
            Surface(
                shape = MaterialTheme.shapes.small,
                color = if (isSelected) contentColor.copy(alpha = 0.14f) else Color.Transparent,
                modifier = Modifier
                    .offset { IntOffset(leftPx.roundToInt(), 0) }
                    .width(slotWidth)
                    .clickable { onSelectIndex(idx) },
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (idx == 0) "Now" else TimeFormatHelper.formatHourShort(pt.epochSec, timezoneId, use24Hour, locale),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isSelected) contentColor else secondaryContentColor,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1,
                        softWrap = false,
                    )
                    WeatherConditionGlyph(
                        condition = pt.condition,
                        isDay = pt.isDay,
                        size = 20.dp,
                    )
                }
            }
        }
    }
}

@Composable
private fun HourlyScrubbedReadout(
    point: HourlyPoint,
    tab: HourlyMetricTab,
    isNow: Boolean,
    timezoneId: String,
    use24Hour: Boolean,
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
                condition = point.condition,
                isDay = point.isDay,
                size = 30.dp,
            )
            Column {
                val timeLabel = if (isNow) {
                    "Now (${TimeFormatHelper.formatTime(point.epochSec, timezoneId, use24Hour, locale)})"
                } else {
                    TimeFormatHelper.formatTime(point.epochSec, timezoneId, use24Hour, locale)
                }
                Text(
                    text = "$timeLabel • ${point.condition.label}",
                    style = MaterialTheme.typography.labelLarge,
                    color = secondaryContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val primaryText = when (tab) {
                    HourlyMetricTab.TEMPERATURE -> {
                        val temp = UnitFormatter.formatTemperature(point.temperatureC.weightedMean, units.temperature, includeUnit = true, decimals = 1)
                        val feels = point.apparentTemperatureC?.let {
                            " • Feels ${UnitFormatter.formatTemperature(it.weightedMean, units.temperature)}"
                        }.orEmpty()
                        "$temp$feels"
                    }
                    HourlyMetricTab.PRECIPITATION -> {
                        val prob = point.precipitationProbabilityPercent?.weightedMean?.roundToInt()?.let { "$it%" } ?: "--%"
                        val amount = point.precipitationMm?.let {
                            UnitFormatter.formatPrecipitation(it.weightedMean, units.precipitation)
                        } ?: "0 ${units.precipitation.symbol}"
                        "$prob • $amount"
                    }
                    HourlyMetricTab.WIND -> {
                        val spd = point.windSpeedKmh?.let { UnitFormatter.formatWindSpeed(it.weightedMean, units.windSpeed) } ?: "--"
                        val dir = UnitFormatter.formatWindCardinal(point.windDirectionDeg)
                        val gust = point.windGustKmh?.let {
                            " • Gusts ${UnitFormatter.formatWindSpeed(it.weightedMean, units.windSpeed)}"
                        }.orEmpty()
                        "$spd $dir$gust"
                    }
                    HourlyMetricTab.PRESSURE -> {
                        point.surfacePressureHpa?.let {
                            UnitFormatter.formatPressure(it.weightedMean, units.pressure)
                        } ?: "--"
                    }
                }
                Text(
                    text = primaryText,
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        val ensemble = ensembleForTab(point, tab)
        if (ensemble != null && ensemble.hasSpread) {
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "Range",
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryContentColor,
                )
                Text(
                    text = "${formatTabValue(ensemble.min, tab, units)} – ${formatTabValue(ensemble.max, tab, units)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = contentColor,
                )
            }
        }
    }
}

@Composable
private fun HourlyChartCanvas(
    points: List<HourlyPoint>,
    anchorIndices: List<Int>,
    tab: HourlyMetricTab,
    units: UnitPreferences,
    selectedIndex: Int,
    primaryColor: Color,
    secondaryColor: Color,
    gridColor: Color,
    indicatorColor: Color,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = points.size
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val padHPx = with(density) { HOURLY_CHART_PAD_DP.toPx() }
    val latestOnSelect by rememberUpdatedState(onSelectIndex)

    Canvas(
        modifier = modifier.pointerInput(count, padHPx) {
            // Unified tap + horizontal scrub gesture: immediately selects on tap/press (including index 0)
            // and tracks horizontal dragging without fighting vertical LazyColumn scroll or HorizontalPager.
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val startX = down.position.x
                val startY = down.position.y
                var lockedHorizontal = false

                while (true) {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull() ?: break
                    if (!change.pressed) {
                        latestOnSelect(xToIndex(change.position.x, size.width.toFloat(), padHPx, count))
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
                        latestOnSelect(xToIndex(change.position.x, size.width.toFloat(), padHPx, count))
                    }
                }
            }
        },
    ) {
        if (count == 0) return@Canvas
        val hasSecondaryCurve = (tab == HourlyMetricTab.TEMPERATURE) || (tab == HourlyMetricTab.WIND)
        val axisTopY = 26.dp.toPx()
        val axisBottomY = size.height - 4.dp.toPx()
        val curveTop = axisTopY
        val curveBottom = (if (hasSecondaryCurve) axisBottomY - 16.dp.toPx() else axisBottomY)
            .coerceAtLeast(curveTop + 1f)
        val chartW = (size.width - padHPx * 2f).coerceAtLeast(1f)
        val axisH = (axisBottomY - axisTopY).coerceAtLeast(1f)
        val curveH = (curveBottom - curveTop).coerceAtLeast(1f)

        // Subtle horizontal reference grid lines — bottom x-axis stays tightly 4dp above the time labels
        for (step in 0..3) {
            val y = axisTopY + axisH * (step / 3f)
            drawLine(
                color = gridColor,
                start = Offset(padHPx, y),
                end = Offset(padHPx + chartW, y),
                strokeWidth = 1.2f,
            )
        }

        fun xFor(index: Int): Float = if (count <= 1) {
            padHPx + chartW * 0.5f
        } else {
            padHPx + (index.toFloat() / (count - 1).toFloat()) * chartW
        }

        val ensembles: List<EnsembleValue?> = points.map { ensembleForTab(it, tab) }
        val secondaryValues: List<Double?> = when (tab) {
            HourlyMetricTab.TEMPERATURE -> points.map { it.apparentTemperatureC?.weightedMean }
            HourlyMetricTab.WIND -> points.map { it.windGustKmh?.weightedMean }
            else -> List(count) { null }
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
                if (sv != null && sv.isFinite()) add(sv)
            }
        }

        val (minYVal, maxYVal) = when (tab) {
            HourlyMetricTab.PRECIPITATION -> 0.0 to 100.0
            else -> {
                val lo = allValues.minOrNull() ?: 0.0
                val hi = allValues.maxOrNull() ?: 1.0
                val span = (hi - lo).coerceAtLeast(2.0)
                val pad = span * 0.16
                (lo - pad) to (hi + pad)
            }
        }

        fun yFor(value: Double): Float {
            val norm = ((value - minYVal) / (maxYVal - minYVal).coerceAtLeast(1e-6)).coerceIn(0.0, 1.0)
            return curveTop + curveH * (1f - norm.toFloat())
        }

        // Precipitation bars (mm) rendered behind probability curve
        if (tab == HourlyMetricTab.PRECIPITATION) {
            val maxMm = points.asSequence()
                .mapNotNull { it.precipitationMm?.weightedMean }
                .maxOrNull()?.coerceAtLeast(2.0) ?: 2.0
            val barWidth = (chartW / count.coerceAtLeast(1) * 0.55f).coerceIn(4f, 22f)
            points.forEachIndexed { idx, pt ->
                val mm = pt.precipitationMm?.weightedMean?.coerceAtLeast(0.0) ?: 0.0
                if (mm > 0.01) {
                    val barH = ((mm / maxMm).coerceIn(0.0, 1.0) * axisH * 0.85).toFloat().coerceAtLeast(4f)
                    val cx = xFor(idx)
                    drawRoundRect(
                        color = primaryColor.copy(alpha = if (idx == selectedIndex) 0.72f else 0.36f),
                        topLeft = Offset(cx - barWidth / 2f, axisBottomY - barH),
                        size = Size(barWidth, barH),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                    )
                }
            }
        }

        // Min–max multi-provider variation envelope band
        val validIndices = ensembles.indices.filter { ensembles[it] != null }
        if (validIndices.size >= 2 && validIndices.any { ensembles[it]!!.hasSpread }) {
            val bandPath = Path().apply {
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
            drawPath(path = bandPath, color = primaryColor.copy(alpha = 0.22f))
        }

        // Dashed secondary line (Feels-like temperature or Wind gusts)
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

        // Primary weighted-mean smooth curve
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
            drawPath(
                path = linePath,
                color = primaryColor,
                style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        // Anchor data point dots + compact value labels for both primary & secondary (feels-like / gusts) curves
        val labelStyle = TextStyle(
            color = indicatorColor.copy(alpha = 0.90f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
        val selectedLabelStyle = TextStyle(
            color = indicatorColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
        val secondaryLabelStyle = TextStyle(
            color = secondaryColor.copy(alpha = 0.92f),
            fontSize = 9.sp,
            fontWeight = FontWeight.Medium,
        )
        val selectedSecondaryLabelStyle = TextStyle(
            color = indicatorColor.copy(alpha = 0.85f),
            fontSize = 9.5.sp,
            fontWeight = FontWeight.SemiBold,
        )

        anchorIndices.forEach { idx ->
            val ev = ensembles.getOrNull(idx) ?: return@forEach
            val cx = xFor(idx)
            val cy = yFor(ev.weightedMean)
            val isSelected = idx == selectedIndex
            val secVal = secondaryValues.getOrNull(idx)?.takeIf { it.isFinite() }
            val secY = secVal?.let { yFor(it) }

            if (!isSelected) {
                drawCircle(color = primaryColor, radius = 4.2f, center = Offset(cx, cy))
                drawCircle(color = indicatorColor.copy(alpha = 0.85f), radius = 2.0f, center = Offset(cx, cy))
            }
            if (secY != null) {
                drawCircle(color = secondaryColor, radius = 3.0f, center = Offset(cx, secY))
            }

            val valueLabel = formatCompactGraphValue(ev.weightedMean, tab, units)
            val measured = textMeasurer.measure(
                text = valueLabel,
                style = if (isSelected) selectedLabelStyle else labelStyle,
            )
            val secMeasured = secVal?.let {
                textMeasurer.measure(
                    text = formatCompactGraphValue(it, tab, units),
                    style = if (isSelected) selectedSecondaryLabelStyle else secondaryLabelStyle,
                )
            }

            // Smart vertical placement so primary & secondary (feels-like / gusts) labels never collide:
            // whoever is higher on screen sits above its point, whoever is lower sits below its point.
            val secondaryAbovePrimary = (secY != null) && (secY < cy)
            val bottomLimit = (axisBottomY - 1.dp.toPx()).coerceAtLeast(curveTop)
            val primYPos: Float
            val secYPos: Float?

            if ((secY != null) && (secMeasured != null)) {
                if (secondaryAbovePrimary) {
                    val sY = (secY - secMeasured.size.height - 6.dp.toPx()).coerceAtLeast(1f)
                    val desiredPrimY = (cy + 6.dp.toPx()).coerceAtLeast(sY + secMeasured.size.height + 2.dp.toPx())
                    primYPos = desiredPrimY.coerceAtMost((bottomLimit - measured.size.height).coerceAtLeast(1f))
                    secYPos = sY
                } else {
                    val pY = (cy - measured.size.height - 7.dp.toPx()).coerceAtLeast(1f)
                    val desiredSecY = (secY + 5.dp.toPx()).coerceAtLeast(pY + measured.size.height + 2.dp.toPx())
                    primYPos = pY
                    secYPos = desiredSecY.coerceAtMost((bottomLimit - secMeasured.size.height).coerceAtLeast(1f))
                }
            } else {
                primYPos = (cy - measured.size.height - 8.dp.toPx()).coerceAtLeast(2f)
                secYPos = null
            }

            // On Wind tab, draw a crisp wind direction arrowhead next to the speed label!
            if (tab == HourlyMetricTab.WIND) {
                val deg = points[idx].windDirectionDeg
                val arrowSpace = if (deg != null) 14.dp.toPx() else 0f
                val totalLabelW = measured.size.width + arrowSpace
                val textX = (cx - totalLabelW * 0.5f).coerceIn(2f, (size.width - totalLabelW - 2f).coerceAtLeast(2f))
                drawText(measured, topLeft = Offset(textX, primYPos))
                if (deg != null) {
                    drawWindDirectionArrow(
                        center = Offset(textX + measured.size.width + 8.dp.toPx(), primYPos + measured.size.height * 0.5f),
                        directionFromDeg = deg,
                        radius = 5.5.dp.toPx(),
                        color = if (isSelected) indicatorColor else primaryColor,
                    )
                }
            } else {
                val textX = (cx - measured.size.width * 0.5f)
                    .coerceIn(2f, (size.width - measured.size.width - 2f).coerceAtLeast(2f))
                drawText(measured, topLeft = Offset(textX, primYPos))
            }

            if ((secMeasured != null) && (secYPos != null)) {
                val secTextX = (cx - secMeasured.size.width * 0.5f)
                    .coerceIn(2f, (size.width - secMeasured.size.width - 2f).coerceAtLeast(2f))
                drawText(secMeasured, topLeft = Offset(secTextX, secYPos))
            }
        }

        // Vertical scrub cursor + glowing selection dot
        val selX = xFor(selectedIndex)
        drawLine(
            color = indicatorColor.copy(alpha = 0.5f),
            start = Offset(selX, axisTopY),
            end = Offset(selX, axisBottomY),
            strokeWidth = 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )
        ensembles.getOrNull(selectedIndex)?.let { ev ->
            val selY = yFor(ev.weightedMean)
            drawCircle(color = primaryColor.copy(alpha = 0.30f), radius = 14f, center = Offset(selX, selY))
            drawCircle(color = indicatorColor, radius = 6.5f, center = Offset(selX, selY))
            drawCircle(color = primaryColor, radius = 4f, center = Offset(selX, selY))
        }
    }
}

/**
 * Draws a crisp directional arrow showing where the wind is blowing TO
 * (meteorological convention: [directionFromDeg] is where wind comes FROM, so arrow points +180°).
 */
internal fun DrawScope.drawWindDirectionArrow(
    center: Offset,
    directionFromDeg: Double,
    radius: Float,
    color: Color,
) {
    val flowRad = ((directionFromDeg + 180.0) - 90.0) * PI / 180.0
    val cosA = cos(flowRad).toFloat()
    val sinA = sin(flowRad).toFloat()
    val tip = Offset(center.x + cosA * radius, center.y + sinA * radius)
    val tail = Offset(center.x - cosA * radius * 0.85f, center.y - sinA * radius * 0.85f)

    drawLine(
        color = color,
        start = tail,
        end = tip,
        strokeWidth = (radius * 0.30f).coerceAtLeast(2f),
        cap = StrokeCap.Round,
    )

    val headLen = radius * 0.72f
    val leftAngle = flowRad + (145.0 * PI / 180.0)
    val rightAngle = flowRad - (145.0 * PI / 180.0)
    val headPath = Path().apply {
        moveTo(tip.x, tip.y)
        lineTo(tip.x + cos(leftAngle).toFloat() * headLen, tip.y + sin(leftAngle).toFloat() * headLen)
        lineTo(tip.x + cos(rightAngle).toFloat() * headLen, tip.y + sin(rightAngle).toFloat() * headLen)
        close()
    }
    drawPath(path = headPath, color = color)
}

@Composable
internal fun ProviderSpreadStrip(
    ensemble: EnsembleValue,
    formatValue: (Double) -> String,
    contentColor: Color,
    secondaryContentColor: Color,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Sources:",
            style = MaterialTheme.typography.labelSmall,
            color = secondaryContentColor,
        )
        ensemble.byProvider.entries.forEach { (provider: WeatherProviderId, value: Double) ->
            Surface(
                shape = MaterialTheme.shapes.extraSmall,
                color = contentColor.copy(alpha = 0.10f),
            ) {
                Text(
                    text = "${provider.shortName} ${formatValue(value)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = contentColor,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
        }
    }
}

private val HOURLY_CHART_PAD_DP = 22.dp

internal fun computeAnchorIndices(count: Int, desiredCount: Int): List<Int> {
    if (count <= 0) return emptyList()
    if (count <= desiredCount) return (0 until count).toList()
    return List(desiredCount) { step ->
        (step * ((count - 1).toFloat() / (desiredCount - 1).toFloat())).roundToInt()
    }.distinct()
}

private fun xToIndex(
    x: Float,
    width: Float,
    padHPx: Float,
    count: Int,
): Int {
    val chartW = width - (padHPx * 2f)
    if (count <= 1 || chartW <= 0f) return 0
    val frac = ((x - padHPx) / chartW).coerceIn(0f, 1f)
    return (frac * (count - 1)).roundToInt().coerceIn(0, count - 1)
}

private fun ensembleForTab(point: HourlyPoint, tab: HourlyMetricTab): EnsembleValue? = when (tab) {
    HourlyMetricTab.TEMPERATURE -> point.temperatureC
    HourlyMetricTab.PRECIPITATION -> point.precipitationProbabilityPercent
    HourlyMetricTab.WIND -> point.windSpeedKmh
    HourlyMetricTab.PRESSURE -> point.surfacePressureHpa
}

private fun formatTabValue(value: Double, tab: HourlyMetricTab, units: UnitPreferences): String = when (tab) {
    HourlyMetricTab.TEMPERATURE -> UnitFormatter.formatTemperature(value, units.temperature, decimals = 1)
    HourlyMetricTab.PRECIPITATION -> "${value.roundToInt()}%"
    HourlyMetricTab.WIND -> UnitFormatter.formatWindSpeed(value, units.windSpeed)
    HourlyMetricTab.PRESSURE -> UnitFormatter.formatPressure(value, units.pressure)
}

private fun formatCompactGraphValue(value: Double, tab: HourlyMetricTab, units: UnitPreferences): String = when (tab) {
    HourlyMetricTab.TEMPERATURE -> UnitFormatter.formatTemperature(value, units.temperature)
    HourlyMetricTab.PRECIPITATION -> "${value.roundToInt()}%"
    HourlyMetricTab.WIND -> "${UnitFormatter.convertWindSpeed(value, units.windSpeed).roundToInt()}"
    HourlyMetricTab.PRESSURE -> "${UnitFormatter.convertPressure(value, units.pressure).roundToInt()}"
}
