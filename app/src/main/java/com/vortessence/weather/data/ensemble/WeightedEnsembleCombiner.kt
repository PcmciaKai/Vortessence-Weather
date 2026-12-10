package com.vortessence.weather.data.ensemble

import com.vortessence.weather.core.model.AirQualityData
import com.vortessence.weather.core.model.CurrentWeather
import com.vortessence.weather.core.model.DailyPoint
import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.HourlyPoint
import com.vortessence.weather.core.model.ModelLineage
import com.vortessence.weather.core.model.PollenData
import com.vortessence.weather.core.model.PressureTrend
import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.model.WeatherSnapshot
import com.vortessence.weather.core.model.WeatherWarning
import com.vortessence.weather.data.provider.MetNorwayProvider
import com.vortessence.weather.data.provider.ProviderForecast
import com.vortessence.weather.data.provider.RawCurrentWeather
import com.vortessence.weather.data.provider.RawDailyPoint
import com.vortessence.weather.data.provider.RawHourlyPoint
import com.vortessence.weather.data.science.MeteorologyMath
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Combines normalized forecasts from one or more weather providers into a single
 * scientific ensemble snapshot using:
 * - Per-variable **lineage-balanced weighting** (models sharing a numerical family such as
 *   ECMWF IFS + AIFS or DWD ICON + MeteoSwiss ICON-CH split voting mass only among members
 *   contributing to that variable/timestep, preventing double-counting).
 * - **Weighted median** central value with both exact raw min–max variation envelopes and
 *   lineage-balanced weighted standard deviations (`±1σ`).
 * - **Hierarchical 3-tier weather condition consensus** (`PRECIPITATION` vs `NON_PRECIPITATION`
 *   → semantic sub-group → leaf code, deriving `SKY` states from consensus cloud cover when available).
 */
object WeightedEnsembleCombiner {

    /** Maximum number of calendar days exposed in the daily ensemble forecast (today + 9 days). */
    const val MAX_DAILY_FORECAST_DAYS = 10

    fun combine(
        place: WeatherPlace,
        forecasts: List<ProviderForecast>,
        weights: Map<WeatherProviderId, Double>,
        nowEpochSec: Long,
        airQuality: AirQualityData? = null,
        pollen: PollenData? = null,
        warnings: List<WeatherWarning> = emptyList(),
        lineageBalancing: Boolean = true,
    ): WeatherSnapshot {
        require(forecasts.isNotEmpty()) { "At least one ProviderForecast is required." }

        val userWeights: Map<WeatherProviderId, Double> = forecasts.associate { forecast ->
            val raw = weights[forecast.providerId]
            val valid = if (raw != null && raw.isFinite() && raw > 0.0) raw else 1.0
            forecast.providerId to valid
        }

        val isNordicOrArctic = MetNorwayProvider.isNordicOrArctic(place)
        val lineageOf: (WeatherProviderId) -> ModelLineage = { pid ->
            if (pid == WeatherProviderId.MET_NORWAY && !isNordicOrArctic) {
                // Outside the Nordic/Arctic MEPS domain, api.met.no serves ECMWF IFS HRES.
                ModelLineage.ECMWF
            } else {
                pid.lineage
            }
        }

        val config = CombineConfig(
            userWeights = userWeights,
            lineageBalancing = lineageBalancing,
            lineageOf = lineageOf,
        )

        val timezoneId = forecasts.firstNotNullOfOrNull { it.timezoneId?.takeIf(String::isNotBlank) }
            ?: place.timezoneId.takeIf(String::isNotBlank)
            ?: "UTC"

        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val utcOffsetSeconds = forecasts.firstNotNullOfOrNull { it.utcOffsetSeconds }
            ?: zone.rules.getOffset(Instant.ofEpochSecond(nowEpochSec)).totalSeconds

        val todayLocalDate = Instant.ofEpochSecond(nowEpochSec).atZone(zone).toLocalDate().toString()
        val combinedHourly = combineHourly(forecasts, config, nowEpochSec)
        val combinedDaily = combineDaily(forecasts, config, minLocalDateIso = todayLocalDate)
        val combinedCurrent = combineCurrent(
            forecasts = forecasts,
            config = config,
            combinedHourly = combinedHourly,
            nowEpochSec = nowEpochSec,
        )

        val todayIndex = combinedDaily.indexOfFirst { it.localDateIso == todayLocalDate }
            .takeIf { it >= 0 } ?: 0
        val today = combinedDaily.getOrNull(todayIndex)
        val tomorrow = combinedDaily.getOrNull(todayIndex + 1)

        val sunMoon = MeteorologyMath.buildSunMoonData(
            nowEpochSec = nowEpochSec,
            sunriseEpochSec = today?.sunriseEpochSec,
            sunsetEpochSec = today?.sunsetEpochSec,
            daylightDurationSec = today?.daylightDurationSec,
            tomorrowDaylightDurationSec = tomorrow?.daylightDurationSec,
            latitude = place.latitude,
            longitude = place.longitude,
            timezoneId = zone.id,
        )

        return WeatherSnapshot(
            placeId = place.id,
            timezoneId = zone.id,
            utcOffsetSeconds = utcOffsetSeconds,
            fetchedAtEpochSec = nowEpochSec,
            activeProviders = forecasts.map { it.providerId },
            current = combinedCurrent,
            hourly = combinedHourly,
            daily = combinedDaily,
            airQuality = airQuality,
            pollen = pollen?.takeIf { it.hasAnyMeasurement },
            sunMoon = sunMoon,
            warnings = warnings,
        )
    }

