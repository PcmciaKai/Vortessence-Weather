package com.vortessence.weather.core.model

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Locale

class UnitFormatterTest {

    @Test
    fun temperatureConversionsAndFormatting() {
        assertEquals("0°C", UnitFormatter.formatTemperature(0.0, TemperatureUnit.CELSIUS, locale = Locale.US))
        assertEquals("0°C", UnitFormatter.formatTemperature(-0.2, TemperatureUnit.CELSIUS, locale = Locale.US))
        assertEquals("0°", UnitFormatter.formatTemperature(0.0, TemperatureUnit.CELSIUS, includeUnit = false, locale = Locale.US))
        assertEquals("0.0°C", UnitFormatter.formatTemperature(-0.04, TemperatureUnit.CELSIUS, includeUnit = true, decimals = 1, locale = Locale.US))
        assertEquals("32°F", UnitFormatter.formatTemperature(0.0, TemperatureUnit.FAHRENHEIT, locale = Locale.US))
        assertEquals("212°F", UnitFormatter.formatTemperature(100.0, TemperatureUnit.FAHRENHEIT, locale = Locale.US))
        assertEquals("273 K", UnitFormatter.formatTemperature(0.0, TemperatureUnit.KELVIN, locale = Locale.US))
        assertEquals("--", UnitFormatter.formatTemperature(Double.NaN, TemperatureUnit.CELSIUS, locale = Locale.US))
        assertEquals("--", UnitFormatter.formatTemperature(Double.POSITIVE_INFINITY, TemperatureUnit.CELSIUS, locale = Locale.US))
    }

    @Test
    fun windSpeedConversionsAndNonNegativeCoercion() {
        assertEquals("36 km/h", UnitFormatter.formatWindSpeed(36.0, WindSpeedUnit.KMH, locale = Locale.US))
        assertEquals("10.0 m/s", UnitFormatter.formatWindSpeed(36.0, WindSpeedUnit.MS, locale = Locale.US))
        assertEquals("22 mph", UnitFormatter.formatWindSpeed(36.0, WindSpeedUnit.MPH, locale = Locale.US))
        assertEquals("19 kn", UnitFormatter.formatWindSpeed(36.0, WindSpeedUnit.KNOTS, locale = Locale.US))
        assertEquals("0 km/h", UnitFormatter.formatWindSpeed(-5.0, WindSpeedUnit.KMH, locale = Locale.US))
        assertEquals("--", UnitFormatter.formatWindSpeed(Double.NaN, WindSpeedUnit.KMH, locale = Locale.US))
    }

    @Test
    fun windCardinalWrapAround() {
        assertEquals("N", UnitFormatter.formatWindCardinal(0.0))
        assertEquals("N", UnitFormatter.formatWindCardinal(359.0))
        assertEquals("N", UnitFormatter.formatWindCardinal(360.0))
        assertEquals("N", UnitFormatter.formatWindCardinal(-1.0))
        assertEquals("E", UnitFormatter.formatWindCardinal(90.0))
        assertEquals("S", UnitFormatter.formatWindCardinal(180.0))
        assertEquals("W", UnitFormatter.formatWindCardinal(270.0))
        assertEquals("NW", UnitFormatter.formatWindCardinal(-45.0))
        assertEquals("--", UnitFormatter.formatWindCardinal(null))
        assertEquals("--", UnitFormatter.formatWindCardinal(Double.NaN))
    }

    @Test
    fun precipitationPressureAndVisibilityFormatting() {
        assertEquals("0 mm", UnitFormatter.formatPrecipitation(0.0, PrecipitationUnit.MM, locale = Locale.US))
        assertEquals("2.5 mm", UnitFormatter.formatPrecipitation(2.5, PrecipitationUnit.MM, locale = Locale.US))
        assertEquals("15 mm", UnitFormatter.formatPrecipitation(15.2, PrecipitationUnit.MM, locale = Locale.US))
        assertEquals("1.00 in", UnitFormatter.formatPrecipitation(25.4, PrecipitationUnit.INCHES, locale = Locale.US))

        assertEquals("1013 hPa", UnitFormatter.formatPressure(1013.25, PressureUnit.HPA, locale = Locale.US))
        assertEquals("29.92 inHg", UnitFormatter.formatPressure(1013.25, PressureUnit.INHG, locale = Locale.US))
        assertEquals("760 mmHg", UnitFormatter.formatPressure(1013.25, PressureUnit.MMHG, locale = Locale.US))

        assertEquals("500 m", UnitFormatter.formatVisibility(500.0, VisibilityUnit.KM, locale = Locale.US))
        assertEquals("999 m", UnitFormatter.formatVisibility(999.4, VisibilityUnit.KM, locale = Locale.US))
        assertEquals("1.0 km", UnitFormatter.formatVisibility(999.6, VisibilityUnit.KM, locale = Locale.US))
        assertEquals("4.5 km", UnitFormatter.formatVisibility(4500.0, VisibilityUnit.KM, locale = Locale.US))
        assertEquals("12 km", UnitFormatter.formatVisibility(12000.0, VisibilityUnit.KM, locale = Locale.US))
        assertEquals("1.0 mi", UnitFormatter.formatVisibility(1609.344, VisibilityUnit.MILES, locale = Locale.US))
    }

    @Test
    fun largeDistanceFormattingRespectsUnits() {
        assertEquals("384,400 km", UnitFormatter.formatLargeDistanceKm(384_400.0, VisibilityUnit.KM, locale = Locale.US))
        assertEquals("238,855 mi", UnitFormatter.formatLargeDistanceKm(384_400.0, VisibilityUnit.MILES, locale = Locale.US))
        assertEquals("0 km", UnitFormatter.formatLargeDistanceKm(-10.0, VisibilityUnit.KM, locale = Locale.US))
        assertEquals("--", UnitFormatter.formatLargeDistanceKm(Double.NaN, VisibilityUnit.KM, locale = Locale.US))
    }
}
