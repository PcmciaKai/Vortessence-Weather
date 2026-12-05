package com.vortessence.weather.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.glance.ColorFilter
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
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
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
 * Resizable 1×1+ Material 3 Expressive weather widget.
 * - Uses [WeatherGlanceTheme] with live Glance Material You roles (`GlanceTheme.colors`) so colors
 *   match Calendula and other Material You widgets bit-for-bit across wallpaper and day/night changes.
 * - Renders expressive polygons at 1×1 and 2×2, full horizontal capsules (`cornerRadius(100.dp)`)
 *   at 2×1 / 3×1 / 4×1, and a rich rounded forecast card at 4×2.
 * - Honors the user-configurable `sizePercent` slider (`75%..115%`) for slot fill and content scale.
 */
class WeatherGlanceWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(RESPONSIVE_BUCKETS)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        var cachedShapeKey: String? = null
        var cachedShapeMask: Bitmap? = null
        var cachedGlyphKey: String? = null
        var cachedGlyphBitmap: Bitmap? = null

        provideContent {
            val prefs = currentState<Preferences>()
            val state = WidgetPrefsKeys.readState(prefs)

            val shapeKey = "${state.shape.name}|${state.sizePercent}"
            if ((shapeKey != cachedShapeKey) || (cachedShapeMask == null)) {
                cachedShapeMask = WidgetBitmapRenderer.renderShapeMaskBitmap(
                    context = context,
                    shape = state.shape,
                    sizePercent = state.sizePercent,
                )
                cachedShapeKey = shapeKey
            }

            val glyphKey = "${state.condition.name}|${state.isDay}"
            if ((glyphKey != cachedGlyphKey) || (cachedGlyphBitmap == null)) {
                cachedGlyphBitmap = WidgetBitmapRenderer.renderWeatherGlyphBitmap(
                    context = context,
                    condition = state.condition,
                    isDay = state.isDay,
                )
                cachedGlyphKey = glyphKey
            }

            val shapeMask = cachedShapeMask
            val glyphBitmap = cachedGlyphBitmap

            WeatherGlanceTheme(mode = state.themeMode) {
                val colors = resolveWidgetGlanceColors(
                    theme = state.theme,
                    condition = state.condition,
                    isDay = state.isDay,
                )
                val size = LocalSize.current
                val isWide = size.width >= 115.dp
                val isMediumWide = size.width >= 185.dp
                val isExtraWide = size.width >= 245.dp
                val isTall = size.height >= 115.dp
                val isSingleRowPill = isWide && (!isTall)
                val useCardSurface = isExtraWide && isTall
                val useShapeBackdrop = (!isSingleRowPill) && (!useCardSurface)

                val contentScale = (state.sizePercent / 100f).coerceIn(0.85f, 1.15f)
                val outerInsetDp: Dp = if (state.sizePercent <= 100) {
                    (((100 - state.sizePercent) * 0.30f) + 2f).dp
                } else {
                    (2f - ((state.sizePercent - 100) * 0.133f)).coerceAtLeast(0f).dp
                }

                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .clickable(actionStartActivity<MainActivity>()),
                    contentAlignment = Alignment.Center,
                ) {
                    if (useShapeBackdrop && (!colors.isTransparent) && (shapeMask != null)) {
                        val minDim = minOf(size.width.value, size.height.value).coerceAtLeast(1f)
                        val maxDim = maxOf(size.width.value, size.height.value)
                        val shapeScaleMode = if ((state.sizePercent > 102) && ((maxDim / minDim) <= 1.32f)) {
                            ContentScale.FillBounds
                        } else {
                            ContentScale.Fit
                        }
                        Image(
                            provider = ImageProvider(shapeMask),
                            contentDescription = null,
                            contentScale = shapeScaleMode,
                            colorFilter = ColorFilter.tint(colors.container),
                            modifier = GlanceModifier.fillMaxSize(),
                        )
                    }

                    // Outer padding box shrinks the pill/card background cleanly inside the launcher slot
                    // (in Glance, padding on the same Box as background pads children rather than the fill).
                    val outerSurfacePadding = if (isSingleRowPill || useCardSurface) outerInsetDp else 0.dp
                    val surfaceModifier = when {
                        isSingleRowPill -> GlanceModifier
                            .fillMaxSize()
                            .appWidgetBackground()
                            .cornerRadius(100.dp)
                            .background(colors.container)
                        useCardSurface -> GlanceModifier
                            .fillMaxSize()
                            .appWidgetBackground()
                            .systemWidgetCornerRadius()
                            .background(colors.container)
                        else -> GlanceModifier.fillMaxSize()
                    }

                    Box(
                        modifier = GlanceModifier
                            .fillMaxSize()
                            .padding(outerSurfacePadding),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = surfaceModifier,
                            contentAlignment = Alignment.Center,
                        ) {
                            when {
                                useCardSurface -> Large4x2Layout(
                                    state = state,
                                    glyphBitmap = glyphBitmap,
                                    primaryColor = colors.primaryText,
                                    secondaryColor = colors.secondaryText,
                                    contentScale = contentScale,
                                )
                                isWide && isTall -> Square2x2Layout(
                                    state = state,
                                    glyphBitmap = glyphBitmap,
                                    primaryColor = colors.primaryText,
                                    secondaryColor = colors.secondaryText,
                                    contentScale = contentScale,
                                )
                                isSingleRowPill && isExtraWide -> Wide4x1PillLayout(
                                    state = state,
                                    glyphBitmap = glyphBitmap,
                                    primaryColor = colors.primaryText,
                                    secondaryColor = colors.secondaryText,
                                    contentScale = contentScale,
                                )
                                isSingleRowPill && isMediumWide -> Wide3x1PillLayout(
                                    state = state,
                                    glyphBitmap = glyphBitmap,
                                    primaryColor = colors.primaryText,
                                    secondaryColor = colors.secondaryText,
                                    contentScale = contentScale,
                                )
                                isSingleRowPill -> Compact2x1PillLayout(
                                    state = state,
                                    glyphBitmap = glyphBitmap,
                                    primaryColor = colors.primaryText,
                                    secondaryColor = colors.secondaryText,
                                    contentScale = contentScale,
                                )
                                else -> Compact1x1Layout(
                                    state = state,
                                    glyphBitmap = glyphBitmap,
                                    primaryColor = colors.primaryText,
                                    secondaryColor = colors.secondaryText,
                                    showPlaceName = size.height >= 84.dp,
                                    contentScale = contentScale,
                                )
                            }
                        }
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
        private val SIZE_2X1 = DpSize(124.dp, 58.dp)
        private val SIZE_3X1 = DpSize(192.dp, 58.dp)
        private val SIZE_4X1 = DpSize(256.dp, 58.dp)
        private val SIZE_2X2 = DpSize(140.dp, 140.dp)
        private val SIZE_4X2 = DpSize(256.dp, 140.dp)

        private val RESPONSIVE_BUCKETS = setOf(
            SIZE_1X1,
            SIZE_2X1,
            SIZE_3X1,
            SIZE_4X1,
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
    contentScale: Float,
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
                modifier = GlanceModifier.size((20f * contentScale).dp),
            )
        }
        Text(
            text = state.tempText,
            style = TextStyle(
                color = primaryColor,
                fontSize = (15f * contentScale).sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        if (showPlaceName && state.placeName.isNotBlank() && state.hasData) {
            Text(
                text = state.placeName,
                style = TextStyle(
                    color = secondaryColor,
                    fontSize = (9f * contentScale).sp,
                ),
                maxLines = 1,
            )
        }
    }
}

/**
 * Clean 2×1 full-capsule pill: stacks temperature and location/condition beside the weather glyph
 * so location text never gets squeezed or clipped on compact 2-column cells.
 */
@Composable
private fun Compact2x1PillLayout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
    contentScale: Float,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size((28f * contentScale).coerceIn(22f, 34f).dp),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
        }
        Column(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = (18.5f * contentScale).coerceIn(15.5f, 21f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            val subtitle = state.placeName.ifBlank { state.conditionLabel }
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = TextStyle(
                        color = secondaryColor,
                        fontSize = (10.5f * contentScale).coerceIn(9.5f, 12f).sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 3×1 full-capsule pill: icon + temperature alongside cleanly stacked location and condition.
 */
@Composable
private fun Wide3x1PillLayout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
    contentScale: Float,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size((30f * contentScale).coerceIn(24f, 36f).dp),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
        }
        Text(
            text = state.tempText,
            style = TextStyle(
                color = primaryColor,
                fontSize = (22f * contentScale).coerceIn(18f, 26f).sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(10.dp))
        Column(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.placeName,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = (12f * contentScale).coerceIn(10.5f, 14f).sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            val detail = state.conditionLabel.ifBlank { state.hiLoText }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = TextStyle(
                        color = secondaryColor,
                        fontSize = (10.5f * contentScale).coerceIn(9.5f, 12.5f).sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 4×1 full-capsule pill: icon + bold temperature + location + condition & High/Low.
 */
@Composable
private fun Wide4x1PillLayout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
    contentScale: Float,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size((34f * contentScale).coerceIn(28f, 40f).dp),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
        }
        Text(
            text = state.tempText,
            style = TextStyle(
                color = primaryColor,
                fontSize = (25f * contentScale).coerceIn(21f, 29f).sp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(12.dp))
        Column(
            modifier = GlanceModifier.defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.placeName,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = (13f * contentScale).coerceIn(11.5f, 15f).sp,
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
                        fontSize = (11f * contentScale).coerceIn(10f, 13f).sp,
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
    contentScale: Float,
) {
    val pad = (16f / contentScale).coerceIn(10f, 20f).dp
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(pad),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = state.placeName,
            style = TextStyle(
                color = secondaryColor,
                fontSize = (12f * contentScale).sp,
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
                    modifier = GlanceModifier.size((34f * contentScale).dp),
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
            }
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = (31f * contentScale).sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
        }
        if (state.conditionLabel.isNotBlank()) {
            Text(
                text = state.conditionLabel,
                style = TextStyle(color = primaryColor, fontSize = (12f * contentScale).sp),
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
                style = TextStyle(color = secondaryColor, fontSize = (11f * contentScale).sp),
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
    contentScale: Float,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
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
                    modifier = GlanceModifier.size((38f * contentScale).coerceIn(32f, 44f).dp),
                )
                Spacer(modifier = GlanceModifier.width(10.dp))
            }
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = (33f * contentScale).coerceIn(28f, 38f).sp,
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
                        fontSize = (14f * contentScale).coerceIn(12f, 16f).sp,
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
                        style = TextStyle(color = secondaryColor, fontSize = (11f * contentScale).sp),
                        maxLines = 1,
                    )
                }
                if (state.hiLoText.isNotBlank()) {
                    Text(
                        text = state.hiLoText,
                        style = TextStyle(color = secondaryColor, fontSize = (11f * contentScale).sp),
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
                            style = TextStyle(color = secondaryColor, fontSize = (11f * contentScale).sp),
                            maxLines = 1,
                        )
                        Text(
                            text = slot.tempLabel,
                            style = TextStyle(
                                color = primaryColor,
                                fontSize = (13f * contentScale).sp,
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
