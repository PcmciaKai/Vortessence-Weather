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
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.state.GlanceStateDefinition
import androidx.glance.state.PreferencesGlanceStateDefinition
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.vortessence.weather.MainActivity
import kotlin.math.roundToInt

class WeatherPillWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherPillGlanceWidget()
}

/**
 * Dedicated, freely resizable **Pixel Weather Diagonal Pill** widget.
 *
 * Uses [SizeMode.Exact] so the diagonal pill adapts seamlessly to **any** launcher slot width
 * and height (`2×2`, `3×2`, `2×3`, `3×3`, `4×2`, `4×3`, etc.):
 * - Always renders a borderless diagonal stadium sweeping bottom-left to top-right (`/`),
 *   tangent to the slot edges at the exact natural diagonal angle of the resized bounds.
 * - Bold current temperature sits centered inside the top-right lobe (with subtle H/L when wide
 *   enough), while the weather condition glyph anchors the bottom-left lobe.
 * - Honors the user-configurable `sizePercent` slider (`75%..115%`) for slot fill and boldness.
 */
class WeatherPillGlanceWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        // Retain up to 2 aspect-ratio pill masks (portrait & landscape) across recompositions.
        val cachedPillMasks = LinkedHashMap<String, Bitmap>(4, 0.75f, true)
        var cachedGlyphKey: String? = null
        var cachedGlyphBitmap: Bitmap? = null

        provideContent {
            val prefs = currentState<Preferences>()
            val state = WidgetPrefsKeys.readState(prefs)
            val rawSize = LocalSize.current
            val widthDp = rawSize.width.takeIf { it >= 60.dp } ?: 140.dp
            val heightDp = rawSize.height.takeIf { it >= 60.dp } ?: 140.dp

            val maskKey = "${widthDp.value.roundToInt()}x${heightDp.value.roundToInt()}|${state.sizePercent}"
            val pillMask = cachedPillMasks[maskKey] ?: WidgetBitmapRenderer.renderDiagonalPillMaskBitmap(
                context = context,
                widthDp = widthDp.value,
                heightDp = heightDp.value,
                sizePercent = state.sizePercent,
            ).also { bmp ->
                if (cachedPillMasks.size >= 2) {
                    cachedPillMasks.entries.firstOrNull()?.let { cachedPillMasks.remove(it.key) }
                }
                cachedPillMasks[maskKey] = bmp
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

            val glyphBitmap = cachedGlyphBitmap

            WeatherGlanceTheme(mode = state.themeMode) {
                val colors = resolveWidgetGlanceColors(
                    theme = state.theme,
                    condition = state.condition,
                    isDay = state.isDay,
                )
                FreeResizingDiagonalPill(
                    state = state,
                    pillMask = pillMask,
                    glyphBitmap = glyphBitmap,
                    colors = colors,
                    widthDp = widthDp,
                    heightDp = heightDp,
                )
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
            setTextViewText(android.R.id.text1, "Weather pill unavailable — tap to open")
        }
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }
}

/**
 * Renders the borderless diagonal pill filling `[widthDp] × [heightDp]` with temperature centered
 * inside the top-right lobe and weather glyph centered inside the bottom-left lobe.
 */
