package com.vortessence.weather.ui.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSliderState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.vortessence.weather.R
import com.vortessence.weather.core.model.AqiScale
import com.vortessence.weather.core.model.PrecipitationUnit
import com.vortessence.weather.core.model.PressureUnit
import com.vortessence.weather.core.model.TemperatureUnit
import com.vortessence.weather.core.model.TimeFormatPreference
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.core.model.UserSettings
import com.vortessence.weather.core.model.VisibilityUnit
import com.vortessence.weather.core.model.WarningSourcePreference
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.model.WindSpeedUnit
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    settings: UserSettings,
    onToggleProvider: (WeatherProviderId, Boolean) -> Unit,
    onSetProviderWeight: (WeatherProviderId, Double) -> Unit,
    onSetWarningSource: (WarningSourcePreference) -> Unit,
    onUpdateUnits: ((UnitPreferences) -> UnitPreferences) -> Unit,
    onSetReducedMotion: (Boolean) -> Unit,
    onSetBackgroundRefresh: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val activeWeights = settings.activeProviderWeights

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_settings)) },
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
                .consumeWindowInsets(innerPadding),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 32.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // 1. Multi-Provider Ensemble & Weights
            item(key = "providers") {
                SettingsSectionCard(
                    title = "Weather Data Providers & Weights",
                    subtitle = "Select one or multiple keyless open providers. Graphs show the weighted mean with a min–max variation band across enabled sources.",
                ) {
                    WeatherProviderId.entries.forEachIndexed { idx, provider ->
                        if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                        val enabled = activeWeights.containsKey(provider)
                        val weight = activeWeights[provider] ?: 1.0
                        val canDisable = (!enabled) || (activeWeights.size > 1)

                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = provider.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        text = provider.regionHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = enabled,
                                    enabled = canDisable,
                                    onCheckedChange = { checked -> onToggleProvider(provider, checked) },
                                )
                            }

                            if (enabled && activeWeights.size > 1) {
                                ProviderWeightSliderRow(
                                    weight = weight,
                                    onCommitWeight = { committed -> onSetProviderWeight(provider, committed) },
                                )
                            }
                        }
                    }
                }
            }

            // 2. Regional Weather Warnings Priority
            item(key = "warnings") {
                SettingsSectionCard(
                    title = "Weather Warnings Source",
                    subtitle = "Automatic selects DWD (Germany), NOAA/NWS (US), or MeteoAlarm (Europe) based on the viewed location.",
                ) {
                    WarningSourcePreference.entries.forEach { option ->
                        val isSelected = settings.warningSource == option
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .selectable(
                                    selected = isSelected,
                                    onClick = { onSetWarningSource(option) },
                                    role = Role.RadioButton,
                                )
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(
                                selected = isSelected,
                                onClick = null,
                            )
                            Text(
                                text = option.displayName,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.padding(start = 12.dp),
                            )
                        }
                    }
                }
            }

            // 3. Scientific Units
            item(key = "units") {
                SettingsSectionCard(
                    title = "Scientific Units",
                    subtitle = "Customize each physical unit independently.",
                ) {
                    UnitChipGroup(
                        label = "Temperature",
                        options = TemperatureUnit.entries,
                        selected = settings.units.temperature,
                        labelOf = { it.symbol },
                    ) { u -> onUpdateUnits { it.copy(temperature = u) } }
                    Spacer(modifier = Modifier.height(10.dp))
                    UnitChipGroup(
                        label = "Wind Speed",
                        options = WindSpeedUnit.entries,
                        selected = settings.units.windSpeed,
                        labelOf = { it.symbol },
                    ) { u -> onUpdateUnits { it.copy(windSpeed = u) } }
                    Spacer(modifier = Modifier.height(10.dp))
                    UnitChipGroup(
                        label = "Precipitation",
                        options = PrecipitationUnit.entries,
                        selected = settings.units.precipitation,
                        labelOf = { it.symbol },
                    ) { u -> onUpdateUnits { it.copy(precipitation = u) } }
                    Spacer(modifier = Modifier.height(10.dp))
                    UnitChipGroup(
                        label = "Atmospheric Pressure",
                        options = PressureUnit.entries,
                        selected = settings.units.pressure,
                        labelOf = { it.symbol },
                    ) { u -> onUpdateUnits { it.copy(pressure = u) } }
                    Spacer(modifier = Modifier.height(10.dp))
                    UnitChipGroup(
                        label = "Visibility",
                        options = VisibilityUnit.entries,
                        selected = settings.units.visibility,
                        labelOf = { it.symbol },
                    ) { u -> onUpdateUnits { it.copy(visibility = u) } }
                    Spacer(modifier = Modifier.height(10.dp))
                    UnitChipGroup(
                        label = "Air Quality Scale",
                        options = AqiScale.entries,
                        selected = settings.units.aqiScale,
                        labelOf = { it.displayName },
                    ) { u -> onUpdateUnits { it.copy(aqiScale = u) } }
                    Spacer(modifier = Modifier.height(10.dp))
                    UnitChipGroup(
                        label = "Time Format",
                        options = TimeFormatPreference.entries,
                        selected = settings.units.timeFormat,
                        labelOf = { it.displayName },
                    ) { u -> onUpdateUnits { it.copy(timeFormat = u) } }
                }
            }

            // 4. Performance, Motion & Background Refresh
            item(key = "performance") {
                SettingsSectionCard(
                    title = "Efficiency & Background Sync",
                    subtitle = "Keep CPU, RAM, and battery usage minimal.",
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hourly background refresh", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Updates active places & widgets each hour when connected.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.backgroundRefreshEnabled,
                            onCheckedChange = onSetBackgroundRefresh,
                        )
                    }
                    HorizontalDivider(modifier = Modifier.padding(vertical = 10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Reduced motion", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Pauses background weather particles and softens transitions.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = settings.reducedMotion,
                            onCheckedChange = onSetReducedMotion,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        ),
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun ProviderWeightSliderRow(
    weight: Double,
    onCommitWeight: (Double) -> Unit,
) {
    val sliderState = rememberSliderState(
        value = weight.toFloat().coerceIn(0.5f, 3.0f),
        steps = 4,
        trackRange = 0.5f..3.0f,
    )
    LaunchedEffect(weight) {
        val target = weight.toFloat().coerceIn(0.5f, 3.0f)
        if (kotlin.math.abs(sliderState.value - target) > 0.01f) {
            sliderState.value = target
        }
    }

    val displayWeight = (sliderState.value * 2f).roundToInt() / 2.0
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = "Weight: ${displayWeight}×",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Slider(
            state = sliderState,
            onValueChange = { raw -> sliderState.value = raw },
            onValueChangeFinished = {
                val snapped = (sliderState.value * 2f).roundToInt() / 2.0
                onCommitWeight(snapped)
            },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun <T> UnitChipGroup(
    label: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            options.forEach { option ->
                FilterChip(
                    selected = option == selected,
                    onClick = { onSelect(option) },
                    label = { Text(labelOf(option)) },
                )
            }
        }
    }
}
