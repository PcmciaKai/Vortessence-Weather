package com.vortessence.weather.ui.weather.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Grid
import androidx.compose.foundation.layout.GridTrackSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vortessence.weather.core.model.AirQualityData
import com.vortessence.weather.core.model.AqiScale
import com.vortessence.weather.core.model.CurrentWeather
import com.vortessence.weather.core.model.DailyPoint
import com.vortessence.weather.core.model.PressureTrend
import com.vortessence.weather.core.model.SunMoonData
import com.vortessence.weather.core.model.TimestampValue
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.core.model.WarningSeverity
import com.vortessence.weather.core.model.WeatherWarning
import com.vortessence.weather.data.ensemble.WeightedEnsembleCombiner
import com.vortessence.weather.data.science.MeteorologyMath
import com.vortessence.weather.ui.adaptive.handPointer
import com.vortessence.weather.ui.settings.AttributionNotices
import com.vortessence.weather.ui.settings.openExternalUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.time.Duration.Companion.minutes

private val AqiScaleBrush = Brush.horizontalGradient(
    listOf(
        Color(0xFF4CAF50),
        Color(0xFFCDDC39),
        Color(0xFFFFC107),
        Color(0xFFFF7043),
        Color(0xFFAB47BC),
    ),
)
private val BentoDashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))

