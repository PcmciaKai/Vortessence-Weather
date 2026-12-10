package com.vortessence.weather.ui.weather.components

import com.vortessence.weather.core.model.CurrentWeather
import com.vortessence.weather.core.model.DailyPoint
import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.HourlyPoint
import com.vortessence.weather.core.model.TemperatureUnit
import com.vortessence.weather.core.model.TimestampValue
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.model.WeatherSnapshot
import com.vortessence.weather.data.ensemble.WeightedEnsembleCombiner
import com.vortessence.weather.data.provider.ProviderForecast
import com.vortessence.weather.data.provider.RawHourlyPoint
import com.vortessence.weather.widget.WeatherWidgetUpdater
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class HourlyNowAlignmentTest {

    private fun hour(
        epochSec: Long,
        tempC: Double,
        condition: WeatherCondition = WeatherCondition.PARTLY_CLOUDY,
        isDay: Boolean = true,
        windKmh: Double = 10.0,
        gustKmh: Double = 18.0,
        windDirDeg: Double = 180.0,
        uv: Double = 2.0,
        pressureHpa: Double = 1012.0,
        precipProb: Double = 40.0,
        precipMm: Double = 1.2,
    ): HourlyPoint = HourlyPoint(
        epochSec = epochSec,
        condition = condition,
        isDay = isDay,
        temperatureC = EnsembleValue.constant(tempC),
        apparentTemperatureC = EnsembleValue.constant(tempC - 1.0),
        precipitationProbabilityPercent = EnsembleValue.constant(precipProb),
        precipitationMm = EnsembleValue.constant(precipMm),
        windSpeedKmh = EnsembleValue.constant(windKmh),
        windGustKmh = EnsembleValue.constant(gustKmh),
        windDirectionDeg = windDirDeg,
        surfacePressureHpa = EnsembleValue.constant(pressureHpa),
        uvIndex = EnsembleValue.constant(uv),
    )

    @Test
    fun alignsIndexZeroWithoutSplicingNullsAndKeepsRawPointsForPrecip() {
        val h22 = 1_700_006_400L // 2023-11-15T00:00:00Z
        val h23 = h22 + 3600L
        val currentTs = h22 + (38L * 60L)
        val now = h22 + (40L * 60L)

        val current = CurrentWeather(
            epochSec = currentTs,
            condition = WeatherCondition.CLEAR,
            isDay = false,
            temperatureC = EnsembleValue.constant(14.6),
            apparentTemperatureC = EnsembleValue.constant(13.2),
            windSpeedKmh = EnsembleValue.constant(25.0),
            windGustKmh = null,
            windDirectionDeg = 270.0,
            surfacePressureHpa = EnsembleValue.constant(1016.0),
            uvIndex = null,
            precipitationMm = EnsembleValue.constant(4.8),
        )
        val first = hour(epochSec = h22, tempC = 12.0, condition = WeatherCondition.MODERATE_RAIN)
        val second = hour(epochSec = h23, tempC = 14.5)

        val selection = selectVisibleHourlySelection(
            hourly = listOf(hour(epochSec = h22 - 3600L, tempC = 11.0), first, second),
            current = current,
            nowEpochSec = now,
            horizonHours = 24,
        )

        assertTrue(selection.firstIsNow)
        assertTrue(selection.firstIsAligned)
        assertEquals(2, selection.alignedPoints.size)

        val aligned = selection.alignedPoints[0]
        assertEquals(currentTs, aligned.epochSec)
        assertEquals(WeatherCondition.CLEAR, aligned.condition)
        assertFalse(aligned.isDay)
        assertEquals(14.6, aligned.temperatureC.weightedMean, 1e-6)
        assertEquals(13.2, aligned.apparentTemperatureC!!.weightedMean, 1e-6)
        assertEquals(25.0, aligned.windSpeedKmh!!.weightedMean, 1e-6)
        assertNull(aligned.windGustKmh)
        assertEquals(270.0, aligned.windDirectionDeg!!, 1e-6)
        assertEquals(1016.0, aligned.surfacePressureHpa!!.weightedMean, 1e-6)
        assertNull(aligned.uvIndex)
        assertEquals(second, selection.alignedPoints[1])

        // Raw slice stays untouched so the precipitation tab stays internally consistent
        assertEquals(first, selection.rawPoints[0])
        assertEquals(second, selection.rawPoints[1])
    }

    @Test
    fun clearsFirstIsNowAndTakesLatestSliceWhenOutsideOneHourWindow() {
        val h0 = 1_700_006_400L
        val h1 = h0 + 3600L
        val h2 = h0 + (2L * 3600L)
        val now = h1 + 3600L // h2 is current; test exact 3600s gap using only h0 and h1
        val current = CurrentWeather(
            epochSec = now,
            condition = WeatherCondition.OVERCAST,
            isDay = true,
            temperatureC = EnsembleValue.constant(19.0),
            apparentTemperatureC = EnsembleValue.constant(19.0),
        )
        val p0 = hour(epochSec = h0, tempC = 10.0)
        val p1 = hour(epochSec = h1, tempC = 12.0)

        val selection = selectVisibleHourlySelection(
            hourly = listOf(p0, p1),
            current = current,
            nowEpochSec = now,
            horizonHours = 1,
        )

        assertFalse(selection.firstIsNow)
        assertFalse(selection.firstIsAligned)
        assertEquals(listOf(p1), selection.alignedPoints)
        assertEquals(listOf(p1), selection.rawPoints)
        // Confirm exact 3600s boundary on a future point also skips alignment
        val futureSelection = selectVisibleHourlySelection(
            hourly = listOf(hour(epochSec = h2 + 3600L, tempC = 15.0)),
            current = current,
            nowEpochSec = h2,
            horizonHours = 24,
        )
        assertFalse(futureSelection.firstIsNow)
        assertFalse(futureSelection.firstIsAligned)
    }

    @Test
    fun skipsAlignmentWhenCurrentEpochIsStaleRelativeToNow() {
        val h22 = 1_700_006_400L
        val now = h22 + (20L * 60L)
        val staleCurrent = CurrentWeather(
            epochSec = h22 - (50L * 60L),
            condition = WeatherCondition.FOG,
            isDay = false,
            temperatureC = EnsembleValue.constant(5.0),
            apparentTemperatureC = EnsembleValue.constant(5.0),
        )
        val hourly = listOf(hour(epochSec = h22, tempC = 12.0))

        val selection = selectVisibleHourlySelection(
            hourly = hourly,
            current = staleCurrent,
            nowEpochSec = now,
            horizonHours = 24,
        )

        assertTrue(selection.firstIsNow)
        assertFalse(selection.firstIsAligned)
        assertEquals(hourly, selection.alignedPoints)
    }

    @Test
    fun sortsUnsortedHourlyInputAndPreservesFractionalHourPhase() {
        val h2130 = 1_700_006_400L + 1800L
        val h2230 = h2130 + 3600L
        val now = h2130 + (45L * 60L)
        val p1 = hour(epochSec = h2130, tempC = 24.0)
        val p2 = hour(epochSec = h2230, tempC = 23.0)

        val selection = selectVisibleHourlySelection(
            hourly = listOf(p2, p1),
            current = null,
            nowEpochSec = now,
            horizonHours = 24,
        )

        assertTrue(selection.firstIsNow)
        assertFalse(selection.firstIsAligned)
        assertEquals(listOf(p1, p2), selection.rawPoints)
    }

    @Test
    fun combineHourlyPreservesHalfHourUtcPhase() {
        val base = 1_700_006_400L + 1800L
        val next = base + 3600L
        val place = WeatherPlace(
            id = "in-del",
            name = "New Delhi",
            latitude = 28.6139,
            longitude = 77.2090,
            timezoneId = "Asia/Kolkata",
        )
        val forecast = ProviderForecast(
            providerId = WeatherProviderId.OPEN_METEO_ECMWF,
            timezoneId = "Asia/Kolkata",
            utcOffsetSeconds = 19_800,
            fetchedAtEpochSec = base + 600L,
            current = null,
            hourly = listOf(
                RawHourlyPoint(epochSec = base, condition = WeatherCondition.CLEAR, isDay = true, temperatureC = 26.0),
                RawHourlyPoint(epochSec = next, condition = WeatherCondition.CLEAR, isDay = true, temperatureC = 25.0),
            ),
            daily = emptyList(),
        )

        val snapshot = WeightedEnsembleCombiner.combine(
            place = place,
            forecasts = listOf(forecast),
            weights = mapOf(WeatherProviderId.OPEN_METEO_ECMWF to 1.0),
            nowEpochSec = base + 600L,
        )

        assertEquals(listOf(base, next), snapshot.hourly.map { it.epochSec })
    }

    @Test
    fun aqiSelectionAlignsIndexZeroAndHandlesStaleSeries() {
        val h22 = 1_700_006_400L
        val h23 = h22 + 3600L
        val now = h22 + (30L * 60L)
        val aligned = selectVisibleAqiSelection(
            series = listOf(TimestampValue(h23, 30.0), TimestampValue(h22, 22.0)),
            currentAqiValue = 45,
            nowEpochSec = now,
            currentEpochSec = now,
            horizonHours = 24,
        )
        assertTrue(aligned.firstIsNow)
        assertTrue(aligned.firstIsAligned)
        assertEquals(TimestampValue(now, 45.0), aligned.points[0])
        assertEquals(TimestampValue(h23, 30.0), aligned.points[1])

        val stale = selectVisibleAqiSelection(
            series = listOf(TimestampValue(h22 - 7200L, 18.0), TimestampValue(h22, 22.0)),
            currentAqiValue = 45,
            nowEpochSec = h22 + 7200L,
            currentEpochSec = h22 + 7200L,
            horizonHours = 1,
        )
        assertFalse(stale.firstIsNow)
        assertFalse(stale.firstIsAligned)
        assertEquals(listOf(TimestampValue(h22, 22.0)), stale.points)
    }

    @Test
    fun widgetSliceAnchorsTodayAndHourlyToFetchedAt() {
        val day1 = 1_699_920_000L // 2023-11-14T00:00:00Z
        val day2 = 1_700_006_400L // 2023-11-15T00:00:00Z
        val fetched = day2 + (25L * 60L)
        val snapshot = WeatherSnapshot(
            placeId = "test",
            timezoneId = "UTC",
            utcOffsetSeconds = 0,
            fetchedAtEpochSec = fetched,
            activeProviders = listOf(WeatherProviderId.OPEN_METEO_ECMWF),
            current = CurrentWeather(
                epochSec = fetched,
                condition = WeatherCondition.CLEAR,
                isDay = false,
                temperatureC = EnsembleValue.constant(10.0),
                apparentTemperatureC = EnsembleValue.constant(9.0),
            ),
            hourly = listOf(
                hour(day2 - 3600L, 11.0),
                hour(day2, 10.0),
                hour(day2 + 3600L, 9.0),
            ),
            daily = listOf(
                DailyPoint(
                    localDateIso = "2023-11-14",
                    epochSec = day1,
                    condition = WeatherCondition.CLEAR,
                    temperatureMinC = EnsembleValue.constant(5.0),
                    temperatureMaxC = EnsembleValue.constant(15.0),
                ),
                DailyPoint(
                    localDateIso = "2023-11-15",
                    epochSec = day2,
                    condition = WeatherCondition.CLEAR,
                    temperatureMinC = EnsembleValue.constant(4.0),
                    temperatureMaxC = EnsembleValue.constant(12.0),
                ),
            ),
        )

        val slice = WeatherWidgetUpdater.selectWidgetSnapshotSlice(snapshot)
        assertEquals("2023-11-15", slice.today?.localDateIso)
        assertEquals(listOf(day2, day2 + 3600L), slice.upcomingHourly.map { it.epochSec })
    }

    @Test
    fun formatTemperatureRoundsHalfUpSymmetrically() {
        assertEquals("1°C", UnitFormatter.formatTemperature(0.5, TemperatureUnit.CELSIUS, locale = Locale.US))
        assertEquals("-1°C", UnitFormatter.formatTemperature(-0.5, TemperatureUnit.CELSIUS, locale = Locale.US))
        assertEquals("13°C", UnitFormatter.formatTemperature(12.5, TemperatureUnit.CELSIUS, locale = Locale.US))
    }
}
