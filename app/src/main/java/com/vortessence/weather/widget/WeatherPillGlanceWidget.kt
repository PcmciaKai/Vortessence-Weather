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
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.currentState
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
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
import com.vortessence.weather.MainActivity

class WeatherPillWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = WeatherPillGlanceWidget()
}

/**
 * Freely resizable 2×1+ Pixel-Weather-style pill widget with borderless Material 3 Expressive colors.
 * - Defaults to a sleek 2×1 full-capsule pill (`cornerRadius(100.dp)`).
 * - Scales cleanly when resized wider (3×1, 4×1) or taller (2×2, 4×2).
 * - Uses only a single 72×72 glyph bitmap (~20 KB), staying far below Android 17's RemoteViews memory cap.
 */
class WeatherPillGlanceWidget : GlanceAppWidget() {

    override val stateDefinition: GlanceStateDefinition<*> = PreferencesGlanceStateDefinition

    override val sizeMode: SizeMode = SizeMode.Responsive(RESPONSIVE_BUCKETS)

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        var cachedGlyphKey: String? = null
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
            val isTall = size.height >= 110.dp
            val isExtraWide = size.width >= 240.dp
            val isMediumWide = size.width >= 175.dp

            val radius = if (isTall) 28.dp else 100.dp
            val rootModifier = GlanceModifier
                .fillMaxSize()
                .cornerRadius(radius)
                .let { mod ->
                    if (palette.isTransparent) {
                        mod.background(Color.Transparent)
                    } else {
                        mod.background(containerBgColor)
                    }
                }
                .clickable(actionStartActivity<MainActivity>())

            Box(
                modifier = rootModifier,
                contentAlignment = Alignment.Center,
            ) {
                when {
                    isTall && isExtraWide -> PillExpanded4x2Layout(
                        state = state,
                        glyphBitmap = glyphBitmap,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                    )
                    isTall -> PillSquare2x2Layout(
                        state = state,
                        glyphBitmap = glyphBitmap,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                    )
                    isExtraWide -> PillWide4x1Layout(
                        state = state,
                        glyphBitmap = glyphBitmap,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                    )
                    isMediumWide -> PillWide3x1Layout(
                        state = state,
                        glyphBitmap = glyphBitmap,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                    )
                    else -> PillCompact2x1Layout(
                        state = state,
                        glyphBitmap = glyphBitmap,
                        primaryColor = primaryColor,
                        secondaryColor = secondaryColor,
                    )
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
            setTextViewText(android.R.id.text1, "Weather pill unavailable — tap to open")
        }
        AppWidgetManager.getInstance(context).updateAppWidget(appWidgetId, fallback)
    }

    companion object {
        private val SIZE_2X1 = DpSize(118.dp, 56.dp)
        private val SIZE_3X1 = DpSize(186.dp, 56.dp)
        private val SIZE_4X1 = DpSize(256.dp, 56.dp)
        private val SIZE_2X2 = DpSize(130.dp, 118.dp)
        private val SIZE_4X2 = DpSize(256.dp, 118.dp)

        private val RESPONSIVE_BUCKETS = setOf(
            SIZE_2X1,
            SIZE_3X1,
            SIZE_4X1,
            SIZE_2X2,
            SIZE_4X2,
        )
    }
}

@Composable
private fun PillCompact2x1Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size(28.dp),
            )
            Spacer(modifier = GlanceModifier.width(6.dp))
        }
        Column(modifier = GlanceModifier.defaultWeight()) {
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = 18.sp,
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
                        fontSize = 10.sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PillWide3x1Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
) {
    Row(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (glyphBitmap != null) {
            Image(
                provider = ImageProvider(glyphBitmap),
                contentDescription = state.conditionLabel.ifBlank { state.condition.label },
                modifier = GlanceModifier.size(32.dp),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
        }
        Text(
            text = state.tempText,
            style = TextStyle(
                color = primaryColor,
                fontSize = 24.sp,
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
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
            )
            val detail = state.hiLoText.ifBlank { state.conditionLabel }
            if (detail.isNotBlank()) {
                Text(
                    text = detail,
                    style = TextStyle(
                        color = secondaryColor,
                        fontSize = 10.sp,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun PillWide4x1Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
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
                modifier = GlanceModifier.size(34.dp),
            )
            Spacer(modifier = GlanceModifier.width(8.dp))
        }
        Text(
            text = state.tempText,
            style = TextStyle(
                color = primaryColor,
                fontSize = 24.sp,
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
        if (state.hourlySlots.isNotEmpty()) {
            Spacer(modifier = GlanceModifier.width(6.dp))
            state.hourlySlots.take(2).forEach { slot ->
                Column(
                    modifier = GlanceModifier.padding(horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = slot.timeLabel,
                        style = TextStyle(color = secondaryColor, fontSize = 10.sp),
                        maxLines = 1,
                    )
                    Text(
                        text = slot.tempLabel,
                        style = TextStyle(
                            color = primaryColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun PillSquare2x2Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .padding(14.dp),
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
                    modifier = GlanceModifier.size(32.dp),
                )
                Spacer(modifier = GlanceModifier.width(6.dp))
            }
            Text(
                text = state.tempText,
                style = TextStyle(
                    color = primaryColor,
                    fontSize = 26.sp,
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
                style = TextStyle(color = secondaryColor, fontSize = 10.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun PillExpanded4x2Layout(
    state: WidgetDisplayState,
    glyphBitmap: Bitmap?,
    primaryColor: ColorProvider,
    secondaryColor: ColorProvider,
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
                    modifier = GlanceModifier.size(36.dp),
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
                                fontSize = 12.sp,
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