@Composable
fun WeatherWarningsBanner(
    warnings: List<WeatherWarning>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (warnings.isEmpty()) return
    val locale = LocalLocale.current.platformLocale
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val top = warnings.first()
    val (bg, fg) = when (top.severity) {
        WarningSeverity.EXTREME -> Color(0xFFD32F2F) to Color.White
        WarningSeverity.SEVERE -> Color(0xFFE65100) to Color.White
        WarningSeverity.MODERATE -> Color(0xFFFFB300) to Color(0xFF1F1600)
        WarningSeverity.MINOR, WarningSeverity.UNKNOWN -> Color(0xFFFFE082) to Color(0xFF261C00)
    }

    val titleStyle = MaterialTheme.typography.titleMedium.copy(
        fontWeight = FontWeight.SemiBold,
        color = fg,
    )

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
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    val availableWidthPx = with(density) { maxWidth.toPx() }
                    val bannerTitle = remember(warnings, availableWidthPx, titleStyle, locale) {
                        formatAdaptiveWarningBannerTitle(
                            warnings = warnings,
                            availableWidthPx = availableWidthPx,
                            locale = locale,
                            measureWidthPx = { candidate ->
                                textMeasurer.measure(
                                    text = candidate,
                                    style = titleStyle,
                                    maxLines = 1,
                                    softWrap = false,
                                ).size.width.toFloat()
                            },
                        )
                    }
                    Text(
                        text = bannerTitle,
                        style = titleStyle,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = formatWarningSentenceStart(top.headline.ifBlank { top.issuer }, locale),
                    style = MaterialTheme.typography.bodyMedium,
                    color = fg.copy(alpha = 0.88f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal fun formatWarningSentenceStart(raw: String, locale: Locale): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return trimmed
    return trimmed.replaceFirstChar { ch ->
        if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
    }
}

/**
 * Fits as many active warning titles as cleanly fit on one line (grouping duplicate event names),
 * falling back to `(+N more)` only for warnings that do not fit in [availableWidthPx].
 */
internal fun formatAdaptiveWarningBannerTitle(
    warnings: List<WeatherWarning>,
    availableWidthPx: Float,
    locale: Locale,
    measureWidthPx: (String) -> Float,
): String {
    if (warnings.isEmpty()) return ""
    val normalizedTitles = warnings.map { formatWarningSentenceStart(it.title, locale) }
    if (normalizedTitles.size == 1) return normalizedTitles.first()

    // Group identical titles (preserving first-seen order) so overlapping DWD alerts read cleanly
    val groups = LinkedHashMap<String, Pair<String, Int>>()
    for (title in normalizedTitles) {
        val key = title.lowercase(locale)
        val existing = groups[key]
        groups[key] = if (existing == null) title to 1 else existing.first to (existing.second + 1)
    }
    val groupList = groups.values.toList()
    val totalCount = warnings.size

    fun groupLabel(entry: Pair<String, Int>): String =
        if (entry.second > 1) "${entry.first} (×${entry.second})" else entry.first

    // 1. Try showing all warning groups
    val allJoined = groupList.joinToString(" • ") { groupLabel(it) }
    if (measureWidthPx(allJoined) <= availableWidthPx) return allJoined

    // 2. Otherwise include as many leading groups as fit alongside the "(+N more)" suffix
    for (shown in (groupList.size - 1) downTo 2) {
        val shownGroups = groupList.take(shown)
        val shownAlertCount = shownGroups.sumOf { it.second }
        val remaining = totalCount - shownAlertCount
        val candidate = if (remaining > 0) {
            "${shownGroups.joinToString(" • ") { groupLabel(it) }} (+$remaining more)"
        } else {
            shownGroups.joinToString(" • ") { groupLabel(it) }
        }
        if (measureWidthPx(candidate) <= availableWidthPx) return candidate
    }

    // 3. Fallback when only the first warning fits on one line
    return "${normalizedTitles.first()} (+${totalCount - 1} more)"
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
                    val severityLabel = formatWarningSentenceStart(warning.severity.name.lowercase(locale), locale)
                    Text(
                        text = "$severityLabel • ${formatWarningSentenceStart(warning.title, locale)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val timeRange = listOfNotNull(
                        warning.effectiveEpochSec?.let { "Issued ${TimeFormatHelper.formatTime(it, timezoneId, use24Hour, locale)}" },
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

            val hasMeteoAlarm = warnings.any {
                (it.webUrl?.contains("meteoalarm.org", ignoreCase = true) == true) ||
                    it.issuer.contains("MeteoAlarm", ignoreCase = true)
            }
            val hasBrightSkyDwd = warnings.any {
                (it.webUrl?.contains("dwd.de", ignoreCase = true) == true) ||
                    it.issuer.contains("Bright Sky", ignoreCase = true) ||
                    it.issuer.contains("DWD", ignoreCase = true)
            }
            if (hasMeteoAlarm) {
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = AttributionNotices.METEO_ALARM_DISCLAIMER,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = { openExternalUrl(context, AttributionNotices.METEO_ALARM_URL) },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                        modifier = Modifier.handPointer(),
                    ) {
                        Text("Open www.meteoalarm.org", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            if (hasBrightSkyDwd) {
                HorizontalDivider()
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = AttributionNotices.DWD_WARNING_DISCLAIMER,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    TextButton(
                        onClick = { openExternalUrl(context, AttributionNotices.DWD_URL) },
                        contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                        modifier = Modifier.handPointer(),
                    ) {
                        Text("Open www.dwd.de", style = MaterialTheme.typography.labelMedium)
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
    var expanded by rememberSaveable { mutableStateOf(value = false) }

    val hasSecondaryDetails = (current.dewPointC != null) ||
        (current.visibilityMeters != null) ||
        (current.windGustKmh != null) ||
        (current.cloudCoverPercent != null) ||
        (current.windDirectionDeg != null)

    Card(
        modifier = modifier
            .fillMaxWidth()
            .pointerHoverIcon(if (hasSecondaryDetails) PointerIcon.Hand else PointerIcon.Default)
            .clickable(enabled = hasSecondaryDetails) { expanded = !expanded },
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardColor),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Grid(
                config = {
                    val hasBoundedWidth = constraints.hasBoundedWidth
                    val maxWidthDp = if (hasBoundedWidth) constraints.maxWidth.toDp() else 0.dp
                    val cols = if (hasBoundedWidth && (maxWidthDp >= 520.dp)) 4 else 2
                    val rows = if (cols == 4) 1 else 2
                    val gapDp = 12.dp
                    if (hasBoundedWidth) {
                        val colWidth = ((maxWidthDp - gapDp * (cols - 1)) / cols).coerceAtLeast(0.dp)
                        repeat(cols) { column(colWidth) }
                    } else {
                        repeat(cols) { column(GridTrackSize.Auto) }
                    }
                    repeat(rows) { row(GridTrackSize.Auto) }
                    columnGap(gapDp)
                    rowGap(14.dp)
                },
                modifier = Modifier.fillMaxWidth(),
            ) {
                // Humidity (primary focus over dew point)
                CompactMetricCell(
                    label = "Humidity",
                    modifier = Modifier.fillMaxWidth(),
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
                    modifier = Modifier.fillMaxWidth(),
                    secondaryContentColor = secondaryContentColor,
                ) {
                    val uvVal = current.uvIndex?.weightedMean?.takeIf { it.isFinite() }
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
                            text = uvVal?.let { formatUvValue(it, locale) } ?: "--",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = if (uvVal != null) uvTint else contentColor,
                            maxLines = 1,
                        )
                    }
                }

                CompactMetricCell(
                    label = "Wind",
                    modifier = Modifier.fillMaxWidth(),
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
                    modifier = Modifier.fillMaxWidth(),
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

internal fun roundUvTenth(uv: Double): Double {
    if (!uv.isFinite()) return uv
    return BigDecimal.valueOf(uv.coerceAtLeast(0.0))
        .setScale(1, RoundingMode.HALF_UP)
        .toDouble()
}

internal fun formatUvValue(uv: Double, locale: Locale): String =
    String.format(locale, "%.1f", roundUvTenth(uv))

internal fun uvColor(uv: Double?): Color {
    val display = uv?.takeIf { it.isFinite() }?.let(::roundUvTenth) ?: return Color(0xFFB0BEC5)
    return when {
        display < 3.0 -> Color(0xFF66BB6A)   // Low - Green
        display < 6.0 -> Color(0xFFFFD54F)   // Moderate - Yellow
        display < 8.0 -> Color(0xFFFFA726)   // High - Orange
        display < 11.0 -> Color(0xFFEF5350)  // Very High - Red
        else -> Color(0xFFCE93D8)            // Extreme - Purple
    }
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
    use24HourOverride: Boolean? = null,
    localeOverride: Locale? = null,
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
    val aqiSelection = remember(rawHourlySeries, currentAqiValue, nowEpochSec, airQuality.fetchedAtEpochSec) {
        selectVisibleAqiSelection(
            series = rawHourlySeries,
            currentAqiValue = currentAqiValue,
            nowEpochSec = nowEpochSec,
            currentEpochSec = airQuality.fetchedAtEpochSec,
            horizonHours = 24,
        )
    }
    val visibleHourly = aqiSelection.points

    var selectedIndex by rememberSaveable(nowEpochSec, visibleHourly.size, aqiScale) { mutableIntStateOf(0) }
    val clampedIndex = if (visibleHourly.isEmpty()) 0 else selectedIndex.coerceIn(0, visibleHourly.lastIndex)
    val selectedPoint = visibleHourly.getOrNull(clampedIndex)

    val displayedValue = if ((selectedPoint != null) && (clampedIndex > 0)) {
        selectedPoint.value.roundToInt()
    } else {
        currentAqiValue
    }

    val (label, fraction, accentColor) = aqiCategoryInfo(displayedValue, aqiScale)

    val locale = localeOverride ?: LocalLocale.current.platformLocale
    val use24Hour = use24HourOverride ?: run {
        val context = LocalContext.current
        remember(context, units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }
    }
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
                        val resetLabel = if (aqiSelection.firstIsNow) {
                            "Now"
                        } else {
                            TimeFormatHelper.formatHourShort(visibleHourly[0].epochSec, timezoneId, use24Hour, locale)
                        }
                        Surface(
                            onClick = { selectAqiIndex(0) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = resetLabel,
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
                    brush = AqiScaleBrush,
                    cornerRadius = r,
                )
                val outerRadius = minOf(2.5.dp.toPx(), size.height * 0.5f, size.width * 0.5f)
                val innerRadius = outerRadius * (4f / 7f)
                val markerX = if (size.width <= outerRadius * 2f) {
                    size.width * 0.5f
                } else {
                    (fraction.coerceIn(0f, 1f) * size.width).coerceIn(outerRadius, size.width - outerRadius)
                }
                drawCircle(color = Color.White, radius = outerRadius, center = Offset(markerX, size.height / 2f))
                drawCircle(color = Color(0xFF1A1F29), radius = innerRadius, center = Offset(markerX, size.height / 2f))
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
                    firstIsNow = aqiSelection.firstIsNow,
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

internal data class VisibleAqiSelection(
    val points: List<TimestampValue>,
    val firstIsNow: Boolean,
    val firstIsAligned: Boolean,
)

internal fun selectVisibleAqiSelection(
    series: List<TimestampValue>,
    currentAqiValue: Int,
    nowEpochSec: Long,
    currentEpochSec: Long = nowEpochSec,
    horizonHours: Int = 24,
): VisibleAqiSelection {
    val safeHorizon = horizonHours.coerceAtLeast(0)
    if (series.isEmpty() || safeHorizon == 0) {
        return VisibleAqiSelection(emptyList(), firstIsNow = false, firstIsAligned = false)
    }
    val isSorted = (1 until series.size).all { series[it].epochSec >= series[it - 1].epochSec }
    val sorted = if (isSorted) series else series.sortedBy { it.epochSec }
    val phaseSec = WeightedEnsembleCombiner.dominantHourPhaseSec(sorted.asSequence().map { it.epochSec })
    val currentBucket = WeightedEnsembleCombiner.floorToHourPhase(nowEpochSec, phaseSec)
    val upcoming = sorted.filter { it.epochSec >= currentBucket }
    val sliced = if (upcoming.isNotEmpty()) upcoming.take(safeHorizon) else sorted.takeLast(safeHorizon)
    val first = sliced[0]
    val firstIsNow = abs(first.epochSec - nowEpochSec) < 3600L
    val shouldAlign = firstIsNow &&
        (abs(first.epochSec - currentEpochSec) < 3600L) &&
        (abs(nowEpochSec - currentEpochSec) < 3600L)
    if (!shouldAlign) {
        return VisibleAqiSelection(sliced, firstIsNow = firstIsNow, firstIsAligned = false)
    }
    val aligned = buildList(sliced.size) {
        add(first.copy(epochSec = currentEpochSec, value = currentAqiValue.toDouble()))
        for (i in 1 until sliced.size) {
            add(sliced[i])
        }
    }
    return VisibleAqiSelection(aligned, firstIsNow = true, firstIsAligned = true)
}

@Composable
private fun HourlyAqiTimeAxis(
    points: List<TimestampValue>,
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
    val padPx = with(density) { 18.dp.toPx() }
    val slotWidth = 38.dp

    Layout(
        modifier = Modifier
            .fillMaxWidth()
            .height(20.dp),
        content = {
            anchorIndices.forEach { idx ->
                val pt = points[idx]
                val isSelected = idx == selectedIndex
                Text(
                    text = if ((idx == 0) && firstIsNow) "Now" else TimeFormatHelper.formatHourShort(pt.epochSec, timezoneId, use24Hour, locale),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSelected) contentColor else secondaryContentColor,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .width(slotWidth)
                        .clickable { onSelectIndex(idx) },
                )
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
                // Keep chronological left-to-right placement aligned with HourlyAqiChartCanvas under RTL locales.
                placeables[i].place(leftPx.roundToInt(), 0)
            }
        }
    }
}

private class CachedAqiAnchor(
    val idx: Int,
    val cx: Float,
    val cy: Float,
    val dotColor: Color,
    val normalLabel: TextLayoutResult,
    val activeLabel: TextLayoutResult,
    val normalPos: Offset,
    val activePos: Offset,
)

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
    val latestSelectedIndex = rememberUpdatedState(selectedIndex)

    Spacer(
        modifier = modifier
            .pointerHoverIcon(PointerIcon.Crosshair)
            .pointerInput(count, padHPx) {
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
                                val chartW = (size.width - padHPx * 2f).coerceAtLeast(1f)
                                val frac = ((change.position.x - padHPx) / chartW).coerceIn(0f, 1f)
                                latestOnSelect((frac * (count - 1)).roundToInt().coerceIn(0, count - 1))
                            }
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
            }
            .drawWithCache {
                if (count < 2) {
                    return@drawWithCache onDrawBehind {}
                }
                val padTop = 22.dp.toPx()
                val padBottom = 4.dp.toPx()
                val chartW = (size.width - padHPx * 2f).coerceAtLeast(1f)
                val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
                val maxVal = (points.maxOf { it.value }).coerceAtLeast(
                    if (aqiScale == AqiScale.EUROPEAN) 60.0 else 100.0,
                ) * 1.12
                val denom = maxVal.coerceAtLeast(1.0)

                val xCoords = FloatArray(count) { i -> padHPx + (i.toFloat() / (count - 1).toFloat()) * chartW }
                val yCoords = FloatArray(count) { i ->
                    val norm = (points[i].value / denom).coerceIn(0.0, 1.0)
                    padTop + chartH * (1f - norm.toFloat())
                }
                val pointColors = Array(count) { i ->
                    aqiCategoryInfo(points[i].value.roundToInt(), aqiScale).third
                }

                val fillPath = Path().apply {
                    moveTo(xCoords[0], padTop + chartH)
                    for (i in 0 until count) lineTo(xCoords[i], yCoords[i])
                    lineTo(xCoords[count - 1], padTop + chartH)
                    close()
                }

                val labelStyle = TextStyle(color = indicatorColor.copy(alpha = 0.88f), fontSize = 10.sp, fontWeight = FontWeight.Medium)
                val activeStyle = TextStyle(color = indicatorColor, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                val dp6 = 6.dp.toPx()
                val cachedAnchors = anchorIndices.map { idx ->
                    val v = points[idx].value.roundToInt().toString()
                    val cx = xCoords[idx]
                    val cy = yCoords[idx]
                    val normM = textMeasurer.measure(v, labelStyle)
                    val actM = textMeasurer.measure(v, activeStyle)
                    CachedAqiAnchor(
                        idx = idx,
                        cx = cx,
                        cy = cy,
                        dotColor = pointColors[idx],
                        normalLabel = normM,
                        activeLabel = actM,
                        normalPos = Offset(
                            (cx - normM.size.width * 0.5f).coerceIn(2f, (size.width - normM.size.width - 2f).coerceAtLeast(2f)),
                            (cy - normM.size.height - dp6).coerceAtLeast(1f),
                        ),
                        activePos = Offset(
                            (cx - actM.size.width * 0.5f).coerceIn(2f, (size.width - actM.size.width - 2f).coerceAtLeast(2f)),
                            (cy - actM.size.height - dp6).coerceAtLeast(1f),
                        ),
                    )
                }

                // Cache a vertical fill brush per distinct category color present in this series
                val fillBrushByColor = HashMap<Color, Brush>()
                for (c in pointColors) {
                    if (!fillBrushByColor.containsKey(c)) {
                        fillBrushByColor[c] = Brush.verticalGradient(
                            listOf(c.copy(alpha = 0.25f), Color.Transparent),
                            startY = padTop,
                            endY = padTop + chartH,
                        )
                    }
                }
                val cursorLineColor = indicatorColor.copy(alpha = 0.45f)

                onDrawBehind {
                    val activeIdx = latestSelectedIndex.value.coerceIn(0, count - 1)
                    for (step in 0..2) {
                        val y = padTop + chartH * (step / 2f)
                        drawLine(gridColor, Offset(padHPx, y), Offset(padHPx + chartW, y), 1.2f)
                    }

                    val selectedColor = pointColors[activeIdx]
                    fillBrushByColor[selectedColor]?.let { fillBrush ->
                        drawPath(path = fillPath, brush = fillBrush)
                    }

                    // Color-coded segments along the AQI curve
                    for (i in 1 until count) {
                        drawLine(
                            color = pointColors[i],
                            start = Offset(xCoords[i - 1], yCoords[i - 1]),
                            end = Offset(xCoords[i], yCoords[i]),
                            strokeWidth = 4.5f,
                            cap = StrokeCap.Round,
                        )
                    }

                    for (i in cachedAnchors.indices) {
                        val a = cachedAnchors[i]
                        val isSelected = a.idx == activeIdx
                        if (!isSelected) {
                            drawCircle(color = a.dotColor, radius = 4f, center = Offset(a.cx, a.cy))
                            drawText(a.normalLabel, topLeft = a.normalPos)
                        } else {
                            drawText(a.activeLabel, topLeft = a.activePos)
                        }
                    }

                    // Scrub cursor & glowing selected marker
                    val selX = xCoords[activeIdx]
                    val selY = yCoords[activeIdx]
                    drawLine(
                        color = cursorLineColor,
                        start = Offset(selX, padTop),
                        end = Offset(selX, padTop + chartH),
                        strokeWidth = 2f,
                        pathEffect = BentoDashEffect,
                    )
                    val selCenter = Offset(selX, selY)
                    drawCircle(selectedColor.copy(alpha = 0.30f), 12f, selCenter)
                    drawCircle(indicatorColor, 5.5f, selCenter)
                    drawCircle(selectedColor, 3.5f, selCenter)
                }
            },
    )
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

private val SunAngleColor = Color(0xFFFFF0A6)
private val GoldenHourColor = Color(0xFFFF7029)
private val BlueHourColor = Color(0xFF5AA9FF)
private val CivilTwilightColor = Color(0xFF8C96D6)
private val NauticalTwilightColor = Color(0xFF6B7BD4)
private val AstroTwilightColor = Color(0xFF4F64C8)
private val SpringEquinoxColor = Color(0xFF7FD99A)
private val SummerSolsticeColor = Color(0xFFFFCA58)
private val AutumnEquinoxColor = Color(0xFFE88A4B)
private val WinterSolsticeColor = Color(0xFF78C2FF)

/**
 * Reworked Sun & Moon panel featuring:
 * - Today / Tomorrow pill toggle
 * - Live solar elevation & next-milestone countdown
 * - Solar elevation arch over Civil / Nautical / Astronomical twilight bands with Golden & Blue highlights
 * - 4-column primary solar milestones (Sunrise, Solar noon, Sunset, Full dark)
 * - Collapsible detailed Golden/Blue hour (-4°..6° / -4°..-8°), Civil/Nautical/Astro twilight tables, and upcoming equinoxes & solstices (hidden by default)
 * - Moon phase disc, live rise/set status, and 4-column lunar summary (Moonrise, Moonset, Lit, New/Full moon)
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
    tomorrowDaily: DailyPoint? = null,
    dayAfterTomorrowDaily: DailyPoint? = null,
    use24HourOverride: Boolean? = null,
    localeOverride: Locale? = null,
    liveNowEpochSecOverride: Long? = null,
    initialDetailsExpanded: Boolean = false,
) {
    val locale = localeOverride ?: LocalLocale.current.platformLocale
    val use24Hour = use24HourOverride ?: run {
        val context = LocalContext.current
        remember(context, units.timeFormat) { TimeFormatHelper.is24Hour(context, units.timeFormat) }
    }
    val textMeasurer = rememberTextMeasurer()

    var showTomorrow by rememberSaveable { mutableStateOf(value = false) }
    var detailsExpanded by rememberSaveable { mutableStateOf(value = initialDetailsExpanded) }
    var moonDetailsExpanded by rememberSaveable { mutableStateOf(value = false) }

    // Reuse page-level lifecycle-aware clock when provided; otherwise run a local STARTED-scoped clock.
    val liveNowEpochSec: Long = if (liveNowEpochSecOverride != null) {
        liveNowEpochSecOverride
    } else {
        val lifecycleOwner = LocalLifecycleOwner.current
        var localNow by remember(nowEpochSec) {
            mutableLongStateOf(maxOf(Instant.now().epochSecond, nowEpochSec))
        }
        LaunchedEffect(nowEpochSec, lifecycleOwner) {
            lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                localNow = maxOf(Instant.now().epochSecond, nowEpochSec)
                while (true) {
                    delay(1.minutes)
                    localNow = maxOf(Instant.now().epochSecond, nowEpochSec)
                }
            }
        }
        localNow
    }

    // Offload today enrichment + tomorrow ephemeris bisection loops off the Main Thread so scrolling
    // into SunMoonCard never drops frames on lower-end CPUs. Keyed remember() ensures switching
    // cities immediately resets to the new place's SunMoonData with zero stale cross-city flash.
    val needsTodayEnrichment = (sunMoon.morningGoldenHourStartEpochSec == null) ||
        (sunMoon.eveningGoldenHourEndEpochSec == null) ||
        (sunMoon.civilDawnEpochSec == null) ||
        (sunMoon.nextMajorMoonPhaseName == null)
    var todaySunMoon by remember(sunMoon, latitude, longitude, nowEpochSec, timezoneId) {
        mutableStateOf(sunMoon)
    }
    LaunchedEffect(sunMoon, needsTodayEnrichment, latitude, longitude, nowEpochSec, timezoneId) {
        if (!needsTodayEnrichment) return@LaunchedEffect
        todaySunMoon = withContext(Dispatchers.Default) {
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

    val tmrSunrise = tomorrowDaily?.sunriseEpochSec ?: (sunMoon.sunriseEpochSec + 86_400L)
    val tmrSunset = tomorrowDaily?.sunsetEpochSec ?: (sunMoon.sunsetEpochSec + 86_400L)
    val tmrDaylight = tomorrowDaily?.daylightDurationSec ?: (tmrSunset - tmrSunrise)
    val dayAfterDaylight = dayAfterTomorrowDaily?.daylightDurationSec
    var tomorrowSunMoon by remember(tmrSunrise, tmrSunset, tmrDaylight, dayAfterDaylight, latitude, longitude, timezoneId) {
        mutableStateOf<SunMoonData?>(null)
    }
    LaunchedEffect(tmrSunrise, tmrSunset, tmrDaylight, dayAfterDaylight, latitude, longitude, timezoneId) {
        tomorrowSunMoon = withContext(Dispatchers.Default) {
            val tmrRefNow = tmrSunrise + ((tmrSunset - tmrSunrise) / 2L)
            MeteorologyMath.buildSunMoonData(
                nowEpochSec = tmrRefNow,
                sunriseEpochSec = tmrSunrise,
                sunsetEpochSec = tmrSunset,
                daylightDurationSec = tmrDaylight,
                tomorrowDaylightDurationSec = dayAfterDaylight,
                latitude = latitude,
                longitude = longitude,
                timezoneId = timezoneId,
            )
        }
    }

    val activeSunMoon = (if (showTomorrow) tomorrowSunMoon else null) ?: todaySunMoon
    val hasCoords = latitude.isFinite() && longitude.isFinite()
    val southernHemisphere = hasCoords && (latitude < 0.0)
    val seasonalRefDay = remember(liveNowEpochSec, timezoneId) {
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        Instant.ofEpochSecond(liveNowEpochSec).atZone(zone).toLocalDate()
    }
    val seasonalEvents = remember(seasonalRefDay, timezoneId) {
        MeteorologyMath.upcomingSeasonalEvents(seasonalRefDay, timezoneId)
    }

    // Daylight + twilight focused time window with 5 round-hour X-axis ticks
    val chartWindow = remember(activeSunMoon, timezoneId) {
        MeteorologyMath.computeSolarChartWindow(activeSunMoon, timezoneId)
    }
    val windowStart = chartWindow.startEpochSec
    val windowSpanSec = (chartWindow.endEpochSec - chartWindow.startEpochSec).coerceAtLeast(3600L)
    val windowSpanF = windowSpanSec.toFloat()

    fun toFrac(epochSec: Long): Float = ((epochSec - windowStart).toFloat() / windowSpanF)

    val sunriseFrac = toFrac(activeSunMoon.sunriseEpochSec).coerceIn(0f, 1f)
    val sunsetFrac = toFrac(activeSunMoon.sunsetEpochSec).coerceIn(0f, 1f)
    val noonFrac = toFrac(activeSunMoon.solarNoonEpochSec).coerceIn(0f, 1f)

    // Pre-sample 121 points along the real solar elevation curve off the Main Thread, using a
    // single solar-noon altitude call to scale the first-frame fallback accurately (no 45° flash).
    val fallbackPeakDeg = remember(activeSunMoon.solarNoonEpochSec, latitude, longitude, hasCoords) {
        if (hasCoords) {
            MeteorologyMath.solarAltitudeDeg(activeSunMoon.solarNoonEpochSec, latitude, longitude).toFloat()
        } else {
            45f
        }
    }
    val initialFallbackSamples = remember(sunriseFrac, sunsetFrac, noonFrac, fallbackPeakDeg) {
        val sampleCount = 48
        val halfDay = ((sunsetFrac - sunriseFrac) * 0.5f).coerceIn(0.08f, 0.48f)
        val cosHalf = cos(halfDay * 2.0 * PI).toFloat()
        FloatArray(sampleCount + 1) { i ->
            val f = i.toFloat() / sampleCount.toFloat()
            val c = cos((f - noonFrac) * 2.0 * PI).toFloat()
            if ((c >= cosHalf) && (fallbackPeakDeg > 0f)) {
                ((c - cosHalf) / (1f - cosHalf).coerceAtLeast(0.05f)) * fallbackPeakDeg
            } else {
                -((cosHalf - c) / (cosHalf + 1f).coerceAtLeast(0.05f)) * 18f
            }
        }
    }
    var exactAltitudeSamples by remember(windowStart, windowSpanSec, latitude, longitude, hasCoords) {
        mutableStateOf<FloatArray?>(null)
    }
    LaunchedEffect(windowStart, windowSpanSec, latitude, longitude, hasCoords) {
        if (!hasCoords) return@LaunchedEffect
        exactAltitudeSamples = withContext(Dispatchers.Default) {
            val sampleCount = 120
            FloatArray(sampleCount + 1) { i ->
                val epoch = windowStart + (windowSpanSec * i) / sampleCount
                MeteorologyMath.solarAltitudeDeg(epoch, latitude, longitude).toFloat()
            }
        }
    }
    val altitudeSamples = exactAltitudeSamples ?: initialFallbackSamples
    val actualPeakAltDeg = remember(altitudeSamples) { altitudeSamples.maxOrNull() ?: 20f }

    val solarStatus = remember(liveNowEpochSec, todaySunMoon, tomorrowSunMoon, latitude, longitude) {
        MeteorologyMath.computeSolarStatus(
            nowEpochSec = liveNowEpochSec,
            today = todaySunMoon,
            tomorrow = tomorrowSunMoon,
            latitude = latitude.takeIf { it.isFinite() },
            longitude = longitude.takeIf { it.isFinite() },
        )
    }

    // Cache lunar rise/set scan across minute ticks until the next crossing passes, clock moves
    // backward, or 1 hour elapses when no crossing occurs within 26h (polar regions).
    // Keying the effect on liveNowEpochSec guarantees recovery if a tick lands on the rounded
    // bisection boundary (where computeMoonStatus can return nextEventEpochSec == liveNowEpochSec).
    var cachedMoonStatus by remember(latitude, longitude, hasCoords) {
        mutableStateOf<MeteorologyMath.MoonStatus?>(null)
    }
    var cachedMoonAtEpochSec by remember(latitude, longitude, hasCoords) {
        mutableLongStateOf(Long.MIN_VALUE)
    }
    LaunchedEffect(latitude, longitude, hasCoords, liveNowEpochSec) {
        if (!hasCoords) return@LaunchedEffect
        val existing = cachedMoonStatus
        val nextEvent = existing?.nextEventEpochSec
        val isStillValid = (existing != null) &&
            (cachedMoonAtEpochSec <= liveNowEpochSec) &&
            if (nextEvent != null) {
                liveNowEpochSec < nextEvent
            } else {
                (liveNowEpochSec - cachedMoonAtEpochSec) < 3600L
            }
        if (isStillValid) return@LaunchedEffect
        cachedMoonStatus = withContext(Dispatchers.Default) {
            MeteorologyMath.computeMoonStatus(liveNowEpochSec, latitude, longitude)
        }
        cachedMoonAtEpochSec = liveNowEpochSec
    }
    val moonStatus = cachedMoonStatus

    val moonPosEpoch = if (showTomorrow) liveNowEpochSec + 86_400L else liveNowEpochSec
    val moonPosition = remember(moonPosEpoch, latitude, longitude, hasCoords) {
        if (hasCoords) {
            MeteorologyMath.computeMoonPosition(moonPosEpoch, latitude, longitude)
        } else {
            null
        }
    }

    val fmtTime: (Long) -> String = { epoch ->
        TimeFormatHelper.formatTime(epoch, timezoneId, use24Hour, locale)
    }
    val fmtRange: (Long?, Long?) -> String = { start, end ->
        when {
            (start != null) && (end != null) && (end > start) ->
                TimeFormatHelper.formatTimeRange(start, end, timezoneId, use24Hour, locale)
            else -> "--"
        }
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardColor),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            // 1. Header Row: Title + Today / Tomorrow segmented pill toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Sun & Moon",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    SunMoonDayChip(
                        label = "Today",
                        selected = !showTomorrow,
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                        onClick = { showTomorrow = false },
                    )
                    if (tomorrowSunMoon != null) {
                        SunMoonDayChip(
                            label = "Tomorrow",
                            selected = showTomorrow,
                            contentColor = contentColor,
                            secondaryContentColor = secondaryContentColor,
                            onClick = { showTomorrow = true },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 2. Live Solar Status Summary
            if (!showTomorrow) {
                val upLabel = if (solarStatus.isSunUp) "Sun is up" else "Sun is down"
                Text(
                    text = "Now (${fmtTime(liveNowEpochSec)}) • $upLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryContentColor,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val nextSuffix = if ((solarStatus.nextEventLabel != null) && (solarStatus.nextEventEpochSec != null)) {
                    " • ${solarStatus.nextEventLabel} in ${TimeFormatHelper.formatCountdown(solarStatus.nextEventEpochSec - liveNowEpochSec)}"
                } else {
                    ""
                }
                Text(
                    text = "${solarStatus.altitudeDeg.roundToInt()}°$nextSuffix",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                )
            } else {
                val dateLabel = TimeFormatHelper.formatDateShortFromEpoch(activeSunMoon.solarNoonEpochSec, timezoneId, locale)
                Text(
                    text = "Tomorrow • $dateLabel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = secondaryContentColor,
                )
                Spacer(modifier = Modifier.height(2.dp))
                val deltaSuffix = todaySunMoon.daylightDeltaFromYesterdaySec?.takeIf { abs(it) >= 60L }?.let {
                    " (${TimeFormatHelper.formatDeltaMinutes(it)})"
                }.orEmpty()
                Text(
                    text = "Peak ${actualPeakAltDeg.roundToInt()}° • ${TimeFormatHelper.formatDurationHoursMinutes(activeSunMoon.daylightDurationSec)} daylight$deltaSuffix",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // 3. Compact Inline Legend (Sun angle, Golden, Blue, Twilight)
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Canvas(modifier = Modifier.size(width = 16.dp, height = 2.dp)) {
                        drawLine(
                            color = SunAngleColor,
                            start = Offset(0f, size.height * 0.5f),
                            end = Offset(size.width, size.height * 0.5f),
                            strokeWidth = size.height,
                            cap = StrokeCap.Round,
                        )
                    }
                    Text(
                        text = "Sun angle",
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryContentColor,
                    )
                }
                SolarLegendDot("Golden", GoldenHourColor, secondaryContentColor)
                SolarLegendDot("Blue", BlueHourColor, secondaryContentColor)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Canvas(modifier = Modifier.size(width = 12.dp, height = 9.dp)) {
                        drawRoundRect(
                            color = Color(0x886270AD),
                            cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                        )
                    }
                    Text(
                        text = "Twilight",
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryContentColor,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 4. Solar Elevation Arch & Horizontal Twilight Bands Canvas (static geometry cached via drawWithCache)
            val yMaxDeg = remember(actualPeakAltDeg) { maxOf(actualPeakAltDeg * 1.18f, 16f) }
            val nowInWindow = (!showTomorrow) && (liveNowEpochSec in windowStart..chartWindow.endEpochSec)
            val nowFrac = toFrac(liveNowEpochSec).coerceIn(0f, 1f)
            val nowAltDeg = solarStatus.altitudeDeg.toFloat()

            val latestNowInWindow = rememberUpdatedState(nowInWindow)
            val latestNowFrac = rememberUpdatedState(nowFrac)
            val latestNowAltDeg = rememberUpdatedState(nowAltDeg)

            val sunriseStr = fmtTime(activeSunMoon.sunriseEpochSec)
            val sunsetStr = fmtTime(activeSunMoon.sunsetEpochSec)
            val daylightStr = "${TimeFormatHelper.formatDurationHoursMinutes(activeSunMoon.daylightDurationSec)} daylight"

            Spacer(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(172.dp)
                    .drawWithCache {
                        val plotLeft = 0f
                        val plotRight = size.width
                        val plotW = (plotRight - plotLeft).coerceAtLeast(1f)
                        val padTop = 22.dp.toPx()
                        val plotBottom = size.height - 2.dp.toPx()
                        val plotH = (plotBottom - padTop).coerceAtLeast(1f)
                        val horizonY = padTop + plotH * 0.46f
                        val belowHorizonH = (plotBottom - horizonY).coerceAtLeast(1f)

                        fun xAt(f: Float): Float = plotLeft + f.coerceIn(0f, 1f) * plotW
                        fun visualChartAltDeg(geomAlt: Float): Float = when {
                            geomAlt <= -4f || geomAlt >= 6f -> geomAlt
                            geomAlt < -0.833f -> -4f + ((geomAlt + 4f) / 3.167f) * 4f
                            else -> ((geomAlt + 0.833f) / 6.833f) * 6f
                        }
                        fun yAtDeg(altDeg: Float): Float = if (altDeg >= 0f) {
                            val norm = (altDeg / yMaxDeg).coerceIn(0f, 1f)
                            horizonY - norm * (horizonY - padTop)
                        } else {
                            val norm = ((-altDeg) / 24f).coerceIn(0f, 1.15f)
                            horizonY + norm * belowHorizonH
                        }

                        val yCivilBottom = yAtDeg(-6f)
                        val yNauticalBottom = yAtDeg(-12f)
                        val yAstroBottom = yAtDeg(-18f)

                        val dividerColor = contentColor.copy(alpha = 0.12f)
                        val horizonLineColor = contentColor.copy(alpha = 0.32f)

                        val bandLabelStyle = TextStyle(
                            color = secondaryContentColor.copy(alpha = 0.85f),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Normal,
                        )
                        val bandLabelLeft = 6.dp.toPx()
                        val civilLabel = textMeasurer.measure("Civil", bandLabelStyle)
                        val nauticalLabel = textMeasurer.measure("Nautical", bandLabelStyle)
                        val astroLabel = textMeasurer.measure("Astro", bandLabelStyle)

                        val daylightLabel = textMeasurer.measure(
                            daylightStr,
                            TextStyle(
                                color = contentColor.copy(alpha = 0.86f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                        val noonX = xAt(noonFrac)
                        val minDaylightX = bandLabelLeft + civilLabel.size.width + 10.dp.toPx()
                        val daylightX = (noonX - daylightLabel.size.width * 0.5f)
                            .coerceIn(minDaylightX, (plotRight - daylightLabel.size.width - 4.dp.toPx()).coerceAtLeast(minDaylightX))

                        val sampleCount = altitudeSamples.size - 1
                        val dayFillPath = if (sampleCount >= 2) {
                            Path().apply {
                                var started = false
                                for (i in 0..sampleCount) {
                                    val vAlt = visualChartAltDeg(altitudeSamples[i])
                                    if (vAlt >= 0f) {
                                        val x = xAt(i.toFloat() / sampleCount.toFloat())
                                        val y = yAtDeg(vAlt)
                                        if (!started) {
                                            moveTo(xAt(sunriseFrac), horizonY)
                                            lineTo(x, y)
                                            started = true
                                        } else {
                                            lineTo(x, y)
                                        }
                                    }
                                }
                                if (started) {
                                    lineTo(xAt(sunsetFrac), horizonY)
                                    close()
                                }
                            }
                        } else null

                        val dayFillBrush = Brush.verticalGradient(
                            colors = listOf(SunAngleColor.copy(alpha = 0.22f), SunAngleColor.copy(alpha = 0.02f)),
                            startY = padTop,
                            endY = horizonY,
                        )

                        // Precompute sample screen coordinates once per layout/data change
                        val sampleXs = FloatArray(altitudeSamples.size) { i ->
                            xAt(if (sampleCount > 0) i.toFloat() / sampleCount.toFloat() else 0f)
                        }
                        val sampleYs = FloatArray(altitudeSamples.size) { i ->
                            yAtDeg(visualChartAltDeg(altitudeSamples[i]))
                        }

                        val peakLabel = if (actualPeakAltDeg > -18f) {
                            textMeasurer.measure(
                                "${actualPeakAltDeg.roundToInt()}°",
                                TextStyle(
                                    color = contentColor,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                        } else null
                        val peakY = yAtDeg(visualChartAltDeg(actualPeakAltDeg))
                        val peakPos = peakLabel?.let {
                            Offset(
                                (noonX - it.size.width * 0.5f).coerceIn(2f, (plotRight - it.size.width - 2f).coerceAtLeast(2f)),
                                (peakY - it.size.height - 6.dp.toPx()).coerceAtLeast(0f),
                            )
                        }

                        val sunriseX = xAt(sunriseFrac)
                        val sunsetX = xAt(sunsetFrac)
                        val timeLabelStyle = TextStyle(
                            color = contentColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        val srMeasure = textMeasurer.measure(sunriseStr, timeLabelStyle)
                        val srPos = Offset(
                            (sunriseX - srMeasure.size.width - 8.dp.toPx())
                                .coerceIn(2.dp.toPx(), (plotRight - srMeasure.size.width - 2.dp.toPx()).coerceAtLeast(2.dp.toPx())),
                            (horizonY - srMeasure.size.height - 6.dp.toPx()).coerceAtLeast(padTop),
                        )
                        val ssMeasure = textMeasurer.measure(sunsetStr, timeLabelStyle)
                        val ssPos = Offset(
                            (sunsetX + 8.dp.toPx())
                                .coerceIn(2.dp.toPx(), (plotRight - ssMeasure.size.width - 2.dp.toPx()).coerceAtLeast(2.dp.toPx())),
                            (horizonY - ssMeasure.size.height - 6.dp.toPx()).coerceAtLeast(padTop),
                        )

                        val curAltStyle = TextStyle(
                            color = contentColor.copy(alpha = 0.90f),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        val dp2 = 2.dp.toPx()
                        val dp4 = 4.dp.toPx()
                        val dp8 = 8.dp.toPx()
                        val dp20 = 20.dp.toPx()
                        val goldenGlow = GoldenHourColor.copy(alpha = 0.28f)
                        val blueGlow = BlueHourColor.copy(alpha = 0.28f)
                        val nightAngleColor = SunAngleColor.copy(alpha = 0.58f)
                        val anchorInnerColor = contentColor.copy(alpha = 0.92f)
                        val dropLineColor = contentColor.copy(alpha = 0.35f)

                        onDrawBehind {
                            drawRect(
                                color = Color(0x2A7889C2),
                                topLeft = Offset(plotLeft, horizonY),
                                size = Size(plotW, (yCivilBottom - horizonY).coerceAtLeast(1f)),
                            )
                            drawRect(
                                color = Color(0x225868A1),
                                topLeft = Offset(plotLeft, yCivilBottom),
                                size = Size(plotW, (yNauticalBottom - yCivilBottom).coerceAtLeast(1f)),
                            )
                            drawRect(
                                color = Color(0x1B3C4B80),
                                topLeft = Offset(plotLeft, yNauticalBottom),
                                size = Size(plotW, (yAstroBottom - yNauticalBottom).coerceAtLeast(1f)),
                            )
                            drawRect(
                                color = Color(0x160C142B),
                                topLeft = Offset(plotLeft, yAstroBottom),
                                size = Size(plotW, (plotBottom - yAstroBottom).coerceAtLeast(1f)),
                            )

                            drawLine(dividerColor, Offset(plotLeft, yCivilBottom), Offset(plotRight, yCivilBottom), strokeWidth = 1.2f)
                            drawLine(dividerColor, Offset(plotLeft, yNauticalBottom), Offset(plotRight, yNauticalBottom), strokeWidth = 1.2f)
                            drawLine(dividerColor, Offset(plotLeft, yAstroBottom), Offset(plotRight, yAstroBottom), strokeWidth = 1.2f)

                            drawLine(
                                color = horizonLineColor,
                                start = Offset(plotLeft, horizonY),
                                end = Offset(plotRight, horizonY),
                                strokeWidth = 1.5f,
                                pathEffect = BentoDashEffect,
                            )

                            drawText(civilLabel, topLeft = Offset(bandLabelLeft, ((horizonY + yCivilBottom) - civilLabel.size.height) * 0.5f))
                            drawText(nauticalLabel, topLeft = Offset(bandLabelLeft, ((yCivilBottom + yNauticalBottom) - nauticalLabel.size.height) * 0.5f))
                            drawText(astroLabel, topLeft = Offset(bandLabelLeft, ((yNauticalBottom + yAstroBottom) - astroLabel.size.height) * 0.5f))
                            drawText(daylightLabel, topLeft = Offset(daylightX, ((horizonY + yCivilBottom) - daylightLabel.size.height) * 0.5f))

                            if (sampleCount >= 2) {
                                clipRect(left = plotLeft, top = 0f, right = plotRight, bottom = plotBottom) {
                                    if (dayFillPath != null) {
                                        drawPath(path = dayFillPath, brush = dayFillBrush)
                                    }
                                    for (i in 1..sampleCount) {
                                        val a0 = altitudeSamples[i - 1]
                                        val a1 = altitudeSamples[i]
                                        if ((a0 < -25f) && (a1 < -25f)) continue
                                        val midAlt = (a0 + a1) * 0.5f
                                        val p0 = Offset(sampleXs[i - 1], sampleYs[i - 1])
                                        val p1 = Offset(sampleXs[i], sampleYs[i])
                                        when (midAlt) {
                                            in -4f..6f -> {
                                                drawLine(goldenGlow, p0, p1, strokeWidth = 11f, cap = StrokeCap.Round)
                                                drawLine(GoldenHourColor, p0, p1, strokeWidth = 5.5f, cap = StrokeCap.Round)
                                            }
                                            in -8f..-4f -> {
                                                drawLine(blueGlow, p0, p1, strokeWidth = 11f, cap = StrokeCap.Round)
                                                drawLine(BlueHourColor, p0, p1, strokeWidth = 5.5f, cap = StrokeCap.Round)
                                            }
                                            in 6f..90f -> {
                                                drawLine(SunAngleColor, p0, p1, strokeWidth = 4.5f, cap = StrokeCap.Round)
                                            }
                                            else -> {
                                                drawLine(nightAngleColor, p0, p1, strokeWidth = 4.5f, cap = StrokeCap.Round)
                                            }
                                        }
                                    }
                                }
                            }

                            if ((peakLabel != null) && (peakPos != null)) {
                                drawText(peakLabel, topLeft = peakPos)
                            }
                            drawText(srMeasure, topLeft = srPos)
                            drawText(ssMeasure, topLeft = ssPos)

                            drawCircle(color = GoldenHourColor, radius = 4.5f, center = Offset(sunriseX, horizonY))
                            drawCircle(color = anchorInnerColor, radius = 2.1f, center = Offset(sunriseX, horizonY))
                            drawCircle(color = GoldenHourColor, radius = 4.5f, center = Offset(sunsetX, horizonY))
                            drawCircle(color = anchorInnerColor, radius = 2.1f, center = Offset(sunsetX, horizonY))

                            val activeNowInWindow = latestNowInWindow.value
                            val activeNowAltDeg = latestNowAltDeg.value
                            if (activeNowInWindow && (activeNowAltDeg >= -22f)) {
                                val curX = xAt(latestNowFrac.value)
                                val curY = yAtDeg(visualChartAltDeg(activeNowAltDeg)).coerceIn(padTop, plotBottom - dp4)

                                drawLine(
                                    color = dropLineColor,
                                    start = Offset(curX, curY),
                                    end = Offset(curX, horizonY),
                                    strokeWidth = 2f,
                                    pathEffect = BentoDashEffect,
                                )

                                val curAltMeasure = textMeasurer.measure("${activeNowAltDeg.roundToInt()}°", curAltStyle)
                                val placeOnRight = if (activeNowAltDeg >= -0.833f) {
                                    curX <= noonX
                                } else {
                                    curX < (plotRight - curAltMeasure.size.width - dp20)
                                }
                                val curLabelX = (if (placeOnRight) {
                                    curX + dp8
                                } else {
                                    curX - curAltMeasure.size.width - dp8
                                }).coerceIn(dp2, (plotRight - curAltMeasure.size.width - dp2).coerceAtLeast(dp2))
                                val curLabelY = if (activeNowAltDeg >= -0.833f) {
                                    ((curY + horizonY - curAltMeasure.size.height) * 0.5f)
                                        .coerceIn(padTop, (horizonY - curAltMeasure.size.height - dp2).coerceAtLeast(padTop))
                                } else {
                                    (curY - curAltMeasure.size.height - dp8).coerceAtLeast(horizonY + dp2)
                                }
                                drawText(curAltMeasure, topLeft = Offset(curLabelX, curLabelY))

                                val curColor = when {
                                    activeNowAltDeg >= 6f -> SunAngleColor
                                    activeNowAltDeg >= -4f -> GoldenHourColor
                                    activeNowAltDeg >= -8f -> BlueHourColor
                                    else -> CivilTwilightColor
                                }
                                val curCenter = Offset(curX, curY)
                                drawCircle(color = curColor.copy(alpha = 0.30f), radius = 12f, center = curCenter)
                                drawCircle(color = contentColor, radius = 5.5f, center = curCenter)
                                drawCircle(color = curColor, radius = 3.5f, center = curCenter)
                            }
                        }
                    },
            )

            // 4f. X-axis round-hour time labels aligned directly beneath the Canvas (zero subcomposition)
            val tickEpochs = chartWindow.tickEpochs
            Layout(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
                    .height(16.dp),
                content = {
                    for (tickEpoch in tickEpochs) {
                        Text(
                            text = TimeFormatHelper.formatHourShort(tickEpoch, timezoneId, use24Hour, locale),
                            style = MaterialTheme.typography.labelSmall,
                            color = secondaryContentColor.copy(alpha = 0.85f),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.width(52.dp),
                        )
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
                val height = if (constraints.hasBoundedHeight) {
                    constraints.maxHeight
                } else {
                    placeables.maxOfOrNull { it.height } ?: 0
                }
                layout(width, height) {
                    for (i in placeables.indices) {
                        val frac = toFrac(tickEpochs[i]).coerceIn(0f, 1f)
                        val centerPx = frac * totalW
                        val pw = placeables[i].width.toFloat()
                        val xPx = (centerPx - pw * 0.5f).coerceIn(0f, (totalW - pw).coerceAtLeast(0f))
                        placeables[i].placeRelative(xPx.roundToInt(), 0)
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 5. 4-Column Primary Solar Milestones (Sunrise • Solar noon • Sunset • Full dark)
            val fullDarkStr = activeSunMoon.astronomicalDuskEpochSec?.let(fmtTime) ?: "--"
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                SolarMilestoneColumn(
                    timeText = sunriseStr,
                    label = "Sunrise",
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    modifier = Modifier.weight(1f),
                ) {
                    SunriseGlyph(color = contentColor, modifier = Modifier.size(22.dp))
                }
                SolarMilestoneColumn(
                    timeText = fmtTime(activeSunMoon.solarNoonEpochSec),
                    label = "Solar noon",
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    modifier = Modifier.weight(1f),
                ) {
                    SolarNoonGlyph(color = contentColor, modifier = Modifier.size(22.dp))
                }
                SolarMilestoneColumn(
                    timeText = sunsetStr,
                    label = "Sunset",
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    modifier = Modifier.weight(1f),
                ) {
                    SunsetGlyph(color = contentColor, modifier = Modifier.size(22.dp))
                }
                SolarMilestoneColumn(
                    timeText = fullDarkStr,
                    label = "Full dark",
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    modifier = Modifier.weight(1f),
                ) {
                    FullDarkGlyph(color = contentColor, modifier = Modifier.size(20.dp))
                }
            }

            // 6. Collapsible Golden/Blue Hour & Twilights Detailed Tables (HIDDEN BY DEFAULT)
            AnimatedVisibility(visible = detailsExpanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = contentColor.copy(alpha = 0.12f))
                    Spacer(modifier = Modifier.height(12.dp))

                    // Table 1: Golden & blue hour (-4° to 6° and -4° to -8°)
                    TwilightSectionHeader(
                        sectionTitle = "Golden & blue hour",
                        secondaryContentColor = secondaryContentColor,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    val morningGoldenRange = when {
                        (activeSunMoon.morningGoldenHourStartEpochSec != null) && (activeSunMoon.morningGoldenHourEndEpochSec != null) ->
                            fmtRange(activeSunMoon.morningGoldenHourStartEpochSec, activeSunMoon.morningGoldenHourEndEpochSec)
                        (activeSunMoon.morningGoldenHourStartEpochSec != null) && (activeSunMoon.eveningGoldenHourEndEpochSec != null) ->
                            "All daylight"
                        else -> "--"
                    }
                    val eveningGoldenRange = when {
                        (activeSunMoon.eveningGoldenHourStartEpochSec != null) && (activeSunMoon.eveningGoldenHourEndEpochSec != null) ->
                            fmtRange(activeSunMoon.eveningGoldenHourStartEpochSec, activeSunMoon.eveningGoldenHourEndEpochSec)
                        (activeSunMoon.morningGoldenHourStartEpochSec != null) && (activeSunMoon.eveningGoldenHourEndEpochSec != null) ->
                            "All daylight"
                        else -> "--"
                    }
                    TwilightDetailRow(
                        label = "Golden hour",
                        rangeHint = "-4° to 6°",
                        dotColor = GoldenHourColor,
                        morningValue = morningGoldenRange,
                        eveningValue = eveningGoldenRange,
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    TwilightDetailRow(
                        label = "Blue hour",
                        rangeHint = "-4° to -8°",
                        dotColor = BlueHourColor,
                        morningValue = fmtRange(
                            activeSunMoon.morningBlueHourStartEpochSec,
                            activeSunMoon.morningGoldenHourStartEpochSec,
                        ),
                        eveningValue = fmtRange(
                            activeSunMoon.eveningGoldenHourEndEpochSec,
                            activeSunMoon.eveningBlueHourEndEpochSec,
                        ),
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = contentColor.copy(alpha = 0.10f))
                    Spacer(modifier = Modifier.height(12.dp))

                    // Table 2: Twilight (Civil, Nautical, Astronomical)
                    TwilightSectionHeader(
                        sectionTitle = "Twilight",
                        secondaryContentColor = secondaryContentColor,
                    )
                    Spacer(modifier = Modifier.height(8.dp))

                    TwilightDetailRow(
                        label = "Civil",
                        rangeHint = "0° to -6°",
                        dotColor = CivilTwilightColor,
                        morningValue = fmtRange(activeSunMoon.civilDawnEpochSec, activeSunMoon.sunriseEpochSec),
                        eveningValue = fmtRange(activeSunMoon.sunsetEpochSec, activeSunMoon.civilDuskEpochSec),
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    TwilightDetailRow(
                        label = "Nautical",
                        rangeHint = "-6° to -12°",
                        dotColor = NauticalTwilightColor,
                        morningValue = fmtRange(activeSunMoon.nauticalDawnEpochSec, activeSunMoon.civilDawnEpochSec),
                        eveningValue = fmtRange(activeSunMoon.civilDuskEpochSec, activeSunMoon.nauticalDuskEpochSec),
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    val morningAstro = when {
                        (activeSunMoon.astronomicalDawnEpochSec != null) && (activeSunMoon.nauticalDawnEpochSec != null) ->
                            fmtRange(activeSunMoon.astronomicalDawnEpochSec, activeSunMoon.nauticalDawnEpochSec)
                        activeSunMoon.nauticalDawnEpochSec != null -> "None"
                        else -> "--"
                    }
                    val eveningAstro = when {
                        (activeSunMoon.nauticalDuskEpochSec != null) && (activeSunMoon.astronomicalDuskEpochSec != null) ->
                            fmtRange(activeSunMoon.nauticalDuskEpochSec, activeSunMoon.astronomicalDuskEpochSec)
                        activeSunMoon.nauticalDuskEpochSec != null -> "None"
                        else -> "--"
                    }
                    TwilightDetailRow(
                        label = "Astronomical",
                        rangeHint = "-12° to -18°",
                        dotColor = AstroTwilightColor,
                        morningValue = morningAstro,
                        eveningValue = eveningAstro,
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                    )

                    if (seasonalEvents.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider(color = contentColor.copy(alpha = 0.10f))
                        Spacer(modifier = Modifier.height(12.dp))

                        // Table 3: Upcoming Equinoxes & Solstices (hemisphere-aware)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Equinoxes & solstices",
                                style = MaterialTheme.typography.labelMedium,
                                color = secondaryContentColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "Upcoming",
                                style = MaterialTheme.typography.labelMedium,
                                color = secondaryContentColor,
                                textAlign = TextAlign.End,
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))

                        seasonalEvents.forEachIndexed { index, event ->
                            if (index > 0) Spacer(modifier = Modifier.height(10.dp))
                            SeasonalEventRow(
                                label = MeteorologyMath.seasonalEventDisplayName(
                                    type = event.type,
                                    southernHemisphere = southernHemisphere,
                                ),
                                countdownHint = TimeFormatHelper.formatDaysUntilRelative(
                                    targetEpochSec = event.epochSec,
                                    referenceDate = seasonalRefDay,
                                    timezoneId = timezoneId,
                                ),
                                dotColor = seasonalEventDotColor(
                                    type = event.type,
                                    southernHemisphere = southernHemisphere,
                                ),
                                dateText = TimeFormatHelper.formatDateWithYearFromEpoch(
                                    epochSec = event.epochSec,
                                    timezoneId = timezoneId,
                                    locale = locale,
                                ),
                                timeText = fmtTime(event.epochSec),
                                contentColor = contentColor,
                                secondaryContentColor = secondaryContentColor,
                            )
                        }
                    }
                }
            }

            // Expand / Collapse trigger styled identically to CompactCurrentMetricsCard
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .handPointer()
                    .clickable(
                        role = Role.Button,
                        onClickLabel = if (detailsExpanded) "Collapse solar details" else "Expand solar details",
                    ) { detailsExpanded = !detailsExpanded }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (detailsExpanded) "Less details" else "Twilights, golden hour & seasons",
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryContentColor.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Icon(
                    imageVector = if (detailsExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = null,
                    tint = secondaryContentColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(16.dp),
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = contentColor.copy(alpha = 0.12f))
            Spacer(modifier = Modifier.height(14.dp))

            // 7. Moon Phase Disc + Live Status + 4-Column Lunar Metrics + Expandable Moon Details
            val liveMoonPhase = remember(liveNowEpochSec) { MeteorologyMath.moonPhaseFraction(liveNowEpochSec) }
            val liveNextMajor = remember(liveNowEpochSec) { MeteorologyMath.nextMajorMoonPhase(liveNowEpochSec) }
            val displayMoonPhase = if (showTomorrow) activeSunMoon.moonPhaseFraction else liveMoonPhase
            val displayMoonIllum = if (showTomorrow) {
                activeSunMoon.moonIlluminationPercent
            } else {
                MeteorologyMath.moonIlluminationPercent(liveMoonPhase)
            }
            val displayMoonPhaseName = if (showTomorrow) {
                activeSunMoon.moonPhaseName
            } else {
                MeteorologyMath.moonPhaseName(liveMoonPhase)
            }
            val displayNextMajorName = if (showTomorrow) activeSunMoon.nextMajorMoonPhaseName else liveNextMajor.first
            val displayNextMajorEpoch = if (showTomorrow) activeSunMoon.nextMajorMoonPhaseEpochSec else liveNextMajor.second

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                MoonPhaseDisc(
                    phaseFraction = displayMoonPhase,
                    darkMoonColor = contentColor.copy(alpha = 0.14f),
                    rimColor = contentColor.copy(alpha = 0.18f),
                    southernHemisphere = southernHemisphere,
                    modifier = Modifier.size(54.dp),
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    val phaseTitle = displayMoonPhaseName.replaceFirstChar { it.uppercase(locale) }
                        .let { name ->
                            // Sentence case like "Waning crescent"
                            val words = name.split(" ")
                            if (words.size >= 2) {
                                "${words.first()} ${words.drop(1).joinToString(" ") { it.lowercase(locale) }}"
                            } else {
                                name
                            }
                        }
                    Text(
                        text = phaseTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                    )

                    val moonSubtext = if ((!showTomorrow) && (moonStatus != null)) {
                        val stateStr = if (moonStatus.isMoonUp) "Moon is up" else "Moon is down"
                        val nextEvent = moonStatus.nextEventEpochSec
                        if ((nextEvent != null) && (nextEvent > liveNowEpochSec)) {
                            val verb = if (moonStatus.nextEventIsSet) "sets" else "rises"
                            "$stateStr • $verb in ${TimeFormatHelper.formatCountdown(nextEvent - liveNowEpochSec)}"
                        } else {
                            stateStr
                        }
                    } else {
                        if ((displayNextMajorName != null) && (displayNextMajorEpoch != null)) {
                            "Next ${displayNextMajorName.lowercase(locale)}: ${TimeFormatHelper.formatDateShortFromEpoch(displayNextMajorEpoch, timezoneId, locale)}"
                        } else {
                            "${displayMoonIllum.roundToInt()}% illuminated"
                        }
                    }
                    Text(
                        text = moonSubtext,
                        style = MaterialTheme.typography.bodyMedium,
                        color = secondaryContentColor,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 4-Column Moon Metrics Row: Moonrise • Moonset • Lit • New/Full moon
            val nextMajorLabel = displayNextMajorName?.let { name ->
                val parts = name.split(" ")
                if (parts.size >= 2) "${parts.first()} ${parts.drop(1).joinToString(" ") { it.lowercase(locale) }}" else name
            } ?: "Next phase"
            val refEpochForDays = if (showTomorrow) activeSunMoon.solarNoonEpochSec else liveNowEpochSec
            val nextMajorValue = displayNextMajorEpoch?.let { target ->
                val raw = TimeFormatHelper.formatDaysUntil(target, refEpochForDays, timezoneId)
                if (showTomorrow && (raw == "Today")) "Tomorrow" else raw
            } ?: "--"

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                MoonStatColumn(
                    label = "Moonrise",
                    value = activeSunMoon.moonriseEpochSec?.let(fmtTime) ?: "--",
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    modifier = Modifier.weight(1f),
                )
                MoonStatColumn(
                    label = "Moonset",
                    value = activeSunMoon.moonsetEpochSec?.let(fmtTime) ?: "--",
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    modifier = Modifier.weight(1f),
                )
                MoonStatColumn(
                    label = "Lit",
                    value = "${displayMoonIllum.roundToInt()}%",
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    modifier = Modifier.weight(1f),
                )
                MoonStatColumn(
                    label = nextMajorLabel,
                    value = nextMajorValue,
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    modifier = Modifier.weight(1f),
                )
            }

            // 8. Collapsible Moon Position Details (Direction/Azimuth, Altitude, Distance) — HIDDEN BY DEFAULT
            if (moonPosition != null) {
                AnimatedVisibility(visible = moonDetailsExpanded) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider(color = contentColor.copy(alpha = 0.10f))
                        Spacer(modifier = Modifier.height(12.dp))

                        val azRounded = ((moonPosition.azimuthDeg.roundToInt() % 360) + 360) % 360
                        val azCardinal = UnitFormatter.formatWindCardinal(moonPosition.azimuthDeg)
                        val cleanAlt = if (abs(moonPosition.altitudeDeg) < 0.05) 0.0 else moonPosition.altitudeDeg
                        val altText = "${String.format(locale, "%.1f", cleanAlt)}°"
                        val distText = UnitFormatter.formatLargeDistanceKm(
                            kilometers = moonPosition.distanceKm,
                            unit = units.visibility,
                            locale = locale,
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            MoonStatColumn(
                                label = "Direction",
                                value = "$azRounded° $azCardinal",
                                contentColor = contentColor,
                                secondaryContentColor = secondaryContentColor,
                                modifier = Modifier.weight(1f),
                            )
                            MoonStatColumn(
                                label = "Altitude",
                                value = altText,
                                contentColor = contentColor,
                                secondaryContentColor = secondaryContentColor,
                                modifier = Modifier.weight(1f),
                            )
                            MoonStatColumn(
                                label = "Distance",
                                value = distText,
                                contentColor = contentColor,
                                secondaryContentColor = secondaryContentColor,
                                modifier = Modifier.weight(1f),
                            )
                        }

                        if (showTomorrow) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "At ${fmtTime(moonPosEpoch)} tomorrow",
                                style = MaterialTheme.typography.labelSmall,
                                color = secondaryContentColor.copy(alpha = 0.75f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { moonDetailsExpanded = !moonDetailsExpanded }
                        .padding(vertical = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (moonDetailsExpanded) "Less details" else "Direction, altitude & distance",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor.copy(alpha = 0.85f),
                    )
                    Icon(
                        imageVector = if (moonDetailsExpanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                        contentDescription = if (moonDetailsExpanded) "Collapse moon details" else "Expand moon details",
                        tint = secondaryContentColor.copy(alpha = 0.85f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SunMoonDayChip(
    label: String,
    selected: Boolean,
    contentColor: Color,
    secondaryContentColor: Color,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = if (selected) contentColor.copy(alpha = 0.22f) else contentColor.copy(alpha = 0.08f),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) contentColor else secondaryContentColor,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun SolarLegendDot(
    label: String,
    color: Color,
    textColor: Color,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Canvas(modifier = Modifier.size(7.dp)) {
            drawCircle(color = color)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = textColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SolarMilestoneColumn(
    timeText: String,
    label: String,
    contentColor: Color,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Text(
            text = timeText,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
        )
        Box(
            modifier = Modifier.height(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            icon()
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = secondaryContentColor,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun SunriseGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        val horizonY = h * 0.78f
        // Horizon line
        drawLine(color, Offset(w * 0.12f, horizonY), Offset(w * 0.88f, horizonY), strokeWidth = stroke.width, cap = StrokeCap.Round)
        // Half sun dome
        val r = w * 0.24f
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.5f - r, horizonY - r),
            size = Size(r * 2f, r * 2f),
            style = stroke,
        )
        // Upward arrow above dome
        val cx = w * 0.5f
        val arrowTop = h * 0.14f
        val arrowBottom = h * 0.44f
        drawLine(color, Offset(cx, arrowBottom), Offset(cx, arrowTop), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(cx - w * 0.12f, arrowTop + h * 0.13f), Offset(cx, arrowTop), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(cx + w * 0.12f, arrowTop + h * 0.13f), Offset(cx, arrowTop), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
private fun SunsetGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        val horizonY = h * 0.78f
        drawLine(color, Offset(w * 0.12f, horizonY), Offset(w * 0.88f, horizonY), strokeWidth = stroke.width, cap = StrokeCap.Round)
        val r = w * 0.24f
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.5f - r, horizonY - r),
            size = Size(r * 2f, r * 2f),
            style = stroke,
        )
        // Downward arrow pointing into dome
        val cx = w * 0.5f
        val arrowTop = h * 0.14f
        val arrowBottom = h * 0.44f
        drawLine(color, Offset(cx, arrowTop), Offset(cx, arrowBottom), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(cx - w * 0.12f, arrowBottom - h * 0.13f), Offset(cx, arrowBottom), strokeWidth = stroke.width, cap = StrokeCap.Round)
        drawLine(color, Offset(cx + w * 0.12f, arrowBottom - h * 0.13f), Offset(cx, arrowBottom), strokeWidth = stroke.width, cap = StrokeCap.Round)
    }
}

@Composable
private fun SolarNoonGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val strokeW = 1.6.dp.toPx()
        val coreR = size.minDimension * 0.21f
        drawCircle(color = color, radius = coreR, center = Offset(cx, cy), style = Stroke(width = strokeW))
        val innerR = size.minDimension * 0.34f
        val outerR = size.minDimension * 0.46f
        for (i in 0 until 8) {
            val angle = i * (PI / 4.0)
            val dx = cos(angle).toFloat()
            val dy = sin(angle).toFloat()
            drawLine(
                color = color,
                start = Offset(cx + dx * innerR, cy + dy * innerR),
                end = Offset(cx + dx * outerR, cy + dy * outerR),
                strokeWidth = strokeW,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun FullDarkGlyph(color: Color, modifier: Modifier = Modifier) {
    Spacer(
        modifier = modifier.drawWithCache {
            val r = size.minDimension * 0.40f
            val cx = size.width * 0.52f
            val cy = size.height * 0.5f
            val path = Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(cx - r, cy - r, cx + r, cy + r))
            }
            val cutout = Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(cx - r * 0.35f, cy - r * 1.15f, cx + r * 1.35f, cy + r * 0.55f))
            }
            val crescent = Path.combine(androidx.compose.ui.graphics.PathOperation.Difference, path, cutout)
            onDrawBehind {
                drawPath(path = crescent, color = color)
            }
        },
    )
}

@Composable
private fun TwilightSectionHeader(
    sectionTitle: String,
    secondaryContentColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = sectionTitle,
            style = MaterialTheme.typography.labelMedium,
            color = secondaryContentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1.15f),
        )
        Text(
            text = "Morning",
            style = MaterialTheme.typography.labelMedium,
            color = secondaryContentColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "Evening",
            style = MaterialTheme.typography.labelMedium,
            color = secondaryContentColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TwilightDetailRow(
    label: String,
    rangeHint: String,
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
            modifier = Modifier.weight(1.15f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Canvas(modifier = Modifier.size(8.dp)) {
                drawCircle(color = dotColor)
            }
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = rangeHint,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = secondaryContentColor,
                    maxLines = 1,
                )
            }
        }
        Text(
            text = morningValue,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
        )
        Text(
            text = eveningValue,
            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = 4.dp),
        )
    }
}

private fun seasonalEventDotColor(
    type: MeteorologyMath.SeasonalEventType,
    southernHemisphere: Boolean,
): Color = when (type) {
    MeteorologyMath.SeasonalEventType.MARCH_EQUINOX ->
        if (southernHemisphere) AutumnEquinoxColor else SpringEquinoxColor
    MeteorologyMath.SeasonalEventType.JUNE_SOLSTICE ->
        if (southernHemisphere) WinterSolsticeColor else SummerSolsticeColor
    MeteorologyMath.SeasonalEventType.SEPTEMBER_EQUINOX ->
        if (southernHemisphere) SpringEquinoxColor else AutumnEquinoxColor
    MeteorologyMath.SeasonalEventType.DECEMBER_SOLSTICE ->
        if (southernHemisphere) SummerSolsticeColor else WinterSolsticeColor
}

@Composable
private fun SeasonalEventRow(
    label: String,
    countdownHint: String,
    dotColor: Color,
    dateText: String,
    timeText: String,
    contentColor: Color,
    secondaryContentColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Canvas(modifier = Modifier.size(8.dp)) {
                drawCircle(color = dotColor)
            }
            Column {
                Text(
                    text = label,
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = countdownHint,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                    color = secondaryContentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = dateText,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = timeText,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.5.sp),
                color = secondaryContentColor,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun MoonStatColumn(
    label: String,
    value: String,
    contentColor: Color,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = secondaryContentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun MoonPhaseDisc(
    phaseFraction: Double,
    modifier: Modifier = Modifier,
    darkMoonColor: Color = Color(0xFF2B3548),
    rimColor: Color = Color(0x28FFFFFF),
    southernHemisphere: Boolean = false,
) {
    Spacer(
        modifier = modifier.drawWithCache {
            val r = size.minDimension * 0.46f
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            val center = Offset(cx, cy)
            val litMoon = Color(0xFFEAF0FB)
            val rimStroke = Stroke(width = 1.dp.toPx())

            val f = ((phaseFraction % 1.0) + 1.0) % 1.0
            val k = cos(2.0 * PI * f).toFloat() // +1 new, 0 quarter, -1 full
            val illumination = (1f - k) * 0.5f

            val litPath = if (illumination in 0.005f..0.995f) {
                val litRight = if (southernHemisphere) (f >= 0.5) else (f < 0.5)
                val sign = if (litRight) 1f else -1f
                val steps = 64
                Path().apply {
                    for (i in 0..steps) {
                        val theta = -PI * 0.5 + PI * (i.toDouble() / steps.toDouble())
                        val x = cx + sign * r * cos(theta).toFloat()
                        val y = cy + r * sin(theta).toFloat()
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    for (i in steps downTo 0) {
                        val theta = -PI * 0.5 + PI * (i.toDouble() / steps.toDouble())
                        val x = cx + sign * (k * r) * cos(theta).toFloat()
                        val y = cy + r * sin(theta).toFloat()
                        lineTo(x, y)
                    }
                    close()
                }
            } else {
                null
            }
            val isFull = illumination > 0.995f

            onDrawBehind {
                drawCircle(color = darkMoonColor, radius = r, center = center)
                drawCircle(color = rimColor, radius = r, center = center, style = rimStroke)
                when {
                    isFull -> drawCircle(color = litMoon, radius = r, center = center)
                    litPath != null -> drawPath(path = litPath, color = litMoon)
                }
            }
        },
    )
}

@Preview(name = "Sun & Moon Expanded", showBackground = true, backgroundColor = 0xFF101A2C, widthDp = 390)
@Composable
private fun SunMoonCardExpandedPreview() {
    val refNow = 1_797_163_200L // 2026-12-13 12:00 UTC
    val sunrise = 1_797_145_800L
    val sunset = 1_797_173_400L
    val sunMoon = MeteorologyMath.buildSunMoonData(
        nowEpochSec = refNow,
        sunriseEpochSec = sunrise,
        sunsetEpochSec = sunset,
        daylightDurationSec = sunset - sunrise,
        tomorrowDaylightDurationSec = sunset - sunrise - 90L,
        latitude = 52.52,
        longitude = 13.405,
        timezoneId = "Europe/Berlin",
    ) ?: return
    com.vortessence.weather.ui.theme.WeatherTheme(darkTheme = true, dynamicColor = false) {
        SunMoonCard(
            sunMoon = sunMoon,
            latitude = 52.52,
            longitude = 13.405,
            nowEpochSec = refNow,
            timezoneId = "Europe/Berlin",
            units = UnitPreferences(),
            cardColor = Color(0xFF1A2842),
            contentColor = Color(0xFFF2F6FC),
            secondaryContentColor = Color(0xFFB3C3DA),
            use24HourOverride = true,
            localeOverride = Locale.US,
            liveNowEpochSecOverride = refNow,
            initialDetailsExpanded = true,
            modifier = Modifier.padding(16.dp),
        )
    }
}
