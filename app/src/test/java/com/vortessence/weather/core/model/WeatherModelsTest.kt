package com.vortessence.weather.core.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WeatherModelsTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Test
    fun wmoCodeMappingCoversStandardAndUnknownCodes() {
        assertEquals(WeatherCondition.CLEAR, WeatherCondition.fromWmoCode(0))
        assertEquals(WeatherCondition.MODERATE_RAIN, WeatherCondition.fromWmoCode(63))
        assertEquals(WeatherCondition.THUNDERSTORM_WITH_HAIL, WeatherCondition.fromWmoCode(99))
        assertEquals(WeatherCondition.UNKNOWN, WeatherCondition.fromWmoCode(999))
        assertEquals(WeatherCondition.UNKNOWN, WeatherCondition.fromWmoCode(null))
    }

    @Test
    fun ensembleSpreadReflectsMultipleDistinctProviders() {
        val single = EnsembleValue.single(WeatherProviderId.MET_NORWAY, 14.0)
        assertFalse(single.hasSpread)

        val agreeing = EnsembleValue(
            weightedMean = 14.0,
            min = 14.0,
            max = 14.0,
            byProvider = mapOf(
                WeatherProviderId.MET_NORWAY to 14.0,
                WeatherProviderId.BRIGHT_SKY_DWD to 14.0,
            ),
        )
        assertFalse(agreeing.hasSpread)

        val spreading = EnsembleValue(
            weightedMean = 15.0,
            min = 14.0,
            max = 16.0,
            byProvider = mapOf(
                WeatherProviderId.MET_NORWAY to 14.0,
                WeatherProviderId.BRIGHT_SKY_DWD to 16.0,
            ),
        )
        assertTrue(spreading.hasSpread)
    }

    @Test
    fun userSettingsSanitizesInvalidProviderWeights() {
        val empty = UserSettings(providerWeights = emptyMap())
        assertEquals(UserSettings.DEFAULT_PROVIDER_WEIGHTS, empty.activeProviderWeights)

        val invalidOnly = UserSettings(
            providerWeights = mapOf(
                WeatherProviderId.BRIGHT_SKY_DWD to 0.0,
                WeatherProviderId.MET_NORWAY to Double.NaN,
                WeatherProviderId.OPEN_METEO_ECMWF to -2.0,
            ),
        )
        assertEquals(UserSettings.DEFAULT_PROVIDER_WEIGHTS, invalidOnly.activeProviderWeights)
    }

    @Test
    fun weatherPlaceSubtitleDeduplicatesAdminRegionMatchingName() {
        val berlin = WeatherPlace(
            id = "de_berlin",
            name = "Berlin",
            adminRegion = "Berlin",
            country = "Germany",
            countryCode = "DE",
            latitude = 52.52,
            longitude = 13.405,
            timezoneId = "Europe/Berlin",
        )
        assertEquals("Germany", berlin.subtitle)

        val munich = WeatherPlace(
            id = "de_munich",
            name = "Munich",
            adminRegion = "Bavaria",
            country = "Germany",
            countryCode = "DE",
            latitude = 48.137,
            longitude = 11.575,
            timezoneId = "Europe/Berlin",
        )
        assertEquals("Bavaria, Germany", munich.subtitle)
    }

    @Test
    fun weatherSnapshotSerializationRoundTrip() {
        val snapshot = WeatherSnapshot(
            placeId = "de_berlin",
            timezoneId = "Europe/Berlin",
            utcOffsetSeconds = 3600,
            fetchedAtEpochSec = 1_764_864_000L,
            activeProviders = listOf(WeatherProviderId.BRIGHT_SKY_DWD, WeatherProviderId.MET_NORWAY),
            current = CurrentWeather(
                epochSec = 1_764_864_000L,
                condition = WeatherCondition.PARTLY_CLOUDY,
                isDay = true,
                temperatureC = EnsembleValue(
                    weightedMean = 8.5,
                    min = 8.0,
                    max = 9.0,
                    byProvider = mapOf(
                        WeatherProviderId.BRIGHT_SKY_DWD to 8.0,
                        WeatherProviderId.MET_NORWAY to 9.0,
                    ),
                ),
                apparentTemperatureC = EnsembleValue.constant(6.2),
                pressureTrend = PressureTrend.RISING,
            ),
            hourly = emptyList(),
            daily = emptyList(),
            warnings = listOf(
                WeatherWarning(
                    id = "dwd-1",
                    title = "Wind Gusts",
                    headline = "Official Warning of Wind Gusts",
                    description = "Gusts up to 65 km/h expected.",
                    severity = WarningSeverity.MODERATE,
                    issuer = "Deutscher Wetterdienst",
                ),
            ),
        )

        val encoded = json.encodeToString(snapshot)
        val decoded = json.decodeFromString<WeatherSnapshot>(encoded)
        assertEquals(snapshot, decoded)
    }

    @Test
    fun legacySettingsAndEnsembleJsonDecodeGracefully() {
        val legacySettingsJson = """{"aggregationMode":"WEIGHTED_MEAN","lineageBalancing":false}"""
        val decodedSettings = json.decodeFromString<UserSettings>(legacySettingsJson)
        assertEquals(ErrorBandMode.MIN_MAX, decodedSettings.errorBandMode)
        assertFalse(decodedSettings.lineageBalancing)

        val legacyEnsembleJson = """
            {
              "weightedMean": 12.0,
              "min": 10.0,
              "max": 14.0,
              "byProvider": {
                "OPEN_METEO_ECMWF": 10.0,
                "OPEN_METEO_GFS": 12.0,
                "OPEN_METEO_UKMO": 14.0
              }
            }
        """.trimIndent()
        val decodedEnsemble = json.decodeFromString<EnsembleValue>(legacyEnsembleJson)
        val expectedSigma = kotlin.math.sqrt(8.0 / 3.0)
        assertEquals(expectedSigma, decodedEnsemble.resolvedStdDev, 0.001)
        assertEquals(12.0 - expectedSigma, decodedEnsemble.bandLower(ErrorBandMode.STANDARD_DEVIATION), 0.001)
        assertEquals(12.0 + expectedSigma, decodedEnsemble.bandUpper(ErrorBandMode.STANDARD_DEVIATION), 0.001)
    }

    @Test
    fun ensembleValueHandlesInvertedBoundsAndNonFiniteEntriesWithoutThrowing() {
        val inverted = EnsembleValue(
            weightedMean = 10.0,
            min = 12.0,
            max = 8.0,
            byProvider = mapOf(
                WeatherProviderId.MET_NORWAY to 8.0,
                WeatherProviderId.BRIGHT_SKY_DWD to 12.0,
            ),
            stdDev = 2.0,
        )
        assertEquals(10.0, inverted.bandLower(ErrorBandMode.STANDARD_DEVIATION), 0.0)
        assertEquals(10.0, inverted.bandUpper(ErrorBandMode.STANDARD_DEVIATION), 0.0)

        val withNonFiniteProviders = EnsembleValue(
            weightedMean = 12.0,
            min = 10.0,
            max = 14.0,
            byProvider = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 10.0,
                WeatherProviderId.OPEN_METEO_GFS to Double.NaN,
                WeatherProviderId.OPEN_METEO_UKMO to Double.POSITIVE_INFINITY,
                WeatherProviderId.MET_NORWAY to 14.0,
            ),
        )
        assertEquals(2.0, withNonFiniteProviders.resolvedStdDev, 0.001)
        assertEquals(10.0, withNonFiniteProviders.bandLower(ErrorBandMode.STANDARD_DEVIATION), 0.001)
        assertEquals(14.0, withNonFiniteProviders.bandUpper(ErrorBandMode.STANDARD_DEVIATION), 0.001)

        val singleFiniteProvider = EnsembleValue(
            weightedMean = 10.0,
            min = 10.0,
            max = 10.0,
            byProvider = mapOf(
                WeatherProviderId.OPEN_METEO_ECMWF to 10.0,
                WeatherProviderId.OPEN_METEO_GFS to Double.NaN,
            ),
        )
        assertEquals(0.0, singleFiniteProvider.resolvedStdDev, 0.0)
        assertFalse(
            EnsembleValue(
                weightedMean = 10.0,
                min = Double.NEGATIVE_INFINITY,
                max = 12.0,
                byProvider = mapOf(
                    WeatherProviderId.MET_NORWAY to 10.0,
                    WeatherProviderId.BRIGHT_SKY_DWD to 12.0,
                ),
            ).hasSpread,
        )
    }
}
