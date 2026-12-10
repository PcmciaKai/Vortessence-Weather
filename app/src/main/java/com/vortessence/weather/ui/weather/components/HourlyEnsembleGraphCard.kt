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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vortessence.weather.core.model.CurrentWeather
import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.ErrorBandMode
import com.vortessence.weather.core.model.HourlyPoint
import com.vortessence.weather.core.model.PrecipitationUnit
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.data.ensemble.WeightedEnsembleCombiner
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val LegendDashEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 5f))
private val SecondaryDashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
private val CursorDashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
private val PrimaryCurveStroke = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val SecondaryCurveStroke = Stroke(
    width = 3f,
    cap = StrokeCap.Round,
    join = StrokeJoin.Round,
    pathEffect = SecondaryDashEffect,
)

enum class HourlyMetricTab(val label: String) {
    TEMPERATURE("Temp"),
    PRECIPITATION("Precip"),
    WIND("Wind"),
    UV("UV"),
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
    current: CurrentWeather? = null,
    errorBandMode: ErrorBandMode = ErrorBandMode.MIN_MAX,
    use24HourOverride: Boolean? = null,
    localeOverride: Locale? = null,
) {
    var selectedTab by rememberSaveable { mutableStateOf(HourlyMetricTab.TEMPERATURE) }
    var horizonHours by rememberSaveable { mutableIntStateOf(24) }

    val selection = remember(hourly, current, nowEpochSec, horizonHours) {
        selectVisibleHourlySelection(
            hourly = hourly,
            current = current,
            nowEpochSec = nowEpochSec,
            horizonHours = horizonHours,
        )
    }

    if (selection.alignedPoints.isEmpty()) return

    val availableTabs = remember(selection.alignedPoints) {
        buildList {
            add(HourlyMetricTab.TEMPERATURE)
            add(HourlyMetricTab.PRECIPITATION)
            add(HourlyMetricTab.WIND)
            if (selection.alignedPoints.any { it.uvIndex?.weightedMean?.isFinite() == true }) add(HourlyMetricTab.UV)
            add(HourlyMetricTab.PRESSURE)
        }
    }
    val activeTab = if (selectedTab in availableTabs) selectedTab else HourlyMetricTab.TEMPERATURE
    val visiblePoints = if (activeTab == HourlyMetricTab.PRECIPITATION) {
        selection.rawPoints
    } else {
        selection.alignedPoints
    }

    var selectedIndex by rememberSaveable(nowEpochSec, visiblePoints.size, activeTab) { mutableIntStateOf(0) }
    val clampedIndex = selectedIndex.coerceIn(0, visiblePoints.lastIndex)
    val selectedPoint = visiblePoints[clampedIndex]

    val locale = localeOverride ?: LocalLocale.current.platformLocale
    val use24Hour = use24HourOverride ?: run {
        val context = LocalContext.current
        remember(context, units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }
    }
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
                        val resetLabel = if (selection.firstIsNow) {
                            "Now"
                        } else {
                            TimeFormatHelper.formatHourShort(visiblePoints[0].epochSec, timezoneId, use24Hour, locale)
                        }
                        Surface(
                            onClick = { selectIndex(0) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = resetLabel,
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

            val precipMaxMm = remember(visiblePoints, activeTab, errorBandMode) {
                if (activeTab == HourlyMetricTab.PRECIPITATION) {
                    computePrecipMaxMm(
                        ensembles = visiblePoints.asSequence().map { it.precipitationMm },
                        errorBandMode = errorBandMode,
                        minFloorMm = HOURLY_PRECIP_MIN_MAX_MM,
                    )
                } else {
                    HOURLY_PRECIP_MIN_MAX_MM
                }
            }
            val reserveAmountSpreadLine = remember(visiblePoints, activeTab, errorBandMode, units.precipitation, locale) {
                activeTab == HourlyMetricTab.PRECIPITATION && visiblePoints.any { pt ->
                    formatEnsembleSpreadRange(pt.precipitationProbabilityPercent, errorBandMode) { value ->
                        formatTabValue(value, HourlyMetricTab.PRECIPITATION, units, locale)
                    } != null &&
                        formatPrecipSpreadRange(
                            ensemble = pt.precipitationMm,
                            errorBandMode = errorBandMode,
                            minUpperMm = HOURLY_WHISKER_MIN_MM,
                            unit = units.precipitation,
                            locale = locale,
                        ) != null
                }
            }

            // Live scrubbed scientific readout
            HourlyScrubbedReadout(
                point = selectedPoint,
                tab = activeTab,
                isNow = (clampedIndex == 0) && selection.firstIsNow,
                timezoneId = timezoneId,
                use24Hour = use24Hour,
                locale = locale,
                units = units,
                errorBandMode = errorBandMode,
                reserveAmountSpreadLine = reserveAmountSpreadLine,
                contentColor = contentColor,
                secondaryContentColor = secondaryContentColor,
            )

            Spacer(modifier = Modifier.height(8.dp))

            val primaryLineColor = when (activeTab) {
                HourlyMetricTab.TEMPERATURE -> Color(0xFFFFCA62)
                HourlyMetricTab.PRECIPITATION -> Color(0xFF66B8FF)
                HourlyMetricTab.WIND -> Color(0xFF7CE8C8)
                HourlyMetricTab.UV -> Color(0xFFCE93D8)
                HourlyMetricTab.PRESSURE -> Color(0xFF9FA8DA)
            }
            val secondaryLineColor = contentColor.copy(alpha = 0.58f)
            val hasAnySpread = remember(visiblePoints, activeTab) {
                visiblePoints.any { ensembleForTab(it, activeTab)?.hasSpread == true }
            }
            val hasPrecipAmountSpread = remember(visiblePoints, activeTab, errorBandMode, precipMaxMm) {
                activeTab == HourlyMetricTab.PRECIPITATION && visiblePoints.any { pt ->
                    hasVisiblePrecipWhisker(
                        ev = pt.precipitationMm,
                        errorBandMode = errorBandMode,
                        minUpperMm = HOURLY_WHISKER_MIN_MM,
                        maxMm = precipMaxMm,
                    )
                }
            }

            // Self-explanatory chart legend (clarifies solid line, dashed line, and variation band)
            HourlyGraphLegendRow(
                tab = activeTab,
                primaryColor = primaryLineColor,
                secondaryColor = secondaryLineColor,
                hasSpread = hasAnySpread,
                hasPrecipAmountSpread = hasPrecipAmountSpread,
                errorBandMode = errorBandMode,
                secondaryContentColor = secondaryContentColor,
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Interactive Canvas graph with plotted point values + wind direction arrows
            HourlyChartCanvas(
                points = visiblePoints,
                anchorIndices = anchorIndices,
                tab = activeTab,
                units = units,
                errorBandMode = errorBandMode,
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
                firstIsNow = selection.firstIsNow,
                timezoneId = timezoneId,
                use24Hour = use24Hour,
                locale = locale,
                contentColor = contentColor,
                secondaryContentColor = secondaryContentColor,
                onSelectIndex = selectIndex,
            )

            // Provider breakdown when multiple providers contribute to this metric
            val activeEnsemble = ensembleForTab(selectedPoint, activeTab)
            if ((activeEnsemble != null) && (activeEnsemble.byProvider.size > 1)) {
                Spacer(modifier = Modifier.height(10.dp))
                ProviderSpreadStrip(
                    ensemble = activeEnsemble,
                    formatValue = { value -> formatTabValue(value, activeTab, units, locale) },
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
    hasPrecipAmountSpread: Boolean,
    errorBandMode: ErrorBandMode,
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
            HourlyMetricTab.UV -> {
                LegendLineItem("UV index", primaryColor, dashed = false, labelColor = secondaryContentColor)
            }
            HourlyMetricTab.PRESSURE -> {
                LegendLineItem("Pressure", primaryColor, dashed = false, labelColor = secondaryContentColor)
            }
        }
        if (hasSpread) {
            val bandLabel = when (errorBandMode) {
                ErrorBandMode.MIN_MAX -> "Model range"
                ErrorBandMode.STANDARD_DEVIATION -> "±1σ band"
            }
            LegendBandItem(bandLabel, primaryColor.copy(alpha = 0.28f), labelColor = secondaryContentColor)
        }
        if (hasPrecipAmountSpread) {
            val whiskerLabel = when (errorBandMode) {
                ErrorBandMode.MIN_MAX -> "Amount range"
                ErrorBandMode.STANDARD_DEVIATION -> "Amount ±1σ"
            }
            LegendWhiskerItem(whiskerLabel, primaryColor.copy(alpha = 0.78f), labelColor = secondaryContentColor)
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
                pathEffect = if (dashed) LegendDashEffect else null,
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
internal fun LegendWhiskerItem(
    label: String,
    color: Color,
    labelColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(modifier = Modifier.size(width = 8.dp, height = 10.dp)) {
            val cx = size.width * 0.5f
            val padY = 1.5f
            val stroke = 2.2f
            drawLine(color, Offset(cx, padY), Offset(cx, size.height - padY), stroke, StrokeCap.Round)
            drawLine(color, Offset(1f, padY), Offset(size.width - 1f, padY), stroke, StrokeCap.Round)
            drawLine(color, Offset(1f, size.height - padY), Offset(size.width - 1f, size.height - padY), stroke, StrokeCap.Round)
        }
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = labelColor)
    }
}

@Composable
private fun HourlyAxisAndIconStrip(
    points: List<HourlyPoint>,
    anchorIndices: List<Int>,
    selectedIndex: Int,
    firstIsNow: Boolean,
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
    val padPx = with(density) { HOURLY_CHART_PAD_DP.toPx() }

    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp),
        content = {
            anchorIndices.forEach { idx ->
                val pt = points[idx]
                val isSelected = idx == selectedIndex
                Surface(
                    shape = MaterialTheme.shapes.small,
                    color = if (isSelected) contentColor.copy(alpha = 0.14f) else Color.Transparent,
                    modifier = Modifier
                        .width(slotWidth)
                        .clickable { onSelectIndex(idx) },
                ) {
                    Column(
                        modifier = Modifier.padding(vertical = 2.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = if ((idx == 0) && firstIsNow) "Now" else TimeFormatHelper.formatHourShort(pt.epochSec, timezoneId, use24Hour, locale),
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
        },
    ) { measurables, constraints ->
        val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
        val placeables = measurables.map { it.measure(childConstraints) }
        val width = if (constraints.hasBoundedWidth) {
            constraints.maxWidth
        } else {
            placeables.sumOf { it.width }.coerceAtLeast(constraints.minWidth)
        }
        val totalW = width.toFloat()
        val chartW = (totalW - (padPx * 2f)).coerceAtLeast(1f)
        val height = if (constraints.hasBoundedHeight) {
            constraints.maxHeight
        } else {
            placeables.maxOfOrNull { it.height } ?: 0
        }
        layout(width, height) {
            for (i in placeables.indices) {
                val idx = anchorIndices[i]
                val frac = if (count <= 1) 0.5f else idx.toFloat() / (count - 1).toFloat()
                val cx = padPx + (frac * chartW)
                val pw = placeables[i].width.toFloat()
                val leftPx = (cx - pw * 0.5f).coerceIn(0f, (totalW - pw).coerceAtLeast(0f))
                // Keep chronological left-to-right placement aligned with HourlyChartCanvas under RTL locales.
                placeables[i].place(leftPx.roundToInt(), 0)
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
    errorBandMode: ErrorBandMode,
    reserveAmountSpreadLine: Boolean,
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
                        val temp = UnitFormatter.formatTemperature(
                            point.temperatureC.weightedMean,
                            units.temperature,
                            includeUnit = true,
                            decimals = 1,
                            locale = locale,
                        )
                        val feels = point.apparentTemperatureC?.let {
                            " • Feels ${UnitFormatter.formatTemperature(it.weightedMean, units.temperature, locale = locale)}"
                        }.orEmpty()
                        "$temp$feels"
                    }
                    HourlyMetricTab.PRECIPITATION -> {
                        val prob = point.precipitationProbabilityPercent?.weightedMean?.roundToInt()?.let { "$it%" } ?: "--%"
                        val amount = point.precipitationMm?.let {
                            UnitFormatter.formatPrecipitation(it.weightedMean, units.precipitation, locale)
                        } ?: "0 ${units.precipitation.symbol}"
                        "$prob • $amount"
                    }
                    HourlyMetricTab.WIND -> {
                        val spd = point.windSpeedKmh?.let { UnitFormatter.formatWindSpeed(it.weightedMean, units.windSpeed, locale = locale) } ?: "--"
                        val dir = UnitFormatter.formatWindCardinal(point.windDirectionDeg)
                        val gust = point.windGustKmh?.let {
                            " • Gusts ${UnitFormatter.formatWindSpeed(it.weightedMean, units.windSpeed, locale = locale)}"
                        }.orEmpty()
                        "$spd $dir$gust"
                    }
                    HourlyMetricTab.UV -> {
                        val uv = point.uvIndex?.weightedMean?.takeIf { it.isFinite() }
                        if (uv != null) {
                            "UV ${formatUvValue(uv, locale)} • ${uvSeverityLabel(uv)}"
                        } else {
                            "UV --"
                        }
                    }
                    HourlyMetricTab.PRESSURE -> {
                        point.surfacePressureHpa?.let {
                            UnitFormatter.formatPressure(it.weightedMean, units.pressure, locale)
                        } ?: "--"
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

        val ensemble = ensembleForTab(point, tab)
        val precipAmountEnsemble = if (tab == HourlyMetricTab.PRECIPITATION) point.precipitationMm else null
        val primaryRangeText = formatEnsembleSpreadRange(ensemble, errorBandMode) { value ->
            formatTabValue(value, tab, units, locale)
        }
        val showPrimarySpread = primaryRangeText != null
        val amountRangeText = if (tab == HourlyMetricTab.PRECIPITATION) {
            formatPrecipSpreadRange(
                ensemble = precipAmountEnsemble,
                errorBandMode = errorBandMode,
                minUpperMm = HOURLY_WHISKER_MIN_MM,
                unit = units.precipitation,
                locale = locale,
            )
        } else {
            null
        }
        val hasAnySpreadLine = showPrimarySpread || amountRangeText != null
        if (hasAnySpreadLine || reserveAmountSpreadLine) {
            val spreadTitle = when (errorBandMode) {
                ErrorBandMode.MIN_MAX -> "Range"
                ErrorBandMode.STANDARD_DEVIATION -> "±1σ"
            }
            Column(horizontalAlignment = Alignment.End) {
                if (hasAnySpreadLine) {
                    Text(
                        text = spreadTitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor,
                    )
                } else {
                    Text(
                        text = "",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                if (primaryRangeText != null) {
                    Text(
                        text = primaryRangeText,
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor,
                    )
                } else if (reserveAmountSpreadLine && amountRangeText == null) {
                    Text(
                        text = "",
                        style = MaterialTheme.typography.labelMedium,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
                if (amountRangeText != null) {
                    Text(
                        text = amountRangeText,
                        style = if (showPrimarySpread) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                        color = if (showPrimarySpread) secondaryContentColor else contentColor,
                    )
                }
                if (reserveAmountSpreadLine && !(showPrimarySpread && amountRangeText != null)) {
                    Text(
                        text = "",
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
        }
    }
}

private class CachedHourlyAnchor(
    val idx: Int,
    val cx: Float,
    val cy: Float,
    val pointColor: Color,
    val secY: Float?,
    val normalLabel: TextLayoutResult,
    val selectedLabel: TextLayoutResult,
    val normalTextPos: Offset,
    val selectedTextPos: Offset,
    val secNormalLabel: TextLayoutResult?,
    val secSelectedLabel: TextLayoutResult?,
    val secNormalTextPos: Offset?,
    val secSelectedTextPos: Offset?,
    val windDeg: Double?,
    val windArrowNormalCenter: Offset?,
    val windArrowSelectedCenter: Offset?,
    val windArrowRadius: Float,
)

@Composable
private fun HourlyChartCanvas(
    points: List<HourlyPoint>,
    anchorIndices: List<Int>,
    tab: HourlyMetricTab,
    units: UnitPreferences,
    errorBandMode: ErrorBandMode,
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
    // Read selectedIndex ONLY in onDrawBehind so scrubbing never rebuilds chart paths or re-measures text
    val latestSelectedIndex = rememberUpdatedState(selectedIndex)

    val seriesData = remember(points, tab, errorBandMode) {
        val ensembles = points.map { ensembleForTab(it, tab) }
        val secondaryValues = when (tab) {
            HourlyMetricTab.TEMPERATURE -> points.map { it.apparentTemperatureC?.weightedMean }
            HourlyMetricTab.WIND -> points.map { it.windGustKmh?.weightedMean }
            else -> List(count) { null }
        }
        var lo = Double.POSITIVE_INFINITY
        var hi = Double.NEGATIVE_INFINITY
        for (i in ensembles.indices) {
            val ev = ensembles[i]
            if (ev != null) {
                val bandLo = ev.bandLower(errorBandMode)
                val bandHi = ev.bandUpper(errorBandMode)
                if (bandLo.isFinite() && bandLo < lo) lo = bandLo
                if (bandHi.isFinite() && bandHi > hi) hi = bandHi
                if (ev.weightedMean.isFinite()) {
                    if (ev.weightedMean < lo) lo = ev.weightedMean
                    if (ev.weightedMean > hi) hi = ev.weightedMean
                }
            }
            val sv = secondaryValues[i]
            if ((sv != null) && sv.isFinite()) {
                if (sv < lo) lo = sv
                if (sv > hi) hi = sv
            }
        }
        val bounds = when (tab) {
            HourlyMetricTab.PRECIPITATION -> 0.0 to 100.0
            HourlyMetricTab.UV -> 0.0 to maxOf(11.0, (if (hi.isFinite()) hi else 6.0) * 1.15)
            else -> {
                val safeLo = if (lo.isFinite()) lo else 0.0
                val safeHi = if (hi.isFinite()) hi else 1.0
                val span = (safeHi - safeLo).coerceAtLeast(2.0)
                val pad = span * 0.16
                (safeLo - pad) to (safeHi + pad)
            }
        }
        val maxMm = if (tab == HourlyMetricTab.PRECIPITATION) {
            computePrecipMaxMm(
                ensembles = points.asSequence().map { it.precipitationMm },
                errorBandMode = errorBandMode,
                minFloorMm = HOURLY_PRECIP_MIN_MAX_MM,
            )
        } else {
            HOURLY_PRECIP_MIN_MAX_MM
        }
        Triple(ensembles, secondaryValues, Triple(bounds.first, bounds.second, maxMm))
    }

    Spacer(
        modifier = modifier
            .pointerHoverIcon(PointerIcon.Crosshair)
            .pointerInput(count, padHPx) {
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
                            if ((event.type == PointerEventType.Release) && !change.isConsumed) {
                                latestOnSelect(xToIndex(change.position.x, size.width.toFloat(), padHPx, count))
                            }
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
            }
            .drawWithCache {
                if (count == 0 || size.width <= 0f || size.height <= 0f) {
                    return@drawWithCache onDrawBehind {}
                }
                val ensembles = seriesData.first
                val secondaryValues = seriesData.second
                val minYVal = seriesData.third.first
                val maxYVal = seriesData.third.second
                val maxMm = seriesData.third.third

                val hasSecondaryCurve = (tab == HourlyMetricTab.TEMPERATURE) || (tab == HourlyMetricTab.WIND)
                val axisTopY = 26.dp.toPx()
                val axisBottomY = size.height - 5.dp.toPx()
                val curveTop = axisTopY
                val curveBottom = (if (hasSecondaryCurve) axisBottomY - 16.dp.toPx() else axisBottomY - 2.dp.toPx())
                    .coerceAtLeast(curveTop + 1f)
                val chartW = (size.width - padHPx * 2f).coerceAtLeast(1f)
                val axisH = (axisBottomY - axisTopY).coerceAtLeast(1f)
                val curveH = (curveBottom - curveTop).coerceAtLeast(1f)
                val ySpan = (maxYVal - minYVal).coerceAtLeast(1e-6)

                val xCoords = FloatArray(count) { idx ->
                    if (count <= 1) padHPx + chartW * 0.5f
                    else padHPx + (idx.toFloat() / (count - 1).toFloat()) * chartW
                }
                fun yFor(value: Double): Float {
                    val norm = ((value - minYVal) / ySpan).coerceIn(0.0, 1.0)
                    return curveTop + curveH * (1f - norm.toFloat())
                }

                val primaryYs = FloatArray(count) { idx ->
                    ensembles[idx]?.weightedMean?.takeIf { it.isFinite() }?.let { yFor(it) } ?: Float.NaN
                }
                val pointColors = if (tab == HourlyMetricTab.UV) {
                    Array(count) { idx -> uvColor(ensembles[idx]?.weightedMean) }
                } else {
                    null
                }

                // Multi-provider variation / error band smoothed per contiguous run of valid points
                val validIndices = ensembles.indices.filter { ensembles[it]?.weightedMean?.isFinite() == true }
                val bandIndices = validIndices.filter { idx ->
                    val ev = ensembles[idx]!!
                    ev.bandLower(errorBandMode).isFinite() && ev.bandUpper(errorBandMode).isFinite()
                }
                val bandPath = buildSegmentedSmoothBandPath(
                    indices = bandIndices,
                    hasSpreadAt = { idx -> ensembles[idx]!!.hasSpread },
                    xAt = { idx -> xCoords[idx] },
                    upperYAt = { idx -> yFor(ensembles[idx]!!.bandUpper(errorBandMode)) },
                    lowerYAt = { idx -> yFor(ensembles[idx]!!.bandLower(errorBandMode)) },
                )

                // Dashed secondary line (Feels-like temperature or Wind gusts)
                val dashedIndices = secondaryValues.indices.filter { secondaryValues[it]?.isFinite() == true }
                val secPath = buildSegmentedSmoothLinePath(
                    indices = dashedIndices,
                    xAt = { idx -> xCoords[idx] },
                    yAt = { idx -> yFor(secondaryValues[idx]!!) },
                )

                // Primary weighted-median smooth curve
                val linePath = buildSegmentedSmoothLinePath(
                    indices = validIndices,
                    xAt = { idx -> xCoords[idx] },
                    yAt = { idx -> primaryYs[idx] },
                )

                // Pre-measure anchor labels once for both normal and selected states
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
                val bottomLimit = (axisBottomY - 1.dp.toPx()).coerceAtLeast(curveTop)
                val dp1 = 1f
                val dp2 = 2.dp.toPx()
                val dp5 = 5.dp.toPx()
                val dp6 = 6.dp.toPx()
                val dp7 = 7.dp.toPx()
                val dp8 = 8.dp.toPx()
                val dp14 = 14.dp.toPx()
                val arrowRadius = 5.5.dp.toPx()

                fun computePositions(
                    cx: Float,
                    cy: Float,
                    secY: Float?,
                    measured: TextLayoutResult,
                    secMeasured: TextLayoutResult?,
                    windDeg: Double?,
                ): Triple<Offset, Offset?, Offset?> {
                    val secondaryAbovePrimary = (secY != null) && (secY < cy)
                    val primYPos: Float
                    val secYPos: Float?
                    if ((secY != null) && (secMeasured != null)) {
                        if (secondaryAbovePrimary) {
                            val sY = (secY - secMeasured.size.height - dp6).coerceAtLeast(dp1)
                            val desiredPrimY = (cy + dp6).coerceAtLeast(sY + secMeasured.size.height + dp2)
                            primYPos = desiredPrimY.coerceAtMost((bottomLimit - measured.size.height).coerceAtLeast(dp1))
                            secYPos = sY
                        } else {
                            val pY = (cy - measured.size.height - dp7).coerceAtLeast(dp1)
                            val desiredSecY = (secY + dp5).coerceAtLeast(pY + measured.size.height + dp2)
                            primYPos = pY
                            secYPos = desiredSecY.coerceAtMost((bottomLimit - secMeasured.size.height).coerceAtLeast(dp1))
                        }
                    } else {
                        primYPos = (cy - measured.size.height - dp8).coerceAtLeast(2f)
                        secYPos = null
                    }

                    val arrowCenter: Offset?
                    val textX: Float
                    if (tab == HourlyMetricTab.WIND) {
                        val arrowSpace = if (windDeg != null) dp14 else 0f
                        val totalLabelW = measured.size.width + arrowSpace
                        textX = (cx - totalLabelW * 0.5f).coerceIn(2f, (size.width - totalLabelW - 2f).coerceAtLeast(2f))
                        arrowCenter = if (windDeg != null) {
                            Offset(textX + measured.size.width + dp8, primYPos + measured.size.height * 0.5f)
                        } else {
                            null
                        }
                    } else {
                        textX = (cx - measured.size.width * 0.5f)
                            .coerceIn(2f, (size.width - measured.size.width - 2f).coerceAtLeast(2f))
                        arrowCenter = null
                    }
                    val secOffset = if ((secMeasured != null) && (secYPos != null)) {
                        val secTextX = (cx - secMeasured.size.width * 0.5f)
                            .coerceIn(2f, (size.width - secMeasured.size.width - 2f).coerceAtLeast(2f))
                        Offset(secTextX, secYPos)
                    } else {
                        null
                    }
                    return Triple(Offset(textX, primYPos), secOffset, arrowCenter)
                }

                val cachedAnchors = anchorIndices.mapNotNull { idx ->
                    val ev = ensembles.getOrNull(idx)?.takeIf { it.weightedMean.isFinite() } ?: return@mapNotNull null
                    val cx = xCoords[idx]
                    val cy = primaryYs[idx]
                    val pointColor = pointColors?.get(idx) ?: primaryColor
                    val secVal = secondaryValues.getOrNull(idx)?.takeIf { it.isFinite() }
                    val secY = secVal?.let { yFor(it) }
                    val valueLabel = formatCompactGraphValue(ev.weightedMean, tab, units)
                    val normalMeasured = textMeasurer.measure(text = valueLabel, style = labelStyle)
                    val selectedMeasured = textMeasurer.measure(text = valueLabel, style = selectedLabelStyle)
                    val secNormalMeasured = secVal?.let {
                        textMeasurer.measure(text = formatCompactGraphValue(it, tab, units), style = secondaryLabelStyle)
                    }
                    val secSelectedMeasured = secVal?.let {
                        textMeasurer.measure(text = formatCompactGraphValue(it, tab, units), style = selectedSecondaryLabelStyle)
                    }
                    val deg = if (tab == HourlyMetricTab.WIND) points[idx].windDirectionDeg else null
                    val (normPos, secNormPos, arrowNormCenter) = computePositions(
                        cx, cy, secY, normalMeasured, secNormalMeasured, deg,
                    )
                    val (selPos, secSelPos, arrowSelCenter) = computePositions(
                        cx, cy, secY, selectedMeasured, secSelectedMeasured, deg,
                    )
                    CachedHourlyAnchor(
                        idx = idx,
                        cx = cx,
                        cy = cy,
                        pointColor = pointColor,
                        secY = secY,
                        normalLabel = normalMeasured,
                        selectedLabel = selectedMeasured,
                        normalTextPos = normPos,
                        selectedTextPos = selPos,
                        secNormalLabel = secNormalMeasured,
                        secSelectedLabel = secSelectedMeasured,
                        secNormalTextPos = secNormPos,
                        secSelectedTextPos = secSelPos,
                        windDeg = deg,
                        windArrowNormalCenter = arrowNormCenter,
                        windArrowSelectedCenter = arrowSelCenter,
                        windArrowRadius = arrowRadius,
                    )
                }

                val barWidth = computeHourlyPrecipBarWidth(
                    chartWidthPx = chartW,
                    count = count,
                    padHPx = padHPx,
                )
                val gridLeft = (padHPx - barWidth * 0.5f).coerceAtLeast(0f)
                val gridRight = (padHPx + chartW + barWidth * 0.5f).coerceIn(gridLeft, size.width)
                val barCorner = CornerRadius(barWidth / 2f, barWidth / 2f)
                val precipBars = if (tab == HourlyMetricTab.PRECIPITATION && barWidth > 0f) {
                    buildCachedPrecipBars(
                        count = count,
                        maxMm = maxMm,
                        maxBarPx = axisH * 0.85f,
                        minBarPx = 4f,
                        barMinMm = 0.01,
                        whiskerMinUpperMm = HOURLY_WHISKER_MIN_MM,
                        errorBandMode = errorBandMode,
                        ensembleAt = { idx -> points[idx].precipitationMm },
                    )
                } else {
                    null
                }
                val bandColor = primaryColor.copy(alpha = 0.22f)
                val dotHighlightColor = indicatorColor.copy(alpha = 0.85f)
                val cursorLineColor = indicatorColor.copy(alpha = 0.5f)
                val cursorGlowColor = primaryColor.copy(alpha = 0.30f)
                val selGlowRadius = 5.dp.toPx()
                val selRingRadius = 2.5.dp.toPx()
                val selInnerRadius = 1.5.dp.toPx()
                val precipBarSelectedColor = primaryColor.copy(alpha = 0.72f)
                val precipBarNormalColor = primaryColor.copy(alpha = 0.36f)
                val precipWhiskerNormalColor = primaryColor.copy(alpha = 0.78f)
                val precipWhiskerSelectedColor = indicatorColor.copy(alpha = 0.92f)

                onDrawBehind {
                    val activeSelIdx = latestSelectedIndex.value.coerceIn(0, count - 1)

                    // Subtle horizontal reference grid lines sized to enclose edge precip bars symmetrically
                    for (step in 0..3) {
                        val y = axisTopY + axisH * (step / 3f)
                        drawLine(
                            color = gridColor,
                            start = Offset(gridLeft, y),
                            end = Offset(gridRight, y),
                            strokeWidth = 1.2f,
                        )
                    }

                    // Precipitation bars (mm) + error whiskers rendered behind probability curve, clipped to plot area
                    if (precipBars != null) {
                        clipRect(left = gridLeft, top = axisTopY, right = gridRight, bottom = axisBottomY) {
                            drawPrecipBarsAndWhiskers(
                                bars = precipBars,
                                xCoords = xCoords,
                                axisBottomY = axisBottomY,
                                barWidth = barWidth,
                                barCorner = barCorner,
                                activeIndex = activeSelIdx,
                                barNormalColor = precipBarNormalColor,
                                barSelectedColor = precipBarSelectedColor,
                                whiskerNormalColor = precipWhiskerNormalColor,
                                whiskerSelectedColor = precipWhiskerSelectedColor,
                            )
                        }
                    }

                    if (bandPath != null) {
                        drawPath(path = bandPath, color = bandColor)
                    }
                    if (secPath != null) {
                        drawPath(path = secPath, color = secondaryColor, style = SecondaryCurveStroke)
                    }
                    if (linePath != null) {
                        drawPath(path = linePath, color = primaryColor, style = PrimaryCurveStroke)
                    }

                    // Cached anchor dots, labels, and wind arrows
                    for (i in cachedAnchors.indices) {
                        val a = cachedAnchors[i]
                        val isSelected = a.idx == activeSelIdx
                        if (!isSelected) {
                            drawCircle(color = a.pointColor, radius = 4.2f, center = Offset(a.cx, a.cy))
                            drawCircle(color = dotHighlightColor, radius = 2.0f, center = Offset(a.cx, a.cy))
                        }
                        if (a.secY != null) {
                            drawCircle(color = secondaryColor, radius = 3.0f, center = Offset(a.cx, a.secY))
                        }

                        if (isSelected) {
                            drawText(a.selectedLabel, topLeft = a.selectedTextPos)
                            val deg = a.windDeg
                            val arrowCenter = a.windArrowSelectedCenter
                            if ((deg != null) && (arrowCenter != null)) {
                                drawWindDirectionArrow(arrowCenter, deg, a.windArrowRadius, indicatorColor)
                            }
                            if ((a.secSelectedLabel != null) && (a.secSelectedTextPos != null)) {
                                drawText(a.secSelectedLabel, topLeft = a.secSelectedTextPos)
                            }
                        } else {
                            drawText(a.normalLabel, topLeft = a.normalTextPos)
                            val deg = a.windDeg
                            val arrowCenter = a.windArrowNormalCenter
                            if ((deg != null) && (arrowCenter != null)) {
                                drawWindDirectionArrow(arrowCenter, deg, a.windArrowRadius, primaryColor)
                            }
                            if ((a.secNormalLabel != null) && (a.secNormalTextPos != null)) {
                                drawText(a.secNormalLabel, topLeft = a.secNormalTextPos)
                            }
                        }
                    }

                    // Vertical scrub cursor + glowing selection dot
                    val selX = xCoords[activeSelIdx]
                    drawLine(
                        color = cursorLineColor,
                        start = Offset(selX, axisTopY),
                        end = Offset(selX, axisBottomY),
                        strokeWidth = 2f,
                        pathEffect = CursorDashEffect,
                    )
                    val selY = primaryYs[activeSelIdx]
                    if (!selY.isNaN()) {
                        val selCenter = Offset(selX, selY)
                        val selColor = pointColors?.get(activeSelIdx) ?: primaryColor
                        val selGlow = if (pointColors != null) selColor.copy(alpha = 0.30f) else cursorGlowColor
                        drawCircle(color = selGlow, radius = selGlowRadius, center = selCenter)
                        drawCircle(color = indicatorColor, radius = selRingRadius, center = selCenter)
                        drawCircle(color = selColor, radius = selInnerRadius, center = selCenter)
                    }
                }
            },
    )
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

/**
 * Builds a closed variation/error band [Path] whose upper and lower envelopes use the same
 * midpoint horizontal-tangent cubic Bézier segments as the primary line curves. Because the
 * smoothstep interpolation is monotonic in `[0, 1]`, the band never overshoots its sample
 * bounds and always encloses the corresponding smoothed central line.
 */
internal inline fun buildSmoothBandPath(
    count: Int,
    xAt: (Int) -> Float,
    upperYAt: (Int) -> Float,
    lowerYAt: (Int) -> Float,
): Path = Path().apply {
    if (count < 2) return@apply
    var prevX = xAt(0)
    var prevUpperY = upperYAt(0)
    moveTo(prevX, prevUpperY)
    for (i in 1 until count) {
        val x = xAt(i)
        val y = upperYAt(i)
        val cx = (prevX + x) * 0.5f
        cubicTo(cx, prevUpperY, cx, y, x, y)
        prevX = x
        prevUpperY = y
    }
    var prevLowerY = lowerYAt(count - 1)
    lineTo(prevX, prevLowerY)
    for (i in count - 2 downTo 0) {
        val x = xAt(i)
        val y = lowerYAt(i)
        val cx = (prevX + x) * 0.5f
        cubicTo(cx, prevLowerY, cx, y, x, y)
        prevX = x
        prevLowerY = y
    }
    close()
}

internal inline fun buildSegmentedSmoothLinePath(
    indices: List<Int>,
    xAt: (Int) -> Float,
    yAt: (Int) -> Float,
): Path? {
    if (indices.size < 2) return null
    var path: Path? = null
    var runStart = 0
    while (runStart < indices.size) {
        var runEnd = runStart
        while (runEnd + 1 < indices.size && indices[runEnd + 1] == indices[runEnd] + 1) {
            runEnd++
        }
        if (runEnd > runStart) {
            val target = path ?: Path().also { path = it }
            val firstIdx = indices[runStart]
            var prevX = xAt(firstIdx)
            var prevY = yAt(firstIdx)
            target.moveTo(prevX, prevY)
            for (i in runStart + 1..runEnd) {
                val idx = indices[i]
                val x = xAt(idx)
                val y = yAt(idx)
                val cx = (prevX + x) * 0.5f
                target.cubicTo(cx, prevY, cx, y, x, y)
                prevX = x
                prevY = y
            }
        }
        runStart = runEnd + 1
    }
    return path
}

internal inline fun buildSegmentedSmoothBandPath(
    indices: List<Int>,
    hasSpreadAt: (Int) -> Boolean,
    xAt: (Int) -> Float,
    upperYAt: (Int) -> Float,
    lowerYAt: (Int) -> Float,
): Path? {
    if (indices.size < 2) return null
    var path: Path? = null
    var runStart = 0
    while (runStart < indices.size) {
        var runEnd = runStart
        var runHasSpread = hasSpreadAt(indices[runStart])
        while (runEnd + 1 < indices.size && indices[runEnd + 1] == indices[runEnd] + 1) {
            runEnd++
            if (hasSpreadAt(indices[runEnd])) runHasSpread = true
        }
        if (runEnd > runStart && runHasSpread) {
            val target = path ?: Path().also { path = it }
            var prevX = xAt(indices[runStart])
            var prevUpperY = upperYAt(indices[runStart])
            target.moveTo(prevX, prevUpperY)
            for (i in runStart + 1..runEnd) {
                val idx = indices[i]
                val x = xAt(idx)
                val y = upperYAt(idx)
                val cx = (prevX + x) * 0.5f
                target.cubicTo(cx, prevUpperY, cx, y, x, y)
                prevX = x
                prevUpperY = y
            }
            var prevLowerY = lowerYAt(indices[runEnd])
            target.lineTo(prevX, prevLowerY)
            for (i in runEnd - 1 downTo runStart) {
                val idx = indices[i]
                val x = xAt(idx)
                val y = lowerYAt(idx)
                val cx = (prevX + x) * 0.5f
                target.cubicTo(cx, prevLowerY, cx, y, x, y)
                prevX = x
                prevLowerY = y
            }
            target.close()
        }
        runStart = runEnd + 1
    }
    return path
}

internal inline fun formatEnsembleSpreadRange(
    ensemble: EnsembleValue?,
    errorBandMode: ErrorBandMode,
    formatValue: (Double) -> String,
): String? {
    if (ensemble == null || !ensemble.hasSpread) return null
    val low = ensemble.bandLower(errorBandMode)
    val high = ensemble.bandUpper(errorBandMode)
    if (!low.isFinite() || !high.isFinite()) return null
    val lowStr = formatValue(low)
    val highStr = formatValue(high)
    return if (lowStr != highStr) "$lowStr – $highStr" else null
}

internal fun computeHourlyPrecipBarWidth(
    chartWidthPx: Float,
    count: Int,
    padHPx: Float,
): Float {
    if (count <= 0 || chartWidthPx <= 0f || padHPx <= 0f) return 0f
    val step = if (count >= 2) chartWidthPx / (count - 1).toFloat() else chartWidthPx
    val maxBarW = minOf(22f, padHPx * 2f, step * 0.72f)
    if (maxBarW <= 0f) return 0f
    return (chartWidthPx / count.toFloat() * 0.55f).coerceIn(minOf(4f, maxBarW), maxBarW)
}

internal fun computeDailyPrecipBarWidth(
    totalWidthPx: Float,
    count: Int,
    gridPadHPx: Float,
): Float {
    if (count <= 0 || totalWidthPx <= 0f) return 0f
    val colW = totalWidthPx / count.toFloat()
    val edgeFit = (colW - 2f * gridPadHPx).coerceAtLeast(0f)
    val maxBarW = if (count == 1) minOf(24f, edgeFit) else minOf(24f, colW * 0.72f, edgeFit)
    if (maxBarW <= 0f) return 0f
    return (colW * 0.42f).coerceIn(minOf(6f, maxBarW), maxBarW)
}

internal class CachedPrecipBars(
    val medianHeights: FloatArray,
    val whiskerLowHeights: FloatArray,
    val whiskerHighHeights: FloatArray,
) {
    fun hasWhisker(index: Int): Boolean = whiskerHighHeights[index] >= 0f
}

private const val PRECIP_WHISKER_MIN_SPAN_MM = 1e-4
private const val PRECIP_WHISKER_MIN_FRACTION = 0.012
private const val HOURLY_PRECIP_MIN_MAX_MM = 2.0

internal fun computePrecipMaxMm(
    ensembles: Sequence<EnsembleValue?>,
    errorBandMode: ErrorBandMode,
    minFloorMm: Double,
): Double {
    var peak = if (minFloorMm.isFinite() && minFloorMm > 0.0) minFloorMm else 1.0
    for (ev in ensembles) {
        if (ev == null) continue
        val median = ev.weightedMean
        if (median.isFinite() && median > peak) peak = median
        val upper = ev.bandUpper(errorBandMode)
        if (upper.isFinite() && upper > peak) peak = upper
    }
    return peak
}

internal fun hasVisiblePrecipWhisker(
    ev: EnsembleValue?,
    errorBandMode: ErrorBandMode,
    minUpperMm: Double,
    maxMm: Double,
): Boolean {
    if (ev == null || !ev.hasSpread) return false
    val lowerRaw = ev.bandLower(errorBandMode)
    val upperRaw = ev.bandUpper(errorBandMode)
    if (!lowerRaw.isFinite() || !upperRaw.isFinite()) return false
    val lowerMm = lowerRaw.coerceAtLeast(0.0)
    val upperMm = upperRaw.coerceAtLeast(0.0)
    val span = upperMm - lowerMm
    if (upperMm <= minUpperMm || span <= PRECIP_WHISKER_MIN_SPAN_MM) return false
    val safeMaxMm = if (maxMm.isFinite()) maxMm.coerceAtLeast(1e-6) else return false
    return (span / safeMaxMm) >= PRECIP_WHISKER_MIN_FRACTION
}

internal fun formatPrecipSpreadRange(
    ensemble: EnsembleValue?,
    errorBandMode: ErrorBandMode,
    minUpperMm: Double,
    unit: PrecipitationUnit,
    locale: Locale,
): String? {
    if (ensemble == null || !ensemble.hasSpread) return null
    val lowerRaw = ensemble.bandLower(errorBandMode)
    val upperRaw = ensemble.bandUpper(errorBandMode)
    if (!lowerRaw.isFinite() || !upperRaw.isFinite()) return null
    val lowerMm = lowerRaw.coerceAtLeast(0.0)
    val upperMm = upperRaw.coerceAtLeast(0.0)
    if (upperMm <= minUpperMm || upperMm - lowerMm <= PRECIP_WHISKER_MIN_SPAN_MM) return null
    val lowStr = UnitFormatter.formatPrecipitation(lowerMm, unit, locale)
    val highStr = UnitFormatter.formatPrecipitation(upperMm, unit, locale)
    if (lowStr == highStr) return null
    return "$lowStr – $highStr"
}

internal inline fun buildCachedPrecipBars(
    count: Int,
    maxMm: Double,
    maxBarPx: Float,
    minBarPx: Float,
    barMinMm: Double,
    whiskerMinUpperMm: Double,
    errorBandMode: ErrorBandMode,
    ensembleAt: (Int) -> EnsembleValue?,
): CachedPrecipBars {
    val medianHeights = FloatArray(count)
    val whiskerLowHeights = FloatArray(count) { -1f }
    val whiskerHighHeights = FloatArray(count) { -1f }
    val safeMaxMm = if (maxMm.isFinite()) maxMm.coerceAtLeast(1e-6) else 1.0
    val safeMaxBarPx = if (maxBarPx.isFinite()) maxBarPx.coerceAtLeast(0f) else 0f
    val effectiveMinBarPx = if (minBarPx.isFinite()) minBarPx.coerceIn(0f, safeMaxBarPx) else 0f
    for (idx in 0 until count) {
        val ev = ensembleAt(idx) ?: continue
        val medianMm = if (ev.weightedMean.isFinite()) ev.weightedMean.coerceAtLeast(0.0) else 0.0
        val barH = if (medianMm > barMinMm && safeMaxBarPx > 0f) {
            ((medianMm / safeMaxMm).coerceIn(0.0, 1.0) * safeMaxBarPx).toFloat().coerceAtLeast(effectiveMinBarPx)
        } else {
            0f
        }
        medianHeights[idx] = barH

        if (safeMaxBarPx > 0f && hasVisiblePrecipWhisker(ev, errorBandMode, whiskerMinUpperMm, safeMaxMm)) {
            val upperMm = ev.bandUpper(errorBandMode).coerceAtLeast(0.0)
            val lowerMm = ev.bandLower(errorBandMode).coerceAtLeast(0.0)
            val clampedHigh = ((upperMm / safeMaxMm).coerceIn(0.0, 1.0) * safeMaxBarPx).toFloat().coerceIn(0f, safeMaxBarPx)
            val rawLowerH = ((lowerMm / safeMaxMm).coerceIn(0.0, 1.0) * safeMaxBarPx).toFloat()
            val clampedLow = if (barH > 0f) rawLowerH.coerceIn(0f, clampedHigh) else 0f
            if (clampedHigh > clampedLow) {
                whiskerLowHeights[idx] = clampedLow
                whiskerHighHeights[idx] = clampedHigh
            }
        }
    }
    return CachedPrecipBars(medianHeights, whiskerLowHeights, whiskerHighHeights)
}

internal fun DrawScope.drawPrecipBarsAndWhiskers(
    bars: CachedPrecipBars,
    xCoords: FloatArray,
    axisBottomY: Float,
    barWidth: Float,
    barCorner: CornerRadius,
    activeIndex: Int,
    barNormalColor: Color,
    barSelectedColor: Color,
    whiskerNormalColor: Color,
    whiskerSelectedColor: Color,
) {
    val drawCaps = barWidth >= 10f
    val capHalfW = (barWidth * 0.34f).coerceIn(2.5f, 5.5f)
    val normalStroke = if (drawCaps) 2.0f else 1.5f
    val selectedStroke = if (drawCaps) 2.6f else 2.0f

    for (idx in bars.medianHeights.indices) {
        val cx = xCoords[idx]
        val isSelected = idx == activeIndex
        val barH = bars.medianHeights[idx]
        if (barH > 0f && barWidth > 0f) {
            drawRoundRect(
                color = if (isSelected) barSelectedColor else barNormalColor,
                topLeft = Offset(cx - barWidth * 0.5f, axisBottomY - barH),
                size = Size(barWidth, barH),
                cornerRadius = barCorner,
            )
        }
        if (bars.hasWhisker(idx)) {
            val yTop = axisBottomY - bars.whiskerHighHeights[idx]
            val yBottom = axisBottomY - bars.whiskerLowHeights[idx]
            val color = if (isSelected) whiskerSelectedColor else whiskerNormalColor
            val stroke = if (isSelected) selectedStroke else normalStroke
            drawLine(
                color = color,
                start = Offset(cx, yTop),
                end = Offset(cx, yBottom),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            if (drawCaps) {
                drawLine(
                    color = color,
                    start = Offset(cx - capHalfW, yTop),
                    end = Offset(cx + capHalfW, yTop),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round,
                )
                if (bars.whiskerLowHeights[idx] > 1.5f) {
                    drawLine(
                        color = color,
                        start = Offset(cx - capHalfW, yBottom),
                        end = Offset(cx + capHalfW, yBottom),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }
    }
}

private const val HOURLY_WHISKER_MIN_MM = 0.05
private val HOURLY_CHART_PAD_DP = 22.dp

internal data class VisibleHourlySelection(
    val alignedPoints: List<HourlyPoint>,
    val rawPoints: List<HourlyPoint>,
    val firstIsNow: Boolean,
    val firstIsAligned: Boolean,
)

/**
 * Slices up to [horizonHours] hourly points starting at the current hour slot (preserving the
 * series' sub-hour UTC phase, sorting only when unsorted, and falling back to the latest slice
 * if every entry precedes [nowEpochSec]). When [current] is provided and both `first.epochSec`
 * and [nowEpochSec] lie within one hour of `current.epochSec`, [VisibleHourlySelection.alignedPoints]
 * overlays index `0` directly from [current] without splicing nullable fields from the hourly bucket.
 * [VisibleHourlySelection.rawPoints] keeps index `0` unmodified so the precipitation tab pairs its
 * hourly probability and volume with the matching bucket timestamp and weather condition.
 */
internal fun selectVisibleHourlySelection(
    hourly: List<HourlyPoint>,
    current: CurrentWeather?,
    nowEpochSec: Long,
    horizonHours: Int,
): VisibleHourlySelection {
    val safeHorizon = horizonHours.coerceAtLeast(0)
    if (hourly.isEmpty() || safeHorizon == 0) {
        return VisibleHourlySelection(emptyList(), emptyList(), firstIsNow = false, firstIsAligned = false)
    }
    val isSorted = (1 until hourly.size).all { hourly[it].epochSec >= hourly[it - 1].epochSec }
    val sorted = if (isSorted) hourly else hourly.sortedBy { it.epochSec }
    val phaseSec = WeightedEnsembleCombiner.dominantHourPhaseSec(sorted.asSequence().map { it.epochSec })
    val currentBucket = WeightedEnsembleCombiner.floorToHourPhase(nowEpochSec, phaseSec)
    val upcoming = sorted.filter { it.epochSec >= currentBucket }
    val rawPoints = if (upcoming.isNotEmpty()) upcoming.take(safeHorizon) else sorted.takeLast(safeHorizon)
    val first = rawPoints[0]

    val firstIsNow = abs(first.epochSec - nowEpochSec) < 3600L
    val shouldAlign = (current != null) &&
        firstIsNow &&
        (abs(first.epochSec - current.epochSec) < 3600L) &&
        (abs(nowEpochSec - current.epochSec) < 3600L)
    if (!shouldAlign) {
        return VisibleHourlySelection(
            alignedPoints = rawPoints,
            rawPoints = rawPoints,
            firstIsNow = firstIsNow,
            firstIsAligned = false,
        )
    }

    val alignedFirst = first.copy(
        epochSec = current.epochSec,
        condition = current.condition,
        isDay = current.isDay,
        temperatureC = current.temperatureC,
        apparentTemperatureC = current.apparentTemperatureC,
        windSpeedKmh = current.windSpeedKmh,
        windGustKmh = current.windGustKmh,
        windDirectionDeg = current.windDirectionDeg,
        uvIndex = current.uvIndex,
        surfacePressureHpa = current.surfacePressureHpa,
    )
    val alignedPoints = buildList(rawPoints.size) {
        add(alignedFirst)
        for (i in 1 until rawPoints.size) {
            add(rawPoints[i])
        }
    }
    return VisibleHourlySelection(
        alignedPoints = alignedPoints,
        rawPoints = rawPoints,
        firstIsNow = true,
        firstIsAligned = true,
    )
}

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
    HourlyMetricTab.UV -> point.uvIndex
    HourlyMetricTab.PRESSURE -> point.surfacePressureHpa
}

private fun formatTabValue(
    value: Double,
    tab: HourlyMetricTab,
    units: UnitPreferences,
    locale: Locale,
): String = when (tab) {
    HourlyMetricTab.TEMPERATURE -> UnitFormatter.formatTemperature(value, units.temperature, decimals = 1, locale = locale)
    HourlyMetricTab.PRECIPITATION -> "${value.roundToInt()}%"
    HourlyMetricTab.WIND -> UnitFormatter.formatWindSpeed(value, units.windSpeed, locale = locale)
    HourlyMetricTab.UV -> formatUvValue(value, locale)
    HourlyMetricTab.PRESSURE -> UnitFormatter.formatPressure(value, units.pressure, locale)
}

private fun formatCompactGraphValue(value: Double, tab: HourlyMetricTab, units: UnitPreferences): String = when (tab) {
    HourlyMetricTab.TEMPERATURE -> UnitFormatter.formatTemperature(value, units.temperature)
    HourlyMetricTab.PRECIPITATION -> "${value.roundToInt()}%"
    HourlyMetricTab.WIND -> "${UnitFormatter.convertWindSpeed(value, units.windSpeed).roundToInt()}"
    HourlyMetricTab.UV -> "${value.roundToInt()}"
    HourlyMetricTab.PRESSURE -> "${UnitFormatter.convertPressure(value, units.pressure).roundToInt()}"
}
