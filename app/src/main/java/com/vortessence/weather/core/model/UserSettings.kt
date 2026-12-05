package com.vortessence.weather.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class TemperatureUnit(val symbol: String) {
    CELSIUS("°C"),
    FAHRENHEIT("°F"),
    KELVIN("K"),
}

@Serializable
enum class WindSpeedUnit(val symbol: String) {
    KMH("km/h"),
    MS("m/s"),
    MPH("mph"),
    KNOTS("kn"),
}

@Serializable
enum class PrecipitationUnit(val symbol: String) {
    MM("mm"),
    INCHES("in"),
}

@Serializable
enum class PressureUnit(val symbol: String) {
    HPA("hPa"),
    MBAR("mbar"),
    INHG("inHg"),
    MMHG("mmHg"),
}

@Serializable
enum class VisibilityUnit(val symbol: String) {
    KM("km"),
    MILES("mi"),
}

@Serializable
enum class AqiScale(val displayName: String) {
    EUROPEAN("European AQI"),
    US("US AQI"),
}

@Serializable
enum class TimeFormatPreference(val displayName: String) {
    SYSTEM("System default"),
    HOUR_24("24-hour"),
    HOUR_12("12-hour"),
}

@Serializable
data class UnitPreferences(
    val temperature: TemperatureUnit = TemperatureUnit.CELSIUS,
    val windSpeed: WindSpeedUnit = WindSpeedUnit.KMH,
    val precipitation: PrecipitationUnit = PrecipitationUnit.MM,
    val pressure: PressureUnit = PressureUnit.HPA,
    val visibility: VisibilityUnit = VisibilityUnit.KM,
    val aqiScale: AqiScale = AqiScale.EUROPEAN,
    val timeFormat: TimeFormatPreference = TimeFormatPreference.SYSTEM,
)

@Serializable
data class UserSettings(
    val locationMode: LocationMode = LocationMode.FIXED_PLACE,
    val fixedPlaceId: String? = null,
    val providerWeights: Map<WeatherProviderId, Double> = DEFAULT_PROVIDER_WEIGHTS,
    val warningSource: WarningSourcePreference = WarningSourcePreference.AUTO,
    val units: UnitPreferences = UnitPreferences(),
    val reducedMotion: Boolean = false,
    val backgroundRefreshEnabled: Boolean = true,
) {
    val activeProviderWeights: Map<WeatherProviderId, Double>
        get() {
            val valid = providerWeights.filterValues { it.isFinite() && it > 0.0 }
            return valid.ifEmpty { DEFAULT_PROVIDER_WEIGHTS }
        }

    companion object {
        val DEFAULT_PROVIDER_WEIGHTS: Map<WeatherProviderId, Double> = linkedMapOf(
            WeatherProviderId.OPEN_METEO_AUTO to 1.0,
            WeatherProviderId.MET_NORWAY to 1.0,
        )
    }
}
