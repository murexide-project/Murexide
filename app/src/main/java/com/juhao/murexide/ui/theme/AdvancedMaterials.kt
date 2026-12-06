package com.juhao.murexide.ui.theme

import android.os.Build
import android.os.SystemClock
import android.view.View
import android.view.ViewTreeObserver
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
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
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.WeakHashMap
import kotlin.math.max
import kotlin.math.min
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
    var consumers = 0
    var requestCapture: (() -> Unit)? = null
}

internal class LegacyBlurRegistry {
    private val states = WeakHashMap<HazeState, LegacyBlurState>()

    @Synchronized
    fun stateFor(state: HazeState): LegacyBlurState = states.getOrPut(state) { LegacyBlurState() }
}

@Composable
fun Modifier.materialSource(state: HazeState): Modifier {
    if (!LocalAdvancedMaterialsEnabled.current) return this
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return hazeSource(state)

    val registry = LocalLegacyBlurRegistry.current
    val legacyState = remember(registry, state) { registry.stateFor(state) }
    val layer = rememberGraphicsLayer()
    val captureLayer = rememberGraphicsLayer()
    val view = LocalView.current
    val requests = remember(layer, view, legacyState) { Channel<Unit>(Channel.CONFLATED) }
    val context = LocalContext.current.applicationContext
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val radius = with(density) { 32.dp.toPx() }

    DisposableEffect(legacyState, requests, view) {
        val request = {
            if (legacyState.consumers > 0 && view.isShown && view.windowVisibility == View.VISIBLE) {
                requests.trySend(Unit)
            }
            Unit
        }
        legacyState.requestCapture = request
        val observer = view.viewTreeObserver
        val listener = ViewTreeObserver.OnPreDrawListener {
            request()
            true
        }
        observer.addOnPreDrawListener(listener)
        onDispose {
            if (observer.isAlive) observer.removeOnPreDrawListener(listener)
            else view.viewTreeObserver.removeOnPreDrawListener(listener)
            legacyState.requestCapture = null
            requests.close()
            legacyState.frame.value = null
        }
    }
    LaunchedEffect(legacyState, layer, captureLayer, requests, density, layoutDirection, context) {
        val processor = LegacyBlurProcessor(context)
        var lastCapture = 0L
        var failures = 0
        try {
            for (request in requests) {
                delay((80L - (SystemClock.uptimeMillis() - lastCapture)).coerceAtLeast(0L))
                while (requests.tryReceive().isSuccess) {}
                if (legacyState.consumers == 0 || !view.isShown ||
                    view.windowVisibility != View.VISIBLE || failures >= 3
                ) continue
                val capturedPosition = legacyState.position
                val capturedSize = legacyState.size
                if (capturedSize.width <= 0 || capturedSize.height <= 0 ||
                    layer.size != capturedSize
                ) continue
                lastCapture = SystemClock.uptimeMillis()
                val sampleScale = min(1f / 6f, 320f / max(capturedSize.width, capturedSize.height))
                val sampleSize = IntSize(
                    (capturedSize.width * sampleScale).roundToInt().coerceAtLeast(1),
                    (capturedSize.height * sampleScale).roundToInt().coerceAtLeast(1)
                )
                try {
                    captureLayer.record(density, layoutDirection, sampleSize) {
                        scale(
                            scaleX = sampleSize.width.toFloat() / capturedSize.width,
                            scaleY = sampleSize.height.toFloat() / capturedSize.height,
                            pivot = Offset.Zero
                        ) {
                            drawLayer(layer)
                        }
                    }
                    val captured = withTimeoutOrNull(500) { captureLayer.toImageBitmap() }
                    if (captured == null) {
                        failures++
                        if (failures >= 3) legacyState.frame.value = null
                        continue
                    }
                    val bitmap = captured.asAndroidBitmap()
                    val force = legacyState.frame.value == null
                    val image = try {
                        withContext(Dispatchers.Default) {
                            processor.blur(bitmap, radius * sampleScale, force)?.asImageBitmap()
                        }
                    } finally {
                        bitmap.recycle()
                    }
                    failures = 0
                    if (legacyState.consumers > 0 && legacyState.size == capturedSize &&
                        legacyState.position == capturedPosition
                    ) {
                        val previous = legacyState.frame.value
                        val nextImage = image ?: previous?.image
                        if (nextImage != null && (image != null || previous?.position != capturedPosition ||
                                previous.size != capturedSize)
                        ) {
                            legacyState.frame.value = LegacyBlurFrame(nextImage, capturedPosition, capturedSize)
                        }
                    } else {
                        legacyState.frame.value = null
                        requests.trySend(Unit)
                    }
                } catch (exception: CancellationException) {
                    throw exception
                } catch (_: Exception) {
                    failures++
                    legacyState.frame.value = null
                }
            }
        } finally {
            withContext(NonCancellable + Dispatchers.Default) { processor.close() }
        }
    }
    return onGloballyPositioned {
        legacyState.position = it.positionInWindow()
        if (legacyState.size != it.size) legacyState.frame.value = null
        legacyState.size = it.size
        legacyState.requestCapture?.invoke()
    }.drawWithContent {
        layer.record {
            this@drawWithContent.drawContent()
        }
        drawLayer(layer)
        legacyState.requestCapture?.invoke()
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
    DisposableEffect(legacyState) {
        legacyState.consumers++
        legacyState.requestCapture?.invoke()
        onDispose { legacyState.consumers-- }
    }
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
