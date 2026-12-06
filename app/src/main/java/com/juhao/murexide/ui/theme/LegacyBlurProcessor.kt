@file:Suppress("DEPRECATION")

package com.juhao.murexide.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Picture
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicBlur
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize

internal class LegacyBlurProcessor(private val context: Context) : AutoCloseable {
    private var renderScript: RenderScript? = null
    private var script: ScriptIntrinsicBlur? = null
    private var input: Allocation? = null
    private var output: Allocation? = null
    private var back: Bitmap? = null
    private var previous: Bitmap? = null
    private var image: ImageBitmap? = null
    private var previousRadius = Float.NaN
    private val canvas = Canvas()

    fun render(picture: Picture, size: IntSize, radius: Float): ImageBitmap {
        var bitmap = back
        if (bitmap == null || bitmap.width != size.width || bitmap.height != size.height) {
            releaseBuffers()
            bitmap = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
            back = bitmap
            previous = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        }
        bitmap.eraseColor(0)
        canvas.setBitmap(bitmap)
        try {
            canvas.drawPicture(picture)
        } finally {
            canvas.setBitmap(null)
        }
        val clampedRadius = radius.coerceIn(0.1f, 25f)
        val cached = image
        if (cached != null && previousRadius == clampedRadius && previous?.sameAs(bitmap) == true) {
            return cached
        }
        val engine = renderScript ?: RenderScript.create(context).also { renderScript = it }
        val blur = script ?: ScriptIntrinsicBlur.create(engine, Element.U8_4(engine)).also { script = it }
        if (input == null || output == null) {
            input = Allocation.createFromBitmap(
                engine, bitmap, Allocation.MipmapControl.MIPMAP_NONE, Allocation.USAGE_SCRIPT
            )
            output = Allocation.createTyped(engine, requireNotNull(input).type)
        } else {
            requireNotNull(input).copyFrom(bitmap)
        }
        blur.setRadius(clampedRadius)
        blur.setInput(requireNotNull(input))
        blur.forEach(requireNotNull(output))
        val result = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
        try {
            requireNotNull(output).copyTo(result)
        } catch (exception: Exception) {
            result.recycle()
            throw exception
        }
        back = previous
        previous = bitmap
        previousRadius = clampedRadius
        return result.asImageBitmap().also { image = it }
    }

    private fun releaseBuffers() {
        input?.destroy()
        input = null
        output?.destroy()
        output = null
        back?.recycle()
        back = null
        previous?.recycle()
        previous = null
        image = null
        previousRadius = Float.NaN
    }

    override fun close() {
        releaseBuffers()
        script?.destroy()
        script = null
        renderScript?.destroy()
        renderScript = null
    }
}