    /**
     * Floors [epochSec] down to the nearest hourly boundary matching the sub-hour UTC [phaseSec]
     * (for example, `0` for whole-hour UTC grids or `1800` for `:30` grids in fractional offsets).
     */
    internal fun floorToHourPhase(epochSec: Long, phaseSec: Long): Long {
        val normalizedPhase = Math.floorMod(phaseSec, 3600L)
        return Math.floorDiv(epochSec - normalizedPhase, 3600L) * 3600L + normalizedPhase
    }

    /**
     * Returns the most frequent `epochSec mod 3600` value in [epochs] (breaking ties toward the
     * smallest remainder, defaulting to `0L`), avoiding backward truncation of fractional-hour
     * local top-of-hour feeds onto `:00 UTC`.
     */
    internal fun dominantHourPhaseSec(epochs: Sequence<Long>): Long {
        val counts = HashMap<Long, Int>()
        for (epoch in epochs) {
            val phase = Math.floorMod(epoch, 3600L)
            counts[phase] = (counts[phase] ?: 0) + 1
        }
        return counts.entries
            .minWithOrNull(compareByDescending<Map.Entry<Long, Int>> { it.value }.thenBy { it.key })
            ?.key ?: 0L
    }

    /**
     * Adjusts weights among the currently contributing [providers] so multiple variants sharing a
     * [ModelLineage] split the family's average user weight rather than double-voting.
     * A lone active contributor in its family always keeps 100% of its user weight.
     */
    internal fun effectiveWeightsFor(
        providers: Collection<WeatherProviderId>,
        userWeights: Map<WeatherProviderId, Double>,
        lineageBalancing: Boolean,
        lineageOf: (WeatherProviderId) -> ModelLineage = { it.lineage },
    ): Map<WeatherProviderId, Double> {
        if (!lineageBalancing || providers.size <= 1) {
            return providers.associateWith { pid ->
                userWeights[pid]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            }
        }
        val countsByLineage = HashMap<ModelLineage, Int>(providers.size)
        for (pid in providers) {
            val lineage = lineageOf(pid)
            countsByLineage[lineage] = (countsByLineage[lineage] ?: 0) + 1
        }
        return providers.associateWith { pid ->
            val raw = userWeights[pid]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            val count = countsByLineage[lineageOf(pid)] ?: 1
            raw / count.toDouble()
        }
    }

