package com.vortessence.weather.ui.settings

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.vortessence.weather.R
import com.vortessence.weather.core.model.AqiScale
import com.vortessence.weather.core.model.ErrorBandMode
import com.vortessence.weather.core.model.PollenSensitivity
import com.vortessence.weather.core.model.PollenType
import com.vortessence.weather.core.model.PrecipitationUnit
import com.vortessence.weather.core.model.PressureUnit
import com.vortessence.weather.core.model.ProviderCategory
import com.vortessence.weather.core.model.TemperatureUnit
import com.vortessence.weather.core.model.TimeFormatPreference
import com.vortessence.weather.core.model.UnitPreferences
import com.vortessence.weather.core.model.UserSettings
import com.vortessence.weather.core.model.VisibilityUnit
import com.vortessence.weather.core.model.WarningSourcePreference
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.model.WindSpeedUnit
import com.vortessence.weather.ui.adaptive.AdaptivePlainTooltip
import com.vortessence.weather.ui.adaptive.FormFactorPreviews
import com.vortessence.weather.ui.adaptive.handPointer
import com.vortessence.weather.ui.theme.WeatherTheme
import com.vortessence.weather.ui.weather.components.PollenAllergyEditorContent
import kotlin.math.abs

private val WEIGHT_STEPS = listOf(0.5, 1.0, 1.5, 2.0, 2.5, 3.0)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: UserSettings,
    onToggleProvider: (WeatherProviderId, Boolean) -> Unit,
    onSetProviderWeight: (WeatherProviderId, Double) -> Unit,
    onSetErrorBandMode: (ErrorBandMode) -> Unit,
    onSetLineageBalancing: (Boolean) -> Unit,
    onResetProviderDefaults: () -> Unit,
    onSetWarningSource: (WarningSourcePreference) -> Unit,
    onUpdateUnits: ((UnitPreferences) -> UnitPreferences) -> Unit,
    onUpdatePollenSensitivities: ((Map<PollenType, PollenSensitivity>) -> Map<PollenType, PollenSensitivity>) -> Unit,
    onSetReducedMotion: (Boolean) -> Unit,
    onSetBackgroundRefresh: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val activeWeights = settings.activeProviderWeights
    val isDefaultEnsemble = (activeWeights == UserSettings.DEFAULT_PROVIDER_WEIGHTS) &&
        (settings.errorBandMode == ErrorBandMode.MIN_MAX) &&
        settings.lineageBalancing
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val gridState = rememberLazyStaggeredGridState()
    val backLabel = stringResource(R.string.action_back)

    val layoutDirection = LocalLayoutDirection.current

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.nav_settings)) },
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
                .consumeWindowInsets(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyVerticalStaggeredGrid(
                state = gridState,
                columns = StaggeredGridCells.Adaptive(minSize = 400.dp),
                modifier = Modifier
                    .widthIn(max = 1280.dp)
                    .fillMaxSize(),
                contentPadding = PaddingValues(
                    start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                    end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                    top = innerPadding.calculateTopPadding() + 8.dp,
                    bottom = innerPadding.calculateBottomPadding() + 32.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalItemSpacing = 16.dp,
            ) {
                // 1. Multi-Provider Ensemble Method, Lineage Balancing & Grouped Weights
                item(key = "providers", contentType = "settings_providers") {
                    SettingsSectionCard(
                        title = "Weather Data Providers & Weights",
                        subtitle = "Combined using a weighted median. Regional sources auto-filter by location. Open-Meteo models batch into one request. Tap a weight pill to cycle (0.5×–3×).",
                        headerAction = {
                            TextButton(
                                onClick = onResetProviderDefaults,
                                enabled = !isDefaultEnsemble,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.handPointer(enabled = !isDefaultEnsemble),
                            ) {
                                Text("Reset defaults")
                            }
                        },
                    ) {
                        UnitChipGroup(
                            label = "Error bands",
                            options = ErrorBandMode.entries,
                            selected = settings.errorBandMode,
                            labelOf = { it.displayName },
                            onSelect = onSetErrorBandMode,
                        )
                        Text(
                            text = when (settings.errorBandMode) {
                                ErrorBandMode.MIN_MAX -> "Shades the full min–max spread across all contributing providers."
                                ErrorBandMode.STANDARD_DEVIATION -> "Shades the weighted ±1σ standard deviation around the median (clamped to min–max)."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Balance shared lineages",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Medium,
                                )
                                Text(
                                    text = "Splits vote weight across variants of the same model core (e.g. IFS + AIFS, ICON + ICON-CH).",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = settings.lineageBalancing,
                                onCheckedChange = onSetLineageBalancing,
                                modifier = Modifier.handPointer(),
                            )
                        }

                        ProviderCategory.entries.forEach { category ->
                            val providersInCategory = WeatherProviderId.entries.filter { it.category == category }
                            if (providersInCategory.isEmpty()) return@forEach

                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = category.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(bottom = 4.dp),
                            )

                            providersInCategory.forEachIndexed { idx, provider ->
                                if (idx > 0) HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                                val enabled = activeWeights.containsKey(provider)
                                val weight = activeWeights[provider] ?: 1.0
                                val canDisable = (!enabled) || (activeWeights.size > 1)

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = provider.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = provider.regionHint,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }

                                    if (enabled && (activeWeights.size > 1)) {
                                        CompactWeightPill(
                                            weight = weight,
                                            onClick = {
                                                onSetProviderWeight(provider, nextWeightStep(weight))
                                            },
                                        )
                                    }

                                    Switch(
                                        checked = enabled,
                                        enabled = canDisable,
                                        onCheckedChange = { checked -> onToggleProvider(provider, checked) },
                                        modifier = Modifier.handPointer(enabled = canDisable),
                                    )
                                }
                            }
                        }
                    }
                }

                // 2. Regional Weather Warnings Priority
                item(key = "warnings", contentType = "settings_warnings") {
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
                                    .handPointer()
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

                // 3. Units
                item(key = "units", contentType = "settings_units") {
                    SettingsSectionCard(title = "Units") {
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

                // 4. Pollen Allergy Profile
                item(key = "pollen_allergies", contentType = "settings_pollen") {
                    SettingsSectionCard(
                        title = "Pollen Allergy Profile",
                        subtitle = "Choose pollen you react to for a personal 0–100 index. Default is Moderate — adjust only if you know a pollen hits you harder or lighter. Leave all off to view overall pollen.",
                        headerAction = if (settings.pollenSensitivities.isNotEmpty()) {
                            {
                                TextButton(
                                    onClick = { onUpdatePollenSensitivities { emptyMap() } },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    modifier = Modifier.handPointer(),
                                ) {
                                    Text("Clear all")
                                }
                            }
                        } else {
                            null
                        },
                    ) {
                        PollenAllergyEditorContent(
                            sensitivities = settings.pollenSensitivities,
                            onUpdateSensitivities = onUpdatePollenSensitivities,
                        )
                    }
                }

                // 5. Performance, Motion & Background Refresh
                item(key = "performance", contentType = "settings_performance") {
                    SettingsSectionCard(title = "Efficiency & Background Sync") {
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
                                modifier = Modifier.handPointer(),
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
                                modifier = Modifier.handPointer(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    subtitle: String? = null,
    headerAction: (@Composable () -> Unit)? = null,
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                if (headerAction != null) {
                    headerAction()
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            content()
        }
    }
}

@Composable
private fun CompactWeightPill(
    weight: Double,
    onClick: () -> Unit,
) {
    val label = if (abs(weight - weight.toInt().toDouble()) < 0.05) {
        "${weight.toInt()}×"
    } else {
        "${weight}×"
    }
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.handPointer(),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}

private fun nextWeightStep(current: Double): Double {
    val idx = WEIGHT_STEPS.indexOfFirst { abs(it - current) < 0.15 }
    return if (idx >= 0) {
        WEIGHT_STEPS[(idx + 1) % WEIGHT_STEPS.size]
    } else {
        WEIGHT_STEPS.firstOrNull { it > current } ?: WEIGHT_STEPS.first()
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
                    modifier = Modifier.handPointer(),
                )
            }
        }
    }
}

@FormFactorPreviews
@Composable
private fun SettingsScreenFormFactorPreview() {
    WeatherTheme(reducedMotion = true) {
        SettingsScreen(
            settings = UserSettings(),
            onToggleProvider = { _, _ -> },
            onSetProviderWeight = { _, _ -> },
            onSetErrorBandMode = {},
            onSetLineageBalancing = {},
            onResetProviderDefaults = {},
            onSetWarningSource = {},
            onUpdateUnits = {},
            onUpdatePollenSensitivities = {},
            onSetReducedMotion = {},
            onSetBackgroundRefresh = {},
            onBack = {},
        )
    }
}
