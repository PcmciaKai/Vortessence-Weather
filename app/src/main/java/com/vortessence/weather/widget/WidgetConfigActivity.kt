package com.vortessence.weather.widget

import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.state.getAppWidgetState
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.vortessence.weather.R
import com.vortessence.weather.WeatherApplication
import com.vortessence.weather.core.model.TemperatureUnit
import com.vortessence.weather.core.model.UnitFormatter
import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.work.WeatherSyncWorker
import com.vortessence.weather.ui.theme.WeatherTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Configuration and reconfiguration screen for [WeatherGlanceWidget] and [WeatherPillGlanceWidget].
 * Supports Calendula-matched Material You surface styles (`Tinted`, `Solid`, `Accent`, `Weather Sky`,
 * `Transparent`), independent Light/Dark/System theme pinning, a slot-fill Size slider (`75%..115%`),
 * expressive shape selection, and location binding with a live accurate preview.
 */
class WidgetConfigActivity : ComponentActivity() {

    private var appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        setResult(
            RESULT_CANCELED,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
        )

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val isPillWidget = runCatching {
            AppWidgetManager.getInstance(this)
                .getAppWidgetInfo(appWidgetId)
                ?.provider
                ?.className == WeatherPillWidgetReceiver::class.java.name
        }.getOrDefault(false)

        val container = (application as WeatherApplication).container

        setContent {
            WeatherTheme {
                WidgetConfigScreen(
                    appWidgetId = appWidgetId,
                    isPillWidget = isPillWidget,
                    loadSavedPlaces = { container.database.getSavedPlaces() },
                    loadTempUnit = {
                        runCatching { container.settingsRepository.settings.first().units.temperature }
                            .getOrDefault(TemperatureUnit.CELSIUS)
                    },
                    onSaveComplete = {
                        setResult(
                            RESULT_OK,
                            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
                        )
                        finish()
                    },
                )
            }
        }
    }
}

