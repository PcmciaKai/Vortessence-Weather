package com.vortessence.weather.data.ensemble

import com.vortessence.weather.core.model.ErrorBandMode
import com.vortessence.weather.core.model.PressureTrend
import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.data.provider.ProviderForecast
import com.vortessence.weather.data.provider.RawCurrentWeather
import com.vortessence.weather.data.provider.RawDailyPoint
import com.vortessence.weather.data.provider.RawHourlyPoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WeightedEnsembleCombinerTest {

    private val berlin = WeatherPlace(
        id = "om_2950159",
        name = "Berlin",
        adminRegion = "Berlin",
        country = "Germany",
        countryCode = "DE",
        latitude = 52.52,
        longitude = 13.405,
        timezoneId = "Europe/Berlin",
    )

    @Test
    fun computesWeightedMedianEnvelopeAndStdDevAcrossProviders() {
        val baseHour = 1_764_864_000L
        val dwdForecast = ProviderForecast(
            providerId = WeatherProviderId.BRIGHT_SKY_DWD,
            timezoneId = "Europe/Berlin",
            utcOffsetSeconds = 3600,
            fetchedAtEpochSec = baseHour,
            current = RawCurrentWeather(
                epochSec = baseHour,
                condition = WeatherCondition.MODERATE_RAIN,
                isDay = true,
                temperatureC = 10.0,
                windSpeedKmh = 20.0,
                windDirectionDeg = 350.0,
                surfacePressureHpa = 1015.0,
                visibilityMeters = 8000.0,
            ),
            hourly = listOf(
                RawHourlyPoint(
                    epochSec = baseHour - 3 * 3600L,
                    condition = WeatherCondition.OVERCAST,
                    isDay = true,
                    temperatureC = 9.0,
                    surfacePressureHpa = 1012.0,
                ),
                RawHourlyPoint(
                    epochSec = baseHour,
                    condition = WeatherCondition.MODERATE_RAIN,
                    isDay = true,
                    temperatureC = 10.0,
                    precipitationProbabilityPercent = 80.0,
                    precipitationMm = 2.0,
                    surfacePressureHpa = 1015.0,
                    visibilityMeters = 8000.0,
                ),
            ),
            daily = listOf(
                RawDailyPoint(
                    localDateIso = "2026-12-04",
                    epochSec = baseHour,
                    condition = WeatherCondition.MODERATE_RAIN,
                    temperatureMinC = 4.0,
                    temperatureMaxC = 11.0,
                    sunriseEpochSec = baseHour - 10_000L,
                    sunsetEpochSec = baseHour + 10_000L,
                ),
            ),
        )

        val metNoForecast = ProviderForecast(
            providerId = WeatherProviderId.MET_NORWAY,
            timezoneId = "Europe/Berlin",
            utcOffsetSeconds = 3600,
            fetchedAtEpochSec = baseHour,
            current = RawCurrentWeather(
                epochSec = baseHour,
                condition = WeatherCondition.OVERCAST,
                isDay = true,
                temperatureC = 14.0,
                windSpeedKmh = 12.0,
                windDirectionDeg = 10.0,
                surfacePressureHpa = 1015.0,
                uvIndex = 1.5, // Only MET Norway supplies UV here
            ),
            hourly = listOf(
                RawHourlyPoint(
                    epochSec = baseHour,
                    condition = WeatherCondition.OVERCAST,
                    isDay = true,
                    temperatureC = 14.0,
                    precipitationProbabilityPercent = 40.0,
                    precipitationMm = 0.0,
                    surfacePressureHpa = 1015.0,
                    uvIndex = 1.5,
                ),
            ),
            daily = listOf(
                RawDailyPoint(
                    localDateIso = "2026-12-04",
                    epochSec = baseHour,
                    condition = WeatherCondition.OVERCAST,
                    temperatureMinC = 6.0,
                    temperatureMaxC = 15.0,
                ),
            ),
        )

        val weights = mapOf(
            WeatherProviderId.BRIGHT_SKY_DWD to 3.0,
            WeatherProviderId.MET_NORWAY to 1.0,
        )

        val snapshot = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(dwdForecast, metNoForecast),
            weights = weights,
            nowEpochSec = baseHour,
        )

        // Weighted median: DWD(10, w=3) + MET.no(14, w=1) -> total weight 4, half 2 -> 10.0
        // Weighted std dev around weighted mean 11.0: sqrt((3*1 + 1*9) / 4) = sqrt(3) ≈ 1.732
        assertEquals(10.0, snapshot.current.temperatureC.weightedMean, 0.001)
        assertEquals(10.0, snapshot.current.temperatureC.min, 0.001)
        assertEquals(14.0, snapshot.current.temperatureC.max, 0.001)
        assertEquals(kotlin.math.sqrt(3.0), snapshot.current.temperatureC.stdDev!!, 0.001)
        assertEquals(10.0, snapshot.current.temperatureC.bandLower(ErrorBandMode.STANDARD_DEVIATION), 0.001)
        assertEquals(10.0 + kotlin.math.sqrt(3.0), snapshot.current.temperatureC.bandUpper(ErrorBandMode.STANDARD_DEVIATION), 0.001)
        assertTrue(snapshot.current.temperatureC.hasSpread)

        // Partial coverage: only MET Norway reported UV -> must remain 1.5 (not diluted by DWD weight)
        assertEquals(1.5, snapshot.current.uvIndex!!.weightedMean, 0.001)
        assertEquals(0.0, snapshot.current.uvIndex.stdDev!!, 0.001)
        assertEquals(8000.0, snapshot.current.visibilityMeters!!.weightedMean, 0.001)

        // Circular wind direction between 350° (w=3) and 10° (w=1) -> near 355°
        val dir = snapshot.current.windDirectionDeg!!
        assertTrue("Expected wind direction near 355°, was $dir", dir in 352.0..358.0)

        // Pressure rose +3.0 hPa over past 3h -> RISING
        assertEquals(PressureTrend.RISING, snapshot.current.pressureTrend)

        // Consensus condition: DWD has weight 3 -> MODERATE_RAIN
        assertEquals(WeatherCondition.MODERATE_RAIN, snapshot.current.condition)

        // Daily weighted median max: DWD(11, w=3) vs MET.no(15, w=1) -> 11.0, min=11.0, max=15.0
        val day = snapshot.daily.single()
        assertEquals(11.0, day.temperatureMaxC.weightedMean, 0.001)
        assertEquals(11.0, day.temperatureMaxC.min, 0.001)
        assertEquals(15.0, day.temperatureMaxC.max, 0.001)
        assertEquals(kotlin.math.sqrt(3.0), day.temperatureMaxC.stdDev!!, 0.001)
        assertNotNull(snapshot.sunMoon)
    }

    @Test
    fun conditionTieBreakerPrefersPrecipitationAndSevereWeather() {
        val baseHour = 1_764_864_000L
        val clear = ProviderForecast(
            providerId = WeatherProviderId.OPEN_METEO_ECMWF,
            timezoneId = "UTC",
            utcOffsetSeconds = 0,
            fetchedAtEpochSec = baseHour,
            current = RawCurrentWeather(baseHour, WeatherCondition.CLEAR, true, 20.0),
            hourly = emptyList(),
            daily = emptyList(),
        )
        val storm = ProviderForecast(
            providerId = WeatherProviderId.OPEN_METEO_DWD_ICON,
            timezoneId = "UTC",
            utcOffsetSeconds = 0,
            fetchedAtEpochSec = baseHour,
            current = RawCurrentWeather(baseHour, WeatherCondition.THUNDERSTORM, true, 18.0),
            hourly = emptyList(),
            daily = emptyList(),
        )

        val snapshot = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(clear, storm),
            weights = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 1.0,
                WeatherProviderId.OPEN_METEO_DWD_ICON to 1.0,
            ),
            nowEpochSec = baseHour,
        )

        assertEquals(WeatherCondition.THUNDERSTORM, snapshot.current.condition)
    }

    @Test
    fun combineDailyCapsForecastAtTenDaysEvenWhenProviderReturnsMore() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        val startDate = java.time.LocalDate.of(2026, 12, 6)
        val now = startDate.atTime(12, 0).atZone(zone).toEpochSecond()

        fun makeDaily(count: Int) = (0 until count).map { offset ->
            val date = startDate.plusDays(offset.toLong())
            RawDailyPoint(
                localDateIso = date.toString(),
                epochSec = date.atStartOfDay(zone).toEpochSecond(),
                condition = if (offset < 10) WeatherCondition.PARTLY_CLOUDY else WeatherCondition.UNKNOWN,
                temperatureMinC = 2.0,
                temperatureMaxC = if (offset < 10) 9.0 else 2.0,
            )
        }

        val openMeteo = ProviderForecast(
            providerId = WeatherProviderId.OPEN_METEO_AUTO,
            timezoneId = "Europe/Berlin",
            utcOffsetSeconds = 3600,
            fetchedAtEpochSec = now,
            current = RawCurrentWeather(now, WeatherCondition.PARTLY_CLOUDY, true, 7.0),
            hourly = emptyList(),
            daily = makeDaily(10),
        )
        val metNo = ProviderForecast(
            providerId = WeatherProviderId.MET_NORWAY,
            timezoneId = "Europe/Berlin",
            utcOffsetSeconds = 3600,
            fetchedAtEpochSec = now,
            current = RawCurrentWeather(now, WeatherCondition.PARTLY_CLOUDY, true, 7.0),
            hourly = emptyList(),
            daily = makeDaily(12),
        )

        val snapshot = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(openMeteo, metNo),
            weights = mapOf(
                WeatherProviderId.OPEN_METEO_AUTO to 1.0,
                WeatherProviderId.MET_NORWAY to 1.0,
            ),
            nowEpochSec = now,
        )

        assertEquals(WeightedEnsembleCombiner.MAX_DAILY_FORECAST_DAYS, snapshot.daily.size)
        assertEquals("2026-12-06", snapshot.daily.first().localDateIso)
        assertEquals("2026-12-15", snapshot.daily.last().localDateIso)
    }

    @Test
    fun lineageBalancingSplitsSharedModelFamiliesPerVariable() {
        val baseHour = 1_764_864_000L
        fun singleCurrent(
            provider: WeatherProviderId,
            tempC: Double,
            windKmh: Double? = null,
        ) = ProviderForecast(
            providerId = provider,
            timezoneId = "UTC",
            utcOffsetSeconds = 0,
            fetchedAtEpochSec = baseHour,
            current = RawCurrentWeather(
                epochSec = baseHour,
                condition = WeatherCondition.CLEAR,
                isDay = true,
                temperatureC = tempC,
                windSpeedKmh = windKmh,
            ),
            hourly = emptyList(),
            daily = emptyList(),
        )

        val forecasts = listOf(
            singleCurrent(WeatherProviderId.OPEN_METEO_ECMWF, tempC = 10.0, windKmh = 10.0),
            singleCurrent(WeatherProviderId.OPEN_METEO_ECMWF_AIFS, tempC = 10.0, windKmh = null),
            singleCurrent(WeatherProviderId.OPEN_METEO_GFS, tempC = 20.0, windKmh = 20.0),
        )
        val equalWeights = mapOf(
            WeatherProviderId.OPEN_METEO_ECMWF to 1.0,
            WeatherProviderId.OPEN_METEO_ECMWF_AIFS to 1.0,
            WeatherProviderId.OPEN_METEO_GFS to 1.0,
        )

        // Balanced: ECMWF (0.5) + AIFS (0.5) = 1.0 vs GFS (1.0) -> exact half-weight tie (10+20)/2 = 15.0°C
        val balanced = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = forecasts,
            weights = equalWeights,
            nowEpochSec = baseHour,
            lineageBalancing = true,
        )
        assertEquals(15.0, balanced.current.temperatureC.weightedMean, 0.001)
        assertEquals(5.0, balanced.current.temperatureC.stdDev!!, 0.001)
        // Missing wind on AIFS means ECMWF stays at full 1.0 vs GFS 1.0 -> 15.0 km/h
        assertEquals(15.0, balanced.current.windSpeedKmh!!.weightedMean, 0.001)

        // Unbalanced: ECMWF (1.0) + AIFS (1.0) at 10°C vs GFS (1.0) at 20°C -> median is 10.0°C
        val unbalanced = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = forecasts,
            weights = equalWeights,
            nowEpochSec = baseHour,
            lineageBalancing = false,
        )
        assertEquals(10.0, unbalanced.current.temperatureC.weightedMean, 0.001)
        assertEquals(kotlin.math.sqrt(200.0 / 9.0), unbalanced.current.temperatureC.stdDev!!, 0.001)

        // Custom unequal weights within shared family preserve intra-family ratio (3:1) while dividing by 2
        val eff = WeightedEnsembleCombiner.effectiveWeightsFor(
            providers = listOf(
                WeatherProviderId.OPEN_METEO_ECMWF,
                WeatherProviderId.OPEN_METEO_ECMWF_AIFS,
                WeatherProviderId.OPEN_METEO_GFS,
            ),
            userWeights = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 3.0,
                WeatherProviderId.OPEN_METEO_ECMWF_AIFS to 1.0,
                WeatherProviderId.OPEN_METEO_GFS to 1.0,
            ),
            lineageBalancing = true,
        )
        assertEquals(1.5, eff[WeatherProviderId.OPEN_METEO_ECMWF]!!, 0.001)
        assertEquals(0.5, eff[WeatherProviderId.OPEN_METEO_ECMWF_AIFS]!!, 0.001)
        assertEquals(1.0, eff[WeatherProviderId.OPEN_METEO_GFS]!!, 0.001)

        // Outside Nordics (Berlin), MET_NORWAY shares ECMWF lineage -> balanced tie at 15.0°C
        val metNoOutside = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(
                singleCurrent(WeatherProviderId.OPEN_METEO_ECMWF, 10.0),
                singleCurrent(WeatherProviderId.MET_NORWAY, 10.0),
                singleCurrent(WeatherProviderId.OPEN_METEO_GFS, 20.0),
            ),
            weights = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 1.0,
                WeatherProviderId.MET_NORWAY to 1.0,
                WeatherProviderId.OPEN_METEO_GFS to 1.0,
            ),
            nowEpochSec = baseHour,
            lineageBalancing = true,
        )
        assertEquals(15.0, metNoOutside.current.temperatureC.weightedMean, 0.001)

        // Inside Nordics (Oslo), MET_NORWAY is HARMONIE (distinct from ECMWF) -> two votes at 10 vs one at 20 -> median 10.0°C
        val oslo = WeatherPlace("no", "Oslo", null, "Norway", "NO", 59.9139, 10.7522, "Europe/Oslo")
        val metNoNordic = WeightedEnsembleCombiner.combine(
            place = oslo,
            forecasts = listOf(
                singleCurrent(WeatherProviderId.OPEN_METEO_ECMWF, 10.0),
                singleCurrent(WeatherProviderId.MET_NORWAY, 10.0),
                singleCurrent(WeatherProviderId.OPEN_METEO_GFS, 20.0),
            ),
            weights = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 1.0,
                WeatherProviderId.MET_NORWAY to 1.0,
                WeatherProviderId.OPEN_METEO_GFS to 1.0,
            ),
            nowEpochSec = baseHour,
            lineageBalancing = true,
        )
        assertEquals(10.0, metNoNordic.current.temperatureC.weightedMean, 0.001)
    }

    @Test
    fun weightedMedianRejectsExtremeOutlierAndAveragesExactTie() {
        val baseHour = 1_764_864_000L
        fun currentForecast(pid: WeatherProviderId, tempC: Double) = ProviderForecast(
            providerId = pid,
            timezoneId = "UTC",
            utcOffsetSeconds = 0,
            fetchedAtEpochSec = baseHour,
            current = RawCurrentWeather(baseHour, WeatherCondition.CLEAR, true, tempC),
            hourly = emptyList(),
            daily = emptyList(),
        )

        val snapshot = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(
                currentForecast(WeatherProviderId.OPEN_METEO_ECMWF, 10.0),
                currentForecast(WeatherProviderId.OPEN_METEO_GFS, 12.0),
                currentForecast(WeatherProviderId.OPEN_METEO_UKMO, 40.0),
            ),
            weights = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 1.0,
                WeatherProviderId.OPEN_METEO_GFS to 1.0,
                WeatherProviderId.OPEN_METEO_UKMO to 1.0,
            ),
            nowEpochSec = baseHour,
        )
        assertEquals(12.0, snapshot.current.temperatureC.weightedMean, 0.001)

        // Exact cumulative half-weight tie: [10 (w=2), 20 (w=1), 30 (w=1)] -> (10 + 20) / 2 = 15.0
        val exactTie = WeightedEnsembleCombiner.computeWeightedMedian(
            values = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 10.0,
                WeatherProviderId.OPEN_METEO_GFS to 20.0,
                WeatherProviderId.OPEN_METEO_UKMO to 30.0,
            ),
            weights = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 2.0,
                WeatherProviderId.OPEN_METEO_GFS to 1.0,
                WeatherProviderId.OPEN_METEO_UKMO to 1.0,
            ),
        )
        assertEquals(15.0, exactTie, 0.001)
    }

    @Test
    fun weightedStdDevBandIsSymmetricWhenCenteredAndClampedOnSkewedOutlier() {
        // Symmetric ensemble: [10, 12, 14] equal weights -> median 12, stdDev sqrt(8/3) ≈ 1.633
        val symmetric = WeightedEnsembleCombiner.combineScalar(
            values = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 10.0,
                WeatherProviderId.OPEN_METEO_GFS to 12.0,
                WeatherProviderId.OPEN_METEO_UKMO to 14.0,
            ),
            weights = emptyMap(),
        )!!
        val expectedSigma = kotlin.math.sqrt(8.0 / 3.0)
        assertEquals(12.0, symmetric.weightedMean, 0.001)
        assertEquals(expectedSigma, symmetric.stdDev!!, 0.001)
        assertEquals(12.0 - expectedSigma, symmetric.bandLower(ErrorBandMode.STANDARD_DEVIATION), 0.001)
        assertEquals(12.0 + expectedSigma, symmetric.bandUpper(ErrorBandMode.STANDARD_DEVIATION), 0.001)
        assertEquals(10.0, symmetric.bandLower(ErrorBandMode.MIN_MAX), 0.001)
        assertEquals(14.0, symmetric.bandUpper(ErrorBandMode.MIN_MAX), 0.001)

        // Skewed with single high outlier: [10, 10, 11, 12, 27] -> median 11, mean 14, sigma sqrt(42.8) ≈ 6.542
        val skewed = WeightedEnsembleCombiner.combineScalar(
            values = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 10.0,
                WeatherProviderId.OPEN_METEO_GFS to 10.0,
                WeatherProviderId.OPEN_METEO_UKMO to 11.0,
                WeatherProviderId.OPEN_METEO_GEM to 12.0,
                WeatherProviderId.OPEN_METEO_DWD_ICON to 27.0,
            ),
            weights = emptyMap(),
        )!!
        val skewedSigma = kotlin.math.sqrt((16.0 + 16.0 + 9.0 + 4.0 + 169.0) / 5.0)
        assertEquals(11.0, skewed.weightedMean, 0.001)
        assertEquals(skewedSigma, skewed.stdDev!!, 0.001)
        // Lower bound clamped to min (10.0) instead of dropping below every model (4.46)
        assertEquals(10.0, skewed.bandLower(ErrorBandMode.STANDARD_DEVIATION), 0.001)
        // Upper bound trims extreme outlier 27.0 down to median + sigma (≈ 17.54)
        assertEquals(11.0 + skewedSigma, skewed.bandUpper(ErrorBandMode.STANDARD_DEVIATION), 0.001)
    }

    @Test
    fun hierarchicalConditionVotingPreventsSplitRainVoteAndMapsSkyCloudCover() {
        val baseHour = 1_764_864_000L
        fun condForecast(
            pid: WeatherProviderId,
            cond: WeatherCondition,
            cloudPercent: Double? = null,
        ) = ProviderForecast(
            providerId = pid,
            timezoneId = "UTC",
            utcOffsetSeconds = 0,
            fetchedAtEpochSec = baseHour,
            current = RawCurrentWeather(
                epochSec = baseHour,
                condition = cond,
                isDay = true,
                temperatureC = 10.0,
                cloudCoverPercent = cloudPercent,
            ),
            hourly = emptyList(),
            daily = emptyList(),
        )

        // 3 distinct liquid-rain labels (total weight 3) must beat 2 OVERCAST votes (total weight 2)
        val rainBeatsOvercast = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(
                condForecast(WeatherProviderId.OPEN_METEO_ECMWF, WeatherCondition.OVERCAST),
                condForecast(WeatherProviderId.OPEN_METEO_UKMO, WeatherCondition.OVERCAST),
                condForecast(WeatherProviderId.OPEN_METEO_DWD_ICON, WeatherCondition.SLIGHT_RAIN),
                condForecast(WeatherProviderId.OPEN_METEO_GFS, WeatherCondition.MODERATE_RAIN),
                condForecast(WeatherProviderId.OPEN_METEO_GEM, WeatherCondition.RAIN_SHOWERS),
            ),
            weights = emptyMap(),
            nowEpochSec = baseHour,
        )
        assertTrue(rainBeatsOvercast.current.condition.isPrecipitation)

        // SKY branch maps consensus cloud cover smoothly (<20 CLEAR, <45 MAINLY_CLEAR, <85 PARTLY_CLOUDY, >=85 OVERCAST)
        val clearSky = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(
                condForecast(WeatherProviderId.OPEN_METEO_ECMWF, WeatherCondition.OVERCAST, cloudPercent = 10.0),
                condForecast(WeatherProviderId.OPEN_METEO_GFS, WeatherCondition.OVERCAST, cloudPercent = 20.0),
            ),
            weights = emptyMap(),
            nowEpochSec = baseHour,
        )
        assertEquals(WeatherCondition.CLEAR, clearSky.current.condition)

        val partlyCloudy = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(
                condForecast(WeatherProviderId.OPEN_METEO_ECMWF, WeatherCondition.OVERCAST, cloudPercent = 60.0),
                condForecast(WeatherProviderId.OPEN_METEO_GFS, WeatherCondition.CLEAR, cloudPercent = 70.0),
            ),
            weights = emptyMap(),
            nowEpochSec = baseHour,
        )
        assertEquals(WeatherCondition.PARTLY_CLOUDY, partlyCloudy.current.condition)

        // Without cloud cover, SKY branch falls back to leaf vote
        val noCloudFallback = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(
                condForecast(WeatherProviderId.OPEN_METEO_ECMWF, WeatherCondition.MAINLY_CLEAR),
                condForecast(WeatherProviderId.OPEN_METEO_GFS, WeatherCondition.MAINLY_CLEAR),
                condForecast(WeatherProviderId.OPEN_METEO_UKMO, WeatherCondition.OVERCAST),
            ),
            weights = emptyMap(),
            nowEpochSec = baseHour,
        )
        assertEquals(WeatherCondition.MAINLY_CLEAR, noCloudFallback.current.condition)

        // FOG ties with SKY -> FOG wins by tiePriority
        val fogTie = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(
                condForecast(WeatherProviderId.OPEN_METEO_ECMWF, WeatherCondition.CLEAR, cloudPercent = 10.0),
                condForecast(WeatherProviderId.OPEN_METEO_GFS, WeatherCondition.FOG, cloudPercent = 10.0),
            ),
            weights = emptyMap(),
            nowEpochSec = baseHour,
        )
        assertEquals(WeatherCondition.FOG, fogTie.current.condition)

        // Group tie-breaker in precipitation branch: FREEZING > FROZEN > LIQUID
        val freezingTie = WeightedEnsembleCombiner.combine(
            place = berlin,
            forecasts = listOf(
                condForecast(WeatherProviderId.OPEN_METEO_ECMWF, WeatherCondition.MODERATE_SNOW),
                condForecast(WeatherProviderId.OPEN_METEO_GFS, WeatherCondition.FREEZING_RAIN),
            ),
            weights = emptyMap(),
            nowEpochSec = baseHour,
        )
        assertEquals(WeatherCondition.FREEZING_RAIN, freezingTie.current.condition)
    }
}
