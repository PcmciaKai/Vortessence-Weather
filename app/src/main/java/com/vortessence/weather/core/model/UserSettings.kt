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
enum class EnsembleAggregationMode(val displayName: String) {
    WEIGHTED_MEAN("Weighted mean"),
    WEIGHTED_MEDIAN("Weighted median"),
}

@Serializable
data class UserSettings(
    val locationMode: LocationMode = LocationMode.FIXED_PLACE,
    val fixedPlaceId: String? = null,
    val providerWeights: Map<WeatherProviderId, Double> = DEFAULT_PROVIDER_WEIGHTS,
    val aggregationMode: EnsembleAggregationMode = EnsembleAggregationMode.WEIGHTED_MEAN,
    val lineageBalancing: Boolean = true,
    val warningSource: WarningSourcePreference = WarningSourcePreference.AUTO,
    val units: UnitPreferences = UnitPreferences(),
    val reducedMotion: Boolean = false,
    val backgroundRefreshEnabled: Boolean = true,
) {
    @kotlinx.serialization.Transient
    val activeProviderWeights: Map<WeatherProviderId, Double> =
        providerWeights.filterValues { it.isFinite() && it > 0.0 }.ifEmpty { DEFAULT_PROVIDER_WEIGHTS }

    companion object {
        /**
         * Recommended multi-lineage ensemble enabled by default.
         * - Core global backbone: ECMWF IFS HRES (9 km), UKMO, DWD ICON, NOAA GFS, Canada GEM,
         *   and Météo-France (4 d) plus ECMWF AIFS (AI, shares ECMWF lineage when balanced).
         * - Regional / national sources (Bright Sky DWD with live SYNOP obs, MeteoSwiss ICON-CH,
         *   KNMI HARMONIE, MET Norway MEPS, SMHI SNOW1g, NOAA/NWS, JMA MSM) auto-filter by
         *   geographic coverage in [com.vortessence.weather.data.WeatherRepository].
         * - [WeatherProviderId.OPEN_METEO_AUTO] is left off by default so it does not
         *   double-count the explicit models above.
         */
        val DEFAULT_PROVIDER_WEIGHTS: Map<WeatherProviderId, Double> = linkedMapOf(
            WeatherProviderId.OPEN_METEO_ECMWF to 1.0,
            WeatherProviderId.OPEN_METEO_UKMO to 1.0,
            WeatherProviderId.OPEN_METEO_DWD_ICON to 1.0,
            WeatherProviderId.OPEN_METEO_GFS to 1.0,
            WeatherProviderId.OPEN_METEO_GEM to 1.0,
            WeatherProviderId.OPEN_METEO_METEOFRANCE to 1.0,
            WeatherProviderId.OPEN_METEO_ECMWF_AIFS to 1.0,
            WeatherProviderId.BRIGHT_SKY_DWD to 1.0,
            WeatherProviderId.OPEN_METEO_METEOSWISS to 1.0,
            WeatherProviderId.OPEN_METEO_KNMI_HARMONIE to 1.0,
            WeatherProviderId.MET_NORWAY to 1.0,
            WeatherProviderId.SMHI to 1.0,
            WeatherProviderId.NOAA_NWS to 1.0,
            WeatherProviderId.OPEN_METEO_JMA to 1.0,
        )
    }
}
