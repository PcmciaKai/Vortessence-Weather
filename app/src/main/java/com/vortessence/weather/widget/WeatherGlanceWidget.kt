package com.vortessence.weather.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.vortessence.weather.MainActivity
import com.vortessence.weather.core.work.WeatherSyncWorker

class WeatherWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherGlanceWidget()
}

/**
 * Zero-argument [ActionCallback] triggered from the widget refresh button.
 * Enqueues a unique WorkManager sync job (never starts a foreground service from background).
 */
class RefreshWeatherWidgetAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val request = OneTimeWorkRequestBuilder<WeatherSyncWorker>()
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build(),
            )
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            WIDGET_MANUAL_SYNC_WORK,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    companion object {
        private const val WIDGET_MANUAL_SYNC_WORK = "weather_widget_manual_refresh"
    }
}

/**
 * Resizable 1x1+ Material 3 Expressive weather widget.
 * - Uses [SizeMode.Responsive] for crisp layouts across 1x1, 2x1, 2x2, and 4x2 spans.
 * - Shares exactly two small procedural bitmaps (shape backdrop + weather glyph) across all
 *   responsive size buckets so RemoteViews deduplicates them well within Android 17's memory cap.
 */
class WeatherGlanceWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(RESPONSIVE_BUCKETS)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Shared across all SizeMode.Responsive buckets during this composition pass,
        // and refreshed automatically when DataStore preferences mutate during an active session.
        var cachedRenderKey: String? = null
        var cachedShapeBitmap: Bitmap? = null
        var cachedGlyphBitmap: Bitmap? = null

        provideContent {
            val prefs = currentState<Preferences>()
            val state = WidgetPrefsKeys.readState(prefs)
            val systemDark = WidgetBitmapRenderer.isSystemDarkMode(context)
            val dayPalette = WidgetBitmapRenderer.resolvePalette(
                context = context,
                theme = state.theme,
                condition = state.condition,
                isDay = state.isDay,
                systemDark = false,
            )
            val nightPalette = WidgetBitmapRenderer.resolvePalette(
                context = context,
                theme = state.theme,
                condition = state.condition,
                isDay = state.isDay,
                systemDark = true,
            )
            val palette = if (systemDark) nightPalette else dayPalette

            val renderKey = "${state.shape.name}|${state.theme.name}|${state.condition.name}|${state.isDay}|$systemDark"
            if ((renderKey != cachedRenderKey) || (cachedGlyphBitmap == null) || ((!palette.isTransparent) && (cachedShapeBitmap == null))) {
                cachedShapeBitmap = if (palette.isTransparent) {
                    null
                } else {
                    WidgetBitmapRenderer.renderShapeBackgroundBitmap(
                        context = context,
                        shape = state.shape,
                        palette = palette,
                    )
                }
                cachedGlyphBitmap = WidgetBitmapRenderer.renderWeatherGlyphBitmap(
                    context = context,
                    condition = state.condition,
                    isDay = state.isDay,
                )
                cachedRenderKey = renderKey
            }

            val shapeBitmap = cachedShapeBitmap
            val glyphBitmap = cachedGlyphBitmap
            val primaryColor = DayNightColorProvider(
                day = Color(dayPalette.primaryTextColor),
                night = Color(nightPalette.primaryTextColor),
            )
            val secondaryColor = DayNightColorProvider(
                day = Color(dayPalette.secondaryTextColor),
                night = Color(nightPalette.secondaryTextColor),
            )
            val containerBgColor = DayNightColorProvider(
                day = Color(dayPalette.containerColor),
                night = Color(nightPalette.containerColor),
            )
            val size = LocalSize.current

            val isWide = size.width >= 130.dp
            val isExtraWide = size.width >= 230.dp
            val isTall = size.height >= 120.dp

            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .clickable(actionStartActivity<MainActivity>()),
                contentAlignment = Alignment.Center,
            ) {
                // For compact/square widgets render the borderless Material 3 Expressive polygon bitmap;
                // for wide rectangular banners use a clean expressive rounded container so the shape never distorts.
                if ((shapeBitmap != null) && ((!isWide) || isTall) && (!isExtraWide)) {
                    Image(
                        provider = ImageProvider(shapeBitmap),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = GlanceModifier.fillMaxSize(),
                    )
                }

                val containerModifier = if ((isWide && (!isTall)) || isExtraWide) {
                    val base = GlanceModifier
                        .fillMaxSize()
                        .cornerRadius(28.dp)
                    if (palette.isTransparent) {
                        base.background(Color.Transparent)
                    } else {
                        base.background(containerBgColor)
                    }
                } else {
                    GlanceModifier.fillMaxSize()
                }

                Box(
                    modifier = containerModifier,
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        isExtraWide && isTall -> Large4x2Layout(
                            state = state,
                            glyphBitmap = glyphBitmap,
                            primaryColor = primaryColor,
                            secondaryColor = secondaryColor,
                        )
                        isWide && isTall -> Square2x2Layout(
                            state = state,
                            glyphBitmap = glyphBitmap,
                            primaryColor = primaryColor,
                            secondaryColor = secondaryColor,
                        )
                        isWide -> Wide2x1Layout(
                            state = state,
                            glyphBitmap = glyphBitmap,
                            primaryColor = primaryColor,
                            secondaryColor = secondaryColor,
                        )
                        else -> Compact1x1Layout(
                            state = state,
                            glyphBitmap = glyphBitmap,
                            primaryColor = primaryColor,
                            secondaryColor = secondaryColor,
                            showPlaceName = size.height >= 84.dp,
                        )
                    }
                }
            }
        }
    }

    override fun onCompositionError(
        context: Context,
        glanceId: GlanceId,
        appWidgetId: Int,
        throwable: Throwable,
    ) {
        val fallback = RemoteViews(context.packageName, android.R.layout.simple_list_item_1).apply {
            setTextViewText(android.R.id.text1, "Weather widget unavailable — tap to open")
        }
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }

    companion object {
        private val SIZE_1X1 = DpSize(58.dp, 58.dp)
        private val SIZE_2X1 = DpSize(140.dp, 64.dp)
        private val SIZE_2X2 = DpSize(140.dp, 140.dp)
        private val SIZE_4X2 = DpSize(250.dp, 140.dp)

        private val RESPONSIVE_BUCKETS = setOf(
            SIZE_1X1,
            SIZE_2X1,
            SIZE_2X2,
            SIZE_4X2,
        )
    }
}