    internal fun combineScalar(
        values: Map<WeatherProviderId, Double>,
        weights: Map<WeatherProviderId, Double>,
        lineageBalancing: Boolean = false,
        lineageOf: (WeatherProviderId) -> ModelLineage = { it.lineage },
    ): EnsembleValue? {
        val finite = linkedMapOf<WeatherProviderId, Double>()
        for ((provider, value) in values) {
            if (value.isFinite()) {
                finite[provider] = value
            }
        }
        if (finite.isEmpty()) return null

        val effWeights = effectiveWeightsFor(
            providers = finite.keys,
            userWeights = weights,
            lineageBalancing = lineageBalancing,
            lineageOf = lineageOf,
        )

        var minVal = Double.POSITIVE_INFINITY
        var maxVal = Double.NEGATIVE_INFINITY
        for (value in finite.values) {
            if (value < minVal) minVal = value
            if (value > maxVal) maxVal = value
        }

        val central = computeWeightedMedian(finite, effWeights)
        val stdDev = computeWeightedStdDev(finite, effWeights)

        return EnsembleValue(
            weightedMean = central,
            min = minVal,
            max = maxVal,
            byProvider = finite,
            stdDev = stdDev,
        )
    }

    internal fun computeWeightedStdDev(
        values: Map<WeatherProviderId, Double>,
        weights: Map<WeatherProviderId, Double>,
    ): Double {
        if (values.size <= 1) return 0.0
        var weightedSum = 0.0
        var totalWeight = 0.0
        for ((provider, value) in values) {
            val w = weights[provider]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            weightedSum += value * w
            totalWeight += w
        }
        if (totalWeight <= 0.0) return 0.0
        val mean = weightedSum / totalWeight
        var weightedSqDiff = 0.0
        for ((provider, value) in values) {
            val w = weights[provider]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            val diff = value - mean
            weightedSqDiff += w * diff * diff
        }
        return sqrt((weightedSqDiff / totalWeight).coerceAtLeast(0.0))
    }

    internal fun computeWeightedMedian(
        values: Map<WeatherProviderId, Double>,
        weights: Map<WeatherProviderId, Double>,
    ): Double {
        val sorted = values.entries
            .map { (pid, v) -> v to (weights[pid]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0) }
            .sortedBy { it.first }
        if (sorted.size == 1) return sorted[0].first

        val totalWeight = sorted.sumOf { it.second }
        if (totalWeight <= 0.0) return sorted[sorted.size / 2].first

        val half = totalWeight / 2.0
        var cumulative = 0.0
        for (i in sorted.indices) {
            val (value, w) = sorted[i]
            cumulative += w
            if (abs(cumulative - half) <= 1e-12 && i + 1 < sorted.size) {
                return (value + sorted[i + 1].first) / 2.0
            }
            if (cumulative > half) {
                return value
            }
        }
        return sorted.last().first
    }

