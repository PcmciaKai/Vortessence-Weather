package com.vortessence.weather.widget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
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
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.circle
import androidx.graphics.shapes.pill
import androidx.graphics.shapes.rectangle
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import com.vortessence.weather.core.model.WeatherCondition
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Memory-safe procedural bitmap renderer for Material 3 Expressive widget shapes and vector weather glyphs.
 * Enforces Android 17 (API 37) RemoteViews bitmap memory cap (`6 * W * H`) while keeping total IPC
 * bitmap footprint under ~260 KB across all responsive sizes.
 */
object WidgetBitmapRenderer {

    private const val SHAPE_TARGET_PX = 240
    private const val GLYPH_TARGET_PX = 72
    private const val DISTINCT_WIDGET_BITMAPS = 2

    data class WidgetPalette(
        val topColor: Int,
        val bottomColor: Int,
        val strokeColor: Int,
        val primaryTextColor: Int,
        val secondaryTextColor: Int,
        val isTransparent: Boolean = false,
    )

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

    fun isSystemDarkMode(context: Context): Boolean {
        val nightMode = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return nightMode == Configuration.UI_MODE_NIGHT_YES
    }

    fun resolvePalette(
        context: Context,
        theme: WidgetBackgroundTheme,
        condition: WeatherCondition,
        isDay: Boolean,
        systemDark: Boolean = isSystemDarkMode(context),
    ): WidgetPalette = when (theme) {
        WidgetBackgroundTheme.LIGHT -> WidgetPalette(
            topColor = 0xFFF7FAFF.toInt(),
            bottomColor = 0xFFE6EFFB.toInt(),
            strokeColor = 0x22000000,
            primaryTextColor = 0xFF141B24.toInt(),
            secondaryTextColor = 0xFF4B596A.toInt(),
        )

        WidgetBackgroundTheme.DARK -> WidgetPalette(
            topColor = 0xFF1A222E.toInt(),
            bottomColor = 0xFF111720.toInt(),
            strokeColor = 0x26FFFFFF,
            primaryTextColor = 0xFFF2F6FF.toInt(),
            secondaryTextColor = 0xFFB6C4D8.toInt(),
        )

        WidgetBackgroundTheme.TRANSPARENT -> WidgetPalette(
            topColor = if (systemDark) 0x72121822 else 0x78FFFFFF,
            bottomColor = if (systemDark) 0x5E121822 else 0x64EEF3FA,
            strokeColor = if (systemDark) 0x44FFFFFF else 0x38141B24,
            primaryTextColor = (if (systemDark) 0xFFFFFFFF else 0xFF101823).toInt(),
            secondaryTextColor = (if (systemDark) 0xFFE4ECF7 else 0xFF2E3C4F).toInt(),
            isTransparent = true,
        )

        WidgetBackgroundTheme.DYNAMIC -> resolveDynamicPalette(context, systemDark)

        WidgetBackgroundTheme.WEATHER_TINTED -> resolveWeatherTintedPalette(condition, isDay)
    }

