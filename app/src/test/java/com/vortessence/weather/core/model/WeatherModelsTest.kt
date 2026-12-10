package com.vortessence.weather.core.model

import com.vortessence.weather.ui.weather.WeatherViewModel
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

    @Test
    fun panelOrderNormalizesMovesAndFiltersVisibility() {
        val defaults = UserSettings()
        assertEquals(WeatherPanelId.entries, defaults.normalizedPanelOrder)
        assertEquals(WeatherPanelId.entries, defaults.visiblePanels)
        assertEquals(true, defaults.isDefaultPanelLayout)
        assertEquals(true, defaults.shouldFetchAirQualityData)
        assertEquals(true, defaults.shouldFetchWarnings)

        val partialWithDuplicates = listOf(
            WeatherPanelId.RADAR,
            WeatherPanelId.HOURLY,
            WeatherPanelId.RADAR,
        )
        val normalized = UserSettings.normalizePanelOrder(partialWithDuplicates)
        assertEquals(WeatherPanelId.entries.size, normalized.size)
        assertEquals(WeatherPanelId.RADAR, normalized[0])
        assertEquals(WeatherPanelId.HOURLY, normalized[1])
        assertEquals(WeatherPanelId.WARNINGS, normalized[2])

        val moved = UserSettings.movePanel(defaults.panelOrder, fromIndex = 4, toIndex = 1)
        assertEquals(WeatherPanelId.RADAR, moved[1])
        assertEquals(WeatherPanelId.CORE_METRICS, moved[2])
        assertEquals(normalized, UserSettings.movePanel(partialWithDuplicates, fromIndex = 2, toIndex = 2))
        assertEquals(defaults.panelOrder, UserSettings.movePanel(defaults.panelOrder, fromIndex = -1, toIndex = 2))
        assertEquals(defaults.panelOrder, UserSettings.movePanel(defaults.panelOrder, fromIndex = 0, toIndex = 99))

        val aqiOnlyHidden = UserSettings(hiddenPanels = setOf(WeatherPanelId.AIR_QUALITY))
        assertEquals(true, aqiOnlyHidden.shouldFetchAirQualityData)
        assertFalse(aqiOnlyHidden.isDefaultPanelLayout)
        assertFalse(WeatherPanelId.AIR_QUALITY in aqiOnlyHidden.visiblePanels)

        val aqiAndPollenAndWarningsHidden = UserSettings(
            panelOrder = moved,
            hiddenPanels = setOf(
                WeatherPanelId.AIR_QUALITY,
                WeatherPanelId.POLLEN,
                WeatherPanelId.WARNINGS,
            ),
        )
        assertFalse(aqiAndPollenAndWarningsHidden.shouldFetchAirQualityData)
        assertFalse(aqiAndPollenAndWarningsHidden.shouldFetchWarnings)
        assertEquals(WeatherPanelId.entries.size - 3, aqiAndPollenAndWarningsHidden.visiblePanels.size)

        val roundTripped = json.decodeFromString<UserSettings>(json.encodeToString(aqiAndPollenAndWarningsHidden))
        assertEquals(aqiAndPollenAndWarningsHidden.normalizedPanelOrder, roundTripped.normalizedPanelOrder)
        assertEquals(aqiAndPollenAndWarningsHidden.hiddenPanels, roundTripped.hiddenPanels)

        val step1 = UserSettings.movePanel(defaults.panelOrder, WeatherPanelId.WARNINGS, delta = 1)
        val step2 = UserSettings.movePanel(step1, WeatherPanelId.WARNINGS, delta = 1)
        assertEquals(WeatherPanelId.WARNINGS, step2[2])
        assertEquals(defaults.panelOrder, UserSettings.movePanel(defaults.panelOrder, WeatherPanelId.WARNINGS, delta = -1))
        assertEquals(defaults.panelOrder, UserSettings.movePanel(defaults.panelOrder, WeatherPanelId.SUN_MOON, delta = 1))

        val legacyDecoded = json.decodeFromString<UserSettings>("""{"reducedMotion":true}""")
        assertEquals(UserSettings.DEFAULT_PANEL_ORDER, legacyDecoded.normalizedPanelOrder)
        assertEquals(emptySet<WeatherPanelId>(), legacyDecoded.hiddenPanels)
    }

    @Test
    fun fetchConfigRefreshAvoidsRedundantCallsAndClearsStaleWarnings() {
        val base = WeatherViewModel.WeatherFetchConfig(
            activeProviderWeights = UserSettings.DEFAULT_PROVIDER_WEIGHTS,
            warningSource = WarningSourcePreference.AUTO,
            lineageBalancing = true,
            shouldFetchAirQualityData = true,
            shouldFetchWarnings = true,
        )

        // Hiding panels never triggers a refresh
        val hiddenWarn = base.copy(shouldFetchWarnings = false)
        assertFalse(WeatherViewModel.shouldRefreshForFetchConfig(base, hiddenWarn, WarningSourcePreference.AUTO))
        val hiddenAqi = base.copy(shouldFetchAirQualityData = false)
        assertFalse(WeatherViewModel.shouldRefreshForFetchConfig(base, hiddenAqi, WarningSourcePreference.AUTO))

        // Changing warning source while hidden does not trigger a refresh
        val hiddenWarnOff = hiddenWarn.copy(warningSource = WarningSourcePreference.OFF)
        assertFalse(WeatherViewModel.shouldRefreshForFetchConfig(hiddenWarn, hiddenWarnOff, WarningSourcePreference.AUTO))

        // Re-enabling warnings with OFF still refreshes if previously fetched with AUTO (clears stale banner)
        val visibleWarnOff = hiddenWarnOff.copy(shouldFetchWarnings = true)
        assertTrue(WeatherViewModel.shouldRefreshForFetchConfig(hiddenWarnOff, visibleWarnOff, WarningSourcePreference.AUTO))

        // Re-enabling warnings with OFF does NOT refresh when warnings were already OFF or never visible
        assertFalse(WeatherViewModel.shouldRefreshForFetchConfig(hiddenWarnOff, visibleWarnOff, WarningSourcePreference.OFF))
        assertFalse(WeatherViewModel.shouldRefreshForFetchConfig(hiddenWarnOff, visibleWarnOff, null))

        // Re-enabling warnings with an active source or re-enabling AQI triggers a refresh
        assertTrue(WeatherViewModel.shouldRefreshForFetchConfig(hiddenWarn, base, WarningSourcePreference.AUTO))
        assertTrue(WeatherViewModel.shouldRefreshForFetchConfig(hiddenAqi, base, WarningSourcePreference.AUTO))
    }
}