    private fun combineCurrent(
        forecasts: List<ProviderForecast>,
        config: CombineConfig,
        combinedHourly: List<HourlyPoint>,
        nowEpochSec: Long,
    ): CurrentWeather {
        val providerCurrents = mutableListOf<Pair<WeatherProviderId, RawCurrentWeather>>()
        for (forecast in forecasts) {
            val raw = forecast.current ?: nearestHourlyAsCurrent(forecast.hourly, nowEpochSec)
            if (raw != null) {
                providerCurrents += forecast.providerId to raw
            }
        }

        val nearestCombinedHour = combinedHourly.minByOrNull { abs(it.epochSec - nowEpochSec) }

        val temp = config.combineScalar(
            providerCurrents.associate { it.first to it.second.temperatureC },
        ) ?: nearestCombinedHour?.temperatureC
            ?: EnsembleValue.constant(0.0)

        val humidity = combineOptionalScalar(providerCurrents, config) { it.relativeHumidityPercent }
            ?: nearestCombinedHour?.relativeHumidityPercent

        val windSpeed = combineOptionalScalar(providerCurrents, config) { it.windSpeedKmh }
            ?: nearestCombinedHour?.windSpeedKmh

        val windGust = combineOptionalScalar(providerCurrents, config) { it.windGustKmh }
            ?: nearestCombinedHour?.windGustKmh

        val windDir = combineWindDirection(providerCurrents, config) { it.windDirectionDeg }
            ?: nearestCombinedHour?.windDirectionDeg

        val apparent = combineOptionalScalar(providerCurrents, config) { it.apparentTemperatureC }
            ?: nearestCombinedHour?.apparentTemperatureC
            ?: EnsembleValue.constant(
                MeteorologyMath.apparentTemperatureC(
                    temperatureC = temp.weightedMean,
                    relativeHumidityPercent = humidity?.weightedMean,
                    windSpeedKmh = windSpeed?.weightedMean,
                ),
            )

        val dewPoint = combineOptionalScalar(providerCurrents, config) { it.dewPointC }
            ?: nearestCombinedHour?.dewPointC
            ?: humidity?.let { h ->
                MeteorologyMath.dewPointC(temp.weightedMean, h.weightedMean)
                    ?.let { EnsembleValue.constant(it) }
            }

        val pressure = combineOptionalScalar(providerCurrents, config) { it.surfacePressureHpa }
            ?: nearestCombinedHour?.surfacePressureHpa

        val pressureTrend = computePressureTrend(
            combinedHourly = combinedHourly,
            nowEpochSec = nowEpochSec,
            currentPressureHpa = pressure?.weightedMean,
        )

        val visibility = combineOptionalScalar(providerCurrents, config) { it.visibilityMeters }
            ?: nearestCombinedHour?.visibilityMeters

        val uv = combineOptionalScalar(providerCurrents, config) { it.uvIndex }
            ?: nearestCombinedHour?.uvIndex

        val cloud = combineOptionalScalar(providerCurrents, config) { it.cloudCoverPercent }
            ?: nearestCombinedHour?.cloudCoverPercent

        val precip = combineOptionalScalar(providerCurrents, config) { it.precipitationMm }
            ?: nearestCombinedHour?.precipitationMm

        val condition = consensusCondition(
            entries = providerCurrents.map { (pid, raw) -> pid to raw.condition },
            config = config,
            consensusCloudCoverPercent = cloud?.weightedMean,
        ).takeUnless { it == WeatherCondition.UNKNOWN }
            ?: nearestCombinedHour?.condition
            ?: WeatherCondition.UNKNOWN

        val isDay = consensusBoolean(
            entries = providerCurrents.mapNotNull { (pid, raw) -> raw.isDay?.let { pid to it } },
            config = config,
        ) ?: nearestCombinedHour?.isDay ?: true

        return CurrentWeather(
            epochSec = nowEpochSec,
            condition = condition,
            isDay = isDay,
            temperatureC = temp,
            apparentTemperatureC = apparent,
            relativeHumidityPercent = humidity,
            dewPointC = dewPoint,
            windSpeedKmh = windSpeed,
            windGustKmh = windGust,
            windDirectionDeg = windDir,
            surfacePressureHpa = pressure,
            pressureTrend = pressureTrend,
            visibilityMeters = visibility,
            uvIndex = uv,
            cloudCoverPercent = cloud,
            precipitationMm = precip,
        )
    }

