package com.juhao.murexide.ui.theme

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.Velocity
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import dev.chrisbanes.haze.hazeSource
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
    val regions = mutableMapOf<Any, Rect>()
    var requestCapture: (() -> Unit)? = null
    var syncRequested = false
}

internal class LegacyBlurRegistry {
    private val states = WeakHashMap<HazeState, LegacyBlurState>()
    var recording = false

    fun stateFor(state: HazeState): LegacyBlurState = states.getOrPut(state) { LegacyBlurState() }
}

@Composable
fun Modifier.materialSource(state: HazeState): Modifier {
    if (!LocalAdvancedMaterialsEnabled.current) return this
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return hazeSource(state)
    val registry = LocalLegacyBlurRegistry.current
    val legacyState = remember(registry, state) { registry.stateFor(state) }
    val motion = remember(legacyState) {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                if (consumed != Offset.Zero || available != Offset.Zero) {
                    legacyState.syncRequested = true
                    legacyState.requestCapture?.invoke()
                }
                return Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                legacyState.syncRequested = true
                legacyState.requestCapture?.invoke()
                return Velocity.Zero
            }
        }
    }
    return this
        .nestedScroll(motion)
        .pointerInput(legacyState) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial)
                    legacyState.syncRequested = true
                    legacyState.requestCapture?.invoke()
                }
            }
        }
        .then(LegacyMaterialSourceElement(registry, legacyState))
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

    val legacyTint = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
    val registry = LocalLegacyBlurRegistry.current
    val legacyState = remember(registry, state) { registry.stateFor(state) }
    val token = remember(legacyState) { Any() }
    DisposableEffect(legacyState, token) {
        onDispose {
            legacyState.regions.remove(token)
            legacyState.requestCapture?.invoke()
        }
    }
    val position = remember { mutableStateOf(Offset.Zero) }
    return onGloballyPositioned {
        val origin = it.positionInWindow()
        position.value = origin
        val region = Rect(origin.x, origin.y, origin.x + it.size.width, origin.y + it.size.height)
        if (legacyState.regions.put(token, region) != region) {
            legacyState.requestCapture?.invoke()
        }
    }.drawWithContent {
        val frame = legacyState.frame.value
        val origin = position.value
        if (!registry.recording) {
            clipRect {
                if (frame != null) {
                    val offset = frame.position - origin
                    drawImage(
                        image = frame.image,
                        dstOffset = IntOffset(offset.x.roundToInt(), offset.y.roundToInt()),
                        dstSize = frame.size
                    )
                }
                drawRect(legacyTint)
            }
        }
        drawContent()
    }
}
