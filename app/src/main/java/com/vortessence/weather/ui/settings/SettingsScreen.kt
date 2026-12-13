package com.vortessence.weather.ui.settings

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalMinimumInteractiveComponentSize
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.delay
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
import com.vortessence.weather.core.model.WeatherPanelId
import com.vortessence.weather.core.model.WeatherProviderId
import com.vortessence.weather.core.model.WindSpeedUnit
import com.vortessence.weather.ui.adaptive.AdaptivePlainTooltip
import com.vortessence.weather.ui.adaptive.FormFactorPreviews
import com.vortessence.weather.ui.adaptive.GrabPointerIcon
import com.vortessence.weather.ui.adaptive.GrabbingPointerIcon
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
    onSetPanelOrder: (List<WeatherPanelId>) -> Unit,
    onMovePanel: (WeatherPanelId, Int) -> Unit,
    onTogglePanelVisibility: (WeatherPanelId, Boolean) -> Unit,
    onResetPanelLayout: () -> Unit,
    onSetReducedMotion: (Boolean) -> Unit,
    onSetBackgroundRefresh: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val activeWeights = settings.activeProviderWeights
    val isDefaultEnsemble = (activeWeights == UserSettings.DEFAULT_PROVIDER_WEIGHTS) &&
        (settings.errorBandMode == ErrorBandMode.MIN_MAX) &&
        settings.lineageBalancing
    var draggingPanel by remember { mutableStateOf<WeatherPanelId?>(null) }
    var panelResetNonce by remember { mutableIntStateOf(0) }
    var showSupportDialog by rememberSaveable { mutableStateOf(value = false) }
    val scrollBehavior = TopAppBarDefaults.enterAlwaysScrollBehavior()
    val gridState = rememberLazyStaggeredGridState()
    val backLabel = stringResource(R.string.action_back)

    if (showSupportDialog) {
        SupportDialog { showSupportDialog = false }
    }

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
                userScrollEnabled = (draggingPanel == null),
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

                // 2. Forecast Panel Order & Visibility
                item(key = "panels", contentType = "settings_panels") {
                    val canResetPanels = !settings.isDefaultPanelLayout && (draggingPanel == null)
                    SettingsSectionCard(
                        title = "Forecast Panels",
                        subtitle = "Drag handles or use arrows to reorder panels on the weather screen. Toggle a switch to hide a panel.",
                        headerAction = {
                            TextButton(
                                onClick = {
                                    panelResetNonce++
                                    onResetPanelLayout()
                                },
                                enabled = canResetPanels,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                modifier = Modifier.handPointer(enabled = canResetPanels),
                            ) {
                                Text("Reset defaults")
                            }
                        },
                    ) {
                        PanelOrderEditor(
                            orderedPanels = settings.normalizedPanelOrder,
                            hiddenPanels = settings.hiddenPanels,
                            resetNonce = panelResetNonce,
                            onDraggingPanelChange = { draggingPanel = it },
                            onSetPanelOrder = onSetPanelOrder,
                            onMovePanel = onMovePanel,
                            onTogglePanelVisibility = onTogglePanelVisibility,
                        )
                    }
                }

                // 3. Regional Weather Warnings Priority
                item(key = "warnings", contentType = "settings_warnings") {
                    val warningsHidden = WeatherPanelId.WARNINGS in settings.hiddenPanels
                    SettingsSectionCard(
                        title = "Weather Warnings Source",
                        subtitle = if (warningsHidden) {
                            "Hidden in Forecast Panels — re-enable it above to display alerts and resume checking warning feeds."
                        } else {
                            "Automatic selects DWD (Germany), NOAA/NWS (US), or MeteoAlarm (Europe) based on the viewed location."
                        },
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

                // 5. Pollen Allergy Profile
                item(key = "pollen_allergies", contentType = "settings_pollen") {
                    val pollenHidden = WeatherPanelId.POLLEN in settings.hiddenPanels
                    SettingsSectionCard(
                        title = "Pollen Allergy Profile",
                        subtitle = if (pollenHidden) {
                            "Hidden in Forecast Panels — your selections are preserved if you re-enable the pollen panel."
                        } else {
                            "Choose pollen you react to for a personal 0–100 index. Default is Moderate — adjust only if you know a pollen hits you harder or lighter. Leave all off to view overall pollen."
                        },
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

                // 6. About, Data Sources & Open-Source Licenses
                item(key = "about_licenses", contentType = "settings_about") {
                    SettingsSectionCard(title = "About & Licenses") {
                        AboutAndLicensesSection()
                    }
                }

                // 7. Support this app
                item(key = "support_app", contentType = "settings_support") {
                    Card(
                        onClick = { showSupportDialog = true },
                        modifier = Modifier
                            .fillMaxWidth()
                            .handPointer(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Favorite,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                            Text(
                                text = stringResource(R.string.settings_support_row),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PanelOrderEditor(
    orderedPanels: List<WeatherPanelId>,
    hiddenPanels: Set<WeatherPanelId>,
    resetNonce: Int,
    onDraggingPanelChange: (WeatherPanelId?) -> Unit,
    onSetPanelOrder: (List<WeatherPanelId>) -> Unit,
    onMovePanel: (WeatherPanelId, Int) -> Unit,
    onTogglePanelVisibility: (WeatherPanelId, Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val rowSpacingPx = with(density) { 4.dp.toPx() }
    val latestOrderedPanels by rememberUpdatedState(orderedPanels)
    // Local MutableState so pointer callbacks observe drag ownership synchronously without
    // waiting for recomposition from the hoisted SettingsScreen state.
    var activeDragPanel by remember { mutableStateOf<WeatherPanelId?>(null) }
    var draggedOrder by remember { mutableStateOf(orderedPanels) }
    var pendingCommittedOrder by remember { mutableStateOf<List<WeatherPanelId>?>(null) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val rowHeightsPx = remember { mutableStateMapOf<WeatherPanelId, Int>() }

    LaunchedEffect(orderedPanels) {
        if (orderedPanels == pendingCommittedOrder) {
            pendingCommittedOrder = null
        }
        if (activeDragPanel == null) {
            draggedOrder = orderedPanels
        }
    }

    LaunchedEffect(resetNonce) {
        if (resetNonce > 0) {
            pendingCommittedOrder = null
            if (activeDragPanel == null) {
                draggedOrder = latestOrderedPanels
            }
        }
    }

    LaunchedEffect(pendingCommittedOrder) {
        if (pendingCommittedOrder != null) {
            delay(500.milliseconds)
            pendingCommittedOrder = null
        }
    }

    val moveBy: (WeatherPanelId, Int) -> Unit = { target, delta ->
        if (activeDragPanel == null) {
            val baseOrder = pendingCommittedOrder ?: latestOrderedPanels
            val moved = UserSettings.movePanel(baseOrder, target, delta)
            if (moved != baseOrder) {
                pendingCommittedOrder = moved
                onMovePanel(target, delta)
            }
        }
    }

    val displayedOrder = when {
        activeDragPanel != null -> draggedOrder
        pendingCommittedOrder != null -> pendingCommittedOrder!!
        else -> orderedPanels
    }
    val moveUpTooltip = stringResource(R.string.action_move_up)
    val moveDownTooltip = stringResource(R.string.action_move_down)

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        displayedOrder.forEachIndexed { index, panel ->
            key(panel) {
                val isEnabled = panel !in hiddenPanels
                val isDragging = activeDragPanel == panel
                val canMoveUp = (activeDragPanel == null) && (index > 0)
                val canMoveDown = (activeDragPanel == null) && (index < displayedOrder.lastIndex)
                val moveUpDesc = stringResource(R.string.action_move_panel_up, panel.displayName)
                val moveDownDesc = stringResource(R.string.action_move_panel_down, panel.displayName)
                val dragDesc = stringResource(R.string.action_drag_panel, panel.displayName)

                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = if (isDragging) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    shadowElevation = if (isDragging) 4.dp else 0.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .zIndex(if (isDragging) 1f else 0f)
                        .graphicsLayer {
                            translationY = if (isDragging) dragOffsetY else 0f
                        }
                        .onSizeChanged { rowHeightsPx[panel] = it.height },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 0.dp, end = 2.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 28.dp, height = 40.dp)
                                .pointerHoverIcon(if (isDragging) GrabbingPointerIcon else GrabPointerIcon)
                                .semantics { contentDescription = dragDesc }
                                .pointerInput(panel) {
                                    var dragStartOrder = latestOrderedPanels
                                    try {
                                        detectVerticalDragGestures(
                                            onDragStart = {
                                                if (activeDragPanel != null) return@detectVerticalDragGestures
                                                dragStartOrder = pendingCommittedOrder ?: latestOrderedPanels
                                                draggedOrder = dragStartOrder
                                                pendingCommittedOrder = null
                                                dragOffsetY = 0f
                                                activeDragPanel = panel
                                                onDraggingPanelChange(panel)
                                            },
                                            onVerticalDrag = { change, dragAmount ->
                                                if (activeDragPanel != panel) return@detectVerticalDragGestures
                                                change.consume()
                                                dragOffsetY += dragAmount
                                                var idx = draggedOrder.indexOf(panel)
                                                if (idx < 0) return@detectVerticalDragGestures
                                                val selfHeight = (rowHeightsPx[panel] ?: 1).toFloat()
                                                while ((dragOffsetY > 0f) && (idx < draggedOrder.lastIndex)) {
                                                    val nextPanel = draggedOrder[idx + 1]
                                                    val step = ((rowHeightsPx[nextPanel]?.toFloat() ?: selfHeight) + rowSpacingPx)
                                                        .coerceAtLeast(1f)
                                                    if (dragOffsetY > (step * 0.55f)) {
                                                        draggedOrder = UserSettings.movePanel(draggedOrder, idx, idx + 1)
                                                        dragOffsetY -= step
                                                        idx++
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else {
                                                        break
                                                    }
                                                }
                                                while ((dragOffsetY < 0f) && (idx > 0)) {
                                                    val prevPanel = draggedOrder[idx - 1]
                                                    val step = ((rowHeightsPx[prevPanel]?.toFloat() ?: selfHeight) + rowSpacingPx)
                                                        .coerceAtLeast(1f)
                                                    if (dragOffsetY < -(step * 0.55f)) {
                                                        draggedOrder = UserSettings.movePanel(draggedOrder, idx, idx - 1)
                                                        dragOffsetY += step
                                                        idx--
                                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    } else {
                                                        break
                                                    }
                                                }
                                                if ((idx == 0) && (dragOffsetY < 0f)) dragOffsetY = 0f
                                                if ((idx == draggedOrder.lastIndex) && (dragOffsetY > 0f)) dragOffsetY = 0f
                                            },
                                            onDragEnd = {
                                                if (activeDragPanel != panel) return@detectVerticalDragGestures
                                                val finalOrder = draggedOrder
                                                activeDragPanel = null
                                                onDraggingPanelChange(null)
                                                dragOffsetY = 0f
                                                if (finalOrder != dragStartOrder) {
                                                    pendingCommittedOrder = finalOrder
                                                    onSetPanelOrder(finalOrder)
                                                } else if (dragStartOrder != latestOrderedPanels) {
                                                    pendingCommittedOrder = dragStartOrder
                                                }
                                            },
                                            onDragCancel = {
                                                if (activeDragPanel != panel) return@detectVerticalDragGestures
                                                activeDragPanel = null
                                                onDraggingPanelChange(null)
                                                dragOffsetY = 0f
                                                draggedOrder = dragStartOrder
                                                pendingCommittedOrder = dragStartOrder.takeIf { it != latestOrderedPanels }
                                            },
                                        )
                                    } finally {
                                        if (activeDragPanel == panel) {
                                            activeDragPanel = null
                                            dragOffsetY = 0f
                                            draggedOrder = dragStartOrder
                                            pendingCommittedOrder = dragStartOrder.takeIf { it != latestOrderedPanels }
                                            onDraggingPanelChange(null)
                                        }
                                    }
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            DragHandleGlyph(
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(
                                    alpha = if (isEnabled || isDragging) 0.78f else 0.35f,
                                ),
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 4.dp)
                                .alpha(if (isEnabled || isDragging) 1f else 0.48f),
                        ) {
                            Text(
                                text = panel.displayName,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = panel.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 36.dp) {
                            AdaptivePlainTooltip(text = moveUpTooltip) {
                                IconButton(
                                    onClick = { moveBy(panel, -1) },
                                    enabled = canMoveUp,
                                    modifier = Modifier
                                        .size(width = 36.dp, height = 40.dp)
                                        .handPointer(enabled = canMoveUp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.KeyboardArrowUp,
                                        contentDescription = moveUpDesc,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }

                            AdaptivePlainTooltip(text = moveDownTooltip) {
                                IconButton(
                                    onClick = { moveBy(panel, 1) },
                                    enabled = canMoveDown,
                                    modifier = Modifier
                                        .size(width = 36.dp, height = 40.dp)
                                        .handPointer(enabled = canMoveDown),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.KeyboardArrowDown,
                                        contentDescription = moveDownDesc,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.size(4.dp))

                        Switch(
                            checked = isEnabled,
                            enabled = activeDragPanel == null,
                            onCheckedChange = { checked -> onTogglePanelVisibility(panel, checked) },
                            modifier = Modifier.handPointer(enabled = activeDragPanel == null),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DragHandleGlyph(color: Color) {
    Canvas(modifier = Modifier.size(width = 12.dp, height = 18.dp)) {
        val radius = size.minDimension * 0.13f
        val leftX = size.width * 0.28f
        val rightX = size.width * 0.72f
        val rowFractions = floatArrayOf(0.18f, 0.50f, 0.82f)
        for (frac in rowFractions) {
            val y = size.height * frac
            drawCircle(color = color, radius = radius, center = Offset(leftX, y))
            drawCircle(color = color, radius = radius, center = Offset(rightX, y))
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
            onSetPanelOrder = {},
            onMovePanel = { _, _ -> },
            onTogglePanelVisibility = { _, _ -> },
            onResetPanelLayout = {},
            onSetReducedMotion = {},
            onSetBackgroundRefresh = {},
            onBack = {},
        )
    }
}
