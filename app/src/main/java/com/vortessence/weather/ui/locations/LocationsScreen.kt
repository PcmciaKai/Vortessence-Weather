package com.vortessence.weather.ui.locations

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vortessence.weather.R
import com.vortessence.weather.core.model.LocationMode
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.ui.adaptive.AdaptivePlainTooltip
import com.vortessence.weather.ui.adaptive.FormFactorPreviews
import com.vortessence.weather.ui.adaptive.WaitPointerIcon
import com.vortessence.weather.ui.adaptive.handPointer
import com.vortessence.weather.ui.adaptive.isFreshKeyDown
import com.vortessence.weather.ui.theme.WeatherTheme
import com.vortessence.weather.ui.weather.PlaceWeatherState
import com.vortessence.weather.ui.weather.WeatherAppUiState
import com.vortessence.weather.ui.weather.components.WeatherConditionGlyph
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocationsScreen(
    state: WeatherAppUiState,
    onSearchQueryChange: (String) -> Unit,
    onPreviewPlace: (WeatherPlace) -> Unit,
    onSavePlace: (WeatherPlace) -> Unit,
    onSetFixedPrimary: (WeatherPlace) -> Unit,
    onDeletePlace: (String) -> Unit,
    onSelectFixedMode: () -> Unit,
    onLocationPermissionResult: (Boolean) -> Unit,
    onRefreshCurrentLocation: () -> Unit,
    onBack: () -> Unit,
    selectedPlaceId: String? = null,
    searchFocusTrigger: Int = 0,
    onConsumeSearchFocus: (Int) -> Unit = {},
) {
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = onLocationPermissionResult,
    )
    val savedPlaceIds = remember(state.savedPlaces) {
        state.savedPlaces.mapTo(HashSet(state.savedPlaces.size)) { it.id }
    }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val gridState = rememberLazyGridState()
    val scope = rememberCoroutineScope()
    val searchFocusRequester = remember { FocusRequester() }

    val focusSearchField: suspend () -> Unit = {
        if (gridState.firstVisibleItemIndex > 0) {
            gridState.scrollToItem(0)
            withFrameNanos {}
        }
        runCatching { searchFocusRequester.requestFocus() }
    }

    LaunchedEffect(searchFocusTrigger) {
        if (searchFocusTrigger > 0) {
            try {
                focusSearchField()
            } finally {
                onConsumeSearchFocus(searchFocusTrigger)
            }
        }
    }

    val backLabel = stringResource(R.string.action_back)
    val clearSearchLabel = stringResource(R.string.action_clear_search)
    val savePlaceLabel = stringResource(R.string.action_save_place)
    val pinFixedHomeLabel = stringResource(R.string.action_pin_fixed_home)
    val setFixedHomeLabel = stringResource(R.string.action_set_fixed_home)
    val removePlaceLabel = stringResource(R.string.action_remove_place)

    val layoutDirection = LocalLayoutDirection.current

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection)
            .onPreviewKeyEvent { event ->
                if (!isFreshKeyDown(event)) return@onPreviewKeyEvent false
                val noAltMeta = !event.isAltPressed && !event.isMetaPressed
                when {
                    event.isCtrlPressed && !event.isShiftPressed && noAltMeta && (event.key == Key.F) -> {
                        scope.launch { focusSearchField() }
                        true
                    }
                    !event.isCtrlPressed && !event.isShiftPressed && noAltMeta &&
                        (event.key == Key.Escape) && state.searchQuery.isNotEmpty() -> {
                        onSearchQueryChange("")
                        true
                    }
                    else -> false
                }
            },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_locations)) },
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    AdaptivePlainTooltip(
                        text = backLabel,
                        positioning = TooltipAnchorPosition.Below,
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.handPointer(),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = backLabel,
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Adaptive(minSize = 320.dp),
                modifier = Modifier
                    .widthIn(max = 1200.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                    end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = innerPadding.calculateBottomPadding() + 28.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Search box
                item(
                    key = "search_field",
                    contentType = "search_field",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(searchFocusRequester),
                        placeholder = { Text("Search city or place to preview or save…") },
                        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                        trailingIcon = {
                            when {
                                state.isSearching -> CircularProgressIndicator(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .pointerHoverIcon(WaitPointerIcon),
                                    strokeWidth = 2.dp,
                                )
                                state.searchQuery.isNotEmpty() -> AdaptivePlainTooltip(
                                    text = clearSearchLabel,
                                    shortcutHint = "Esc",
                                ) {
                                    IconButton(
                                        onClick = { onSearchQueryChange("") },
                                        modifier = Modifier.handPointer(),
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = clearSearchLabel)
                                    }
                                }
                            }
                        },
                        singleLine = true,
                        shape = MaterialTheme.shapes.large,
                    )
                }

                if (state.searchError != null) {
                    item(
                        key = "search_error",
                        contentType = "search_error",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Text(
                            text = state.searchError,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                // Search results (tap to temporarily preview; quick actions to save or pin)
                if (state.searchResults.isNotEmpty()) {
                    item(
                        key = "search_header",
                        contentType = "section_header",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Text(
                            text = "Search Results (tap to preview temporarily)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    items(
                        items = state.searchResults,
                        key = { "search_${it.id}" },
                        contentType = { "search_result" },
                    ) { place ->
                        val isAlreadySaved = place.id in savedPlaceIds
                        val isSelected = selectedPlaceId == place.id
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPreviewPlace(place) },
                            shape = MaterialTheme.shapes.medium,
                            border = if (isSelected) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            },
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = place.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    if (place.subtitle.isNotBlank()) {
                                        Text(
                                            text = place.subtitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                if (!isAlreadySaved) {
                                    AdaptivePlainTooltip(text = savePlaceLabel) {
                                        IconButton(
                                            onClick = { onSavePlace(place) },
                                            modifier = Modifier.handPointer(),
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = savePlaceLabel)
                                        }
                                    }
                                }
                                AdaptivePlainTooltip(text = pinFixedHomeLabel) {
                                    IconButton(
                                        onClick = { onSetFixedPrimary(place) },
                                        modifier = Modifier.handPointer(),
                                    ) {
                                        Icon(Icons.Filled.Place, contentDescription = pinFixedHomeLabel)
                                    }
                                }
                            }
                        }
                    }
                }

                // Location privacy mode card
                item(
                    key = "location_mode",
                    contentType = "location_mode",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainer,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Location Privacy Mode",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                FilterChip(
                                    selected = state.settings.locationMode == LocationMode.FIXED_PLACE,
                                    onClick = onSelectFixedMode,
                                    label = { Text("Fixed Place (No Permission)") },
                                    leadingIcon = { Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.handPointer(),
                                )
                                FilterChip(
                                    selected = state.settings.locationMode == LocationMode.CURRENT_LOCATION,
                                    onClick = {
                                        if (state.hasLocationPermission) {
                                            onRefreshCurrentLocation()
                                        } else {
                                            permissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                        }
                                    },
                                    label = { Text(if (state.isResolvingLocation) "Locating…" else "Current Location") },
                                    leadingIcon = { Icon(Icons.Filled.LocationOn, contentDescription = null, modifier = Modifier.size(18.dp)) },
                                    modifier = Modifier.pointerHoverIcon(
                                        if (state.isResolvingLocation) WaitPointerIcon else androidx.compose.ui.input.pointer.PointerIcon.Hand,
                                    ),
                                )
                            }
                            state.locationMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Saved places list
                item(
                    key = "saved_header",
                    contentType = "section_header",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    Column {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Saved Places (${state.savedPlaces.size})",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }

                if (state.savedPlaces.isEmpty()) {
                    item(
                        key = "saved_empty",
                        contentType = "empty_message",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Text(
                            text = "No places saved yet. Search above to preview or save cities.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    items(
                        items = state.savedPlaces,
                        key = { "saved_${it.id}" },
                        contentType = { "saved_place" },
                    ) { place ->
                        val loaded = state.weatherByPlaceId[place.id] as? PlaceWeatherState.Loaded
                        val isSelected = selectedPlaceId == place.id
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPreviewPlace(place) },
                            shape = MaterialTheme.shapes.large,
                            border = if (isSelected) {
                                BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                            } else {
                                null
                            },
                            colors = CardDefaults.cardColors(
                                containerColor = when {
                                    isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.78f)
                                    place.isFixedPrimary || place.isCurrentLocation ->
                                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                                    else -> MaterialTheme.colorScheme.surfaceContainerLow
                                },
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (place.isCurrentLocation) {
                                            Icon(
                                                Icons.Filled.LocationOn,
                                                contentDescription = "Current location",
                                                modifier = Modifier.size(16.dp),
                                            )
                                        } else if (place.isFixedPrimary) {
                                            Icon(
                                                Icons.Filled.Place,
                                                contentDescription = "Pinned primary",
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                        Text(
                                            text = place.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    val meta = buildString {
                                        if (place.subtitle.isNotBlank()) append(place.subtitle)
                                        if (place.isFixedPrimary) {
                                            if (isNotEmpty()) append(" • ")
                                            append("Fixed home")
                                        }
                                    }
                                    if (meta.isNotBlank()) {
                                        Text(
                                            text = meta,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                if (loaded != null) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.padding(end = 4.dp),
                                    ) {
                                        WeatherConditionGlyph(
                                            condition = loaded.snapshot.current.condition,
                                            isDay = loaded.snapshot.current.isDay,
                                            size = 26.dp,
                                        )
                                        Text(
                                            text = UnitFormatter.formatTemperature(
                                                loaded.snapshot.current.temperatureC.weightedMean,
                                                state.settings.units.temperature,
                                            ),
                                            style = MaterialTheme.typography.titleLarge,
                                        )
                                    }
                                }

                                if (!place.isCurrentLocation && !place.isFixedPrimary) {
                                    AdaptivePlainTooltip(text = setFixedHomeLabel) {
                                        IconButton(
                                            onClick = { onSetFixedPrimary(place) },
                                            modifier = Modifier.handPointer(),
                                        ) {
                                            Icon(Icons.Filled.Place, contentDescription = setFixedHomeLabel)
                                        }
                                    }
                                }
                                if (!place.isCurrentLocation) {
                                    AdaptivePlainTooltip(text = removePlaceLabel) {
                                        IconButton(
                                            onClick = { onDeletePlace(place.id) },
                                            modifier = Modifier.handPointer(),
                                        ) {
                                            Icon(Icons.Filled.Delete, contentDescription = removePlaceLabel)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@FormFactorPreviews
@Composable
private fun LocationsScreenFormFactorPreview() {
    val samplePlaces = listOf(
        WeatherPlace("berlin", "Berlin", "Berlin", "Germany", "DE", 52.52, 13.405, "Europe/Berlin", isFixedPrimary = true),
        WeatherPlace("zurich", "Zurich", "Zurich", "Switzerland", "CH", 47.3769, 8.5417, "Europe/Zurich"),
        WeatherPlace("tokyo", "Tokyo", "Tokyo", "Japan", "JP", 35.6762, 139.6503, "Asia/Tokyo"),
    )
    WeatherTheme(reducedMotion = true) {
        LocationsScreen(
            state = WeatherAppUiState(savedPlaces = samplePlaces),
            selectedPlaceId = "berlin",
            onSearchQueryChange = {},
            onPreviewPlace = {},
            onSavePlace = {},
            onSetFixedPrimary = {},
            onDeletePlace = {},
            onSelectFixedMode = {},
            onLocationPermissionResult = {},
            onRefreshCurrentLocation = {},
            onBack = {},
        )
    }
}