    private fun combineHourly(
        forecasts: List<ProviderForecast>,
        config: CombineConfig,
        nowEpochSec: Long,
    ): List<HourlyPoint> {
        val minHourlyEpoch = nowEpochSec - HOURLY_PAST_WINDOW_SEC
        val maxHourlyEpoch = nowEpochSec + HOURLY_FUTURE_WINDOW_SEC
        val phaseSec = dominantHourPhaseSec(
            forecasts.asSequence()
                .flatMap { it.hourly.asSequence() }
                .map { it.epochSec }
                .filter { it in (minHourlyEpoch - 3600L)..(maxHourlyEpoch + 3600L) },
        )
        val byHourBucket = sortedMapOf<Long, MutableList<Pair<WeatherProviderId, RawHourlyPoint>>>()
        for (forecast in forecasts) {
            for (point in forecast.hourly) {
                val bucket = floorToHourPhase(point.epochSec, phaseSec)
                if (bucket < minHourlyEpoch || bucket > maxHourlyEpoch) continue
                val list = byHourBucket.getOrPut(bucket) { mutableListOf() }
                // Avoid duplicate timestamps from the same provider in one hour bucket
                if (list.none { it.first == forecast.providerId }) {
                    list += forecast.providerId to point
                }
            }
        }

        return byHourBucket.mapNotNull { (hourEpoch, entries) ->
            val temp = config.combineScalar(
                entries.associate { it.first to it.second.temperatureC },
            ) ?: return@mapNotNull null

            val humidity = combineOptionalScalar(entries, config) { it.relativeHumidityPercent }
            val windSpeed = combineOptionalScalar(entries, config) { it.windSpeedKmh }
            val windGust = combineOptionalScalar(entries, config) { it.windGustKmh }
            val windDir = combineWindDirection(entries, config) { it.windDirectionDeg }
            val apparent = combineOptionalScalar(entries, config) { it.apparentTemperatureC }
                ?: EnsembleValue.constant(
                    MeteorologyMath.apparentTemperatureC(
                        temperatureC = temp.weightedMean,
                        relativeHumidityPercent = humidity?.weightedMean,
                        windSpeedKmh = windSpeed?.weightedMean,
                    ),
                )
            val dewPoint = combineOptionalScalar(entries, config) { it.dewPointC }
                ?: humidity?.let { h ->
                    MeteorologyMath.dewPointC(temp.weightedMean, h.weightedMean)
                        ?.let { EnsembleValue.constant(it) }
                }

            val precipProb = combineOptionalScalar(entries, config) { it.precipitationProbabilityPercent }
            val precipMm = combineOptionalScalar(entries, config) { it.precipitationMm }
            val rainMm = combineOptionalScalar(entries, config) { it.rainMm }?.weightedMean
            val snowCm = combineOptionalScalar(entries, config) { it.snowCm }?.weightedMean
            val pressure = combineOptionalScalar(entries, config) { it.surfacePressureHpa }
            val uv = combineOptionalScalar(entries, config) { it.uvIndex }
            val visibility = combineOptionalScalar(entries, config) { it.visibilityMeters }
            val cloud = combineOptionalScalar(entries, config) { it.cloudCoverPercent }

            val condition = consensusCondition(
                entries = entries.map { (pid, raw) -> pid to raw.condition },
                config = config,
                consensusCloudCoverPercent = cloud?.weightedMean,
            )
            val isDay = consensusBoolean(
                entries = entries.mapNotNull { (pid, raw) -> raw.isDay?.let { pid to it } },
                config = config,
            ) ?: true

            HourlyPoint(
                epochSec = hourEpoch,
                condition = condition,
                isDay = isDay,
                temperatureC = temp,
                apparentTemperatureC = apparent,
                precipitationProbabilityPercent = precipProb,
                precipitationMm = precipMm,
                rainMm = rainMm,
                snowCm = snowCm,
                windSpeedKmh = windSpeed,
                windGustKmh = windGust,
                windDirectionDeg = windDir,
                surfacePressureHpa = pressure,
                relativeHumidityPercent = humidity,
                dewPointC = dewPoint,
                uvIndex = uv,
                visibilityMeters = visibility,
                cloudCoverPercent = cloud,
            )
        }
    }

