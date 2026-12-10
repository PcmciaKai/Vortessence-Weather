package com.vortessence.weather.ui.weather.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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
import com.vortessence.weather.core.model.HourlyPollenPoint
import com.vortessence.weather.core.model.PollenData
import com.vortessence.weather.core.model.PollenGroup
import com.vortessence.weather.core.model.PollenSensitivity
import com.vortessence.weather.core.model.PollenType
import com.vortessence.weather.core.model.TimestampValue
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.data.science.PollenDailyOutlook
import com.vortessence.weather.data.science.PollenGroupSummary
import com.vortessence.weather.data.science.PollenIndexCalculator
import com.vortessence.weather.data.science.PollenRiskBand
import com.vortessence.weather.data.science.PollenSpeciesReading
import com.vortessence.weather.data.science.PollenTrend
import com.vortessence.weather.ui.theme.WeatherTheme
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle as JavaTimeTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private val PollenNoneColor = Color(0xFF90A4AE)
private val PollenLowColor = Color(0xFF66BB6A)
private val PollenModerateColor = Color(0xFFFFCA28)
private val PollenHighColor = Color(0xFFFF7043)
private val PollenVeryHighColor = Color(0xFFEF5350)

private val PollenScaleBrush = Brush.horizontalGradient(
    0.00f to PollenNoneColor,
    0.14f to PollenLowColor,
    0.42f to PollenModerateColor,
    0.70f to PollenHighColor,
    1.00f to PollenVeryHighColor,
)

private val PollenDashEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f))

internal fun pollenBandColor(band: PollenRiskBand): Color = when (band) {
    PollenRiskBand.NONE -> PollenNoneColor
    PollenRiskBand.LOW -> PollenLowColor
    PollenRiskBand.MODERATE -> PollenModerateColor
    PollenRiskBand.HIGH -> PollenHighColor
    PollenRiskBand.VERY_HIGH -> PollenVeryHighColor
}

/**
 * Redesigned Pollen & Personal Allergy Index card mirroring [AirQualityCard]'s visual language:
 * - Normalized 0–100 AQI-style index using species-specific European thresholds
 * - Optional Personal vs. All toggle when the user configures an allergy profile
 * - Scrubbable 24h hourly trend curve (supports focusing any individual pollen species)
 * - 3 botanical group overview tiles (Trees, Grass, Weeds)
 * - Expandable breakdown with exact grains/m³, 24h peak, near-term trend, and 4-day outlook
 * - Compact off-season layout when all counts are 0 across the next 24h
 */
