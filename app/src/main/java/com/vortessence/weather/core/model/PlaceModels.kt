package com.vortessence.weather.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class LocationMode {
    /** Uses native Android LocationManager (coarse accuracy) updated hourly. */
    CURRENT_LOCATION,

    /** Pinned to a user-selected place; never requests location permissions. */
    FIXED_PLACE,
}

@Serializable
data class WeatherPlace(
    val id: String,
    val name: String,
    val adminRegion: String? = null,
    val country: String? = null,
    val countryCode: String? = null,
    val latitude: Double,
    val longitude: Double,
    val timezoneId: String = "UTC",
    val isCurrentLocation: Boolean = false,
    val isFixedPrimary: Boolean = false,
    val sortOrder: Int = 0,
) {
    val subtitle: String
        get() = listOfNotNull(
            adminRegion?.takeIf { it.isNotBlank() && !it.equals(name, ignoreCase = true) },
            country?.takeIf { it.isNotBlank() },
        ).joinToString(", ")

    companion object {
        const val CURRENT_LOCATION_ID = "current_location"
    }
}
