package dev.payton.betterblue.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.createBitmap
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Authentic Material 3 Expressive shape geometry powered by `androidx.graphics.shapes`
 * and lightweight Canvas renderers for Range widget progress rings and wavy charging bars.
 */
object WidgetShapeGeometry {

    /**
     * 4-Leaf Clover [RoundedPolygon] oriented diagonally (45°/135°/225°/315°)
     * to cradle a 2×2 grid of 4 controls buttons.
     */
    fun clover4LeafPolygon(): RoundedPolygon = RoundedPolygon.star(
        numVerticesPerRadius = 4,
        radius = 1f,
        innerRadius = 0.46f,
        rounding = CornerRounding(radius = 0.34f, smoothing = 0.3f),
        innerRounding = CornerRounding(radius = 0.22f, smoothing = 0.2f),
    ).transformed { x, y ->
        // Rotate 45 degrees so lobes align with the four 2x2 quadrants
        val c = 0.70710678f
        androidx.collection.FloatFloatPair(x * c - y * c, x * c + y * c)
    }

    /**
     * 12-Sided Scalloped Cookie [RoundedPolygon] framing the 2×2 Range widget.
     */
    fun cookie12SidedPolygon(): RoundedPolygon = RoundedPolygon.star(
        numVerticesPerRadius = 12,
        radius = 1f,
        innerRadius = 0.80f,
        rounding = CornerRounding(radius = 0.20f, smoothing = 0.25f),
        innerRounding = CornerRounding(radius = 0.16f, smoothing = 0.20f),
    )

    /**
     * Converts a [RoundedPolygon] into an Android [Path] normalized and fitted
     * cleanly inside `[inset, size - inset]`.
     */
    fun polygonToNormalizedPath(
        polygon: RoundedPolygon,
        widthPx: Float,
        heightPx: Float,
        insetPx: Float = 0f,
    ): Path {
        val rawPath = polygon.toPath()
        val bounds = RectF()
        @Suppress("DEPRECATION")
        rawPath.computeBounds(bounds, true)
        if (bounds.width() <= 0f || bounds.height() <= 0f) return rawPath

        val availW = (widthPx - insetPx * 2f).coerceAtLeast(1f)
        val availH = (heightPx - insetPx * 2f).coerceAtLeast(1f)
        val scale = min(availW / bounds.width(), availH / bounds.height())
        val matrix = Matrix().apply {
            postTranslate(-bounds.centerX(), -bounds.centerY())
            postScale(scale, scale)
            postTranslate(widthPx / 2f, heightPx / 2f)
        }
        rawPath.transform(matrix)
        return rawPath
    }

    /**
     * Renders an expressive radial battery/fuel progress ring (with optional target SOC tick)
     * sized to nestle cleanly inside the 12-Sided Scalloped Cookie 2×2 Range widget.
     */
    fun renderCookieRingGaugeBitmap(
        context: Context,
        percent: Double,
        isCharging: Boolean,
        isLowBattery: Boolean,
        targetSocPercent: Double? = null,
        sizePx: Int = 240,
    ): Bitmap {
        val clampedSize = sizePx.coerceIn(96, 360)
        val bitmap = createBitmap(clampedSize, clampedSize)
        val canvas = Canvas(bitmap)
        val scheme = resolveWidgetColorScheme(context)

        val activeArgb = when {
            isLowBattery -> scheme.error.toArgb()
            isCharging -> scheme.secondary.toArgb()
            else -> scheme.primary.toArgb()
        }
        val trackArgb = when {
            isLowBattery -> scheme.onErrorContainer.copy(alpha = 0.16f).toArgb()
            isCharging -> scheme.onSecondaryContainer.copy(alpha = 0.16f).toArgb()
            else -> scheme.onPrimaryContainer.copy(alpha = 0.16f).toArgb()
        }
        val tickArgb = when {
            isLowBattery -> scheme.onErrorContainer.toArgb()
            isCharging -> scheme.onSecondaryContainer.toArgb()
            else -> scheme.onPrimaryContainer.toArgb()
        }

        val strokePx = clampedSize * 0.055f
        val margin = clampedSize * 0.145f
        val arcRect = RectF(margin, margin, clampedSize - margin, clampedSize - margin)

        // Open 280-degree speedometer-style arc centered at bottom so it feels bold and readable
        val startAngle = 130f
        val totalSweep = 280f
        val frac = (percent / 100.0).toFloat().coerceIn(0f, 1f)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = strokePx
            strokeCap = Paint.Cap.ROUND
            color = trackArgb
        }
        canvas.drawArc(arcRect, startAngle, totalSweep, false, trackPaint)

