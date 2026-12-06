package com.vortessence.weather.data.ensemble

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
    fun computesWeightedMeanAndMinMaxEnvelopeAcrossProviders() {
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

        // Weighted mean: (10*3 + 14*1) / 4 = 11.0; Min=10.0, Max=14.0
        assertEquals(11.0, snapshot.current.temperatureC.weightedMean, 0.001)
        assertEquals(10.0, snapshot.current.temperatureC.min, 0.001)
        assertEquals(14.0, snapshot.current.temperatureC.max, 0.001)
        assertTrue(snapshot.current.temperatureC.hasSpread)

        // Partial coverage: only MET Norway reported UV -> must remain 1.5 (not diluted by DWD weight)
        assertEquals(1.5, snapshot.current.uvIndex!!.weightedMean, 0.001)
        assertEquals(8000.0, snapshot.current.visibilityMeters!!.weightedMean, 0.001)

        // Circular wind direction between 350° (w=3) and 10° (w=1) -> near 355°
        val dir = snapshot.current.windDirectionDeg!!
        assertTrue("Expected wind direction near 355°, was $dir", dir in 352.0..358.0)

        // Pressure rose +3.0 hPa over past 3h -> RISING
        assertEquals(PressureTrend.RISING, snapshot.current.pressureTrend)

        // Consensus condition: DWD has weight 3 -> MODERATE_RAIN
        assertEquals(WeatherCondition.MODERATE_RAIN, snapshot.current.condition)

        // Daily weighted max: (11*3 + 15*1)/4 = 12.0, min=11.0, max=15.0
        val day = snapshot.daily.single()
        assertEquals(12.0, day.temperatureMaxC.weightedMean, 0.001)
        assertEquals(11.0, day.temperatureMaxC.min, 0.001)
        assertEquals(15.0, day.temperatureMaxC.max, 0.001)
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
}
