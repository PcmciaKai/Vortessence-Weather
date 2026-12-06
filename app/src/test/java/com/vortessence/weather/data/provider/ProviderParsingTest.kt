package com.vortessence.weather.data.provider

import com.vortessence.weather.core.model.WarningSeverity
import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.data.airquality.OpenMeteoAirQualityClient
import com.vortessence.weather.data.airquality.OpenMeteoAqiCurrentDto
import com.vortessence.weather.data.airquality.OpenMeteoAqiHourlyDto
import com.vortessence.weather.data.airquality.OpenMeteoAqiResponseDto
import com.vortessence.weather.data.ensemble.WeightedEnsembleCombiner
import com.vortessence.weather.data.geocoding.OpenMeteoGeocodingClient
import com.vortessence.weather.data.warnings.BrightSkyAlertDto
import com.vortessence.weather.data.warnings.BrightSkyAlertsResponseDto
import com.vortessence.weather.data.warnings.NwsAlertFeatureDto
import com.vortessence.weather.data.warnings.NwsAlertPropertiesDto
import com.vortessence.weather.data.warnings.NwsAlertsResponseDto
import com.vortessence.weather.data.warnings.WarningService
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class ProviderParsingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
        explicitNulls = false
    }

    @Test
    fun openMeteoMapsCurrentHourlyDailyAndUrlModels() {
        val urlIcon = OpenMeteoProvider.buildForecastUrl(WeatherProviderId.OPEN_METEO_DWD_ICON, 52.52, 13.405)
        assertTrue(urlIcon.contains("models=icon_seamless"))
        assertTrue(urlIcon.contains("past_hours=3"))
        assertTrue(urlIcon.contains("&current="))
        assertTrue(urlIcon.contains("pressure_msl"))
        assertFalse(urlIcon.contains("surface_pressure"))

        val urlEcmwf = OpenMeteoProvider.buildForecastUrl(WeatherProviderId.OPEN_METEO_ECMWF, 52.52, 13.405)
        assertTrue(urlEcmwf.contains("models=ecmwf_ifs"))
        assertFalse(urlEcmwf.contains("ecmwf_ifs025"))

        val rawJson = """
            {
              "timezone": "Europe/Berlin",
              "utc_offset_seconds": 3600,
              "current": {
                "time": 1764864000,
                "temperature_2m": 7.4,
                "relative_humidity_2m": 82.0,
                "apparent_temperature": 4.9,
                "is_day": 0,
                "precipitation": 0.4,
                "weather_code": 61,
                "cloud_cover": 95.0,
                "pressure_msl": 1008.2,
                "wind_speed_10m": 18.5,
                "wind_direction_10m": 240.0,
                "wind_gusts_10m": 32.0
              },
              "hourly": {
                "time": [1764864000, 1764867600],
                "temperature_2m": [7.4, null],
                "dew_point_2m": [4.5, 4.1],
                "pressure_msl": [1008.2, 1007.9],
                "visibility": [9500.0, 8000.0],
                "uv_index": [0.0, 0.0],
                "precipitation_probability": [70.0, 60.0],
                "precipitation": [0.4, 0.2],
                "weather_code": [61, 61],
                "is_day": [0, 0]
              },
              "daily": {
                "time": [1764802800],
                "weather_code": [61],
                "temperature_2m_max": [9.2],
                "temperature_2m_min": [3.1],
                "sunrise": [1764831600],
                "sunset": [1764859800],
                "daylight_duration": [28200.0],
                "precipitation_sum": [3.6],
                "precipitation_probability_max": [85.0]
              }
            }
        """.trimIndent()

        val root = json.parseToJsonElement(rawJson).jsonObject
        val forecast = OpenMeteoProvider.mapResponse(WeatherProviderId.OPEN_METEO_DWD_ICON, root, 1_764_864_000L)

        assertEquals(1, forecast.hourly.size) // null temperature entry safely skipped
        assertEquals(4.5, forecast.current!!.dewPointC!!, 0.001) // inherited from matching hour
        assertEquals(9500.0, forecast.current.visibilityMeters!!, 0.001)
        assertEquals(1008.2, forecast.current.surfacePressureHpa!!, 0.001)
        assertEquals(1008.2, forecast.hourly.single().surfacePressureHpa!!, 0.001)
        assertEquals(WeatherCondition.SLIGHT_RAIN, forecast.current.condition)
        assertEquals(1, forecast.daily.size)
        assertEquals(28200L, forecast.daily.single().daylightDurationSec)
    }

    @Test
    fun openMeteoBatchesMultipleModelsOmitsCurrentAndHandlesOmittedRegional() {
        val batchUrl = OpenMeteoProvider.buildBatchForecastUrl(
            listOf(
                WeatherProviderId.OPEN_METEO_ECMWF,
                WeatherProviderId.OPEN_METEO_DWD_ICON,
                WeatherProviderId.OPEN_METEO_AUTO,
            ),
            52.52,
            13.405,
        )
        assertTrue(batchUrl.contains("models=ecmwf_ifs,icon_seamless,best_match"))
        assertFalse(batchUrl.contains("&current="))

        // Multi-model response where regional meteoswiss is omitted and knmi is all-null,
        // and an unsuffixed `current` block (Open-Meteo quirk) must NOT be cloned onto batch models.
        val multiJson = """
            {
              "timezone": "Europe/Berlin",
              "utc_offset_seconds": 3600,
              "current": {
                "time": 1764864000,
                "temperature_2m": 99.0,
                "weather_code": 0
              },
              "hourly": {
                "time": [1764864000],
                "is_day": [1],
                "temperature_2m_ecmwf_ifs": [8.0],
                "pressure_msl_ecmwf_ifs": [1012.5],
                "weather_code_ecmwf_ifs": [3],
                "temperature_2m_icon_seamless": [6.5],
                "pressure_msl_icon_seamless": [1013.0],
                "weather_code_icon_seamless": [61],
                "temperature_2m_knmi_harmonie_arome_europe": [null]
              },
              "daily": {
                "time": [1764802800],
                "sunrise": [1764831600],
                "sunset": [1764859800],
                "temperature_2m_min_ecmwf_ifs": [2.0],
                "temperature_2m_max_ecmwf_ifs": [10.0],
                "weather_code_ecmwf_ifs": [3],
                "temperature_2m_min_icon_seamless": [1.5],
                "temperature_2m_max_icon_seamless": [9.0],
                "weather_code_icon_seamless": [61]
              }
            }
        """.trimIndent()

        val forecasts = OpenMeteoProvider.mapBatchResponse(
            requestedProviders = listOf(
                WeatherProviderId.OPEN_METEO_ECMWF,
                WeatherProviderId.OPEN_METEO_DWD_ICON,
                WeatherProviderId.OPEN_METEO_METEOSWISS,
                WeatherProviderId.OPEN_METEO_KNMI_HARMONIE,
            ),
            root = json.parseToJsonElement(multiJson).jsonObject,
            fetchedAtEpochSec = 1_764_864_000L,
        )
        assertEquals(
            listOf(WeatherProviderId.OPEN_METEO_ECMWF, WeatherProviderId.OPEN_METEO_DWD_ICON),
            forecasts.map { it.providerId },
        )
        assertNull(forecasts[0].current)
        assertNull(forecasts[1].current)
        assertEquals(8.0, forecasts[0].hourly.single().temperatureC, 0.001)
        assertEquals(6.5, forecasts[1].hourly.single().temperatureC, 0.001)
        assertEquals(1764831600L, forecasts[0].daily.single().sunriseEpochSec)

        // When only 1 global model survives in a mixed global+regional batch, Open-Meteo returns bare keys.
        val bareFallbackJson = """
            {
              "timezone": "Europe/Berlin",
              "hourly": {
                "time": [1764864000],
                "temperature_2m": [11.2],
                "weather_code": [2]
              }
            }
        """.trimIndent()
        val bareForecasts = OpenMeteoProvider.mapBatchResponse(
            requestedProviders = listOf(
                WeatherProviderId.OPEN_METEO_ECMWF,
                WeatherProviderId.OPEN_METEO_METEOSWISS,
            ),
            root = json.parseToJsonElement(bareFallbackJson).jsonObject,
            fetchedAtEpochSec = 1_764_864_000L,
        )
        assertEquals(listOf(WeatherProviderId.OPEN_METEO_ECMWF), bareForecasts.map { it.providerId })
        assertEquals(11.2, bareForecasts.single().hourly.single().temperatureC, 0.001)

        // Regional coverage checks
        val zurich = WeatherPlace("ch", "Zurich", null, "Switzerland", "CH", 47.3769, 8.5417, "Europe/Zurich")
        val berlin = WeatherPlace("de", "Berlin", null, "Germany", "DE", 52.52, 13.405, "Europe/Berlin")
        val tokyo = WeatherPlace("jp", "Tokyo", null, "Japan", "JP", 35.676, 139.65, "Asia/Tokyo")
        assertTrue(OpenMeteoProvider.isSupportedLocation(WeatherProviderId.OPEN_METEO_METEOSWISS, zurich))
        assertFalse(OpenMeteoProvider.isSupportedLocation(WeatherProviderId.OPEN_METEO_METEOSWISS, berlin))
        assertTrue(OpenMeteoProvider.isSupportedLocation(WeatherProviderId.OPEN_METEO_KNMI_HARMONIE, berlin))
        assertFalse(OpenMeteoProvider.isSupportedLocation(WeatherProviderId.OPEN_METEO_KNMI_HARMONIE, tokyo))
        assertTrue(OpenMeteoProvider.isSupportedLocation(WeatherProviderId.OPEN_METEO_JMA, tokyo))
        assertFalse(OpenMeteoProvider.isSupportedLocation(WeatherProviderId.OPEN_METEO_JMA, berlin))
    }

    @Test
    fun metNorwayMapsMsToKmhAndScalesSixHourlyPrecipitation() {
        val rawJson = """
            {
              "properties": {
                "timeseries": [
                  {
                    "time": "2026-12-06T00:00:00Z",
                    "data": {
                      "instant": { "details": { "air_temperature": 5.0, "wind_speed": 5.0, "wind_speed_of_gust": 10.0 } },
                      "next_6_hours": { "summary": { "symbol_code": "heavyrainshowers_night" }, "details": { "precipitation_amount": 6.0 } }
                    }
                  },
                  {
                    "time": "2026-12-06T06:00:00Z",
                    "data": {
                      "instant": { "details": { "air_temperature": 8.0, "wind_speed": 4.0 } },
                      "next_6_hours": { "summary": { "symbol_code": "rain_day" }, "details": { "precipitation_amount": 6.0 } }
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val dto = json.decodeFromString<MetNorwayResponseDto>(rawJson)
        val forecast = MetNorwayProvider.mapResponse(dto, "UTC", 1_796_515_200L)

        assertEquals(2, forecast.hourly.size)
        assertEquals(18.0, forecast.hourly[0].windSpeedKmh!!, 0.001) // 5 m/s -> 18 km/h
        assertEquals(36.0, forecast.hourly[0].windGustKmh!!, 0.001)
        assertEquals(WeatherCondition.HEAVY_RAIN_SHOWERS, forecast.hourly[0].condition)
        assertEquals(false, forecast.hourly[0].isDay)
        // Daily total must recover full 6.0 + 6.0 = 12.0 mm across the two 6-hour periods!
        assertEquals(12.0, forecast.daily.single().precipitationSumMm!!, 0.001)
    }

    @Test
    fun brightSkyMapsLocationCoverageAndPrecipProbability6hFallback() {
        val berlin = WeatherPlace("de", "Berlin", null, "Germany", "DE", 52.52, 13.405, "Europe/Berlin")
        val tokyo = WeatherPlace("jp", "Tokyo", null, "Japan", "JP", 35.676, 139.65, "Asia/Tokyo")
        assertTrue(BrightSkyDwdProvider.isSupportedLocation(berlin))
        assertFalse(BrightSkyDwdProvider.isSupportedLocation(tokyo))

        val dto = BrightSkyWeatherResponseDto(
            weather = listOf(
                BrightSkyRecordDto(
                    timestamp = "2026-12-04T12:00:00+01:00",
                    temperature = 6.5,
                    relativeHumidity = 80.0,
                    precipitation = 1.2,
                    precipitationProbability = null,
                    precipitationProbability6h = 65.0,
                    windSpeed = 22.0,
                    condition = "rain",
                    icon = "rain",
                ),
            ),
        )
        val forecast = BrightSkyDwdProvider.mapResponse(dto, "Europe/Berlin", 1_796_382_000L)
        assertEquals(65.0, forecast.hourly.single().precipitationProbabilityPercent!!, 0.001)
        assertEquals(WeatherCondition.MODERATE_RAIN, forecast.hourly.single().condition)
    }

    @Test
    fun noaaNwsConvertsFahrenheitMphAndCardinalWind() {
        val dto = NwsHourlyResponseDto(
            properties = NwsHourlyPropertiesDto(
                periods = listOf(
                    NwsPeriodDto(
                        startTime = "2026-12-04T10:00:00-05:00",
                        isDaytime = true,
                        temperature = 32.0,
                        temperatureUnit = "F",
                        windSpeed = "5 to 15 mph",
                        windDirection = "NW",
                        shortForecast = "Chance Rain Showers",
                        probabilityOfPrecipitation = NwsQuantitativeValueDto(value = 40.0),
                    ),
                ),
            ),
        )
        val forecast = NoaaNwsProvider.mapHourlyResponse(dto, "America/New_York", 1_796_396_400L)
        val pt = forecast.hourly.single()
        assertEquals(0.0, pt.temperatureC, 0.001)
        assertEquals(16.09344, pt.windSpeedKmh!!, 0.01) // average 10 mph
        assertEquals(315.0, pt.windDirectionDeg!!, 0.001)
        assertEquals(WeatherCondition.RAIN_SHOWERS, pt.condition)
    }

    @Test
    fun warningsMapDwdLocalesNwsAndFilterExpired() {
        val alertDto = BrightSkyAlertsResponseDto(
            alerts = listOf(
                BrightSkyAlertDto(
                    alertId = "dwd-warn-1",
                    severity = "severe",
                    eventDe = "STURMBÖEN",
                    eventEn = "GALE-FORCE GUSTS",
                    headlineDe = "Amtliche WARNUNG vor STURMBÖEN",
                    headlineEn = "Official WARNING of GALE-FORCE GUSTS",
                    descriptionDe = "Es treten Sturmböen auf.",
                    descriptionEn = "Gale-force gusts expected.",
                    onset = "2026-12-04T18:00:00+01:00",
                    expires = "2026-12-05T06:00:00+01:00",
                ),
            ),
        )
        val de = WarningService.mapBrightSkyAlerts(alertDto, Locale.GERMAN).single()
        val en = WarningService.mapBrightSkyAlerts(alertDto, Locale.ENGLISH).single()
        assertEquals("STURMBÖEN", de.title)
        assertEquals("GALE-FORCE GUSTS", en.title)
        assertEquals(WarningSeverity.SEVERE, de.severity)

        val nws = WarningService.mapNwsAlerts(
            NwsAlertsResponseDto(
                features = listOf(
                    NwsAlertFeatureDto(
                        id = "urn:oid:1",
                        properties = NwsAlertPropertiesDto(
                            id = "urn:oid:1",
                            event = "Winter Storm Warning",
                            headline = "Winter Storm Warning issued",
                            severity = "Extreme",
                            senderName = "NWS New York NY",
                            expires = "2020-01-01T00:00:00Z", // expired
                        ),
                    ),
                ),
            ),
        )
        assertEquals(WarningSeverity.EXTREME, nws.single().severity)
        // Expired warning must be filtered out
        assertTrue(WarningService.filterAndSort(nws, nowEpochSec = 1_764_864_000L).isEmpty())
    }

    @Test
    fun airQualityGeocodingAndDailyPastDateFilterWorkEndToEnd() {
        val aqiBundle = OpenMeteoAirQualityClient.mapResponse(
            OpenMeteoAqiResponseDto(
                current = OpenMeteoAqiCurrentDto(
                    time = 1_764_864_000L,
                    europeanAqi = 28.0,
                    usAqi = 34.0,
                    pm25 = 8.4,
                    pm10 = 14.2,
                    birchPollen = 12.0,
                ),
                hourly = OpenMeteoAqiHourlyDto(
                    time = listOf(1_764_864_000L),
                    europeanAqi = listOf(28.0),
                ),
            ),
            fetchedAtEpochSec = 1_764_864_000L,
        )
        assertNotNull(aqiBundle.airQuality)
        assertNotNull(aqiBundle.pollen)
        assertEquals(28, aqiBundle.airQuality!!.europeanAqi)
        assertEquals(12.0, aqiBundle.pollen!!.birch!!, 0.001)

        // RFC-3986 encoding for German umlauts and spaces
        assertEquals("M%C3%BCnchen%20Mitte", OpenMeteoGeocodingClient.encodeQueryComponent("München Mitte"))

        // Partial "yesterday" daily entries (e.g. from past_hours=3 crossing midnight) must be dropped!
        val place = WeatherPlace("de", "Berlin", null, "Germany", "DE", 52.52, 13.405, "UTC")
        val now = 1_764_810_000L // 2025-12-04T01:00:00Z
        val forecast = ProviderForecast(
            providerId = WeatherProviderId.BRIGHT_SKY_DWD,
            timezoneId = "UTC",
            utcOffsetSeconds = 0,
            fetchedAtEpochSec = now,
            current = RawCurrentWeather(now, WeatherCondition.CLEAR, false, 3.0),
            hourly = emptyList(),
            daily = listOf(
                RawDailyPoint("2025-12-03", now - 86400L, WeatherCondition.CLEAR, 1.0, 2.0),
                RawDailyPoint("2025-12-04", now - 3600L, WeatherCondition.CLEAR, 2.0, 8.0),
            ),
        )
        val combined = WeightedEnsembleCombiner.combine(
            place = place,
            forecasts = listOf(forecast),
            weights = mapOf(WeatherProviderId.BRIGHT_SKY_DWD to 1.0),
            nowEpochSec = now,
        )
        assertEquals(listOf("2025-12-04"), combined.daily.map { it.localDateIso })
    }

    @Test
    fun hourlyToDailyAggregatorDropsPartialTrailingStubsAndPreservesLateNightToday() {
        val zone = java.time.ZoneId.of("Europe/Berlin")
        val day1Late = listOf(22, 23).map { hour ->
            val epoch = java.time.LocalDate.of(2026, 12, 6).atTime(hour, 0).atZone(zone).toEpochSecond()
            RawHourlyPoint(epoch, WeatherCondition.CLEAR, false, 4.0)
        }
        val day2Full = (0..23).map { hour ->
            val epoch = java.time.LocalDate.of(2026, 12, 7).atTime(hour, 0).atZone(zone).toEpochSecond()
            RawHourlyPoint(epoch, WeatherCondition.PARTLY_CLOUDY, hour in 8..16, 2.0 + hour * 0.2)
        }
        // Simulates a UTC 23:00Z boundary record spilling onto 00:00 CET of the next local day.
        val day3Stub = listOf(
            RawHourlyPoint(
                epochSec = java.time.LocalDate.of(2026, 12, 8).atTime(0, 0).atZone(zone).toEpochSecond(),
                condition = WeatherCondition.CLEAR,
                isDay = false,
                temperatureC = 1.0,
            ),
        )

        val result = HourlyToDailyAggregator.aggregate(day1Late + day2Full + day3Stub, "Europe/Berlin")
        assertEquals(listOf("2026-12-06", "2026-12-07"), result.map { it.localDateIso })
    }

    @Test
    fun hourlyToDailyAggregatorHandlesMetNorwayBareTerminalInstant() {
        fun utc(iso: String): Long = java.time.Instant.parse(iso).epochSecond

        val fullDay = listOf(
            RawHourlyPoint(utc("2026-12-15T00:00:00Z"), WeatherCondition.OVERCAST, false, 3.0, precipitationMm = 0.0),
            RawHourlyPoint(utc("2026-12-15T06:00:00Z"), WeatherCondition.PARTLY_CLOUDY, true, 5.0, precipitationMm = 0.0),
            RawHourlyPoint(utc("2026-12-15T12:00:00Z"), WeatherCondition.SLIGHT_RAIN, true, 8.0, precipitationMm = 0.5),
            RawHourlyPoint(utc("2026-12-15T18:00:00Z"), WeatherCondition.OVERCAST, false, 4.0, precipitationMm = 0.0),
        )
        // Only 1 real 6h interval (01:00 CET) + bare terminal instant (07:00 CET) = 6h effective coverage -> drop.
        val shortTail = listOf(
            RawHourlyPoint(utc("2026-12-16T00:00:00Z"), WeatherCondition.OVERCAST, false, 2.0, precipitationMm = 0.0),
            RawHourlyPoint(utc("2026-12-16T06:00:00Z"), WeatherCondition.UNKNOWN, null, 2.0),
        )
        val dropped = HourlyToDailyAggregator.aggregate(fullDay + shortTail, "Europe/Berlin")
        assertEquals(listOf("2026-12-15"), dropped.map { it.localDateIso })

        // 3 real 6h intervals (01:00, 07:00, 13:00 CET) + bare terminal instant (19:00 CET) = 18h coverage -> keep.
        val completeTail = listOf(
            RawHourlyPoint(utc("2026-12-16T00:00:00Z"), WeatherCondition.OVERCAST, false, 2.0, precipitationMm = 0.0),
            RawHourlyPoint(utc("2026-12-16T06:00:00Z"), WeatherCondition.PARTLY_CLOUDY, true, 4.0, precipitationMm = 0.0),
            RawHourlyPoint(utc("2026-12-16T12:00:00Z"), WeatherCondition.CLEAR, true, 9.0, precipitationMm = 0.0),
            RawHourlyPoint(utc("2026-12-16T18:00:00Z"), WeatherCondition.UNKNOWN, null, 5.0),
        )
        val kept = HourlyToDailyAggregator.aggregate(fullDay + completeTail, "Europe/Berlin")
        assertEquals(listOf("2026-12-15", "2026-12-16"), kept.map { it.localDateIso })
    }

    @Test
    fun brightSkyMapsLiveCurrentWeatherWithWindowFallbacksAndStalenessGuard() {
        val now = java.time.Instant.parse("2026-12-06T12:20:00Z").epochSecond

        val live30 = BrightSkyCurrentWeatherResponseDto(
            weather = BrightSkyCurrentRecordDto(
                timestamp = "2026-12-06T12:10:00+00:00",
                temperature = 5.2,
                relativeHumidity = 86.0,
                dewPoint = 3.0,
                precipitation10 = 0.2,
                precipitation30 = 0.9,
                precipitation60 = null, // falls back to 30m * 2 = 1.8 mm/h
                windSpeed10 = null,
                windSpeed30 = 19.5,
                windSpeed60 = 17.0,
                windGustSpeed10 = null,
                windGustSpeed30 = null,
                windGustSpeed60 = 31.0,
                windDirection10 = 225.0,
                pressureMsl = 1004.5,
                cloudCover = 90.0,
                visibility = 7200.0,
                condition = "rain",
                icon = "rain",
            ),
        )
        val mapped = BrightSkyDwdProvider.mapCurrentWeather(live30, now)
        assertNotNull(mapped)
        assertEquals(5.2, mapped!!.temperatureC, 0.001)
        assertEquals(1.8, mapped.precipitationMm!!, 0.001)
        assertEquals(19.5, mapped.windSpeedKmh!!, 0.001)
        assertEquals(31.0, mapped.windGustKmh!!, 0.001)
        assertEquals(225.0, mapped.windDirectionDeg!!, 0.001)
        assertEquals(1004.5, mapped.surfacePressureHpa!!, 0.001)

        // 10-minute precipitation fallback scales by 6
        val live10 = BrightSkyCurrentWeatherResponseDto(
            weather = BrightSkyCurrentRecordDto(
                timestamp = "2026-12-06T12:10:00+00:00",
                temperature = 4.0,
                precipitation10 = 0.5,
            ),
        )
        assertEquals(3.0, BrightSkyDwdProvider.mapCurrentWeather(live10, now)!!.precipitationMm!!, 0.001)

        // Stale (>3h old) and future (>30m ahead) observations are rejected
        val stale = BrightSkyCurrentWeatherResponseDto(
            weather = BrightSkyCurrentRecordDto(
                timestamp = "2026-12-06T09:00:00+00:00",
                temperature = 1.0,
            ),
        )
        val future = BrightSkyCurrentWeatherResponseDto(
            weather = BrightSkyCurrentRecordDto(
                timestamp = "2026-12-06T13:00:00+00:00",
                temperature = 9.0,
            ),
        )
        assertNull(BrightSkyDwdProvider.mapCurrentWeather(stale, now))
        assertNull(BrightSkyDwdProvider.mapCurrentWeather(future, now))
    }

    @Test
    fun smhiMapsSnow1gUnitsSentinelsBackwardIntervalsAndCoverage() {
        val url = SmhiProvider.buildForecastUrl(latitude = 59.3293, longitude = 18.0686)
        assertTrue(url.contains("snow1g/version/1"))
        assertTrue(url.contains("/lon/18.0686/lat/59.3293/data.json"))

        val stockholm = WeatherPlace("se", "Stockholm", null, "Sweden", "SE", 59.3293, 18.0686, "Europe/Stockholm")
        val svalbard = WeatherPlace("sj", "Longyearbyen", null, "Norway", "NO", 78.2232, 15.6267, "Arctic/Longyearbyen")
        val tokyo = WeatherPlace("jp", "Tokyo", null, "Japan", "JP", 35.676, 139.65, "Asia/Tokyo")
        assertTrue(SmhiProvider.isSupportedLocation(stockholm))
        assertFalse(SmhiProvider.isSupportedLocation(svalbard))
        assertFalse(SmhiProvider.isSupportedLocation(tokyo))

        // Transition across 1h -> 3h -> 6h -> 12h backward intervals on one calendar day;
        // exact total precipitation must be 2.0 + 3.0 + 6.0 + 12.0 = 23.0 mm (no forward-step inflation).
        val rawJson = """
            {
              "timeSeries": [
                {
                  "time": "2026-12-06T01:00:00Z",
                  "intervalParametersStartTime": "2026-12-06T00:00:00Z",
                  "data": {
                    "air_temperature": 2.0,
                    "wind_speed": 10.0,
                    "wind_speed_of_gust": 9999.0,
                    "relative_humidity": 80.0,
                    "air_pressure_at_mean_sea_level": 1011.4,
                    "visibility_in_air": 12.5,
                    "cloud_area_fraction": 6.0,
                    "precipitation_amount_mean": 2.0,
                    "probability_of_precipitation": 75.0,
                    "symbol_code": 18.0
                  }
                },
                {
                  "time": "2026-12-06T04:00:00Z",
                  "intervalParametersStartTime": "2026-12-06T01:00:00Z",
                  "data": {
                    "air_temperature": 3.0,
                    "precipitation_amount_mean": 3.0,
                    "symbol_code": 11.0
                  }
                },
                {
                  "time": "2026-12-06T10:00:00Z",
                  "intervalParametersStartTime": "2026-12-06T04:00:00Z",
                  "data": {
                    "air_temperature": 4.0,
                    "precipitation_amount_mean": 6.0,
                    "symbol_code": 12.0
                  }
                },
                {
                  "time": "2026-12-06T22:00:00Z",
                  "intervalParametersStartTime": "2026-12-06T10:00:00Z",
                  "data": {
                    "air_temperature": 1.0,
                    "precipitation_amount_mean": 12.0,
                    "symbol_code": 26.0
                  }
                },
                {
                  "time": "2026-12-06T23:00:00Z",
                  "data": {
                    "air_temperature": 9999.0
                  }
                }
              ]
            }
        """.trimIndent()

        val dto = json.decodeFromString<SmhiSnow1gResponseDto>(rawJson)
        val forecast = SmhiProvider.mapResponse(dto, "UTC", 1_796_515_200L)

        assertEquals(4, forecast.hourly.size) // 9999 sentinel temp skipped
        val first = forecast.hourly[0]
        assertEquals(36.0, first.windSpeedKmh!!, 0.001) // 10 m/s -> 36 km/h
        assertNull(first.windGustKmh) // 9999 sentinel filtered
        assertEquals(12500.0, first.visibilityMeters!!, 0.001) // 12.5 km -> 12500 m
        assertEquals(75.0, first.cloudCoverPercent!!, 0.001) // 6 oktas -> 75%
        assertEquals(2.0, first.precipitationMm!!, 0.001) // 2.0 / 1h
        assertEquals(1.0, forecast.hourly[1].precipitationMm!!, 0.001) // 3.0 / 3h
        assertEquals(1.0, forecast.hourly[2].precipitationMm!!, 0.001) // 6.0 / 6h
        assertEquals(1.0, forecast.hourly[3].precipitationMm!!, 0.001) // 12.0 / 12h
        assertEquals(WeatherCondition.SLIGHT_RAIN, first.condition)
        assertEquals(WeatherCondition.THUNDERSTORM, forecast.hourly[1].condition)
        assertEquals(WeatherCondition.FREEZING_RAIN, forecast.hourly[2].condition)
        assertEquals(WeatherCondition.MODERATE_SNOW, forecast.hourly[3].condition)
        assertEquals(23.0, forecast.daily.single().precipitationSumMm!!, 0.001)
    }

    @Test
    fun metNorwayScopesToNordicArcticMapsApparentTempAndPreserves1hTransition() {
        val oslo = WeatherPlace("no", "Oslo", null, "Norway", "NO", 59.9139, 10.7522, "Europe/Oslo")
        val svalbard = WeatherPlace("sj", "Longyearbyen", null, "Svalbard", "SJ", 78.2232, 15.6267, "Arctic/Longyearbyen")
        val berlin = WeatherPlace("de", "Berlin", null, "Germany", "DE", 52.52, 13.405, "Europe/Berlin")
        val tokyo = WeatherPlace("jp", "Tokyo", null, "Japan", "JP", 35.676, 139.65, "Asia/Tokyo")
        assertTrue(MetNorwayProvider.isNordicOrArctic(oslo))
        assertTrue(MetNorwayProvider.isNordicOrArctic(svalbard))
        assertFalse(MetNorwayProvider.isNordicOrArctic(berlin))
        assertFalse(MetNorwayProvider.isNordicOrArctic(tokyo))

        val rawJson = """
            {
              "properties": {
                "timeseries": [
                  {
                    "time": "2026-12-06T00:00:00Z",
                    "data": {
                      "instant": {
                        "details": {
                          "air_temperature": 5.0,
                          "apparent_air_temperature": 1.3
                        }
                      },
                      "next_1_hours": {
                        "summary": { "symbol_code": "lightrain_night" },
                        "details": { "precipitation_amount": 1.5 }
                      }
                    }
                  },
                  {
                    "time": "2026-12-06T06:00:00Z",
                    "data": {
                      "instant": { "details": { "air_temperature": 6.0 } },
                      "next_6_hours": {
                        "summary": { "symbol_code": "rain_day" },
                        "details": { "precipitation_amount": 6.0 }
                      }
                    }
                  }
                ]
              }
            }
        """.trimIndent()

        val dto = json.decodeFromString<MetNorwayResponseDto>(rawJson)
        val forecast = MetNorwayProvider.mapResponse(dto, "UTC", 1_796_515_200L)
        assertEquals(1.3, forecast.hourly[0].apparentTemperatureC!!, 0.001)
        // 1.5 mm from 1h interval (not inflated by 6h gap!) + 6.0 mm from 6h interval = 7.5 mm
        assertEquals(7.5, forecast.daily.single().precipitationSumMm!!, 0.001)
    }
}
