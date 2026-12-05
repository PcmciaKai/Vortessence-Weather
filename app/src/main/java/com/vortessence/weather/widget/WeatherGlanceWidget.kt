package com.vortessence.weather.widget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.graphics.Bitmap
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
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
 * - Uses [SizeMode.Exact] so every grid proportion (1×1, 2×1 pill, 3×1 pill, 2×2 shape, 4×2 card)
 *   sizes its content generously for the launcher's actual slot bounds.
 * - Expressive shapes always preserve uniform 1:1 proportions (`ContentScale.Fit`) and scale
 *   equally in X and Y via the user's `sizePercent` slider (`50%..125%`).
 */
class WeatherGlanceWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        var cachedShapeKey: String? = null
        var cachedShapeMask: Bitmap? = null
        var cachedGlyphKey: String? = null
        var cachedGlyphBitmap: Bitmap? = null

        provideContent {
            val prefs = currentState<Preferences>()
            val state = WidgetPrefsKeys.readState(prefs)

            val shapeKey = state.shape.name
            if ((shapeKey != cachedShapeKey) || (cachedShapeMask == null)) {
                cachedShapeMask = WidgetBitmapRenderer.renderShapeMaskBitmap(
                    context = context,
                    shape = state.shape,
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
                val rawSize = LocalSize.current
                val widthDp = rawSize.width.takeIf { it >= 44.dp } ?: 72.dp
                val heightDp = rawSize.height.takeIf { it >= 44.dp } ?: 72.dp

                val isWide = widthDp >= 118.dp
                val isMediumWide = widthDp >= 195.dp
                val isExtraWide = widthDp >= 250.dp
                val isTall = heightDp >= 132.dp
                val isSingleRowPill = isWide && (!isTall) && (widthDp >= (heightDp * 1.22f))
                val useCardSurface = isExtraWide && isTall
                val useShapeBackdrop = (!isSingleRowPill) && (!useCardSurface)

                // Symmetric outer slot padding keeps the widget mathematically dead-centered in the
                // launcher's bounding box across the entire 50%..125% size slider range.
                val fillFrac = WidgetBitmapRenderer.computeSlotFillFraction(state.sizePercent)
                val padFrac = (1f - fillFrac) * 0.5f
                val outerPadX = (widthDp.value * padFrac).dp
                val outerPadY = (heightDp.value * padFrac).dp
                val innerWidthDp = (widthDp.value * fillFrac).coerceAtLeast(36f).dp
                val innerHeightDp = (heightDp.value * fillFrac).coerceAtLeast(36f).dp
                val contentScale = (fillFrac / 0.88f).coerceIn(0.56f, 1.14f)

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
                        .clickable(actionStartActivity<MainActivity>())
                        .padding(horizontal = outerPadX, vertical = outerPadY),
                    contentAlignment = Alignment.Center,
                ) {
                    // Expressive shape backdrop always preserves uniform 1:1 proportions (ContentScale.Fit)
                    // inside the symmetrically padded box so shrinking never distorts or drifts off-center.
                    if (useShapeBackdrop && (!colors.isTransparent) && (shapeMask != null)) {
                        Image(
                            provider = ImageProvider(shapeMask),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            colorFilter = ColorFilter.tint(colors.container),
                            modifier = GlanceModifier.fillMaxSize(),
                        )
                    }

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
                                shapeDiameterDp = minOf(innerWidthDp, innerHeightDp),
                            )
                            isSingleRowPill && isExtraWide -> Wide4x1PillLayout(
                                state = state,
                                glyphBitmap = glyphBitmap,
                                primaryColor = colors.primaryText,
                                secondaryColor = colors.secondaryText,
                                widthDp = innerWidthDp,
                                heightDp = innerHeightDp,
                            )
                            isSingleRowPill && isMediumWide -> Wide3x1PillLayout(
                                state = state,
                                glyphBitmap = glyphBitmap,
                                primaryColor = colors.primaryText,
                                secondaryColor = colors.secondaryText,
                                widthDp = innerWidthDp,
                                heightDp = innerHeightDp,
                            )
                            isSingleRowPill -> Compact2x1PillLayout(
                                state = state,
                                glyphBitmap = glyphBitmap,
                                primaryColor = colors.primaryText,
                                secondaryColor = colors.secondaryText,
                                widthDp = innerWidthDp,
                                heightDp = innerHeightDp,
                            )
                            else -> Compact1x1Layout(
                                state = state,
                                glyphBitmap = glyphBitmap,
                                primaryColor = colors.primaryText,
                                secondaryColor = colors.secondaryText,
                                shapeDiameterDp = minOf(innerWidthDp, innerHeightDp),
                            )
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
}

@Composable
private fun Compact1x1Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
    shapeDiameterDp: Dp,
) {
    val safeFracs = WidgetBitmapRenderer.shapeSafeContentBoxFractions(state.shape)
    val safeW = (shapeDiameterDp.value * safeFracs.first).coerceAtLeast(24f)
    val safeH = (shapeDiameterDp.value * safeFracs.second).coerceAtLeast(24f)
    val safeMin = minOf(safeW, safeH)
    val showPlaceName = (safeMin >= 64f) && state.placeName.isNotBlank() && state.hasData

    // Scale icon + temperature strictly within safeH (accounting for ~1.35× font line height)
    // so text never clips vertically even on a 1×1 Clover/Pill scaled down to 50%.
    val iconSize = (safeMin * (if (showPlaceName) 0.34f else 0.38f)).coerceIn(9.5f, 30f).dp
    val tempSp = (safeMin * (if (showPlaceName) 0.22f else 0.25f)).coerceIn(8.5f, 20f).sp

    Box(
        modifier = GlanceModifier.size(width = safeW.dp, height = safeH.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 1.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (glyphBitmap != null) {
                Image(
                    provider = ImageProvider(glyphBitmap),
                    contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                    modifier = GlanceModifier.size(iconSize),
                )
            }
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = tempSp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            if (showPlaceName) {
                Text(
                    text = state.placeName,
                    style = TextStyle(
                        color = secondaryColor,
                        fontSize = (safeMin * 0.145f).coerceIn(8.5f, 11f).sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Centered 2×1 full-capsule pill: scales icon, temperature, and location proportionally to the
 * actual inner pill dimensions so it fills the capsule cleanly at every size (50%..125%).
 */
@Composable
private fun Compact2x1PillLayout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
    widthDp: Dp,
    heightDp: Dp,
) {
    val pillRef = minOf(heightDp.value, widthDp.value * 0.56f)
    val iconSize = (pillRef * 0.46f).coerceIn(18f, 52f).dp
    val tempSp = (pillRef * 0.30f).coerceIn(13f, 32f).sp
    val subtitleSp = (pillRef * 0.145f).coerceIn(9f, 16f).sp
    val padH = (pillRef * 0.16f).coerceIn(6f, 16f).dp
    val gap = (pillRef * 0.11f).coerceIn(4f, 10f).dp

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size(iconSize),
            )
            Spacer(modifier = GlanceModifier.width(gap))
        }
        Column(
            horizontalAlignment = Alignment.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = tempSp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            val subtitle = state.placeName.ifBlank { state.conditionLabel }
            if (subtitle.isNotBlank() && (pillRef >= 42f)) {
                Text(
                    text = subtitle,
                    style = TextStyle(
                        color = secondaryColor,
                        fontSize = subtitleSp,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Centered 3×1 full-capsule pill: generous icon + temperature alongside location and condition.
 */
@Composable
private fun Wide3x1PillLayout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
    widthDp: Dp,
    heightDp: Dp,
) {
    val pillRef = minOf(heightDp.value, widthDp.value * 0.42f)
    val iconSize = (pillRef * 0.46f).coerceIn(20f, 52f).dp
    val tempSp = (pillRef * 0.32f).coerceIn(14f, 34f).sp
    val placeSp = (pillRef * 0.155f).coerceIn(9.5f, 16f).sp
    val detailSp = (pillRef * 0.13f).coerceIn(8.5f, 14f).sp
    val padH = (pillRef * 0.18f).coerceIn(8f, 18f).dp

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size(iconSize),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
        }
        Text(
            text = state.tempText,
            style = TextStyle(
                color = primaryColor,
                fontSize = tempSp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(10.dp))
        Column(
            horizontalAlignment = Alignment.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.placeName,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = placeSp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            val detail = state.conditionLabel.ifBlank { state.hiLoText }
            if (detail.isNotBlank() && (pillRef >= 44f)) {
                Text(
                    text = detail,
                    style = TextStyle(
                        color = secondaryColor,
                        fontSize = detailSp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Centered 4×1 full-capsule pill: icon + bold temperature + location + condition & High/Low.
 */
@Composable
private fun Wide4x1PillLayout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
    widthDp: Dp,
    heightDp: Dp,
) {
    val pillRef = minOf(heightDp.value, widthDp.value * 0.34f)
    val iconSize = (pillRef * 0.48f).coerceIn(22f, 54f).dp
    val tempSp = (pillRef * 0.34f).coerceIn(15f, 36f).sp
    val placeSp = (pillRef * 0.16f).coerceIn(10f, 17f).sp
    val detailSp = (pillRef * 0.135f).coerceIn(9f, 14.5f).sp
    val padH = (pillRef * 0.20f).coerceIn(10f, 20f).dp

    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size(iconSize),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
        }
        Text(
            text = state.tempText,
            style = TextStyle(
                color = primaryColor,
                fontSize = tempSp,
                fontWeight = FontWeight.Bold,
            ),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(12.dp))
        Column(
            horizontalAlignment = Alignment.Start,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.placeName,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = placeSp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            val detail = listOf(state.conditionLabel, state.hiLoText)
                .filter { it.isNotBlank() }
                .joinToString(" • ")
            if (detail.isNotBlank() && (pillRef >= 46f)) {
                Text(
                    text = detail,
                    style = TextStyle(
                        color = secondaryColor,
                        fontSize = detailSp,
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
    shapeDiameterDp: Dp,
) {
    val safeFracs = WidgetBitmapRenderer.shapeSafeContentBoxFractions(state.shape)
    val safeW = (shapeDiameterDp.value * safeFracs.first).coerceAtLeast(48f)
    val safeH = (shapeDiameterDp.value * safeFracs.second).coerceAtLeast(48f)
    val safeMin = minOf(safeW, safeH)

    val iconSize = (safeMin * 0.28f).coerceIn(16f, 38f).dp
    val tempSp = (safeMin * 0.25f).coerceIn(14f, 34f).sp
    val labelSp = (safeMin * 0.11f).coerceIn(8.5f, 13f).sp
    val metaSp = (safeMin * 0.10f).coerceIn(8f, 11.5f).sp
    val showCondition = (safeH >= 74f) && state.conditionLabel.isNotBlank()
    val meta = listOf(state.hiLoText, state.precipText)
        .filter { it.isNotBlank() }
        .joinToString(" • ")
    val showMeta = (safeH >= 90f) && meta.isNotBlank()

    Box(
        modifier = GlanceModifier.size(width = safeW.dp, height = safeH.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = GlanceModifier
                .fillMaxSize()
                .padding(horizontal = 4.dp, vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = state.placeName,
                style = TextStyle(
                    color = secondaryColor,
                    fontSize = labelSp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (glyphBitmap != null) {
                    Image(
                        provider = ImageProvider(glyphBitmap),
                        contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                        modifier = GlanceModifier.size(iconSize),
                    )
                    Spacer(modifier = GlanceModifier.width(4.dp))
                }
                Text(
                    text = state.tempText,
                    style = TextStyle(
                        color = primaryColor,
                        fontSize = tempSp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
            }
            if (showCondition) {
                Text(
                    text = state.conditionLabel,
                    style = TextStyle(color = primaryColor, fontSize = labelSp),
                    maxLines = 1,
                )
            }
            if (showMeta) {
                Spacer(modifier = GlanceModifier.height(1.dp))
                Text(
                    text = meta,
                    style = TextStyle(color = secondaryColor, fontSize = metaSp),
                    maxLines = 1,
                )
            }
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
    val padH = (16f * contentScale).coerceIn(8f, 18f).dp
    val padV = (12f * contentScale).coerceIn(6f, 14f).dp
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = padH, vertical = padV),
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
                    modifier = GlanceModifier.size((38f * contentScale).coerceIn(22f, 46f).dp),
                )
                Spacer(modifier = GlanceModifier.width((10f * contentScale).coerceIn(5f, 12f).dp))
            }
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = (33f * contentScale).coerceIn(20f, 38f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                maxLines = 1,
            )
            Spacer(modifier = GlanceModifier.width((12f * contentScale).coerceIn(6f, 14f).dp))
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    text = state.placeName,
                    style = TextStyle(
                        color = primaryColor,
                        fontSize = (14f * contentScale).coerceIn(10f, 16f).sp,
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
                        style = TextStyle(color = secondaryColor, fontSize = (11f * contentScale).coerceIn(8.5f, 13f).sp),
                        maxLines = 1,
                    )
                }
                if (state.hiLoText.isNotBlank()) {
                    Text(
                        text = state.hiLoText,
                        style = TextStyle(color = secondaryColor, fontSize = (11f * contentScale).coerceIn(8.5f, 13f).sp),
                        maxLines = 1,
                    )
                }
            }
            Text(
                text = "↻",
                style = TextStyle(
                    color = secondaryColor,
                    fontSize = (18f * contentScale).coerceIn(13f, 20f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = GlanceModifier
                    .padding(4.dp)
                    .semantics { contentDescription = "Refresh weather" }
                    .clickable(actionRunCallback<RefreshWeatherWidgetAction>()),
            )
        }

        if (state.hourlySlots.isNotEmpty()) {
            Spacer(modifier = GlanceModifier.height((10f * contentScale).coerceIn(4f, 12f).dp))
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
                            style = TextStyle(color = secondaryColor, fontSize = (11f * contentScale).coerceIn(8.5f, 13f).sp),
                            maxLines = 1,
                        )
                        Text(
                            text = slot.tempLabel,
                            style = TextStyle(
                                color = primaryColor,
                                fontSize = (13f * contentScale).coerceIn(9.5f, 15f).sp,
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
