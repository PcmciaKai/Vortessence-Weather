package com.vortessence.weather.ui.weather.components

import com.vortessence.weather.core.model.CurrentWeather
import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.HourlyPoint
import com.vortessence.weather.core.model.WeatherCondition
import org.junit.Assert.assertEquals
import org.junit.Test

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
    fun alignsIndexZeroWithCurrentWithinSameHourAndPreservesPrecipAndLaterHours() {
        val h22 = 1_700_006_400L // aligned to exact hour
        val h23 = h22 + 3600L
        val now = h22 + 40L * 60L // 22:40

        val current = CurrentWeather(
            epochSec = now,
            condition = WeatherCondition.CLEAR,
            isDay = false,
            temperatureC = EnsembleValue.constant(14.6),
            apparentTemperatureC = EnsembleValue.constant(13.2),
            windSpeedKmh = EnsembleValue.constant(15.0),
            windGustKmh = null, // should fall back to hourly value
            windDirectionDeg = 270.0,
            surfacePressureHpa = EnsembleValue.constant(1016.0),
            uvIndex = null, // should fall back to hourly value
            precipitationMm = EnsembleValue.constant(4.8),
        )
        val first = hour(epochSec = h22, tempC = 12.0)
        val second = hour(epochSec = h23, tempC = 14.5)

        val visible = selectVisibleHourlyPoints(
            hourly = listOf(hour(epochSec = h22 - 3600L, tempC = 11.0), first, second),
            current = current,
            nowEpochSec = now,
            horizonHours = 24,
        )

        assertEquals(2, visible.size)
        val aligned = visible[0]
        assertEquals(now, aligned.epochSec)
        assertEquals(WeatherCondition.CLEAR, aligned.condition)
        assertEquals(false, aligned.isDay)
        assertEquals(14.6, aligned.temperatureC.weightedMean, 1e-6)
        assertEquals(13.2, aligned.apparentTemperatureC!!.weightedMean, 1e-6)
        assertEquals(15.0, aligned.windSpeedKmh!!.weightedMean, 1e-6)
        assertEquals(18.0, aligned.windGustKmh!!.weightedMean, 1e-6)
        assertEquals(270.0, aligned.windDirectionDeg!!, 1e-6)
        assertEquals(1016.0, aligned.surfacePressureHpa!!.weightedMean, 1e-6)
        assertEquals(2.0, aligned.uvIndex!!.weightedMean, 1e-6)
        // Precipitation stays on the hourly forecast bucket
        assertEquals(40.0, aligned.precipitationProbabilityPercent!!.weightedMean, 1e-6)
        assertEquals(1.2, aligned.precipitationMm!!.weightedMean, 1e-6)
        // Subsequent hours remain untouched
        assertEquals(second, visible[1])
    }

    @Test
    fun leavesFirstPointUnchangedWhenOutsideOneHourWindow() {
        val staleHour = 1_700_006_400L
        val now = staleHour + 7200L
        val current = CurrentWeather(
            epochSec = now,
            condition = WeatherCondition.OVERCAST,
            isDay = true,
            temperatureC = EnsembleValue.constant(19.0),
            apparentTemperatureC = EnsembleValue.constant(19.0),
        )
        val hourly = listOf(hour(epochSec = staleHour, tempC = 12.0))

        val visible = selectVisibleHourlyPoints(
            hourly = hourly,
            current = current,
            nowEpochSec = now,
            horizonHours = 24,
        )

        assertEquals(hourly, visible)
    }

    @Test
    fun leavesFirstPointUnchangedWhenCurrentIsNull() {
        val h22 = 1_700_006_400L
        val hourly = listOf(hour(epochSec = h22, tempC = 12.0))

        val visible = selectVisibleHourlyPoints(
            hourly = hourly,
            current = null,
            nowEpochSec = h22 + 1200L,
            horizonHours = 24,
        )

        assertEquals(hourly, visible)
    }
}
