package com.vortessence.weather.ui.weather.components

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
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
import com.vortessence.weather.core.model.DailyPoint
import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.ErrorBandMode
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.UnitPreferences
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private const val DAILY_WHISKER_MIN_MM = 0.1
private const val DAILY_PRECIP_MIN_MAX_MM = 5.0

private val DailyCursorDashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
private val DailySecondaryDashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f))
private val DailyCurveStroke = Stroke(4.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
private val DailySecondaryCurveStroke = Stroke(
    width = 3f,
    cap = StrokeCap.Round,
    join = StrokeJoin.Round,
    pathEffect = DailySecondaryDashEffect,
)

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
    errorBandMode: ErrorBandMode = ErrorBandMode.MIN_MAX,
    localeOverride: Locale? = null,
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

    var selectedTab by rememberSaveable { mutableStateOf(DailyMetricTab.TEMPERATURE) }
    val activeTab = if (selectedTab in availableTabs) selectedTab else DailyMetricTab.TEMPERATURE

    var selectedIndex by rememberSaveable(daily.size) { mutableIntStateOf(0) }
    val clampedIndex = selectedIndex.coerceIn(0, daily.lastIndex)
    val selectedDay = daily[clampedIndex]
    val haptics = LocalHapticFeedback.current
    val locale = localeOverride ?: LocalLocale.current.platformLocale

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
    val precipMaxMm = remember(daily, activeTab, errorBandMode) {
        if (activeTab == DailyMetricTab.PRECIPITATION) {
            computePrecipMaxMm(
                ensembles = daily.asSequence().map { it.precipitationSumMm },
                errorBandMode = errorBandMode,
                minFloorMm = DAILY_PRECIP_MIN_MAX_MM,
            )
        } else {
            DAILY_PRECIP_MIN_MAX_MM
        }
    }
    val hasPrecipAmountSpread = remember(daily, activeTab, errorBandMode, precipMaxMm) {
        activeTab == DailyMetricTab.PRECIPITATION && daily.any { day ->
            hasVisiblePrecipWhisker(
                ev = day.precipitationSumMm,
                errorBandMode = errorBandMode,
                minUpperMm = DAILY_WHISKER_MIN_MM,
                maxMm = precipMaxMm,
            )
        }
    }
    val reserveAmountSpreadLine = remember(daily, activeTab, errorBandMode, units.precipitation, locale) {
        activeTab == DailyMetricTab.PRECIPITATION && daily.any { day ->
            day.precipitationProbabilityMaxPercent?.hasSpread == true &&
                formatPrecipSpreadRange(
                    ensemble = day.precipitationSumMm,
                    errorBandMode = errorBandMode,
                    minUpperMm = DAILY_WHISKER_MIN_MM,
                    unit = units.precipitation,
                    locale = locale,
                ) != null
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
                errorBandMode = errorBandMode,
                reserveAmountSpreadLine = reserveAmountSpreadLine,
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
                hasPrecipAmountSpread = hasPrecipAmountSpread,
                errorBandMode = errorBandMode,
                hasGusts = daily.any { it.windGustMaxKmh != null },
                secondaryContentColor = secondaryContentColor,
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Interactive swipeable daily graph for the selected metric
            DailyChartCanvas(
                daily = daily,
                tab = activeTab,
                units = units,
                errorBandMode = errorBandMode,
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
            val precipAmountEnsemble = if (tab == DailyMetricTab.PRECIPITATION) day.precipitationSumMm else null
            val showPrimarySpread = (ensemble != null) && ensemble.hasSpread
            val amountRangeText = if (tab == DailyMetricTab.PRECIPITATION) {
                formatPrecipSpreadRange(
                    ensemble = precipAmountEnsemble,
                    errorBandMode = errorBandMode,
                    minUpperMm = DAILY_WHISKER_MIN_MM,
                    unit = units.precipitation,
                    locale = locale,
                )
            } else {
                null
            }
            val hasAnySpreadLine = showPrimarySpread || (amountRangeText != null)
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
                    if (showPrimarySpread) {
                        val low = ensemble.bandLower(errorBandMode)
                        val high = ensemble.bandUpper(errorBandMode)
                        Text(
                            text = "${formatDailyTabValue(low, tab, units, locale)} – ${formatDailyTabValue(high, tab, units, locale)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor,
                        )
                    } else if (reserveAmountSpreadLine && (amountRangeText == null)) {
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
                    if (reserveAmountSpreadLine && !(showPrimarySpread && (amountRangeText != null))) {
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
}

@Composable
private fun DailyGraphLegendRow(
    tab: DailyMetricTab,
    highColor: Color,
    lowColor: Color,
    primaryColor: Color,
    secondaryColor: Color,
    hasSpread: Boolean,
    hasPrecipAmountSpread: Boolean,
    errorBandMode: ErrorBandMode,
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
            val bandLabel = when (errorBandMode) {
                ErrorBandMode.MIN_MAX -> "Model range"
                ErrorBandMode.STANDARD_DEVIATION -> "±1σ band"
            }
            LegendBandItem(bandLabel, primaryColor.copy(alpha = 0.28f), labelColor = secondaryContentColor)
        }
        if (hasPrecipAmountSpread) {
            val whiskerLabel = when (errorBandMode) {
                ErrorBandMode.MIN_MAX -> "Total range"
                ErrorBandMode.STANDARD_DEVIATION -> "Total ±1σ"
            }
            LegendWhiskerItem(whiskerLabel, primaryColor.copy(alpha = 0.78f), labelColor = secondaryContentColor)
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

private class CachedDailyTempPoint(
    val cx: Float,
    val hiY: Float,
    val loY: Float,
    val hiNormal: TextLayoutResult,
    val hiActive: TextLayoutResult,
    val hiNormalPos: Offset,
    val hiActivePos: Offset,
    val loNormal: TextLayoutResult,
    val loActive: TextLayoutResult,
    val loNormalPos: Offset,
    val loActivePos: Offset,
)

private class CachedDailySinglePoint(
    val idx: Int,
    val cx: Float,
    val cy: Float,
    val pointColor: Color,
    val secY: Float?,
    val normalLabel: TextLayoutResult,
    val activeLabel: TextLayoutResult,
    val normalPos: Offset,
    val activePos: Offset,
    val gustLabel: TextLayoutResult?,
    val gustNormalPos: Offset?,
    val gustActivePos: Offset?,
)

@Composable
private fun DailyChartCanvas(
    daily: List<DailyPoint>,
    tab: DailyMetricTab,
    units: UnitPreferences,
    errorBandMode: ErrorBandMode,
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
    // Read selectedIndex ONLY inside onDrawBehind so scrubbing reuses cached paths & text layouts
    val latestSelectedIndex = rememberUpdatedState(selectedIndex)

    Spacer(
        modifier = modifier
            .pointerHoverIcon(PointerIcon.Crosshair)
            .pointerInput(count) {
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
            }
            .drawWithCache {
                if (count == 0) {
                    return@drawWithCache onDrawBehind {}
                }
                val gridPadH = 4.dp.toPx()
                val axisTopY = 8.dp.toPx()
                val axisBottomY = size.height - 4.dp.toPx()
                val curveTop = 22.dp.toPx()
                val hasBottomCurveLabels = (tab == DailyMetricTab.TEMPERATURE) || (tab == DailyMetricTab.WIND)
                val curveBottom = (if (hasBottomCurveLabels) axisBottomY - 19.dp.toPx() else axisBottomY - 2.dp.toPx())
                    .coerceAtLeast(curveTop + 1f)
                val curveH = (curveBottom - curveTop).coerceAtLeast(1f)
                val axisH = (axisBottomY - axisTopY).coerceAtLeast(1f)
                val xCoords = FloatArray(count) { idx -> ((idx + 0.5f) / count.toFloat()) * size.width }
                val labelFontSize = if (count >= 9) 8.5.sp else 9.5.sp
                val activeFontSize = if (count >= 9) 9.5.sp else 10.5.sp
                val cursorColor = indicatorColor.copy(alpha = 0.45f)

                if (tab == DailyMetricTab.TEMPERATURE) {
                    var lo = Double.POSITIVE_INFINITY
                    var hi = Double.NEGATIVE_INFINITY
                    fun includeBound(value: Double) {
                        if (value.isFinite()) {
                            if (value < lo) lo = value
                            if (value > hi) hi = value
                        }
                    }
                    for (i in 0 until count) {
                        val d = daily[i]
                        includeBound(d.temperatureMinC.bandLower(errorBandMode))
                        includeBound(d.temperatureMinC.bandUpper(errorBandMode))
                        includeBound(d.temperatureMinC.weightedMean)
                        includeBound(d.temperatureMaxC.bandLower(errorBandMode))
                        includeBound(d.temperatureMaxC.bandUpper(errorBandMode))
                        includeBound(d.temperatureMaxC.weightedMean)
                    }
                    val minVal = (if (lo.isFinite()) lo else 0.0) - 1.0
                    val maxVal = (if (hi.isFinite()) hi else 10.0) + 1.0
                    val span = (maxVal - minVal).coerceAtLeast(2.0)

                    fun yFor(v: Double): Float {
                        val norm = ((v - minVal) / span).coerceIn(0.0, 1.0)
                        return curveTop + curveH * (1f - norm.toFloat())
                    }

                    val highBand = if ((count >= 2) && daily.any { it.temperatureMaxC.hasSpread }) {
                        buildSmoothBandPath(
                            count = count,
                            xAt = { i -> xCoords[i] },
                            upperYAt = { i -> yFor(daily[i].temperatureMaxC.bandUpper(errorBandMode)) },
                            lowerYAt = { i -> yFor(daily[i].temperatureMaxC.bandLower(errorBandMode)) },
                        )
                    } else null

                    val lowBand = if ((count >= 2) && daily.any { it.temperatureMinC.hasSpread }) {
                        buildSmoothBandPath(
                            count = count,
                            xAt = { i -> xCoords[i] },
                            upperYAt = { i -> yFor(daily[i].temperatureMinC.bandUpper(errorBandMode)) },
                            lowerYAt = { i -> yFor(daily[i].temperatureMinC.bandLower(errorBandMode)) },
                        )
                    } else null

                    val highPath = if (count >= 2) {
                        Path().apply {
                            moveTo(xCoords[0], yFor(daily[0].temperatureMaxC.weightedMean))
                            for (i in 1 until count) {
                                val x0 = xCoords[i - 1]
                                val y0 = yFor(daily[i - 1].temperatureMaxC.weightedMean)
                                val x1 = xCoords[i]
                                val y1 = yFor(daily[i].temperatureMaxC.weightedMean)
                                val cx = (x0 + x1) * 0.5f
                                cubicTo(cx, y0, cx, y1, x1, y1)
                            }
                        }
                    } else null

                    val lowPath = if (count >= 2) {
                        Path().apply {
                            moveTo(xCoords[0], yFor(daily[0].temperatureMinC.weightedMean))
                            for (i in 1 until count) {
                                val x0 = xCoords[i - 1]
                                val y0 = yFor(daily[i - 1].temperatureMinC.weightedMean)
                                val x1 = xCoords[i]
                                val y1 = yFor(daily[i].temperatureMinC.weightedMean)
                                val cx = (x0 + x1) * 0.5f
                                cubicTo(cx, y0, cx, y1, x1, y1)
                            }
                        }
                    } else null

                    val normalHiStyle = TextStyle(color = highColor, fontSize = labelFontSize, fontWeight = FontWeight.Medium)
                    val activeHiStyle = TextStyle(color = indicatorColor, fontSize = activeFontSize, fontWeight = FontWeight.Bold)
                    val normalLoStyle = TextStyle(color = lowColor, fontSize = labelFontSize, fontWeight = FontWeight.Medium)
                    val activeLoStyle = TextStyle(color = indicatorColor, fontSize = activeFontSize, fontWeight = FontWeight.Bold)
                    val dp5 = 5.dp.toPx()

                    val cachedPoints = List(count) { i ->
                        val day = daily[i]
                        val cx = xCoords[i]
                        val hiY = yFor(day.temperatureMaxC.weightedMean)
                        val loY = yFor(day.temperatureMinC.weightedMean)
                        val hiStr = UnitFormatter.formatTemperature(day.temperatureMaxC.weightedMean, units.temperature)
                        val loStr = UnitFormatter.formatTemperature(day.temperatureMinC.weightedMean, units.temperature)
                        val hiN = textMeasurer.measure(hiStr, normalHiStyle)
                        val hiA = textMeasurer.measure(hiStr, activeHiStyle)
                        val loN = textMeasurer.measure(loStr, normalLoStyle)
                        val loA = textMeasurer.measure(loStr, activeLoStyle)

                        CachedDailyTempPoint(
                            cx = cx,
                            hiY = hiY,
                            loY = loY,
                            hiNormal = hiN,
                            hiActive = hiA,
                            hiNormalPos = Offset(
                                (cx - hiN.size.width * 0.5f).coerceIn(1f, (size.width - hiN.size.width - 1f).coerceAtLeast(1f)),
                                (hiY - hiN.size.height - dp5).coerceAtLeast(0f),
                            ),
                            hiActivePos = Offset(
                                (cx - hiA.size.width * 0.5f).coerceIn(1f, (size.width - hiA.size.width - 1f).coerceAtLeast(1f)),
                                (hiY - hiA.size.height - dp5).coerceAtLeast(0f),
                            ),
                            loNormal = loN,
                            loActive = loA,
                            loNormalPos = Offset(
                                (cx - loN.size.width * 0.5f).coerceIn(1f, (size.width - loN.size.width - 1f).coerceAtLeast(1f)),
                                (loY + dp5).coerceAtMost((axisBottomY - loN.size.height - 1f).coerceAtLeast(0f)),
                            ),
                            loActivePos = Offset(
                                (cx - loA.size.width * 0.5f).coerceIn(1f, (size.width - loA.size.width - 1f).coerceAtLeast(1f)),
                                (loY + dp5).coerceAtMost((axisBottomY - loA.size.height - 1f).coerceAtLeast(0f)),
                            ),
                        )
                    }

                    val highBandColor = highColor.copy(alpha = 0.22f)
                    val lowBandColor = lowColor.copy(alpha = 0.22f)
                    val highGlowColor = highColor.copy(alpha = 0.30f)
                    val lowGlowColor = lowColor.copy(alpha = 0.30f)

                    return@drawWithCache onDrawBehind {
                        val activeIdx = latestSelectedIndex.value.coerceIn(0, count - 1)
                        for (step in 0..2) {
                            val y = axisTopY + axisH * (step / 2f)
                            drawLine(gridColor, Offset(gridPadH, y), Offset(size.width - gridPadH, y), 1.2f)
                        }
                        val selX = xCoords[activeIdx]
                        drawLine(
                            color = cursorColor,
                            start = Offset(selX, axisTopY),
                            end = Offset(selX, axisBottomY),
                            strokeWidth = 2f,
                            pathEffect = DailyCursorDashEffect,
                        )
                        if (highBand != null) drawPath(highBand, highBandColor)
                        if (lowBand != null) drawPath(lowBand, lowBandColor)
                        if (highPath != null) drawPath(highPath, highColor, style = DailyCurveStroke)
                        if (lowPath != null) drawPath(lowPath, lowColor, style = DailyCurveStroke)

                        for (i in cachedPoints.indices) {
                            val pt = cachedPoints[i]
                            val isSelected = i == activeIdx
                            if (isSelected) {
                                drawCircle(highGlowColor, 11f, Offset(pt.cx, pt.hiY))
                                drawCircle(indicatorColor, 5f, Offset(pt.cx, pt.hiY))
                                drawCircle(lowGlowColor, 11f, Offset(pt.cx, pt.loY))
                                drawCircle(indicatorColor, 5f, Offset(pt.cx, pt.loY))
                                drawText(pt.hiActive, topLeft = pt.hiActivePos)
                                drawText(pt.loActive, topLeft = pt.loActivePos)
                            } else {
                                drawCircle(highColor, 3.8f, Offset(pt.cx, pt.hiY))
                                drawCircle(lowColor, 3.8f, Offset(pt.cx, pt.loY))
                                drawText(pt.hiNormal, topLeft = pt.hiNormalPos)
                                drawText(pt.loNormal, topLeft = pt.loNormalPos)
                            }
                        }
                    }
                }

                // Single-metric daily modes: Precipitation (% + total bars), Wind (max + gusts), UV (max index)
                val ensembles: List<EnsembleValue?> = daily.map { dailyEnsembleForTab(it, tab) }
                val secondaryValues: List<Double?> = if (tab == DailyMetricTab.WIND) {
                    daily.map { it.windGustMaxKmh?.weightedMean }
                } else {
                    List(count) { null }
                }

                var maxRaw = Double.NEGATIVE_INFINITY
                for (i in 0 until count) {
                    val ev = ensembles[i]
                    if (ev != null) {
                        val bandHi = ev.bandUpper(errorBandMode)
                        if (bandHi.isFinite() && (bandHi > maxRaw)) maxRaw = bandHi
                        if (ev.weightedMean.isFinite() && (ev.weightedMean > maxRaw)) maxRaw = ev.weightedMean
                    }
                    val sv = secondaryValues[i]
                    if ((sv != null) && sv.isFinite() && (sv > maxRaw)) maxRaw = sv
                }

                val (minYVal, maxYVal) = when (tab) {
                    DailyMetricTab.PRECIPITATION -> 0.0 to 100.0
                    DailyMetricTab.UV -> 0.0 to maxOf(11.0, (if (maxRaw.isFinite()) maxRaw else 6.0) * 1.15)
                    DailyMetricTab.WIND -> {
                        val hi = (if (maxRaw.isFinite()) maxRaw else 20.0).coerceAtLeast(10.0)
                        0.0 to (hi * 1.15)
                    }
                    DailyMetricTab.TEMPERATURE -> 0.0 to 1.0
                }
                val ySpan = (maxYVal - minYVal).coerceAtLeast(1e-6)
                fun yFor(v: Double): Float {
                    val norm = ((v - minYVal) / ySpan).coerceIn(0.0, 1.0)
                    return curveTop + curveH * (1f - norm.toFloat())
                }

                val colW = size.width / count.coerceAtLeast(1).toFloat()
                val barWidth = (colW * 0.42f).coerceIn(6f, 24f)
                val barCorner = CornerRadius(barWidth * 0.4f, barWidth * 0.4f)
                val precipBars = if (tab == DailyMetricTab.PRECIPITATION) {
                    val maxMm = computePrecipMaxMm(
                        ensembles = daily.asSequence().map { it.precipitationSumMm },
                        errorBandMode = errorBandMode,
                        minFloorMm = DAILY_PRECIP_MIN_MAX_MM,
                    )
                    buildCachedPrecipBars(
                        count = count,
                        maxMm = maxMm,
                        maxBarPx = axisH * 0.78f,
                        minBarPx = 5f,
                        barMinMm = 0.05,
                        whiskerMinUpperMm = DAILY_WHISKER_MIN_MM,
                        errorBandMode = errorBandMode,
                        ensembleAt = { idx -> daily[idx].precipitationSumMm },
                    )
                } else {
                    null
                }

                val validIndices = ensembles.indices.filter { ensembles[it]?.weightedMean?.isFinite() == true }
                val bandIndices = validIndices.filter { idx ->
                    val ev = ensembles[idx]!!
                    ev.bandLower(errorBandMode).isFinite() && ev.bandUpper(errorBandMode).isFinite()
                }
                val bandPath = if ((bandIndices.size >= 2) && bandIndices.any { ensembles[it]!!.hasSpread }) {
                    buildSmoothBandPath(
                        count = bandIndices.size,
                        xAt = { i -> xCoords[bandIndices[i]] },
                        upperYAt = { i -> yFor(ensembles[bandIndices[i]]!!.bandUpper(errorBandMode)) },
                        lowerYAt = { i -> yFor(ensembles[bandIndices[i]]!!.bandLower(errorBandMode)) },
                    )
                } else null

                val dashedIndices = secondaryValues.indices.filter { secondaryValues[it]?.isFinite() == true }
                val secPath = if (dashedIndices.size >= 2) {
                    Path().apply {
                        val first = dashedIndices.first()
                        var prevX = xCoords[first]
                        var prevY = yFor(secondaryValues[first]!!)
                        moveTo(prevX, prevY)
                        for (i in 1 until dashedIndices.size) {
                            val idx = dashedIndices[i]
                            val x = xCoords[idx]
                            val y = yFor(secondaryValues[idx]!!)
                            val cx = (prevX + x) * 0.5f
                            cubicTo(cx, prevY, cx, y, x, y)
                            prevX = x
                            prevY = y
                        }
                    }
                } else null

                val linePath = if (validIndices.size >= 2) {
                    Path().apply {
                        val first = validIndices.first()
                        moveTo(xCoords[first], yFor(ensembles[first]!!.weightedMean))
                        for (i in 1 until validIndices.size) {
                            val prevIdx = validIndices[i - 1]
                            val currIdx = validIndices[i]
                            val x0 = xCoords[prevIdx]
                            val y0 = yFor(ensembles[prevIdx]!!.weightedMean)
                            val x1 = xCoords[currIdx]
                            val y1 = yFor(ensembles[currIdx]!!.weightedMean)
                            val cx = (x0 + x1) * 0.5f
                            cubicTo(cx, y0, cx, y1, x1, y1)
                        }
                    }
                } else null

                val normalStyle = TextStyle(color = indicatorColor.copy(alpha = 0.88f), fontSize = labelFontSize, fontWeight = FontWeight.Medium)
                val activeStyle = TextStyle(color = indicatorColor, fontSize = activeFontSize, fontWeight = FontWeight.Bold)
                val secondaryStyle = TextStyle(color = secondaryColor.copy(alpha = 0.90f), fontSize = (labelFontSize.value - 0.5f).sp, fontWeight = FontWeight.Medium)
                val bottomLimit = (axisBottomY - 1.dp.toPx()).coerceAtLeast(curveTop)
                val dp1 = 1.dp.toPx()
                val dp4 = 4.dp.toPx()
                val dp5 = 5.dp.toPx()

                fun computeSinglePos(
                    cx: Float,
                    cy: Float,
                    secY: Float?,
                    measured: TextLayoutResult,
                    gustMeasured: TextLayoutResult?,
                ): Pair<Offset, Offset?> {
                    if ((gustMeasured != null) && (secY != null)) {
                        val gustAbove = secY <= cy
                        return if (gustAbove) {
                            val gY = (secY - gustMeasured.size.height - dp4).coerceAtLeast(0f)
                            val pY = (cy + dp5)
                                .coerceAtLeast(gY + gustMeasured.size.height + dp1)
                                .coerceAtMost((bottomLimit - measured.size.height).coerceAtLeast(0f))
                            val gX = (cx - gustMeasured.size.width * 0.5f)
                                .coerceIn(1f, (size.width - gustMeasured.size.width - 1f).coerceAtLeast(1f))
                            val pX = (cx - measured.size.width * 0.5f)
                                .coerceIn(1f, (size.width - measured.size.width - 1f).coerceAtLeast(1f))
                            Offset(pX, pY) to Offset(gX, gY)
                        } else {
                            val pY = (cy - measured.size.height - dp5).coerceAtLeast(0f)
                            val gY = (secY + dp4)
                                .coerceAtLeast(pY + measured.size.height + dp1)
                                .coerceAtMost((bottomLimit - gustMeasured.size.height).coerceAtLeast(0f))
                            val pX = (cx - measured.size.width * 0.5f)
                                .coerceIn(1f, (size.width - measured.size.width - 1f).coerceAtLeast(1f))
                            val gX = (cx - gustMeasured.size.width * 0.5f)
                                .coerceIn(1f, (size.width - gustMeasured.size.width - 1f).coerceAtLeast(1f))
                            Offset(pX, pY) to Offset(gX, gY)
                        }
                    }
                    val textX = (cx - measured.size.width * 0.5f)
                        .coerceIn(1f, (size.width - measured.size.width - 1f).coerceAtLeast(1f))
                    val textY = (cy - measured.size.height - dp5).coerceAtLeast(0f)
                    return Offset(textX, textY) to null
                }

                val cachedSinglePoints = (0 until count).mapNotNull { i ->
                    val ev = ensembles.getOrNull(i) ?: return@mapNotNull null
                    val cx = xCoords[i]
                    val cy = yFor(ev.weightedMean)
                    val pointColor = if (tab == DailyMetricTab.UV) uvColor(ev.weightedMean) else primaryColor
                    val secVal = secondaryValues.getOrNull(i)?.takeIf { it.isFinite() }
                    val secY = secVal?.let { yFor(it) }
                    val valueStr = formatDailyCompactGraphValue(ev.weightedMean, tab, units)
                    val normalM = textMeasurer.measure(valueStr, normalStyle)
                    val activeM = textMeasurer.measure(valueStr, activeStyle)
                    val gustM = secVal?.let { textMeasurer.measure(formatDailyCompactGraphValue(it, tab, units), secondaryStyle) }
                    val (normPos, gustNormPos) = computeSinglePos(cx, cy, secY, normalM, gustM)
                    val (actPos, gustActPos) = computeSinglePos(cx, cy, secY, activeM, gustM)
                    CachedDailySinglePoint(
                        idx = i,
                        cx = cx,
                        cy = cy,
                        pointColor = pointColor,
                        secY = secY,
                        normalLabel = normalM,
                        activeLabel = activeM,
                        normalPos = normPos,
                        activePos = actPos,
                        gustLabel = gustM,
                        gustNormalPos = gustNormPos,
                        gustActivePos = gustActPos,
                    )
                }

                val bandColor = primaryColor.copy(alpha = 0.22f)
                val dotCenterHighlight = indicatorColor.copy(alpha = 0.85f)
                val barSelectedColor = primaryColor.copy(alpha = 0.68f)
                val barNormalColor = primaryColor.copy(alpha = 0.34f)
                val whiskerNormalColor = primaryColor.copy(alpha = 0.78f)
                val whiskerSelectedColor = indicatorColor.copy(alpha = 0.92f)

                onDrawBehind {
                    val activeIdx = latestSelectedIndex.value.coerceIn(0, count - 1)
                    for (step in 0..2) {
                        val y = axisTopY + axisH * (step / 2f)
                        drawLine(gridColor, Offset(gridPadH, y), Offset(size.width - gridPadH, y), 1.2f)
                    }
                    val selX = xCoords[activeIdx]
                    drawLine(
                        color = cursorColor,
                        start = Offset(selX, axisTopY),
                        end = Offset(selX, axisBottomY),
                        strokeWidth = 2f,
                        pathEffect = DailyCursorDashEffect,
                    )

                    if (precipBars != null) {
                        drawPrecipBarsAndWhiskers(
                            bars = precipBars,
                            xCoords = xCoords,
                            axisBottomY = axisBottomY,
                            barWidth = barWidth,
                            barCorner = barCorner,
                            activeIndex = activeIdx,
                            barNormalColor = barNormalColor,
                            barSelectedColor = barSelectedColor,
                            whiskerNormalColor = whiskerNormalColor,
                            whiskerSelectedColor = whiskerSelectedColor,
                        )
                    }

                    if (bandPath != null) drawPath(bandPath, bandColor)
                    if (secPath != null) drawPath(secPath, secondaryColor, style = DailySecondaryCurveStroke)
                    if (linePath != null) drawPath(linePath, primaryColor, style = DailyCurveStroke)

                    for (i in cachedSinglePoints.indices) {
                        val pt = cachedSinglePoints[i]
                        val isSelected = pt.idx == activeIdx
                        val center = Offset(pt.cx, pt.cy)
                        if (isSelected) {
                            drawCircle(pt.pointColor.copy(alpha = 0.30f), 11.5f, center)
                            drawCircle(indicatorColor, 5.2f, center)
                            drawCircle(pt.pointColor, 3.2f, center)
                        } else {
                            drawCircle(pt.pointColor, 4.0f, center)
                            drawCircle(dotCenterHighlight, 1.8f, center)
                        }
                        if (pt.secY != null) {
                            drawCircle(secondaryColor, 2.8f, Offset(pt.cx, pt.secY))
                        }

                        if (isSelected) {
                            drawText(pt.activeLabel, topLeft = pt.activePos)
                            if ((pt.gustLabel != null) && (pt.gustActivePos != null)) {
                                drawText(pt.gustLabel, topLeft = pt.gustActivePos)
                            }
                        } else {
                            drawText(pt.normalLabel, topLeft = pt.normalPos)
                            if ((pt.gustLabel != null) && (pt.gustNormalPos != null)) {
                                drawText(pt.gustLabel, topLeft = pt.gustNormalPos)
                            }
                        }
                    }
                }
            },
    )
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

internal fun uvSeverityLabel(uv: Double): String = when {
    uv < 3.0 -> "Low"
    uv < 6.0 -> "Moderate"
    uv < 8.0 -> "High"
    uv < 11.0 -> "Very High"
    else -> "Extreme"
}
