package com.vortessence.weather.data.science

import com.vortessence.weather.core.model.HourlyPollenPoint
import com.vortessence.weather.core.model.PollenData
import com.vortessence.weather.core.model.PollenGroup
import com.vortessence.weather.core.model.PollenSensitivity
import com.vortessence.weather.core.model.PollenType
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

enum class PollenRiskBand(val label: String) {
    NONE("None"),
    LOW("Low"),
    MODERATE("Moderate"),
    HIGH("High"),
    VERY_HIGH("Very High"),
}

enum class PollenTrend(val glyph: String) {
    RISING("↗"),
    STEADY("→"),
    FALLING("↘"),
    NONE(""),
}

data class PollenCompositeSummary(
    val index: Int,
    val band: PollenRiskBand,
    val dominantTypes: List<PollenType>,
    val isPersonalMode: Boolean,
    val hasActiveUntracked: Boolean,
    val highestUntrackedType: PollenType?,
)

data class PollenGroupSummary(
    val group: PollenGroup,
    val index: Int,
    val band: PollenRiskBand,
    val dominantType: PollenType?,
    val isTracked: Boolean,
    val hasMeasurements: Boolean,
)

data class PollenSpeciesReading(
    val type: PollenType,
    val grainsPerM3: Double,
    val rawIndex: Int,
    val effectiveIndex: Int,
    val band: PollenRiskBand,
    val sensitivity: PollenSensitivity?,
    val peakGrains24h: Double?,
    val peakEpoch24h: Long?,
    val trend: PollenTrend,
)

data class PollenDailyOutlook(
    val localDateIso: String,
    val epochSec: Long,
    val peakIndex: Int,
    val band: PollenRiskBand,
    val dominantType: PollenType?,
    val peakEpochSec: Long?,
)

/**
 * Pure scientific calculator converting raw pollen counts (grains/m³) into normalized
 * AQI-style 0–100 sub-indices using species-specific thresholds and optional per-species
 * personal allergy sensitivities.
 */
object PollenIndexCalculator {

    const val DETECTION_EPSILON = 0.05

    private data class ScoredSpecies(
        val type: PollenType,
        val index: Int,
        val unroundedScore: Double,
        val grains: Double,
    )

    fun bandForIndex(index: Int): PollenRiskBand = when {
        index <= 0 -> PollenRiskBand.NONE
        index <= 25 -> PollenRiskBand.LOW
        index <= 50 -> PollenRiskBand.MODERATE
        index <= 75 -> PollenRiskBand.HIGH
        else -> PollenRiskBand.VERY_HIGH
    }

    /**
     * Maps raw concentration (grains/m³) onto a piecewise-linear 0–100 scale using each
     * species' biological allergenicity thresholds.
     *
     * Any concentration strictly above [DETECTION_EPSILON] produces at least 1.0 (Low) so
     * trace detectable pollen is distinct from zero ("None").
     */
    fun rawSubIndex(type: PollenType, grainsPerM3: Double): Double {
        if (!grainsPerM3.isFinite() || grainsPerM3 <= DETECTION_EPSILON) return 0.0
        return when {
            grainsPerM3 <= type.lowMax -> {
                1.0 + (grainsPerM3 / type.lowMax) * 24.0
            }
            grainsPerM3 <= type.moderateMax -> {
                25.0 + ((grainsPerM3 - type.lowMax) / (type.moderateMax - type.lowMax)) * 25.0
            }
            grainsPerM3 <= type.highMax -> {
                50.0 + ((grainsPerM3 - type.moderateMax) / (type.highMax - type.moderateMax)) * 25.0
            }
            grainsPerM3 <= type.veryHighRef -> {
                75.0 + ((grainsPerM3 - type.highMax) / (type.veryHighRef - type.highMax)) * 25.0
            }
            else -> 100.0
        }.coerceIn(0.0, 100.0)
    }

    fun subIndex(
        type: PollenType,
        grainsPerM3: Double,
        sensitivity: PollenSensitivity = PollenSensitivity.MODERATE,
    ): Int {
        val raw = rawSubIndex(type, grainsPerM3)
        if (raw <= 0.0) return 0
        return (raw * sensitivity.multiplier).roundToInt().coerceIn(1, 100)
    }