@Composable
private fun FreeResizingDiagonalPill(
    state: WidgetDisplayState,
    pillMask: Bitmap,
    glyphBitmap: Bitmap?,
    colors: WidgetGlanceColors,
    widthDp: Dp,
    heightDp: Dp,
) {
    val geom = WidgetBitmapRenderer.computeDiagonalPillGeometry(
        width = widthDp.value,
        height = heightDp.value,
        sizePercent = state.sizePercent,
    )
    val lobeDiameter = geom.thickness.dp
    val lobeRadius = geom.cornerRadius.dp
    val showHiLo = (widthDp >= 195.dp) && (heightDp >= 120.dp) && (geom.thickness >= 82f) && state.hiLoText.isNotBlank()
    val showPlace = (geom.thickness >= 124f) && state.placeName.isNotBlank() && state.hasData

    // Weather icon anchored cleanly inside bottom-left lobe (nudged slightly outward to avoid overlap)
    val iconSize = (lobeDiameter * 0.58f).coerceIn(36.dp, 108.dp)
    val iconCenterX = geom.bottomLeftLobeCenterX.dp - (lobeRadius * 0.06f)
    val iconCenterY = geom.bottomLeftLobeCenterY.dp + (lobeRadius * 0.08f)
    val iconStart = (iconCenterX - (iconSize / 2))
        .coerceIn(4.dp, (widthDp - iconSize - 4.dp).coerceAtLeast(4.dp))
    val iconTop = (iconCenterY - (iconSize / 2))
        .coerceIn(4.dp, (heightDp - iconSize - 4.dp).coerceAtLeast(4.dp))

    // Temperature block anchored cleanly inside top-right lobe
    val tempBoxWidth = (lobeDiameter * 1.08f).coerceAtMost((widthDp - 8.dp).coerceAtLeast(48.dp))
    val tempBoxHeight = (lobeDiameter * 0.84f).coerceAtMost((heightDp - 8.dp).coerceAtLeast(40.dp))
    val tempCenterX = geom.topRightLobeCenterX.dp + (lobeRadius * 0.04f)
    val tempCenterY = geom.topRightLobeCenterY.dp - (lobeRadius * 0.08f)
    val tempStart = (tempCenterX - (tempBoxWidth / 2))
        .coerceIn(4.dp, (widthDp - tempBoxWidth - 4.dp).coerceAtLeast(4.dp))
    val tempTop = (tempCenterY - (tempBoxHeight / 2))
        .coerceIn(4.dp, (heightDp - tempBoxHeight - 4.dp).coerceAtLeast(4.dp))

    val tempScaleFactor = if (state.tempText.length >= 5) 0.255f else 0.305f
    val tempFontSp = (geom.thickness * tempScaleFactor).coerceIn(20f, 52f)
    val metaFontSp = (geom.thickness * 0.125f).coerceIn(10.5f, 15f)

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(actionStartActivity<MainActivity>()),
        contentAlignment = Alignment.TopStart,
    ) {
        if (!colors.isTransparent) {
            Image(
                provider = ImageProvider(pillMask),
                contentDescription = null,
                contentScale = ContentScale.FillBounds,
                colorFilter = ColorFilter.tint(colors.container),
                modifier = GlanceModifier.fillMaxSize(),
            )
        }

        // Top-right lobe: current temperature (+ subtle H/L when resized wide)
        Box(
            modifier = GlanceModifier.padding(start = tempStart, top = tempTop),
            contentAlignment = Alignment.TopStart,
        ) {
            Column(
                modifier = GlanceModifier.size(width = tempBoxWidth, height = tempBoxHeight),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = state.tempText,
                    style = TextStyle(
                        color = colors.primaryText,
                        fontSize = tempFontSp.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    maxLines = 1,
                )
                if (showHiLo) {
                    Text(
                        text = state.hiLoText,
                        style = TextStyle(
                            color = colors.secondaryText,
                            fontSize = metaFontSp.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
                if (showPlace) {
                    Text(
                        text = state.placeName,
                        style = TextStyle(
                            color = colors.secondaryText,
                            fontSize = (metaFontSp - 1f).coerceAtLeast(10f).sp,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }

        // Bottom-left lobe: weather condition glyph
        if (glyphBitmap != null) {
            Box(
                modifier = GlanceModifier.padding(start = iconStart, top = iconTop),
                contentAlignment = Alignment.TopStart,
            ) {
                Image(
                    provider = ImageProvider(glyphBitmap),
                    contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                    modifier = GlanceModifier.size(iconSize),
                )
            }
        }
    }
}