    private fun combineDaily(
        forecasts: List<ProviderForecast>,
        config: CombineConfig,
        minLocalDateIso: String,
    ): List<DailyPoint> {
        val byDate = sortedMapOf<String, MutableList<Pair<WeatherProviderId, RawDailyPoint>>>()
        for (forecast in forecasts) {
            for (day in forecast.daily) {
                if (day.localDateIso < minLocalDateIso) continue
                val list = byDate.getOrPut(day.localDateIso) { mutableListOf() }
                if (list.none { it.first == forecast.providerId }) {
                    list += forecast.providerId to day
                }
            }
        }

        return byDate.mapNotNull { (dateIso, entries) ->
            val minTemp = config.combineScalar(
                entries.associate { it.first to it.second.temperatureMinC },
            ) ?: return@mapNotNull null

            val maxTemp = config.combineScalar(
                entries.associate { it.first to it.second.temperatureMaxC },
            ) ?: return@mapNotNull null

            val epochSec = entries.minOf { it.second.epochSec }
            val sunrise = entries.firstNotNullOfOrNull { it.second.sunriseEpochSec }
            val sunset = entries.firstNotNullOfOrNull { it.second.sunsetEpochSec }
            val daylight = entries.firstNotNullOfOrNull { it.second.daylightDurationSec }
                ?: if (sunrise != null && sunset != null && sunset > sunrise) sunset - sunrise else null

            DailyPoint(
                localDateIso = dateIso,
                epochSec = epochSec,
                condition = consensusCondition(
                    entries = entries.map { (pid, raw) -> pid to raw.condition },
                    config = config,
                    consensusCloudCoverPercent = null,
                ),
                temperatureMinC = minTemp,
                temperatureMaxC = maxTemp,
                apparentTemperatureMinC = combineOptionalScalar(entries, config) { it.apparentTemperatureMinC },
                apparentTemperatureMaxC = combineOptionalScalar(entries, config) { it.apparentTemperatureMaxC },
                precipitationProbabilityMaxPercent = combineOptionalScalar(entries, config) { it.precipitationProbabilityMaxPercent },
                precipitationSumMm = combineOptionalScalar(entries, config) { it.precipitationSumMm },
                windSpeedMaxKmh = combineOptionalScalar(entries, config) { it.windSpeedMaxKmh },
                windGustMaxKmh = combineOptionalScalar(entries, config) { it.windGustMaxKmh },
                windDirectionDominantDeg = combineWindDirection(entries, config) { it.windDirectionDominantDeg },
                uvIndexMax = combineOptionalScalar(entries, config) { it.uvIndexMax },
                sunriseEpochSec = sunrise,
                sunsetEpochSec = sunset,
                daylightDurationSec = daylight,
                moonPhaseFraction = MeteorologyMath.moonPhaseFraction(epochSec + 43_200L),
            )
        }.take(MAX_DAILY_FORECAST_DAYS)
    }

    private fun <T> combineOptionalScalar(
        entries: List<Pair<WeatherProviderId, T>>,
        config: CombineConfig,
        selector: (T) -> Double?,
    ): EnsembleValue? {
        val map = linkedMapOf<WeatherProviderId, Double>()
        for ((provider, item) in entries) {
            val value = selector(item)
            if (value != null && value.isFinite()) {
                map[provider] = value
            }
        }
        return if (map.isEmpty()) null else config.combineScalar(map)
    }

    private fun <T> combineWindDirection(
        entries: List<Pair<WeatherProviderId, T>>,
        config: CombineConfig,
        selector: (T) -> Double?,
    ): Double? {
        val valid = entries.mapNotNull { (pid, item) ->
            selector(item)?.takeIf(Double::isFinite)?.let { pid to it }
        }
        if (valid.isEmpty()) return null
        val effWeights = config.effectiveWeights(valid.map { it.first })
        return MeteorologyMath.weightedCircularMeanDeg(
            valid.map { (pid, deg) -> deg to (effWeights[pid] ?: 1.0) },
        )
    }

    private fun nearestHourlyAsCurrent(
        hourly: List<RawHourlyPoint>,
        nowEpochSec: Long,
    ): RawCurrentWeather? {
        val point = hourly.minByOrNull { abs(it.epochSec - nowEpochSec) } ?: return null
        if (abs(point.epochSec - nowEpochSec) > 6 * 3600L) return null
        return RawCurrentWeather(
            epochSec = point.epochSec,
            condition = point.condition,
            isDay = point.isDay,
            temperatureC = point.temperatureC,
            apparentTemperatureC = point.apparentTemperatureC,
            relativeHumidityPercent = point.relativeHumidityPercent,
            dewPointC = point.dewPointC,
            windSpeedKmh = point.windSpeedKmh,
            windGustKmh = point.windGustKmh,
            windDirectionDeg = point.windDirectionDeg,
            surfacePressureHpa = point.surfacePressureHpa,
            visibilityMeters = point.visibilityMeters,
            uvIndex = point.uvIndex,
            cloudCoverPercent = point.cloudCoverPercent,
            precipitationMm = point.precipitationMm,
        )
    }

