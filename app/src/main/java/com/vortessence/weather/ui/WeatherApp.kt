package com.vortessence.weather.ui

import android.view.PointerIcon as AndroidPointerIcon
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.VerticalDragHandle
import android.app.Activity
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.PaneExpansionAnchor
import androidx.compose.material3.adaptive.navigation.BackNavigationBehavior
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.layout.rememberPaneExpansionState
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import androidx.compose.ui.ExperimentalMediaQueryApi
import androidx.compose.ui.UiMediaScope
import androidx.compose.ui.derivedMediaQuery
import androidx.compose.ui.mediaQuery
import androidx.window.core.layout.WindowSizeClass
import com.vortessence.weather.R
import com.vortessence.weather.core.AppContainer
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.ui.adaptive.AdaptivePlainTooltip
import com.vortessence.weather.ui.adaptive.handPointer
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private const val NAV_ENTER_MS = 220
private const val NAV_EXIT_MS = 180
private const val NAV_REDUCED_MS = 100
private val THREE_PANE_MIN_WIDTH = 1280.dp
private val LIST_PANE_PREFERRED_WIDTH = 340.dp
private val ResizeHorizontalPointerIcon = PointerIcon(AndroidPointerIcon.TYPE_HORIZONTAL_DOUBLE_ARROW)
private val PANE_EXPANSION_ANCHORS = listOf(
    PaneExpansionAnchor.Offset.fromStart(300.dp),
    PaneExpansionAnchor.Offset.fromStart(360.dp),
    PaneExpansionAnchor.Proportion(0.5f),
)

