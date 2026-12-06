@file:Suppress("DEPRECATION")

package com.juhao.murexide.ui.theme

import android.content.Context
import android.graphics.Bitmap
import android.renderscript.Allocation
import android.renderscript.Element
import android.renderscript.RenderScript
import android.renderscript.ScriptIntrinsicBlur

internal class LegacyBlurProcessor(private val context: Context) : AutoCloseable {
    private var renderScript: RenderScript? = null
    private var script: ScriptIntrinsicBlur? = null
    private var input: Allocation? = null
    private var output: Allocation? = null
    private var previous: Bitmap? = null
    private var previousRadius = Float.NaN
    private var width = 0
    private var height = 0

    fun blur(source: Bitmap, radius: Float, force: Boolean): Bitmap? {
        val software = requireNotNull(source.copy(Bitmap.Config.ARGB_8888, false))
        val clampedRadius = radius.coerceIn(0.1f, 25f)
        var retained = false
        try {
            if (!force && previousRadius == clampedRadius && previous?.sameAs(software) == true) return null
            val engine = renderScript ?: RenderScript.create(context).also { renderScript = it }
            val blur = script ?: ScriptIntrinsicBlur.create(engine, Element.U8_4(engine)).also { script = it }
            if (width != software.width || height != software.height || input == null || output == null) {
                input?.destroy()
                input = null
                output?.destroy()
                output = null
                input = Allocation.createFromBitmap(
                    engine, software, Allocation.MipmapControl.MIPMAP_NONE, Allocation.USAGE_SCRIPT
                )
                output = Allocation.createTyped(engine, requireNotNull(input).type)
                width = software.width
                height = software.height
            } else {
                requireNotNull(input).copyFrom(software)
            }
            blur.setRadius(clampedRadius)
            blur.setInput(requireNotNull(input))
            blur.forEach(requireNotNull(output))
            val result = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                requireNotNull(output).copyTo(result)
            } catch (exception: Exception) {
                result.recycle()
                throw exception
            }
            previous?.recycle()
            previous = software
            previousRadius = clampedRadius
            retained = true
            return result
        } finally {
            if (!retained) software.recycle()
        }
    }

    override fun close() {
        previous?.recycle()
        previous = null
        input?.destroy()
        input = null
        output?.destroy()
        output = null
        script?.destroy()
        script = null
        renderScript?.destroy()
        renderScript = null
        width = 0
        height = 0
        previousRadius = Float.NaN
    }
}