    private fun computePressureTrend(
        combinedHourly: List<HourlyPoint>,
        nowEpochSec: Long,
        currentPressureHpa: Double?,
    ): PressureTrend {
        if (currentPressureHpa == null || combinedHourly.isEmpty()) return PressureTrend.UNKNOWN
        val targetPast = nowEpochSec - 3 * 3600L
        val pastPoint = combinedHourly
            .filter { it.surfacePressureHpa != null && it.epochSec <= nowEpochSec - 3600L }
            .minByOrNull { abs(it.epochSec - targetPast) }

        if (pastPoint != null && abs(pastPoint.epochSec - targetPast) <= 2 * 3600L) {
            return MeteorologyMath.pressureTrend(
                pressure3HoursAgoHpa = pastPoint.surfacePressureHpa?.weightedMean,
                currentPressureHpa = currentPressureHpa,
            )
        }

        // Fallback if forecast starts at current hour: compare current vs +3h forward tendency
        val targetFuture = nowEpochSec + 3 * 3600L
        val futurePoint = combinedHourly
            .filter { it.surfacePressureHpa != null && it.epochSec >= nowEpochSec + 3600L }
            .minByOrNull { abs(it.epochSec - targetFuture) }
        if (futurePoint != null && abs(futurePoint.epochSec - targetFuture) <= 2 * 3600L) {
            return MeteorologyMath.pressureTrend(
                pressure3HoursAgoHpa = currentPressureHpa,
                currentPressureHpa = futurePoint.surfacePressureHpa?.weightedMean,
            )
        }
        return PressureTrend.UNKNOWN
    }

    private enum class ConditionGroup(val tiePriority: Int) {
        SKY(0),
        FOG(1),
        LIQUID(2),
        FROZEN(3),
        FREEZING(4),
        THUNDERSTORM(5),
    }

    private fun WeatherCondition.toGroup(): ConditionGroup = when (this) {
        WeatherCondition.THUNDERSTORM,
        WeatherCondition.THUNDERSTORM_WITH_HAIL,
        -> ConditionGroup.THUNDERSTORM

        WeatherCondition.FREEZING_DRIZZLE,
        WeatherCondition.FREEZING_RAIN,
        -> ConditionGroup.FREEZING

        WeatherCondition.SLIGHT_SNOW,
        WeatherCondition.MODERATE_SNOW,
        WeatherCondition.HEAVY_SNOW,
        WeatherCondition.SNOW_GRAINS,
        WeatherCondition.SNOW_SHOWERS,
        -> ConditionGroup.FROZEN

        WeatherCondition.LIGHT_DRIZZLE,
        WeatherCondition.MODERATE_DRIZZLE,
        WeatherCondition.DENSE_DRIZZLE,
        WeatherCondition.SLIGHT_RAIN,
        WeatherCondition.MODERATE_RAIN,
        WeatherCondition.HEAVY_RAIN,
        WeatherCondition.RAIN_SHOWERS,
        WeatherCondition.HEAVY_RAIN_SHOWERS,
        -> ConditionGroup.LIQUID

        WeatherCondition.FOG,
        WeatherCondition.DEPOSITING_RIME_FOG,
        -> ConditionGroup.FOG

        WeatherCondition.CLEAR,
        WeatherCondition.MAINLY_CLEAR,
        WeatherCondition.PARTLY_CLOUDY,
        WeatherCondition.OVERCAST,
        WeatherCondition.UNKNOWN,
        -> ConditionGroup.SKY
    }

