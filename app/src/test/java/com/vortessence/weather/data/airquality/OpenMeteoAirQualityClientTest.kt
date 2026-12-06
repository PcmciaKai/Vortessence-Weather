package com.vortessence.weather.data.airquality

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class OpenMeteoAirQualityClientTest {

    @Test
    fun mapResponse_mapsHourlyPollutantsAlongsideAqiSeries() {
        val dto = OpenMeteoAqiResponseDto(
            current = OpenMeteoAqiCurrentDto(
                time = 1_700_000_000L,
                europeanAqi = 24.0,
                usAqi = 42.0,
                pm25 = 8.4,
                pm10 = 14.2,
                ozone = 62.0,
                nitrogenDioxide = 12.0,
                sulphurDioxide = 3.0,
                carbonMonoxide = 240.0,
            ),
            hourly = OpenMeteoAqiHourlyDto(
                time = listOf(1_700_000_000L, 1_700_003_600L, 1_700_007_200L),
                europeanAqi = listOf(24.0, 35.0, 48.0),
                usAqi = listOf(42.0, 58.0, 74.0),
                pm25 = listOf(8.4, 15.6, 22.1),
                pm10 = listOf(14.2, 24.8, 36.5),
                ozone = listOf(62.0, 78.0, 91.0),
                nitrogenDioxide = listOf(12.0, 18.0, 26.0),
                sulphurDioxide = listOf(3.0, 4.0, 5.0),
                carbonMonoxide = listOf(240.0, 310.0, 390.0),
            ),
        )

        val bundle = OpenMeteoAirQualityClient.mapResponse(dto, fetchedAtEpochSec = 1_700_000_000L)
        val aqi = bundle.airQuality
        assertNotNull(aqi)
        aqi!!

        assertEquals(3, aqi.hourlyEuropeanAqi.size)
        assertEquals(3, aqi.hourlyPollutants.size)
        assertEquals(1_700_003_600L, aqi.hourlyPollutants[1].epochSec)
        assertEquals(15.6, aqi.hourlyPollutants[1].pm25!!, 1e-6)
        assertEquals(24.8, aqi.hourlyPollutants[1].pm10!!, 1e-6)
        assertEquals(78.0, aqi.hourlyPollutants[1].ozone!!, 1e-6)
        assertEquals(18.0, aqi.hourlyPollutants[1].nitrogenDioxide!!, 1e-6)
        assertEquals(4.0, aqi.hourlyPollutants[1].sulphurDioxide!!, 1e-6)
        assertEquals(310.0, aqi.hourlyPollutants[1].carbonMonoxide!!, 1e-6)
    }

    @Test
    fun mapResponse_mapsHourlyPollenAndSupportsLegacyJsonDefaults() {
        val dto = OpenMeteoAqiResponseDto(
            current = OpenMeteoAqiCurrentDto(
                time = 1_700_000_000L,
                alderPollen = 4.0,
                birchPollen = 82.0,
                grassPollen = 15.0,
                mugwortPollen = 0.0,
                olivePollen = 0.0,
                ragweedPollen = 0.0,
            ),
            hourly = OpenMeteoAqiHourlyDto(
                time = listOf(1_700_000_000L, 1_700_003_600L, 1_700_007_200L),
                alderPollen = listOf(4.0, null, 6.0),
                birchPollen = listOf(82.0, null, 110.0),
                grassPollen = listOf(15.0, null, -1.0),
                mugwortPollen = listOf(0.0, null, 0.0),
                olivePollen = listOf(0.0, null, 0.0),
                ragweedPollen = listOf(0.0, null, 0.0),
            ),
        )

        val bundle = OpenMeteoAirQualityClient.mapResponse(dto, fetchedAtEpochSec = 1_700_000_000L)
        val pollen = bundle.pollen
        assertNotNull(pollen)
        pollen!!

        // Middle all-null hourly row is skipped; negative count clamps to 0.0
        assertEquals(2, pollen.hourly.size)
        assertEquals(82.0, pollen.hourly[0].birch!!, 1e-6)
        assertEquals(110.0, pollen.hourly[1].birch!!, 1e-6)
        assertEquals(0.0, pollen.hourly[1].grass!!, 1e-6)

        // Legacy cached PollenData / UserSettings JSON without new fields still decodes cleanly
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val legacyPollen = json.decodeFromString<com.vortessence.weather.core.model.PollenData>(
            """{"fetchedAtEpochSec":1700000000,"birch":12.0}""",
        )
        assertEquals(12.0, legacyPollen.birch!!, 1e-6)
        assertEquals(0, legacyPollen.hourly.size)

        val legacySettings = json.decodeFromString<com.vortessence.weather.core.model.UserSettings>(
            """{"reducedMotion":true}""",
        )
        assertEquals(true, legacySettings.reducedMotion)
        assertEquals(0, legacySettings.pollenSensitivities.size)
    }
}
