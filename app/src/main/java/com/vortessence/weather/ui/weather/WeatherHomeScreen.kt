package com.vortessence.weather.ui.weather

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.vortessence.weather.core.model.AirQualityData
import com.vortessence.weather.core.model.CurrentWeather
import com.vortessence.weather.core.model.DailyPoint
import com.vortessence.weather.core.model.EnsembleValue
import com.vortessence.weather.core.model.ErrorBandMode
import com.vortessence.weather.core.model.HourlyPoint
import com.vortessence.weather.core.model.PollenData
import com.vortessence.weather.core.model.PollenSensitivity
import com.vortessence.weather.core.model.PollenType
import com.vortessence.weather.core.model.PressureTrend
import com.vortessence.weather.core.model.SunMoonData
import com.vortessence.weather.core.model.TimestampValue
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.core.model.UserSettings
import com.vortessence.weather.core.model.WarningSeverity
import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPanelId
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.model.WeatherSnapshot
import com.vortessence.weather.core.model.WeatherWarning
import com.vortessence.weather.data.ensemble.WeightedEnsembleCombiner
import com.vortessence.weather.R
import com.vortessence.weather.data.radar.RainViewerRadarClient
import com.vortessence.weather.data.radar.SlippyTileCache
import com.vortessence.weather.ui.adaptive.AdaptivePlainTooltip
import com.vortessence.weather.ui.adaptive.FormFactorPreviews
import com.vortessence.weather.ui.adaptive.WaitPointerIcon
import com.vortessence.weather.ui.adaptive.handPointer
import com.vortessence.weather.ui.radar.RadarPreviewCard
import com.vortessence.weather.ui.theme.WeatherTheme
import com.vortessence.weather.ui.weather.components.AirQualityCard
import com.vortessence.weather.ui.weather.components.CompactCurrentMetricsCard
import com.vortessence.weather.ui.weather.components.DailyForecastCard
import com.vortessence.weather.ui.weather.components.HourlyEnsembleGraphCard
import com.vortessence.weather.ui.weather.components.PollenAllergySheet
import com.vortessence.weather.ui.weather.components.PollenCard
import com.vortessence.weather.ui.weather.components.StylizedWeatherBackground
import com.vortessence.weather.ui.weather.components.SunMoonCard
import com.vortessence.weather.ui.weather.components.TimeFormatHelper
import com.vortessence.weather.ui.weather.components.WarningsDetailSheet
import com.vortessence.weather.ui.weather.components.WeatherConditionGlyph
import com.vortessence.weather.ui.weather.components.WeatherWarningsBanner
import com.vortessence.weather.ui.weather.components.skyPaletteFor
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.time.Duration.Companion.minutes

private val TopReadabilityScrimBrush = Brush.verticalGradient(
    listOf(Color.Black.copy(alpha = 0.22f), Color.Transparent),
)