    /**
     * Hierarchical 3-tier weather condition consensus (with lineage-balanced weights):
     * 1. `PRECIPITATION` vs `NON_PRECIPITATION` (ties favor `PRECIPITATION` so rain isn't hidden).
     * 2. Semantic sub-group (`THUNDERSTORM` / `FREEZING` / `FROZEN` / `LIQUID` or `FOG` / `SKY`).
     * 3. Leaf condition: when `SKY` wins and consensus cloud cover is available, map smoothly via
     *    conservative thresholds (`<20%` clear, `<45%` mainly clear, `<85%` partly cloudy, else overcast)
     *    to prevent overcast bias; otherwise take the highest-weighted leaf in the winning group.
     */
    private fun consensusCondition(
        entries: List<Pair<WeatherProviderId, WeatherCondition>>,
        config: CombineConfig,
        consensusCloudCoverPercent: Double?,
    ): WeatherCondition {
        val known = entries.filter { it.second != WeatherCondition.UNKNOWN }
        if (known.isEmpty()) return WeatherCondition.UNKNOWN
        if (known.size == 1) return known.first().second

        val effWeights = config.effectiveWeights(known.map { it.first })
        var precipWeight = 0.0
        var dryWeight = 0.0
        for ((pid, condition) in known) {
            val w = effWeights[pid] ?: 1.0
            if (condition.isPrecipitation) precipWeight += w else dryWeight += w
        }
        val precipWins = precipWeight > 0.0 && precipWeight + WEIGHT_TIE_EPS >= dryWeight

        val branchEntries = known.filter { it.second.isPrecipitation == precipWins }
        val groupScores = linkedMapOf<ConditionGroup, Double>()
        for ((pid, condition) in branchEntries) {
            val group = condition.toGroup()
            groupScores[group] = (groupScores[group] ?: 0.0) + (effWeights[pid] ?: 1.0)
        }
        val maxGroupScore = groupScores.values.max()
        val winningGroup = groupScores.entries
            .filter { maxGroupScore - it.value <= WEIGHT_TIE_EPS }
            .maxBy { it.key.tiePriority }
            .key

        if (winningGroup == ConditionGroup.SKY && consensusCloudCoverPercent != null && consensusCloudCoverPercent.isFinite()) {
            return when {
                consensusCloudCoverPercent < 20.0 -> WeatherCondition.CLEAR
                consensusCloudCoverPercent < 45.0 -> WeatherCondition.MAINLY_CLEAR
                consensusCloudCoverPercent < 85.0 -> WeatherCondition.PARTLY_CLOUDY
                else -> WeatherCondition.OVERCAST
            }
        }

        val leafScores = linkedMapOf<WeatherCondition, Double>()
        for ((pid, condition) in branchEntries) {
            if (condition.toGroup() != winningGroup) continue
            leafScores[condition] = (leafScores[condition] ?: 0.0) + (effWeights[pid] ?: 1.0)
        }
        val maxLeafScore = leafScores.values.max()
        return leafScores.entries
            .filter { maxLeafScore - it.value <= WEIGHT_TIE_EPS }
            .maxWith(
                compareBy<Map.Entry<WeatherCondition, Double>> { it.key.isSevere }
                    .thenBy { it.key.ordinal },
            )
            .key
    }

    private fun consensusBoolean(
        entries: List<Pair<WeatherProviderId, Boolean>>,
        config: CombineConfig,
    ): Boolean? {
        if (entries.isEmpty()) return null
        val effWeights = config.effectiveWeights(entries.map { it.first })
        var trueWeight = 0.0
        var falseWeight = 0.0
        for ((pid, value) in entries) {
            val w = effWeights[pid] ?: 1.0
            if (value) trueWeight += w else falseWeight += w
        }
        return trueWeight >= falseWeight
    }

    private class CombineConfig(
        val userWeights: Map<WeatherProviderId, Double>,
        val lineageBalancing: Boolean,
        val lineageOf: (WeatherProviderId) -> ModelLineage,
    ) {
        fun effectiveWeights(providers: Collection<WeatherProviderId>): Map<WeatherProviderId, Double> =
            effectiveWeightsFor(providers, userWeights, lineageBalancing, lineageOf)

        fun combineScalar(values: Map<WeatherProviderId, Double>): EnsembleValue? =
            combineScalar(
                values = values,
                weights = userWeights,
                lineageBalancing = lineageBalancing,
                lineageOf = lineageOf,
            )
    }

    // UI shows up to 48h + ±3h pressure tendency + 24h stale-cache buffer (avoids storing 240h)
    private const val HOURLY_PAST_WINDOW_SEC = 6L * 3600L
    private const val HOURLY_FUTURE_WINDOW_SEC = 72L * 3600L
    private const val WEIGHT_TIE_EPS = 1e-9
}