@Composable
private fun Compact1x1Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
    showPlaceName: Boolean,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size(20.dp),
            )
        }
        Text(
            text = state.tempText,
            style = TextStyle(
                color = primaryColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        if (showPlaceName && state.placeName.isNotBlank() && state.hasData) {
            Text(
                text = state.placeName,
                style = TextStyle(
                    color = secondaryColor,
                    fontSize = 9.sp,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Wide2x1Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size(34.dp),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
        }
        Text(
            text = state.tempText,
            style = TextStyle(
                color = primaryColor,
                fontSize = 28.sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(10.dp))
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = state.placeName,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            val detail = listOf(state.conditionLabel, state.hiLoText)
                .filter { it.isNotBlank() }
                .joinToString(" • ")
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = TextStyle(
                        color = secondaryColor,
                        fontSize = 11.sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Square2x2Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = state.placeName,
            style = TextStyle(
                color = secondaryColor,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (glyphBitmap != null) {
                Image(
                    provider = ImageProvider(glyphBitmap),
                    contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                    modifier = GlanceModifier.size(34.dp),
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
            }
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = 32.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
        if (state.conditionLabel.isNotBlank()) {
            Text(
                text = state.conditionLabel,
                style = TextStyle(color = primaryColor, fontSize = 12.sp),
                maxLines = 1,
            )
        }
        val meta = listOf(state.hiLoText, state.precipText)
            .filter { it.isNotBlank() }
            .joinToString(" • ")
        if (meta.isNotBlank()) {
            Spacer(modifier = GlanceModifier.height(2.dp))
            Text(
                text = meta,
                style = TextStyle(color = secondaryColor, fontSize = 11.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Large4x2Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = GlanceModifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyphBitmap != null) {
                Image(
                    provider = ImageProvider(glyphBitmap),
                    contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                    modifier = GlanceModifier.size(38.dp),
                )
                Spacer(modifier = GlanceModifier.width(10.dp))
            }
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = 34.sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.width(12.dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = state.placeName,
                    style = TextStyle(
                        color = primaryColor,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                val sub = listOf(state.conditionLabel, state.feelsText)
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                if (sub.isNotBlank()) {
                    Text(
                        text = sub,
                        style = TextStyle(color = secondaryColor, fontSize = 11.sp),
                        maxLines = 1,
                    )
                }
                if (state.hiLoText.isNotBlank()) {
                    Text(
                        text = state.hiLoText,
                        style = TextStyle(color = secondaryColor, fontSize = 11.sp),
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = "↻",
                style = TextStyle(
                    color = secondaryColor,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = GlanceModifier
                    .padding(6.dp)
                    .semantics { contentDescription = "Refresh weather" }
                    .clickable(actionRunCallback<RefreshWeatherWidgetAction>()),
            )
        }

        if (state.hourlySlots.isNotEmpty()) {
            Spacer(modifier = GlanceModifier.height(10.dp))
            Row(
                modifier = GlanceModifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                state.hourlySlots.take(4).forEach { slot ->
                    Column(
                        modifier = GlanceModifier.defaultWeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = slot.timeLabel,
                            style = TextStyle(color = secondaryColor, fontSize = 11.sp),
                            maxLines = 1,
                        )
                        Text(
                            text = slot.tempLabel,
                            style = TextStyle(
                                color = primaryColor,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}
