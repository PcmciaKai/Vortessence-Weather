package com.vortessence.weather.widget

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.LocalContext
import androidx.glance.appwidget.cornerRadius
import androidx.glance.color.ColorProvider as DayNightColorProvider
import androidx.glance.color.ColorProviders as GlanceColorProviders
import androidx.glance.color.colorProviders
import androidx.glance.unit.ColorProvider
import com.vortessence.weather.core.model.WeatherCondition

private fun fixedColorProvider(color: Color): ColorProvider =
    DayNightColorProvider(day = color, night = color)

private val NoFill: ColorProvider = fixedColorProvider(Color.Transparent)
private val LegacyWidgetCornerRadius = 20.dp

data class WidgetGlanceColors(
    val container: ColorProvider,
    val primaryText: ColorProvider,
    val secondaryText: ColorProvider,
    val isTransparent: Boolean = false,
)

/**
 * Returns a configuration-scoped [Context] pinned to light (`night = false`) or dark (`night = true`)
 * UI mode, used to resolve Glance's Material You color resources deterministically.
 */
internal fun Context.withNightMode(night: Boolean): Context {
    val config = Configuration(resources.configuration).apply {
        uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
            if (night) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
    }
    return createConfigurationContext(config)
}

/**
 * Glance theme wrapper matching Calendula's `FloretGlanceTheme`:
 * - [WidgetThemeMode.SYSTEM]: keeps Glance's native `GlanceTheme.colors` (`ResourceColorProvider`
 *   backed by `@android:color/system_*` on Android 12+), so wallpaper and dark-mode changes update
 *   live on the home screen with exact pixel-for-pixel Material You parity.
 * - [WidgetThemeMode.LIGHT] / [WidgetThemeMode.DARK]: resolves Glance's exact dynamic roles once
 *   in the requested day/night configuration so pinned widgets match the exact same tones.
 */
@Composable
fun WeatherGlanceTheme(
    mode: WidgetThemeMode,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val baseColors = GlanceTheme.colors
    val colors = when (mode) {
        WidgetThemeMode.SYSTEM -> baseColors
        WidgetThemeMode.LIGHT -> remember(context, baseColors) {
            baseColors.resolvedIn(context.withNightMode(night = false))
        }
        WidgetThemeMode.DARK -> remember(context, baseColors) {
            baseColors.resolvedIn(context.withNightMode(night = true))
        }
    }
    GlanceTheme(colors = colors, content = content)
}

/**
 * Resolves the active widget surface and text [ColorProvider]s inside [WeatherGlanceTheme]
 * using the exact Material You / Calendula token mapping.
 */
@Composable
fun resolveWidgetGlanceColors(
    theme: WidgetBackgroundTheme,
    condition: WeatherCondition,
    isDay: Boolean,
): WidgetGlanceColors {
    val colors = GlanceTheme.colors
    return when (theme) {
        WidgetBackgroundTheme.DYNAMIC -> WidgetGlanceColors(
            container = colors.secondaryContainer,
            primaryText = colors.onSecondaryContainer,
            secondaryText = colors.onSecondaryContainer,
        )
        WidgetBackgroundTheme.SURFACE -> WidgetGlanceColors(
            container = colors.widgetBackground,
            primaryText = colors.onSurface,
            secondaryText = colors.onSurfaceVariant,
        )
        WidgetBackgroundTheme.ACCENT -> WidgetGlanceColors(
            container = colors.primary,
            primaryText = colors.onPrimary,
            secondaryText = colors.onPrimary,
        )
        WidgetBackgroundTheme.WEATHER_TINTED -> {
            val sky = WidgetBitmapRenderer.resolveWeatherTintedPalette(condition, isDay)
            WidgetGlanceColors(
                container = fixedColorProvider(Color(sky.containerColor)),
                primaryText = fixedColorProvider(Color(sky.primaryTextColor)),
                secondaryText = fixedColorProvider(Color(sky.secondaryTextColor)),
            )
        }
        WidgetBackgroundTheme.TRANSPARENT -> WidgetGlanceColors(
            container = NoFill,
            primaryText = colors.onSurface,
            secondaryText = colors.onSurfaceVariant,
            isTransparent = true,
        )
    }
}

/**
 * Applies the platform widget corner radius (`system_app_widget_background_radius`) on Android 12+,
 * matching launcher widgets and Calendula's `WidgetSurface`.
 */
fun GlanceModifier.systemWidgetCornerRadius(): GlanceModifier =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        cornerRadius(android.R.dimen.system_app_widget_background_radius)
    } else {
        cornerRadius(LegacyWidgetCornerRadius)
    }

private fun GlanceColorProviders.resolvedIn(context: Context): GlanceColorProviders {
    fun ColorProvider.fixed(): ColorProvider = fixedColorProvider(getColor(context))
    return colorProviders(
        primary = primary.fixed(),
        onPrimary = onPrimary.fixed(),
        primaryContainer = primaryContainer.fixed(),
        onPrimaryContainer = onPrimaryContainer.fixed(),
        secondary = secondary.fixed(),
        onSecondary = onSecondary.fixed(),
        secondaryContainer = secondaryContainer.fixed(),
        onSecondaryContainer = onSecondaryContainer.fixed(),
        tertiary = tertiary.fixed(),
        onTertiary = onTertiary.fixed(),
        tertiaryContainer = tertiaryContainer.fixed(),
        onTertiaryContainer = onTertiaryContainer.fixed(),
        error = error.fixed(),
        errorContainer = errorContainer.fixed(),
        onError = onError.fixed(),
        onErrorContainer = onErrorContainer.fixed(),
        background = background.fixed(),
        onBackground = onBackground.fixed(),
        surface = surface.fixed(),
        onSurface = onSurface.fixed(),
        surfaceVariant = surfaceVariant.fixed(),
        onSurfaceVariant = onSurfaceVariant.fixed(),
        outline = outline.fixed(),
        inverseOnSurface = inverseOnSurface.fixed(),
        inverseSurface = inverseSurface.fixed(),
        inversePrimary = inversePrimary.fixed(),
        widgetBackground = widgetBackground.fixed(),
    )
}
