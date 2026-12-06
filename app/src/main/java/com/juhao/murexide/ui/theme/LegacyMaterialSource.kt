package com.juhao.murexide.ui.theme

import android.graphics.Path
import android.graphics.Picture
import android.os.Build
import android.view.View
import androidx.compose.runtime.snapshots.SnapshotStateObserver
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.node.requireView
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

internal data class LegacyMaterialSourceElement(
    val registry: LegacyBlurRegistry,
    val state: LegacyBlurState
) : ModifierNodeElement<LegacyMaterialSourceNode>() {
    override fun create() = LegacyMaterialSourceNode(registry, state)

    override fun update(node: LegacyMaterialSourceNode) {
        node.update(registry, state)
    }

    override fun InspectorInfo.inspectableProperties() {
        name = "legacyMaterialSource"
    }
}

private class LegacyCaptureSlot {
    val picture = Picture()
    @Volatile var busy = false
}

private data class LegacyCapture(
    val slot: LegacyCaptureSlot,
    val state: LegacyBlurState,
    val generation: Long,
    val sourcePosition: Offset,
    val sourceSize: IntSize,
    val position: Offset,
    val size: IntSize,
    val sampleSize: IntSize,
    val radius: Float,
    val regions: List<Rect>
)

internal class LegacyMaterialSourceNode(
    private var registry: LegacyBlurRegistry,
    private var state: LegacyBlurState
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode {
    private var position = Offset.Zero
    private var sourceSize = IntSize.Zero
    private var slot = LegacyCaptureSlot()
    private val clip = Path()
    private var requests: Channel<LegacyCapture>? = null
    private var capturePending = false
    private var failures = 0
    private var generation = 0L
    private var tailScheduled = false
    private val pictureReads = SnapshotStateObserver { command ->
        if (isAttached) requireView().post { if (isAttached) command() }
    }
    private val wake: () -> Unit = { if (isAttached) invalidateDraw() }
    private val tail = Runnable {
        tailScheduled = false
        if (isAttached && state.regions.isNotEmpty()) invalidateDraw()
    }

    private fun scheduleTail() {
        if (!tailScheduled && isAttached) {
            tailScheduled = true
            requireView().postOnAnimation(tail)
        }
    }

    fun update(newRegistry: LegacyBlurRegistry, newState: LegacyBlurState) {
        if (registry === newRegistry && state === newState) return
        if (state.requestCapture === wake) state.requestCapture = null
        state.frame.value = null
        capturePending = false
        pictureReads.clear(this)
        generation++
        registry = newRegistry
        state = newState
        failures = 0
        if (isAttached) state.requestCapture = wake
        invalidateDraw()
    }

    override fun onAttach() {
        pictureReads.start()
        failures = 0
        capturePending = false
        slot = LegacyCaptureSlot()
        state.requestCapture = wake
        generation++
        val channel = Channel<LegacyCapture>(Channel.CONFLATED, onUndeliveredElement = { it.slot.busy = false })
        requests = channel
        val processor = LegacyBlurProcessor(requireView().context.applicationContext)
        coroutineScope.launch {
            try {
                for (capture in channel) {
                    try {
                        if (capture.state !== state || capture.generation != generation) continue
                        val image = withContext(Dispatchers.Default) {
                            processor.render(capture.slot.picture, capture.sampleSize, capture.radius)
                        }
                        if (isAttached && capture.state === state && capture.generation == generation &&
                            state.regions.isNotEmpty() &&
                            capture.sourcePosition == position && capture.sourceSize == sourceSize &&
                            capture.regions == state.regions.values.toList()
                        ) {
                            val previous = state.frame.value
                            if (previous == null || previous.image !== image || previous.position != capture.position ||
                                previous.size != capture.size
                            ) {
                                state.frame.value = LegacyBlurFrame(image, capture.position, capture.size)
                            }
                        }
                        if (capture.state === state && capture.generation == generation) failures = 0
                    } catch (exception: CancellationException) {
                        throw exception
                    } catch (_: Exception) {
                        if (capture.state === state && capture.generation == generation) {
                            failures++
                            if (failures >= 3) state.frame.value = null
                        }
                    } finally {
                        capture.slot.busy = false
                        if (isAttached && requests === channel && capturePending) scheduleTail()
                    }
                }
            } finally {
                channel.cancel()
                withContext(NonCancellable + Dispatchers.Default) { processor.close() }
            }
        }
    }

    override fun onDetach() {
        requireView().removeCallbacks(tail)
        tailScheduled = false
        pictureReads.stop()
        pictureReads.clear()
        if (state.requestCapture === wake) state.requestCapture = null
        generation++
        requests?.cancel()
        requests = null
        capturePending = false
        state.frame.value = null
    }

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val newPosition = coordinates.positionInWindow()
        if (newPosition != position || sourceSize != coordinates.size) {
            generation++
            position = newPosition
            sourceSize = coordinates.size
            state.frame.value = null
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        if (registry.recording || state.regions.isEmpty() || failures >= 3) {
            drawContent()
            return
        }
        val view = requireView()
        if (!view.isShown || view.windowVisibility != View.VISIBLE) {
            drawContent()
            return
        }
        val width = size.width.roundToInt()
        val height = size.height.roundToInt()
        if (width <= 0 || height <= 0) {
            drawContent()
            return
        }
        val slot = slot
        if (slot.busy) {
            capturePending = true
            drawContent()
            return
        }
        capturePending = false
        val radius = 32.dp.toPx()
        val regions = state.regions.values.toList()
        val padding = radius * 3
        val left = floor(regions.minOf { it.left } - position.x - padding).toInt().coerceIn(0, width)
        val top = floor(regions.minOf { it.top } - position.y - padding).toInt().coerceIn(0, height)
        val right = ceil(regions.maxOf { it.right } - position.x + padding).toInt().coerceIn(0, width)
        val bottom = ceil(regions.maxOf { it.bottom } - position.y + padding).toInt().coerceIn(0, height)
        val captureWidth = right - left
        val captureHeight = bottom - top
        if (captureWidth <= 0 || captureHeight <= 0) {
            drawContent()
            return
        }
        val hardwareFirst = Build.VERSION.SDK_INT < Build.VERSION_CODES.P
        if (hardwareFirst) drawContent()
        slot.busy = true
        val sampleScale = min(1f / 8f, 256f / max(captureWidth, captureHeight))
        val sampleSize = IntSize(
            (captureWidth * sampleScale).roundToInt().coerceAtLeast(1),
            (captureHeight * sampleScale).roundToInt().coerceAtLeast(1)
        )
        val capturedPosition = position
        val original = drawContext.canvas
        var recording = false
        try {
            val canvas = slot.picture.beginRecording(sampleSize.width, sampleSize.height)
            recording = true
            canvas.scale(sampleSize.width.toFloat() / captureWidth, sampleSize.height.toFloat() / captureHeight)
            canvas.translate(-left.toFloat(), -top.toFloat())
            clip.rewind()
            for (region in regions) {
                clip.addRect(
                    region.left - capturedPosition.x - padding,
                    region.top - capturedPosition.y - padding,
                    region.right - capturedPosition.x + padding,
                    region.bottom - capturedPosition.y + padding,
                    Path.Direction.CW
                )
            }
            canvas.clipPath(clip)
            registry.recording = true
            drawContext.canvas = Canvas(canvas)
            pictureReads.observeReads(this@LegacyMaterialSourceNode, { node ->
                if (node.isAttached) node.invalidateDraw()
            }) {
                drawContent()
            }
            drawContext.canvas = original
            registry.recording = false
            slot.picture.endRecording()
            recording = false
            val capture = LegacyCapture(
                slot, state, generation, capturedPosition, IntSize(width, height),
                capturedPosition + Offset(left.toFloat(), top.toFloat()),
                IntSize(captureWidth, captureHeight), sampleSize, radius * sampleScale, regions
            )
            if (requests?.trySend(capture)?.isSuccess != true) slot.busy = false
        } catch (_: Exception) {
            failures++
            slot.busy = false
            if (failures >= 3) state.frame.value = null
        } finally {
            drawContext.canvas = original
            registry.recording = false
            if (recording) slot.picture.endRecording()
            if (!hardwareFirst) drawContent()
        }
    }
}