    /**
     * Computes an AQI-style dominant-allergen composite index (0–100).
     * When [personalMode] is true and [sensitivities] is non-empty, only tracked species
     * contribute and each is scaled by its configured [PollenSensitivity].
     */
    fun computeComposite(
        values: Map<PollenType, Double>,
        sensitivities: Map<PollenType, PollenSensitivity>,
        personalMode: Boolean,
    ): PollenCompositeSummary {
        val usePersonal = personalMode && sensitivities.isNotEmpty()
        val scoredActive = buildList {
            for (type in PollenType.entries) {
                val grains = values[type]?.takeIf { it.isFinite() } ?: continue
                if (usePersonal && !sensitivities.containsKey(type)) continue
                val sensitivity = if (usePersonal) sensitivities[type] ?: PollenSensitivity.MODERATE else PollenSensitivity.MODERATE
                val unrounded = rawSubIndex(type, grains) * sensitivity.multiplier
                add(
                    ScoredSpecies(
                        type = type,
                        index = subIndex(type, grains, sensitivity),
                        unroundedScore = unrounded,
                        grains = grains,
                    ),
                )
            }
        }

        val maxIndex = scoredActive.maxOfOrNull { it.index } ?: 0
        val drivers = if (maxIndex <= 0) {
            emptyList()
        } else {
            scoredActive
                .filter { it.index > 0 && (it.index == maxIndex || (it.index >= 26 && it.index >= maxIndex - 15)) }
                .sortedWith(
                    compareByDescending<ScoredSpecies> { it.index }
                        .thenByDescending { it.unroundedScore }
                        .thenByDescending { it.grains },
                )
                .map { it.type }
                .take(2)
        }

        var highestUntrackedType: PollenType? = null
        var highestUntrackedIndex = 0
        var highestUntrackedRaw = 0.0
        var highestUntrackedGrains = 0.0
        if (usePersonal) {
            for (type in PollenType.entries) {
                if (sensitivities.containsKey(type)) continue
                val grains = values[type]?.takeIf { it.isFinite() } ?: continue
                val idx = subIndex(type, grains, PollenSensitivity.MODERATE)
                val raw = rawSubIndex(type, grains)
                if ((idx > highestUntrackedIndex) ||
                    ((idx == highestUntrackedIndex) && (idx > 0) &&
                        ((raw > highestUntrackedRaw) || ((raw == highestUntrackedRaw) && (grains > highestUntrackedGrains))))
                ) {
                    highestUntrackedIndex = idx
                    highestUntrackedRaw = raw
                    highestUntrackedGrains = grains
                    highestUntrackedType = type
                }
            }
        }

        return PollenCompositeSummary(
            index = maxIndex,
            band = bandForIndex(maxIndex),
            dominantTypes = drivers,
            isPersonalMode = usePersonal,
            hasActiveUntracked = highestUntrackedIndex > 0,
            highestUntrackedType = highestUntrackedType,
        )
    }

    /**
     * Summarizes each of the three canonical botanical groups (Trees, Grass, Weeds).
     */
    fun computeGroupSummaries(
        values: Map<PollenType, Double>,
        sensitivities: Map<PollenType, PollenSensitivity>,
        personalMode: Boolean,
    ): List<PollenGroupSummary> {
        val usePersonal = personalMode && sensitivities.isNotEmpty()
        return PollenGroup.entries.map { group ->
            val members = PollenType.entries.filter { it.group == group }
            val trackedMembers = if (usePersonal) members.filter { sensitivities.containsKey(it) } else members
            val isTracked = trackedMembers.isNotEmpty()
            val measuredMembers = trackedMembers.mapNotNull { type ->
                val grains = values[type]?.takeIf { it.isFinite() } ?: return@mapNotNull null
                val sens = if (usePersonal) sensitivities[type] ?: PollenSensitivity.MODERATE else PollenSensitivity.MODERATE
                ScoredSpecies(
                    type = type,
                    index = subIndex(type, grains, sens),
                    unroundedScore = rawSubIndex(type, grains) * sens.multiplier,
                    grains = grains,
                )
            }
            val top = measuredMembers.maxWithOrNull(
                compareBy<ScoredSpecies> { it.index }
                    .thenBy { it.unroundedScore }
                    .thenBy { it.grains },
            )
            val idx = top?.index ?: 0
            PollenGroupSummary(
                group = group,
                index = idx,
                band = bandForIndex(idx),
                dominantType = if (idx > 0) top?.type else null,
                isTracked = isTracked,
                hasMeasurements = measuredMembers.isNotEmpty(),
            )
        }
    }

    /**
     * Builds detailed readings per measured species, including 24h peak and near-term trend.
     */
    fun computeSpeciesReadings(
        values: Map<PollenType, Double>,
        upcoming24h: List<HourlyPollenPoint>,
        sensitivities: Map<PollenType, PollenSensitivity>,
        personalMode: Boolean,
        referenceEpochSec: Long,
    ): List<PollenSpeciesReading> {
        val usePersonal = personalMode && sensitivities.isNotEmpty()
        return PollenType.entries.mapNotNull { type ->
            val grains = values[type] ?: return@mapNotNull null
            val sensitivity = sensitivities[type]
            val rawIdx = subIndex(type, grains, PollenSensitivity.MODERATE)
            val effIdx = if (usePersonal && sensitivity != null) {
                subIndex(type, grains, sensitivity)
            } else {
                rawIdx
            }

            var peakGrains: Double? = null
            var peakEpoch: Long? = null
            val futureWindow = mutableListOf<Double>()
            for (pt in upcoming24h) {
                val v = pt.valueFor(type)?.takeIf { it.isFinite() } ?: continue
                if (peakGrains == null || v > peakGrains) {
                    peakGrains = v
                    peakEpoch = pt.epochSec
                }
                if (pt.epochSec in (referenceEpochSec + 1L)..(referenceEpochSec + 4 * 3600L)) {
                    futureWindow += v
                }
            }
            // Ensure displayed 24h peak is never lower than the active reading at referenceEpochSec
            // (e.g. when live current reading slightly exceeds interpolated start-of-hour points).
            if ((peakGrains != null) && (grains > peakGrains)) {
                peakGrains = grains
                peakEpoch = referenceEpochSec
            }

            val trend = computeTrend(type, grains, futureWindow)

            PollenSpeciesReading(
                type = type,
                grainsPerM3 = grains,
                rawIndex = rawIdx,
                effectiveIndex = effIdx,
                band = bandForIndex(effIdx),
                sensitivity = sensitivity,
                peakGrains24h = peakGrains,
                peakEpoch24h = peakEpoch,
                trend = trend,
            )
        }
    }

