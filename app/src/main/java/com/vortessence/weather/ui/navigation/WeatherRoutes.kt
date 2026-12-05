package com.vortessence.weather.ui.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable

@Serializable
data object WeatherHomeRoute : NavKey

@Serializable
data object LocationsRoute : NavKey

@Serializable
data class RadarRoute(
    val placeName: String,
    val latitude: Double,
    val longitude: Double,
    val timezoneId: String,
) : NavKey

@Serializable
data object SettingsRoute : NavKey