@Composable
fun WeatherHomeScreen(
    state: WeatherAppUiState,
    radarClient: RainViewerRadarClient? = null,
    tileCache: SlippyTileCache? = null,
    onLoadPlace: (WeatherPlace, Boolean) -> Unit,
    onRefreshPlace: (WeatherPlace) -> Unit,
    onSavePlace: (WeatherPlace) -> Unit,
    onSetFixedHome: (WeatherPlace) -> Unit,
    onClearPreview: () -> Unit,
    onConsumeRequestedPlace: () -> Unit,
    onPermissionResult: (Boolean) -> Unit,
    onUpdatePollenSensitivities: ((Map<PollenType, PollenSensitivity>) -> Map<PollenType, PollenSensitivity>) -> Unit = {},
    onOpenLocations: () -> Unit,
    onOpenRadar: (WeatherPlace?) -> Unit,
    onOpenSettings: () -> Unit,
    showRefreshButton: Boolean = false,
    onDisplayedPlaceChanged: (WeatherPlace?) -> Unit = {},
) {
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = onPermissionResult,
    )

    val previewPlace = state.previewPlace
    val homePlaces = state.activeHomePlaces

    // Determine currently displayed place for dynamic sky background
    val pagerState = rememberPagerState(initialPage = 0) { homePlaces.size.coerceAtLeast(1) }

    // Scroll pager when user selects a saved place or saves/pins a new place
    LaunchedEffect(state.requestedPlaceId, homePlaces) {
        val targetId = state.requestedPlaceId ?: return@LaunchedEffect
        val targetIndex = homePlaces.indexOfFirst { it.id == targetId }
        if (targetIndex >= 0) {
            pagerState.scrollToPage(targetIndex)
            onConsumeRequestedPlace()
        }
    }

    val displayedPlace: WeatherPlace? = previewPlace ?: homePlaces.getOrNull(
        pagerState.currentPage.coerceIn(0, (homePlaces.size - 1).coerceAtLeast(0)),
    )

    // Notify container of active place without overwriting restored state during initial load
    // or transient frames while jumping programmatically to requestedPlaceId.
    LaunchedEffect(displayedPlace?.id, displayedPlace?.latitude, displayedPlace?.longitude, state.requestedPlaceId) {
        if (state.requestedPlaceId != null) return@LaunchedEffect
        val place = displayedPlace ?: return@LaunchedEffect
        onDisplayedPlaceChanged(place)
    }

    val isDisplayedPlaceMissing = (displayedPlace != null) &&
        (state.weatherByPlaceId[displayedPlace.id] == null)

    // Ensure displayed page loads when user swipes between saved places or its state is invalidated
    LaunchedEffect(displayedPlace?.id, state.requestedPlaceId, isDisplayedPlaceMissing) {
        if (state.requestedPlaceId != null) return@LaunchedEffect
        val place = displayedPlace ?: return@LaunchedEffect
        if (isDisplayedPlaceMissing) {
            onLoadPlace(place, false)
        }
    }

    val displayedWeatherState = displayedPlace?.let { state.weatherByPlaceId[it.id] }
    val displayedSnapshot = (displayedWeatherState as? PlaceWeatherState.Loaded)?.snapshot
    val isDisplayedRefreshing = (displayedWeatherState as? PlaceWeatherState.Loaded)?.isRefreshing == true
    val skyCondition = displayedSnapshot?.current?.condition ?: WeatherCondition.PARTLY_CLOUDY
    val skyIsDay = displayedSnapshot?.current?.isDay ?: true
    val skyPalette = remember(skyCondition, skyIsDay) { skyPaletteFor(skyCondition, skyIsDay) }

    Box(
        modifier = Modifier.fillMaxSize(),
    ) {
        StylizedWeatherBackground(
            condition = skyCondition,
            isDay = skyIsDay,
            reducedMotion = state.settings.reducedMotion,
        )

        // Seamless soft top readability gradient (no hard seam)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(120.dp)
                .background(TopReadabilityScrimBrush),
        )

        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets.safeDrawing,
            topBar = {
                WeatherTopOverlayBar(
                    place = displayedPlace,
                    isPreview = previewPlace != null,
                    pageCount = if (previewPlace == null) homePlaces.size else 0,
                    currentPage = pagerState.currentPage,
                    contentColor = skyPalette.onSkyPrimary,
                    showRefreshButton = showRefreshButton && (displayedPlace != null),
                    isRefreshing = isDisplayedRefreshing,
                    onClosePreview = onClearPreview,
                    onRefresh = { displayedPlace?.let(onRefreshPlace) },
                    onOpenLocations = onOpenLocations,
                    onOpenSettings = onOpenSettings,
                )
            },
        ) { innerPadding ->
            when {
                previewPlace != null -> {
                    key(previewPlace.id) {
                        WeatherPlacePage(
                            place = previewPlace,
                            weatherState = state.weatherByPlaceId[previewPlace.id] ?: PlaceWeatherState.Loading,
                            units = state.settings.units,
                            errorBandMode = state.settings.errorBandMode,
                            pollenSensitivities = state.settings.pollenSensitivities,
                            panelOrder = state.settings.normalizedPanelOrder,
                            hiddenPanels = state.settings.hiddenPanels,
                            radarClient = radarClient,
                            tileCache = tileCache,
                            isPreview = true,
                            skyCardColor = skyPalette.cardScrim,
                            skyContentColor = skyPalette.onSkyPrimary,
                            skySecondaryColor = skyPalette.onSkySecondary,
                            innerPadding = innerPadding,
                            onRefresh = { onRefreshPlace(previewPlace) },
                            onSavePreview = { onSavePlace(previewPlace) },
                            onPinPreviewAsHome = { onSetFixedHome(previewPlace) },
                            onUpdatePollenSensitivities = onUpdatePollenSensitivities,
                            onOpenRadar = { onOpenRadar(previewPlace) },
                        )
                    }
                }

                homePlaces.isEmpty() -> {
                    EmptyOnboardingView(
                        innerPadding = innerPadding,
                        isResolvingLocation = state.isResolvingLocation,
                        statusMessage = state.locationMessage,
                        cardColor = skyPalette.cardScrim,
                        contentColor = skyPalette.onSkyPrimary,
                        secondaryColor = skyPalette.onSkySecondary,
                        onSearchFixedPlace = onOpenLocations,
                        onUseCurrentLocation = {
                            permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                        },
                    )
                }

                else -> {
                    HorizontalPager(
                        state = pagerState,
                        key = { index -> homePlaces.getOrNull(index)?.id ?: index },
                        modifier = Modifier.fillMaxSize(),
                    ) { pageIndex ->
                        val place = homePlaces.getOrNull(pageIndex) ?: return@HorizontalPager
                        WeatherPlacePage(
                            place = place,
                            weatherState = state.weatherByPlaceId[place.id] ?: PlaceWeatherState.Loading,
                            units = state.settings.units,
                            errorBandMode = state.settings.errorBandMode,
                            pollenSensitivities = state.settings.pollenSensitivities,
                            panelOrder = state.settings.normalizedPanelOrder,
                            hiddenPanels = state.settings.hiddenPanels,
                            radarClient = radarClient,
                            tileCache = tileCache,
                            isPreview = false,
                            skyCardColor = skyPalette.cardScrim,
                            skyContentColor = skyPalette.onSkyPrimary,
                            skySecondaryColor = skyPalette.onSkySecondary,
                            innerPadding = innerPadding,
                            onRefresh = { onRefreshPlace(place) },
                            onSavePreview = {},
                            onPinPreviewAsHome = {},
                            onUpdatePollenSensitivities = onUpdatePollenSensitivities,
                            onOpenRadar = { onOpenRadar(place) },
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun WeatherTopOverlayBar(
    place: WeatherPlace?,
    isPreview: Boolean,
    pageCount: Int,
    currentPage: Int,
    contentColor: Color,
    showRefreshButton: Boolean,
    isRefreshing: Boolean,
    onClosePreview: () -> Unit,
    onRefresh: () -> Unit,
    onOpenLocations: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val closePreviewLabel = stringResource(R.string.action_close_preview)
    val searchLocationsLabel = stringResource(R.string.action_search_locations)
    val refreshLabel = stringResource(R.string.action_refresh)
    val settingsLabel = stringResource(R.string.nav_settings)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            isPreview -> {
                AdaptivePlainTooltip(
                    text = closePreviewLabel,
                    shortcutHint = "Esc",
                    positioning = TooltipAnchorPosition.Below,
                ) {
                    IconButton(
                        onClick = onClosePreview,
                        modifier = Modifier.handPointer(),
                    ) {
                        Icon(Icons.Filled.Close, contentDescription = closePreviewLabel, tint = contentColor)
                    }
                }
            }
            else -> {
                AdaptivePlainTooltip(
                    text = searchLocationsLabel,
                    shortcutHint = "Ctrl+F",
                    positioning = TooltipAnchorPosition.Below,
                ) {
                    IconButton(
                        onClick = onOpenLocations,
                        modifier = Modifier.handPointer(),
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = searchLocationsLabel, tint = contentColor)
                    }
                }
            }
        }
        if (showRefreshButton) {
            Spacer(modifier = Modifier.size(48.dp))
        }

        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (place?.isCurrentLocation == true) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = "Current location",
                        tint = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                } else if (place?.isFixedPrimary == true) {
                    Icon(
                        imageVector = Icons.Filled.Place,
                        contentDescription = "Pinned location",
                        tint = contentColor,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = place?.name ?: "Weather",
                    style = MaterialTheme.typography.titleLarge,
                    color = contentColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (pageCount > 1) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(pageCount) { idx ->
                        Box(
                            modifier = Modifier
                                .size(if (idx == currentPage) 7.dp else 5.dp)
                                .clip(CircleShape)
                                .background(
                                    if (idx == currentPage) contentColor else contentColor.copy(alpha = 0.4f),
                                ),
                        )
                    }
                }
            }
        }

        if (showRefreshButton) {
            AdaptivePlainTooltip(
                text = refreshLabel,
                shortcutHint = "Ctrl+R",
                positioning = TooltipAnchorPosition.Below,
            ) {
                IconButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                    modifier = Modifier.pointerHoverIcon(
                        if (isRefreshing) WaitPointerIcon else PointerIcon.Hand,
                    ),
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = refreshLabel, tint = contentColor)
                }
            }
        }

        AdaptivePlainTooltip(
            text = settingsLabel,
            shortcutHint = "Ctrl+4",
            positioning = TooltipAnchorPosition.Below,
        ) {
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier.handPointer(),
            ) {
                Icon(Icons.Filled.Settings, contentDescription = settingsLabel, tint = contentColor)
            }
        }
    }
}