    private fun resolveDynamicPalette(context: Context, systemDark: Boolean): WidgetPalette {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val topRes = if (systemDark) android.R.color.system_accent1_800 else android.R.color.system_accent1_100
            val bottomRes = if (systemDark) android.R.color.system_accent2_900 else android.R.color.system_accent2_100
            val textPrimaryRes = if (systemDark) android.R.color.system_accent1_50 else android.R.color.system_accent1_900
            val textSecondaryRes = if (systemDark) android.R.color.system_accent2_200 else android.R.color.system_accent2_700
            val top = runCatching { ContextCompat.getColor(context, topRes) }.getOrNull()
            val bottom = runCatching { ContextCompat.getColor(context, bottomRes) }.getOrNull()
            val primary = runCatching { ContextCompat.getColor(context, textPrimaryRes) }.getOrNull()
            val secondary = runCatching { ContextCompat.getColor(context, textSecondaryRes) }.getOrNull()
            if ((top != null) && (bottom != null) && (primary != null) && (secondary != null)) {
                return WidgetPalette(
                    topColor = top,
                    bottomColor = bottom,
                    strokeColor = if (systemDark) 0x28FFFFFF else 0x1E000000,
                    primaryTextColor = primary,
                    secondaryTextColor = secondary,
                )
            }
        }
        return if (systemDark) {
            WidgetPalette(
                topColor = 0xFF1F3552.toInt(),
                bottomColor = 0xFF15243A.toInt(),
                strokeColor = 0x28FFFFFF,
                primaryTextColor = 0xFFEAF2FF.toInt(),
                secondaryTextColor = 0xFFB7CDE8.toInt(),
            )
        } else {
            WidgetPalette(
                topColor = 0xFFD9EAFF.toInt(),
                bottomColor = 0xFFC5DEFB.toInt(),
                strokeColor = 0x1A000000,
                primaryTextColor = 0xFF0E233F.toInt(),
                secondaryTextColor = 0xFF3A5476.toInt(),
            )
        }
    }

    private fun resolveWeatherTintedPalette(condition: WeatherCondition, isDay: Boolean): WidgetPalette = when {
        !isDay -> WidgetPalette(
            topColor = 0xFF142442.toInt(),
            bottomColor = 0xFF0C1526.toInt(),
            strokeColor = 0x24FFFFFF,
            primaryTextColor = 0xFFF3F7FF.toInt(),
            secondaryTextColor = 0xFFBDD0EE.toInt(),
        )
        condition in setOf(WeatherCondition.CLEAR, WeatherCondition.MAINLY_CLEAR) -> WidgetPalette(
            topColor = 0xFF2170C7.toInt(),
            bottomColor = 0xFF539BE6.toInt(),
            strokeColor = 0x28FFFFFF,
            primaryTextColor = 0xFFFFFFFF.toInt(),
            secondaryTextColor = 0xFFE7F2FF.toInt(),
        )
        condition == WeatherCondition.PARTLY_CLOUDY -> WidgetPalette(
            topColor = 0xFF2F6EAA.toInt(),
            bottomColor = 0xFF6097CA.toInt(),
            strokeColor = 0x26FFFFFF,
            primaryTextColor = 0xFFFFFFFF.toInt(),
            secondaryTextColor = 0xFFE6F0FA.toInt(),
        )
        condition in setOf(WeatherCondition.OVERCAST, WeatherCondition.FOG, WeatherCondition.DEPOSITING_RIME_FOG) -> WidgetPalette(
            topColor = 0xFF4D5E72.toInt(),
            bottomColor = 0xFF6E8094.toInt(),
            strokeColor = 0x26FFFFFF,
            primaryTextColor = 0xFFFFFFFF.toInt(),
            secondaryTextColor = 0xFFE6ECF2.toInt(),
        )
        condition in setOf(WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_WITH_HAIL) -> WidgetPalette(
            topColor = 0xFF212D45.toInt(),
            bottomColor = 0xFF394866.toInt(),
            strokeColor = 0x28FFFFFF,
            primaryTextColor = 0xFFF6F8FF.toInt(),
            secondaryTextColor = 0xFFD0DAEE.toInt(),
        )
        else -> WidgetPalette(
            topColor = 0xFF2E4968.toInt(),
            bottomColor = 0xFF49688A.toInt(),
            strokeColor = 0x26FFFFFF,
            primaryTextColor = 0xFFFFFFFF.toInt(),
            secondaryTextColor = 0xFFE0ECF8.toInt(),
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
     * Renders the configured expressive shape background to a compact ARGB_8888 [Bitmap]
     * bounded by the Android 17 RemoteViews memory cap.
     */
    fun renderShapeBackgroundBitmap(
        context: Context,
        shape: WidgetShapeStyle,
        palette: WidgetPalette,
    ): Bitmap {
        val side = computeSafeSquareSizePx(
            desiredSidePx = SHAPE_TARGET_PX,
            memoryCapBytes = calculateWidgetMemoryCapBytes(context),
            distinctImageCount = DISTINCT_WIDGET_BITMAPS,
        )
        val bitmap = createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val inset = side * 0.025f
        val drawSpan = side - (inset * 2f)
        val path = buildExpressivePolygon(shape).toPath()
        val matrix = Matrix().apply {
            setScale(drawSpan, drawSpan)
            postTranslate(inset, inset)
        }
        path.transform(matrix)

        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            shader = LinearGradient(
                0f,
                inset,
                0f,
                side - inset,
                palette.topColor,
                palette.bottomColor,
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawPath(path, fillPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = (side * 0.015f).coerceAtLeast(2f)
            color = palette.strokeColor
        }
        canvas.drawPath(path, strokePaint)

        return bitmap
    }

    /**
     * Renders a crisp vector weather condition icon into a small 72x72 ARGB_8888 [Bitmap] (~20 KB).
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

        val cloudLight = 0xFFF3F6FC.toInt()
        val cloudDark = 0xFFB5C4D8.toInt()
        val snowColor = 0xFFE3F2FF.toInt()
        val boltColor = 0xFFFFD54F.toInt()

        when (condition) {
            WeatherCondition.CLEAR -> {
                if (isDay) drawSun(canvas, w * 0.5f, h * 0.5f, w * 0.24f)
                else drawMoon(canvas, w * 0.5f, h * 0.5f, w * 0.28f)
            }
            WeatherCondition.MAINLY_CLEAR, WeatherCondition.PARTLY_CLOUDY -> {
                if (isDay) drawSun(canvas, w * 0.64f, h * 0.34f, w * 0.17f)
                else drawMoon(canvas, w * 0.66f, h * 0.34f, w * 0.18f)
                drawCloud(canvas, w * 0.44f, h * 0.62f, w * 0.62f, cloudLight)
            }
            WeatherCondition.OVERCAST -> {
                drawCloud(canvas, w * 0.58f, h * 0.44f, w * 0.52f, cloudDark)
                drawCloud(canvas, w * 0.45f, h * 0.60f, w * 0.66f, cloudLight)
            }
            WeatherCondition.FOG, WeatherCondition.DEPOSITING_RIME_FOG -> {
                drawCloud(canvas, w * 0.5f, h * 0.42f, w * 0.60f, cloudDark)
                val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeWidth = w * 0.08f
                    strokeCap = Paint.Cap.ROUND
                    color = cloudLight
                }
                canvas.drawLine(w * 0.2f, h * 0.68f, w * 0.8f, h * 0.68f, linePaint)
                linePaint.color = cloudDark
                canvas.drawLine(w * 0.28f, h * 0.83f, w * 0.72f, h * 0.83f, linePaint)
            }
            WeatherCondition.LIGHT_DRIZZLE,
            WeatherCondition.MODERATE_DRIZZLE,
            WeatherCondition.DENSE_DRIZZLE,
            WeatherCondition.FREEZING_DRIZZLE,
            WeatherCondition.SLIGHT_RAIN,
            WeatherCondition.MODERATE_RAIN,
            WeatherCondition.RAIN_SHOWERS,
            -> {
                drawCloud(canvas, w * 0.5f, h * 0.42f, w * 0.64f, cloudLight)
                drawRain(canvas, w, h, heavy = false)
            }
            WeatherCondition.HEAVY_RAIN,
            WeatherCondition.FREEZING_RAIN,
            WeatherCondition.HEAVY_RAIN_SHOWERS,
            -> {
                drawCloud(canvas, w * 0.5f, h * 0.40f, w * 0.66f, cloudDark)
                drawRain(canvas, w, h, heavy = true)
            }
            WeatherCondition.SLIGHT_SNOW,
            WeatherCondition.MODERATE_SNOW,
            WeatherCondition.HEAVY_SNOW,
            WeatherCondition.SNOW_GRAINS,
            WeatherCondition.SNOW_SHOWERS,
            -> {
                drawCloud(canvas, w * 0.5f, h * 0.42f, w * 0.64f, cloudLight)
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = snowColor }
                val r = w * 0.06f
                canvas.drawCircle(w * 0.32f, h * 0.74f, r, p)
                canvas.drawCircle(w * 0.50f, h * 0.82f, r, p)
                canvas.drawCircle(w * 0.68f, h * 0.74f, r, p)
            }
            WeatherCondition.THUNDERSTORM, WeatherCondition.THUNDERSTORM_WITH_HAIL -> {
                drawCloud(canvas, w * 0.5f, h * 0.38f, w * 0.66f, cloudDark)
                val bolt = Path().apply {
                    moveTo(w * 0.54f, h * 0.52f)
                    lineTo(w * 0.38f, h * 0.72f)
                    lineTo(w * 0.50f, h * 0.72f)
                    lineTo(w * 0.42f, h * 0.92f)
                    lineTo(w * 0.65f, h * 0.66f)
                    lineTo(w * 0.52f, h * 0.66f)
                    close()
                }
                canvas.drawPath(bolt, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = boltColor })
            }
            WeatherCondition.UNKNOWN -> {
                drawCloud(canvas, w * 0.5f, h * 0.54f, w * 0.62f, cloudDark)
            }
        }
        return bitmap
    }

    private fun drawSun(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val sunColor = 0xFFFFC446.toInt()
        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = sunColor }
        canvas.drawCircle(cx, cy, radius, fill)
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = sunColor
            strokeWidth = (radius * 0.28f).coerceAtLeast(2f)
            strokeCap = Paint.Cap.ROUND
        }
        val r1 = radius * 1.32f
        val r2 = radius * 1.72f
        for (i in 0 until 8) {
            val angle = ((i * 45.0) * PI) / 180.0
            val cosA = cos(angle).toFloat()
            val sinA = sin(angle).toFloat()
            canvas.drawLine(cx + cosA * r1, cy + sinA * r1, cx + cosA * r2, cy + sinA * r2, rayPaint)
        }
    }

    private fun drawMoon(canvas: Canvas, cx: Float, cy: Float, radius: Float) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFD6E4FF.toInt()
            style = Paint.Style.STROKE
            strokeWidth = radius * 0.44f
            strokeCap = Paint.Cap.ROUND
        }
        val r = radius * 0.78f
        val rect = RectF(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(rect, 35f, 235f, false, paint)
    }

    private fun drawCloud(canvas: Canvas, cx: Float, cy: Float, width: Float, color: Int) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        val baseHeight = width * 0.36f
        val left = cx - width * 0.5f
        val top = cy - baseHeight * 0.3f
        val rect = RectF(left, top, left + width, top + baseHeight)
        val rx = baseHeight * 0.5f
        canvas.drawRoundRect(rect, rx, rx, paint)
        canvas.drawCircle(cx - width * 0.14f, top + baseHeight * 0.08f, width * 0.25f, paint)
        canvas.drawCircle(cx + width * 0.18f, top + baseHeight * 0.18f, width * 0.20f, paint)
    }

    private fun drawRain(canvas: Canvas, w: Float, h: Float, heavy: Boolean) {
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF63B3FF.toInt()
            strokeWidth = w * 0.075f
            strokeCap = Paint.Cap.ROUND
        }
        val cols = if (heavy) listOf(0.28f, 0.44f, 0.60f, 0.74f) else listOf(0.34f, 0.52f, 0.70f)
        cols.forEachIndexed { idx, xFrac ->
            val yOffset = if (idx % 2 == 0) 0f else h * 0.07f
            canvas.drawLine(
                w * xFrac,
                h * 0.64f + yOffset,
                w * (xFrac - 0.06f),
                h * 0.84f + yOffset,
                paint,
            )
        }
    }
}