@Composable
private fun WidgetConfigScreen(
    appWidgetId: Int,
    isPillWidget: Boolean,
    loadSavedPlaces: suspend () -> List<WeatherPlace>,
    loadTempUnit: suspend () -> TemperatureUnit,
    onSaveComplete: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()

    var selectedShape by rememberSaveable(appWidgetId) { mutableStateOf(WidgetShapeStyle.COOKIE_9) }
    var selectedTheme by rememberSaveable(appWidgetId) { mutableStateOf(WidgetBackgroundTheme.DYNAMIC) }
    var selectedThemeMode by rememberSaveable(appWidgetId) { mutableStateOf(WidgetThemeMode.SYSTEM) }
    var selectedSizePercent by rememberSaveable(appWidgetId) { mutableIntStateOf(WidgetPrefsKeys.DEFAULT_SIZE_PERCENT) }
    var selectedPlaceId by rememberSaveable(appWidgetId) { mutableStateOf("") }
    var hasInitializedPrefs by rememberSaveable(appWidgetId) { mutableStateOf(false) }
    var savedPlaces by remember { mutableStateOf<List<WeatherPlace>>(emptyList()) }
    var tempUnit by remember { mutableStateOf(TemperatureUnit.CELSIUS) }
    var isSaving by remember { mutableStateOf(value = false) }

    LaunchedEffect(appWidgetId) {
        savedPlaces = runCatching { loadSavedPlaces() }.getOrDefault(emptyList())
        tempUnit = runCatching { loadTempUnit() }.getOrDefault(TemperatureUnit.CELSIUS)
        if (!hasInitializedPrefs) {
            val glanceId = runCatching {
                GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
            }.getOrNull()
            if (glanceId != null) {
                val prefs = runCatching {
                    getAppWidgetState(context, PreferencesGlanceStateDefinition, glanceId)
                }.getOrNull()
                if (prefs != null) {
                    val existing = WidgetPrefsKeys.readState(prefs)
                    selectedShape = existing.shape
                    selectedTheme = existing.theme
                    selectedThemeMode = existing.themeMode
                    selectedSizePercent = existing.sizePercent
                    selectedPlaceId = existing.configuredPlaceId
                }
            }
            hasInitializedPrefs = true
        }
    }

    val effectiveDark = when (selectedThemeMode) {
        WidgetThemeMode.SYSTEM -> systemDark
        WidgetThemeMode.LIGHT -> false
        WidgetThemeMode.DARK -> true
    }

    val previewPalette = remember(selectedTheme, selectedThemeMode, systemDark) {
        WidgetBitmapRenderer.resolvePalette(
            context = context,
            theme = selectedTheme,
            themeMode = selectedThemeMode,
            condition = WeatherCondition.PARTLY_CLOUDY,
            isDay = !effectiveDark,
            systemDark = systemDark,
        )
    }
    val previewBackdropBitmap = remember(selectedShape, previewPalette, selectedSizePercent, isPillWidget) {
        when {
            previewPalette.isTransparent -> null
            isPillWidget -> WidgetBitmapRenderer.renderDiagonalPillPreviewBitmap(
                context = context,
                palette = previewPalette,
                widthDp = 156f,
                heightDp = 156f,
                sizePercent = selectedSizePercent,
            )
            else -> WidgetBitmapRenderer.renderShapeBackgroundBitmap(
                context = context,
                shape = selectedShape,
                palette = previewPalette,
            )
        }
    }
    val previewGlyphBitmap = remember(effectiveDark) {
        WidgetBitmapRenderer.renderWeatherGlyphBitmap(context, WeatherCondition.PARTLY_CLOUDY, !effectiveDark)
    }
    val previewPlaceName = remember(selectedPlaceId, savedPlaces) {
        if (selectedPlaceId.isBlank()) {
            savedPlaces.firstOrNull()?.name ?: "Berlin"
        } else {
            savedPlaces.firstOrNull { it.id == selectedPlaceId }?.name ?: "Berlin"
        }
    }
    val previewTempText = remember(tempUnit) {
        UnitFormatter.formatTemperature(21.0, tempUnit)
    }

    val layoutDirection = LocalLayoutDirection.current

    Scaffold(
        contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.widget_config_title)) },
            )
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) {
                Button(
                    onClick = {
                        if (isSaving) return@Button
                        isSaving = true
                        scope.launch {
                            val glanceId = runCatching {
                                GlanceAppWidgetManager(context).getGlanceIdBy(appWidgetId)
                            }.getOrNull()
                            if (glanceId != null) {
                                val hasData = WeatherWidgetUpdater.updateSingleWidget(
                                    context = context,
                                    glanceId = glanceId,
                                    overrideShape = if (isPillWidget) null else selectedShape,
                                    overrideTheme = selectedTheme,
                                    overrideThemeMode = selectedThemeMode,
                                    overrideSizePercent = selectedSizePercent,
                                    overridePlaceId = selectedPlaceId,
                                    isPillWidget = isPillWidget,
                                )
                                if (!hasData && savedPlaces.isNotEmpty()) {
                                    val syncRequest = OneTimeWorkRequestBuilder<WeatherSyncWorker>()
                                        .setConstraints(
                                            Constraints.Builder()
                                                .setRequiredNetworkType(NetworkType.CONNECTED)
                                                .build(),
                                        )
                                        .build()
                                    WorkManager.getInstance(context).enqueueUniqueWork(
                                        "weather_widget_initial_sync",
                                        ExistingWorkPolicy.KEEP,
                                        syncRequest,
                                    )
                                }
                            }
                            onSaveComplete()
                        }
                    },
                    enabled = !isSaving,
                    modifier = Modifier
                        .widthIn(max = 680.dp)
                        .fillMaxWidth(),
                ) {
                    Text(if (isSaving) "Applying…" else "Save Widget")
                }
            }
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .consumeWindowInsets(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .widthIn(max = 680.dp)
                    .fillMaxSize(),
            contentPadding = PaddingValues(
                start = innerPadding.calculateStartPadding(layoutDirection) + 16.dp,
                end = innerPadding.calculateEndPadding(layoutDirection) + 16.dp,
                top = innerPadding.calculateTopPadding() + 8.dp,
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Live Material 3 Expressive Widget Preview (Diagonal Pill or Shape)
            item(key = "live_preview") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    ),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val fillFrac = WidgetBitmapRenderer.computeSlotFillFraction(selectedSizePercent)
                        val padFrac = (1f - fillFrac) * 0.5f

                        if (isPillWidget) {
                            val pillPreviewSize = 156.dp
                            val previewPad = (pillPreviewSize.value * padFrac).dp
                            val innerSize = (pillPreviewSize.value * fillFrac).coerceAtLeast(48f).dp
                            val geom = WidgetBitmapRenderer.computeDiagonalPillGeometry(
                                width = innerSize.value,
                                height = innerSize.value,
                                sizePercent = selectedSizePercent,
                            )
                            val lobeDiameter = geom.thickness.dp
                            val marginX = geom.marginX.dp
                            val marginY = geom.marginY.dp
                            val isSpaciousSpan = geom.centerDistance >= (geom.thickness * 0.85f)
                            val iconSize = minOf(
                                geom.thickness * (if (isSpaciousSpan) 0.72f else 0.68f),
                                geom.centerDistance * 0.68f,
                            ).coerceIn(22f, 96f).dp
                            val tempWidthFactor = if (previewTempText.length >= 5) 1.10f else 1.0f
                            val tempBoxW = (lobeDiameter * tempWidthFactor).coerceAtMost((innerSize - (marginX * 2)).coerceAtLeast(36.dp))
                            val tempBoxH = lobeDiameter.coerceAtMost((innerSize - (marginY * 2)).coerceAtLeast(34.dp))
                            val tempRatio = when {
                                previewTempText.length >= 5 -> 0.31f
                                previewTempText.length == 4 -> 0.36f
                                else -> 0.41f
                            }
                            val tempFontSp = minOf(
                                geom.thickness * tempRatio,
                                geom.centerDistance * 0.40f,
                            ).coerceIn(13.5f, 44f)

                            Box(
                                modifier = Modifier
                                    .size(pillPreviewSize)
                                    .padding(previewPad),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (previewBackdropBitmap != null) {
                                        Image(
                                            bitmap = previewBackdropBitmap.asImageBitmap(),
                                            contentDescription = "Diagonal weather pill preview",
                                            contentScale = ContentScale.FillBounds,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .padding(top = marginY, end = marginX)
                                            .size(width = tempBoxW, height = tempBoxH),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = previewTempText,
                                            fontSize = tempFontSp.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(previewPalette.primaryTextColor),
                                            maxLines = 1,
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(start = marginX, bottom = marginY)
                                            .size(lobeDiameter),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Image(
                                            bitmap = previewGlyphBitmap.asImageBitmap(),
                                            contentDescription = null,
                                            modifier = Modifier.size(iconSize),
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Diagonal Pill • Freely resizable across any grid",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            val shapePreviewSize = 144.dp
                            val previewPad = (shapePreviewSize.value * padFrac).dp
                            val shapeDiameter = (shapePreviewSize.value * fillFrac).coerceAtLeast(48f)
                            val safeFracs = WidgetBitmapRenderer.shapeSafeContentBoxFractions(selectedShape)
                            val safeW = (shapeDiameter * safeFracs.first).coerceAtLeast(32f)
                            val safeH = (shapeDiameter * safeFracs.second).coerceAtLeast(32f)
                            val safeMin = minOf(safeW, safeH)
                            val showPlace = safeMin >= 62f

                            Box(
                                modifier = Modifier
                                    .size(shapePreviewSize)
                                    .padding(previewPad),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (previewBackdropBitmap != null) {
                                    Image(
                                        bitmap = previewBackdropBitmap.asImageBitmap(),
                                        contentDescription = selectedShape.displayName,
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                                Column(
                                    modifier = Modifier.size(width = safeW.dp, height = safeH.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    Image(
                                        bitmap = previewGlyphBitmap.asImageBitmap(),
                                        contentDescription = null,
                                        modifier = Modifier.size((safeMin * (if (showPlace) 0.34f else 0.40f)).coerceIn(14f, 36f).dp),
                                    )
                                    Text(
                                        text = previewTempText,
                                        fontSize = (safeMin * (if (showPlace) 0.22f else 0.26f)).coerceIn(11f, 24f).sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(previewPalette.primaryTextColor),
                                        maxLines = 1,
                                    )
                                    if (showPlace) {
                                        Text(
                                            text = previewPlaceName,
                                            fontSize = (safeMin * 0.135f).coerceIn(8.5f, 11.5f).sp,
                                            color = Color(previewPalette.secondaryTextColor),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                            Text(
                                text = "Resizable 1×1, 2×1 pill, 2×2 shape, up to 4×2 • Updates hourly",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Expressive Shape Picker (only for the shape widget)
            if (!isPillWidget) {
                item(key = "shape_picker") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = MaterialTheme.shapes.large,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        ),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Expressive Shape",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                WidgetShapeStyle.entries.forEach { shape ->
                                    FilterChip(
                                        selected = selectedShape == shape,
                                        onClick = { selectedShape = shape },
                                        label = { Text(shape.displayName) },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Widget Size / Slot Fill Slider
            item(key = "size_slider") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Size & Margin Fill",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = "$selectedSizePercent%",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = selectedSizePercent.toFloat(),
                            onValueChange = { raw ->
                                val snapped = ((raw / 5f).roundToInt() * 5)
                                selectedSizePercent = WidgetPrefsKeys.clampSizePercent(snapped)
                            },
                            valueRange = WidgetPrefsKeys.MIN_SIZE_PERCENT.toFloat()..WidgetPrefsKeys.MAX_SIZE_PERCENT.toFloat(),
                            steps = 14,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Compact",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Default",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = "Edge-to-edge",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            // Background Surface Role Picker (exact Calendula / Material You roles)
            item(key = "theme_picker") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Background Style",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            WidgetBackgroundTheme.entries.forEach { theme ->
                                FilterChip(
                                    selected = selectedTheme == theme,
                                    onClick = { selectedTheme = theme },
                                    label = { Text(theme.displayName) },
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Theme",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            WidgetThemeMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = selectedThemeMode == mode,
                                    onClick = { selectedThemeMode = mode },
                                    label = { Text(mode.displayName) },
                                )
                            }
                        }
                    }
                }
            }

            // Location Binding Picker
            item(key = "location_picker") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = MaterialTheme.shapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "Location",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        val options = listOf("" to "Primary location (follows active home/current)") +
                            savedPlaces.map { it.id to it.name }
                        options.forEach { option ->
                            val id = option.first
                            val label = option.second
                            val isSelected = selectedPlaceId == id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected = isSelected,
                                        onClick = { selectedPlaceId = id },
                                        role = Role.RadioButton,
                                    )
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(selected = isSelected, onClick = null)
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyLarge,
                                    modifier = Modifier.padding(start = 12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
        }
    }
}
