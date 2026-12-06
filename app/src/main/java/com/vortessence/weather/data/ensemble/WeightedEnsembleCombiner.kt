package com.vortessence.weather.data.ensemble

import com.vortessence.weather.core.model.AirQualityData
import com.vortessence.weather.core.model.CurrentWeather
import com.vortessence.weather.core.model.DailyPoint
import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.HourlyPoint
import com.vortessence.weather.core.model.PollenData
import com.vortessence.weather.core.model.PressureTrend
import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.model.WeatherSnapshot
import com.vortessence.weather.core.model.WeatherWarning
import com.vortessence.weather.data.provider.ProviderForecast
import com.vortessence.weather.data.provider.RawCurrentWeather
import com.vortessence.weather.data.provider.RawDailyPoint
import com.vortessence.weather.data.provider.RawHourlyPoint
import com.vortessence.weather.data.science.MeteorologyMath
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/**
 * Combines normalized forecasts from one or more weather providers into a single
 * scientific ensemble snapshot using weighted means for primary values and exact
 * min–max envelopes across contributing providers.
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
    ): WeatherSnapshot {
        require(forecasts.isNotEmpty()) { "At least one ProviderForecast is required." }

        val effectiveWeights: Map<WeatherProviderId, Double> = forecasts.associate { forecast ->
            val raw = weights[forecast.providerId]
            val valid = if (raw != null && raw.isFinite() && raw > 0.0) raw else 1.0
            forecast.providerId to valid
        }

        val timezoneId = forecasts.firstNotNullOfOrNull { it.timezoneId?.takeIf(String::isNotBlank) }
            ?: place.timezoneId.takeIf(String::isNotBlank)
            ?: "UTC"

        val zone = runCatching { ZoneId.of(timezoneId) }.getOrDefault(ZoneId.of("UTC"))
        val utcOffsetSeconds = forecasts.firstNotNullOfOrNull { it.utcOffsetSeconds }
            ?: zone.rules.getOffset(Instant.ofEpochSecond(nowEpochSec)).totalSeconds

        val todayLocalDate = Instant.ofEpochSecond(nowEpochSec).atZone(zone).toLocalDate().toString()
        val combinedHourly = combineHourly(forecasts, effectiveWeights, nowEpochSec)
        val combinedDaily = combineDaily(forecasts, effectiveWeights, minLocalDateIso = todayLocalDate)
        val combinedCurrent = combineCurrent(
            forecasts = forecasts,
            weights = effectiveWeights,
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

    internal fun combineScalar(
        values: Map<WeatherProviderId, Double>,
        weights: Map<WeatherProviderId, Double>,
    ): EnsembleValue? {
        val finite = linkedMapOf<WeatherProviderId, Double>()
        for ((provider, value) in values) {
            if (value.isFinite()) {
                finite[provider] = value
            }
        }
        if (finite.isEmpty()) return null

        var weightedSum = 0.0
        var totalWeight = 0.0
        var minVal = Double.POSITIVE_INFINITY
        var maxVal = Double.NEGATIVE_INFINITY

        for ((provider, value) in finite) {
            val w = weights[provider]?.takeIf { it.isFinite() && it > 0.0 } ?: 1.0
            weightedSum += value * w
            totalWeight += w
            if (value < minVal) minVal = value
            if (value > maxVal) maxVal = value
        }

        val mean = if (totalWeight > 0.0) weightedSum / totalWeight else finite.values.average()
        return EnsembleValue(
            weightedMean = mean,
            min = minVal,
            max = maxVal,
            byProvider = finite,
        )
    }

    private fun combineCurrent(
        forecasts: List<ProviderForecast>,
        weights: Map<WeatherProviderId, Double>,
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

        val temp = combineScalar(
            providerCurrents.associate { it.first to it.second.temperatureC },
            weights,
        ) ?: nearestCombinedHour?.temperatureC
            ?: EnsembleValue.constant(0.0)

        val humidity = combineOptionalScalar(providerCurrents, weights) { it.relativeHumidityPercent }
            ?: nearestCombinedHour?.relativeHumidityPercent

        val windSpeed = combineOptionalScalar(providerCurrents, weights) { it.windSpeedKmh }
            ?: nearestCombinedHour?.windSpeedKmh

        val windGust = combineOptionalScalar(providerCurrents, weights) { it.windGustKmh }
            ?: nearestCombinedHour?.windGustKmh

        val windDir = MeteorologyMath.weightedCircularMeanDeg(
            providerCurrents.mapNotNull { (pid, raw) ->
                raw.windDirectionDeg?.let { it to (weights[pid] ?: 1.0) }
            },
        ) ?: nearestCombinedHour?.windDirectionDeg

        val apparent = combineOptionalScalar(providerCurrents, weights) { it.apparentTemperatureC }
            ?: nearestCombinedHour?.apparentTemperatureC
            ?: EnsembleValue.constant(
                MeteorologyMath.apparentTemperatureC(
                    temperatureC = temp.weightedMean,
                    relativeHumidityPercent = humidity?.weightedMean,
                    windSpeedKmh = windSpeed?.weightedMean,
                ),
            )

        val dewPoint = combineOptionalScalar(providerCurrents, weights) { it.dewPointC }
            ?: nearestCombinedHour?.dewPointC
            ?: humidity?.let { h ->
                MeteorologyMath.dewPointC(temp.weightedMean, h.weightedMean)
                    ?.let { EnsembleValue.constant(it) }
            }

        val pressure = combineOptionalScalar(providerCurrents, weights) { it.surfacePressureHpa }
            ?: nearestCombinedHour?.surfacePressureHpa

        val pressureTrend = computePressureTrend(
            combinedHourly = combinedHourly,
            nowEpochSec = nowEpochSec,
            currentPressureHpa = pressure?.weightedMean,
        )

        val visibility = combineOptionalScalar(providerCurrents, weights) { it.visibilityMeters }
            ?: nearestCombinedHour?.visibilityMeters

        val uv = combineOptionalScalar(providerCurrents, weights) { it.uvIndex }
            ?: nearestCombinedHour?.uvIndex

        val cloud = combineOptionalScalar(providerCurrents, weights) { it.cloudCoverPercent }
            ?: nearestCombinedHour?.cloudCoverPercent

        val precip = combineOptionalScalar(providerCurrents, weights) { it.precipitationMm }
            ?: nearestCombinedHour?.precipitationMm

        val condition = consensusCondition(
            providerCurrents.map { (pid, raw) -> Triple(pid, raw.condition, weights[pid] ?: 1.0) },
        ).takeUnless { it == WeatherCondition.UNKNOWN }
            ?: nearestCombinedHour?.condition
            ?: WeatherCondition.UNKNOWN

        val isDay = consensusBoolean(
            providerCurrents.mapNotNull { (pid, raw) ->
                raw.isDay?.let { it to (weights[pid] ?: 1.0) }
            },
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
        weights: Map<WeatherProviderId, Double>,
        nowEpochSec: Long,
    ): List<HourlyPoint> {
        val minHourlyEpoch = nowEpochSec - HOURLY_PAST_WINDOW_SEC
        val maxHourlyEpoch = nowEpochSec + HOURLY_FUTURE_WINDOW_SEC
        val byHourBucket = sortedMapOf<Long, MutableList<Pair<WeatherProviderId, RawHourlyPoint>>>()
        for (forecast in forecasts) {
            for (point in forecast.hourly) {
                val bucket = Math.floorDiv(point.epochSec, 3600L) * 3600L
                if (bucket < minHourlyEpoch || bucket > maxHourlyEpoch) continue
                val list = byHourBucket.getOrPut(bucket) { mutableListOf() }
                // Avoid duplicate timestamps from the same provider in one hour bucket
                if (list.none { it.first == forecast.providerId }) {
                    list += forecast.providerId to point
                }
            }
        }

        return byHourBucket.mapNotNull { (hourEpoch, entries) ->
            val temp = combineScalar(
                entries.associate { it.first to it.second.temperatureC },
                weights,
            ) ?: return@mapNotNull null

            val humidity = combineOptionalScalar(entries, weights) { it.relativeHumidityPercent }
            val windSpeed = combineOptionalScalar(entries, weights) { it.windSpeedKmh }
            val windGust = combineOptionalScalar(entries, weights) { it.windGustKmh }
            val windDir = MeteorologyMath.weightedCircularMeanDeg(
                entries.mapNotNull { (pid, raw) ->
                    raw.windDirectionDeg?.let { it to (weights[pid] ?: 1.0) }
                },
            )
            val apparent = combineOptionalScalar(entries, weights) { it.apparentTemperatureC }
                ?: EnsembleValue.constant(
                    MeteorologyMath.apparentTemperatureC(
                        temperatureC = temp.weightedMean,
                        relativeHumidityPercent = humidity?.weightedMean,
                        windSpeedKmh = windSpeed?.weightedMean,
                    ),
                )
            val dewPoint = combineOptionalScalar(entries, weights) { it.dewPointC }
                ?: humidity?.let { h ->
                    MeteorologyMath.dewPointC(temp.weightedMean, h.weightedMean)
                        ?.let { EnsembleValue.constant(it) }
                }

            val precipProb = combineOptionalScalar(entries, weights) { it.precipitationProbabilityPercent }
            val precipMm = combineOptionalScalar(entries, weights) { it.precipitationMm }
            val rainMm = combineOptionalScalar(entries, weights) { it.rainMm }?.weightedMean
            val snowCm = combineOptionalScalar(entries, weights) { it.snowCm }?.weightedMean
            val pressure = combineOptionalScalar(entries, weights) { it.surfacePressureHpa }
            val uv = combineOptionalScalar(entries, weights) { it.uvIndex }
            val visibility = combineOptionalScalar(entries, weights) { it.visibilityMeters }
            val cloud = combineOptionalScalar(entries, weights) { it.cloudCoverPercent }

            val condition = consensusCondition(
                entries.map { (pid, raw) -> Triple(pid, raw.condition, weights[pid] ?: 1.0) },
            )
            val isDay = consensusBoolean(
                entries.mapNotNull { (pid, raw) -> raw.isDay?.let { it to (weights[pid] ?: 1.0) } },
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
        weights: Map<WeatherProviderId, Double>,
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
            val minTemp = combineScalar(
                entries.associate { it.first to it.second.temperatureMinC },
                weights,
            ) ?: return@mapNotNull null

            val maxTemp = combineScalar(
                entries.associate { it.first to it.second.temperatureMaxC },
                weights,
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
                    entries.map { (pid, raw) -> Triple(pid, raw.condition, weights[pid] ?: 1.0) },
                ),
                temperatureMinC = minTemp,
                temperatureMaxC = maxTemp,
                apparentTemperatureMinC = combineOptionalScalar(entries, weights) { it.apparentTemperatureMinC },
                apparentTemperatureMaxC = combineOptionalScalar(entries, weights) { it.apparentTemperatureMaxC },
                precipitationProbabilityMaxPercent = combineOptionalScalar(entries, weights) { it.precipitationProbabilityMaxPercent },
                precipitationSumMm = combineOptionalScalar(entries, weights) { it.precipitationSumMm },
                windSpeedMaxKmh = combineOptionalScalar(entries, weights) { it.windSpeedMaxKmh },
                windGustMaxKmh = combineOptionalScalar(entries, weights) { it.windGustMaxKmh },
                windDirectionDominantDeg = MeteorologyMath.weightedCircularMeanDeg(
                    entries.mapNotNull { (pid, raw) ->
                        raw.windDirectionDominantDeg?.let { it to (weights[pid] ?: 1.0) }
                    },
                ),
                uvIndexMax = combineOptionalScalar(entries, weights) { it.uvIndexMax },
                sunriseEpochSec = sunrise,
                sunsetEpochSec = sunset,
                daylightDurationSec = daylight,
                moonPhaseFraction = MeteorologyMath.moonPhaseFraction(epochSec + 43_200L),
            )
        }.take(MAX_DAILY_FORECAST_DAYS)
    }

    private fun <T> combineOptionalScalar(
        entries: List<Pair<WeatherProviderId, T>>,
        weights: Map<WeatherProviderId, Double>,
        selector: (T) -> Double?,
    ): EnsembleValue? {
        val map = linkedMapOf<WeatherProviderId, Double>()
        for ((provider, item) in entries) {
            val value = selector(item)
            if (value != null && value.isFinite()) {
                map[provider] = value
            }
        }
        return if (map.isEmpty()) null else combineScalar(map, weights)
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

    private fun consensusCondition(
        votes: List<Triple<WeatherProviderId, WeatherCondition, Double>>,
    ): WeatherCondition {
        val known = votes.filter { it.second != WeatherCondition.UNKNOWN }
        if (known.isEmpty()) return WeatherCondition.UNKNOWN
        val scores = linkedMapOf<WeatherCondition, Double>()
        for ((_, condition, weight) in known) {
            scores[condition] = (scores[condition] ?: 0.0) + weight
        }
        return scores.entries
            .sortedWith(
                compareByDescending<Map.Entry<WeatherCondition, Double>> { it.value }
                    .thenByDescending { it.key.isSevere }
                    .thenByDescending { it.key.isPrecipitation },
            )
            .first()
            .key
    }

    private fun consensusBoolean(votes: List<Pair<Boolean, Double>>): Boolean? {
        if (votes.isEmpty()) return null
        var trueWeight = 0.0
        var falseWeight = 0.0
        for ((value, weight) in votes) {
            if (value) trueWeight += weight else falseWeight += weight
        }
        return trueWeight >= falseWeight
    }

    // UI shows up to 48h + ±3h pressure tendency + 24h stale-cache buffer (avoids storing 240h)
    private const val HOURLY_PAST_WINDOW_SEC = 6L * 3600L
    private const val HOURLY_FUTURE_WINDOW_SEC = 72L * 3600L
}
