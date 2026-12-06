package com.juhao.murexide.ui.theme

import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.graphics.PathMeasure
import android.graphics.RectF
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.pow
import kotlin.math.roundToInt

@Suppress("DEPRECATION")
internal fun Modifier.liquidGlassOutline(shape: Shape, lightSurface: Boolean): Modifier =
    drawWithCache {
        val outline = shape.createOutline(size, layoutDirection, this)
        val silhouette = Path().apply {
            when (outline) {
                is Outline.Rectangle -> addRect(outline.rect)
                is Outline.Rounded -> addRoundRect(outline.roundRect)
                is Outline.Generic -> addPath(outline.path)
            }
        }.asAndroidPath()
        val bounds = RectF()
        silhouette.computeBounds(bounds, true)
        val strokes = arrayOfNulls<AndroidPath>(256)
        val strokeWidth = (0.9f * density).roundToInt().coerceAtLeast(1).toFloat()
        val rimOpacity = if (lightSurface) 0.24f else 0.48f
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
            strokeCap = Paint.Cap.BUTT
            strokeJoin = Paint.Join.ROUND
            color = if (lightSurface) android.graphics.Color.BLACK else android.graphics.Color.WHITE
        }
        if (bounds.width() > 0f && bounds.height() > 0f) {
            val measure = PathMeasure(silhouette, false)
            val position = FloatArray(2)
            val segment = AndroidPath()
            val halfHeight = bounds.height() * 0.5f
            do {
                val length = measure.length
                if (length <= 0f) continue
                val count = (length / 1.25f).roundToInt().coerceIn(64, 2048)
                for (index in 0 until count) {
                    val start = length * index / count
                    val end = length * (index + 1) / count
                    if (!measure.getPosTan((start + end) * 0.5f, position, null)) continue
                    val heightRatio = ((bounds.centerY() - position[1]) / halfHeight).coerceIn(-1f, 1f)
                    val alpha = (255f * rimOpacity * liquidRimWeight(heightRatio, lightSurface))
                        .roundToInt().coerceIn(0, 255)
                    if (alpha == 0) continue
                    segment.rewind()
                    if (!measure.getSegment(start, end, segment, true)) continue
                    val stroke = strokes[alpha] ?: AndroidPath().also { strokes[alpha] = it }
                    stroke.addPath(segment)
                }
            } while (measure.nextContour())
        }
        val cachedStrokes = strokes.mapIndexedNotNull { alpha, path ->
            path?.let { alpha to it }
        }
        onDrawWithContent {
            drawContent()
            drawIntoCanvas { canvas ->
                val nativeCanvas = canvas.nativeCanvas
                for ((alpha, path) in cachedStrokes) {
                    paint.alpha = alpha
                    nativeCanvas.drawPath(path, paint)
                }
            }
        }
    }

internal fun liquidRimWeight(heightRatio: Float, lightSurface: Boolean): Float {
    val height = heightRatio.coerceIn(-1f, 1f)
    if (lightSurface) {
        val angle = Math.toDegrees(acos(height.toDouble())).toFloat()
        val distance = (abs(angle - 90f) / 36f).coerceIn(0f, 1f)
        val fade = distance * distance * (3f - 2f * distance)
        return 0.20f + 0.40f * (1f - fade)
    }
    val topShare = (height + 1f) * 0.5f
    val peak = 0.72f + (1.371f - 0.72f) * topShare
    return 0.11f + (peak - 0.11f) * abs(height).pow(4.5f)
}