@Composable
fun PollenCard(
    pollen: PollenData,
    nowEpochSec: Long,
    timezoneId: String,
    units: UnitPreferences,
    pollenSensitivities: Map<PollenType, PollenSensitivity>,
    onEditAllergies: () -> Unit,
    cardColor: Color,
    contentColor: Color,
    secondaryContentColor: Color,
    modifier: Modifier = Modifier,
    todayDateIsoOverride: String? = null,
    use24HourOverride: Boolean? = null,
    localeOverride: Locale? = null,
    initialExpanded: Boolean = false,
) {
    if (!pollen.hasAnyMeasurement) return

    val context = LocalContext.current
    val locale = localeOverride ?: LocalLocale.current.platformLocale
    val use24Hour = use24HourOverride ?: remember(context, units.timeFormat) {
        TimeFormatHelper.is24Hour(context, units.timeFormat)
    }
    val todayDateIso = todayDateIsoOverride ?: remember(nowEpochSec, timezoneId) {
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        Instant.ofEpochSecond(nowEpochSec).atZone(zone).toLocalDate().toString()
    }

    val hasProfile = pollenSensitivities.isNotEmpty()
    var usePersonalMode by rememberSaveable(hasProfile) { mutableStateOf(hasProfile) }
    val effectivePersonal = usePersonalMode && hasProfile
    var expanded by rememberSaveable { mutableStateOf(initialExpanded) }
    var focusedSpecies by rememberSaveable { mutableStateOf<PollenType?>(null) }

    val currentMeasured = remember(pollen) { pollen.currentMeasuredMap() }
    val visibleHourly = remember(pollen.hourly, nowEpochSec) {
        val currentBucket = Math.floorDiv(nowEpochSec, 3600L) * 3600L
        val sorted = pollen.hourly.sortedBy { it.epochSec }
        val upcoming = sorted.filter { it.epochSec >= currentBucket }
        upcoming.ifEmpty { sorted }.take(24)
    }

    val isOffSeason = remember(pollen, visibleHourly) {
        PollenIndexCalculator.isOffSeason(pollen, visibleHourly)
    }

    val dailyOutlook = remember(pollen.hourly, timezoneId, todayDateIso, pollenSensitivities, effectivePersonal) {
        PollenIndexCalculator.computeDailyOutlook(
            hourly = pollen.hourly,
            timezoneId = timezoneId,
            todayDateIso = todayDateIso,
            sensitivities = pollenSensitivities,
            personalMode = effectivePersonal,
            maxDays = 4,
        )
    }

    if (isOffSeason) {
        OffSeasonPollenCard(
            pollen = pollen,
            pollenSensitivities = pollenSensitivities,
            dailyOutlook = dailyOutlook,
            todayDateIso = todayDateIso,
            expanded = expanded,
            onToggleExpanded = { expanded = !expanded },
            onEditAllergies = onEditAllergies,
            cardColor = cardColor,
            contentColor = contentColor,
            secondaryContentColor = secondaryContentColor,
            locale = locale,
            modifier = modifier,
        )
        return
    }

    // Clear focused species if a refreshed snapshot no longer reports measurements for it
    val activeFocused = focusedSpecies?.takeIf { type ->
        currentMeasured.containsKey(type) || visibleHourly.any { it.valueFor(type) != null }
    }

    // Keep index 0 ("Now") on the 24h chart aligned with the live headline reading when they belong
    // to the same hour bucket so the "Now" anchor dot and giant headline index never contradict.
    val alignFirstPointToCurrent = currentMeasured.isNotEmpty() &&
        visibleHourly.isNotEmpty() &&
        abs(visibleHourly[0].epochSec - pollen.fetchedAtEpochSec) < 3600L

    val chartSeries = remember(
        visibleHourly,
        currentMeasured,
        alignFirstPointToCurrent,
        pollenSensitivities,
        effectivePersonal,
        activeFocused,
    ) {
        visibleHourly.mapIndexed { idx, pt ->
            val map = if ((idx == 0) && alignFirstPointToCurrent) currentMeasured else pt.measuredMap()
            val value = if (activeFocused != null) {
                val grains = map[activeFocused] ?: 0.0
                val sens = if (effectivePersonal) {
                    pollenSensitivities[activeFocused] ?: PollenSensitivity.MODERATE
                } else {
                    PollenSensitivity.MODERATE
                }
                PollenIndexCalculator.subIndex(activeFocused, grains, sens).toDouble()
            } else {
                PollenIndexCalculator.computeComposite(
                    values = map,
                    sensitivities = pollenSensitivities,
                    personalMode = effectivePersonal,
                ).index.toDouble()
            }
            TimestampValue(epochSec = pt.epochSec, value = value)
        }
    }

    var selectedIndex by rememberSaveable(pollen.fetchedAtEpochSec, visibleHourly.size) { mutableIntStateOf(0) }
    val clampedIndex = if (visibleHourly.isEmpty()) 0 else selectedIndex.coerceIn(0, visibleHourly.lastIndex)
    val selectedHourly = visibleHourly.getOrNull(clampedIndex)
    val haptics = LocalHapticFeedback.current

    val selectIndex: (Int) -> Unit = { newIdx ->
        if (visibleHourly.isNotEmpty()) {
            val safe = newIdx.coerceIn(0, visibleHourly.lastIndex)
            if (safe != clampedIndex) {
                selectedIndex = safe
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            }
        }
    }

    val activeValues = remember(currentMeasured, selectedHourly, clampedIndex) {
        if ((selectedHourly != null) && (clampedIndex > 0)) {
            selectedHourly.measuredMap()
        } else {
            currentMeasured.ifEmpty { selectedHourly?.measuredMap().orEmpty() }
        }
    }

    val composite = remember(activeValues, pollenSensitivities, effectivePersonal) {
        PollenIndexCalculator.computeComposite(
            values = activeValues,
            sensitivities = pollenSensitivities,
            personalMode = effectivePersonal,
        )
    }

    val headlineIndex: Int
    val headlineBand: PollenRiskBand
    if (activeFocused != null) {
        val grains = activeValues[activeFocused] ?: 0.0
        val sens = if (effectivePersonal) {
            pollenSensitivities[activeFocused] ?: PollenSensitivity.MODERATE
        } else {
            PollenSensitivity.MODERATE
        }
        headlineIndex = PollenIndexCalculator.subIndex(activeFocused, grains, sens)
        headlineBand = PollenIndexCalculator.bandForIndex(headlineIndex)
    } else {
        headlineIndex = composite.index
        headlineBand = composite.band
    }
    val headlineColor = pollenBandColor(headlineBand)

    val peakSeriesPoint = remember(visibleHourly, pollenSensitivities, effectivePersonal, activeFocused) {
        var bestEpoch: Long? = null
        var bestRounded = 0
        var bestRaw = 0.0
        for (pt in visibleHourly) {
            val rounded: Int
            val raw: Double
            if (activeFocused != null) {
                val grains = pt.valueFor(activeFocused) ?: 0.0
                val sens = if (effectivePersonal) {
                    pollenSensitivities[activeFocused] ?: PollenSensitivity.MODERATE
                } else {
                    PollenSensitivity.MODERATE
                }
                rounded = PollenIndexCalculator.subIndex(activeFocused, grains, sens)
                raw = grains * sens.multiplier
            } else {
                val map = pt.measuredMap()
                val comp = PollenIndexCalculator.computeComposite(map, pollenSensitivities, effectivePersonal)
                rounded = comp.index
                raw = comp.dominantTypes.maxOfOrNull { t ->
                    val g = map[t] ?: 0.0
                    val s = if (effectivePersonal) (pollenSensitivities[t] ?: PollenSensitivity.MODERATE).multiplier else 1.0
                    PollenIndexCalculator.rawSubIndex(t, g) * s + g * 1e-4
                } ?: 0.0
            }
            if ((rounded > bestRounded) || ((rounded == bestRounded) && (rounded > 0) && (raw > bestRaw))) {
                bestRounded = rounded
                bestRaw = raw
                bestEpoch = pt.epochSec
            }
        }
        bestEpoch?.let { TimestampValue(epochSec = it, value = bestRounded.toDouble()) }
    }

    val subtitleText = remember(
        activeFocused,
        activeValues,
        composite,
        headlineIndex,
        selectedHourly,
        clampedIndex,
        peakSeriesPoint,
        timezoneId,
        use24Hour,
        locale,
    ) {
        val timePrefix = if ((selectedHourly != null) && (clampedIndex > 0)) {
            "At ${TimeFormatHelper.formatTime(selectedHourly.epochSec, timezoneId, use24Hour, locale)}"
        } else {
            null
        }
        if (activeFocused != null) {
            val g = formatGrains(activeValues[activeFocused] ?: 0.0, locale)
            if (timePrefix != null) {
                "$timePrefix • ${activeFocused.displayName} ($g gr/m³)"
            } else {
                val peakSuffix = peakSeriesPoint?.takeIf { it.value.roundToInt() > headlineIndex }?.let {
                    " • Peaks ~${TimeFormatHelper.formatTime(it.epochSec, timezoneId, use24Hour, locale)}"
                }.orEmpty()
                "${activeFocused.displayName} • $g gr/m³$peakSuffix"
            }
        } else {
            val driversText = when (composite.dominantTypes.size) {
                0 -> when {
                    composite.isPersonalMode && composite.hasActiveUntracked -> {
                        val other = composite.highestUntrackedType?.displayName ?: "other pollen"
                        "Your tracked pollen clear • $other active"
                    }
                    composite.isPersonalMode -> "Your tracked pollen clear"
                    else -> "No pollen currently detected"
                }
                1 -> "Driven by ${composite.dominantTypes[0].displayName}"
                else -> "Driven by ${composite.dominantTypes[0].displayName} & ${composite.dominantTypes[1].displayName}"
            }
            if (timePrefix != null) {
                "$timePrefix • $driversText"
            } else {
                val peakSuffix = peakSeriesPoint?.takeIf { it.value.roundToInt() > headlineIndex }?.let {
                    " • Peaks ~${TimeFormatHelper.formatTime(it.epochSec, timezoneId, use24Hour, locale)}"
                }.orEmpty()
                "$driversText$peakSuffix"
            }
        }
    }

    val groupSummaries = remember(activeValues, pollenSensitivities, effectivePersonal) {
        PollenIndexCalculator.computeGroupSummaries(
            values = activeValues,
            sensitivities = pollenSensitivities,
            personalMode = effectivePersonal,
        )
    }

    val referenceEpoch = selectedHourly?.epochSec ?: nowEpochSec
    val speciesReadings = remember(activeValues, visibleHourly, pollenSensitivities, effectivePersonal, referenceEpoch) {
        PollenIndexCalculator.computeSpeciesReadings(
            values = activeValues,
            upcoming24h = visibleHourly,
            sensitivities = pollenSensitivities,
            personalMode = effectivePersonal,
            referenceEpochSec = referenceEpoch,
        )
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = cardColor),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            // Header row: Title + [Personal | All] + Filter/Personalize button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Pollen",
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (hasProfile) {
                        PollenModeChip(
                            label = "Personal",
                            selected = effectivePersonal,
                            contentColor = contentColor,
                            secondaryContentColor = secondaryContentColor,
                            onClick = { usePersonalMode = true },
                        )
                        PollenModeChip(
                            label = "All",
                            selected = !effectivePersonal,
                            contentColor = contentColor,
                            secondaryContentColor = secondaryContentColor,
                            onClick = { usePersonalMode = false },
                        )
                        Surface(
                            shape = CircleShape,
                            color = contentColor.copy(alpha = 0.10f),
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable(
                                    role = Role.Button,
                                    onClick = onEditAllergies,
                                )
                                .semantics { contentDescription = "Edit pollen allergy profile" },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                AllergyTuneGlyph(
                                    color = contentColor,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = contentColor.copy(alpha = 0.11f),
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onEditAllergies),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                AllergyTuneGlyph(
                                    color = contentColor,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = "Personalize",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = contentColor,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Headline 0–100 index + category label + driver/time subtitle
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = headlineIndex.toString(),
                    style = MaterialTheme.typography.displayMedium,
                    color = headlineColor,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = 6.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = headlineBand.label,
                            style = MaterialTheme.typography.titleMedium,
                            color = contentColor,
                        )
                        if (activeFocused != null) {
                            Surface(
                                shape = CircleShape,
                                color = contentColor.copy(alpha = 0.15f),
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .clickable { focusedSpecies = null },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = activeFocused.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = contentColor,
                                    )
                                    Icon(
                                        imageVector = Icons.Filled.Close,
                                        contentDescription = "Clear species filter",
                                        tint = contentColor,
                                        modifier = Modifier.size(11.dp),
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        text = subtitleText,
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Continuous color-coded 0–100 Pollen Index bar (mirrors AirQualityCard)
            val markerFraction = (headlineIndex / 100f).coerceIn(0f, 1f)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp),
            ) {
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    brush = PollenScaleBrush,
                    cornerRadius = r,
                )
                val outerRadius = minOf(2.5.dp.toPx(), size.height * 0.5f, size.width * 0.5f)
                val innerRadius = outerRadius * (4f / 7f)
                val markerX = if (size.width <= outerRadius * 2f) {
                    size.width * 0.5f
                } else {
                    (markerFraction * size.width).coerceIn(outerRadius, size.width - outerRadius)
                }
                drawCircle(color = Color.White, radius = outerRadius, center = Offset(markerX, size.height / 2f))
                drawCircle(color = Color(0xFF1A1F29), radius = innerRadius, center = Offset(markerX, size.height / 2f))
            }

            // Interactive 24h hourly trend curve
            if (chartSeries.size >= 2) {
                val anchorIndices = remember(chartSeries.size) {
                    computeAnchorIndices(chartSeries.size, desiredCount = 5)
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (activeFocused != null) {
                            "${activeFocused.displayName} Trend (24h)"
                        } else if (effectivePersonal) {
                            "Personal Trend (24h)"
                        } else {
                            "Hourly Trend (24h)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = secondaryContentColor,
                    )
                    if (clampedIndex != 0) {
                        Surface(
                            onClick = { selectIndex(0) },
                            shape = MaterialTheme.shapes.small,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = "Now",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                HourlyPollenChartCanvas(
                    points = chartSeries,
                    anchorIndices = anchorIndices,
                    selectedIndex = clampedIndex,
                    gridColor = contentColor.copy(alpha = 0.14f),
                    indicatorColor = contentColor,
                    onSelectIndex = selectIndex,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(104.dp),
                )
                HourlyPollenTimeAxis(
                    points = chartSeries,
                    anchorIndices = anchorIndices,
                    selectedIndex = clampedIndex,
                    timezoneId = timezoneId,
                    use24Hour = use24Hour,
                    locale = locale,
                    contentColor = contentColor,
                    secondaryContentColor = secondaryContentColor,
                    onSelectIndex = selectIndex,
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 3 Botanical Group overview tiles (Trees / Grass / Weeds)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                groupSummaries.forEach { summary ->
                    PollenGroupTile(
                        summary = summary,
                        contentColor = contentColor,
                        secondaryContentColor = secondaryContentColor,
                        onClick = { expanded = !expanded },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Expandable species breakdown + 4-day outlook
            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = contentColor.copy(alpha = 0.10f))
                    Spacer(modifier = Modifier.height(12.dp))

                    val showGroupedSections = effectivePersonal && speciesReadings.any { it.sensitivity != null }
                    if (showGroupedSections) {
                        val tracked = speciesReadings
                            .filter { it.sensitivity != null }
                            .sortedByDescending { it.effectiveIndex }
                        val others = speciesReadings
                            .filter { it.sensitivity == null }
                            .sortedByDescending { it.rawIndex }

                        PollenSectionHeader(
                            title = "YOUR ALLERGIES",
                            trailing = if (chartSeries.size >= 2) "Tap to plot" else "grains/m³",
                            color = secondaryContentColor,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            tracked.forEach { reading ->
                                PollenSpeciesRow(
                                    reading = reading,
                                    displayIndex = reading.effectiveIndex,
                                    isFocused = focusedSpecies == reading.type,
                                    dimmed = false,
                                    canPlot = chartSeries.size >= 2,
                                    timezoneId = timezoneId,
                                    use24Hour = use24Hour,
                                    locale = locale,
                                    contentColor = contentColor,
                                    secondaryContentColor = secondaryContentColor,
                                    onClick = {
                                        if (chartSeries.size >= 2) {
                                            focusedSpecies = if (focusedSpecies == reading.type) null else reading.type
                                        }
                                    },
                                )
                            }
                        }

                        if (others.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(14.dp))
                            PollenSectionHeader(
                                title = "OTHER POLLEN",
                                trailing = "Standard index",
                                color = secondaryContentColor,
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                others.forEach { reading ->
                                    PollenSpeciesRow(
                                        reading = reading,
                                        displayIndex = reading.rawIndex,
                                        isFocused = focusedSpecies == reading.type,
                                        dimmed = true,
                                        canPlot = chartSeries.size >= 2,
                                        timezoneId = timezoneId,
                                        use24Hour = use24Hour,
                                        locale = locale,
                                        contentColor = contentColor,
                                        secondaryContentColor = secondaryContentColor,
                                        onClick = {
                                            if (chartSeries.size >= 2) {
                                                focusedSpecies = if (focusedSpecies == reading.type) null else reading.type
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    } else {
                        val sortedAll = speciesReadings.sortedByDescending { it.rawIndex }
                        PollenSectionHeader(
                            title = "ALL POLLEN TYPES",
                            trailing = if (chartSeries.size >= 2) "Tap to plot" else "grains/m³",
                            color = secondaryContentColor,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            sortedAll.forEach { reading ->
                                PollenSpeciesRow(
                                    reading = reading,
                                    displayIndex = reading.rawIndex,
                                    isFocused = focusedSpecies == reading.type,
                                    dimmed = false,
                                    canPlot = chartSeries.size >= 2,
                                    timezoneId = timezoneId,
                                    use24Hour = use24Hour,
                                    locale = locale,
                                    contentColor = contentColor,
                                    secondaryContentColor = secondaryContentColor,
                                    onClick = {
                                        if (chartSeries.size >= 2) {
                                            focusedSpecies = if (focusedSpecies == reading.type) null else reading.type
                                        }
                                    },
                                )
                            }
                        }
                    }

                    // 4-Day peak outlook strip
                    if (dailyOutlook.size >= 2) {
                        Spacer(modifier = Modifier.height(16.dp))
                        PollenSectionHeader(
                            title = "${dailyOutlook.size}-DAY OUTLOOK",
                            trailing = if (effectivePersonal) "Personal peak" else "Daily peak",
                            color = secondaryContentColor,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        PollenDailyOutlookStrip(
                            outlook = dailyOutlook,
                            todayDateIso = todayDateIso,
                            locale = locale,
                            contentColor = contentColor,
                            secondaryContentColor = secondaryContentColor,
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = MaterialTheme.shapes.small,
                            color = contentColor.copy(alpha = 0.10f),
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.small)
                                .clickable(role = Role.Button, onClick = onEditAllergies),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                AllergyTuneGlyph(
                                    color = contentColor,
                                    modifier = Modifier.size(12.dp),
                                )
                                Text(
                                    text = if (hasProfile) "Edit allergy profile" else "Set up allergy profile",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = contentColor,
                                )
                            }
                        }
                        Text(
                            text = "CAMS • index 0–100",
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            color = secondaryContentColor.copy(alpha = 0.78f),
                        )
                    }
                }
            }

            // Footer expand/collapse row (matches CompactCurrentMetricsCard)
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button) { expanded = !expanded }
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (expanded) {
                        "Less details"
                    } else if (dailyOutlook.size >= 2) {
                        "All pollen types & ${dailyOutlook.size}-day outlook"
                    } else {
                        "All pollen types & details"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryContentColor.copy(alpha = 0.88f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse pollen details" else "Expand pollen details",
                    tint = secondaryContentColor.copy(alpha = 0.88f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun OffSeasonPollenCard(
    pollen: PollenData,
    pollenSensitivities: Map<PollenType, PollenSensitivity>,
    dailyOutlook: List<PollenDailyOutlook>,
    todayDateIso: String,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onEditAllergies: () -> Unit,
    cardColor: Color,
    contentColor: Color,
    secondaryContentColor: Color,
    locale: Locale,
    modifier: Modifier = Modifier,
) {
    val hasProfile = pollenSensitivities.isNotEmpty()
    val measured = remember(pollen) { pollen.currentMeasuredMap() }
    val nextActiveDay = remember(dailyOutlook, todayDateIso) {
        dailyOutlook.firstOrNull { (it.localDateIso > todayDateIso) && (it.peakIndex > 0) }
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
                    text = "Pollen",
                    style = MaterialTheme.typography.titleMedium,
                    color = contentColor,
                )
                Surface(
                    shape = CircleShape,
                    color = contentColor.copy(alpha = 0.10f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onEditAllergies),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        AllergyTuneGlyph(
                            color = contentColor,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = if (hasProfile) "${pollenSensitivities.size} tracked" else "Personalize",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = contentColor,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Canvas(modifier = Modifier.size(10.dp)) {
                    drawCircle(color = PollenNoneColor.copy(alpha = 0.85f))
                }
                Column {
                    Text(
                        text = "No pollen detected",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                    )
                    val subtitle = if (nextActiveDay != null) {
                        val dayLabel = TimeFormatHelper.formatDayLabel(nextActiveDay.localDateIso, todayDateIso, locale)
                        val driver = nextActiveDay.dominantType?.displayName?.let { " $it" }.orEmpty()
                        "0 gr/m³ next 24h • ${nextActiveDay.band.label}$driver expected $dayLabel"
                    } else {
                        "Off-season • 0 grains/m³ forecast next 24h"
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor,
                    )
                }
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = contentColor.copy(alpha = 0.10f))
                    Spacer(modifier = Modifier.height(10.dp))

                    val typesToShow = PollenType.entries.filter { measured.containsKey(it) }
                        .ifEmpty { PollenType.entries }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        typesToShow.forEach { type ->
                            val sensitivity = pollenSensitivities[type]
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = type.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = if (sensitivity != null) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (!hasProfile || sensitivity != null) contentColor else secondaryContentColor,
                                    )
                                    Text(
                                        text = "${type.group.displayName} • ${type.seasonHint}",
                                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                        color = secondaryContentColor.copy(alpha = 0.78f),
                                    )
                                    if (sensitivity != null) {
                                        SensitivityTag(
                                            sensitivity = sensitivity,
                                            contentColor = contentColor,
                                        )
                                    }
                                }
                                Text(
                                    text = "0 gr/m³",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = secondaryContentColor,
                                )
                            }
                        }
                    }

                    if (dailyOutlook.size >= 2) {
                        Spacer(modifier = Modifier.height(14.dp))
                        PollenSectionHeader(
                            title = "${dailyOutlook.size}-DAY OUTLOOK",
                            trailing = if (hasProfile) "Personal peak" else "Daily peak",
                            color = secondaryContentColor,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        PollenDailyOutlookStrip(
                            outlook = dailyOutlook,
                            todayDateIso = todayDateIso,
                            locale = locale,
                            contentColor = contentColor,
                            secondaryContentColor = secondaryContentColor,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.small)
                    .clickable(role = Role.Button, onClick = onToggleExpanded)
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val count = measured.size.takeIf { it > 0 } ?: PollenType.entries.size
                Text(
                    text = if (expanded) "Less details" else "Show all $count types & seasons",
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryContentColor.copy(alpha = 0.85f),
                )
                Icon(
                    imageVector = if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
                    contentDescription = if (expanded) "Collapse pollen types" else "Show all pollen types",
                    tint = secondaryContentColor.copy(alpha = 0.85f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun PollenModeChip(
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
            .clickable(role = Role.Tab, onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) contentColor else secondaryContentColor,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun PollenGroupTile(
    summary: PollenGroupSummary,
    contentColor: Color,
    secondaryContentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val active = summary.isTracked && summary.hasMeasurements
    val dotColor = if (active) pollenBandColor(summary.band) else secondaryContentColor.copy(alpha = 0.35f)
    val tileAlpha = if (summary.isTracked) 0.09f else 0.045f

    Surface(
        shape = MaterialTheme.shapes.medium,
        color = contentColor.copy(alpha = tileAlpha),
        modifier = modifier
            .clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Canvas(modifier = Modifier.size(7.dp)) {
                    drawCircle(color = dotColor)
                }
                Text(
                    text = summary.group.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (summary.isTracked) secondaryContentColor else secondaryContentColor.copy(alpha = 0.6f),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(
                text = when {
                    !summary.isTracked -> "Not tracked"
                    !summary.hasMeasurements -> "—"
                    else -> summary.band.label
                },
                style = MaterialTheme.typography.titleSmall.copy(fontSize = 13.sp),
                fontWeight = if (summary.isTracked && summary.index > 0) FontWeight.SemiBold else FontWeight.Medium,
                color = if (summary.isTracked) contentColor else secondaryContentColor.copy(alpha = 0.55f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = when {
                    !summary.isTracked -> " "
                    summary.dominantType != null -> summary.dominantType.displayName
                    else -> "0 index"
                },
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = secondaryContentColor.copy(alpha = if (summary.isTracked) 0.85f else 0.0f),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PollenSectionHeader(
    title: String,
    trailing: String,
    color: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.sp,
                letterSpacing = 0.7.sp,
            ),
            fontWeight = FontWeight.SemiBold,
            color = color.copy(alpha = 0.82f),
        )
        Text(
            text = trailing,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
            color = color.copy(alpha = 0.68f),
        )
    }
}

@Composable
private fun PollenSpeciesRow(
    reading: PollenSpeciesReading,
    displayIndex: Int,
    isFocused: Boolean,
    dimmed: Boolean,
    canPlot: Boolean,
    timezoneId: String,
    use24Hour: Boolean,
    locale: Locale,
    contentColor: Color,
    secondaryContentColor: Color,
    onClick: () -> Unit,
) {
    val band = PollenIndexCalculator.bandForIndex(displayIndex)
    val barColor = pollenBandColor(band)
    val textAlpha = if (dimmed) 0.72f else 1f
    val rowBg = when {
        isFocused -> contentColor.copy(alpha = 0.14f)
        else -> contentColor.copy(alpha = if (dimmed) 0.04f else 0.07f)
    }
    val border = if (isFocused) BorderStroke(1.dp, barColor.copy(alpha = 0.75f)) else null

    Surface(
        shape = MaterialTheme.shapes.small,
        color = rowBg,
        border = border,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.small)
            .then(if (canPlot) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = reading.type.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = contentColor.copy(alpha = textAlpha),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!dimmed && reading.sensitivity != null && reading.sensitivity != PollenSensitivity.MODERATE) {
                        SensitivityTag(
                            sensitivity = reading.sensitivity,
                            contentColor = contentColor,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = band.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = barColor.copy(alpha = textAlpha),
                    )
                    val grainsStr = formatGrains(reading.grainsPerM3, locale)
                    val trendSuffix = if (reading.trend != PollenTrend.NONE) " ${reading.trend.glyph}" else ""
                    Text(
                        text = "$grainsStr gr/m³$trendSuffix",
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor.copy(alpha = textAlpha),
                    )
                }
            }

            // Proportional 0–100 sub-index bar
            val fraction = (displayIndex / 100f).coerceIn(0f, 1f)
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp),
            ) {
                val r = CornerRadius(size.height / 2f, size.height / 2f)
                drawRoundRect(
                    color = contentColor.copy(alpha = 0.12f),
                    cornerRadius = r,
                )
                if (fraction > 0f && size.width > 0f) {
                    val minFillWidth = size.height.coerceAtMost(size.width)
                    drawRoundRect(
                        color = barColor.copy(alpha = if (dimmed) 0.65f else 0.95f),
                        size = Size((size.width * fraction).coerceIn(minFillWidth, size.width), size.height),
                        cornerRadius = r,
                    )
                }
            }

            val peakGrains = reading.peakGrains24h
            val peakEpoch = reading.peakEpoch24h
            val subCaption = if ((peakGrains != null) && (peakEpoch != null) &&
                (peakGrains > PollenIndexCalculator.DETECTION_EPSILON)
            ) {
                val peakTime = TimeFormatHelper.formatTime(peakEpoch, timezoneId, use24Hour, locale)
                "${reading.type.group.displayName} • 24h peak ${formatGrains(peakGrains, locale)} gr/m³ at $peakTime"
            } else {
                "${reading.type.group.displayName} • Season ${reading.type.seasonHint}"
            }
            Text(
                text = subCaption,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = secondaryContentColor.copy(alpha = if (dimmed) 0.62f else 0.78f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SensitivityTag(
    sensitivity: PollenSensitivity,
    contentColor: Color,
) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = contentColor.copy(alpha = 0.12f),
    ) {
        Text(
            text = sensitivity.displayName,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
            color = contentColor.copy(alpha = 0.88f),
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
        )
    }
}

@Composable
private fun PollenDailyOutlookStrip(
    outlook: List<PollenDailyOutlook>,
    todayDateIso: String,
    locale: Locale,
    contentColor: Color,
    secondaryContentColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        outlook.forEach { day ->
            val dayColor = pollenBandColor(day.band)
            val label = if (day.localDateIso == todayDateIso) {
                "Today"
            } else {
                runCatching {
                    LocalDate.parse(day.localDateIso).dayOfWeek.getDisplayName(JavaTimeTextStyle.SHORT, locale)
                }.getOrElse {
                    TimeFormatHelper.formatDayLabel(day.localDateIso, todayDateIso, locale)
                }
            }
            Surface(
                shape = MaterialTheme.shapes.small,
                color = contentColor.copy(alpha = 0.07f),
                modifier = Modifier.weight(1f),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = secondaryContentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Canvas(modifier = Modifier.size(6.dp)) {
                            drawCircle(color = dayColor)
                        }
                        Text(
                            text = day.peakIndex.toString(),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = contentColor,
                            maxLines = 1,
                        )
                    }
                    Text(
                        text = day.dominantType?.displayName ?: day.band.label,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = secondaryContentColor.copy(alpha = 0.82f),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

private class CachedPollenAnchor(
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
private fun HourlyPollenChartCanvas(
    points: List<TimestampValue>,
    anchorIndices: List<Int>,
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
            }
            .drawWithCache {
                if (count < 2) {
                    return@drawWithCache onDrawBehind {}
                }
                val padTop = 22.dp.toPx()
                val padBottom = 4.dp.toPx()
                val chartW = (size.width - padHPx * 2f).coerceAtLeast(1f)
                val chartH = (size.height - padTop - padBottom).coerceAtLeast(1f)
                val peak = points.maxOf { it.value }
                val denom = (peak.coerceAtLeast(40.0) * 1.12).coerceAtMost(106.0)

                val xCoords = FloatArray(count) { i -> padHPx + (i.toFloat() / (count - 1).toFloat()) * chartW }
                val yCoords = FloatArray(count) { i ->
                    val norm = (points[i].value / denom).coerceIn(0.0, 1.0)
                    padTop + chartH * (1f - norm.toFloat())
                }
                val pointColors = Array(count) { i ->
                    pollenBandColor(PollenIndexCalculator.bandForIndex(points[i].value.roundToInt()))
                }

                val fillPath = Path().apply {
                    moveTo(xCoords[0], padTop + chartH)
                    for (i in 0 until count) lineTo(xCoords[i], yCoords[i])
                    lineTo(xCoords[count - 1], padTop + chartH)
                    close()
                }

                val labelStyle = TextStyle(
                    color = indicatorColor.copy(alpha = 0.88f),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
                val activeStyle = TextStyle(
                    color = indicatorColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
                val dp6 = 6.dp.toPx()
                val cachedAnchors = anchorIndices.map { idx ->
                    val v = points[idx].value.roundToInt().toString()
                    val cx = xCoords[idx]
                    val cy = yCoords[idx]
                    val normM = textMeasurer.measure(v, labelStyle)
                    val actM = textMeasurer.measure(v, activeStyle)
                    CachedPollenAnchor(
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
                        if (a.idx != activeIdx) {
                            drawCircle(color = a.dotColor, radius = 4f, center = Offset(a.cx, a.cy))
                            drawText(a.normalLabel, topLeft = a.normalPos)
                        } else {
                            drawText(a.activeLabel, topLeft = a.activePos)
                        }
                    }

                    val selX = xCoords[activeIdx]
                    val selY = yCoords[activeIdx]
                    drawLine(
                        color = cursorLineColor,
                        start = Offset(selX, padTop),
                        end = Offset(selX, padTop + chartH),
                        strokeWidth = 2f,
                        pathEffect = PollenDashEffect,
                    )
                    val selCenter = Offset(selX, selY)
                    drawCircle(selectedColor.copy(alpha = 0.30f), 12f, selCenter)
                    drawCircle(indicatorColor, 5.5f, selCenter)
                    drawCircle(selectedColor, 3.5f, selCenter)
                }
            },
    )
}

@Composable
private fun HourlyPollenTimeAxis(
    points: List<TimestampValue>,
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
                    text = if (idx == 0) "Now" else TimeFormatHelper.formatHourShort(pt.epochSec, timezoneId, use24Hour, locale),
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
                placeables[i].placeRelative(leftPx.roundToInt(), 0)
            }
        }
    }
}

/**
 * Crisp 3-line filter/sliders glyph drawn on Canvas (avoids requiring material-icons-extended).
 */
@Composable
private fun AllergyTuneGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val stroke = (size.minDimension * 0.13f).coerceAtLeast(1.4f)
        val knobR = stroke * 1.45f
        val y1 = size.height * 0.25f
        val y2 = size.height * 0.50f
        val y3 = size.height * 0.75f
        val pad = knobR * 0.5f
        val startX = pad
        val endX = size.width - pad

        drawLine(color, Offset(startX, y1), Offset(endX, y1), stroke, cap = StrokeCap.Round)
        drawCircle(color, knobR, Offset(size.width * 0.34f, y1))

        drawLine(color, Offset(startX, y2), Offset(endX, y2), stroke, cap = StrokeCap.Round)
        drawCircle(color, knobR, Offset(size.width * 0.68f, y2))

        drawLine(color, Offset(startX, y3), Offset(endX, y3), stroke, cap = StrokeCap.Round)
        drawCircle(color, knobR, Offset(size.width * 0.42f, y3))
    }
}

private fun formatGrains(value: Double, locale: Locale): String = when {
    !value.isFinite() || value <= PollenIndexCalculator.DETECTION_EPSILON -> "0"
    value < 1.0 -> String.format(locale, "%.1f", value)
    else -> String.format(locale, "%.0f", value)
}

/**
 * Modal bottom sheet opened directly from [PollenCard] to configure the user's personal
 * pollen allergy profile with optional per-species sensitivity.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PollenAllergySheet(
    sensitivities: Map<PollenType, PollenSensitivity>,
    onUpdateSensitivities: ((Map<PollenType, PollenSensitivity>) -> Map<PollenType, PollenSensitivity>) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Pollen Allergy Profile",
                    style = MaterialTheme.typography.headlineSmall,
                )
                if (sensitivities.isNotEmpty()) {
                    TextButton(
                        onClick = { onUpdateSensitivities { emptyMap() } },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    ) {
                        Text("Clear all")
                    }
                }
            }
            Text(
                text = "Turn on the pollen that affects you for a personalized 0–100 index. " +
                    "Not sure how sensitive you are? Leave it on Moderate — adjust only if a pollen hits you harder or lighter. " +
                    "Leave everything off to track all pollen equally.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            PollenAllergyEditorContent(
                sensitivities = sensitivities,
                onUpdateSensitivities = onUpdateSensitivities,
            )
        }
    }
}

/**
 * Reusable grouped pollen sensitivity editor shared by [PollenAllergySheet] and [com.vortessence.weather.ui.settings.SettingsScreen].
 */
@Composable
fun PollenAllergyEditorContent(
    sensitivities: Map<PollenType, PollenSensitivity>,
    onUpdateSensitivities: ((Map<PollenType, PollenSensitivity>) -> Map<PollenType, PollenSensitivity>) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        PollenGroup.entries.forEachIndexed { groupIdx, group ->
            val members = PollenType.entries.filter { it.group == group }
            if (groupIdx > 0) Spacer(modifier = Modifier.height(14.dp))

            val allGroupSelected = members.all { sensitivities.containsKey(it) }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = group.displayName,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (members.size > 1) {
                    val groupLower = group.displayName.lowercase(Locale.ROOT)
                    TextButton(
                        onClick = {
                            onUpdateSensitivities { current ->
                                val next = current.toMutableMap()
                                if (members.all { current.containsKey(it) }) {
                                    members.forEach { next.remove(it) }
                                } else {
                                    members.forEach { type ->
                                        next.putIfAbsent(type, PollenSensitivity.MODERATE)
                                    }
                                }
                                next
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                        modifier = Modifier.height(28.dp),
                    ) {
                        Text(
                            text = if (allGroupSelected) "Clear $groupLower" else "All $groupLower",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }
                }
            }

            members.forEachIndexed { idx, type ->
                if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                val currentSensitivity = sensitivities[type]
                val enabled = currentSensitivity != null

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = enabled,
                                role = Role.Switch,
                                onValueChange = { checked ->
                                    onUpdateSensitivities { current ->
                                        val next = current.toMutableMap()
                                        if (checked) {
                                            next[type] = current[type] ?: PollenSensitivity.MODERATE
                                        } else {
                                            next.remove(type)
                                        }
                                        next
                                    }
                                },
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = type.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                            )
                            Text(
                                text = "Typical season: ${type.seasonHint}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = enabled,
                            onCheckedChange = null,
                        )
                    }

                    AnimatedVisibility(visible = enabled) {
                        val activeSens = currentSensitivity ?: PollenSensitivity.MODERATE
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp, bottom = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Sensitivity",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 2.dp),
                            )
                            PollenSensitivity.entries.forEach { option ->
                                val isSelected = option == activeSens
                                Surface(
                                    onClick = {
                                        onUpdateSensitivities { current ->
                                            val next = current.toMutableMap()
                                            next[type] = option
                                            next
                                        }
                                    },
                                    shape = CircleShape,
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    border = if (isSelected) {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f))
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = option.displayName,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.onSecondaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        textAlign = TextAlign.Center,
                                        maxLines = 1,
                                        modifier = Modifier.padding(vertical = 6.dp),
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

// ─── Compose Previews (for inspecting active spring & winter off-season states anytime) ───

private const val PREVIEW_SPRING_EPOCH_SEC = 1_776_240_000L // April spring morning (10:00 CEST)

private fun sampleSpringPollenData(): PollenData {
    val baseEpochSec = PREVIEW_SPRING_EPOCH_SEC
    val hourly = List(96) { h ->
        val day = h / 24
        val hourOfDay = (10 + h) % 24
        val diurnal = (0.35 + 0.65 * sin(((hourOfDay - 6).coerceIn(0, 16) / 16.0) * Math.PI))
            .coerceIn(0.2, 1.0)
        val dayScale = when (day) {
            0 -> 1.0
            1 -> 1.25
            2 -> 0.55
            else -> 0.25
        }
        HourlyPollenPoint(
            epochSec = baseEpochSec + h * 3600L,
            alder = (12.0 * diurnal * dayScale).coerceAtLeast(0.0),
            birch = (145.0 * diurnal * dayScale).coerceAtLeast(0.0),
            olive = 0.0,
            grass = (24.0 * diurnal * dayScale).coerceAtLeast(0.0),
            mugwort = 0.0,
            ragweed = 0.0,
        )
    }
    return PollenData(
        fetchedAtEpochSec = baseEpochSec,
        alder = 8.0,
        birch = 112.0,
        olive = 0.0,
        grass = 18.0,
        mugwort = 0.0,
        ragweed = 0.0,
        hourly = hourly,
        sourceName = "Open-Meteo / CAMS",
    )
}

@Preview(showBackground = true, backgroundColor = 0xFF1A2842, widthDp = 390)
@Composable
private fun PollenCardSpringPersonalPreview() {
    WeatherTheme(reducedMotion = true) {
        Box(
            modifier = Modifier
                .background(Color(0xFF1A2842))
                .padding(16.dp),
        ) {
            PollenCard(
                pollen = sampleSpringPollenData(),
                nowEpochSec = PREVIEW_SPRING_EPOCH_SEC,
                timezoneId = "Europe/Berlin",
                units = UnitPreferences(),
                pollenSensitivities = mapOf(
                    PollenType.BIRCH to PollenSensitivity.SEVERE,
                    PollenType.GRASS to PollenSensitivity.MODERATE,
                ),
                onEditAllergies = {},
                cardColor = Color(0xFF223454),
                contentColor = Color.White,
                secondaryContentColor = Color.White.copy(alpha = 0.72f),
                use24HourOverride = true,
                localeOverride = Locale.ENGLISH,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF1A2842, widthDp = 390, heightDp = 1150)
@Composable
private fun PollenCardSpringExpandedPreview() {
    WeatherTheme(reducedMotion = true) {
        Box(
            modifier = Modifier
                .background(Color(0xFF1A2842))
                .padding(16.dp),
        ) {
            PollenCard(
                pollen = sampleSpringPollenData(),
                nowEpochSec = PREVIEW_SPRING_EPOCH_SEC,
                timezoneId = "Europe/Berlin",
                units = UnitPreferences(),
                pollenSensitivities = mapOf(
                    PollenType.BIRCH to PollenSensitivity.SEVERE,
                    PollenType.GRASS to PollenSensitivity.MODERATE,
                ),
                onEditAllergies = {},
                cardColor = Color(0xFF223454),
                contentColor = Color.White,
                secondaryContentColor = Color.White.copy(alpha = 0.72f),
                use24HourOverride = true,
                localeOverride = Locale.ENGLISH,
                initialExpanded = true,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF1A2842, widthDp = 390)
@Composable
private fun PollenCardGeneralModePreview() {
    WeatherTheme(reducedMotion = true) {
        Box(
            modifier = Modifier
                .background(Color(0xFF1A2842))
                .padding(16.dp),
        ) {
            PollenCard(
                pollen = sampleSpringPollenData(),
                nowEpochSec = PREVIEW_SPRING_EPOCH_SEC,
                timezoneId = "Europe/Berlin",
                units = UnitPreferences(),
                pollenSensitivities = emptyMap(),
                onEditAllergies = {},
                cardColor = Color(0xFF223454),
                contentColor = Color.White,
                secondaryContentColor = Color.White.copy(alpha = 0.72f),
                use24HourOverride = true,
                localeOverride = Locale.ENGLISH,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF182235, widthDp = 390)
@Composable
private fun PollenCardWinterOffSeasonPreview() {
    val base = 1_796_565_600L // December
    val winterPollen = PollenData(
        fetchedAtEpochSec = base,
        alder = 0.0,
        birch = 0.0,
        grass = 0.0,
        mugwort = 0.0,
        olive = 0.0,
        ragweed = 0.0,
        hourly = List(72) { h ->
            HourlyPollenPoint(
                epochSec = base + h * 3600L,
                alder = 0.0,
                birch = 0.0,
                grass = 0.0,
                mugwort = 0.0,
                olive = 0.0,
                ragweed = 0.0,
            )
        },
    )
    WeatherTheme(reducedMotion = true) {
        Box(
            modifier = Modifier
                .background(Color(0xFF182235))
                .padding(16.dp),
        ) {
            PollenCard(
                pollen = winterPollen,
                nowEpochSec = base,
                timezoneId = "Europe/Berlin",
                units = UnitPreferences(),
                pollenSensitivities = mapOf(PollenType.BIRCH to PollenSensitivity.MODERATE),
                onEditAllergies = {},
                cardColor = Color(0xFF212D44),
                contentColor = Color.White,
                secondaryContentColor = Color.White.copy(alpha = 0.72f),
                use24HourOverride = true,
                localeOverride = Locale.ENGLISH,
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 390)
@Composable
private fun PollenAllergyEditorPreview() {
    WeatherTheme(reducedMotion = true) {
        Surface(modifier = Modifier.padding(16.dp)) {
            PollenAllergyEditorContent(
                sensitivities = mapOf(
                    PollenType.BIRCH to PollenSensitivity.SEVERE,
                    PollenType.GRASS to PollenSensitivity.MODERATE,
                    PollenType.RAGWEED to PollenSensitivity.MILD,
                ),
                onUpdateSensitivities = {},
            )
        }
    }
}