@Composable
private fun WeatherPlacePage(
    place: WeatherPlace,
    weatherState: PlaceWeatherState,
    units: UnitPreferences,
    errorBandMode: ErrorBandMode,
    pollenSensitivities: Map<PollenType, PollenSensitivity>,
    panelOrder: List<WeatherPanelId> = UserSettings.DEFAULT_PANEL_ORDER,
    hiddenPanels: Set<WeatherPanelId> = emptySet(),
    radarClient: RainViewerRadarClient?,
    tileCache: SlippyTileCache?,
    isPreview: Boolean,
    skyCardColor: Color,
    skyContentColor: Color,
    skySecondaryColor: Color,
    innerPadding: PaddingValues,
    onRefresh: () -> Unit,
    onSavePreview: () -> Unit,
    onPinPreviewAsHome: () -> Unit,
    onUpdatePollenSensitivities: ((Map<PollenType, PollenSensitivity>) -> Map<PollenType, PollenSensitivity>) -> Unit,
    onOpenRadar: () -> Unit,
) {
    var showWarningsSheet by rememberSaveable { mutableStateOf(value = false) }
    var showPollenAllergySheet by rememberSaveable { mutableStateOf(value = false) }
    val pullRefreshState = rememberPullToRefreshState()

    val layoutDirection = LocalLayoutDirection.current
    val startInset = innerPadding.calculateStartPadding(layoutDirection)
    val endInset = innerPadding.calculateEndPadding(layoutDirection)
    val bottomInset = innerPadding.calculateBottomPadding()
    val isRefreshing = (weatherState as? PlaceWeatherState.Loaded)?.isRefreshing == true

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = pullRefreshState,
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = pullRefreshState,
                isRefreshing = isRefreshing,
                modifier = Modifier.align(Alignment.TopCenter),
            )
        },
        modifier = Modifier
            .fillMaxSize()
            .padding(top = innerPadding.calculateTopPadding())
            .consumeWindowInsets(innerPadding),
    ) {
        when (weatherState) {
            PlaceWeatherState.Loading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = startInset, end = endInset, bottom = bottomInset),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        CircularProgressIndicator(color = skyContentColor)
                        Text(
                            text = "Fetching ensemble forecast for ${place.name}…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = skyContentColor,
                        )
                    }
                }
            }

            is PlaceWeatherState.Error -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = startInset, end = endInset, bottom = bottomInset)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Card(
                        modifier = Modifier.widthIn(max = 440.dp),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(containerColor = skyCardColor),
                    ) {
                        Column(
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text(
                                text = weatherState.message,
                                style = MaterialTheme.typography.bodyLarge,
                                color = skyContentColor,
                                textAlign = TextAlign.Center,
                            )
                            FilledTonalButton(onClick = onRefresh) {
                                Icon(Icons.Filled.Refresh, contentDescription = null)
                                Text("Retry", modifier = Modifier.padding(start = 8.dp))
                            }
                        }
                    }
                }
            }

            is PlaceWeatherState.Loaded -> {
                val snapshot = weatherState.snapshot
                val context = LocalContext.current
                val locale = LocalLocale.current.platformLocale
                val use24Hour = remember(context, units.timeFormat) {
                    TimeFormatHelper.is24Hour(context, units.timeFormat)
                }

                // Single lifecycle-aware minute clock per page (suspends automatically in background)
                val lifecycleOwner = LocalLifecycleOwner.current
                var liveNowEpochSec by remember(snapshot.fetchedAtEpochSec) {
                    mutableLongStateOf(maxOf(Instant.now().epochSecond, snapshot.fetchedAtEpochSec))
                }
                LaunchedEffect(snapshot.fetchedAtEpochSec, lifecycleOwner) {
                    lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        liveNowEpochSec = maxOf(Instant.now().epochSecond, snapshot.fetchedAtEpochSec)
                        while (true) {
                            delay(1.minutes)
                            liveNowEpochSec = maxOf(Instant.now().epochSecond, snapshot.fetchedAtEpochSec)
                        }
                    }
                }

                val todayIso = remember(snapshot.fetchedAtEpochSec, snapshot.timezoneId) {
                    val zone = runCatching { ZoneId.of(snapshot.timezoneId) }.getOrDefault(ZoneId.of("UTC"))
                    Instant.ofEpochSecond(snapshot.fetchedAtEpochSec).atZone(zone).toLocalDate().toString()
                }
                val todayIdx = remember(snapshot.daily, todayIso) {
                    snapshot.daily.indexOfFirst { it.localDateIso == todayIso }.takeIf { it >= 0 } ?: 0
                }
                val visibleDaily = remember(snapshot.daily, todayIso) {
                    snapshot.daily
                        .filter { it.localDateIso >= todayIso }
                        .ifEmpty { snapshot.daily }
                        .take(WeightedEnsembleCombiner.MAX_DAILY_FORECAST_DAYS)
                }
                val providersFooterText = remember(snapshot.activeProviders) {
                    "Data sources: " + snapshot.activeProviders.joinToString(" • ") { it.displayName }
                }

                val visiblePanels = remember(panelOrder, hiddenPanels) {
                    UserSettings.normalizePanelOrder(panelOrder).filterNot { it in hiddenPanels }
                }
                val showWarningsPanel = WeatherPanelId.WARNINGS in visiblePanels
                val showPollenPanel = WeatherPanelId.POLLEN in visiblePanels

                LaunchedEffect(showWarningsPanel) {
                    if (!showWarningsPanel) showWarningsSheet = false
                }
                LaunchedEffect(showPollenPanel) {
                    if (!showPollenPanel) showPollenAllergySheet = false
                }

                if (showWarningsSheet && showWarningsPanel && snapshot.warnings.isNotEmpty()) {
                    WarningsDetailSheet(
                        warnings = snapshot.warnings,
                        timezoneId = snapshot.timezoneId,
                        units = units,
                        onDismiss = { showWarningsSheet = false },
                    )
                }

                if (showPollenAllergySheet && showPollenPanel) {
                    PollenAllergySheet(
                        sensitivities = pollenSensitivities,
                        onUpdateSensitivities = onUpdatePollenSensitivities,
                        onDismiss = { showPollenAllergySheet = false },
                    )
                }

                val gridState = rememberLazyStaggeredGridState()
                val density = LocalDensity.current
                val fadeHeightPx = with(density) { 24.dp.toPx() }
                // Keep as State (read ONLY in graphicsLayer & drawWithCache) so scrolling triggers
                // zero recompositions and avoids allocating an offscreen GPU layer when at top.
                val isScrolledState = remember {
                    derivedStateOf {
                        (gridState.firstVisibleItemIndex > 0) || (gridState.firstVisibleItemScrollOffset > 0)
                    }
                }
                val topFadeFractionState = remember(fadeHeightPx) {
                    derivedStateOf {
                        when {
                            gridState.firstVisibleItemIndex > 0 -> 1f
                            fadeHeightPx <= 0f -> 0f
                            else -> (gridState.firstVisibleItemScrollOffset / fadeHeightPx).coerceIn(0f, 1f)
                        }
                    }
                }

                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    LazyVerticalStaggeredGrid(
                        state = gridState,
                        columns = StaggeredGridCells.Adaptive(minSize = 360.dp),
                        modifier = Modifier
                            .widthIn(max = 1360.dp)
                            .fillMaxSize()
                            .graphicsLayer {
                                compositingStrategy = if (isScrolledState.value) {
                                    CompositingStrategy.Offscreen
                                } else {
                                    CompositingStrategy.Auto
                                }
                            }
                            .drawWithCache {
                                val fullStop = if (size.height > 1f) {
                                    (fadeHeightPx / size.height).coerceIn(0.001f, 0.25f)
                                } else {
                                    0.001f
                                }
                                val fullFadeBrush = Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    fullStop to Color.Black,
                                    1f to Color.Black,
                                )
                                onDrawWithContent {
                                    drawContent()
                                    val frac = topFadeFractionState.value
                                    if ((frac > 0.01f) && (size.height > 1f)) {
                                        val brush = if (frac >= 0.999f) {
                                            fullFadeBrush
                                        } else {
                                            val stop = ((fadeHeightPx * frac) / size.height).coerceIn(0.001f, 0.25f)
                                            Brush.verticalGradient(
                                                0f to Color.Transparent,
                                                stop to Color.Black,
                                                1f to Color.Black,
                                            )
                                        }
                                        drawRect(brush = brush, blendMode = BlendMode.DstIn)
                                    }
                                }
                            },
                        contentPadding = PaddingValues(
                            start = startInset + 16.dp,
                            end = endInset + 16.dp,
                            top = 8.dp,
                            bottom = bottomInset + 28.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalItemSpacing = 14.dp,
                    ) {
                        // Temporary Preview Action Banner
                        if (isPreview) {
                            item(
                                key = "preview_bar",
                                contentType = "preview_bar",
                                span = StaggeredGridItemSpan.FullLine,
                            ) {
                                Surface(
                                    shape = MaterialTheme.shapes.large,
                                    color = MaterialTheme.colorScheme.secondaryContainer,
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                    ) {
                                        Text(
                                            text = "Temporary preview",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            TextButton(
                                                onClick = onSavePreview,
                                                modifier = Modifier.handPointer(),
                                            ) {
                                                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Text("Save", modifier = Modifier.padding(start = 4.dp))
                                            }
                                            FilledTonalButton(
                                                onClick = onPinPreviewAsHome,
                                                modifier = Modifier.handPointer(),
                                            ) {
                                                Text("Pin Home")
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Hero Current Weather Section
                        item(
                            key = "hero",
                            contentType = "hero",
                            span = StaggeredGridItemSpan.FullLine,
                        ) {
                            HeroWeatherSection(
                                place = place,
                                snapshot = snapshot,
                                today = snapshot.daily.getOrNull(todayIdx),
                                units = units,
                                errorBandMode = errorBandMode,
                                warningNote = weatherState.warningNote,
                                contentColor = skyContentColor,
                                secondaryColor = skySecondaryColor,
                                use24Hour = use24Hour,
                                locale = locale,
                                liveNowEpochSec = liveNowEpochSec,
                            )
                        }

                        // User-ordered, toggleable forecast panels
                        for (panel in visiblePanels) {
                            when (panel) {
                                WeatherPanelId.WARNINGS -> {
                                    if (snapshot.warnings.isNotEmpty()) {
                                        item(
                                            key = "warnings",
                                            contentType = "warnings",
                                            span = StaggeredGridItemSpan.FullLine,
                                        ) {
                                            WeatherWarningsBanner(
                                                warnings = snapshot.warnings,
                                                onClick = { showWarningsSheet = true },
                                            )
                                        }
                                    }
                                }

                                WeatherPanelId.CORE_METRICS -> {
                                    item(
                                        key = "core_metrics",
                                        contentType = "core_metrics",
                                        span = StaggeredGridItemSpan.FullLine,
                                    ) {
                                        CompactCurrentMetricsCard(
                                            current = snapshot.current,
                                            units = units,
                                            cardColor = skyCardColor,
                                            contentColor = skyContentColor,
                                            secondaryContentColor = skySecondaryColor,
                                        )
                                    }
                                }

                                WeatherPanelId.HOURLY -> {
                                    item(key = "hourly", contentType = "hourly") {
                                        HourlyEnsembleGraphCard(
                                            hourly = snapshot.hourly,
                                            nowEpochSec = snapshot.fetchedAtEpochSec,
                                            timezoneId = snapshot.timezoneId,
                                            units = units,
                                            cardColor = skyCardColor,
                                            contentColor = skyContentColor,
                                            secondaryContentColor = skySecondaryColor,
                                            current = snapshot.current,
                                            errorBandMode = errorBandMode,
                                            use24HourOverride = use24Hour,
                                            localeOverride = locale,
                                        )
                                    }
                                }

                                WeatherPanelId.DAILY -> {
                                    item(key = "daily", contentType = "daily") {
                                        DailyForecastCard(
                                            daily = visibleDaily,
                                            todayDateIso = todayIso,
                                            units = units,
                                            cardColor = skyCardColor,
                                            contentColor = skyContentColor,
                                            secondaryContentColor = skySecondaryColor,
                                            errorBandMode = errorBandMode,
                                            localeOverride = locale,
                                        )
                                    }
                                }

                                WeatherPanelId.RADAR -> {
                                    item(key = "radar_entry", contentType = "radar_entry") {
                                        RadarPreviewCard(
                                            latitude = place.latitude,
                                            longitude = place.longitude,
                                            timezoneId = snapshot.timezoneId,
                                            units = units,
                                            radarClient = radarClient,
                                            tileCache = tileCache,
                                            cardColor = skyCardColor,
                                            contentColor = skyContentColor,
                                            refreshKey = snapshot.fetchedAtEpochSec,
                                            onClick = onOpenRadar,
                                            use24HourOverride = use24Hour,
                                            localeOverride = locale,
                                        )
                                    }
                                }

                                WeatherPanelId.AIR_QUALITY -> {
                                    snapshot.airQuality?.let { aqi ->
                                        item(key = "aqi", contentType = "aqi") {
                                            AirQualityCard(
                                                airQuality = aqi,
                                                nowEpochSec = snapshot.fetchedAtEpochSec,
                                                timezoneId = snapshot.timezoneId,
                                                units = units,
                                                cardColor = skyCardColor,
                                                contentColor = skyContentColor,
                                                secondaryContentColor = skySecondaryColor,
                                                use24HourOverride = use24Hour,
                                                localeOverride = locale,
                                            )
                                        }
                                    }
                                }

                                WeatherPanelId.POLLEN -> {
                                    snapshot.pollen?.let { pollen ->
                                        item(key = "pollen", contentType = "pollen") {
                                            PollenCard(
                                                pollen = pollen,
                                                nowEpochSec = snapshot.fetchedAtEpochSec,
                                                timezoneId = snapshot.timezoneId,
                                                units = units,
                                                pollenSensitivities = pollenSensitivities,
                                                onEditAllergies = { showPollenAllergySheet = true },
                                                cardColor = skyCardColor,
                                                contentColor = skyContentColor,
                                                secondaryContentColor = skySecondaryColor,
                                                todayDateIsoOverride = todayIso,
                                                use24HourOverride = use24Hour,
                                                localeOverride = locale,
                                            )
                                        }
                                    }
                                }

                                WeatherPanelId.SUN_MOON -> {
                                    snapshot.sunMoon?.let { sunMoon ->
                                        item(key = "sun_moon", contentType = "sun_moon") {
                                            SunMoonCard(
                                                sunMoon = sunMoon,
                                                latitude = place.latitude,
                                                longitude = place.longitude,
                                                nowEpochSec = snapshot.fetchedAtEpochSec,
                                                timezoneId = snapshot.timezoneId,
                                                units = units,
                                                cardColor = skyCardColor,
                                                contentColor = skyContentColor,
                                                secondaryContentColor = skySecondaryColor,
                                                tomorrowDaily = snapshot.daily.getOrNull(todayIdx + 1),
                                                dayAfterTomorrowDaily = snapshot.daily.getOrNull(todayIdx + 2),
                                                use24HourOverride = use24Hour,
                                                localeOverride = locale,
                                                liveNowEpochSecOverride = liveNowEpochSec,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Attribution & Active Ensemble Footer
                        item(
                            key = "attribution",
                            contentType = "attribution",
                            span = StaggeredGridItemSpan.FullLine,
                        ) {
                            Text(
                                text = providersFooterText,
                                style = MaterialTheme.typography.labelSmall,
                                color = skySecondaryColor.copy(alpha = 0.85f),
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroWeatherSection(
    place: WeatherPlace,
    snapshot: WeatherSnapshot,
    units: UnitPreferences,
    errorBandMode: ErrorBandMode,
    warningNote: String?,
    contentColor: Color,
    secondaryColor: Color,
    use24Hour: Boolean,
    locale: Locale,
    liveNowEpochSec: Long,
    today: DailyPoint? = snapshot.daily.firstOrNull(),
) {
    val current = snapshot.current
    val updatedLabel = remember(snapshot.fetchedAtEpochSec, liveNowEpochSec, use24Hour, locale) {
        TimeFormatHelper.formatLastUpdated(
            fetchedAtEpochSec = snapshot.fetchedAtEpochSec,
            nowEpochSec = liveNowEpochSec,
            use24Hour = use24Hour,
            locale = locale,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (place.subtitle.isNotBlank()) {
            Text(
                text = place.subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = secondaryColor,
            )
            Spacer(modifier = Modifier.height(6.dp))
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            WeatherConditionGlyph(
                condition = current.condition,
                isDay = current.isDay,
                size = 56.dp,
            )
            Text(
                text = UnitFormatter.formatTemperature(
                    current.temperatureC.weightedMean,
                    units.temperature,
                    locale = locale,
                ),
                style = MaterialTheme.typography.displayLarge,
                color = contentColor,
            )
        }

        Text(
            text = current.condition.label,
            style = MaterialTheme.typography.titleLarge,
            color = contentColor,
        )

        Spacer(modifier = Modifier.height(6.dp))

        val feelsText = "Feels like ${
            UnitFormatter.formatTemperature(
                current.apparentTemperatureC.weightedMean,
                units.temperature,
                locale = locale,
            )
        }"
        val hiLoText = today?.let {
            val hi = UnitFormatter.formatTemperature(it.temperatureMaxC.weightedMean, units.temperature, locale = locale)
            val lo = UnitFormatter.formatTemperature(it.temperatureMinC.weightedMean, units.temperature, locale = locale)
            "H: $hi  •  L: $lo"
        }
        Text(
            text = listOfNotNull(feelsText, hiLoText).joinToString("   |   "),
            style = MaterialTheme.typography.bodyLarge,
            color = secondaryColor,
            fontWeight = FontWeight.Medium,
        )

        if (current.temperatureC.hasSpread) {
            Spacer(modifier = Modifier.height(4.dp))
            val lowT = UnitFormatter.formatTemperature(
                current.temperatureC.bandLower(errorBandMode),
                units.temperature,
                decimals = 1,
                locale = locale,
            )
            val highT = UnitFormatter.formatTemperature(
                current.temperatureC.bandUpper(errorBandMode),
                units.temperature,
                decimals = 1,
                locale = locale,
            )
            val spreadText = when (errorBandMode) {
                ErrorBandMode.MIN_MAX ->
                    "Ensemble spread across ${current.temperatureC.byProvider.size} providers: $lowT – $highT"
                ErrorBandMode.STANDARD_DEVIATION ->
                    "Ensemble spread (±1σ) across ${current.temperatureC.byProvider.size} providers: $lowT – $highT"
            }
            Text(
                text = spreadText,
                style = MaterialTheme.typography.labelMedium,
                color = secondaryColor.copy(alpha = 0.9f),
            )
        }

        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = updatedLabel,
            style = MaterialTheme.typography.labelSmall,
            color = secondaryColor.copy(alpha = 0.82f),
        )

        if (warningNote != null) {
            Spacer(modifier = Modifier.height(6.dp))
            Surface(
                shape = MaterialTheme.shapes.small,
                color = Color.Black.copy(alpha = 0.24f),
            ) {
                Text(
                    text = warningNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = secondaryColor,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }
        }
    }
}

@Composable
private fun EmptyOnboardingView(
    innerPadding: PaddingValues,
    isResolvingLocation: Boolean,
    statusMessage: String?,
    cardColor: Color,
    contentColor: Color,
    secondaryColor: Color,
    onSearchFixedPlace: () -> Unit,
    onUseCurrentLocation: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier.widthIn(max = 440.dp),
            shape = MaterialTheme.shapes.extraLarge,
            colors = CardDefaults.cardColors(containerColor = cardColor),
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                WeatherConditionGlyph(
                    condition = WeatherCondition.PARTLY_CLOUDY,
                    isDay = true,
                    size = 64.dp,
                )
                Text(
                    text = "Welcome to Weather",
                    style = MaterialTheme.typography.headlineMedium,
                    color = contentColor,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "Free, open-source multi-provider weather. Pick a fixed city with zero permissions, or enable your current location.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = secondaryColor,
                    textAlign = TextAlign.Center,
                )
                statusMessage?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.labelMedium,
                        color = contentColor,
                        textAlign = TextAlign.Center,
                    )
                }
                Button(
                    onClick = onSearchFixedPlace,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null)
                    Text("Search & Pin Fixed Place", modifier = Modifier.padding(start = 8.dp))
                }
                OutlinedButton(
                    onClick = onUseCurrentLocation,
                    enabled = !isResolvingLocation,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (isResolvingLocation) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = contentColor,
                        )
                    } else {
                        Icon(Icons.Filled.LocationOn, contentDescription = null, tint = contentColor)
                    }
                    Text(
                        text = if (isResolvingLocation) "Locating…" else "Use Current Location",
                        color = contentColor,
                        modifier = Modifier.padding(start = 8.dp),
                    )
                }
            }
        }
    }
}

@Preview(name = "Berlin Ensemble", widthDp = 412, heightDp = 1520)
@FormFactorPreviews
@Composable
private fun WeatherHomeScreenPreview() {
    val now = 1781524800L // 2026-06-15 12:00 UTC
    val place = WeatherPlace(
        id = "berlin",
        name = "Berlin",
        adminRegion = "Berlin",
        country = "Germany",
        countryCode = "DE",
        latitude = 52.52,
        longitude = 13.405,
        timezoneId = "Europe/Berlin",
        isFixedPrimary = true,
    )
    fun ev(dwd: Double, ecmwf: Double): EnsembleValue = EnsembleValue(
        weightedMean = (dwd * 1.5 + ecmwf) / 2.5,
        min = minOf(dwd, ecmwf),
        max = maxOf(dwd, ecmwf),
        byProvider = mapOf(
            WeatherProviderId.BRIGHT_SKY_DWD to dwd,
            WeatherProviderId.OPEN_METEO_ECMWF to ecmwf,
        ),
    )

    val hourly = List(24) { h ->
        val tBase = 17.0 + kotlin.math.sin((h - 4) / 3.8) * 5.0
        val uvBase = when {
            h in 0..9 -> 6.4 * (1.0 - h / 9.0)
            h in 19..23 -> 6.4 * ((h - 18) / 6.0)
            else -> 0.0
        }
        HourlyPoint(
            epochSec = now + h * 3600L,
            condition = if (h in 5..8) WeatherCondition.SLIGHT_RAIN else WeatherCondition.PARTLY_CLOUDY,
            isDay = h !in 10..18,
            temperatureC = ev(tBase + 0.6, tBase - 0.8),
            apparentTemperatureC = ev(tBase - 0.3, tBase - 1.2),
            precipitationProbabilityPercent = ev(if (h in 5..8) 65.0 else 10.0, if (h in 5..8) 45.0 else 5.0),
            precipitationMm = ev(if (h in 5..8) 1.4 else 0.0, if (h in 5..8) 0.7 else 0.0),
            windSpeedKmh = ev(18.0 + (h % 6), 15.0 + (h % 5)),
            windGustKmh = ev(32.0 + (h % 8), 28.0 + (h % 6)),
            windDirectionDeg = 250.0,
            surfacePressureHpa = ev(1014.0 - h * 0.2, 1015.0 - h * 0.15),
            uvIndex = ev(uvBase, (uvBase * 0.94)),
        )
    }
    val daily = List(7) { d ->
        DailyPoint(
            localDateIso = "2026-06-${15 + d}",
            epochSec = now + d * 86_400L,
            condition = if (d == 2) WeatherCondition.MODERATE_RAIN else WeatherCondition.PARTLY_CLOUDY,
            temperatureMinC = ev(11.0 + (d % 3), 10.0 + (d % 3)),
            temperatureMaxC = ev(22.0 + (d % 4), 20.5 + (d % 4)),
            precipitationProbabilityMaxPercent = ev(if (d == 2) 80.0 else 20.0, if (d == 2) 65.0 else 15.0),
            precipitationSumMm = ev(if (d == 2) 6.5 else 0.4, if (d == 2) 4.0 else 0.2),
            windSpeedMaxKmh = ev(24.0, 21.0),
        )
    }
    val snapshot = WeatherSnapshot(
        placeId = place.id,
        timezoneId = "Europe/Berlin",
        utcOffsetSeconds = 7200,
        fetchedAtEpochSec = now,
        activeProviders = listOf(WeatherProviderId.BRIGHT_SKY_DWD, WeatherProviderId.OPEN_METEO_ECMWF),
        current = CurrentWeather(
            epochSec = now,
            condition = WeatherCondition.PARTLY_CLOUDY,
            isDay = true,
            temperatureC = ev(21.4, 20.1),
            apparentTemperatureC = ev(20.6, 19.4),
            relativeHumidityPercent = ev(54.0, 58.0),
            dewPointC = ev(11.6, 11.4),
            windSpeedKmh = ev(19.0, 16.0),
            windGustKmh = ev(34.0, 30.0),
            windDirectionDeg = 255.0,
            surfacePressureHpa = ev(1013.8, 1014.6),
            pressureTrend = PressureTrend.FALLING,
            visibilityMeters = ev(16_000.0, 14_000.0),
            uvIndex = ev(6.4, 6.0),
        ),
        hourly = hourly,
        daily = daily,
        airQuality = AirQualityData(
            fetchedAtEpochSec = now,
            europeanAqi = 28,
            usAqi = 34,
            pm25 = 7.4,
            pm10 = 14.2,
            ozone = 68.0,
            nitrogenDioxide = 18.0,
            hourlyEuropeanAqi = List(24) { h ->
                TimestampValue(epochSec = now + h * 3600L, value = 24.0 + (h % 7) * 5.0)
            },
        ),
        pollen = PollenData(
            fetchedAtEpochSec = now,
            birch = 12.0,
            grass = 64.0,
            mugwort = 4.0,
        ),
        sunMoon = SunMoonData(
            sunriseEpochSec = now - 25_000L,
            sunsetEpochSec = now + 26_000L,
            solarNoonEpochSec = now + 500L,
            daylightDurationSec = 59_100L,
            daylightDeltaFromYesterdaySec = 68L,
            morningGoldenHourEndEpochSec = now - 21_500L,
            eveningGoldenHourStartEpochSec = now + 22_400L,
            civilDuskEpochSec = now + 29_000L,
            astronomicalDuskEpochSec = now + 35_000L,
            moonPhaseFraction = 0.32,
            moonIlluminationPercent = 71.0,
            moonPhaseName = "Waxing Gibbous",
            moonriseEpochSec = now + 14_400L,
            moonsetEpochSec = now - 32_000L,
            nextMajorMoonPhaseName = "Full Moon",
            nextMajorMoonPhaseEpochSec = now + 5 * 86_400L,
        ),
        warnings = listOf(
            WeatherWarning(
                id = "dwd-1",
                title = "Wind Gusts",
                headline = "Official warning of strong gusts up to 60 km/h",
                description = "Expect gusty southwest winds through evening.",
                severity = WarningSeverity.MODERATE,
                issuer = "Deutscher Wetterdienst",
            ),
        ),
    )

    WeatherTheme(reducedMotion = true) {
        WeatherHomeScreen(
            state = WeatherAppUiState(
                savedPlaces = listOf(place),
                weatherByPlaceId = mapOf(place.id to PlaceWeatherState.Loaded(snapshot)),
            ),
            onLoadPlace = { _, _ -> },
            onRefreshPlace = {},
            onSavePlace = {},
            onSetFixedHome = {},
            onClearPreview = {},
            onConsumeRequestedPlace = {},
            onPermissionResult = {},
            onOpenLocations = {},
            onOpenRadar = {},
            onOpenSettings = {},
        )
    }
}
