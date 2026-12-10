package com.vortessence.weather.ui

import android.app.Activity
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalMediaQueryApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.UiMediaScope
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.mediaQuery
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import com.vortessence.weather.core.AppContainer
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.ui.adaptive.isFreshKeyDown
import com.vortessence.weather.ui.locations.LocationsScreen
import com.vortessence.weather.ui.navigation.LocationsRoute
import com.vortessence.weather.ui.navigation.RadarRoute
import com.vortessence.weather.ui.navigation.SettingsRoute
import com.vortessence.weather.ui.navigation.WeatherHomeRoute
import com.vortessence.weather.ui.radar.RadarScreen
import com.vortessence.weather.ui.settings.SettingsScreen
import com.vortessence.weather.ui.theme.WeatherTheme
import com.vortessence.weather.ui.weather.WeatherHomeScreen
import com.vortessence.weather.ui.weather.WeatherViewModel

private const val NAV_ENTER_MS = 220
private const val NAV_EXIT_MS = 180
private const val NAV_REDUCED_MS = 100

@OptIn(ExperimentalMediaQueryApi::class)
@Composable
fun WeatherApp(container: AppContainer) {
    val context = LocalContext.current
    val viewModel: WeatherViewModel = viewModel(factory = WeatherViewModel.factory(container))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = uiState.settings.reducedMotion
    val isFinePointer = mediaQuery {
        pointerPrecision == UiMediaScope.PointerPrecision.Fine
    }

    WeatherTheme(reducedMotion = reducedMotion) {
        val backStack = rememberNavBackStack(WeatherHomeRoute)
        var activePlaceId by rememberSaveable { mutableStateOf<String?>(null) }
        var searchFocusTrigger by rememberSaveable { mutableIntStateOf(0) }
        var radarRefreshSignal by rememberSaveable { mutableIntStateOf(0) }

        val activePlace: WeatherPlace? = remember(
            uiState.previewPlace,
            uiState.activeHomePlaces,
            activePlaceId,
        ) {
            uiState.previewPlace
                ?: uiState.activeHomePlaces.firstOrNull { it.id == activePlaceId }
                ?: uiState.activeHomePlaces.firstOrNull()
        }

        // Keep an open radar screen synchronized when cycling saved places via keyboard shortcuts,
        // waiting if a newly saved/requested place has not emitted into activeHomePlaces yet.
        LaunchedEffect(activePlace?.id, activePlace?.latitude, activePlace?.longitude, uiState.requestedPlaceId) {
            val place = activePlace ?: return@LaunchedEffect
            if ((uiState.requestedPlaceId != null) && (place.id != uiState.requestedPlaceId)) {
                return@LaunchedEffect
            }
            val radarIdx = backStack.indexOfLast { it is RadarRoute }
            if (radarIdx >= 0) {
                val existing = backStack[radarIdx] as RadarRoute
                if ((existing.placeName != place.name) ||
                    (existing.latitude != place.latitude) ||
                    (existing.longitude != place.longitude) ||
                    (existing.timezoneId != place.timezoneId)
                ) {
                    backStack[radarIdx] = place.toRadarRoute()
                }
            }
        }

        val topEntry = backStack.lastOrNull()
        val rootFocusRequester = remember { FocusRequester() }
        // Keep the root container in the active focus chain so hardware keyboard shortcuts fire
        // immediately on launch and after popping screens that disposed a focused text field.
        LaunchedEffect(topEntry) {
            if ((topEntry == WeatherHomeRoute) ||
                (topEntry == SettingsRoute) ||
                ((topEntry == LocationsRoute) && (searchFocusTrigger == 0))
            ) {
                runCatching { rootFocusRequester.requestFocus() }
            }
        }

        val navigateToWeather: () -> Unit = {
            backStack.replaceAllWith(listOf(WeatherHomeRoute))
        }
        val navigateToLocations: (Boolean) -> Unit = { focusSearch ->
            if (backStack.lastOrNull() != LocationsRoute) {
                backStack.replaceAllWith(listOf(WeatherHomeRoute, LocationsRoute))
            }
            if (focusSearch) {
                searchFocusTrigger++
            }
        }
        val navigateToRadar: (WeatherPlace?) -> Unit = { explicitPlace ->
            val target = explicitPlace ?: activePlace
            if (target != null) {
                backStack.replaceAllWith(listOf(WeatherHomeRoute, target.toRadarRoute()))
            }
        }
        val navigateToSettings: () -> Unit = {
            if (backStack.lastOrNull() != SettingsRoute) {
                backStack.removeAll { it == SettingsRoute }
                if (backStack.isEmpty()) backStack.add(WeatherHomeRoute)
                backStack.add(SettingsRoute)
            }
        }
        val cycleSavedPlace: (Int) -> Unit = { delta ->
            val places = uiState.activeHomePlaces
            if (places.size > 1) {
                val currentIdx = places.indexOfFirst { it.id == activePlace?.id }.coerceAtLeast(0)
                val nextIdx = Math.floorMod(currentIdx + delta, places.size)
                val nextPlace = places[nextIdx]
                activePlaceId = nextPlace.id
                viewModel.openTemporaryPreview(nextPlace)
            }
        }

        val rootShortcutModifier = Modifier
            .onPreviewKeyEvent { event ->
                if (!isFreshKeyDown(event)) return@onPreviewKeyEvent false
                val noAltMeta = !event.isAltPressed && !event.isMetaPressed
                val ctrlOnly = event.isCtrlPressed && noAltMeta
                val unmodified = !event.isCtrlPressed && !event.isShiftPressed && noAltMeta
                when {
                    ctrlOnly && !event.isShiftPressed && (event.key == Key.One) -> {
                        navigateToWeather()
                        true
                    }
                    ctrlOnly && !event.isShiftPressed && (event.key == Key.Two) -> {
                        navigateToLocations(false)
                        true
                    }
                    ctrlOnly && !event.isShiftPressed && (event.key == Key.Three) -> {
                        if (activePlace != null) {
                            navigateToRadar(activePlace)
                            true
                        } else {
                            false
                        }
                    }
                    ctrlOnly && !event.isShiftPressed && (event.key == Key.Four) -> {
                        navigateToSettings()
                        true
                    }
                    ctrlOnly && !event.isShiftPressed && (event.key == Key.F) -> {
                        navigateToLocations(true)
                        true
                    }
                    ctrlOnly && (event.key == Key.Tab) -> {
                        if (uiState.activeHomePlaces.size > 1) {
                            cycleSavedPlace(if (event.isShiftPressed) -1 else 1)
                            true
                        } else {
                            false
                        }
                    }
                    (ctrlOnly && !event.isShiftPressed && (event.key == Key.R)) ||
                        (unmodified && (event.key == Key.F5)) -> {
                        when (topEntry) {
                            is RadarRoute -> {
                                radarRefreshSignal++
                                true
                            }
                            WeatherHomeRoute -> {
                                activePlace?.let {
                                    viewModel.refreshPlace(it)
                                    true
                                } ?: false
                            }
                            else -> false
                        }
                    }
                    ctrlOnly && !event.isShiftPressed && (event.key == Key.S) -> {
                        val preview = uiState.previewPlace
                        if ((preview != null) && ((topEntry == WeatherHomeRoute) || (topEntry is RadarRoute))) {
                            viewModel.savePlace(preview)
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            // Bubble phase so modals consume Escape first, and only dismiss while viewing home.
            .onKeyEvent { event ->
                if (isFreshKeyDown(event) &&
                    (event.key == Key.Escape) &&
                    !event.isCtrlPressed &&
                    !event.isShiftPressed &&
                    !event.isAltPressed &&
                    !event.isMetaPressed &&
                    (topEntry == WeatherHomeRoute) &&
                    (uiState.previewPlace != null)
                ) {
                    viewModel.clearTemporaryPreview()
                    true
                } else {
                    false
                }
            }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(rootFocusRequester)
                .focusable()
                .then(rootShortcutModifier),
        ) {
            NavDisplay(
                backStack = backStack,
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                onBack = {
                    if (backStack.size > 1) {
                        backStack.removeLastOrNull()
                    } else {
                        (context as? Activity)?.finish()
                    }
                },
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(NAV_REDUCED_MS)) togetherWith fadeOut(tween(NAV_REDUCED_MS))
                    } else {
                        ContentTransform(
                            targetContentEnter = slideInHorizontally(
                                initialOffsetX = { it / 4 },
                                animationSpec = tween(NAV_ENTER_MS, easing = FastOutSlowInEasing),
                            ) + fadeIn(tween(NAV_ENTER_MS, easing = FastOutSlowInEasing)),
                            initialContentExit = slideOutHorizontally(
                                targetOffsetX = { -it / 10 },
                                animationSpec = tween(NAV_EXIT_MS, easing = FastOutSlowInEasing),
                            ) + fadeOut(tween(NAV_EXIT_MS, easing = FastOutSlowInEasing)),
                            targetContentZIndex = 1f,
                        )
                    }
                },
                popTransitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(NAV_REDUCED_MS)) togetherWith fadeOut(tween(NAV_REDUCED_MS))
                    } else {
                        ContentTransform(
                            targetContentEnter = slideInHorizontally(
                                initialOffsetX = { -it / 10 },
                                animationSpec = tween(NAV_ENTER_MS, easing = FastOutSlowInEasing),
                            ) + fadeIn(tween(NAV_ENTER_MS, easing = FastOutSlowInEasing)),
                            initialContentExit = slideOutHorizontally(
                                targetOffsetX = { it / 3 },
                                animationSpec = tween(NAV_EXIT_MS, easing = FastOutSlowInEasing),
                            ) + fadeOut(tween(NAV_EXIT_MS, easing = FastOutSlowInEasing)),
                            targetContentZIndex = -1f,
                        )
                    }
                },
                predictivePopTransitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(NAV_REDUCED_MS)) togetherWith fadeOut(tween(NAV_REDUCED_MS))
                    } else {
                        ContentTransform(
                            targetContentEnter = slideInHorizontally(
                                initialOffsetX = { -it / 10 },
                                animationSpec = tween(NAV_ENTER_MS, easing = LinearEasing),
                            ) + fadeIn(tween(NAV_ENTER_MS, easing = LinearEasing)),
                            initialContentExit = slideOutHorizontally(
                                targetOffsetX = { it / 3 },
                                animationSpec = tween(NAV_EXIT_MS, easing = LinearEasing),
                            ) + fadeOut(tween(NAV_EXIT_MS, easing = LinearEasing)),
                            targetContentZIndex = -1f,
                        )
                    }
                },
                entryProvider = entryProvider {
                    entry<LocationsRoute> {
                        LocationsScreen(
                            state = uiState,
                            selectedPlaceId = activePlace?.id,
                            searchFocusTrigger = searchFocusTrigger,
                            onConsumeSearchFocus = { consumed ->
                                if (searchFocusTrigger == consumed) searchFocusTrigger = 0
                            },
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onPreviewPlace = { place ->
                                activePlaceId = place.id
                                viewModel.openTemporaryPreview(place)
                                if ((backStack.lastOrNull() == LocationsRoute) && (backStack.size > 1)) {
                                    backStack.removeLastOrNull()
                                }
                            },
                            onSavePlace = viewModel::savePlace,
                            onSetFixedPrimary = { place ->
                                activePlaceId = place.id
                                viewModel.setFixedPrimaryPlace(place)
                                if ((backStack.lastOrNull() == LocationsRoute) && (backStack.size > 1)) {
                                    backStack.removeLastOrNull()
                                }
                            },
                            onDeletePlace = viewModel::deletePlace,
                            onSelectFixedMode = viewModel::setFixedLocationMode,
                            onLocationPermissionResult = viewModel::onLocationPermissionResult,
                            onRefreshCurrentLocation = viewModel::refreshCurrentLocation,
                            onBack = dropUnlessResumed {
                                if (backStack.size > 1) backStack.removeLastOrNull()
                            },
                        )
                    }

                    entry<WeatherHomeRoute> {
                        val lifecycleOwner = LocalLifecycleOwner.current
                        WeatherHomeScreen(
                            state = uiState,
                            radarClient = container.radarClient,
                            tileCache = container.tileCache,
                            showRefreshButton = isFinePointer,
                            onDisplayedPlaceChanged = { place ->
                                activePlaceId = place?.id
                            },
                            onLoadPlace = { place, force -> viewModel.loadWeather(place, forceRefresh = force) },
                            onRefreshPlace = viewModel::refreshPlace,
                            onSavePlace = viewModel::savePlace,
                            onSetFixedHome = viewModel::setFixedPrimaryPlace,
                            onClearPreview = viewModel::clearTemporaryPreview,
                            onConsumeRequestedPlace = viewModel::consumeRequestedPlace,
                            onPermissionResult = viewModel::onLocationPermissionResult,
                            onUpdatePollenSensitivities = viewModel::updatePollenSensitivities,
                            onOpenLocations = dropUnlessResumed {
                                navigateToLocations(false)
                            },
                            onOpenRadar = { place ->
                                if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                                    navigateToRadar(place ?: activePlace)
                                }
                            },
                            onOpenSettings = dropUnlessResumed {
                                navigateToSettings()
                            },
                        )
                    }

                    entry<RadarRoute> { route ->
                        RadarScreen(
                            placeName = route.placeName,
                            latitude = route.latitude,
                            longitude = route.longitude,
                            timezoneId = route.timezoneId,
                            units = uiState.settings.units,
                            radarClient = container.radarClient,
                            tileCache = container.tileCache,
                            externalRefreshSignal = radarRefreshSignal,
                            onBack = dropUnlessResumed {
                                if (backStack.size > 1) backStack.removeLastOrNull()
                            },
                        )
                    }

                    entry<SettingsRoute> {
                        SettingsScreen(
                            settings = uiState.settings,
                            onToggleProvider = viewModel::toggleProvider,
                            onSetProviderWeight = viewModel::setProviderWeight,
                            onSetErrorBandMode = viewModel::setErrorBandMode,
                            onSetLineageBalancing = viewModel::setLineageBalancing,
                            onResetProviderDefaults = viewModel::resetProviderDefaults,
                            onSetWarningSource = viewModel::setWarningSource,
                            onUpdateUnits = viewModel::updateUnits,
                            onUpdatePollenSensitivities = viewModel::updatePollenSensitivities,
                            onSetPanelOrder = viewModel::setPanelOrder,
                            onMovePanel = viewModel::movePanel,
                            onTogglePanelVisibility = viewModel::togglePanelVisibility,
                            onResetPanelLayout = viewModel::resetPanelLayout,
                            onSetReducedMotion = viewModel::setReducedMotion,
                            onSetBackgroundRefresh = viewModel::setBackgroundRefreshEnabled,
                            onBack = dropUnlessResumed {
                                if (backStack.size > 1) backStack.removeLastOrNull()
                            },
                        )
                    }
                },
            )
        }
    }
}

private fun WeatherPlace.toRadarRoute(): RadarRoute = RadarRoute(
    placeName = name,
    latitude = latitude,
    longitude = longitude,
    timezoneId = timezoneId,
)

private fun NavBackStack<NavKey>.replaceAllWith(target: List<NavKey>) {
    if (toList() == target) return
    clear()
    addAll(target)
}
