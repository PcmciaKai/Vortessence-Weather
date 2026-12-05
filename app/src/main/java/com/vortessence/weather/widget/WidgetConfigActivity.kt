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
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
import com.vortessence.weather.core.model.WeatherCondition
import com.vortessence.weather.core.model.WeatherPlace
import com.vortessence.weather.core.work.WeatherSyncWorker
import com.vortessence.weather.ui.theme.WeatherTheme
import kotlinx.coroutines.launch

/**
 * Configuration and reconfiguration screen for [WeatherGlanceWidget].
 * Allows choosing the Material 3 Expressive shape, background theme (Material You / Weather Sky /
 * Bright / Dark / Transparent), and bound location with a live pixel-accurate preview.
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

        // Default canceled result if user backs out before applying
        setResult(
            RESULT_CANCELED,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId),
        )

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }

        val container = (application as WeatherApplication).container

        setContent {
            WeatherTheme {
                WidgetConfigScreen(
                    appWidgetId = appWidgetId,
                    loadSavedPlaces = { container.database.getSavedPlaces() },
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
    loadSavedPlaces: suspend () -> List<WeatherPlace>,
    onSaveComplete: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val systemDark = isSystemInDarkTheme()

    var selectedShape by remember { mutableStateOf(WidgetShapeStyle.COOKIE_9) }
    var selectedTheme by remember { mutableStateOf(WidgetBackgroundTheme.WEATHER_TINTED) }
    var selectedPlaceId by remember { mutableStateOf("") }
    var savedPlaces by remember { mutableStateOf<List<WeatherPlace>>(emptyList()) }
    var isSaving by remember { mutableStateOf(value = false) }

    LaunchedEffect(appWidgetId) {
        savedPlaces = runCatching { loadSavedPlaces() }.getOrDefault(emptyList())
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
                selectedPlaceId = existing.configuredPlaceId
            }
        }
    }

    val previewPalette = remember(selectedTheme, systemDark) {
        WidgetBitmapRenderer.resolvePalette(
            context = context,
            theme = selectedTheme,
            condition = WeatherCondition.PARTLY_CLOUDY,
            isDay = !systemDark,
            systemDark = systemDark,
        )
    }
    val previewShapeBitmap = remember(selectedShape, previewPalette) {
        WidgetBitmapRenderer.renderShapeBackgroundBitmap(context, selectedShape, previewPalette)
    }
    val previewGlyphBitmap = remember(systemDark) {
        WidgetBitmapRenderer.renderWeatherGlyphBitmap(context, WeatherCondition.PARTLY_CLOUDY, !systemDark)
    }
    val previewPlaceName = remember(selectedPlaceId, savedPlaces) {
        if (selectedPlaceId.isBlank()) {
            savedPlaces.firstOrNull()?.name ?: "Berlin"
        } else {
            savedPlaces.firstOrNull { it.id == selectedPlaceId }?.name ?: "Berlin"
        }
    }

    Scaffold(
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
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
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
                                    overrideShape = selectedShape,
                                    overrideTheme = selectedTheme,
                                    overridePlaceId = selectedPlaceId,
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
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(if (isSaving) "Applying…" else "Save Widget")
                }
            }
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
                bottom = innerPadding.calculateBottomPadding() + 24.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Live Material 3 Expressive Widget Preview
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
                        Box(
                            modifier = Modifier.size(132.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = previewShapeBitmap.asImageBitmap(),
                                contentDescription = selectedShape.displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                Image(
                                    bitmap = previewGlyphBitmap.asImageBitmap(),
                                    contentDescription = null,
                                    modifier = Modifier.size(34.dp),
                                )
                                Text(
                                    text = "21°",
                                    style = MaterialTheme.typography.headlineMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(previewPalette.primaryTextColor),
                                )
                                Text(
                                    text = previewPlaceName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(previewPalette.secondaryTextColor),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                        Text(
                            text = "Resizable from 1×1 up to 4×2 • Updates hourly",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Expressive Shape Picker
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

            // Background Theme Picker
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
