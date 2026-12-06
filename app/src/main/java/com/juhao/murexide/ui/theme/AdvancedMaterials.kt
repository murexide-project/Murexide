package com.juhao.murexide.ui.theme

import android.graphics.Bitmap
import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.WeakHashMap
import kotlin.math.roundToInt

val LocalAdvancedMaterialsEnabled = staticCompositionLocalOf { false }
internal val LocalLegacyBlurRegistry = staticCompositionLocalOf { LegacyBlurRegistry() }

internal data class LegacyBlurFrame(
    val image: ImageBitmap,
    val position: Offset,
    val size: IntSize
)

internal class LegacyBlurState {
    val frame = mutableStateOf<LegacyBlurFrame?>(null)
    var position = Offset.Zero
    var size = IntSize.Zero
}

internal class LegacyBlurRegistry {
    private val states = WeakHashMap<HazeState, LegacyBlurState>()

    @Synchronized
    fun stateFor(state: HazeState): LegacyBlurState = states.getOrPut(state) { LegacyBlurState() }

    @Synchronized
    fun containsExternalChanges(changes: Set<Any>): Boolean =
        changes.any { change -> states.values.none { it.frame === change } }
}

@Composable
fun Modifier.materialSource(state: HazeState): Modifier {
    if (!LocalAdvancedMaterialsEnabled.current) return this
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return hazeSource(state)

    val registry = LocalLegacyBlurRegistry.current
    val legacyState = remember(registry, state) { registry.stateFor(state) }
    val layer = rememberGraphicsLayer()
    val requests = remember(layer) { Channel<Unit>(Channel.CONFLATED) }
    val radius = with(LocalDensity.current) { 32.dp.toPx() }

    DisposableEffect(registry, legacyState, requests) {
        val observer = Snapshot.registerApplyObserver { changes, _ ->
            if (registry.containsExternalChanges(changes)) requests.trySend(Unit)
        }
        onDispose {
            observer.dispose()
            requests.close()
            legacyState.frame.value = null
        }
    }
    LaunchedEffect(legacyState, layer, radius) {
        for (request in requests) {
            delay(80)
            while (requests.tryReceive().isSuccess) Unit
            val capturedPosition = legacyState.position
            val capturedSize = legacyState.size
            if (capturedSize.width <= 0 || capturedSize.height <= 0) continue
            try {
                val captured = withTimeoutOrNull(500) { layer.toImageBitmap() }
                if (captured == null) {
                    legacyState.frame.value = null
                    continue
                }
                val image = withContext(Dispatchers.Default) {
                    blurLegacyBitmap(captured.asAndroidBitmap(), radius).asImageBitmap()
                }
                if (legacyState.size == capturedSize && legacyState.position == capturedPosition) {
                    legacyState.frame.value = LegacyBlurFrame(image, capturedPosition, capturedSize)
                } else {
                    requests.trySend(Unit)
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Exception) {
                legacyState.frame.value = null
            }
        }
    }
    return onGloballyPositioned {
        legacyState.position = it.positionInWindow()
        if (legacyState.size != it.size) legacyState.frame.value = null
        legacyState.size = it.size
        requests.trySend(Unit)
    }.drawWithContent {
        layer.record {
            this@drawWithContent.drawContent()
        }
        drawLayer(layer)
        requests.trySend(Unit)
    }
}

@Composable
fun Modifier.materialBlur(state: HazeState, style: HazeBlurStyle): Modifier {
    val surface = MaterialTheme.colorScheme.surfaceContainer
    val tint = surface.copy(alpha = 0.24f)
    val fallback = surface.copy(alpha = 0.68f)
    if (!LocalAdvancedMaterialsEnabled.current) return background(fallback)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return hazeBlur(
            input = HazeInput.Sources(state),
            style = style.then {
                colorEffects(listOf(HazeColorEffect.tint(tint)))
            }
        )
    }

    val registry = LocalLegacyBlurRegistry.current
    val legacyState = remember(registry, state) { registry.stateFor(state) }
    val position = remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned {
        position.value = it.positionInWindow()
    }.drawWithContent {
        val frame = legacyState.frame.value
        clipRect {
            if (frame != null) {
                val offset = frame.position - position.value
                drawImage(
                    image = frame.image,
                    dstOffset = IntOffset(offset.x.roundToInt(), offset.y.roundToInt()),
                    dstSize = frame.size
                )
            }
            drawRect(if (frame != null) tint else fallback)
        }
        drawContent()
    }
}

private fun blurLegacyBitmap(source: Bitmap, radius: Float): Bitmap {
    val width = (source.width / 6).coerceAtLeast(1)
    val height = (source.height / 6).coerceAtLeast(1)
    val software = requireNotNull(source.copy(Bitmap.Config.ARGB_8888, false))
    val scaled = Bitmap.createScaledBitmap(software, width, height, true)
    if (software !== scaled) software.recycle()
    var pixels = IntArray(width * height)
    var buffer = IntArray(pixels.size)
    scaled.getPixels(pixels, 0, width, 0, 0, width, height)
    scaled.recycle()
    val boxRadius = (radius / 6f / 2f).roundToInt().coerceIn(1, 24)
    repeat(3) {
        blurLegacyPass(pixels, buffer, width, height, boxRadius, true)
        val swap = pixels
        pixels = buffer
        buffer = swap
        blurLegacyPass(pixels, buffer, width, height, boxRadius, false)
        val verticalSwap = pixels
        pixels = buffer
        buffer = verticalSwap
    }
    return Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
}

private fun blurLegacyPass(
    source: IntArray,
    target: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    horizontal: Boolean
) {
    val length = if (horizontal) width else height
    val lines = if (horizontal) height else width
    val step = if (horizontal) 1 else width
    val count = radius * 2 + 1
    repeat(lines) { line ->
        val start = if (horizontal) line * width else line
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val color = source[start + offset.coerceIn(0, length - 1) * step]
            alpha += color ushr 24
            red += color ushr 16 and 255
            green += color ushr 8 and 255
            blue += color and 255
        }
        repeat(length) { index ->
            target[start + index * step] = ((alpha / count) shl 24) or
                ((red / count) shl 16) or ((green / count) shl 8) or (blue / count)
            val removed = source[start + (index - radius).coerceIn(0, length - 1) * step]
            val added = source[start + (index + radius + 1).coerceIn(0, length - 1) * step]
            alpha += (added ushr 24) - (removed ushr 24)
            red += (added ushr 16 and 255) - (removed ushr 16 and 255)
            green += (added ushr 8 and 255) - (removed ushr 8 and 255)
            blue += (added and 255) - (removed and 255)
        }
    }
}
