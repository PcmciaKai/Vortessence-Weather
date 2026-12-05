package com.vortessence.weather.ui.weather.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.vortessence.weather.core.model.AirQualityData
import com.vortessence.weather.core.model.AqiScale
import com.vortessence.weather.core.model.CurrentWeather
import com.vortessence.weather.core.model.PollenData
import com.vortessence.weather.core.model.PressureTrend
import com.vortessence.weather.core.model.SunMoonData
import com.vortessence.weather.core.model.TimestampValue
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.core.model.WarningSeverity
import com.vortessence.weather.core.model.WeatherWarning
import com.vortessence.weather.data.science.MeteorologyMath
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun WeatherWarningsBanner(
    warnings: List<WeatherWarning>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (warnings.isEmpty()) return
    val top = warnings.first()
    val (bg, fg) = when (top.severity) {
        WarningSeverity.EXTREME -> Color(0xFFD32F2F) to Color.White
        WarningSeverity.SEVERE -> Color(0xFFE65100) to Color.White
        WarningSeverity.MODERATE -> Color(0xFFFFB300) to Color(0xFF1F1600)
        WarningSeverity.MINOR, WarningSeverity.UNKNOWN -> Color(0xFFFFE082) to Color(0xFF261C00)
    }

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = bg),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = "Weather warning",
                tint = fg,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (warnings.size > 1) "${top.title} (+${warnings.size - 1} more)" else top.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = top.headline.ifBlank { top.issuer },
                    style = MaterialTheme.typography.bodyMedium,
                    color = fg.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WarningsDetailSheet(
    warnings: List<WeatherWarning>,
    timezoneId: String,
    units: UnitPreferences,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val use24Hour = remember(units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = "Weather Warnings (${warnings.size})",
                style = MaterialTheme.typography.headlineSmall,
            )
            warnings.forEachIndexed { idx, warning ->
                if (idx > 0) HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${warning.severity.name} • ${warning.title}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val timeRange = listOfNotNull(
                        warning.onsetEpochSec?.let { "From ${TimeFormatHelper.formatTime(it, timezoneId, use24Hour, locale)}" },
                        warning.expiresEpochSec?.let { "Until ${TimeFormatHelper.formatTime(it, timezoneId, use24Hour, locale)}" },
                    ).joinToString("  •  ")
                    if (timeRange.isNotBlank()) {
                        Text(
                            text = timeRange,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (warning.description.isNotBlank()) {
                        Text(
                            text = warning.description,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    warning.instruction?.let { instr ->
                        Text(
                            text = "Advice: $instr",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    if (warning.issuer.isNotBlank()) {
                        Text(
                            text = "Source: ${warning.issuer}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

/**
 * Compact top-of-screen current conditions card showing the 4 essential real-time metrics
 * (Humidity, color-coded UV Index, Wind + direction arrow, Pressure) with an expandable
 * secondary drawer for Dew Point, Visibility, Wind Gusts, Cloud Cover, and exact bearing.
 */
@Composable
fun CompactCurrentMetricsCard(
    current: CurrentWeather,
    units: UnitPreferences,
    cardColor: Color,
    contentColor: Color,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
) {
    val locale = LocalLocale.current.platformLocale
    var expanded by remember { mutableStateOf(value = false) }

    val hasSecondaryDetails = (current.dewPointC != null) ||
        (current.visibilityMeters != null) ||
        (current.windGustKmh != null) ||
        (current.cloudCoverPercent != null) ||
        (current.windDirectionDeg != null)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .clickable(enabled = hasSecondaryDetails) { expanded = !expanded },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardColor),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            // Row 1: Humidity + Color-coded UV Index
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Humidity (primary focus over dew point)
                CompactMetricCell(
                    label = "Humidity",
                    modifier = Modifier.weight(1f),
                    secondaryContentColor = secondaryContentColor,
                ) {
                    Text(
                        text = current.relativeHumidityPercent?.let {
                            "${it.weightedMean.roundToInt()}%"
                        } ?: "--",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                    )
                }

                // UV Index (color-coded indicator, no low/high hint text)
                CompactMetricCell(
                    label = "UV Index",
                    modifier = Modifier.weight(1f),
                    secondaryContentColor = secondaryContentColor,
                ) {
                    val uvVal = current.uvIndex?.weightedMean
                    val uvTint = uvColor(uvVal)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        if (uvVal != null) {
                            Canvas(modifier = Modifier.size(10.dp)) {
                                drawCircle(color = uvTint)
                            }
                        }
                        Text(
                            text = uvVal?.let { String.format(locale, "%.1f", it) } ?: "--",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (uvVal != null) uvTint else contentColor,
                            maxLines = 1,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = contentColor.copy(alpha = 0.10f))
            Spacer(modifier = Modifier.height(10.dp))

            // Row 2: Wind + Pressure (no extra hint text)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                CompactMetricCell(
                    label = "Wind",
                    modifier = Modifier.weight(1f),
                    secondaryContentColor = secondaryContentColor,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = current.windSpeedKmh?.let {
                                UnitFormatter.formatWindSpeed(it.weightedMean, units.windSpeed)
                            } ?: "--",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        current.windDirectionDeg?.let { deg ->
                            Canvas(modifier = Modifier.size(15.dp)) {
                                drawWindDirectionArrow(
                                    center = Offset(size.width * 0.5f, size.height * 0.5f),
                                    directionFromDeg = deg,
                                    radius = size.minDimension * 0.44f,
                                    color = Color(0xFF7CE8C8),
                                )
                            }
                            Text(
                                text = UnitFormatter.formatWindCardinal(deg),
                                style = MaterialTheme.typography.labelMedium,
                                color = secondaryContentColor,
                                maxLines = 1,
                            )
                        }
                    }
                }

                CompactMetricCell(
                    label = "Pressure",
                    modifier = Modifier.weight(1f),
                    secondaryContentColor = secondaryContentColor,
                ) {
                    val trendGlyph = when (current.pressureTrend) {
                        PressureTrend.RISING -> " ↗"
                        PressureTrend.FALLING -> " ↘"
                        PressureTrend.STEADY -> " →"
                        PressureTrend.UNKNOWN -> ""
                    }
                    Text(
                        text = current.surfacePressureHpa?.let {
                            "${UnitFormatter.formatPressure(it.weightedMean, units.pressure)}$trendGlyph"
                        } ?: "--",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Expandable secondary scientific details (Dew Point, Visibility, Gusts, Cloud Cover)
            if (hasSecondaryDetails) {
                AnimatedVisibility(visible = expanded) {
                    Column {
                        Spacer(modifier = Modifier.height(10.dp))
                        HorizontalDivider(color = contentColor.copy(alpha = 0.10f))
                        Spacer(modifier = Modifier.height(10.dp))

                        val extras = buildList<Pair<String, String>> {
                            current.dewPointC?.let {
                                add("Dew Point" to UnitFormatter.formatTemperature(it.weightedMean, units.temperature, includeUnit = true))
                            }
                            current.visibilityMeters?.let {
                                add("Visibility" to UnitFormatter.formatVisibility(it.weightedMean, units.visibility))
                            }
                            current.windGustKmh?.let {
                                add("Gusts" to UnitFormatter.formatWindSpeed(it.weightedMean, units.windSpeed))
                            }
                            current.cloudCoverPercent?.let {
                                add("Clouds" to "${it.weightedMean.roundToInt()}%")
                            }
                            current.windDirectionDeg?.let {
                                add("Bearing" to "${it.roundToInt()}° ${UnitFormatter.formatWindCardinal(it)}")
                            }
                        }

                        FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            extras.forEach { (k, v) ->
                                Column {
                                    Text(
                                        text = k,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = secondaryContentColor,
                                    )
                                    Text(
                                        text = v,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                        color = contentColor,
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (expanded) "Less details" else "Dew point, visibility & more",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor.copy(alpha = 0.85f),
                    )
                    Icon(
                        imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (expanded) "Collapse details" else "Expand details",
                        tint = secondaryContentColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactMetricCell(
    label: String,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
    valueContent: @Composable () -> Unit,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = secondaryContentColor,
        )
        valueContent()
    }
}

private fun uvColor(uv: Double?): Color = when {
    uv == null -> Color(0xFFB0BEC5)
    uv < 3.0 -> Color(0xFF66BB6A)   // Low - Green
    uv < 6.0 -> Color(0xFFFFD54F)   // Moderate - Yellow
    uv < 8.0 -> Color(0xFFFFA726)   // High - Orange
    uv < 11.0 -> Color(0xFFEF5350)  // Very High - Red
    else -> Color(0xFFCE93D8)       // Extreme - Purple
}

@Composable
fun AirQualityCard(
    airQuality: AirQualityData,
    nowEpochSec: Long,
    timezoneId: String,
    units: UnitPreferences,
    cardColor: Color,
    contentColor: Color,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
) {
    val aqiScale = units.aqiScale
    val currentAqiValue = when (aqiScale) {
        AqiScale.EUROPEAN -> airQuality.europeanAqi ?: airQuality.usAqi
        AqiScale.US -> airQuality.usAqi ?: airQuality.europeanAqi
    } ?: return

    val rawHourlySeries = remember(airQuality, aqiScale) {
        when (aqiScale) {
            AqiScale.EUROPEAN -> airQuality.hourlyEuropeanAqi.ifEmpty { airQuality.hourlyUsAqi }
            AqiScale.US -> airQuality.hourlyUsAqi.ifEmpty { airQuality.hourlyEuropeanAqi }
        }
    }
    val visibleHourly = remember(rawHourlySeries, nowEpochSec) {
        val currentBucket = Math.floorDiv(nowEpochSec, 3600L) * 3600L
        val upcoming = rawHourlySeries.filter { it.epochSec >= currentBucket }
        upcoming.ifEmpty { rawHourlySeries }.take(24)
    }

    var selectedIndex by remember(visibleHourly.size, aqiScale) { mutableIntStateOf(0) }
    val clampedIndex = if (visibleHourly.isEmpty()) 0 else selectedIndex.coerceIn(0, visibleHourly.lastIndex)
    val selectedPoint = visibleHourly.getOrNull(clampedIndex)

    val displayedValue = if ((selectedPoint != null) && (clampedIndex > 0)) {
        selectedPoint.value.roundToInt()
    } else {
        currentAqiValue
    }

    val (label, fraction, accentColor) = aqiCategoryInfo(displayedValue, aqiScale)

    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val use24Hour = remember(units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }
    val haptics = LocalHapticFeedback.current

    val selectAqiIndex: (Int) -> Unit = { newIdx ->
        if (visibleHourly.isNotEmpty()) {
            val safe = newIdx.coerceIn(0, visibleHourly.lastIndex)
            if (safe != clampedIndex) {
                selectedIndex = safe
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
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
                Text("Air Quality", style = MaterialTheme.typography.titleMedium, color = contentColor)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (clampedIndex != 0) {
                        Surface(
                            onClick = { selectAqiIndex(0) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = "Now",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                    }
                    Text(aqiScale.displayName, style = MaterialTheme.typography.labelSmall, color = secondaryContentColor)
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = displayedValue.toString(),
                    style = MaterialTheme.typography.displayMedium,
                    color = accentColor,
                )
                Column(modifier = Modifier.padding(bottom = 6.dp)) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleMedium,
                        color = contentColor,
                    )
                    if ((selectedPoint != null) && (clampedIndex > 0)) {
                        Text(
                            text = "At ${TimeFormatHelper.formatTime(selectedPoint.epochSec, timezoneId, use24Hour, locale)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryContentColor,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            // Color-coded AQI scale bar
            Canvas(modifier = Modifier.fillMaxWidth().height(10.dp)) {
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        listOf(
                            Color(0xFF4CAF50),
                            Color(0xFFCDDC39),
                            Color(0xFFFFC107),
                            Color(0xFFFF7043),
                            Color(0xFFAB47BC),
                        ),
                    ),
                    cornerRadius = r,
                )
                val markerX = (fraction.coerceIn(0f, 1f) * size.width).coerceIn(6f, size.width - 6f)
                drawCircle(color = Color.White, radius = 7f, center = Offset(markerX, size.height / 2f))
                drawCircle(color = Color(0xFF1A1F29), radius = 4f, center = Offset(markerX, size.height / 2f))
            }

            // Interactive 24h Hourly AQI development graph
            if (visibleHourly.size >= 2) {
                val anchorIndices = remember(visibleHourly.size) {
                    computeAnchorIndices(visibleHourly.size, desiredCount = 5)
                }
                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = "Hourly Trend (24h)",
                    style = MaterialTheme.typography.labelMedium,
                    color = secondaryContentColor,
                )
                Spacer(modifier = Modifier.height(4.dp))
                HourlyAqiChartCanvas(
                    points = visibleHourly,
                    anchorIndices = anchorIndices,
                    aqiScale = aqiScale,
                    selectedIndex = clampedIndex,
                    gridColor = contentColor.copy(alpha = 0.14f),
                    indicatorColor = contentColor,
                    onSelectIndex = selectAqiIndex,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(108.dp),
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    anchorIndices.forEach { idx ->
                        val pt = visibleHourly[idx]
                        val isSelected = idx == clampedIndex
                        Text(
                            text = if (idx == 0) "Now" else TimeFormatHelper.formatHourShort(pt.epochSec, timezoneId, use24Hour, locale),
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) contentColor else secondaryContentColor,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier
                                .clickable { selectAqiIndex(idx) }
                                .padding(horizontal = 4.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            // Pollutant breakdown chips (µg/m³)
            val pollutants = listOfNotNull(
                airQuality.pm25?.let { "PM2.5" to String.format(locale, "%.1f", it) },
                airQuality.pm10?.let { "PM10" to String.format(locale, "%.1f", it) },
                airQuality.ozone?.let { "O₃" to String.format(locale, "%.0f", it) },
                airQuality.nitrogenDioxide?.let { "NO₂" to String.format(locale, "%.0f", it) },
                airQuality.sulphurDioxide?.let { "SO₂" to String.format(locale, "%.0f", it) },
                airQuality.carbonMonoxide?.let { "CO" to String.format(locale, "%.0f", it) },
            )
            if (pollutants.isNotEmpty()) {
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    pollutants.forEach { (name, value) ->
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = contentColor.copy(alpha = 0.10f),
                        ) {
                            Text(
                                text = "$name: $value µg/m³",
                                style = MaterialTheme.typography.labelMedium,
                                color = contentColor,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HourlyAqiChartCanvas(
    points: List<TimestampValue>,
    anchorIndices: List<Int>,
    aqiScale: AqiScale,
    selectedIndex: Int,
    gridColor: Color,
    indicatorColor: Color,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val count = points.size
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val padHPx = with(density) { 18.dp.toPx() }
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
                        val chartW = (size.width - padHPx * 2f).coerceAtLeast(1f)
                        val frac = ((change.position.x - padHPx) / chartW).coerceIn(0f, 1f)
                        latestOnSelect((frac * (count - 1)).roundToInt().coerceIn(0, count - 1))
                        break
                    }
                    val dx = change.position.x - startX
                    val dy = change.position.y - startY
                    if (!lockedHorizontal) {
                        val slop = viewConfiguration.touchSlop * 0.6f
                        if ((abs(dx) > slop) || (abs(dy) > slop)) {
                            if (abs(dx) >= abs(dy)) lockedHorizontal = true else break
                        }
                    }
                    if (lockedHorizontal) {
                        change.consume()
                        val chartW = (size.width - padHPx * 2f).coerceAtLeast(1f)
                        val frac = ((change.position.x - padHPx) / chartW).coerceIn(0f, 1f)
                        latestOnSelect((frac * (count - 1)).roundToInt().coerceIn(0, count - 1))
                    }
                }
            }
        },
    ) {
        if (count < 2) return@Canvas
        val padTop = 22.dp.toPx()
        val padBottom = 10.dp.toPx()
        val chartW = (size.width - padHPx * 2f).coerceAtLeast(1f)
        val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)

        for (step in 0..2) {
            val y = padTop + chartH * (step / 2f)
            drawLine(gridColor, Offset(padHPx, y), Offset(padHPx + chartW, y), 1.2f)
        }

        val maxVal = (points.maxOf { it.value }).coerceAtLeast(
            if (aqiScale == AqiScale.EUROPEAN) 60.0 else 100.0,
        ) * 1.12
        val minVal = 0.0

        fun xFor(i: Int): Float = padHPx + (i.toFloat() / (count - 1).toFloat()) * chartW
        fun yFor(v: Double): Float {
            val norm = ((v - minVal) / (maxVal - minVal).coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
            return padTop + chartH * (1f - norm.toFloat())
        }

        // Fill under curve with subtle tint
        val selectedColor = aqiCategoryInfo(points[selectedIndex].value.roundToInt(), aqiScale).third
        val fillPath = Path().apply {
            moveTo(xFor(0), padTop + chartH)
            for (i in 0 until count) lineTo(xFor(i), yFor(points[i].value))
            lineTo(xFor(count - 1), padTop + chartH)
            close()
        }
        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                listOf(selectedColor.copy(alpha = 0.25f), Color.Transparent),
                startY = padTop,
                endY = padTop + chartH,
            ),
        )

        // Color-coded segments along the AQI curve
        for (i in 1 until count) {
            val segColor = aqiCategoryInfo(points[i].value.roundToInt(), aqiScale).third
            drawLine(
                color = segColor,
                start = Offset(xFor(i - 1), yFor(points[i - 1].value)),
                end = Offset(xFor(i), yFor(points[i].value)),
                strokeWidth = 4.5f,
                cap = StrokeCap.Round,
            )
        }

        // Anchor point dots and numeric labels
        val labelStyle = TextStyle(color = indicatorColor.copy(alpha = 0.88f), fontSize = 10.sp, fontWeight = FontWeight.Medium)
        val activeStyle = TextStyle(color = indicatorColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
        anchorIndices.forEach { idx ->
            val v = points[idx].value
            val cx = xFor(idx)
            val cy = yFor(v)
            val dotColor = aqiCategoryInfo(v.roundToInt(), aqiScale).third
            val isSelected = idx == selectedIndex
            if (!isSelected) {
                drawCircle(color = dotColor, radius = 4f, center = Offset(cx, cy))
            }
            val measured = textMeasurer.measure("${v.roundToInt()}", if (isSelected) activeStyle else labelStyle)
            val tx = (cx - measured.size.width * 0.5f).coerceIn(2f, (size.width - measured.size.width - 2f).coerceAtLeast(2f))
            val ty = (cy - measured.size.height - 6.dp.toPx()).coerceAtLeast(1f)
            drawText(measured, topLeft = Offset(tx, ty))
        }

        // Scrub cursor & glowing selected marker
        val selX = xFor(selectedIndex)
        val selY = yFor(points[selectedIndex].value)
        drawLine(
            color = indicatorColor.copy(alpha = 0.45f),
            start = Offset(selX, padTop),
            end = Offset(selX, padTop + chartH),
            strokeWidth = 2f,
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f)),
        )
        drawCircle(selectedColor.copy(alpha = 0.30f), 12f, Offset(selX, selY))
        drawCircle(indicatorColor, 5.5f, Offset(selX, selY))
        drawCircle(selectedColor, 3.5f, Offset(selX, selY))
    }
}

private fun aqiCategoryInfo(value: Int, scale: AqiScale): Triple<String, Float, Color> = when (scale) {
    AqiScale.EUROPEAN -> when {
        value <= 20 -> Triple("Good", value / 100f, Color(0xFF66BB6A))
        value <= 40 -> Triple("Fair", value / 100f, Color(0xFFD4E157))
        value <= 60 -> Triple("Moderate", value / 100f, Color(0xFFFFCA28))
        value <= 80 -> Triple("Poor", value / 100f, Color(0xFFFF7043))
        value <= 100 -> Triple("Very Poor", value / 100f, Color(0xFFEF5350))
        else -> Triple("Extremely Poor", 1f, Color(0xFFCE93D8))
    }
    AqiScale.US -> when {
        value <= 50 -> Triple("Good", value / 300f, Color(0xFF66BB6A))
        value <= 100 -> Triple("Moderate", value / 300f, Color(0xFFFFCA28))
        value <= 150 -> Triple("Sensitive", value / 300f, Color(0xFFFFA726))
        value <= 200 -> Triple("Unhealthy", value / 300f, Color(0xFFEF5350))
        value <= 300 -> Triple("Very Unhealthy", value / 300f, Color(0xFFAB47BC))
        else -> Triple("Hazardous", 1f, Color(0xFFD81B60))
    }
}

@Composable
fun PollenCard(
    pollen: PollenData,
    cardColor: Color,
    contentColor: Color,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
) {
    val entries = listOfNotNull(
        pollen.alder?.let { "Alder" to it },
        pollen.birch?.let { "Birch" to it },
        pollen.grass?.let { "Grass" to it },
        pollen.mugwort?.let { "Mugwort" to it },
        pollen.olive?.let { "Olive" to it },
        pollen.ragweed?.let { "Ragweed" to it },
    )
    if (entries.isEmpty()) return

    val locale = LocalLocale.current.platformLocale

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
                Text("Pollen", style = MaterialTheme.typography.titleMedium, color = contentColor)
                Text("grains/m³", style = MaterialTheme.typography.labelSmall, color = secondaryContentColor)
            }
            Spacer(modifier = Modifier.height(12.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                entries.forEach { (name, value) ->
                    val (risk, dotColor) = pollenRisk(value)
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = contentColor.copy(alpha = 0.10f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Canvas(modifier = Modifier.size(8.dp)) {
                                drawCircle(color = dotColor)
                            }
                            Text(
                                text = "$name • $risk (${String.format(locale, "%.0f", value)})",
                                style = MaterialTheme.typography.labelMedium,
                                color = contentColor,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun pollenRisk(grainsPerM3: Double): Pair<String, Color> = when {
    grainsPerM3 < 10.0 -> "Low" to Color(0xFF66BB6A)
    grainsPerM3 < 50.0 -> "Moderate" to Color(0xFFFFCA28)
    grainsPerM3 < 150.0 -> "High" to Color(0xFFFF7043)
    else -> "Very High" to Color(0xFFEF5350)
}

/**
 * Sun, Twilight (Golden Hour & Full Darkness), and Moon (Phase, Moonrise & Next Full/New Moon) panel.
 */
@Composable
fun SunMoonCard(
    sunMoon: SunMoonData,
    latitude: Double,
    longitude: Double,
    nowEpochSec: Long,
    timezoneId: String,
    units: UnitPreferences,
    cardColor: Color,
    contentColor: Color,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val locale = LocalLocale.current.platformLocale
    val use24Hour = remember(units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }

    // Transparently enrich any pre-upgrade cached SunMoonData so Golden Hour, Full Darkness,
    // Moonrise, and Next Full/New Moon appear immediately even before the next hourly refresh.
    val enriched = remember(sunMoon, latitude, longitude, nowEpochSec, timezoneId) {
        if (sunMoon.nextMajorMoonPhaseName != null) {
            sunMoon
        } else {
            MeteorologyMath.buildSunMoonData(
                nowEpochSec = nowEpochSec,
                sunriseEpochSec = sunMoon.sunriseEpochSec,
                sunsetEpochSec = sunMoon.sunsetEpochSec,
                daylightDurationSec = sunMoon.daylightDurationSec,
                tomorrowDaylightDurationSec = sunMoon.daylightDeltaFromYesterdaySec?.let { sunMoon.daylightDurationSec + it },
                latitude = latitude,
                longitude = longitude,
                timezoneId = timezoneId,
            ) ?: sunMoon
        }
    }

    // 24-hour window centered on solar noon: [solarNoon - 12h, solarNoon + 12h]
    val windowStart = enriched.solarNoonEpochSec - 12 * 3600L
    val windowSpan = 24 * 3600f

    fun toFrac(epochSec: Long): Float = ((epochSec - windowStart).toFloat() / windowSpan).coerceIn(0f, 1f)

    val sunriseFrac = toFrac(enriched.sunriseEpochSec)
    val sunsetFrac = toFrac(enriched.sunsetEpochSec)
    val eveningGoldenFrac = enriched.eveningGoldenHourStartEpochSec?.let { toFrac(it) }
    val morningGoldenFrac = enriched.morningGoldenHourEndEpochSec?.let { toFrac(it) }
    val astroDawnFrac = enriched.astronomicalDawnEpochSec?.let { toFrac(it) }
    val astroDuskFrac = enriched.astronomicalDuskEpochSec?.let { toFrac(it) }
    val nowFrac = ((nowEpochSec - windowStart).toFloat() / windowSpan).coerceIn(0f, 1f)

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
                Text("Sun & Moon", style = MaterialTheme.typography.titleMedium, color = contentColor)
                val deltaText = sunMoon.daylightDeltaFromYesterdaySec?.let {
                    " (${TimeFormatHelper.formatDeltaMinutes(it)}/day)"
                }.orEmpty()
                Text(
                    text = "${TimeFormatHelper.formatDurationHoursMinutes(sunMoon.daylightDurationSec)}$deltaText",
                    style = MaterialTheme.typography.labelMedium,
                    color = secondaryContentColor,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 24-hour Solar Arc with Golden Hour & Twilight / Full-Darkness visual bands
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(104.dp),
            ) {
                val w = size.width
                val h = size.height
                val padH = 8.dp.toPx()
                val plotW = (w - padH * 2f).coerceAtLeast(1f)
                val horizonY = h * 0.62f
                val aboveAmp = h * 0.50f
                val belowAmp = h * 0.30f

                // Map normalized fraction t in [0..1] to cosine-like altitude wave passing through horizonY at sunrise/sunset
                val halfDayFrac = ((sunsetFrac - sunriseFrac) * 0.5f).coerceIn(0.08f, 0.48f)
                val cosHalfDay = cos(halfDayFrac * 2.0 * PI).toFloat()

                fun xAt(f: Float): Float = padH + f * plotW
                fun yAt(f: Float): Float {
                    // cos(0)=1 at noon (f=0.5), cos(±π)=-1 at midnight (f=0,1)
                    val c = cos((f - 0.5f) * 2.0 * PI).toFloat()
                    return if (c >= cosHalfDay) {
                        val norm = ((c - cosHalfDay) / (1f - cosHalfDay).coerceAtLeast(0.05f)).coerceIn(0f, 1f)
                        horizonY - (norm * aboveAmp)
                    } else {
                        val norm = ((cosHalfDay - c) / (cosHalfDay + 1f).coerceAtLeast(0.05f)).coerceIn(0f, 1f)
                        horizonY + (norm * belowAmp)
                    }
                }

                // 1. Subtle golden-hour glow bands (morning & evening)
                if (morningGoldenFrac != null && morningGoldenFrac > sunriseFrac) {
                    val x0 = xAt(sunriseFrac)
                    val x1 = xAt(morningGoldenFrac)
                    drawRect(
                        color = Color(0x36FFA726),
                        topLeft = Offset(x0, 0f),
                        size = Size((x1 - x0).coerceAtLeast(2f), horizonY),
                    )
                }
                if (eveningGoldenFrac != null && sunsetFrac > eveningGoldenFrac) {
                    val x0 = xAt(eveningGoldenFrac)
                    val x1 = xAt(sunsetFrac)
                    drawRect(
                        color = Color(0x40FF9800),
                        topLeft = Offset(x0, 0f),
                        size = Size((x1 - x0).coerceAtLeast(2f), horizonY),
                    )
                }

                // 2. Twilight vs Full-Darkness shading below horizon
                drawRect(
                    color = Color(0x283B5284),
                    topLeft = Offset(padH, horizonY),
                    size = Size(plotW, h - horizonY),
                )
                if (astroDawnFrac != null && astroDawnFrac > 0f) {
                    drawRect(
                        color = Color(0x450B1020),
                        topLeft = Offset(padH, horizonY),
                        size = Size((xAt(astroDawnFrac) - padH).coerceAtLeast(0f), h - horizonY),
                    )
                }
                if (astroDuskFrac != null && astroDuskFrac < 1f) {
                    val duskX = xAt(astroDuskFrac)
                    drawRect(
                        color = Color(0x450B1020),
                        topLeft = Offset(duskX, horizonY),
                        size = Size((padH + plotW - duskX).coerceAtLeast(0f), h - horizonY),
                    )
                }

                // 3. Horizon line
                drawLine(
                    color = contentColor.copy(alpha = 0.28f),
                    start = Offset(padH, horizonY),
                    end = Offset(padH + plotW, horizonY),
                    strokeWidth = 2f,
                )

                // 4. Color-segmented 24h solar elevation curve
                val steps = 72
                for (i in 1..steps) {
                    val f0 = (i - 1).toFloat() / steps
                    val f1 = i.toFloat() / steps
                    val midF = (f0 + f1) * 0.5f
                    val segColor = when {
                        (morningGoldenFrac != null && midF in sunriseFrac..morningGoldenFrac) ||
                            (eveningGoldenFrac != null && midF in eveningGoldenFrac..sunsetFrac) -> Color(0xFFFF9800)
                        midF in sunriseFrac..sunsetFrac -> Color(0xFFFFD54F)
                        (astroDawnFrac != null && midF < astroDawnFrac) ||
                            (astroDuskFrac != null && midF > astroDuskFrac) -> Color(0xFF5C6BC0).copy(alpha = 0.55f)
                        else -> Color(0xFF7986CB).copy(alpha = 0.85f)
                    }
                    drawLine(
                        color = segColor,
                        start = Offset(xAt(f0), yAt(f0)),
                        end = Offset(xAt(f1), yAt(f1)),
                        strokeWidth = 4.2f,
                        cap = StrokeCap.Round,
                    )
                }

                // 5. Key event ticks on the curve (evening golden hour start & full dark)
                eveningGoldenFrac?.let { gf ->
                    drawCircle(color = Color(0xFFFF9800), radius = 4.5f, center = Offset(xAt(gf), yAt(gf)))
                }
                astroDuskFrac?.let { df ->
                    drawCircle(color = Color(0xFF7986CB), radius = 4.5f, center = Offset(xAt(df), yAt(df)))
                }

                // 6. Current sun position marker (works both day & night!)
                val sunX = xAt(nowFrac)
                val sunY = yAt(nowFrac)
                val isAboveHorizon = nowFrac in sunriseFrac..sunsetFrac
                val markerColor = if (isAboveHorizon) Color(0xFFFFD54F) else Color(0xFF9FA8DA)
                drawCircle(color = markerColor.copy(alpha = 0.35f), radius = 14f, center = Offset(sunX, sunY))
                drawCircle(color = markerColor, radius = 6.5f, center = Offset(sunX, sunY))
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Primary solar milestones: Sunrise • Solar Noon • Sunset
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Sunrise", style = MaterialTheme.typography.labelSmall, color = secondaryContentColor)
                    Text(
                        text = TimeFormatHelper.formatTime(enriched.sunriseEpochSec, timezoneId, use24Hour, locale),
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor,
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Solar Noon", style = MaterialTheme.typography.labelSmall, color = secondaryContentColor)
                    Text(
                        text = TimeFormatHelper.formatTime(enriched.solarNoonEpochSec, timezoneId, use24Hour, locale),
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    Text("Sunset", style = MaterialTheme.typography.labelSmall, color = secondaryContentColor)
                    Text(
                        text = TimeFormatHelper.formatTime(enriched.sunsetEpochSec, timezoneId, use24Hour, locale),
                        style = MaterialTheme.typography.labelLarge,
                        color = contentColor,
                    )
                }
            }

            // Golden Hour & Fully Dark (Astronomical Dusk) strip
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = contentColor.copy(alpha = 0.08f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Canvas(modifier = Modifier.size(8.dp)) {
                            drawCircle(color = Color(0xFFFF9800))
                        }
                        Column {
                            Text("Golden Hour", style = MaterialTheme.typography.labelSmall, color = secondaryContentColor)
                            val goldenText = enriched.eveningGoldenHourStartEpochSec?.let { start ->
                                "${TimeFormatHelper.formatTime(start, timezoneId, use24Hour, locale)} – ${
                                    TimeFormatHelper.formatTime(enriched.sunsetEpochSec, timezoneId, use24Hour, locale)
                                }"
                            } ?: if (enriched.morningGoldenHourEndEpochSec == null) {
                                "All daylight"
                            } else {
                                "--"
                            }
                            Text(
                                text = goldenText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = contentColor,
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Canvas(modifier = Modifier.size(8.dp)) {
                            drawCircle(color = Color(0xFF7986CB))
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("Fully Dark", style = MaterialTheme.typography.labelSmall, color = secondaryContentColor)
                            val darkText = enriched.astronomicalDuskEpochSec?.let { dusk ->
                                TimeFormatHelper.formatTime(dusk, timezoneId, use24Hour, locale)
                            } ?: if (enriched.civilDuskEpochSec != null) {
                                "Twilight all night"
                            } else {
                                "--"
                            }
                            Text(
                                text = darkText,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Medium,
                                color = contentColor,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            HorizontalDivider(color = contentColor.copy(alpha = 0.12f))
            Spacer(modifier = Modifier.height(12.dp))

            // Moon phase, moonrise & next Full/New Moon date
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MoonPhaseDisc(
                    phaseFraction = enriched.moonPhaseFraction,
                    modifier = Modifier.size(38.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    Text(
                        text = "${enriched.moonPhaseName} • ${enriched.moonIlluminationPercent.roundToInt()}%",
                        style = MaterialTheme.typography.titleSmall,
                        color = contentColor,
                    )
                    val riseSetParts = buildList {
                        enriched.moonriseEpochSec?.let {
                            add("Moonrise ${TimeFormatHelper.formatTime(it, timezoneId, use24Hour, locale)}")
                        }
                        enriched.moonsetEpochSec?.let {
                            add("Set ${TimeFormatHelper.formatTime(it, timezoneId, use24Hour, locale)}")
                        }
                    }
                    if (riseSetParts.isNotEmpty()) {
                        Text(
                            text = riseSetParts.joinToString("  •  "),
                            style = MaterialTheme.typography.bodySmall,
                            color = secondaryContentColor,
                        )
                    }
                    val nextName = enriched.nextMajorMoonPhaseName
                    val nextEpoch = enriched.nextMajorMoonPhaseEpochSec
                    if ((nextName != null) && (nextEpoch != null)) {
                        Text(
                            text = "Next $nextName: ${TimeFormatHelper.formatDateShortFromEpoch(nextEpoch, timezoneId, locale)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = contentColor.copy(alpha = 0.90f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MoonPhaseDisc(
    phaseFraction: Double,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val r = size.minDimension * 0.48f
        val center = Offset(size.width / 2f, size.height / 2f)
        val darkMoon = Color(0xFF2B3548)
        val litMoon = Color(0xFFE6EEFF)

        drawCircle(color = darkMoon, radius = r, center = center)

        // Draw illuminated lunar geometry
        val f = ((phaseFraction % 1.0) + 1.0) % 1.0
        val waxing = f < 0.5
        val terminatorScale = cos(2.0 * PI * f).toFloat() // +1 new, 0 quarter, -1 full

        // Lit semicircle on right (waxing) or left (waning)
        drawArc(
            color = litMoon,
            startAngle = if (waxing) -90f else 90f,
            sweepAngle = 180f,
            useCenter = true,
            topLeft = Offset(center.x - r, center.y - r),
            size = Size(r * 2f, r * 2f),
        )
        // Terminator ellipse carving/filling based on phase
        val ellipseRx = abs(terminatorScale) * r
        val ellipseColor = if (terminatorScale >= 0f) darkMoon else litMoon
        drawOval(
            color = ellipseColor,
            topLeft = Offset(center.x - ellipseRx, center.y - r),
            size = Size(ellipseRx * 2f, r * 2f),
        )
    }
}