    fun computeTrend(
        type: PollenType,
        currentGrains: Double,
        nextHoursGrains: List<Double>,
    ): PollenTrend {
        if (nextHoursGrains.isEmpty()) return PollenTrend.NONE
        val futureAvg = nextHoursGrains.average()
        if (currentGrains <= DETECTION_EPSILON && futureAvg <= DETECTION_EPSILON) return PollenTrend.NONE
        val curIdx = rawSubIndex(type, currentGrains)
        val futIdx = rawSubIndex(type, futureAvg)
        val delta = futIdx - curIdx
        return when {
            delta >= 4.0 -> PollenTrend.RISING
            delta <= -4.0 -> PollenTrend.FALLING
            else -> PollenTrend.STEADY
        }
    }

    /**
     * Computes up to [maxDays] daily peak risk entries from multi-day hourly pollen data.
     */
    fun computeDailyOutlook(
        hourly: List<HourlyPollenPoint>,
        timezoneId: String,
        todayDateIso: String,
        sensitivities: Map<PollenType, PollenSensitivity>,
        personalMode: Boolean,
        maxDays: Int = 4,
    ): List<PollenDailyOutlook> {
        if (hourly.isEmpty()) return emptyList()
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val byDate = linkedMapOf<LocalDate, MutableList<HourlyPollenPoint>>()
        for (pt in hourly) {
            val date = Instant.ofEpochSecond(pt.epochSec).atZone(zone).toLocalDate()
            if (date.toString() < todayDateIso) continue
            byDate.getOrPut(date) { mutableListOf() } += pt
        }
        return byDate.entries
            .sortedBy { it.key }
            .take(maxDays)
            .map { (date, points) ->
                var bestIndex = 0
                var bestUnrounded = 0.0
                var bestGrains = 0.0
                var bestType: PollenType? = null
                var bestEpoch: Long? = null
                for (pt in points) {
                    val map = pt.measuredMap()
                    val summary = computeComposite(map, sensitivities, personalMode)
                    val topType = summary.dominantTypes.firstOrNull()
                    val topGrains = topType?.let { map[it] } ?: 0.0
                    val topMult = if (summary.isPersonalMode && topType != null) {
                        (sensitivities[topType] ?: PollenSensitivity.MODERATE).multiplier
                    } else {
                        1.0
                    }
                    val topUnrounded = topType?.let { rawSubIndex(it, topGrains) * topMult } ?: 0.0
                    val isBetter = (summary.index > bestIndex) ||
                        ((summary.index == bestIndex) && (summary.index > 0) &&
                            ((topUnrounded > bestUnrounded) ||
                                ((topUnrounded == bestUnrounded) && (topGrains > bestGrains)))) ||
                        ((bestEpoch == null) && (summary.index == 0))
                    if (isBetter) {
                        bestIndex = summary.index
                        bestUnrounded = topUnrounded
                        bestGrains = topGrains
                        bestType = topType
                        bestEpoch = pt.epochSec
                    }
                }
                PollenDailyOutlook(
                    localDateIso = date.toString(),
                    epochSec = date.atStartOfDay(zone).toEpochSecond(),
                    peakIndex = bestIndex,
                    band = bandForIndex(bestIndex),
                    dominantType = if (bestIndex > 0) bestType else null,
                    peakEpochSec = if (bestIndex > 0) bestEpoch else null,
                )
            }
    }

    /**
     * True when all measured pollen values right now and across the next 24h are effectively zero
     * (typical off-season / winter condition).
     */
    fun isOffSeason(
        pollen: PollenData,
        upcoming24h: List<HourlyPollenPoint>,
    ): Boolean {
        val currentHasPollen = pollen.currentMeasuredMap().values.any { it > DETECTION_EPSILON }
        if (currentHasPollen) return false
        return upcoming24h.none { pt ->
            pt.measuredMap().values.any { it > DETECTION_EPSILON }
        }
    }
}
