package com.vortessence.weather.ui.locations

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vortessence.weather.R
import com.vortessence.weather.core.model.LocationMode
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.ui.weather.PlaceWeatherState
import com.vortessence.weather.ui.weather.WeatherAppUiState
import com.vortessence.weather.ui.weather.components.WeatherConditionGlyph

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
) {
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = onLocationPermissionResult,
    )
    val savedPlaceIds = remember(state.savedPlaces) {
        state.savedPlaces.mapTo(HashSet(state.savedPlaces.size)) { it.id }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_locations)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.action_back),
                        )
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding)
                .imePadding(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 28.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Search box
            item(key = "search_field", contentType = "search_field") {
                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    modifier = Modifier.fillMaxWidth(),
                    placeholder = { Text("Search city or place to preview or save…") },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    trailingIcon = {
                        when {
                            state.isSearching -> CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                            state.searchQuery.isNotEmpty() -> IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(Icons.Filled.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                )
            }

            if (state.searchError != null) {
                item(key = "search_error", contentType = "search_error") {
                    Text(
                        text = state.searchError,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            // Search results (tap to temporarily preview; quick actions to save or pin)
            if (state.searchResults.isNotEmpty()) {
                item(key = "search_header", contentType = "section_header") {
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
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPreviewPlace(place) },
                        shape = MaterialTheme.shapes.medium,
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
                                IconButton(onClick = { onSavePlace(place) }) {
                                    Icon(Icons.Filled.Add, contentDescription = "Save place")
                                }
                            }
                            IconButton(onClick = { onSetFixedPrimary(place) }) {
                                Icon(Icons.Filled.Place, contentDescription = "Pin as fixed home")
                            }
                        }
                    }
                }
            }

            // Location privacy mode card
            item(key = "location_mode", contentType = "location_mode") {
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
            item(key = "saved_header", contentType = "section_header") {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Saved Places (${state.savedPlaces.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            if (state.savedPlaces.isEmpty()) {
                item(key = "saved_empty", contentType = "empty_message") {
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
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPreviewPlace(place) },
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = if (place.isFixedPrimary || place.isCurrentLocation) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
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
                                IconButton(onClick = { onSetFixedPrimary(place) }) {
                                    Icon(Icons.Filled.Place, contentDescription = "Set as fixed home")
                                }
                            }
                            if (!place.isCurrentLocation) {
                                IconButton(onClick = { onDeletePlace(place.id) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Remove place")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
