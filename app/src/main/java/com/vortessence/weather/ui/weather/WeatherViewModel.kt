package com.vortessence.weather.ui.weather

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.vortessence.weather.core.AppContainer
import com.vortessence.weather.core.model.ErrorBandMode
import com.vortessence.weather.core.model.LocationMode
import com.vortessence.weather.core.model.PollenSensitivity
import com.vortessence.weather.core.model.PollenType
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.core.model.UserSettings
import com.vortessence.weather.core.model.WarningSourcePreference
import com.vortessence.weather.core.model.WeatherPanelId
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.model.WeatherSnapshot
import com.vortessence.weather.data.WeatherLoadResult
import com.vortessence.weather.widget.WeatherWidgetUpdater
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

sealed interface PlaceWeatherState {
    data object Loading : PlaceWeatherState

    data class Loaded(
        val snapshot: WeatherSnapshot,
        val isRefreshing: Boolean = false,
        val isStale: Boolean = false,
        val warningNote: String? = null,
    ) : PlaceWeatherState

    data class Error(
        val message: String,
    ) : PlaceWeatherState
}

data class WeatherAppUiState(
    val settings: UserSettings = UserSettings(),
    val savedPlaces: List<WeatherPlace> = emptyList(),
    val previewPlace: WeatherPlace? = null,
    val requestedPlaceId: String? = null,
    val weatherByPlaceId: Map<String, PlaceWeatherState> = emptyMap(),
    val searchQuery: String = "",
    val searchResults: List<WeatherPlace> = emptyList(),
    val isSearching: Boolean = false,
    val searchError: String? = null,
    val hasLocationPermission: Boolean = false,
    val isResolvingLocation: Boolean = false,
    val locationMessage: String? = null,
) {
    /**
     * Ordered list of places shown in the main horizontal pager.
     * Precomputed once per state instance so Compose sees a stable list reference.
     */
    val activeHomePlaces: List<WeatherPlace> =
        if (settings.locationMode == LocationMode.FIXED_PLACE) {
            savedPlaces.filterNot { it.isCurrentLocation }
        } else {
            savedPlaces
        }
}

