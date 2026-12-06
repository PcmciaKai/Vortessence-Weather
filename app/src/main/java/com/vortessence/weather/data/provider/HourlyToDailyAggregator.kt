package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.data.science.MeteorologyMath
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Aggregates hourly (or multi-hourly, e.g. 6h MET Norway) points into daily summaries.
 * Properly scales per-hour precipitation rates by each sample's time-step duration so
 * 6-hourly distant forecast steps accumulate accurately.
 */
object HourlyToDailyAggregator {

    /**
     * Minimum effective forecast coverage required on the final calendar day when aggregating
     * multi-day timeseries. Drops partial trailing spillover days (e.g. UTC-to-local midnight
     * crossings or MET Norway's terminal instant without a next_6_hours interval) so they never
     * spawn sparse extra days or skew the last day's min/max temperature and precipitation sum.
     */
    private const val MIN_TRAILING_DAY_COVERAGE_HOURS = 18.0

    fun aggregate(
        hourly: List<RawHourlyPoint>,
        timezoneId: String,
    ): List<RawDailyPoint> {
        if (hourly.isEmpty()) return emptyList()
        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val sorted = hourly.sortedBy { it.epochSec }
        val lastPoint = sorted.last()

        // Compute effective step duration (hours) for each sample from spacing to the next point.
        val stepHoursByEpoch = HashMap<Long, Double>(sorted.size)
        for (i in sorted.indices) {
            val current = sorted[i]
            val next = sorted.getOrNull(i + 1)
            val prev = sorted.getOrNull(i - 1)
            val rawDiffSec = when {
                next != null -> next.epochSec - current.epochSec
                prev != null -> current.epochSec - prev.epochSec
                else -> 3600L
            }
            val hours = (rawDiffSec / 3600.0).coerceIn(1.0, 12.0)
            stepHoursByEpoch[current.epochSec] = hours
        }

        val grouped = linkedMapOf<LocalDate, MutableList<RawHourlyPoint>>()
        for (point in sorted) {
            val date = Instant.ofEpochSecond(point.epochSec).atZone(zone).toLocalDate()
            grouped.getOrPut(date) { mutableListOf() } += point
        }

        val sortedEntries = grouped.entries.sortedBy { it.key }
        return sortedEntries.mapIndexedNotNull { index, (date, points) ->
            if (points.isEmpty()) return@mapIndexedNotNull null

            // Never drop Today (index 0) late at night or single-day datasets, only incomplete
            // trailing days at the end of a multi-day forecast horizon.
            if (index == sortedEntries.lastIndex && sortedEntries.size > 1) {
                val coveredHours = points.sumOf { pt ->
                    // Providers such as MET Norway emit a bare terminal instant with no forward
                    // next_1_hours / next_6_hours summary block; do not count it as a 6h interval.
                    val isBareTerminalInstant = pt === lastPoint &&
                        pt.condition == WeatherCondition.UNKNOWN &&
                        pt.precipitationMm == null &&
                        pt.precipitationProbabilityPercent == null
                    if (isBareTerminalInstant) 0.0 else (stepHoursByEpoch[pt.epochSec] ?: 1.0)
                }
                if (coveredHours < MIN_TRAILING_DAY_COVERAGE_HOURS) {
                    return@mapIndexedNotNull null
                }
            }

            val temps = points.map { it.temperatureC }.filter { it.isFinite() }
            if (temps.isEmpty()) return@mapIndexedNotNull null

            val apparentTemps = points.mapNotNull { it.apparentTemperatureC }.filter { it.isFinite() }
            val precipProbs = points.mapNotNull { it.precipitationProbabilityPercent }.filter { it.isFinite() }
            val precipTotal = points.mapNotNull { pt ->
                val mmPerHour = pt.precipitationMm?.takeIf { it.isFinite() } ?: return@mapNotNull null
                val stepHours = pt.precipitationIntervalHours?.takeIf { it.isFinite() && it > 0.0 }
                    ?: stepHoursByEpoch[pt.epochSec]
                    ?: 1.0
                mmPerHour * stepHours
            }.takeIf { it.isNotEmpty() }?.sum()

            val windSpeeds = points.mapNotNull { it.windSpeedKmh }.filter { it.isFinite() }
            val windGusts = points.mapNotNull { it.windGustKmh }.filter { it.isFinite() }
            val uvs = points.mapNotNull { it.uvIndex }.filter { it.isFinite() }
            val windDirs = points.mapNotNull { it.windDirectionDeg?.let { deg -> deg to 1.0 } }

            val conditionPool = points.filter { it.isDay == true }.ifEmpty { points }
            val representativeCondition = pickDominantCondition(conditionPool.map { it.condition })

            RawDailyPoint(
                localDateIso = date.toString(),
                epochSec = date.atStartOfDay(zone).toEpochSecond(),
                condition = representativeCondition,
                temperatureMinC = temps.min(),
                temperatureMaxC = temps.max(),
                apparentTemperatureMinC = apparentTemps.minOrNull(),
                apparentTemperatureMaxC = apparentTemps.maxOrNull(),
                precipitationProbabilityMaxPercent = precipProbs.maxOrNull(),
                precipitationSumMm = precipTotal,
                windSpeedMaxKmh = windSpeeds.maxOrNull(),
                windGustMaxKmh = windGusts.maxOrNull(),
                windDirectionDominantDeg = MeteorologyMath.weightedCircularMeanDeg(windDirs),
                uvIndexMax = uvs.maxOrNull(),
            )
        }
    }

    private fun pickDominantCondition(conditions: List<WeatherCondition>): WeatherCondition {
        val known = conditions.filter { it != WeatherCondition.UNKNOWN }
        if (known.isEmpty()) return WeatherCondition.UNKNOWN
        val scores = linkedMapOf<WeatherCondition, Double>()
        for (c in known) {
            val weight = when {
                c.isSevere -> 3.0
                c.isPrecipitation -> 2.0
                else -> 1.0
            }
            scores[c] = (scores[c] ?: 0.0) + weight
        }
        return scores.maxBy { it.value }.key
    }
}
