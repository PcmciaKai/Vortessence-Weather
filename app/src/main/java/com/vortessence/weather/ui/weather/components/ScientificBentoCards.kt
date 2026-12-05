package com.vortessence.weather.ui.weather.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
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

                        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                            val singleRow = (extras.size <= 5) && (maxWidth >= 310.dp)
                            if (singleRow) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    extras.forEach { (k, v) ->
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                        ) {
                                            Text(
                                                text = k,
                                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                                color = secondaryContentColor,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                            Text(
                                                text = v,
                                                style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                                                fontWeight = FontWeight.Medium,
                                                color = contentColor,
                                                maxLines = 1,
                                                softWrap = false,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            } else {
                                val columnsPerRow = when {
                                    extras.size <= 3 -> extras.size.coerceAtLeast(1)
                                    extras.size == 4 -> 2
                                    else -> 3
                                }
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    extras.chunked(columnsPerRow).forEach { rowItems ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceEvenly,
                                        ) {
                                            rowItems.forEach { (k, v) ->
                                                Column(
                                                    modifier = Modifier.weight(1f),
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                ) {
                                                    Text(
                                                        text = k,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = secondaryContentColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                    Text(
                                                        text = v,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Medium,
                                                        color = contentColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }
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
                        .height(104.dp),
                )
                HourlyAqiTimeAxis(
                    points = visibleHourly,
                    anchorIndices = anchorIndices,
                    selectedIndex = clampedIndex,
                    timezoneId = timezoneId,
                    use24Hour = use24Hour,
                    locale = locale,
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    onSelectIndex = selectAqiIndex,
                )
            }

            // Pollutant breakdown chips (µg/m³) — dynamically follow the selected hour on the chart
            val hourlyPollutantsByEpoch = remember(airQuality.hourlyPollutants) {
                airQuality.hourlyPollutants.associateBy { it.epochSec }
            }
            val activePollutants = if ((selectedPoint != null) && (clampedIndex > 0)) {
                hourlyPollutantsByEpoch[selectedPoint.epochSec]
            } else {
                null
            }
            val dispPm25 = if (activePollutants != null) activePollutants.pm25 else airQuality.pm25
            val dispPm10 = if (activePollutants != null) activePollutants.pm10 else airQuality.pm10
            val dispOzone = if (activePollutants != null) activePollutants.ozone else airQuality.ozone
            val dispNo2 = if (activePollutants != null) activePollutants.nitrogenDioxide else airQuality.nitrogenDioxide
            val dispSo2 = if (activePollutants != null) activePollutants.sulphurDioxide else airQuality.sulphurDioxide
            val dispCo = if (activePollutants != null) activePollutants.carbonMonoxide else airQuality.carbonMonoxide

            val pollutants = listOfNotNull(
                dispPm25?.let { "PM2.5" to String.format(locale, "%.1f", it) },
                dispPm10?.let { "PM10" to String.format(locale, "%.1f", it) },
                dispOzone?.let { "O₃" to String.format(locale, "%.0f", it) },
                dispNo2?.let { "NO₂" to String.format(locale, "%.0f", it) },
                dispSo2?.let { "SO₂" to String.format(locale, "%.0f", it) },
                dispCo?.let { "CO" to String.format(locale, "%.0f", it) },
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
private fun HourlyAqiTimeAxis(
    points: List<TimestampValue>,
    anchorIndices: List<Int>,
    selectedIndex: Int,
    timezoneId: String,
    use24Hour: Boolean,
    locale: java.util.Locale,
    contentColor: Color,
    secondaryContentColor: Color,
    onSelectIndex: (Int) -> Unit,
) {
    val count = points.size
    val density = LocalDensity.current
    val padPx = with(density) { 18.dp.toPx() }
    val slotWidth = 38.dp
    val slotWidthPx = with(density) { slotWidth.toPx() }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp),
    ) {
        val totalW = with(density) { maxWidth.toPx() }
        val chartW = (totalW - (padPx * 2f)).coerceAtLeast(1f)
        anchorIndices.forEach { idx ->
            val pt = points[idx]
            val frac = if (count <= 1) 0.5f else idx.toFloat() / (count - 1).toFloat()
            val cx = padPx + (frac * chartW)
            val leftPx = (cx - slotWidthPx * 0.5f).coerceIn(0f, (totalW - slotWidthPx).coerceAtLeast(0f))
            val isSelected = idx == selectedIndex
            Text(
                text = if (idx == 0) "Now" else TimeFormatHelper.formatHourShort(pt.epochSec, timezoneId, use24Hour, locale),
                style = MaterialTheme.typography.labelSmall,
                color = if (isSelected) contentColor else secondaryContentColor,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
                modifier = Modifier
                    .offset { IntOffset(leftPx.roundToInt(), 0) }
                    .width(slotWidth)
                    .clickable { onSelectIndex(idx) },
            )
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
        val padBottom = 4.dp.toPx()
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

private enum class SolarPhaseBand(val bandColor: Color, val barColor: Color) {
    NIGHT(bandColor = Color(0x28081430), barColor = Color(0xFF0E2248)),
    BLUE_HOUR(bandColor = Color(0x361976D2), barColor = Color(0xFF1976D2)),
    GOLDEN_HOUR(bandColor = Color(0x38FB8C00), barColor = Color(0xFFF57C00)),
    DAYLIGHT(bandColor = Color(0x24FFE082), barColor = Color(0xFFFFD54F)),
}

private data class SolarPhaseSegment(
    val startFrac: Float,
    val endFrac: Float,
    val phase: SolarPhaseBand,
)

private fun buildSolarPhaseSegments(
    nauticalDawnFrac: Float?,
    civilDawnFrac: Float?,
    morningGoldenEndFrac: Float?,
    eveningGoldenStartFrac: Float?,
    civilDuskFrac: Float?,
    nauticalDuskFrac: Float?,
    minAltDeg: Float,
    peakAltDeg: Float,
): List<SolarPhaseSegment> {
    val segments = mutableListOf<SolarPhaseSegment>()
    fun addSeg(start: Float, end: Float, phase: SolarPhaseBand) {
        val s = start.coerceIn(0f, 1f)
        val e = end.coerceIn(0f, 1f)
        if (e > s + 0.001f) segments.add(SolarPhaseSegment(s, e, phase))
    }

    val cDawn = civilDawnFrac ?: if (minAltDeg >= -6f) 0f else 0.5f
    val cDusk = civilDuskFrac ?: if (minAltDeg >= -6f) 1f else 0.5f
    val nDawn = nauticalDawnFrac ?: if (minAltDeg >= -12f) 0f else cDawn
    val nDusk = nauticalDuskFrac ?: if (minAltDeg >= -12f) 1f else cDusk

    // Morning Night -> Morning Blue Hour
    addSeg(0f, nDawn, SolarPhaseBand.NIGHT)
    addSeg(nDawn, cDawn, SolarPhaseBand.BLUE_HOUR)

    // Golden Hour -> Daylight -> Golden Hour
    if ((morningGoldenEndFrac != null) && (eveningGoldenStartFrac != null) && (eveningGoldenStartFrac > morningGoldenEndFrac)) {
        addSeg(cDawn, morningGoldenEndFrac, SolarPhaseBand.GOLDEN_HOUR)
        addSeg(morningGoldenEndFrac, eveningGoldenStartFrac, SolarPhaseBand.DAYLIGHT)
        addSeg(eveningGoldenStartFrac, cDusk, SolarPhaseBand.GOLDEN_HOUR)
    } else if (peakAltDeg >= 6f) {
        addSeg(cDawn, cDusk, SolarPhaseBand.DAYLIGHT)
    } else {
        addSeg(cDawn, cDusk, SolarPhaseBand.GOLDEN_HOUR)
    }

    // Evening Blue Hour -> Evening Night
    addSeg(cDusk, nDusk, SolarPhaseBand.BLUE_HOUR)
    addSeg(nDusk, 1f, SolarPhaseBand.NIGHT)
    return segments
}

/**
 * Sun, Twilight (Morning & Evening Blue Hour, Golden Hour, Full Darkness), and Moon panel.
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
    val textMeasurer = rememberTextMeasurer()

    // Transparently enrich any pre-upgrade cached SunMoonData so Morning & Evening Blue/Golden
    // Hours, Full Darkness, Moonrise, and Next Full/New Moon appear immediately.
    val enriched = remember(sunMoon, latitude, longitude, nowEpochSec, timezoneId) {
        if ((sunMoon.civilDawnEpochSec != null) && (sunMoon.nauticalDuskEpochSec != null) && (sunMoon.nextMajorMoonPhaseName != null)) {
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
    val windowSpanSec = 24 * 3600L
    val windowSpanF = windowSpanSec.toFloat()

    fun toFrac(epochSec: Long): Float = ((epochSec - windowStart).toFloat() / windowSpanF).coerceIn(0f, 1f)

    val sunriseFrac = toFrac(enriched.sunriseEpochSec)
    val sunsetFrac = toFrac(enriched.sunsetEpochSec)
    val nauticalDawnFrac = enriched.nauticalDawnEpochSec?.let(::toFrac)
    val civilDawnFrac = enriched.civilDawnEpochSec?.let(::toFrac)
    val morningGoldenEndFrac = enriched.morningGoldenHourEndEpochSec?.let(::toFrac)
    val eveningGoldenStartFrac = enriched.eveningGoldenHourStartEpochSec?.let(::toFrac)
    val civilDuskFrac = enriched.civilDuskEpochSec?.let(::toFrac)
    val nauticalDuskFrac = enriched.nauticalDuskEpochSec?.let(::toFrac)
    val nowFrac = ((nowEpochSec - windowStart).toFloat() / windowSpanF).coerceIn(0f, 1f)

    // Pre-sample real 24h solar elevation curve (97 samples = every 15 min) outside the draw phase
    val hasCoords = latitude.isFinite() && longitude.isFinite()
    val altitudeSamples = remember(windowStart, latitude, longitude, sunriseFrac, sunsetFrac, hasCoords) {
        val sampleCount = 96
        FloatArray(sampleCount + 1) { i ->
            if (hasCoords) {
                val epoch = windowStart + (windowSpanSec * i) / sampleCount
                MeteorologyMath.solarAltitudeDeg(epoch, latitude, longitude).toFloat()
            } else {
                val f = i.toFloat() / sampleCount.toFloat()
                val halfDay = ((sunsetFrac - sunriseFrac) * 0.5f).coerceIn(0.08f, 0.48f)
                val cosHalf = cos(halfDay * 2.0 * PI).toFloat()
                val c = cos((f - 0.5f) * 2.0 * PI).toFloat()
                if (c >= cosHalf) {
                    ((c - cosHalf) / (1f - cosHalf).coerceAtLeast(0.05f)) * 45f
                } else {
                    -((cosHalf - c) / (cosHalf + 1f).coerceAtLeast(0.05f)) * 18f
                }
            }
        }
    }
    val peakAltDeg = remember(altitudeSamples) { (altitudeSamples.maxOrNull() ?: 30f).coerceAtLeast(10f) }
    val minAltDeg = remember(altitudeSamples) { altitudeSamples.minOrNull() ?: -18f }
    val nowAltDeg = remember(nowEpochSec, latitude, longitude, hasCoords, altitudeSamples, nowFrac) {
        if (hasCoords) {
            MeteorologyMath.solarAltitudeDeg(nowEpochSec, latitude, longitude).toFloat()
        } else {
            val idx = (nowFrac * (altitudeSamples.size - 1)).roundToInt().coerceIn(0, altitudeSamples.lastIndex)
            altitudeSamples[idx]
        }
    }

    val phaseSegments = remember(
        nauticalDawnFrac,
        civilDawnFrac,
        morningGoldenEndFrac,
        eveningGoldenStartFrac,
        civilDuskFrac,
        nauticalDuskFrac,
        minAltDeg,
        peakAltDeg,
    ) {
        buildSolarPhaseSegments(
            nauticalDawnFrac = nauticalDawnFrac,
            civilDawnFrac = civilDawnFrac,
            morningGoldenEndFrac = morningGoldenEndFrac,
            eveningGoldenStartFrac = eveningGoldenStartFrac,
            civilDuskFrac = civilDuskFrac,
            nauticalDuskFrac = nauticalDuskFrac,
            minAltDeg = minAltDeg,
            peakAltDeg = peakAltDeg,
        )
    }

    // Dynamic positive Y ceiling for the elevation curve (no Y-axis text labels)
    val yMaxDeg = remember(peakAltDeg) {
        when {
            peakAltDeg > 54f -> 72f
            peakAltDeg > 34f -> 56f
            peakAltDeg > 20f -> 36f
            else -> 24f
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

            Spacer(modifier = Modifier.height(10.dp))

            // Detailed 24-hour Solar Elevation Chart with atmospheric phase bands,
            // color-graded elevation curve, horizon/twilight reference lines, and proportional phase bar.
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp),
            ) {
                val plotLeft = 4.dp.toPx()
                val plotRight = size.width - 4.dp.toPx()
                val plotW = (plotRight - plotLeft).coerceAtLeast(1f)
                val padTop = 10.dp.toPx()
                val barHeight = 8.dp.toPx()
                val barGap = 4.dp.toPx()
                val axisBottomY = size.height - barHeight - barGap - 2.dp.toPx()
                val plotH = (axisBottomY - padTop).coerceAtLeast(1f)
                // Upper 62% spans [0°..yMaxDeg]; lower 38% expands twilight [0°..-18°] clearly
                val horizonY = padTop + plotH * 0.62f

                fun xAt(f: Float): Float = plotLeft + f.coerceIn(0f, 1f) * plotW
                fun yAtDeg(altDeg: Float): Float = if (altDeg >= 0f) {
                    val norm = (altDeg / yMaxDeg).coerceIn(0f, 1f)
                    horizonY - norm * (horizonY - padTop)
                } else {
                    val norm = ((-altDeg) / 18f).coerceIn(0f, 1f)
                    horizonY + norm * (axisBottomY - horizonY)
                }

                // 1. Soft vertical atmospheric phase columns behind the curve
                for (seg in phaseSegments) {
                    val x0 = xAt(seg.startFrac)
                    val x1 = xAt(seg.endFrac)
                    drawRect(
                        color = seg.phase.bandColor,
                        topLeft = Offset(x0, padTop),
                        size = Size((x1 - x0).coerceAtLeast(1f), axisBottomY - padTop),
                    )
                }

                // 2. Subtle horizontal horizon (0°) and twilight (-6°, -12°, -18°) reference lines
                val dashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))
                fun drawAltitudeGuide(deg: Float, dashed: Boolean, strong: Boolean = false) {
                    val y = yAtDeg(deg)
                    drawLine(
                        color = contentColor.copy(alpha = if (strong) 0.42f else 0.16f),
                        start = Offset(plotLeft, y),
                        end = Offset(plotRight, y),
                        strokeWidth = if (strong) 1.8f else 1.1f,
                        pathEffect = if (dashed) dashEffect else null,
                    )
                }

                drawAltitudeGuide(0f, dashed = false, strong = true)
                drawAltitudeGuide(-6f, dashed = true)
                drawAltitudeGuide(-12f, dashed = true)
                drawAltitudeGuide(-18f, dashed = false)

                // 3. Soft fill under the solar curve (warm golden above horizon, twilight blue below -6°)
                val sampleCount = altitudeSamples.size - 1
                if (sampleCount >= 2) {
                    val dayFillPath = Path().apply {
                        moveTo(xAt(sunriseFrac), horizonY)
                        for (i in 0..sampleCount) {
                            val f = i.toFloat() / sampleCount.toFloat()
                            if (f in sunriseFrac..sunsetFrac) {
                                lineTo(xAt(f), yAtDeg(altitudeSamples[i].coerceAtLeast(0f)))
                            }
                        }
                        lineTo(xAt(sunsetFrac), horizonY)
                        close()
                    }
                    drawPath(
                        path = dayFillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(Color(0x36FFD54F), Color(0x06FFA726)),
                            startY = padTop,
                            endY = horizonY,
                        ),
                    )

                    // 4. Multi-colored real solar elevation curve
                    for (i in 1..sampleCount) {
                        val f0 = (i - 1).toFloat() / sampleCount.toFloat()
                        val f1 = i.toFloat() / sampleCount.toFloat()
                        val a0 = altitudeSamples[i - 1]
                        val a1 = altitudeSamples[i]
                        val midAlt = (a0 + a1) * 0.5f
                        val segColor = when {
                            midAlt >= 6f -> Color(0xFFFFD54F)
                            midAlt >= 0f -> Color(0xFFFFA726)
                            midAlt >= -6f -> Color(0xFFFF7043)
                            midAlt >= -12f -> Color(0xFF42A5F5)
                            else -> Color(0xFF3949AB)
                        }
                        drawLine(
                            color = segColor,
                            start = Offset(xAt(f0), yAtDeg(a0)),
                            end = Offset(xAt(f1), yAtDeg(a1)),
                            strokeWidth = 4.2f,
                            cap = StrokeCap.Round,
                        )
                    }
                }

                // 5. Key astronomical markers & subtle in-graph labels (Sunrise, Solar noon, Sunset)
                val markerLabelStyle = TextStyle(
                    color = contentColor.copy(alpha = 0.88f),
                    fontSize = 9.sp,
                    fontWeight = FontWeight.Medium,
                )

                val sunriseX = xAt(sunriseFrac)
                val sunsetX = xAt(sunsetFrac)
                val noonX = xAt(0.5f)
                val noonY = yAtDeg(peakAltDeg)

                // Solar noon marker + peak altitude label
                drawCircle(color = Color(0x45FFD54F), radius = 10f, center = Offset(noonX, noonY))
                drawCircle(color = Color(0xFFFFD54F), radius = 5f, center = Offset(noonX, noonY))
                val noonText = textMeasurer.measure("Noon ${peakAltDeg.roundToInt()}°", markerLabelStyle)
                val noonLabelY = (noonY + 7.dp.toPx()).coerceAtMost(horizonY - noonText.size.height - 2.dp.toPx())
                drawText(
                    noonText,
                    topLeft = Offset(
                        (noonX - noonText.size.width * 0.5f).coerceIn(plotLeft + 2f, (plotRight - noonText.size.width - 2f).coerceAtLeast(plotLeft)),
                        noonLabelY.coerceAtLeast(padTop),
                    ),
                )

                // Sunrise & Sunset markers on horizon
                drawCircle(color = Color(0x40FFA726), radius = 9f, center = Offset(sunriseX, horizonY))
                drawCircle(color = Color(0xFFFFA726), radius = 4.5f, center = Offset(sunriseX, horizonY))
                drawCircle(color = Color(0x40FF7043), radius = 9f, center = Offset(sunsetX, horizonY))
                drawCircle(color = Color(0xFFFF7043), radius = 4.5f, center = Offset(sunsetX, horizonY))

                if ((sunsetX - sunriseX) >= 72.dp.toPx()) {
                    val srText = textMeasurer.measure("Sunrise", markerLabelStyle)
                    drawText(
                        srText,
                        topLeft = Offset(
                            (sunriseX - srText.size.width * 0.5f).coerceIn(plotLeft + 2f, (plotRight - srText.size.width - 2f).coerceAtLeast(plotLeft)),
                            (horizonY + 6.dp.toPx()).coerceAtMost(axisBottomY - srText.size.height),
                        ),
                    )
                    val ssText = textMeasurer.measure("Sunset", markerLabelStyle)
                    drawText(
                        ssText,
                        topLeft = Offset(
                            (sunsetX - ssText.size.width * 0.5f).coerceIn(plotLeft + 2f, (plotRight - ssText.size.width - 2f).coerceAtLeast(plotLeft)),
                            (horizonY + 6.dp.toPx()).coerceAtMost(axisBottomY - ssText.size.height),
                        ),
                    )
                }

                // 6. Live current sun position marker (ringed so it stands out from Sunrise/Noon/Sunset)
                val curX = xAt(nowFrac)
                val curY = yAtDeg(nowAltDeg)
                val curColor = when {
                    nowAltDeg >= 6f -> Color(0xFFFFE082)
                    nowAltDeg >= -6f -> Color(0xFFFF9800)
                    nowAltDeg >= -12f -> Color(0xFF42A5F5)
                    else -> Color(0xFF9FA8DA)
                }
                drawCircle(color = curColor.copy(alpha = 0.32f), radius = 13f, center = Offset(curX, curY))
                drawCircle(color = Color.White, radius = 6.5f, center = Offset(curX, curY))
                drawCircle(color = curColor, radius = 4.5f, center = Offset(curX, curY))

                // 7. Proportional phase bar aligned directly below the plot area (cleanly pill-clipped)
                val barTop = axisBottomY + barGap
                val barRadius = CornerRadius(barHeight / 2f, barHeight / 2f)
                val barClipPath = Path().apply {
                    addRoundRect(
                        RoundRect(
                            left = plotLeft,
                            top = barTop,
                            right = plotRight,
                            bottom = barTop + barHeight,
                            cornerRadius = barRadius,
                        ),
                    )
                }
                clipPath(barClipPath) {
                    drawRect(
                        color = SolarPhaseBand.NIGHT.barColor,
                        topLeft = Offset(plotLeft, barTop),
                        size = Size(plotW, barHeight),
                    )
                    for (seg in phaseSegments) {
                        val sx0 = xAt(seg.startFrac)
                        val sx1 = xAt(seg.endFrac)
                        val sw = (sx1 - sx0).coerceAtLeast(1f)
                        drawRect(
                            color = seg.phase.barColor,
                            topLeft = Offset(sx0, barTop),
                            size = Size(sw, barHeight),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Compact inline legend explaining the phase colors and elevation thresholds
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                SolarPhaseLegendChip("Night", SolarPhaseBand.NIGHT.barColor, secondaryContentColor)
                SolarPhaseLegendChip("Blue -12°..-6°", SolarPhaseBand.BLUE_HOUR.barColor, secondaryContentColor)
                SolarPhaseLegendChip("Golden -6°..+6°", SolarPhaseBand.GOLDEN_HOUR.barColor, secondaryContentColor)
                SolarPhaseLegendChip("Day >6°", SolarPhaseBand.DAYLIGHT.barColor, secondaryContentColor)
            }

            Spacer(modifier = Modifier.height(12.dp))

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

            // Morning & Evening Blue Hour, Golden Hour, and Full Darkness table
            Spacer(modifier = Modifier.height(10.dp))
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = contentColor.copy(alpha = 0.08f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.weight(0.92f))
                        Text(
                            text = "Morning",
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryContentColor,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.weight(1.04f),
                        )
                        Text(
                            text = "Evening",
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryContentColor,
                            textAlign = TextAlign.End,
                            modifier = Modifier.weight(1.04f),
                        )
                    }

                    val fmtTime: (Long) -> String = { epoch ->
                        TimeFormatHelper.formatTime(epoch, timezoneId, use24Hour, locale)
                    }

                    // Blue Hour (-12° to -6° morning, -6° to -12° evening)
                    val morningBlueText = when {
                        (enriched.nauticalDawnEpochSec != null) && (enriched.civilDawnEpochSec != null) ->
                            "${fmtTime(enriched.nauticalDawnEpochSec)}–${fmtTime(enriched.civilDawnEpochSec)}"
                        enriched.civilDawnEpochSec != null ->
                            "until ${fmtTime(enriched.civilDawnEpochSec)}"
                        else -> "--"
                    }
                    val eveningBlueText = when {
                        (enriched.civilDuskEpochSec != null) && (enriched.nauticalDuskEpochSec != null) ->
                            "${fmtTime(enriched.civilDuskEpochSec)}–${fmtTime(enriched.nauticalDuskEpochSec)}"
                        enriched.civilDuskEpochSec != null ->
                            "from ${fmtTime(enriched.civilDuskEpochSec)}"
                        else -> "--"
                    }
                    TwilightDetailRow(
                        label = "Blue Hour",
                        dotColor = SolarPhaseBand.BLUE_HOUR.barColor,
                        morningValue = morningBlueText,
                        eveningValue = eveningBlueText,
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                    )

                    // Golden Hour (-6° to +6° morning, +6° to -6° evening)
                    val morningGoldenText = when {
                        (enriched.civilDawnEpochSec != null) && (enriched.morningGoldenHourEndEpochSec != null) ->
                            "${fmtTime(enriched.civilDawnEpochSec)}–${fmtTime(enriched.morningGoldenHourEndEpochSec)}"
                        (enriched.civilDawnEpochSec != null) && (enriched.civilDuskEpochSec != null) ->
                            "All daylight"
                        else -> "--"
                    }
                    val eveningGoldenText = when {
                        (enriched.eveningGoldenHourStartEpochSec != null) && (enriched.civilDuskEpochSec != null) ->
                            "${fmtTime(enriched.eveningGoldenHourStartEpochSec)}–${fmtTime(enriched.civilDuskEpochSec)}"
                        (enriched.civilDawnEpochSec != null) && (enriched.civilDuskEpochSec != null) ->
                            "All daylight"
                        else -> "--"
                    }
                    TwilightDetailRow(
                        label = "Golden Hour",
                        dotColor = SolarPhaseBand.GOLDEN_HOUR.barColor,
                        morningValue = morningGoldenText,
                        eveningValue = eveningGoldenText,
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                    )

                    // Full Darkness (-18° astronomical dawn / dusk)
                    val morningDarkText = enriched.astronomicalDawnEpochSec?.let { "until ${fmtTime(it)}" }
                        ?: if (enriched.civilDawnEpochSec != null) "Twilight" else "--"
                    val eveningDarkText = enriched.astronomicalDuskEpochSec?.let { "from ${fmtTime(it)}" }
                        ?: if (enriched.civilDuskEpochSec != null) "Twilight" else "--"
                    TwilightDetailRow(
                        label = "Full Dark",
                        dotColor = Color(0xFF7986CB),
                        morningValue = morningDarkText,
                        eveningValue = eveningDarkText,
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                    )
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
private fun SolarPhaseLegendChip(
    label: String,
    color: Color,
    textColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Canvas(modifier = Modifier.size(7.dp)) {
            drawCircle(color = color)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun TwilightDetailRow(
    label: String,
    dotColor: Color,
    morningValue: String,
    eveningValue: String,
    contentColor: Color,
    secondaryContentColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(0.92f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Canvas(modifier = Modifier.size(7.dp)) {
                drawCircle(color = dotColor)
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = secondaryContentColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = morningValue,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.04f),
        )
        Text(
            text = eveningValue,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.04f),
        )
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
