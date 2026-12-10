package com.vortessence.weather.core.model

import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure conversion and formatting utilities for scientific weather readouts.
 * Canonical internal units: °C, km/h, mm, hPa, meters.
 */
object UnitFormatter {

    fun convertTemperature(celsius: Double, unit: TemperatureUnit): Double = when (unit) {
        TemperatureUnit.CELSIUS -> celsius
        TemperatureUnit.FAHRENHEIT -> (celsius * 9.0 / 5.0) + 32.0
        TemperatureUnit.KELVIN -> celsius + 273.15
    }

    fun formatTemperature(
        celsius: Double,
        unit: TemperatureUnit,
        includeUnit: Boolean = true,
        decimals: Int = 0,
        locale: Locale = Locale.getDefault(),
    ): String {
        if (!celsius.isFinite()) return "--"
        val converted = convertTemperature(celsius, unit)
        val formattedNumber = if (decimals <= 0) {
            val rounded = BigDecimal.valueOf(converted).setScale(0, RoundingMode.HALF_UP).toInt()
            // Avoid "-0°"
            val normalized = if (rounded == 0) 0 else rounded
            normalized.toString()
        } else {
            val cleaned = if (kotlin.math.abs(converted) < 0.5 * Math.pow(10.0, -decimals.toDouble())) {
                0.0
            } else {
                converted
            }
            String.format(locale, "%.${decimals}f", cleaned)
        }
        return when {
            includeUnit && unit == TemperatureUnit.KELVIN -> "$formattedNumber ${unit.symbol}"
            includeUnit -> "$formattedNumber${unit.symbol}"
            unit == TemperatureUnit.KELVIN -> "$formattedNumber K"
            else -> "$formattedNumber°"
        }
    }

    fun convertWindSpeed(kmh: Double, unit: WindSpeedUnit): Double = when (unit) {
        WindSpeedUnit.KMH -> kmh
        WindSpeedUnit.MS -> kmh / 3.6
        WindSpeedUnit.MPH -> kmh / 1.609344
        WindSpeedUnit.KNOTS -> kmh / 1.852
    }

    fun formatWindSpeed(
        kmh: Double,
        unit: WindSpeedUnit,
        decimals: Int = if (unit == WindSpeedUnit.MS) 1 else 0,
        locale: Locale = Locale.getDefault(),
    ): String {
        if (!kmh.isFinite()) return "--"
        val converted = convertWindSpeed(kmh.coerceAtLeast(0.0), unit)
        val num = if (decimals <= 0) {
            converted.roundToInt().toString()
        } else {
            String.format(locale, "%.${decimals}f", converted)
        }
        return "$num ${unit.symbol}"
    }

    fun formatWindCardinal(degrees: Double?): String {
        if (degrees == null || !degrees.isFinite()) return "--"
        val normalized = ((degrees % 360.0) + 360.0) % 360.0
        val index = ((normalized + 11.25) / 22.5).toInt() % 16
        return COMPASS_DIRECTIONS[index]
    }

    fun convertPrecipitation(mm: Double, unit: PrecipitationUnit): Double = when (unit) {
        PrecipitationUnit.MM -> mm
        PrecipitationUnit.INCHES -> mm / 25.4
    }

    fun formatPrecipitation(
        mm: Double,
        unit: PrecipitationUnit,
        locale: Locale = Locale.getDefault(),
    ): String {
        if (!mm.isFinite()) return "--"
        val nonNegative = mm.coerceAtLeast(0.0)
        val converted = convertPrecipitation(nonNegative, unit)
        val decimals = when (unit) {
            PrecipitationUnit.MM -> if (converted >= 10.0 || converted == 0.0) 0 else 1
            PrecipitationUnit.INCHES -> 2
        }
        val num = if (decimals == 0) {
            converted.roundToInt().toString()
        } else {
            String.format(locale, "%.${decimals}f", converted)
        }
        return "$num ${unit.symbol}"
    }

    fun convertPressure(hpa: Double, unit: PressureUnit): Double = when (unit) {
        PressureUnit.HPA, PressureUnit.MBAR -> hpa
        PressureUnit.INHG -> hpa * 0.029529983071445
        PressureUnit.MMHG -> hpa * 0.75006156130264
    }

    fun formatPressure(
        hpa: Double,
        unit: PressureUnit,
        locale: Locale = Locale.getDefault(),
    ): String {
        if (!hpa.isFinite()) return "--"
        val converted = convertPressure(hpa, unit)
        val num = when (unit) {
            PressureUnit.HPA, PressureUnit.MBAR, PressureUnit.MMHG -> converted.roundToInt().toString()
            PressureUnit.INHG -> String.format(locale, "%.2f", converted)
        }
        return "$num ${unit.symbol}"
    }

    fun convertVisibility(meters: Double, unit: VisibilityUnit): Double = when (unit) {
        VisibilityUnit.KM -> meters / 1000.0
        VisibilityUnit.MILES -> meters / 1609.344
    }

    fun formatVisibility(
        meters: Double,
        unit: VisibilityUnit,
        locale: Locale = Locale.getDefault(),
    ): String {
        if (!meters.isFinite()) return "--"
        val nonNegative = meters.coerceAtLeast(0.0)
        if (unit == VisibilityUnit.KM && nonNegative.roundToInt() < 1000) {
            return "${nonNegative.roundToInt()} m"
        }
        val converted = convertVisibility(nonNegative, unit)
        val num = if (converted >= 10.0) {
            converted.roundToInt().toString()
        } else {
            String.format(locale, "%.1f", converted)
        }
        return "$num ${unit.symbol}"
    }

    /**
     * Formats large astronomical distances (e.g., Earth–Moon distance) in km or miles matching
     * the user's distance unit preference.
     */
    fun formatLargeDistanceKm(
        kilometers: Double,
        unit: VisibilityUnit,
        locale: Locale = Locale.getDefault(),
    ): String {
        if (!kilometers.isFinite()) return "--"
        val converted = when (unit) {
            VisibilityUnit.KM -> kilometers
            VisibilityUnit.MILES -> kilometers / 1.609344
        }.coerceAtLeast(0.0)
        return "${String.format(locale, "%,d", converted.roundToLong())} ${unit.symbol}"
    }

    private val COMPASS_DIRECTIONS = arrayOf(
        "N", "NNE", "NE", "ENE",
        "E", "ESE", "SE", "SSE",
        "S", "SSW", "SW", "WSW",
        "W", "WNW", "NW", "NNW",
    )
}
