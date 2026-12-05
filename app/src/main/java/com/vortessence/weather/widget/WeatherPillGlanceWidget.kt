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
 * Uses [SizeMode.Exact] with edge-anchored semicircular lobe boxes (`Alignment.TopEnd` for
 * temperature and `Alignment.BottomStart` for the weather glyph), guaranteeing dead-center
 * alignment inside both ends of the diagonal pill across any launcher grid and aspect ratio.
 */
class WeatherPillGlanceWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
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
 * Renders the plump diagonal pill filling `[widthDp] × [heightDp]` with bold Pixel-Weather-scale
 * temperature centered inside the top-right cap (`Alignment.TopEnd`) and weather glyph centered
 * inside the bottom-left cap (`Alignment.BottomStart`).
 *
 * Edge-anchoring directly to `TopEnd` and `BottomStart` by `(marginX, marginY)` ensures zero drift
 * even when a launcher inflates the widget host slightly wider or taller than `LocalSize.current`.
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
    // Symmetric outer container padding scales the pill uniformly around the exact center of the
    // launcher's bounding box across 50%..125% without drifting when the launcher stretches the host.
    val fillFrac = WidgetBitmapRenderer.computeSlotFillFraction(state.sizePercent)
    val padFrac = (1f - fillFrac) * 0.5f
    val outerPadX = (widthDp.value * padFrac).dp
    val outerPadY = (heightDp.value * padFrac).dp
    // Keep innerWidthDp / innerHeightDp strictly proportional to the padded inner container so
    // lobeDiameter and margins match pillMask 1:1 even on 1-row widgets scaled down to 50%.
    val innerWidthDp = (widthDp.value * fillFrac).coerceAtLeast(16f).dp
    val innerHeightDp = (heightDp.value * fillFrac).coerceAtLeast(16f).dp

    val geom = WidgetBitmapRenderer.computeDiagonalPillGeometry(
        width = innerWidthDp.value,
        height = innerHeightDp.value,
        sizePercent = state.sizePercent,
    )
    val lobeDiameter = geom.thickness.dp
    val innerMarginX = geom.marginX.dp
    val innerMarginY = geom.marginY.dp

    // Spacious diagonal span lets icon & text scale even bolder without risking overlap.
    val isSpaciousSpan = geom.centerDistance >= (geom.thickness * 0.85f)
    val showHiLo = (innerWidthDp >= 185.dp) && (innerHeightDp >= 125.dp) && (geom.thickness >= 90f) && state.hiLoText.isNotBlank()
    val showPlace = (geom.thickness >= 126f) && state.placeName.isNotBlank() && state.hasData

    // Bold weather glyph centered dead-on inside the bottom-left semicircular cap, bounded by both
    // cap diameter and inter-cap separation so it never overlaps the temperature at any size.
    val iconByCap = geom.thickness * (if (isSpaciousSpan) 0.72f else 0.68f)
    val iconBySpan = geom.centerDistance * 0.68f
    val iconSize = minOf(iconByCap, iconBySpan).coerceIn(14f, 124f).dp

    // Keep the temperature box symmetric with the top-right semicircular cap (lobeDiameter × lobeDiameter)
    // for typical temperatures (<= 4 chars like "5°C", "21°C") so text stays dead-centered on C_TR.
    val tempWidthFactor = if (state.tempText.length >= 5) 1.10f else 1.0f
    val tempBoxWidth = (lobeDiameter * tempWidthFactor).coerceAtMost((innerWidthDp - (innerMarginX * 2)).coerceAtLeast(16.dp))
    val tempBoxHeight = lobeDiameter.coerceAtMost((innerHeightDp - (innerMarginY * 2)).coerceAtLeast(16.dp))

    val baseTempRatio = when {
        state.tempText.length >= 5 -> if (isSpaciousSpan) 0.34f else 0.31f
        state.tempText.length == 4 -> if (isSpaciousSpan) 0.39f else 0.36f
        else -> if (isSpaciousSpan) 0.44f else 0.41f
    }
    val tempByCap = geom.thickness * baseTempRatio
    val tempBySpan = geom.centerDistance * 0.40f
    val tempFontSp = minOf(tempByCap, tempBySpan).coerceIn(10f, 56f)
    val metaFontSp = (geom.thickness * 0.13f).coerceIn(10f, 16f)

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .clickable(actionStartActivity<MainActivity>())
            .padding(horizontal = outerPadX, vertical = outerPadY),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = GlanceModifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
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

            // Top-right semicircular cap: dead-centered on C_TR, anchored directly to inner TopEnd
            Box(
                modifier = GlanceModifier
                    .fillMaxSize()
                    .padding(top = innerMarginY, end = innerMarginX),
                contentAlignment = Alignment.TopEnd,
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
                                fontSize = (metaFontSp - 1f).coerceAtLeast(9.5f).sp,
                            ),
                            maxLines = 1,
                        )
                    }
                }
            }

            // Bottom-left semicircular cap: dead-centered on C_BL, anchored directly to inner BottomStart
            if (glyphBitmap != null) {
                Box(
                    modifier = GlanceModifier
                        .fillMaxSize()
                        .padding(start = innerMarginX, bottom = innerMarginY),
                    contentAlignment = Alignment.BottomStart,
                ) {
                    Box(
                        modifier = GlanceModifier.size(lobeDiameter),
                        contentAlignment = Alignment.Center,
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
    }
}