@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3AdaptiveApi::class,
    ExperimentalMediaQueryApi::class,
)
@Composable
fun WeatherApp(container: AppContainer) {
    val context = LocalContext.current
    val viewModel: WeatherViewModel = viewModel(factory = WeatherViewModel.factory(container))
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val reducedMotion = uiState.settings.reducedMotion

    // Keep compact phones unchanged (transparent top overlay bar, no bottom navigation bar).
    // Tablets, unfolded foldables, and desktop windows show a Material 3 navigation rail.
    val showNavRail by derivedMediaQuery {
        windowWidth >= WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND.dp
    }
    val supportsThreePanes by derivedMediaQuery {
        windowWidth >= THREE_PANE_MIN_WIDTH
    }
    val isFinePointer = mediaQuery {
        pointerPrecision == UiMediaScope.PointerPrecision.Fine
    }

    val windowAdaptiveInfo = currentWindowAdaptiveInfoV2()
    val directive = remember(windowAdaptiveInfo, supportsThreePanes) {
        val base = calculatePaneScaffoldDirective(windowAdaptiveInfo)
        val partitions = if (supportsThreePanes) 3 else base.maxHorizontalPartitions
        base.copy(
            maxHorizontalPartitions = partitions,
            defaultPanePreferredWidth = LIST_PANE_PREFERRED_WIDTH,
            horizontalPartitionSpacerSize = if (partitions > 1) 1.dp else 0.dp,
        )
    }
    val isMultiPane = directive.maxHorizontalPartitions > 1
    val isThreePane = directive.maxHorizontalPartitions >= 3

    WeatherTheme(reducedMotion = reducedMotion) {
        val backStack = rememberNavBackStack(WeatherHomeRoute)
        var locationsPinnedByMultiPane by rememberSaveable { mutableStateOf(value = false) }
        var activePlaceId by rememberSaveable { mutableStateOf<String?>(null) }
        var searchFocusTrigger by rememberSaveable { mutableIntStateOf(0) }

        val activePlace: WeatherPlace? = remember(
            uiState.previewPlace,
            uiState.activeHomePlaces,
            activePlaceId,
        ) {
            uiState.previewPlace
                ?: uiState.activeHomePlaces.firstOrNull { it.id == activePlaceId }
                ?: uiState.activeHomePlaces.firstOrNull()
        }

        // Preserve a weather-first stack on phones, while placing Locations beneath WeatherHome
        // when expanding into a multi-pane ListDetail scene (and removing that synthetic root
        // when folding back to a single pane so system Back exits cleanly).
        LaunchedEffect(isMultiPane) {
            if (isMultiPane) {
                val hasHome = backStack.any { it == WeatherHomeRoute }
                val locIndex = backStack.indexOfFirst { it == LocationsRoute }
                when {
                    hasHome && (locIndex < 0) -> {
                        backStack.add(0, LocationsRoute)
                        locationsPinnedByMultiPane = true
                    }
                    hasHome && (locIndex > 0) -> {
                        backStack.removeAt(locIndex)
                        backStack.add(0, LocationsRoute)
                        locationsPinnedByMultiPane = false
                    }
                }
            } else if (locationsPinnedByMultiPane &&
                (backStack.firstOrNull() == LocationsRoute) &&
                (backStack.size > 1)
            ) {
                backStack.removeAt(0)
                locationsPinnedByMultiPane = false
            }
        }

        // Keep an already-open radar pane locked onto the active city when the user switches places.
        LaunchedEffect(activePlace?.id, activePlace?.latitude, activePlace?.longitude) {
            val place = activePlace ?: return@LaunchedEffect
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
        val isInListDetailScene = isMultiPane && (
            (topEntry == LocationsRoute) ||
                (topEntry == WeatherHomeRoute) ||
                (topEntry is RadarRoute)
            )
        val isLocationsCoDisplayed = isInListDetailScene &&
            backStack.contains(LocationsRoute) &&
            (isThreePane || (topEntry !is RadarRoute))
        val isRadarCoDisplayed = isInListDetailScene &&
            (topEntry is RadarRoute) &&
            backStack.contains(WeatherHomeRoute)

        val navigateToWeather: () -> Unit = {
            backStack.replaceAllWith(
                if (isMultiPane) listOf(LocationsRoute, WeatherHomeRoute) else listOf(WeatherHomeRoute),
            )
            locationsPinnedByMultiPane = isMultiPane
        }
        val navigateToLocations: (Boolean) -> Unit = { focusSearch ->
            if (isMultiPane) {
                backStack.replaceAllWith(listOf(LocationsRoute, WeatherHomeRoute))
                locationsPinnedByMultiPane = true
            } else if (backStack.lastOrNull() != LocationsRoute) {
                backStack.removeAll { (it == LocationsRoute) || (it == SettingsRoute) || (it is RadarRoute) }
                if (backStack.isEmpty()) backStack.add(WeatherHomeRoute)
                backStack.add(LocationsRoute)
            }
            if (focusSearch) {
                searchFocusTrigger++
            }
        }
        val navigateToRadar: (WeatherPlace?) -> Unit = { explicitPlace ->
            val target = explicitPlace ?: activePlace
            if (target != null) {
                val base = if (isMultiPane) {
                    listOf(LocationsRoute, WeatherHomeRoute, target.toRadarRoute())
                } else {
                    val preserved = backStack.filterNot { it == SettingsRoute || it is RadarRoute }
                        .ifEmpty { listOf(WeatherHomeRoute) }
                    preserved + target.toRadarRoute()
                }
                backStack.replaceAllWith(base)
                if (isMultiPane) locationsPinnedByMultiPane = true
            }
        }
        val navigateToSettings: () -> Unit = {
            if (backStack.lastOrNull() != SettingsRoute) {
                backStack.removeAll { it == SettingsRoute }
                if (backStack.isEmpty()) {
                    backStack.addAll(
                        if (isMultiPane) listOf(LocationsRoute, WeatherHomeRoute) else listOf(WeatherHomeRoute),
                    )
                }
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

        val paneExpansionState = rememberPaneExpansionState(
            anchors = PANE_EXPANSION_ANCHORS,
        )
        val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(
            backNavigationBehavior = BackNavigationBehavior.PopUntilContentChange,
            directive = directive,
            paneExpansionState = paneExpansionState,
            paneExpansionDragHandle = if (isMultiPane && !isThreePane) {
                { state ->
                    val interactionSource = remember { MutableInteractionSource() }
                    VerticalDragHandle(
                        modifier = Modifier
                            .paneExpansionDraggable(
                                state = state,
                                minTouchTargetSize = 24.dp,
                                interactionSource = interactionSource,
                            )
                            .pointerHoverIcon(ResizeHorizontalPointerIcon),
                        interactionSource = interactionSource,
                    )
                }
            } else {
                null
            },
        )

        var radarRefreshSignal by rememberSaveable { mutableIntStateOf(0) }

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
                        var handled = false
                        if (isRadarCoDisplayed || (topEntry is RadarRoute)) {
                            radarRefreshSignal++
                            handled = true
                        }
                        if ((topEntry == WeatherHomeRoute) || isRadarCoDisplayed) {
                            activePlace?.let {
                                viewModel.refreshPlace(it)
                                handled = true
                            }
                        }
                        handled
                    }
                    ctrlOnly && !event.isShiftPressed && (event.key == Key.S) -> {
                        val preview = uiState.previewPlace
                        if (preview != null) {
                            viewModel.savePlace(preview)
                            true
                        } else {
                            false
                        }
                    }
                    else -> false
                }
            }
            // Bubble phase so modals and LocationsScreen search clear consume Escape first.
            .onKeyEvent { event ->
                if (isFreshKeyDown(event) &&
                    (event.key == Key.Escape) &&
                    !event.isCtrlPressed &&
                    !event.isAltPressed &&
                    !event.isMetaPressed &&
                    (uiState.previewPlace != null)
                ) {
                    viewModel.clearTemporaryPreview()
                    true
                } else {
                    false
                }
            }

        val weatherLabel = stringResource(R.string.nav_weather)
        val locationsLabel = stringResource(R.string.nav_locations)
        val radarLabel = stringResource(R.string.nav_radar)
        val settingsLabel = stringResource(R.string.nav_settings)

        NavigationSuiteScaffold(
            modifier = Modifier
                .fillMaxSize()
                .then(rootShortcutModifier),
            navigationSuiteType = if (showNavRail) {
                NavigationSuiteType.NavigationRail
            } else {
                NavigationSuiteType.None
            },
            navigationItemVerticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
            navigationItems = {
                AdaptivePlainTooltip(
                    text = weatherLabel,
                    shortcutHint = "Ctrl+1",
                    positioning = TooltipAnchorPosition.End,
                ) {
                    NavigationSuiteItem(
                        selected = topEntry == WeatherHomeRoute,
                        onClick = navigateToWeather,
                        icon = { Icon(Icons.Filled.Home, contentDescription = weatherLabel) },
                        label = { Text(weatherLabel) },
                        modifier = Modifier.handPointer(),
                    )
                }
                AdaptivePlainTooltip(
                    text = locationsLabel,
                    shortcutHint = "Ctrl+2",
                    positioning = TooltipAnchorPosition.End,
                ) {
                    NavigationSuiteItem(
                        selected = topEntry == LocationsRoute,
                        onClick = { navigateToLocations(isLocationsCoDisplayed) },
                        icon = { Icon(Icons.Filled.Place, contentDescription = locationsLabel) },
                        label = { Text(locationsLabel) },
                        modifier = Modifier.handPointer(),
                    )
                }
                val canOpenRadar = activePlace != null
                AdaptivePlainTooltip(
                    text = radarLabel,
                    shortcutHint = if (canOpenRadar) "Ctrl+3" else null,
                    positioning = TooltipAnchorPosition.End,
                ) {
                    NavigationSuiteItem(
                        selected = topEntry is RadarRoute,
                        enabled = canOpenRadar,
                        onClick = { navigateToRadar(activePlace) },
                        icon = { RadarNavGlyph(color = LocalContentColor.current) },
                        label = { Text(radarLabel) },
                        modifier = Modifier.handPointer(enabled = canOpenRadar),
                    )
                }
                AdaptivePlainTooltip(
                    text = settingsLabel,
                    shortcutHint = "Ctrl+4",
                    positioning = TooltipAnchorPosition.End,
                ) {
                    NavigationSuiteItem(
                        selected = topEntry == SettingsRoute,
                        onClick = navigateToSettings,
                        icon = { Icon(Icons.Filled.Settings, contentDescription = settingsLabel) },
                        label = { Text(settingsLabel) },
                        modifier = Modifier.handPointer(),
                    )
                }
            },
        ) {
            NavDisplay(
                backStack = backStack,
                entryDecorators = listOf(rememberSaveableStateHolderNavEntryDecorator()),
                sceneStrategies = listOf(listDetailStrategy),
                onBack = {
                    val minSize = if (isMultiPane &&
                        (backStack.getOrNull(0) == LocationsRoute) &&
                        (backStack.getOrNull(1) == WeatherHomeRoute)
                    ) {
                        2
                    } else {
                        1
                    }
                    if (backStack.size > minSize) {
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
                    entry<LocationsRoute>(
                        metadata = ListDetailSceneStrategy.listPane(
                            detailPlaceholder = {
                                ForecastDetailPlaceholder()
                            },
                        ),
                    ) {
                        LocationsScreen(
                            state = uiState,
                            showBackButton = !isLocationsCoDisplayed && !showNavRail,
                            selectedPlaceId = if (isMultiPane) activePlace?.id else null,
                            searchFocusTrigger = searchFocusTrigger,
                            onSearchQueryChange = viewModel::updateSearchQuery,
                            onPreviewPlace = { place ->
                                activePlaceId = place.id
                                viewModel.openTemporaryPreview(place)
                                if (isMultiPane) {
                                    if (!backStack.contains(WeatherHomeRoute)) {
                                        backStack.add(WeatherHomeRoute)
                                    }
                                } else if ((backStack.lastOrNull() == LocationsRoute) && (backStack.size > 1)) {
                                    backStack.removeLastOrNull()
                                }
                            },
                            onSavePlace = viewModel::savePlace,
                            onSetFixedPrimary = { place ->
                                activePlaceId = place.id
                                viewModel.setFixedPrimaryPlace(place)
                                if (isMultiPane) {
                                    if (!backStack.contains(WeatherHomeRoute)) {
                                        backStack.add(WeatherHomeRoute)
                                    }
                                } else if ((backStack.lastOrNull() == LocationsRoute) && (backStack.size > 1)) {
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

                    entry<WeatherHomeRoute>(
                        metadata = ListDetailSceneStrategy.detailPane(),
                    ) {
                        val lifecycleOwner = LocalLifecycleOwner.current
                        WeatherHomeScreen(
                            state = uiState,
                            radarClient = container.radarClient,
                            tileCache = container.tileCache,
                            showLocationsButton = !showNavRail,
                            showSettingsButton = !showNavRail,
                            showRefreshButton = isFinePointer || showNavRail,
                            isRadarPaneOpen = isRadarCoDisplayed,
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

                    entry<RadarRoute>(
                        metadata = ListDetailSceneStrategy.extraPane(),
                    ) { route ->
                        RadarScreen(
                            placeName = route.placeName,
                            latitude = route.latitude,
                            longitude = route.longitude,
                            timezoneId = route.timezoneId,
                            units = uiState.settings.units,
                            radarClient = container.radarClient,
                            tileCache = container.tileCache,
                            showBackButton = !isRadarCoDisplayed,
                            isEmbeddedPane = isRadarCoDisplayed,
                            externalRefreshSignal = radarRefreshSignal,
                            onBack = dropUnlessResumed {
                                if (backStack.size > 1) backStack.removeLastOrNull()
                            },
                        )
                    }

                    entry<SettingsRoute> {
                        SettingsScreen(
                            settings = uiState.settings,
                            showBackButton = !showNavRail,
                            onToggleProvider = viewModel::toggleProvider,
                            onSetProviderWeight = viewModel::setProviderWeight,
                            onSetErrorBandMode = viewModel::setErrorBandMode,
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

@Composable
private fun ForecastDetailPlaceholder() {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.nav_weather),
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "Select a saved place or search for a city to view its ensemble forecast.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun RadarNavGlyph(color: Color) {
    Canvas(modifier = Modifier.size(22.dp)) {
        val center = Offset(size.width * 0.5f, size.height * 0.5f)
        val stroke = Stroke(width = size.minDimension * 0.085f)
        drawCircle(color = color, radius = size.minDimension * 0.42f, center = center, style = stroke)
        drawCircle(color = color.copy(alpha = 0.65f), radius = size.minDimension * 0.24f, center = center, style = stroke)
        val sweepAngle = -PI / 4.0
        val end = Offset(
            x = center.x + (cos(sweepAngle) * size.minDimension * 0.42).toFloat(),
            y = center.y + (sin(sweepAngle) * size.minDimension * 0.42).toFloat(),
        )
        drawLine(
            color = color,
            start = center,
            end = end,
            strokeWidth = size.minDimension * 0.095f,
            cap = StrokeCap.Round,
        )
        drawCircle(color = color, radius = size.minDimension * 0.08f, center = center)
    }
}
