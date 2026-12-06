package com.vortessence.weather.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.view.WindowManager
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withRotation
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.pill
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import com.vortessence.weather.core.model.WeatherCondition
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Memory-safe procedural bitmap renderer for borderless Material 3 Expressive widget shapes,
 * the free-resizing Pixel Weather diagonal pill mask, and vector weather glyphs.
 * Enforces Android 17 (API 37) RemoteViews bitmap memory cap (`6 * W * H`) while keeping total IPC
 * bitmap footprint compact across all widget sizes.
 */
object WidgetBitmapRenderer {

    private const val SHAPE_TARGET_PX = 240
    private const val GLYPH_TARGET_PX = 128
    private const val DISTINCT_WIDGET_BITMAPS = 3

    data class WidgetPalette(
        val containerColor: Int,
        val primaryTextColor: Int,
        val secondaryTextColor: Int,
        val isTransparent: Boolean = false,
    )

    internal data class DiagonalPillGeometry(
        val centerX: Float,
        val centerY: Float,
        val marginX: Float,
        val marginY: Float,
        val length: Float,
        val thickness: Float,
        val cornerRadius: Float,
        val centerDistance: Float,
        val rotationDegrees: Float,
        val topRightLobeCenterX: Float,
        val topRightLobeCenterY: Float,
        val bottomLeftLobeCenterX: Float,
        val bottomLeftLobeCenterY: Float,
    )

    /**
     * Maps the user's `sizePercent` slider (`50%..125%`) to the exact fraction of the launcher
     * widget bounding box filled by the widget surface (`0.50..1.00`):
     * - `50%`  -> `0.50` (half slot width/height, symmetrically centered)
     * - `100%` -> `0.88` (comfortable default breathing room)
     * - `125%` -> `1.00` (full edge-to-edge slot fill)
     */
    internal fun computeSlotFillFraction(sizePercent: Int): Float {
        val clamped = WidgetPrefsKeys.clampSizePercent(sizePercent)
        val frac = if (clamped <= 100) {
            0.50f + (((clamped - 50f) / 50f) * 0.38f)
        } else {
            0.88f + (((clamped - 100f) / 25f) * 0.12f)
        }
        return frac.coerceIn(0.50f, 1.00f)
    }

    /**
     * Returns `(safeWidthFraction, safeHeightFraction)` of the drawn expressive shape's bounding
     * square inside which icons and text sit comfortably clear of curved or scalloped borders.
     */
    internal fun shapeSafeContentBoxFractions(shape: WidgetShapeStyle): Pair<Float, Float> = when (shape) {
        WidgetShapeStyle.SQUIRCLE -> 0.80f to 0.80f
        WidgetShapeStyle.COOKIE_9 -> 0.74f to 0.74f
        WidgetShapeStyle.SOFT_HEX -> 0.72f to 0.72f
        WidgetShapeStyle.CIRCLE -> 0.70f to 0.70f
        WidgetShapeStyle.SOFT_BURST -> 0.70f to 0.70f
        WidgetShapeStyle.CLOVER_4 -> 0.64f to 0.64f
        WidgetShapeStyle.PILL -> 0.78f to 0.58f
    }