        if (frac > 0.005f) {
            val activePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = strokePx
                strokeCap = Paint.Cap.ROUND
                color = activeArgb
            }
            canvas.drawArc(arcRect, startAngle, totalSweep * frac, false, activePaint)
        }

        // Target SOC limit radial tick marker
        if (targetSocPercent != null && targetSocPercent in 10.0..100.0) {
            val limitFrac = (targetSocPercent / 100.0).toFloat().coerceIn(0f, 1f)
            val angleRad = Math.toRadians((startAngle + totalSweep * limitFrac).toDouble())
            val cx = clampedSize / 2f
            val cy = clampedSize / 2f
            val r = (clampedSize - margin * 2f) / 2f
            val innerR = r - strokePx * 0.85f
            val outerR = r + strokePx * 0.85f
            val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (strokePx * 0.38f).coerceAtLeast(2.5f)
                strokeCap = Paint.Cap.ROUND
                color = tickArgb
            }
            canvas.drawLine(
                (cx + innerR * cos(angleRad)).toFloat(),
                (cy + innerR * sin(angleRad)).toFloat(),
                (cx + outerR * cos(angleRad)).toFloat(),
                (cy + outerR * sin(angleRad)).toFloat(),
                tickPaint,
            )
        }

        return bitmap
    }

    /**
     * Renders Greenlink's signature Material 3 Expressive horizontal progress bar:
     * a wavy sine-curve progress track while actively charging, or a smooth capsule bar
     * when idle, complete with an optional target charge limit tick marker.
     */
    fun renderExpressiveProgressBarBitmap(
        context: Context,
        percent: Double,
        isCharging: Boolean,
        isLowBattery: Boolean,
        targetSocPercent: Double? = null,
        widthPx: Int = 520,
        heightPx: Int = 44,
    ): Bitmap {
        val w = widthPx.coerceIn(120, 720)
        val h = heightPx.coerceIn(20, 72)
        val bitmap = createBitmap(w, h)
        val canvas = Canvas(bitmap)
        val scheme = resolveWidgetColorScheme(context)

        val activeArgb = when {
            isLowBattery -> scheme.error.toArgb()
            isCharging -> scheme.secondary.toArgb()
            else -> scheme.primary.toArgb()
        }
        val trackArgb = scheme.surfaceContainerHighest.toArgb()
        val limitArgb = scheme.onSurface.toArgb()

        val centerY = h / 2f
        val frac = (percent / 100.0).toFloat().coerceIn(0f, 1f)

        if (isCharging) {
            val strokePx = (h * 0.28f).coerceAtLeast(5f)
            val amplitudePx = ((h - strokePx) * 0.30f).coerceAtLeast(2.5f)
            val wavelengthPx = (h * 1.35f).coerceAtLeast(22f)
            val padX = strokePx / 2f + 2f
            val usableW = (w - padX * 2f).coerceAtLeast(1f)
            val fillEndX = padX + (usableW * frac).coerceIn(strokePx, usableW)
            val gapPx = strokePx * 1.15f

            val trackStartX = (fillEndX + gapPx).coerceAtMost(w - padX)
            if (trackStartX < w - padX) {
                val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = strokePx
                    strokeCap = Paint.Cap.ROUND
                    color = trackArgb
                }
                canvas.drawLine(trackStartX, centerY, w - padX, centerY, trackPaint)
            }

            if (frac > 0.005f) {
                val wavePath = Path()
                var x = padX
                var first = true
                val step = 3f
                while (x <= fillEndX) {
                    val theta = ((x - padX) / wavelengthPx) * (2.0 * PI)
                    val y = centerY + (amplitudePx * sin(theta)).toFloat()
                    if (first) {
                        wavePath.moveTo(x, y)
                        first = false
                    } else {
                        wavePath.lineTo(x, y)
                    }
                    if (x == fillEndX) break
                    x = (x + step).coerceAtMost(fillEndX)
                }
                val wavePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = strokePx
                    strokeCap = Paint.Cap.ROUND
                    strokeJoin = Paint.Join.ROUND
                    color = activeArgb
                }
                canvas.drawPath(wavePath, wavePaint)
            }
        } else {
            val barH = (h * 0.50f).coerceAtLeast(10f)
            val barTop = (h - barH) / 2f
            val radius = barH / 2f

            val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = trackArgb
            }
            canvas.drawRoundRect(RectF(0f, barTop, w.toFloat(), barTop + barH), radius, radius, trackPaint)

            if (frac > 0.005f) {
                val fillW = (w * frac).coerceAtLeast(barH).coerceAtMost(w.toFloat())
                val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.FILL
                    color = activeArgb
                }
                canvas.drawRoundRect(RectF(0f, barTop, fillW, barTop + barH), radius, radius, fillPaint)
            }
        }

        if (targetSocPercent != null && targetSocPercent in 10.0..100.0) {
            val tickX = (w * (targetSocPercent / 100.0).toFloat()).coerceIn(6f, w - 6f)
            val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = (h * 0.12f).coerceAtLeast(3.5f)
                strokeCap = Paint.Cap.ROUND
                color = limitArgb
            }
            canvas.drawLine(tickX, 3f, tickX, h - 3f, tickPaint)
        }

        return bitmap
    }
}