class WeatherViewModel(
    container: AppContainer,
) : ViewModel() {

    private val appContext = container.appContext
    private val repository = container.weatherRepository
    private val settingsRepository = container.settingsRepository
    private val locationProvider = container.locationProvider

    private val _uiState = MutableStateFlow(
        WeatherAppUiState(
            hasLocationPermission = locationProvider.hasLocationPermission(),
        ),
    )
    val uiState: StateFlow<WeatherAppUiState> = _uiState.asStateFlow()

    private val inFlightLoads = mutableMapOf<String, Job>()
    private var locationResolveJob: Job? = null
    private var searchJob: Job? = null
    private var hasLoadedSavedPlaces = false

    init {
        observeSettings()
        observeSavedPlaces()
        observeFetchConfigChanges()
    }

    private fun observeSettings() {
        viewModelScope.launch {
            settingsRepository.settings.collect { settings ->
                _uiState.update { it.copy(settings = settings) }
                maybeAutoResolveCurrentLocation(settings)
            }
        }
    }

    private fun maybeAutoResolveCurrentLocation(settings: UserSettings) {
        val state = _uiState.value
        if (hasLoadedSavedPlaces &&
            (settings.locationMode == LocationMode.CURRENT_LOCATION) &&
            locationProvider.hasLocationPermission() &&
            !state.isResolvingLocation &&
            state.savedPlaces.none { it.isCurrentLocation }
        ) {
            refreshCurrentLocation()
        }
    }

    private fun observeSavedPlaces() {
        viewModelScope.launch {
            repository.observeSavedPlaces().collect { places ->
                hasLoadedSavedPlaces = true
                _uiState.update { state ->
                    val keptPreview = state.previewPlace?.takeIf { preview ->
                        places.none { it.id == preview.id }
                    }
                    state.copy(
                        savedPlaces = places,
                        previewPlace = keptPreview,
                    )
                }
                maybeAutoResolveCurrentLocation(_uiState.value.settings)
                val active = _uiState.value.activeHomePlaces
                active.firstOrNull()?.let { primary ->
                    if (_uiState.value.weatherByPlaceId[primary.id] == null) {
                        loadWeather(primary, forceRefresh = false)
                    }
                }
            }
        }
    }

    private fun observeFetchConfigChanges() {
        viewModelScope.launch {
            var previous: WeatherFetchConfig? = null
            var lastVisibleWarningSource: WarningSourcePreference? = null
            settingsRepository.settings
                .map {
                    WeatherFetchConfig(
                        activeProviderWeights = it.activeProviderWeights,
                        warningSource = it.warningSource,
                        lineageBalancing = it.lineageBalancing,
                        shouldFetchAirQualityData = it.shouldFetchAirQualityData,
                        shouldFetchWarnings = it.shouldFetchWarnings,
                    )
                }
                .distinctUntilChanged()
                .collect { current ->
                    val prev = previous
                    previous = current
                    if ((prev != null) && shouldRefreshForFetchConfig(prev, current, lastVisibleWarningSource)) {
                        refreshActiveAndInvalidateOthers()
                    }
                    if (current.shouldFetchWarnings) {
                        lastVisibleWarningSource = current.warningSource
                    }
                }
        }
    }

    private fun refreshActiveAndInvalidateOthers() {
        val state = _uiState.value
        val preview = state.previewPlace
        val primary = state.activeHomePlaces.firstOrNull()
        val keepIds = setOfNotNull(preview?.id, primary?.id)
        // Cancel stale in-flight fetches and clear cached in-memory states for other pager pages
        // so returning/swiping reloads them under the updated fetch configuration.
        for ((placeId, job) in inFlightLoads) {
            if (placeId !in keepIds) {
                job.cancel()
            }
        }
        _uiState.update { current ->
            current.copy(
                weatherByPlaceId = current.weatherByPlaceId.filterKeys { it in keepIds },
            )
        }
        preview?.let { loadWeather(it, forceRefresh = true, persistToCache = false) }
        primary?.let { loadWeather(it, forceRefresh = true, persistToCache = true) }
    }

    /**
     * Pull-to-refresh entry point. When refreshing the active current-location page (and location
     * permission is granted), requests a fresh OS location fix first so coordinates and city name
     * update before re-fetching the weather ensemble.
     */
    fun refreshPlace(place: WeatherPlace) {
        val isPreview = _uiState.value.previewPlace?.id == place.id
        if ((!isPreview) && place.isCurrentLocation && locationProvider.hasLocationPermission()) {
            inFlightLoads[place.id]?.cancel()
            locationResolveJob?.cancel()
            lateinit var job: Job
            job = viewModelScope.launch {
                _uiState.update { state ->
                    val nextState = when (val existing = state.weatherByPlaceId[place.id]) {
                        is PlaceWeatherState.Loaded -> existing.copy(isRefreshing = true)
                        else -> PlaceWeatherState.Loading
                    }
                    state.copy(
                        isResolvingLocation = true,
                        weatherByPlaceId = state.weatherByPlaceId + (place.id to nextState),
                    )
                }
                val resolved = try {
                    repository.refreshCurrentLocationPlace(forceFresh = true) ?: place
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    place
                } finally {
                    if (inFlightLoads[place.id] === job) {
                        _uiState.update { it.copy(isResolvingLocation = false) }
                    }
                }
                fetchAndStoreWeather(resolved, forceRefresh = true, persistToCache = true)
            }
            inFlightLoads[place.id] = job
            locationResolveJob = job
        } else {
            loadWeather(place, forceRefresh = true, persistToCache = !isPreview)
        }
    }

    fun loadWeather(
        place: WeatherPlace,
        forceRefresh: Boolean = false,
        persistToCache: Boolean = _uiState.value.previewPlace?.id != place.id,
    ) {
        if (!forceRefresh && inFlightLoads[place.id]?.isActive == true) return
        inFlightLoads[place.id]?.cancel()

        val job = viewModelScope.launch {
            var existingSnapshot: WeatherSnapshot? = null
            var wasLoaded = false
            _uiState.update { state ->
                val existing = state.weatherByPlaceId[place.id]
                if (existing is PlaceWeatherState.Loaded) {
                    wasLoaded = true
                    existingSnapshot = existing.snapshot
                    state.copy(weatherByPlaceId = state.weatherByPlaceId + (place.id to existing.copy(isRefreshing = true)))
                } else {
                    wasLoaded = false
                    existingSnapshot = null
                    state
                }
            }

            var skipFreshCacheCheck = false
            var cachedFallback: WeatherSnapshot? = existingSnapshot
            if (!wasLoaded) {
                if (persistToCache) {
                    // Stale-while-revalidate: render cached snapshot immediately on fresh load
                    // instead of blocking behind a spinner while network providers respond.
                    val cached = repository.getCachedWeather(place)
                    skipFreshCacheCheck = true
                    if (cached != null) {
                        if (!forceRefresh && !cached.isStale) {
                            _uiState.update { state ->
                                state.copy(
                                    weatherByPlaceId = state.weatherByPlaceId + (
                                        place.id to PlaceWeatherState.Loaded(
                                            snapshot = cached.snapshot,
                                            isRefreshing = false,
                                            isStale = false,
                                        )
                                    ),
                                )
                            }
                            return@launch
                        }
                        cachedFallback = cached.snapshot
                        _uiState.update { state ->
                            state.copy(
                                weatherByPlaceId = state.weatherByPlaceId + (
                                    place.id to PlaceWeatherState.Loaded(
                                        snapshot = cached.snapshot,
                                        isRefreshing = true,
                                        isStale = cached.isStale,
                                    )
                                ),
                            )
                        }
                    } else {
                        _uiState.update { state ->
                            state.copy(weatherByPlaceId = state.weatherByPlaceId + (place.id to PlaceWeatherState.Loading))
                        }
                    }
                } else {
                    _uiState.update { state ->
                        state.copy(weatherByPlaceId = state.weatherByPlaceId + (place.id to PlaceWeatherState.Loading))
                    }
                }
            }
            fetchAndStoreWeather(
                place = place,
                forceRefresh = forceRefresh,
                persistToCache = persistToCache,
                skipFreshCacheCheck = skipFreshCacheCheck,
                cachedFallback = cachedFallback,
            )
        }
        inFlightLoads[place.id] = job
    }

    private suspend fun fetchAndStoreWeather(
        place: WeatherPlace,
        forceRefresh: Boolean,
        persistToCache: Boolean,
        skipFreshCacheCheck: Boolean = false,
        cachedFallback: WeatherSnapshot? = null,
    ) {
        val result = repository.getWeather(
            place = place,
            forceRefresh = forceRefresh,
            persistToCache = persistToCache,
            skipFreshCacheCheck = skipFreshCacheCheck,
            cachedFallback = cachedFallback,
        )

        _uiState.update { state ->
            val next = when (result) {
                is WeatherLoadResult.Success -> PlaceWeatherState.Loaded(
                    snapshot = result.snapshot,
                    isRefreshing = false,
                    isStale = result.isStale,
                    warningNote = result.warningNote,
                )
                is WeatherLoadResult.Error -> PlaceWeatherState.Error(result.message)
            }
            state.copy(weatherByPlaceId = state.weatherByPlaceId + (place.id to next))
        }
        if ((result is WeatherLoadResult.Success) && persistToCache && !result.fromCache) {
            scheduleWidgetRefresh()
        }
    }

    private fun scheduleWidgetRefresh() {
        viewModelScope.launch(Dispatchers.IO) {
            WeatherWidgetUpdater.updateAllWeatherWidgets(appContext)
        }
    }

    fun openTemporaryPreview(place: WeatherPlace) {
        val inActiveHome = _uiState.value.activeHomePlaces.any { it.id == place.id }
        if (inActiveHome) {
            _uiState.update { it.copy(previewPlace = null, requestedPlaceId = place.id) }
            loadWeather(place, forceRefresh = false, persistToCache = true)
        } else {
            _uiState.update { it.copy(previewPlace = place) }
            loadWeather(place, forceRefresh = true, persistToCache = false)
        }
    }

    fun consumeRequestedPlace() {
        _uiState.update { it.copy(requestedPlaceId = null) }
    }

    fun clearTemporaryPreview() {
        val previewId = _uiState.value.previewPlace?.id
        _uiState.update { state ->
            state.copy(
                previewPlace = null,
                weatherByPlaceId = if (previewId != null && state.savedPlaces.none { it.id == previewId }) {
                    state.weatherByPlaceId - previewId
                } else {
                    state.weatherByPlaceId
                },
            )
        }
    }

    fun savePlace(place: WeatherPlace) {
        viewModelScope.launch {
            repository.savePlace(place)
            _uiState.update { state ->
                val cleanedPreview = if (state.previewPlace?.id == place.id) null else state.previewPlace
                state.copy(previewPlace = cleanedPreview, requestedPlaceId = place.id)
            }
            loadWeather(place, forceRefresh = false, persistToCache = true)
        }
    }

    fun setFixedPrimaryPlace(place: WeatherPlace) {
        viewModelScope.launch {
            repository.setFixedPrimaryPlace(place)
            _uiState.update { state ->
                val cleanedPreview = if (state.previewPlace?.id == place.id) null else state.previewPlace
                state.copy(
                    previewPlace = cleanedPreview,
                    requestedPlaceId = place.id,
                    locationMessage = "Fixed location set to ${place.name}.",
                )
            }
            scheduleWidgetRefresh()
            loadWeather(place, forceRefresh = false, persistToCache = true)
        }
    }

    fun deletePlace(placeId: String) {
        viewModelScope.launch {
            inFlightLoads.remove(placeId)?.cancel()
            repository.deletePlace(placeId)
            _uiState.update { state ->
                state.copy(
                    weatherByPlaceId = state.weatherByPlaceId - placeId,
                    requestedPlaceId = if (state.requestedPlaceId == placeId) null else state.requestedPlaceId,
                )
            }
            scheduleWidgetRefresh()
        }
    }

    fun setFixedLocationMode() {
        viewModelScope.launch {
            settingsRepository.setLocationMode(LocationMode.FIXED_PLACE)
            _uiState.update { state ->
                val clearsRequested = state.requestedPlaceId != null &&
                    state.savedPlaces.any { (it.id == state.requestedPlaceId) && it.isCurrentLocation }
                state.copy(
                    requestedPlaceId = if (clearsRequested) null else state.requestedPlaceId,
                    locationMessage = "Using fixed location only (no location permission needed).",
                )
            }
            scheduleWidgetRefresh()
        }
    }

    fun onLocationPermissionResult(granted: Boolean) {
        _uiState.update { it.copy(hasLocationPermission = granted) }
        if (granted) {
            refreshCurrentLocation()
        } else {
            _uiState.update {
                it.copy(locationMessage = "Location permission denied. You can search and pin a fixed place anytime.")
            }
        }
    }

    fun refreshCurrentLocation() {
        val hasPerm = locationProvider.hasLocationPermission()
        _uiState.update { it.copy(hasLocationPermission = hasPerm) }
        if (!hasPerm) return

        locationResolveJob?.cancel()
        lateinit var job: Job
        job = viewModelScope.launch {
            _uiState.update { it.copy(isResolvingLocation = true, locationMessage = null) }
            val resolved = try {
                repository.enableCurrentLocationMode(forceFresh = true)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            } finally {
                if (locationResolveJob === job) {
                    _uiState.update { it.copy(isResolvingLocation = false) }
                }
            }
            if (resolved != null) {
                _uiState.update {
                    it.copy(
                        requestedPlaceId = resolved.id,
                        locationMessage = "Current location: ${resolved.name}",
                    )
                }
                loadWeather(resolved, forceRefresh = true, persistToCache = true)
            } else {
                _uiState.update {
                    it.copy(
                        locationMessage = "Could not obtain a location fix. Check system location or pin a fixed place.",
                    )
                }
            }
        }
        locationResolveJob = job
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query, searchError = null) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            delay(300.milliseconds)
            try {
                val results = repository.searchPlaces(trimmed)
                _uiState.update { it.copy(searchResults = results, isSearching = false, searchError = null) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _uiState.update {
                    it.copy(
                        isSearching = false,
                        searchError = "Search failed. Please check your internet connection.",
                    )
                }
            }
        }
    }

    fun toggleProvider(providerId: WeatherProviderId, enabled: Boolean) {
        viewModelScope.launch {
            settingsRepository.update { current ->
                val mutable = current.activeProviderWeights.toMutableMap()
                if (enabled) {
                    mutable[providerId] = mutable[providerId] ?: 1.0
                } else if (mutable.size > 1) {
                    mutable.remove(providerId)
                }
                current.copy(providerWeights = mutable)
            }
        }
    }

    fun setProviderWeight(providerId: WeatherProviderId, weight: Double) {
        viewModelScope.launch {
            val clamped = weight.coerceIn(0.5, 3.0)
            settingsRepository.update { current ->
                val mutable = current.activeProviderWeights.toMutableMap()
                if (mutable.containsKey(providerId)) {
                    mutable[providerId] = clamped
                }
                current.copy(providerWeights = mutable)
            }
        }
    }

    fun setErrorBandMode(mode: ErrorBandMode) {
        viewModelScope.launch { settingsRepository.setErrorBandMode(mode) }
    }

    fun setLineageBalancing(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setLineageBalancing(enabled) }
    }

    fun resetProviderDefaults() {
        viewModelScope.launch { settingsRepository.resetProviderDefaults() }
    }

    fun setWarningSource(source: WarningSourcePreference) {
        viewModelScope.launch { settingsRepository.setWarningSource(source) }
    }

    fun updateUnits(transform: (UnitPreferences) -> UnitPreferences) {
        viewModelScope.launch {
            settingsRepository.update { it.copy(units = transform(it.units)) }
            scheduleWidgetRefresh()
        }
    }

    fun updatePollenSensitivities(
        transform: (Map<PollenType, PollenSensitivity>) -> Map<PollenType, PollenSensitivity>,
    ) {
        viewModelScope.launch { settingsRepository.updatePollenSensitivities(transform) }
    }

    fun setPanelOrder(order: List<WeatherPanelId>) {
        viewModelScope.launch { settingsRepository.setPanelOrder(order) }
    }

    fun movePanel(panel: WeatherPanelId, delta: Int) {
        viewModelScope.launch { settingsRepository.movePanel(panel, delta) }
    }

    fun togglePanelVisibility(panel: WeatherPanelId, visible: Boolean) {
        viewModelScope.launch { settingsRepository.setPanelVisible(panel, visible) }
    }

    fun resetPanelLayout() {
        viewModelScope.launch { settingsRepository.resetPanelDefaults() }
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setReducedMotion(enabled) }
    }

    fun setBackgroundRefreshEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setBackgroundRefreshEnabled(enabled) }
    }

    internal data class WeatherFetchConfig(
        val activeProviderWeights: Map<WeatherProviderId, Double>,
        val warningSource: WarningSourcePreference,
        val lineageBalancing: Boolean,
        val shouldFetchAirQualityData: Boolean,
        val shouldFetchWarnings: Boolean,
    )

    companion object {
        internal fun shouldRefreshForFetchConfig(
            previous: WeatherFetchConfig,
            current: WeatherFetchConfig,
            lastVisibleWarningSource: WarningSourcePreference?,
        ): Boolean {
            val providersChanged = (current.activeProviderWeights != previous.activeProviderWeights) ||
                (current.lineageBalancing != previous.lineageBalancing)
            val airQualityReenabled = !previous.shouldFetchAirQualityData && current.shouldFetchAirQualityData
            val warningsNeedRefresh = current.shouldFetchWarnings && if (current.warningSource == WarningSourcePreference.OFF) {
                (lastVisibleWarningSource != null) && (lastVisibleWarningSource != WarningSourcePreference.OFF)
            } else {
                !previous.shouldFetchWarnings || (current.warningSource != lastVisibleWarningSource)
            }
            return providersChanged || airQualityReenabled || warningsNeedRefresh
        }

        fun factory(container: AppContainer): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return WeatherViewModel(container) as T
                }
            }
    }
}