    /**
     * Computes exact dimensions and tilt angle for a diagonal stadium running bottom-left to
     * top-right (`/`) that fits tangent inside `[0, width] × [0, height]`.
     *
     * Slot scaling (`50%..125%`) is applied symmetrically by the outer Glance/Compose container so
     * the pill stays dead-centered inside the launcher's bounding box; the pill bitmap itself fills
     * its inner container cleanly (with a tiny 0.8% anti-aliasing margin) so `Alignment.TopEnd`
     * and `Alignment.BottomStart` lock directly onto both semicircular caps at any size.
     */
    internal fun computeDiagonalPillGeometry(
        width: Float,
        height: Float,
        sizePercent: Int = WidgetPrefsKeys.DEFAULT_SIZE_PERCENT,
    ): DiagonalPillGeometry {
        val safeW = width.coerceAtLeast(16f)
        val safeH = height.coerceAtLeast(16f)
        val clamped = WidgetPrefsKeys.clampSizePercent(sizePercent)
        val scale = clamped / 100f

        val outerInsetFrac = 0.008f
        val marginX = safeW * outerInsetFrac
        val marginY = safeH * outerInsetFrac
        val innerW = (safeW - (marginX * 2f)).coerceAtLeast(8f)
        val innerH = (safeH - (marginY * 2f)).coerceAtLeast(8f)
        val minInner = min(innerW, innerH)
        val maxInner = max(innerW, innerH)
        val aspect = maxInner / minInner.coerceAtLeast(1f)

        // Plump cap radius: chunky ~0.315 on 1:1 squares (preserving clear non-overlapping diagonal
        // separation between icon and temp), smoothly boosting up to ~0.42 on stretched rectangles
        // so tall 2x2 or wide 2x1 pills never look like thin tubes.
        val aspectBoost = ((aspect - 1f).coerceIn(0f, 0.75f) / 0.75f) * 0.085f
        val sizeBoost = if (scale > 1f) ((scale - 1f) * 0.08f) else 0f
        val capRadiusFactor = (0.315f + aspectBoost + sizeBoost).coerceIn(0.31f, 0.42f)

        val radius = (minInner * capRadiusFactor).coerceAtMost(minInner * 0.43f)
        val thickness = radius * 2f

        val trX = safeW - marginX - radius
        val trY = marginY + radius
        val blX = marginX + radius
        val blY = safeH - marginY - radius

        val dx = trX - blX
        val dy = trY - blY
        val centerDist = hypot(dx, dy)
        val length = centerDist + thickness
        val angleDeg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()

        return DiagonalPillGeometry(
            centerX = safeW * 0.5f,
            centerY = safeH * 0.5f,
            marginX = marginX,
            marginY = marginY,
            length = length,
            thickness = thickness,
            cornerRadius = radius,
            centerDistance = centerDist,
            rotationDegrees = angleDeg,
            topRightLobeCenterX = trX,
            topRightLobeCenterY = trY,
            bottomLeftLobeCenterX = blX,
            bottomLeftLobeCenterY = blY,
        )
    }

    /**
     * Estimates the Android `system_server` RemoteViews bitmap memory ceiling (`6 * W * H`).
     */
    fun calculateWidgetMemoryCapBytes(context: Context): Long {
        val bounds = runCatching {
            context.getSystemService(WindowManager::class.java)?.currentWindowMetrics?.bounds
        }.getOrNull()
        if ((bounds != null) && (bounds.width() > 0) && (bounds.height() > 0)) {
            return 6L * bounds.width().toLong() * bounds.height().toLong()
        }
        val dm = context.resources.displayMetrics
        return 6L * dm.widthPixels.toLong() * dm.heightPixels.toLong()
    }

    /**
     * Clamps square bitmap side length so that `side * side * 4` bytes stays strictly within
     * `calculateWidgetMemoryCapBytes(context) / distinctImageCount` (and never exceeds [desiredSidePx]).
     */
    internal fun computeSafeSquareSizePx(
        desiredSidePx: Int,
        memoryCapBytes: Long,
        distinctImageCount: Int,
        bytesPerPixel: Long = 4L,
    ): Int {
        val perImageBudget = (memoryCapBytes / distinctImageCount.coerceAtLeast(1)).coerceAtLeast(16_384L)
        val maxSide = sqrt((perImageBudget / bytesPerPixel).toDouble()).toInt().coerceAtLeast(32)
        return min(desiredSidePx, maxSide).coerceAtLeast(32)
    }

    /**
     * Computes memory-safe rectangular bitmap dimensions matching `[aspectWidth] / [aspectHeight]`
     * with longest side capped to [maxSidePx] and total pixel bytes strictly below the per-image cap.
     */
    internal fun computeSafeRectSizePx(
        aspectWidth: Float,
        aspectHeight: Float,
        maxSidePx: Int,
        memoryCapBytes: Long,
        distinctImageCount: Int,
        bytesPerPixel: Long = 4L,
    ): Pair<Int, Int> {
        val safeW = aspectWidth.coerceAtLeast(1f)
        val safeH = aspectHeight.coerceAtLeast(1f)
        val scaleToMax = maxSidePx.toFloat() / max(safeW, safeH)
        var w = (safeW * scaleToMax).roundToInt().coerceAtLeast(32)
        var h = (safeH * scaleToMax).roundToInt().coerceAtLeast(32)

        val perImageBudget = (memoryCapBytes / distinctImageCount.coerceAtLeast(1)).coerceAtLeast(16_384L)
        val currentBytes = w.toLong() * h.toLong() * bytesPerPixel
        if (currentBytes > perImageBudget) {
            val downscale = sqrt(perImageBudget.toDouble() / currentBytes.toDouble())
            w = (w * downscale).toInt().coerceAtLeast(32)
            h = (h * downscale).toInt().coerceAtLeast(32)
        }
        return w to h
    }

