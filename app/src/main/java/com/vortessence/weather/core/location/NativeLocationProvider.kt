package com.vortessence.weather.core.location

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.vortessence.weather.core.model.WeatherPlace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.asExecutor
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.TimeZone
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds

/**
 * 100% FOSS location resolver built directly on Android's native [LocationManager]
 * (zero Google Play Services). Requests only coarse city-level accuracy.
 */
class NativeLocationProvider(context: Context) {

    private val appContext = context.applicationContext
    private val locationManager: LocationManager? =
        appContext.getSystemService(Context.LOCATION_SERVICE) as? LocationManager

    fun hasLocationPermission(): Boolean {
        val coarse = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        val fine = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        return coarse || fine
    }

    @SuppressLint("MissingPermission")
    suspend fun getCurrentWeatherPlace(forceFresh: Boolean = false): WeatherPlace? {
        if (!hasLocationPermission()) return null
        val manager = locationManager ?: return null

        val location = if (forceFresh) {
            requestFreshLocation(manager) ?: findRecentLastKnownLocation(manager)
        } else {
            findRecentLastKnownLocation(manager) ?: requestFreshLocation(manager)
        } ?: return null

        val address = reverseGeocode(location.latitude, location.longitude)
        val cityName = address?.locality
            ?: address?.subAdminArea
            ?: address?.adminArea
            ?: String.format(Locale.US, "%.2f°, %.2f°", location.latitude, location.longitude)

        return WeatherPlace(
            id = WeatherPlace.CURRENT_LOCATION_ID,
            name = cityName,
            adminRegion = address?.adminArea,
            country = address?.countryName,
            countryCode = address?.countryCode,
            latitude = location.latitude,
            longitude = location.longitude,
            timezoneId = TimeZone.getDefault().id,
            isCurrentLocation = true,
            isFixedPrimary = false,
            sortOrder = -1,
        )
    }

    @SuppressLint("MissingPermission")
    private fun findRecentLastKnownLocation(manager: LocationManager): Location? {
        val nowElapsedNanos = SystemClock.elapsedRealtimeNanos()
        val nowWallMs = System.currentTimeMillis()
        val providers = preferredProviders(manager, includePassive = true)
        var best: Location? = null
        var bestAgeMs = Long.MAX_VALUE
        for (provider in providers) {
            val candidate = runCatching { manager.getLastKnownLocation(provider) }.getOrNull() ?: continue
            val ageMs = if (candidate.elapsedRealtimeNanos > 0L) {
                (nowElapsedNanos - candidate.elapsedRealtimeNanos) / 1_000_000L
            } else {
                nowWallMs - candidate.time
            }
            if (ageMs in 0..MAX_LAST_KNOWN_AGE_MS && ageMs < bestAgeMs) {
                best = candidate
                bestAgeMs = ageMs
            }
        }
        return best
    }

    @SuppressLint("MissingPermission")
    private suspend fun requestFreshLocation(manager: LocationManager): Location? {
        // Exclude PASSIVE_PROVIDER from active fresh fixes (it does not request a fix and can stall
        // until timeout) and bound total wait so pull-to-refresh never hangs indoors.
        val providers = preferredProviders(manager, includePassive = false)
        if (providers.isEmpty()) return null
        return withTimeoutOrNull(TOTAL_FRESH_LOCATION_TIMEOUT) {
            for (provider in providers) {
                val location = withTimeoutOrNull(PER_PROVIDER_LOCATION_TIMEOUT) {
                    suspendCancellableCoroutine { continuation ->
                        val signal = CancellationSignal()
                        continuation.invokeOnCancellation { signal.cancel() }
                        try {
                            manager.getCurrentLocation(
                                provider,
                                signal,
                                Dispatchers.IO.asExecutor(),
                            ) { loc ->
                                if (continuation.isActive) {
                                    continuation.resume(loc)
                                }
                            }
                        } catch (_: Exception) {
                            if (continuation.isActive) {
                                continuation.resume(null)
                            }
                        }
                    }
                }
                if (location != null) return@withTimeoutOrNull location
            }
            null
        }
    }

    private fun preferredProviders(manager: LocationManager, includePassive: Boolean): List<String> {
        val candidates = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(LocationManager.FUSED_PROVIDER)
            }
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            if (includePassive) {
                add(LocationManager.PASSIVE_PROVIDER)
            }
        }
        return candidates.filter { provider ->
            runCatching { manager.isProviderEnabled(provider) }.getOrDefault(false)
        }
    }

    private suspend fun reverseGeocode(latitude: Double, longitude: Double): Address? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(appContext, Locale.getDefault())

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            withTimeoutOrNull(GEOCODER_TIMEOUT) {
                suspendCancellableCoroutine { continuation ->
                    try {
                        geocoder.getFromLocation(
                            latitude,
                            longitude,
                            1,
                            object : Geocoder.GeocodeListener {
                                override fun onGeocode(addresses: MutableList<Address>) {
                                    if (continuation.isActive) {
                                        continuation.resume(addresses.firstOrNull())
                                    }
                                }

                                override fun onError(errorMessage: String?) {
                                    if (continuation.isActive) {
                                        continuation.resume(null)
                                    }
                                }
                            },
                        )
                    } catch (_: Exception) {
                        if (continuation.isActive) {
                            continuation.resume(null)
                        }
                    }
                }
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { geocoder.getFromLocation(latitude, longitude, 1)?.firstOrNull() }
                    .getOrNull()
            }
        }
    }

    companion object {
        private const val MAX_LAST_KNOWN_AGE_MS = 20L * 60L * 1000L // 20 minutes
        private val PER_PROVIDER_LOCATION_TIMEOUT = 4.seconds
        private val TOTAL_FRESH_LOCATION_TIMEOUT = 7.seconds
        private val GEOCODER_TIMEOUT = 4.seconds
    }
}
