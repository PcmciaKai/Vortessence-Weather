package com.vortessence.weather.ui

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

@Composable
fun WeatherApp(container: AppContainer) {
    val viewModel: WeatherViewModel = viewModel(factory = WeatherViewModel.factory(container))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    WeatherTheme(reducedMotion = uiState.settings.reducedMotion) {
        val backStack = rememberNavBackStack(WeatherHomeRoute)

        NavDisplay(
            backStack = backStack,
            onBack = {
                if (backStack.size > 1) {
                    backStack.removeLastOrNull()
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
                        onSavePlace = viewModel::savePlace,
                        onSetFixedHome = viewModel::setFixedPrimaryPlace,
                        onClearPreview = viewModel::clearTemporaryPreview,
                        onConsumeRequestedPlace = viewModel::consumeRequestedPlace,
                        onPermissionResult = viewModel::onLocationPermissionResult,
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
                            if (backStack.size > 1) backStack.removeLastOrNull()
                        },
                        onSavePlace = viewModel::savePlace,
                        onSetFixedPrimary = { place ->
                            viewModel.setFixedPrimaryPlace(place)
                            if (backStack.size > 1) backStack.removeLastOrNull()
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
                        onSetWarningSource = viewModel::setWarningSource,
                        onUpdateUnits = viewModel::updateUnits,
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
