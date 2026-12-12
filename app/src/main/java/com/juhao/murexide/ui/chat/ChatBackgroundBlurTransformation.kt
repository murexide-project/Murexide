package com.juhao.murexide.ui.chat

import android.graphics.Bitmap
import coil.size.Size
import coil.transform.Transformation
import kotlin.math.max
import kotlin.math.roundToInt

internal class ChatBackgroundBlurTransformation(private val radiusPx: Float) : Transformation {
    override val cacheKey = "chat_background_blur_v1:$radiusPx"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        if (radiusPx <= 0f) return input

        val sampling = max(1f, radiusPx / 12f)
        val width = (input.width / sampling).roundToInt().coerceAtLeast(1)
        val height = (input.height / sampling).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(input, width, height, true)
        val pixels = IntArray(width * height)
        scaled.getPixels(pixels, 0, width, 0, 0, width, height)
        if (scaled !== input) scaled.recycle()

        val buffer = IntArray(pixels.size)
        val radius = (radiusPx / sampling).roundToInt().coerceAtLeast(1)
        repeat(3) {
            blurPass(pixels, buffer, width, height, radius)
            blurPass(buffer, pixels, height, width, radius)
        }
        return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
    }

    private fun blurPass(
        input: IntArray,
        output: IntArray,
        width: Int,
        height: Int,
        radius: Int
    ) {
        val divisor = radius * 2 + 1
        for (y in 0 until height) {
            val row = y * width
            var alpha = 0
            var red = 0
            var green = 0
            var blue = 0
            for (offset in -radius..radius) {
                val pixel = input[row + offset.coerceIn(0, width - 1)]
                alpha += pixel ushr 24
                red += pixel ushr 16 and 0xff
                green += pixel ushr 8 and 0xff
                blue += pixel and 0xff
            }
            for (x in 0 until width) {
                output[x * height + y] = ((alpha / divisor) shl 24) or
                    ((red / divisor) shl 16) or
                    ((green / divisor) shl 8) or
                    (blue / divisor)
                val leaving = input[row + (x - radius).coerceIn(0, width - 1)]
                val entering = input[row + (x + radius + 1).coerceIn(0, width - 1)]
                alpha += (entering ushr 24) - (leaving ushr 24)
                red += (entering ushr 16 and 0xff) - (leaving ushr 16 and 0xff)
                green += (entering ushr 8 and 0xff) - (leaving ushr 8 and 0xff)
                blue += (entering and 0xff) - (leaving and 0xff)
            }
        }
    }
}
