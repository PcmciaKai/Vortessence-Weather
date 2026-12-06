package com.vortessence.weather.ui

import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.dropUnlessResumed
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.vortessence.weather.core.AppContainer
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

@Composable
fun WeatherApp(container: AppContainer) {
    val viewModel: WeatherViewModel = viewModel(factory = WeatherViewModel.factory(container))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = uiState.settings.reducedMotion

    WeatherTheme(reducedMotion = reducedMotion) {
        val backStack = rememberNavBackStack(WeatherHomeRoute)

        NavDisplay(
            backStack = backStack,
            onBack = {
                if (backStack.size > 1) {
                    backStack.removeLastOrNull()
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
                entry<WeatherHomeRoute> {
                    val lifecycleOwner = LocalLifecycleOwner.current
                    WeatherHomeScreen(
                        state = uiState,
                        radarClient = container.radarClient,
                        tileCache = container.tileCache,
                        onLoadPlace = { place, force -> viewModel.loadWeather(place, forceRefresh = force) },
                        onRefreshPlace = viewModel::refreshPlace,
                        onSavePlace = viewModel::savePlace,
                        onSetFixedHome = viewModel::setFixedPrimaryPlace,
                        onClearPreview = viewModel::clearTemporaryPreview,
                        onConsumeRequestedPlace = viewModel::consumeRequestedPlace,
                        onPermissionResult = viewModel::onLocationPermissionResult,
                        onUpdatePollenSensitivities = viewModel::updatePollenSensitivities,
                        onOpenLocations = dropUnlessResumed {
                            if (backStack.lastOrNull() != LocationsRoute) {
                                backStack.add(LocationsRoute)
                            }
                        },
                        onOpenRadar = { place ->
                            if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) &&
                                backStack.lastOrNull() !is RadarRoute
                            ) {
                                val target = place ?: uiState.activeHomePlaces.firstOrNull()
                                if (target != null) {
                                    backStack.add(
                                        RadarRoute(
                                            placeName = target.name,
                                            latitude = target.latitude,
                                            longitude = target.longitude,
                                            timezoneId = target.timezoneId,
                                        ),
                                    )
                                }
                            }
                        },
                        onOpenSettings = dropUnlessResumed {
                            if (backStack.lastOrNull() != SettingsRoute) {
                                backStack.add(SettingsRoute)
                            }
                        },
                    )
                }

                entry<LocationsRoute> {
                    LocationsScreen(
                        state = uiState,
                        onSearchQueryChange = viewModel::updateSearchQuery,
                        onPreviewPlace = { place ->
                            viewModel.openTemporaryPreview(place)
                            if (backStack.lastOrNull() == LocationsRoute && backStack.size > 1) {
                                backStack.removeLastOrNull()
                            }
                        },
                        onSavePlace = viewModel::savePlace,
                        onSetFixedPrimary = { place ->
                            viewModel.setFixedPrimaryPlace(place)
                            if (backStack.lastOrNull() == LocationsRoute && backStack.size > 1) {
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

                entry<RadarRoute> { route ->
                    RadarScreen(
                        placeName = route.placeName,
                        latitude = route.latitude,
                        longitude = route.longitude,
                        timezoneId = route.timezoneId,
                        units = uiState.settings.units,
                        radarClient = container.radarClient,
                        tileCache = container.tileCache,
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
                        onSetAggregationMode = viewModel::setAggregationMode,
                        onSetLineageBalancing = viewModel::setLineageBalancing,
                        onResetProviderDefaults = viewModel::resetProviderDefaults,
                        onSetWarningSource = viewModel::setWarningSource,
                        onUpdateUnits = viewModel::updateUnits,
                        onUpdatePollenSensitivities = viewModel::updatePollenSensitivities,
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
