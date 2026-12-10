package com.vortessence.weather.data

import com.vortessence.weather.core.location.NativeLocationProvider
import com.vortessence.weather.core.model.LocationMode
import com.vortessence.weather.core.model.UserSettings
import com.vortessence.weather.core.model.WarningSourcePreference
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.model.WeatherSnapshot
import com.vortessence.weather.core.storage.SettingsRepository
import com.vortessence.weather.core.storage.WeatherDatabase
import com.vortessence.weather.data.airquality.AirQualityBundle
import com.vortessence.weather.data.airquality.OpenMeteoAirQualityClient
import com.vortessence.weather.data.ensemble.WeightedEnsembleCombiner
import com.vortessence.weather.data.geocoding.OpenMeteoGeocodingClient
import com.vortessence.weather.data.provider.WeatherProvider
import com.vortessence.weather.data.warnings.WarningService
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.time.Instant

sealed interface WeatherLoadResult {
    data class Success(
        val snapshot: WeatherSnapshot,
        val fromCache: Boolean,
        val isStale: Boolean = false,
        val warningNote: String? = null,
    ) : WeatherLoadResult

    data class Error(
        val message: String,
        val staleSnapshot: WeatherSnapshot? = null,
    ) : WeatherLoadResult
}

class WeatherRepository(
    private val providers: List<WeatherProvider>,
    private val airQualityClient: OpenMeteoAirQualityClient,
    private val warningService: WarningService,
    private val geocodingClient: OpenMeteoGeocodingClient,
    private val locationProvider: NativeLocationProvider,
    private val database: WeatherDatabase,
    private val settingsRepository: SettingsRepository,
) {

    private val providerById: Map<WeatherProviderId, WeatherProvider> = buildMap {
        for (provider in providers) {
            for (id in provider.supportedProviders) {
                put(id, provider)
            }
        }
    }

    fun observeSavedPlaces(): Flow<List<WeatherPlace>> = database.observeSavedPlaces()

    suspend fun getSavedPlaces(): List<WeatherPlace> = database.getSavedPlaces()

    suspend fun searchPlaces(query: String): List<WeatherPlace> =
        withContext(Dispatchers.Default) { geocodingClient.search(query) }

    suspend fun savePlace(place: WeatherPlace) {
        val existing = database.getSavedPlaces()
        val alreadySaved = existing.firstOrNull { it.id == place.id }
        val nextSortOrder = alreadySaved?.sortOrder ?: ((existing.maxOfOrNull { it.sortOrder } ?: 0) + 1)
        val shouldBeFixedPrimary = place.isFixedPrimary ||
            (existing.none { it.isFixedPrimary } && !place.isCurrentLocation)

        database.upsertPlace(
            place.copy(
                isCurrentLocation = false,
                isFixedPrimary = shouldBeFixedPrimary,
                sortOrder = nextSortOrder,
            ),
        )
        if (shouldBeFixedPrimary) {
            settingsRepository.setFixedPlaceId(place.id)
        }
    }

    suspend fun setFixedPrimaryPlace(place: WeatherPlace) {
        val existing = database.getSavedPlaces()
        val sortOrder = existing.firstOrNull { it.id == place.id }?.sortOrder
            ?: ((existing.maxOfOrNull { it.sortOrder } ?: 0) + 1)
        database.upsertPlace(
            place.copy(
                isCurrentLocation = false,
                isFixedPrimary = true,
                sortOrder = sortOrder,
            ),
        )
        settingsRepository.update {
            it.copy(
                locationMode = LocationMode.FIXED_PLACE,
                fixedPlaceId = place.id,
            )
        }
    }

    suspend fun enableCurrentLocationMode(forceFresh: Boolean = false): WeatherPlace? {
        settingsRepository.setLocationMode(LocationMode.CURRENT_LOCATION)
        return refreshCurrentLocationPlace(forceFresh = forceFresh)
    }

    suspend fun refreshCurrentLocationPlace(forceFresh: Boolean = false): WeatherPlace? {
        val resolved = locationProvider.getCurrentWeatherPlace(forceFresh = forceFresh) ?: return null
        database.upsertPlace(resolved)
        return resolved
    }

    suspend fun deletePlace(placeId: String) {
        database.deletePlace(placeId)
        val settings = settingsRepository.getCurrentSettings()
        if (settings.fixedPlaceId == placeId) {
            val remaining = database.getSavedPlaces().firstOrNull { !it.isCurrentLocation }
            if (remaining != null) {
                database.setFixedPrimaryPlace(remaining.id)
                settingsRepository.setFixedPlaceId(remaining.id)
            } else {
                settingsRepository.setFixedPlaceId(null)
            }
        }
    }

    /**
     * Fast local cache lookup so the UI can render cached weather immediately on cold start
     * (stale-while-revalidate) while fresh network data is fetched in the background.
     */
    suspend fun getCachedWeather(place: WeatherPlace): WeatherLoadResult.Success? =
        withContext(Dispatchers.Default) {
            val settings = settingsRepository.getCurrentSettings()
            val nowEpochSec = Instant.now().epochSecond
            val cacheKey = buildCacheKey(place.id, settings)
            val exact = database.getSnapshot(cacheKey)
            val cached = exact
                ?: database.getLatestSnapshotForPlace(place.id)
                ?: return@withContext null
            val isExpired = (exact == null) || cached.isExpired(nowEpochSec)
            WeatherLoadResult.Success(
                snapshot = cached.snapshot,
                fromCache = true,
                isStale = isExpired,
            )
        }

    suspend fun getWeather(
        place: WeatherPlace,
        forceRefresh: Boolean = false,
        persistToCache: Boolean = true,
        skipFreshCacheCheck: Boolean = false,
        cachedFallback: WeatherSnapshot? = null,
    ): WeatherLoadResult = withContext(Dispatchers.Default) {
        val settings = settingsRepository.getCurrentSettings()
        val nowEpochSec = Instant.now().epochSecond
        val cacheKey = buildCacheKey(place.id, settings)

        val cached = if (persistToCache && !forceRefresh && !skipFreshCacheCheck) {
            database.getSnapshot(cacheKey)
        } else {
            null
        }
        if (!forceRefresh && cached != null && !cached.isExpired(nowEpochSec)) {
            return@withContext WeatherLoadResult.Success(
                snapshot = cached.snapshot,
                fromCache = true,
                isStale = false,
            )
        }

        val activeWeights = settings.activeProviderWeights
        val eligibleProviders = activeWeights.keys.filter { id ->
            val impl = providerById[id]
            impl != null && impl.supportsLocation(id, place)
        }.ifEmpty {
            // Automatic global fallback when user selected only regional providers (e.g., DWD)
            // and is previewing an out-of-region city (e.g., Tokyo).
            listOf(WeatherProviderId.OPEN_METEO_AUTO)
        }

        // Group eligible logical providers by WeatherProvider backend so multi-model providers
        // (e.g., OpenMeteoProvider) batch all requested models into a single HTTPS request.
        val groupedByBackend = linkedMapOf<WeatherProvider, MutableList<WeatherProviderId>>()
        for (providerId in eligibleProviders) {
            val impl = providerById[providerId] ?: continue
            groupedByBackend.getOrPut(impl) { mutableListOf() } += providerId
        }

        val (batchResults, aqiBundle, warnings) = coroutineScope {
            val forecastJobs = groupedByBackend.entries.map { (impl, ids) ->
                async {
                    impl.fetchForecasts(ids, place)
                }
            }

            val aqiJob = async {
                if (!settings.shouldFetchAirQualityData) {
                    AirQualityBundle(airQuality = null, pollen = null)
                } else {
                    try {
                        airQualityClient.fetch(place)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        AirQualityBundle(airQuality = null, pollen = null)
                    }
                }
            }

            val warningsJob = async {
                if (!settings.shouldFetchWarnings) {
                    emptyList()
                } else {
                    try {
                        warningService.fetchWarnings(place, settings.warningSource, nowEpochSec)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }

            Triple(
                forecastJobs.awaitAll(),
                aqiJob.await(),
                warningsJob.await(),
            )
        }

        var forecasts = batchResults.flatMap { it.forecasts }
        val failedCount = batchResults.sumOf { it.failedCount }

        // If every selected provider was cleanly out-of-coverage (e.g., a border coordinate just
        // outside rotated regional grids, with zero network errors), fall back to Best Match once.
        if (forecasts.isEmpty() && failedCount == 0 && WeatherProviderId.OPEN_METEO_AUTO !in eligibleProviders) {
            val fallbackImpl = providerById[WeatherProviderId.OPEN_METEO_AUTO]
            if (fallbackImpl != null) {
                forecasts = fallbackImpl.fetchForecasts(listOf(WeatherProviderId.OPEN_METEO_AUTO), place).forecasts
            }
        }

        if (forecasts.isEmpty()) {
            val fallbackSnapshot = cached?.snapshot
                ?: cachedFallback
                ?: if (persistToCache) {
                    database.getSnapshot(cacheKey)?.snapshot
                        ?: database.getLatestSnapshotForPlace(place.id)?.snapshot
                } else {
                    null
                }
            return@withContext if (fallbackSnapshot != null) {
                WeatherLoadResult.Success(
                    snapshot = fallbackSnapshot,
                    fromCache = true,
                    isStale = true,
                    warningNote = "Offline or provider unavailable — showing cached forecast.",
                )
            } else {
                WeatherLoadResult.Error("Unable to fetch weather data. Check your connection or provider settings.")
            }
        }

        val snapshot = WeightedEnsembleCombiner.combine(
            place = place,
            forecasts = forecasts,
            weights = activeWeights,
            nowEpochSec = nowEpochSec,
            airQuality = aqiBundle.airQuality,
            pollen = aqiBundle.pollen,
            warnings = warnings,
            lineageBalancing = settings.lineageBalancing,
        )

        if (persistToCache) {
            database.saveSnapshot(
                cacheKey = cacheKey,
                snapshot = snapshot,
                ttlSeconds = CACHE_TTL_SECONDS,
            )
            database.pruneExpiredCache(nowEpochSec - STALE_RETENTION_SECONDS)
        }

        val attemptedCount = forecasts.size + failedCount
        val partialFailureNote = if (failedCount > 0) {
            "${forecasts.size} of $attemptedCount providers responded."
        } else {
            null
        }

        WeatherLoadResult.Success(
            snapshot = snapshot,
            fromCache = false,
            isStale = false,
            warningNote = partialFailureNote,
        )
    }

    /**
     * Refreshes the current location (when enabled) and all saved places concurrently.
     * Invoked hourly by [com.vortessence.weather.core.work.WeatherSyncWorker].
     */
    suspend fun syncAllActivePlaces(): Boolean {
        val settings = settingsRepository.getCurrentSettings()
        if (settings.locationMode == LocationMode.CURRENT_LOCATION && locationProvider.hasLocationPermission()) {
            refreshCurrentLocationPlace()
        }
        val places = database.getSavedPlaces()
        if (places.isEmpty()) return true

        val results = coroutineScope {
            places.map { place ->
                async {
                    getWeather(place = place, forceRefresh = true, persistToCache = true)
                }
            }.awaitAll()
        }
        return results.any { it is WeatherLoadResult.Success }
    }

    internal fun buildCacheKey(placeId: String, settings: UserSettings): String {
        val providerSig = settings.activeProviderWeights.entries
            .sortedBy { it.key.id }
            .joinToString(",") { (id, weight) -> "${id.id}=$weight" }
        val effectiveWarningSource = if (settings.shouldFetchWarnings) {
            settings.warningSource
        } else {
            WarningSourcePreference.OFF
        }
        val aqiFlag = if (settings.shouldFetchAirQualityData) "" else "|no_aqi"
        return "$placeId|$providerSig|median_sd|lb=${settings.lineageBalancing}|${effectiveWarningSource.name}$aqiFlag"
    }

    companion object {
        private const val CACHE_TTL_SECONDS = 3600L // 1 hour
        private const val STALE_RETENTION_SECONDS = 24L * 3600L
    }
}