    fun isSystemDarkMode(context: Context): Boolean {
        val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMode == Configuration.UI_MODE_NIGHT_YES
    }

    /**
     * Resolves exact Glance / Calendula Material You widget colors (`@android:color/system_*` on API 31+)
     * for live Compose previews in [WidgetConfigActivity] so the preview matches the placed
     * home-screen widget and Calendula (`floret-kit`) bit-for-bit.
     */
    fun resolvePalette(
        context: Context,
        theme: WidgetBackgroundTheme,
        themeMode: WidgetThemeMode = WidgetThemeMode.SYSTEM,
        condition: WeatherCondition = WeatherCondition.PARTLY_CLOUDY,
        isDay: Boolean = true,
        systemDark: Boolean = isSystemDarkMode(context),
    ): WidgetPalette {
        val effectiveNight = when (themeMode) {
            WidgetThemeMode.SYSTEM -> systemDark
            WidgetThemeMode.LIGHT -> false
            WidgetThemeMode.DARK -> true
        }
        val useDynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

        return when (theme) {
            WidgetBackgroundTheme.DYNAMIC -> WidgetPalette(
                containerColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_accent2_700 else android.R.color.system_accent2_100,
                        fallback = if (effectiveNight) 0xFF33495E.toInt() else 0xFFD6E4F7.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFF33495E.toInt() else 0xFFD6E4F7.toInt()
                },
                primaryTextColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_accent2_100 else android.R.color.system_accent2_900,
                        fallback = if (effectiveNight) 0xFFD4E6FA.toInt() else 0xFF102033.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFFD4E6FA.toInt() else 0xFF102033.toInt()
                },
                secondaryTextColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_accent2_100 else android.R.color.system_accent2_900,
                        fallback = if (effectiveNight) 0xFFD4E6FA.toInt() else 0xFF102033.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFFD4E6FA.toInt() else 0xFF102033.toInt()
                },
            )
            WidgetBackgroundTheme.SURFACE -> WidgetPalette(
                containerColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_accent2_800 else android.R.color.system_accent2_50,
                        fallback = if (effectiveNight) 0xFF1F2730.toInt() else 0xFFECF2FA.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFF1F2730.toInt() else 0xFFECF2FA.toInt()
                },
                primaryTextColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_neutral1_100 else android.R.color.system_neutral1_900,
                        fallback = if (effectiveNight) 0xFFE2E2E6.toInt() else 0xFF1A1C1E.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFFE2E2E6.toInt() else 0xFF1A1C1E.toInt()
                },
                secondaryTextColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_neutral2_200 else android.R.color.system_neutral2_700,
                        fallback = if (effectiveNight) 0xFFC4C6D0.toInt() else 0xFF44474E.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFFC4C6D0.toInt() else 0xFF44474E.toInt()
                },
            )
            WidgetBackgroundTheme.ACCENT -> WidgetPalette(
                containerColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_accent1_200 else android.R.color.system_accent1_600,
                        fallback = if (effectiveNight) 0xFFA2C9FF.toInt() else 0xFF1E5FA8.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFFA2C9FF.toInt() else 0xFF1E5FA8.toInt()
                },
                primaryTextColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_accent1_800 else android.R.color.system_accent1_0,
                        fallback = if (effectiveNight) 0xFF00315F.toInt() else 0xFFFFFFFF.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFF00315F.toInt() else 0xFFFFFFFF.toInt()
                },
                secondaryTextColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_accent1_800 else android.R.color.system_accent1_0,
                        fallback = if (effectiveNight) 0xFF00315F.toInt() else 0xFFFFFFFF.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFF00315F.toInt() else 0xFFFFFFFF.toInt()
                },
            )
            WidgetBackgroundTheme.WEATHER_TINTED -> resolveWeatherTintedPalette(condition, isDay)
            WidgetBackgroundTheme.TRANSPARENT -> WidgetPalette(
                containerColor = 0x00000000,
                primaryTextColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_neutral1_100 else android.R.color.system_neutral1_900,
                        fallback = if (effectiveNight) 0xFFFFFFFF.toInt() else 0xFF141B24.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFFFFFFFF.toInt() else 0xFF141B24.toInt()
                },
                secondaryTextColor = if (useDynamic) {
                    resolveSystemColor(
                        context,
                        if (effectiveNight) android.R.color.system_neutral2_200 else android.R.color.system_neutral2_700,
                        fallback = if (effectiveNight) 0xFFE2EAF5.toInt() else 0xFF334154.toInt(),
                    )
                } else {
                    if (effectiveNight) 0xFFE2EAF5.toInt() else 0xFF334154.toInt()
                },
                isTransparent = true,
            )
        }
    }

    private fun resolveSystemColor(context: Context, resId: Int, fallback: Int): Int =
        runCatching { ContextCompat.getColor(context, resId) }.getOrDefault(fallback)

    internal fun resolveWeatherTintedPalette(condition: WeatherCondition, isDay: Boolean): WidgetPalette = when {
        !isDay -> WidgetPalette(
            containerColor = 0xFF1B2B45.toInt(),
            primaryTextColor = 0xFFF2F6FF.toInt(),
            secondaryTextColor = 0xFFC1D2EC.toInt(),
        )
        condition in setOf(WeatherCondition.CLEAR, WeatherCondition.MAINLY_CLEAR) -> WidgetPalette(
            containerColor = 0xFF2B76C9.toInt(),
            primaryTextColor = 0xFFFFFFFF.toInt(),
            secondaryTextColor = 0xFFE5F1FF.toInt(),
        )
        condition == WeatherCondition.PARTLY_CLOUDY -> WidgetPalette(
            containerColor = 0xFF3976B0.toInt(),
            primaryTextColor = 0xFFFFFFFF.toInt(),
            secondaryTextColor = 0xFFE4EFFA.toInt(),
        )
        condition in setOf(WeatherCondition.OVERCAST, WeatherCondition.FOG, WeatherCondition.DEPOSITING_RIME_FOG) -> WidgetPalette(
            containerColor = 0xFF56687C.toInt(),
            primaryTextColor = 0xFFFFFFFF.toInt(),
            secondaryTextColor = 0xFFE5ECF2.toInt(),
        )
        condition in setOf(WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_WITH_HAIL) -> WidgetPalette(
            containerColor = 0xFF2A3854.toInt(),
            primaryTextColor = 0xFFF5F8FF.toInt(),
            secondaryTextColor = 0xFFD0DAEE.toInt(),
        )
        else -> WidgetPalette(
            containerColor = 0xFF355373.toInt(),
            primaryTextColor = 0xFFFFFFFF.toInt(),
            secondaryTextColor = 0xFFDFECF8.toInt(),
        )
    }

    /**
     * Builds the normalized [0..1] Material 3 Expressive [RoundedPolygon] for [shape].
     */
    fun buildExpressivePolygon(shape: WidgetShapeStyle): RoundedPolygon = when (shape) {
        WidgetShapeStyle.SQUIRCLE -> RoundedPolygon.rectangle(
            width = 2f,
            height = 2f,
            rounding = CornerRounding(radius = 0.56f, smoothing = 0.72f),
        )
        WidgetShapeStyle.CIRCLE -> RoundedPolygon.circle(numVertices = 8)
        WidgetShapeStyle.COOKIE_9 -> RoundedPolygon.star(
            numVerticesPerRadius = 9,
            radius = 1f,
            innerRadius = 0.84f,
            rounding = CornerRounding(radius = 0.22f, smoothing = 0.6f),
        )
        WidgetShapeStyle.CLOVER_4 -> RoundedPolygon.star(
            numVerticesPerRadius = 4,
            radius = 1f,
            innerRadius = 0.68f,
            rounding = CornerRounding(radius = 0.38f, smoothing = 0.6f),
        )
        WidgetShapeStyle.SOFT_BURST -> RoundedPolygon.star(
            numVerticesPerRadius = 12,
            radius = 1f,
            innerRadius = 0.80f,
            rounding = CornerRounding(radius = 0.16f, smoothing = 0.5f),
        )
        WidgetShapeStyle.PILL -> RoundedPolygon.pill(
            width = 2f,
            height = 1.55f,
            smoothing = 0.6f,
        )
        WidgetShapeStyle.SOFT_HEX -> RoundedPolygon(
            numVertices = 6,
            rounding = CornerRounding(radius = 0.32f, smoothing = 0.65f),
        )
    }.normalized()

    /**
     * Renders a pure-white anti-aliased expressive shape mask bitmap for live `ColorFilter.tint`
     * in Glance widgets. Slot sizing (`50%..125%`) is handled symmetrically by the widget's outer
     * container padding so the shape always fills its inner container cleanly and stays centered.
     */
    fun renderShapeMaskBitmap(
        context: Context,
        shape: WidgetShapeStyle,
    ): Bitmap = renderShapeBitmapInternal(context, shape, AndroidColor.WHITE)

    /**
     * Renders a colored borderless expressive shape bitmap (used by Compose previews).
     */
    fun renderShapeBackgroundBitmap(
        context: Context,
        shape: WidgetShapeStyle,
        palette: WidgetPalette,
    ): Bitmap {
        if (palette.isTransparent) {
            val side = computeSafeSquareSizePx(
                desiredSidePx = SHAPE_TARGET_PX,
                memoryCapBytes = calculateWidgetMemoryCapBytes(context),
                distinctImageCount = DISTINCT_WIDGET_BITMAPS,
            )
            return createBitmap(side, side, Bitmap.Config.ARGB_8888)
        }
        return renderShapeBitmapInternal(context, shape, palette.containerColor)
    }

    private fun renderShapeBitmapInternal(
        context: Context,
        shape: WidgetShapeStyle,
        fillColor: Int,
    ): Bitmap {
        val side = computeSafeSquareSizePx(
            desiredSidePx = SHAPE_TARGET_PX,
            memoryCapBytes = calculateWidgetMemoryCapBytes(context),
            distinctImageCount = DISTINCT_WIDGET_BITMAPS,
        )
        val bitmap = createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val inset = side * 0.012f
        val drawSpan = side - (inset * 2f)

        val poly = buildExpressivePolygon(shape)
        val bounds = poly.calculateBounds()
        val bw = (bounds[2] - bounds[0]).coerceAtLeast(0.01f)
        val bh = (bounds[3] - bounds[1]).coerceAtLeast(0.01f)
        val cx = (bounds[0] + bounds[2]) * 0.5f
        val cy = (bounds[1] + bounds[3]) * 0.5f
        val uniformScale = drawSpan / max(bw, bh)

        val path = poly.toPath()
        val matrix = Matrix().apply {
            postTranslate(-cx, -cy)
            postScale(uniformScale, uniformScale)
            postTranslate(side * 0.5f, side * 0.5f)
        }
        path.transform(matrix)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        canvas.drawPath(path, fillPaint)
        return bitmap
    }

    /**
     * Renders a pure-white anti-aliased **Pixel Weather Diagonal Pill** mask bitmap adapted to the
     * exact `[widthDp] × [heightDp]` slot aspect ratio and [sizePercent], ready for live
     * `ColorFilter.tint` in Glance.
     */
    fun renderDiagonalPillMaskBitmap(
        context: Context,
        widthDp: Float = 140f,
        heightDp: Float = 140f,
        sizePercent: Int = WidgetPrefsKeys.DEFAULT_SIZE_PERCENT,
    ): Bitmap = renderDiagonalPillInternal(context, AndroidColor.WHITE, widthDp, heightDp, sizePercent)

    /**
     * Renders a colored borderless Pixel Weather Diagonal Pill bitmap for Compose previews.
     */
    fun renderDiagonalPillPreviewBitmap(
        context: Context,
        palette: WidgetPalette,
        widthDp: Float = 140f,
        heightDp: Float = 140f,
        sizePercent: Int = WidgetPrefsKeys.DEFAULT_SIZE_PERCENT,
    ): Bitmap {
        if (palette.isTransparent) {
            val dims = computeSafeRectSizePx(
                aspectWidth = widthDp,
                aspectHeight = heightDp,
                maxSidePx = SHAPE_TARGET_PX,
                memoryCapBytes = calculateWidgetMemoryCapBytes(context),
                distinctImageCount = DISTINCT_WIDGET_BITMAPS,
            )
            return createBitmap(dims.first, dims.second, Bitmap.Config.ARGB_8888)
        }
        return renderDiagonalPillInternal(context, palette.containerColor, widthDp, heightDp, sizePercent)
    }

    private fun renderDiagonalPillInternal(
        context: Context,
        fillColor: Int,
        widthDp: Float,
        heightDp: Float,
        sizePercent: Int,
    ): Bitmap {
        val dims = computeSafeRectSizePx(
            aspectWidth = widthDp,
            aspectHeight = heightDp,
            maxSidePx = SHAPE_TARGET_PX,
            memoryCapBytes = calculateWidgetMemoryCapBytes(context),
            distinctImageCount = DISTINCT_WIDGET_BITMAPS,
        )
        val bitmap = createBitmap(dims.first, dims.second, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val geom = computeDiagonalPillGeometry(
            width = dims.first.toFloat(),
            height = dims.second.toFloat(),
            sizePercent = sizePercent,
        )
        val rect = RectF(
            geom.centerX - (geom.length * 0.5f),
            geom.centerY - (geom.thickness * 0.5f),
            geom.centerX + (geom.length * 0.5f),
            geom.centerY + (geom.thickness * 0.5f),
        )
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = fillColor
        }
        canvas.withRotation(
            degrees = geom.rotationDegrees,
            pivotX = geom.centerX,
            pivotY = geom.centerY,
        ) {
            drawRoundRect(rect, geom.cornerRadius, geom.cornerRadius, fillPaint)
        }
        return bitmap
    }

    /**
     * Renders a crisp, optically centered vector weather condition icon into a compact 128×128
     * ARGB_8888 [Bitmap] (~64 KB) filling ~88% of the frame for bold legibility inside widgets.
     */
    fun renderWeatherGlyphBitmap(
        context: Context,
        condition: WeatherCondition,
        isDay: Boolean,
    ): Bitmap {
        val side = computeSafeSquareSizePx(
            desiredSidePx = GLYPH_TARGET_PX,
            memoryCapBytes = calculateWidgetMemoryCapBytes(context),
            distinctImageCount = DISTINCT_WIDGET_BITMAPS,
        )
        val bitmap = createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val w = side.toFloat()
        val h = side.toFloat()

        val cloudLightTop = 0xFFFFFFFF.toInt()
        val cloudLightBottom = 0xFFDCE6F4.toInt()
        val cloudDarkTop = 0xFFC5D3E5.toInt()
        val cloudDarkBottom = 0xFF93A7C2.toInt()
        val snowColor = 0xFFE8F4FF.toInt()

        when (condition) {
            WeatherCondition.CLEAR -> {
                if (isDay) {
                    drawSun(canvas, w * 0.5f, h * 0.5f, w * 0.25f)
                } else {
                    drawMoon(canvas, w * 0.48f, h * 0.52f, w * 0.36f)
                    drawSparkleStar(canvas, w * 0.73f, h * 0.27f, w * 0.088f, 0xFFDCE8FF.toInt())
                    val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xC7DCE8FF.toInt() }
                    canvas.drawCircle(w * 0.82f, h * 0.44f, w * 0.034f, dotPaint)
                }
            }
            WeatherCondition.MAINLY_CLEAR, WeatherCondition.PARTLY_CLOUDY -> {
                if (isDay) {
                    drawSun(canvas, w * 0.62f, h * 0.38f, w * 0.175f)
                } else {
                    drawMoon(canvas, w * 0.66f, h * 0.35f, w * 0.26f)
                    drawSparkleStar(canvas, w * 0.84f, h * 0.19f, w * 0.058f, 0xE0E3EDFF.toInt())
                }
                drawCloud(canvas, w * 0.44f, h * 0.68f, w * 0.72f, cloudLightTop, cloudLightBottom)
            }
            WeatherCondition.OVERCAST -> {
                drawCloud(canvas, w * 0.58f, h * 0.45f, w * 0.58f, cloudDarkTop, cloudDarkBottom)
                drawCloud(canvas, w * 0.45f, h * 0.62f, w * 0.74f, cloudLightTop, cloudLightBottom)
            }
            WeatherCondition.FOG, WeatherCondition.DEPOSITING_RIME_FOG -> {
                drawCloud(canvas, w * 0.5f, h * 0.40f, w * 0.70f, cloudDarkTop, cloudDarkBottom)
                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeWidth = w * 0.072f
                    strokeCap = Paint.Cap.ROUND
                    color = 0xEBFFFFFF.toInt()
                }
                canvas.drawLine(w * 0.16f, h * 0.65f, w * 0.84f, h * 0.65f, linePaint)
                linePaint.color = 0xCCDCE6F4.toInt()
                canvas.drawLine(w * 0.23f, h * 0.77f, w * 0.77f, h * 0.77f, linePaint)
                linePaint.color = 0xADC5D3E5.toInt()
                canvas.drawLine(w * 0.32f, h * 0.89f, w * 0.68f, h * 0.89f, linePaint)
            }
            WeatherCondition.LIGHT_DRIZZLE,
            WeatherCondition.MODERATE_DRIZZLE,
            WeatherCondition.DENSE_DRIZZLE,
            WeatherCondition.FREEZING_DRIZZLE,
            WeatherCondition.SLIGHT_RAIN,
            WeatherCondition.MODERATE_RAIN,
            WeatherCondition.RAIN_SHOWERS,
            -> {
                drawCloud(canvas, w * 0.5f, h * 0.42f, w * 0.72f, cloudLightTop, cloudLightBottom)
                drawRain(canvas, w, h, heavy = false)
            }
            WeatherCondition.HEAVY_RAIN,
            WeatherCondition.FREEZING_RAIN,
            WeatherCondition.HEAVY_RAIN_SHOWERS,
            -> {
                drawCloud(canvas, w * 0.5f, h * 0.40f, w * 0.74f, cloudDarkTop, cloudDarkBottom)
                drawRain(canvas, w, h, heavy = true)
            }
            WeatherCondition.SLIGHT_SNOW,
            WeatherCondition.MODERATE_SNOW,
            WeatherCondition.HEAVY_SNOW,
            WeatherCondition.SNOW_GRAINS,
            WeatherCondition.SNOW_SHOWERS,
            -> {
                drawCloud(canvas, w * 0.5f, h * 0.42f, w * 0.72f, cloudLightTop, cloudLightBottom)
                val flakeR = w * 0.082f
                drawSnowflake(canvas, w * 0.30f, h * 0.74f, flakeR, snowColor)
                drawSnowflake(canvas, w * 0.50f, h * 0.85f, flakeR, snowColor)
                drawSnowflake(canvas, w * 0.70f, h * 0.74f, flakeR, snowColor)
            }
            WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_WITH_HAIL -> {
                drawCloud(canvas, w * 0.5f, h * 0.38f, w * 0.74f, cloudDarkTop, cloudDarkBottom)
                val bolt = Path().apply {
                    moveTo(w * 0.54f, h * 0.50f)
                    lineTo(w * 0.36f, h * 0.72f)
                    lineTo(w * 0.49f, h * 0.72f)
                    lineTo(w * 0.42f, h * 0.94f)
                    lineTo(w * 0.66f, h * 0.65f)
                    lineTo(w * 0.53f, h * 0.65f)
                    close()
                }
                val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        h * 0.50f,
                        0f,
                        h * 0.94f,
                        0xFFFFE566.toInt(),
                        0xFFFFA726.toInt(),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawPath(bolt, boltPaint)
                if (condition == WeatherCondition.THUNDERSTORM_WITH_HAIL) {
                    val hailPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = snowColor }
                    val hailR = w * 0.048f
                    canvas.drawCircle(w * 0.27f, h * 0.78f, hailR, hailPaint)
                    canvas.drawCircle(w * 0.74f, h * 0.78f, hailR, hailPaint)
                }
            }
            WeatherCondition.UNKNOWN -> {
                drawCloud(canvas, w * 0.5f, h * 0.56f, w * 0.72f, cloudDarkTop, cloudDarkBottom)
            }
        }
        return bitmap
    }

    private fun drawSun(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val shader = LinearGradient(
            cx - radius,
            cy - radius,
            cx + radius,
            cy + radius,
            0xFFFFDE59.toInt(),
            0xFFFFA726.toInt(),
            Shader.TileMode.CLAMP,
        )
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.shader = shader }
        canvas.drawCircle(cx, cy, radius, fill)
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.shader = shader
            strokeWidth = (radius * 0.26f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
        }
        val r1 = radius * 1.30f
        val r2 = radius * 1.66f
        for (i in 0 until 8) {
            val angle = ((i * 45.0) * PI) / 180.0
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            canvas.drawLine(cx + cosA * r1, cy + sinA * r1, cx + cosA * r2, cy + sinA * r2, rayPaint)
        }
    }

    private fun drawMoon(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val outer = Path().apply {
            addCircle(cx, cy, radius, Path.Direction.CW)
        }
        val cutout = Path().apply {
            addCircle(cx + radius * 0.42f, cy - radius * 0.34f, radius * 0.88f, Path.Direction.CW)
        }
        outer.op(cutout, Path.Op.DIFFERENCE)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                cx - radius,
                cy - radius,
                cx + radius,
                cy + radius,
                0xFFDBE8FF.toInt(),
                0xFF8AB2F5.toInt(),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(outer, paint)
    }

    private fun drawSparkleStar(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        val inner = radius * 0.30f
        val path = Path().apply {
            moveTo(cx, cy - radius)
            lineTo(cx + inner, cy - inner)
            lineTo(cx + radius, cy)
            lineTo(cx + inner, cy + inner)
            lineTo(cx, cy + radius)
            lineTo(cx - inner, cy + inner)
            lineTo(cx - radius, cy)
            lineTo(cx - inner, cy - inner)
            close()
        }
        canvas.drawPath(path, Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color })
    }

    private fun drawCloud(canvas: Canvas, cx: Float, cy: Float, width: Float, topColor: Int, bottomColor: Int) {
        val baseHeight = width * 0.36f
        val left = cx - width * 0.5f
        val top = cy - baseHeight * 0.30f
        val mainPuffR = width * 0.255f
        val rightPuffR = width * 0.20f
        val mainPuffCy = top + baseHeight * 0.06f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f,
                mainPuffCy - mainPuffR,
                0f,
                top + baseHeight,
                topColor,
                bottomColor,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawCircle(cx - width * 0.13f, mainPuffCy, mainPuffR, paint)
        canvas.drawCircle(cx + width * 0.18f, top + baseHeight * 0.16f, rightPuffR, paint)
        val rect = RectF(left, top, left + width, top + baseHeight)
        val rx = baseHeight * 0.5f
        canvas.drawRoundRect(rect, rx, rx, paint)
    }

    private fun drawRain(canvas: Canvas, w: Float, h: Float, heavy: Boolean) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF5EB4FF.toInt()
            strokeWidth = w * 0.075f
            strokeCap = Paint.Cap.ROUND
        }
        val cols = if (heavy) listOf(0.26f, 0.43f, 0.60f, 0.76f) else listOf(0.32f, 0.51f, 0.70f)
        val dropLen = if (heavy) 0.23f else 0.20f
        cols.forEachIndexed { idx, xFrac ->
            val yOffset = if (idx % 2 == 0) 0f else h * 0.07f
            canvas.drawLine(
                w * xFrac,
                h * 0.64f + yOffset,
                w * (xFrac - 0.06f),
                h * (0.64f + dropLen) + yOffset,
                paint,
            )
        }
    }

    private fun drawSnowflake(canvas: Canvas, cx: Float, cy: Float, radius: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            strokeWidth = (radius * 0.36f).coerceAtLeast(1.8f)
            strokeCap = Paint.Cap.ROUND
        }
        for (i in 0 until 3) {
            val angle = (i * 60.0) * PI / 180.0
            val dx = cos(angle).toFloat() * radius
            val dy = sin(angle).toFloat() * radius
            canvas.drawLine(cx - dx, cy - dy, cx + dx, cy + dy, paint)
        }
    }
}
