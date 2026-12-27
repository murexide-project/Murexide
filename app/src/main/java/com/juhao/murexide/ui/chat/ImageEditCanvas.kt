package com.juhao.murexide.ui.chat

import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.utils.BrushStroke
import com.juhao.murexide.utils.ImageTextMark
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

internal enum class EditorTool {
    View,
    Crop,
    Pen,
    Highlighter,
    Mosaic,
    Eraser,
    Text
}

internal data class EditSnapshot(
    val bitmap: Bitmap,
    val strokes: List<BrushStroke> = emptyList(),
    val texts: List<ImageTextMark> = emptyList(),
    val clearMetadata: Boolean = false,
    val modified: Boolean = false
)

internal data class EditHistory(
    val current: EditSnapshot,
    val undo: List<EditSnapshot> = emptyList(),
    val redo: List<EditSnapshot> = emptyList()
) {
    fun push(next: EditSnapshot): EditHistory {
        if (next == current) return this
        return copy(current = next, undo = undo + current, redo = emptyList())
    }

    fun undo(): EditHistory {
        if (undo.isEmpty()) return this
        return EditHistory(undo.last(), undo.dropLast(1), redo + current)
    }

    fun redo(): EditHistory {
        if (redo.isEmpty()) return this
        return EditHistory(redo.last(), undo + current, redo.dropLast(1))
    }
}

private enum class DragHandle {
    None,
    Move,
    TopLeft,
    Top,
    TopRight,
    Right,
    BottomRight,
    Bottom,
    BottomLeft,
    Left
}

private const val MaxCropZoom = 5f
private const val MaxViewportZoom = 5f
private const val CropFocusFillFraction = 0.9f
private const val MaxFocusedCropScale = 3f

@Composable
internal fun ImageEditCanvas(
    modifier: Modifier = Modifier,
    image: Bitmap,
    snapshot: EditSnapshot,
    tool: EditorTool,
    color: Color,
    strokeWidth: Float,
    brushShape: String,
    fillShape: Boolean,
    cropRect: Rect,
    rotationOffset: Float,
    flipScale: Float,
    gesturesEnabled: Boolean,
    onCropChange: (Rect) -> Unit,
    onCommit: (EditSnapshot) -> Unit
) {
    var boxSize by remember { mutableStateOf(IntSize.Zero) }
    var activeStroke by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var activeMosaic by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var dragHandle by remember { mutableStateOf(DragHandle.None) }
    var textDialogAt by remember { mutableStateOf<Offset?>(null) }
    var editingText by remember { mutableStateOf<ImageTextMark?>(null) }
    var selectedTextId by remember { mutableLongStateOf(-1L) }
    var movingTextId by remember { mutableLongStateOf(-1L) }
    var cropFrameRect by remember { mutableStateOf<Rect?>(null) }
    var viewportZoom by remember { mutableFloatStateOf(1f) }
    var viewportPan by remember { mutableStateOf(Offset.Zero) }
    var interactionBlocked by remember { mutableStateOf(false) }
    var cropScale by remember { mutableFloatStateOf(1f) }
    var cropLeft by remember { mutableFloatStateOf(0f) }
    var cropTop by remember { mutableFloatStateOf(0f) }
    var cropMappingReady by remember { mutableStateOf(false) }
    var cropAnimationJob by remember { mutableStateOf<Job?>(null) }
    val cropAnimationScope = rememberCoroutineScope()
    val latestSnapshot by rememberUpdatedState(snapshot)
    val latestCropRect by rememberUpdatedState(cropRect)
    val latestOnCommit by rememberUpdatedState(onCommit)
    val latestOnCropChange by rememberUpdatedState(onCropChange)
    val latestGesturesEnabled by rememberUpdatedState(gesturesEnabled)
    val imageBitmap = remember(image) { image.asImageBitmap() }
    val cropColor = MaterialTheme.colorScheme.primary
    val cropHandleColor = MaterialTheme.colorScheme.primaryContainer
    val cropHandleStrokeColor = MaterialTheme.colorScheme.onPrimaryContainer
    val density = LocalDensity.current

    LaunchedEffect(tool) {
        if (tool == EditorTool.Crop) {
            viewportZoom = 1f
            viewportPan = Offset.Zero
        } else {
            cropFrameRect = null
        }
        activeStroke = emptyList()
        activeMosaic = emptyList()
        interactionBlocked = false
        if (tool != EditorTool.Text) {
            selectedTextId = -1L
            movingTextId = -1L
        }
    }

    LaunchedEffect(cropRect) {
        if (tool != EditorTool.Crop) {
            viewportZoom = 1f
            viewportPan = Offset.Zero
        }
    }

    LaunchedEffect(image) {
        viewportZoom = 1f
        viewportPan = Offset.Zero
        cropFrameRect = null
        activeStroke = emptyList()
        activeMosaic = emptyList()
        selectedTextId = -1L
        movingTextId = -1L
    }

    val cropMode = tool == EditorTool.Crop
    val cropPixels = remember(cropRect, image.width, image.height) {
        Rect(
            cropRect.left * image.width,
            cropRect.top * image.height,
            cropRect.right * image.width,
            cropRect.bottom * image.height
        )
    }
    val targetMapping = remember(boxSize, image, cropPixels) {
        MappingTarget(
            size = boxSize,
            imageWidth = image.width.toFloat(),
            imageHeight = image.height.toFloat(),
            focus = cropPixels
        )
    }

    LaunchedEffect(targetMapping, cropMode) {
        cropAnimationJob?.cancel()
        if (!cropMappingReady) {
            cropScale = targetMapping.scale
            cropLeft = targetMapping.imageTopLeft.x
            cropTop = targetMapping.imageTopLeft.y
            cropMappingReady = true
            return@LaunchedEffect
        }
        if (cropMode) {
            val scaleAnimation = Animatable(cropScale, 1f)
            val leftAnimation = Animatable(cropLeft, 1f)
            val topAnimation = Animatable(cropTop, 1f)
            cropAnimationJob = cropAnimationScope.launch {
                coroutineScope {
                    launch {
                        scaleAnimation.animateTo(
                            targetMapping.scale,
                            tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        ) { cropScale = value }
                    }
                    launch {
                        leftAnimation.animateTo(
                            targetMapping.imageTopLeft.x,
                            tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        ) { cropLeft = value }
                    }
                    launch {
                        topAnimation.animateTo(
                            targetMapping.imageTopLeft.y,
                            tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        ) { cropTop = value }
                    }
                }
            }
        } else {
            cropScale = targetMapping.scale
            cropLeft = targetMapping.imageTopLeft.x
            cropTop = targetMapping.imageTopLeft.y
        }
    }

    BoxWithConstraints(
        modifier = modifier.padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        val imageAspect = image.width.toFloat() / image.height.toFloat()
        val availableAspect = with(density) {
            maxWidth.toPx() / maxHeight.toPx().coerceAtLeast(1f)
        }
        val targetWidth = if (imageAspect >= availableAspect) maxWidth else maxHeight * imageAspect
        val targetHeight = if (imageAspect >= availableAspect) maxWidth / imageAspect else maxHeight
        val animatedScale = cropScale
        val animatedLeft = cropLeft
        val animatedTop = cropTop
        val baseTopLeft = Offset(animatedLeft, animatedTop)
        val effectiveScale = if (cropMode) animatedScale else animatedScale * viewportZoom
        val effectiveTopLeft = if (cropMode) {
            baseTopLeft
        } else {
            clampViewportTopLeft(
                baseTopLeft + viewportPan,
                effectiveScale,
                boxSize,
                image.width,
                image.height
            )
        }
        val mapping = remember(boxSize, image, effectiveScale, effectiveTopLeft) {
            ImageMapping(
                size = boxSize,
                imageWidth = image.width.toFloat(),
                imageHeight = image.height.toFloat(),
                scale = effectiveScale,
                imageTopLeft = effectiveTopLeft
            )
        }
        val latestMapping by rememberUpdatedState(mapping)
        val latestBaseScale by rememberUpdatedState(animatedScale)
        val latestBaseTopLeft by rememberUpdatedState(baseTopLeft)
        val latestViewportZoom by rememberUpdatedState(viewportZoom)
        val latestViewportPan by rememberUpdatedState(viewportPan)
        val latestBoxSize by rememberUpdatedState(boxSize)
        val rotationRadians = abs(rotationOffset) * PI.toFloat() / 180f
        val rotationFit = 1f / (abs(cos(rotationRadians)) + abs(sin(rotationRadians))).coerceAtLeast(0.01f)

        Box(
            modifier = Modifier
                .width(targetWidth)
                .height(targetHeight)
                .animateContentSize(tween(170))
                .graphicsLayer {
                    rotationZ = rotationOffset
                    scaleX = flipScale * rotationFit
                    scaleY = rotationFit
                }
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .onSizeChanged { boxSize = it }
                .pointerInput(tool, image, gesturesEnabled) {
                    if (tool != EditorTool.Crop || !latestGesturesEnabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startMapping = latestMapping
                        val startCrop = latestCropRect
                        var frame = cropFrameRect ?: startMapping.rectToScreen(
                            Rect(
                                startCrop.left * image.width,
                                startCrop.top * image.height,
                                startCrop.right * image.width,
                                startCrop.bottom * image.height
                            )
                        )
                        cropFrameRect = frame
                        var cropDragHandle = hitCropHandle(
                            crop = frame,
                            point = down.position,
                            tolerance = 52.dp.toPx()
                        )
                        dragHandle = cropDragHandle
                        var lastCentroid: Offset? = null
                        var lastDistance: Float? = null
                        var gestureBaseScale = cropScale
                        var gestureBaseLeft = cropLeft
                        var gestureBaseTop = cropTop
                        var gestureZoom = 1f
                        var gesturePan = Offset.Zero
                        var pendingCrop = latestCropRect
                        var cropChanged = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                val currentCentroid = pressed.map { it.position }.averageOffset()
                                val currentDistance = pressed.averageDistanceTo(currentCentroid).coerceAtLeast(1f)
                                val previousCentroid = lastCentroid
                                val previousDistance = lastDistance
                                lastCentroid = currentCentroid
                                lastDistance = currentDistance
                                cropDragHandle = DragHandle.None
                                dragHandle = DragHandle.None
                                if (previousCentroid == null || previousDistance == null) {
                                    cropAnimationJob?.cancel()
                                    gestureBaseScale = cropScale
                                    gestureBaseLeft = cropLeft
                                    gestureBaseTop = cropTop
                                    gestureZoom = 1f
                                    gesturePan = Offset.Zero
                                    pressed.forEach { it.consume() }
                                    continue
                                }
                                val zoomChange = (currentDistance / previousDistance).takeIf { it.isFinite() } ?: 1f
                                if (cropFrameRect == null) cropFrameRect = frame
                                val gestureBaseTopLeft = Offset(gestureBaseLeft, gestureBaseTop)
                                val oldTopLeft = gestureBaseTopLeft + gesturePan
                                val minZoom = minCropZoomFor(frame, image.width.toFloat(), image.height.toFloat(), gestureBaseScale)
                                val nextZoom = (gestureZoom * zoomChange).coerceIn(minZoom, MaxCropZoom)
                                val appliedZoomChange = if (gestureZoom > 0f) nextZoom / gestureZoom else 1f
                                val nextTopLeft = currentCentroid - (previousCentroid - oldTopLeft) * appliedZoomChange
                                val nextPan = nextTopLeft - gestureBaseTopLeft
                                val nextScale = gestureBaseScale * nextZoom
                                gestureZoom = nextZoom
                                gesturePan = nextPan
                                cropScale = nextScale
                                cropLeft = nextTopLeft.x
                                cropTop = nextTopLeft.y
                                pendingCrop = startMapping.copyWith(
                                    scale = nextScale,
                                    imageTopLeft = nextTopLeft
                                ).screenRectToImage(frame).coerceToImage(image.width.toFloat(), image.height.toFloat(), 1f).normalizeCrop(image)
                                cropChanged = true
                                pressed.forEach { it.consume() }
                            } else {
                                lastCentroid = null
                                lastDistance = null
                                if (cropDragHandle != DragHandle.None) {
                                    val change = pressed.first()
                                    val dragAmount = change.positionChange()
                                    if (dragAmount != Offset.Zero) {
                                        frame = frame.withDrag(
                                            cropDragHandle,
                                            dragAmount,
                                            size.width.toFloat(),
                                            size.height.toFloat()
                                        )
                                        cropFrameRect = frame
                                        pendingCrop = latestMapping.screenRectToImage(frame)
                                            .coerceToImage(image.width.toFloat(), image.height.toFloat(), 1f)
                                            .normalizeCrop(image)
                                        cropChanged = true
                                    }
                                    change.consume()
                                }
                            }
                        }
                        if (cropChanged) latestOnCropChange(pendingCrop)
                        cropFrameRect = null
                        dragHandle = DragHandle.None
                    }
                }
                .pointerInput(tool, image, gesturesEnabled) {
                    if (tool != EditorTool.Text || !latestGesturesEnabled) return@pointerInput
                    detectTapGestures { tap ->
                        val imagePoint = latestMapping.toImage(tap) ?: return@detectTapGestures
                        val text = latestSnapshot.findTextAt(imagePoint, image)
                        selectedTextId = text?.id ?: -1L
                        if (text == null) {
                            textDialogAt = Offset(
                                (imagePoint.x / image.width).coerceIn(0f, 1f),
                                (imagePoint.y / image.height).coerceIn(0f, 1f)
                            )
                        }
                    }
                }
                .pointerInput(tool, color, strokeWidth, brushShape, fillShape, image, gesturesEnabled) {
                    if (tool == EditorTool.Crop || !latestGesturesEnabled) return@pointerInput
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val gestureMapping = latestMapping
                        val startPoint = gestureMapping.toImage(down.position)
                        when (tool) {
                            EditorTool.Pen,
                            EditorTool.Highlighter -> if (startPoint != null) {
                                activeStroke = listOf(startPoint.normalizePoint(image))
                            }
                            EditorTool.Mosaic,
                            EditorTool.Eraser -> if (startPoint != null) {
                                activeMosaic = listOf(startPoint.normalizePoint(image))
                            }
                            EditorTool.Text -> {
                                movingTextId = startPoint?.let { latestSnapshot.findTextAt(it, image)?.id } ?: -1L
                                selectedTextId = movingTextId
                            }
                            else -> Unit
                        }
                        val textTransformId = if (tool == EditorTool.Text && movingTextId == selectedTextId) movingTextId else -1L
                        var lastCentroid: Offset? = null
                        var lastDistance: Float? = null
                        var lastAngle: Float? = null
                        var gestureZoom = latestViewportZoom
                        var gesturePan = latestViewportPan
                        val baseScale = latestBaseScale
                        val baseTopLeft = latestBaseTopLeft
                        var viewportChanged = false
                        var dragPastSlop = false
                        while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.isEmpty()) break
                            if (pressed.size >= 2) {
                                interactionBlocked = true
                                activeStroke = emptyList()
                                activeMosaic = emptyList()
                                movingTextId = -1L
                                val currentCentroid = pressed.map { it.position }.averageOffset()
                                val currentDistance = pressed.averageDistanceTo(currentCentroid).coerceAtLeast(1f)
                                val currentAngle = pressed.angleBetweenFirstPair()
                                val previousCentroid = lastCentroid
                                val previousDistance = lastDistance
                                val previousAngle = lastAngle
                                lastCentroid = currentCentroid
                                lastDistance = currentDistance
                                lastAngle = currentAngle
                                if (previousCentroid == null || previousDistance == null) {
                                    gestureZoom = latestViewportZoom
                                    gesturePan = latestViewportPan
                                    pressed.forEach { it.consume() }
                                    continue
                                }
                                val zoomChange = (currentDistance / previousDistance).takeIf { it.isFinite() } ?: 1f
                                if (textTransformId >= 0L && previousAngle != null) {
                                    val transformed = latestSnapshot.copy(
                                        texts = latestSnapshot.texts.map { mark ->
                                            if (mark.id == textTransformId) {
                                                mark.copy(
                                                    sizeFraction = (mark.sizeFraction * zoomChange).coerceIn(0.02f, 0.35f),
                                                    rotation = mark.rotation + angleDelta(previousAngle, currentAngle)
                                                )
                                            } else {
                                                mark
                                            }
                                        },
                                        modified = true
                                    )
                                    latestOnCommit(transformed)
                                    pressed.forEach { it.consume() }
                                    continue
                                }
                                val oldTopLeft = baseTopLeft + gesturePan
                                val minZoom = minViewportZoom(baseScale, latestBoxSize, image.width.toFloat(), image.height.toFloat())
                                val nextZoom = (gestureZoom * zoomChange).coerceIn(minZoom, MaxViewportZoom)
                                val appliedZoomChange = if (gestureZoom > 0f) nextZoom / gestureZoom else 1f
                                val nextTopLeft = currentCentroid - (previousCentroid - oldTopLeft) * appliedZoomChange
                                val clampedTopLeft = clampViewportTopLeft(
                                    nextTopLeft,
                                    baseScale * nextZoom,
                                    latestBoxSize,
                                    image.width,
                                    image.height
                                )
                                val nextPan = clampedTopLeft - baseTopLeft
                                gestureZoom = nextZoom
                                gesturePan = nextPan
                                viewportZoom = nextZoom
                                viewportPan = nextPan
                                viewportChanged = true
                                pressed.forEach { it.consume() }
                            } else {
                                lastCentroid = null
                                lastDistance = null
                                lastAngle = null
                                val change = pressed.first()
                                if (!dragPastSlop) {
                                    if (change.positionChange().getDistance() > viewConfiguration.touchSlop) {
                                        dragPastSlop = true
                                    }
                                }
                                if (interactionBlocked) {
                                    change.consume()
                                    continue
                                }
                                if (dragPastSlop) {
                                    val currentMapping = latestMapping
                                    val imagePoint = currentMapping.toImage(change.position)
                                    val imageDelta = currentMapping.deltaToImage(change.positionChange())
                                    when (tool) {
                                        EditorTool.Pen,
                                        EditorTool.Highlighter -> if (imagePoint != null) {
                                            val point = imagePoint.normalizePoint(image)
                                            activeStroke = if (activeStroke.isEmpty()) listOf(point) else activeStroke + point
                                        }
                                        EditorTool.Mosaic,
                                        EditorTool.Eraser -> if (imagePoint != null) {
                                            val point = imagePoint.normalizePoint(image)
                                            activeMosaic = if (activeMosaic.isEmpty()) listOf(point) else activeMosaic + point
                                        }
                                        EditorTool.Text -> if (movingTextId >= 0) {
                                            val dx = imageDelta.x / image.width
                                            val dy = imageDelta.y / image.height
                                            val moved = latestSnapshot.copy(
                                                texts = latestSnapshot.texts.map { mark ->
                                                    if (mark.id == movingTextId) {
                                                        mark.copy(
                                                            x = (mark.x + dx).coerceIn(0f, 1f),
                                                            y = (mark.y + dy).coerceIn(0f, 1f)
                                                        )
                                                    } else {
                                                        mark
                                                    }
                                                },
                                                modified = true
                                            )
                                            latestOnCommit(moved)
                                        }
                                        else -> Unit
                                    }
                                    change.consume()
                                }
                            }
                        }
                        if (!viewportChanged) interactionBlocked = false
                        if (interactionBlocked) {
                            activeStroke = emptyList()
                            activeMosaic = emptyList()
                            movingTextId = -1L
                            interactionBlocked = false
                            return@awaitEachGesture
                        }
                        when (tool) {
                            EditorTool.Pen -> {
                                if (activeStroke.isNotEmpty()) {
                                    val shapeName = brushShape
                                    latestOnCommit(
                                        latestSnapshot.copy(
                                            strokes = latestSnapshot.strokes + BrushStroke(
                                                points = normalizeShapePoints(activeStroke, shapeName),
                                                colorArgb = color.toArgb(),
                                                widthFraction = strokeWidth,
                                                shape = shapeName,
                                                filled = fillShape && (shapeName == "矩形" || shapeName == "圆形")
                                            ),
                                            modified = true
                                        )
                                    )
                                }
                                activeStroke = emptyList()
                            }
                            EditorTool.Highlighter -> {
                                if (activeStroke.isNotEmpty()) {
                                    latestOnCommit(
                                        latestSnapshot.copy(
                                            strokes = latestSnapshot.strokes + BrushStroke(
                                                points = activeStroke,
                                                colorArgb = color.toArgb(),
                                                widthFraction = strokeWidth,
                                                shape = "高亮"
                                            ),
                                            modified = true
                                        )
                                    )
                                }
                                activeStroke = emptyList()
                            }
                            EditorTool.Mosaic -> {
                                if (activeMosaic.isNotEmpty()) {
                                    latestOnCommit(
                                        latestSnapshot.copy(
                                            strokes = latestSnapshot.strokes + BrushStroke(
                                                points = activeMosaic,
                                                colorArgb = color.toArgb(),
                                                widthFraction = strokeWidth,
                                                shape = "马赛克"
                                            ),
                                            modified = true
                                        )
                                    )
                                }
                                activeMosaic = emptyList()
                            }
                            EditorTool.Eraser -> {
                                if (activeMosaic.isNotEmpty()) {
                                    val latest = latestSnapshot
                                    val erased = eraseStrokes(
                                        latest.strokes,
                                        activeMosaic,
                                        maxOf(latest.bitmap.width, latest.bitmap.height) * strokeWidth * 0.7f,
                                        latest.bitmap.width,
                                        latest.bitmap.height
                                    )
                                    if (erased != latest.strokes) {
                                        latestOnCommit(latest.copy(strokes = erased, modified = true))
                                    }
                                }
                                activeMosaic = emptyList()
                            }
                            EditorTool.Text -> {
                                movingTextId = -1L
                            }
                            else -> Unit
                        }
                    }
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawImage(
                    image = imageBitmap,
                    dstOffset = IntOffset(
                        mapping.imageTopLeft.x.roundToInt(),
                        mapping.imageTopLeft.y.roundToInt()
                    ),
                    dstSize = IntSize(
                        mapping.imageScreenSize.width.roundToInt(),
                        mapping.imageScreenSize.height.roundToInt()
                    )
                )
                drawEditorOverlay(
                    source = image,
                    mapping = mapping,
                    snapshot = snapshot,
                    tool = tool,
                    selectedTextId = selectedTextId,
                    activeStroke = activeStroke,
                    activeMosaic = activeMosaic,
                    activeColor = color,
                    activeStrokeWidth = strokeWidth,
                    brushShape = brushShape,
                    fillShape = fillShape,
                    cropColor = cropColor,
                    cropHandleColor = cropHandleColor,
                    cropHandleStrokeColor = cropHandleStrokeColor,
                    cropFrameOverride = cropFrameRect,
                    cropRectPixels = cropPixels
                )
            }
            if (tool == EditorTool.Text && selectedTextId >= 0) {
                val selected = snapshot.texts.firstOrNull { it.id == selectedTextId }
                if (selected != null) {
                    val selectedPoint = mapping.toScreen(
                        Offset(selected.x * image.width, selected.y * image.height)
                    )
                    val xOffset = with(density) { 56.dp.toPx() }
                    val yOffset = with(density) { 56.dp.toPx() }
                    val textSizePx = selected.sizeFraction * maxOf(image.width, image.height)
                    TextActionBar(
                        modifier = Modifier.offset {
                            IntOffset(
                                x = (selectedPoint.x - xOffset).roundToInt(),
                                y = (selectedPoint.y - mapping.strokeToScreen(textSizePx) - yOffset).roundToInt()
                            )
                        },
                        onEdit = { editingText = selected },
                        onDelete = {
                            selectedTextId = -1L
                            latestOnCommit(
                                latestSnapshot.copy(
                                    texts = latestSnapshot.texts.filterNot { it.id == selected.id },
                                    modified = true
                                )
                            )
                        }
                    )
                }
            }
        }
    }

    textDialogAt?.let { position ->
        AddTextDialog(
            color = color,
            onDismiss = { textDialogAt = null },
            onAdd = { text, sizeFraction ->
                val mark = ImageTextMark(
                    text = text,
                    x = position.x,
                    y = position.y,
                    colorArgb = color.toArgb(),
                    sizeFraction = sizeFraction
                )
                latestOnCommit(latestSnapshot.copy(texts = latestSnapshot.texts + mark, modified = true))
                textDialogAt = null
            }
        )
    }

    editingText?.let { mark ->
        EditTextDialog(
            mark = mark,
            onDismiss = { editingText = null },
            onSave = { text ->
                latestOnCommit(
                    latestSnapshot.copy(
                        texts = latestSnapshot.texts.map { if (it.id == mark.id) it.copy(text = text) else it },
                        modified = true
                    )
                )
                editingText = null
            },
            onDelete = {
                selectedTextId = -1L
                latestOnCommit(
                    latestSnapshot.copy(
                        texts = latestSnapshot.texts.filterNot { it.id == mark.id },
                        modified = true
                    )
                )
                editingText = null
            }
        )
    }
}

@Composable
private fun TextActionBar(
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Row(modifier = modifier) {
        FilledTonalIconButton(onClick = onEdit) {
            Icon(AppIcons.Edit, contentDescription = "编辑文字")
        }
        FilledTonalIconButton(onClick = onDelete) {
            Icon(AppIcons.Delete, contentDescription = "删除文字")
        }
    }
}

@Composable
private fun AddTextDialog(
    color: Color,
    onDismiss: () -> Unit,
    onAdd: (String, Float) -> Unit
) {
    var value by remember { mutableStateOf("") }
    var sizeFraction by remember { mutableFloatStateOf(0.06f) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(AppIcons.TextFields, contentDescription = null, tint = color) },
        title = { Text("添加文字") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = value,
                    onValueChange = { value = it },
                    singleLine = false,
                    label = { Text("文字内容") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("字号 ${(sizeFraction * 100).roundToInt()}", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = sizeFraction,
                    onValueChange = { sizeFraction = it },
                    valueRange = 0.03f..0.18f,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { if (value.isNotBlank()) onAdd(value.trim(), sizeFraction) }) {
                Text("添加")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun EditTextDialog(
    mark: ImageTextMark,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
    onDelete: () -> Unit
) {
    var value by remember(mark.id) { mutableStateOf(mark.text) }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(AppIcons.Edit, contentDescription = null, tint = Color(mark.colorArgb)) },
        title = { Text("编辑文字") },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                singleLine = false,
                label = { Text("文字内容") },
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(onClick = { if (value.isNotBlank()) onSave(value.trim()) }) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDelete) {
                Icon(AppIcons.Delete, contentDescription = null)
                Text("删除")
            }
        }
    )
}

private data class MappingTarget(
    val scale: Float,
    val imageTopLeft: Offset
) {
    companion object {
        operator fun invoke(
            size: IntSize,
            imageWidth: Float,
            imageHeight: Float,
            focus: Rect
        ): MappingTarget {
            if (size.width <= 0 || size.height <= 0 || imageWidth <= 0f || imageHeight <= 0f) {
                return MappingTarget(scale = 1f, imageTopLeft = Offset.Zero)
            }
            val fullFitScale = min(
                if (imageWidth == 0f) 1f else size.width / imageWidth,
                if (imageHeight == 0f) 1f else size.height / imageHeight
            )
            val safeFocus = focus.coerceToImage(imageWidth, imageHeight, 1f)
            val focusFitScale = min(
                if (safeFocus.width == 0f) fullFitScale else size.width / safeFocus.width,
                if (safeFocus.height == 0f) fullFitScale else size.height / safeFocus.height
            ) * CropFocusFillFraction
            val scale = focusFitScale
                .coerceAtLeast(fullFitScale)
                .coerceAtMost(fullFitScale * MaxFocusedCropScale)
            return MappingTarget(
                scale = scale,
                imageTopLeft = Offset(
                    size.width / 2f - safeFocus.center.x * scale,
                    size.height / 2f - safeFocus.center.y * scale
                )
            )
        }
    }
}

private fun minCropZoomFor(
    frame: Rect,
    imageWidth: Float,
    imageHeight: Float,
    baseScale: Float
): Float {
    if (imageWidth <= 0f || imageHeight <= 0f || baseScale <= 0f) return 1f
    val absoluteScale = max(frame.width / imageWidth, frame.height / imageHeight)
    return (absoluteScale / baseScale)
        .takeIf { it.isFinite() }
        ?.coerceIn(0.05f, 1f)
        ?: 1f
}

private fun minViewportZoom(
    baseScale: Float,
    size: IntSize,
    imageWidth: Float,
    imageHeight: Float
): Float {
    if (baseScale <= 0f) return 1f
    val fullScale = fullImageFitScale(size, imageWidth, imageHeight)
    return (fullScale / baseScale)
        .takeIf { it.isFinite() }
        ?.coerceIn(0.05f, 1f)
        ?: 1f
}

private fun fullImageFitScale(size: IntSize, imageWidth: Float, imageHeight: Float): Float {
    if (size.width <= 0 || size.height <= 0 || imageWidth <= 0f || imageHeight <= 0f) return 1f
    return min(size.width / imageWidth, size.height / imageHeight)
}

private fun clampViewportTopLeft(
    topLeft: Offset,
    scale: Float,
    box: IntSize,
    imageWidth: Int,
    imageHeight: Int
): Offset {
    if (box.width <= 0 || box.height <= 0 || scale <= 0f) return topLeft
    val width = imageWidth * scale
    val height = imageHeight * scale
    val x = if (width <= box.width) {
        (box.width - width) / 2f
    } else {
        topLeft.x.coerceIn(box.width - width, 0f)
    }
    val y = if (height <= box.height) {
        (box.height - height) / 2f
    } else {
        topLeft.y.coerceIn(box.height - height, 0f)
    }
    return Offset(x, y)
}

private fun List<PointerInputChange>.angleBetweenFirstPair(): Float {
    if (size < 2) return 0f
    val first = this[0].position
    val second = this[1].position
    return atan2(second.y - first.y, second.x - first.x) * 57.29578f
}

private fun angleDelta(previous: Float, current: Float): Float {
    var delta = current - previous
    while (delta > 180f) delta -= 360f
    while (delta < -180f) delta += 360f
    return delta
}

private class ImageMapping(
    private val size: IntSize,
    private val imageWidth: Float,
    private val imageHeight: Float,
    val scale: Float,
    val imageTopLeft: Offset
) {
    val imageScreenSize: Size

    init {
        imageScreenSize = Size(imageWidth * scale, imageHeight * scale)
    }

    fun toImage(point: Offset): Offset? {
        if (scale <= 0f) return null
        val x = (point.x - imageTopLeft.x) / scale
        val y = (point.y - imageTopLeft.y) / scale
        if (x !in 0f..imageWidth || y !in 0f..imageHeight) return null
        return Offset(x, y)
    }

    fun screenRectToImage(rect: Rect): Rect {
        val topLeft = toImage(rect.topLeft) ?: Offset.Zero
        val bottomRight = toImage(rect.bottomRight) ?: Offset(imageWidth, imageHeight)
        return Rect(topLeft, bottomRight)
    }

    fun copyWith(scale: Float, imageTopLeft: Offset): ImageMapping {
        return ImageMapping(size, imageWidth, imageHeight, scale, imageTopLeft)
    }

    fun toScreen(point: Offset): Offset = Offset(point.x * scale + imageTopLeft.x, point.y * scale + imageTopLeft.y)

    fun rectToScreen(rect: Rect): Rect {
        val topLeft = toScreen(Offset(rect.left, rect.top))
        val bottomRight = toScreen(Offset(rect.right, rect.bottom))
        return Rect(topLeft, bottomRight)
    }

    fun deltaToImage(delta: Offset): Offset = if (scale <= 0f) Offset.Zero else Offset(delta.x / scale, delta.y / scale)

    fun strokeToScreen(value: Float): Float = value * scale
}

private fun DrawScope.drawEditorOverlay(
    source: Bitmap,
    mapping: ImageMapping,
    snapshot: EditSnapshot,
    tool: EditorTool,
    selectedTextId: Long,
    activeStroke: List<Pair<Float, Float>>,
    activeMosaic: List<Pair<Float, Float>>,
    activeColor: Color,
    activeStrokeWidth: Float,
    brushShape: String,
    fillShape: Boolean,
    cropColor: Color,
    cropHandleColor: Color,
    cropHandleStrokeColor: Color,
    cropFrameOverride: Rect?,
    cropRectPixels: Rect
) {
    val displayedStrokes = if (tool == EditorTool.Eraser && activeMosaic.isNotEmpty()) {
        eraseStrokes(
            snapshot.strokes,
            activeMosaic,
            maxOf(source.width, source.height) * activeStrokeWidth * 0.7f,
            source.width,
            source.height
        )
    } else {
        snapshot.strokes
    }
    displayedStrokes.forEach { stroke ->
        if (stroke.shape == "马赛克") {
            drawMosaicPreview(source, mapping, stroke)
        } else {
            drawStrokePreview(mapping, source, stroke)
        }
    }
    snapshot.texts.forEach { mark ->
        val point = mapping.toScreen(Offset(mark.x * source.width, mark.y * source.height))
        val textSizePx = mark.sizeFraction * maxOf(source.width, source.height)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mark.colorArgb
            textSize = mapping.strokeToScreen(textSizePx)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            setShadowLayer(4f, 0f, 2f, android.graphics.Color.argb(120, 0, 0, 0))
        }
        val nativeCanvas = drawContext.canvas.nativeCanvas
        nativeCanvas.save()
        nativeCanvas.rotate(mark.rotation, point.x, point.y)
        nativeCanvas.drawText(mark.text, point.x, point.y, paint)
        nativeCanvas.restore()
        if (mark.id == selectedTextId && tool == EditorTool.Text) {
            val bounds = mark.screenBounds(source, mapping)
            drawRoundRect(
                color = cropColor,
                topLeft = bounds.topLeft,
                size = bounds.size,
                cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx()),
                style = Stroke(
                    width = 2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 8.dp.toPx()))
                )
            )
        }
    }
    if (tool == EditorTool.Pen || tool == EditorTool.Highlighter) {
        if (activeStroke.isNotEmpty()) {
            val shapeName = if (tool == EditorTool.Pen) brushShape else "高亮"
            val points = if (tool == EditorTool.Pen) normalizeShapePoints(activeStroke, shapeName) else activeStroke
            drawStrokePreview(
                mapping,
                source,
                BrushStroke(
                    points = points,
                    colorArgb = activeColor.toArgb(),
                    widthFraction = activeStrokeWidth,
                    shape = shapeName,
                    filled = tool == EditorTool.Pen && fillShape && (shapeName == "矩形" || shapeName == "圆形")
                )
            )
        }
    }
    if (tool == EditorTool.Mosaic && activeMosaic.isNotEmpty()) {
        drawMosaicPreview(
            source,
            mapping,
            BrushStroke(
                points = activeMosaic,
                colorArgb = activeColor.toArgb(),
                widthFraction = activeStrokeWidth,
                shape = "马赛克"
            )
        )
    }
    if (tool == EditorTool.Eraser) {
        val radius = mapping.strokeToScreen(maxOf(source.width, source.height) * activeStrokeWidth * 0.7f)
        activeMosaic.forEach { point ->
            drawCircle(
                color = Color.White.copy(alpha = 0.72f),
                radius = radius,
                center = mapping.toScreen(Offset(point.first * source.width, point.second * source.height))
            )
        }
    }
    if (tool != EditorTool.Crop) return
    val crop = cropFrameOverride ?: mapping.rectToScreen(cropRectPixels)
    val mask = Color(0x66000000)
    drawRect(mask, topLeft = Offset.Zero, size = Size(size.width, crop.top.coerceAtLeast(0f)))
    drawRect(mask, topLeft = Offset(0f, crop.bottom), size = Size(size.width, (size.height - crop.bottom).coerceAtLeast(0f)))
    drawRect(mask, topLeft = Offset(0f, crop.top), size = Size(crop.left.coerceAtLeast(0f), crop.height))
    drawRect(mask, topLeft = Offset(crop.right, crop.top), size = Size((size.width - crop.right).coerceAtLeast(0f), crop.height))
    val cornerRadius = 14.dp.toPx().coerceAtMost(min(crop.width, crop.height) / 5f)
    drawRoundRect(
        color = Color.White.copy(alpha = 0.92f),
        topLeft = crop.topLeft,
        size = crop.size,
        cornerRadius = CornerRadius(cornerRadius, cornerRadius),
        style = Stroke(width = 5.dp.toPx())
    )
    drawRoundRect(
        color = cropColor,
        topLeft = crop.topLeft,
        size = crop.size,
        cornerRadius = CornerRadius(cornerRadius, cornerRadius),
        style = Stroke(width = 3.dp.toPx())
    )
    val gridColor = Color.White.copy(alpha = 0.38f)
    val gridWidth = 1.dp.toPx()
    val gridPathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 8.dp.toPx()))
    listOf(crop.left + crop.width / 3f, crop.left + crop.width * 2f / 3f).forEach { x ->
        drawLine(gridColor, Offset(x, crop.top), Offset(x, crop.bottom), strokeWidth = gridWidth, pathEffect = gridPathEffect)
    }
    listOf(crop.top + crop.height / 3f, crop.top + crop.height * 2f / 3f).forEach { y ->
        drawLine(gridColor, Offset(crop.left, y), Offset(crop.right, y), strokeWidth = gridWidth, pathEffect = gridPathEffect)
    }
    val sideHandleWidth = 34.dp.toPx()
    val sideHandleHeight = 7.dp.toPx()
    val cornerHandleRadius = 10.dp.toPx()
    val handleStrokeWidth = 2.dp.toPx()
    fun drawRoundHandle(center: Offset, width: Float, height: Float) {
        val topLeft = Offset(center.x - width / 2f, center.y - height / 2f)
        drawRoundRect(
            color = cropHandleColor,
            topLeft = topLeft,
            size = Size(width, height),
            cornerRadius = CornerRadius(height / 2f, height / 2f)
        )
        drawRoundRect(
            color = cropHandleStrokeColor.copy(alpha = 0.9f),
            topLeft = topLeft,
            size = Size(width, height),
            cornerRadius = CornerRadius(height / 2f, height / 2f),
            style = Stroke(width = handleStrokeWidth)
        )
    }
    fun drawCornerHandle(center: Offset) {
        drawCircle(cropHandleColor, radius = cornerHandleRadius, center = center)
        drawCircle(cropHandleStrokeColor.copy(alpha = 0.9f), radius = cornerHandleRadius, center = center, style = Stroke(width = handleStrokeWidth))
    }
    drawCornerHandle(crop.topLeft)
    drawRoundHandle(Offset(crop.center.x, crop.top), sideHandleWidth, sideHandleHeight)
    drawCornerHandle(crop.topRight)
    drawRoundHandle(Offset(crop.right, crop.center.y), sideHandleHeight, sideHandleWidth)
    drawCornerHandle(crop.bottomRight)
    drawRoundHandle(Offset(crop.center.x, crop.bottom), sideHandleWidth, sideHandleHeight)
    drawCornerHandle(crop.bottomLeft)
    drawRoundHandle(Offset(crop.left, crop.center.y), sideHandleHeight, sideHandleWidth)
}

private fun DrawScope.drawStrokePreview(
    mapping: ImageMapping,
    source: Bitmap,
    stroke: BrushStroke
) {
    if (stroke.points.isEmpty()) return
    val raw = Color(
        red = android.graphics.Color.red(stroke.colorArgb) / 255f,
        green = android.graphics.Color.green(stroke.colorArgb) / 255f,
        blue = android.graphics.Color.blue(stroke.colorArgb) / 255f,
        alpha = 1f
    )
    val color = if (stroke.shape == "高亮") raw.copy(alpha = 0.42f) else raw
    val widthMultiplier = if (stroke.shape == "高亮") 1.8f else 1f
    val maxDimension = maxOf(source.width, source.height).toFloat()
    val strokeWidth = mapping.strokeToScreen(stroke.widthFraction * widthMultiplier * maxDimension).coerceAtLeast(3f)
    val points = stroke.points.map {
        mapping.toScreen(Offset(it.first * source.width, it.second * source.height))
    }
    if (points.size == 1) {
        drawCircle(color, strokeWidth / 2f, points.first())
        return
    }
    val path = Path()
    points.forEachIndexed { index, point ->
        if (index == 0) {
            path.moveTo(point.x, point.y)
        } else if (stroke.shape == "画笔") {
            val previous = points[index - 1]
            path.quadraticTo(previous.x, previous.y, (previous.x + point.x) / 2f, (previous.y + point.y) / 2f)
            if (index == points.lastIndex) path.lineTo(point.x, point.y)
        } else {
            path.lineTo(point.x, point.y)
        }
    }
    if (stroke.shape == "矩形" || stroke.shape == "圆形") path.close()
    if (stroke.filled && (stroke.shape == "矩形" || stroke.shape == "圆形")) {
        drawPath(path, color)
    } else {
        drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun DrawScope.drawMosaicPreview(
    source: Bitmap,
    mapping: ImageMapping,
    stroke: BrushStroke
) {
    if (stroke.points.isEmpty()) return
    val maxDimension = maxOf(source.width, source.height).toFloat()
    val brushWidth = maxDimension * stroke.widthFraction * 2f
    val radius = brushWidth / 2f
    val blockSize = maxOf(8, (brushWidth / 3f).roundToInt())
    val visited = HashSet<Long>()
    stroke.points.forEach { point ->
        val cx = point.first.coerceIn(0f, 1f) * source.width
        val cy = point.second.coerceIn(0f, 1f) * source.height
        val startX = (((cx - radius).coerceAtLeast(0f)) / blockSize).toInt() * blockSize
        val endX = (((cx + radius).coerceAtMost(source.width - 1f)) / blockSize).toInt() * blockSize
        val startY = (((cy - radius).coerceAtLeast(0f)) / blockSize).toInt() * blockSize
        val endY = (((cy + radius).coerceAtMost(source.height - 1f)) / blockSize).toInt() * blockSize
        var y = startY
        while (y <= endY) {
            var x = startX
            while (x <= endX) {
                val centerX = x + blockSize / 2f
                val centerY = y + blockSize / 2f
                if (hypot((centerX - cx).toDouble(), (centerY - cy).toDouble()) <= radius + blockSize * 0.72f) {
                    val key = (x.toLong() shl 32) xor y.toLong()
                    if (visited.add(key)) {
                        val right = (x + blockSize).coerceAtMost(source.width)
                        val bottom = (y + blockSize).coerceAtMost(source.height)
                        val sampleX = centerX.toInt().coerceIn(0, source.width - 1)
                        val sampleY = centerY.toInt().coerceIn(0, source.height - 1)
                        val topLeft = mapping.toScreen(Offset(x.toFloat(), y.toFloat()))
                        val bottomRight = mapping.toScreen(Offset(right.toFloat(), bottom.toFloat()))
                        drawRect(
                            color = Color(source.getPixel(sampleX, sampleY)),
                            topLeft = topLeft,
                            size = Size(
                                width = (bottomRight.x - topLeft.x).coerceAtLeast(1f),
                                height = (bottomRight.y - topLeft.y).coerceAtLeast(1f)
                            )
                        )
                    }
                }
                x += blockSize
            }
            y += blockSize
        }
    }
}

private fun EditSnapshot.findTextAt(point: Offset, image: Bitmap): ImageTextMark? {
    val maxDimension = maxOf(image.width, image.height).toFloat()
    return texts.lastOrNull { mark ->
        val size = mark.sizeFraction * maxDimension
        val width = (mark.text.length.coerceAtLeast(1) * size * 0.62f).coerceAtLeast(64f)
        val height = size * 1.35f
        val markX = mark.x * image.width
        val markY = mark.y * image.height
        point.x in (markX - 24f)..(markX + width + 24f) &&
            point.y in (markY - height - 24f)..(markY + 24f)
    }
}

private fun ImageTextMark.screenBounds(source: Bitmap, mapping: ImageMapping): Rect {
    val maxDimension = maxOf(source.width, source.height).toFloat()
    val size = sizeFraction * maxDimension
    val markX = x * source.width
    val markY = y * source.height
    val topLeft = mapping.toScreen(Offset(markX, markY - size * 1.2f))
    val bottomRight = mapping.toScreen(
        Offset(markX + (text.length.coerceAtLeast(1) * size * 0.62f), markY + size * 0.25f)
    )
    return Rect(topLeft, bottomRight).inflate(10f)
}

private fun Rect.inflate(value: Float): Rect = Rect(left - value, top - value, right + value, bottom + value)

private fun hitCropHandle(crop: Rect, point: Offset, tolerance: Float): DragHandle {
    fun nearCorner(corner: Offset) = abs(point.x - corner.x) <= tolerance && abs(point.y - corner.y) <= tolerance
    when {
        nearCorner(crop.topLeft) -> return DragHandle.TopLeft
        nearCorner(crop.topRight) -> return DragHandle.TopRight
        nearCorner(crop.bottomRight) -> return DragHandle.BottomRight
        nearCorner(crop.bottomLeft) -> return DragHandle.BottomLeft
    }
    val insideHorizontalRange = point.x in (crop.left - tolerance)..(crop.right + tolerance)
    val insideVerticalRange = point.y in (crop.top - tolerance)..(crop.bottom + tolerance)
    when {
        insideHorizontalRange && abs(point.y - crop.top) <= tolerance -> return DragHandle.Top
        insideHorizontalRange && abs(point.y - crop.bottom) <= tolerance -> return DragHandle.Bottom
        insideVerticalRange && abs(point.x - crop.left) <= tolerance -> return DragHandle.Left
        insideVerticalRange && abs(point.x - crop.right) <= tolerance -> return DragHandle.Right
    }
    return if (crop.contains(point)) DragHandle.Move else DragHandle.None
}

private fun normalizeShapePoints(points: List<Pair<Float, Float>>, shape: String): List<Pair<Float, Float>> {
    if (points.size < 2 || shape == "画笔") return points
    val minX = points.minOf { it.first }
    val maxX = points.maxOf { it.first }
    val minY = points.minOf { it.second }
    val maxY = points.maxOf { it.second }
    return when (shape) {
        "直线" -> listOf(points.first(), points.last())
        "矩形" -> listOf(minX to minY, maxX to minY, maxX to maxY, minX to maxY, minX to minY)
        "圆形" -> (0..65).map { index ->
            val angle = (index / 64f) * 2f * PI.toFloat()
            ((minX + maxX) / 2f + (maxX - minX) / 2f * cos(angle)) to
                ((minY + maxY) / 2f + (maxY - minY) / 2f * sin(angle))
        }
        else -> points
    }
}

private fun eraseStrokes(
    strokes: List<BrushStroke>,
    eraserPoints: List<Pair<Float, Float>>,
    radiusPx: Float,
    imageWidth: Int,
    imageHeight: Int
): List<BrushStroke> {
    if (eraserPoints.isEmpty()) return strokes
    val step = maxOf(0.75f, radiusPx * 0.25f)
    fun toPixel(point: Pair<Float, Float>): Pair<Float, Float> =
        (point.first * imageWidth) to (point.second * imageHeight)
    val denseEraser = densifyPolyline(eraserPoints.map(::toPixel), step)
    return strokes.flatMap { stroke ->
        val denseStroke = densifyPolyline(stroke.points.map(::toPixel), step)
        val segments = mutableListOf<BrushStroke>()
        val current = mutableListOf<Pair<Float, Float>>()
        denseStroke.forEach { point ->
            val erased = denseEraser.any { eraser ->
                hypot(point.first - eraser.first, point.second - eraser.second) <= radiusPx
            }
            if (erased) {
                if (current.isNotEmpty()) {
                    segments.add(stroke.copy(points = current.map { (it.first / imageWidth) to (it.second / imageHeight) }))
                }
                current.clear()
            } else {
                current.add(point)
            }
        }
        if (current.isNotEmpty()) {
            segments.add(stroke.copy(points = current.map { (it.first / imageWidth) to (it.second / imageHeight) }))
        }
        segments
    }
}

private fun densifyPolyline(
    points: List<Pair<Float, Float>>,
    step: Float
): List<Pair<Float, Float>> {
    if (points.size < 2) return points
    val result = mutableListOf<Pair<Float, Float>>()
    result.add(points.first())
    for (index in 1 until points.size) {
        val start = points[index - 1]
        val end = points[index]
        val distance = hypot(end.first - start.first, end.second - start.second)
        val count = maxOf(1, (distance / step).toInt())
        for (part in 1..count) {
            val t = part.toFloat() / count
            result.add(
                (start.first + (end.first - start.first) * t) to
                    (start.second + (end.second - start.second) * t)
            )
        }
    }
    return result
}

private fun Offset.normalizePoint(image: Bitmap): Pair<Float, Float> =
    (x / image.width).coerceIn(0f, 1f) to (y / image.height).coerceIn(0f, 1f)

private fun Rect.normalizeCrop(image: Bitmap): Rect = Rect(
    (left / image.width).coerceIn(0f, 1f),
    (top / image.height).coerceIn(0f, 1f),
    (right / image.width).coerceIn(0f, 1f),
    (bottom / image.height).coerceIn(0f, 1f)
)

private fun Rect.coerceToImage(width: Float, height: Float, minSize: Float = 32f): Rect {
    val left = left.coerceIn(0f, width)
    val top = top.coerceIn(0f, height)
    val right = right.coerceIn(0f, width)
    val bottom = bottom.coerceIn(0f, height)
    val orderedLeft = min(left, right)
    val orderedRight = max(left, right)
    val orderedTop = min(top, bottom)
    val orderedBottom = max(top, bottom)
    val safeRight = max(orderedRight, orderedLeft + minSize).coerceAtMost(width)
    val safeBottom = max(orderedBottom, orderedTop + minSize).coerceAtMost(height)
    val safeLeft = min(orderedLeft, safeRight - minSize).coerceAtLeast(0f)
    val safeTop = min(orderedTop, safeBottom - minSize).coerceAtLeast(0f)
    return Rect(safeLeft, safeTop, safeRight, safeBottom)
}

private fun Rect.withDrag(handle: DragHandle, imageDelta: Offset, imageWidth: Float, imageHeight: Float): Rect {
    val changed = when (handle) {
        DragHandle.Move -> translate(imageDelta)
        DragHandle.TopLeft -> copy(left = left + imageDelta.x, top = top + imageDelta.y)
        DragHandle.Top -> copy(top = top + imageDelta.y)
        DragHandle.TopRight -> copy(right = right + imageDelta.x, top = top + imageDelta.y)
        DragHandle.Right -> copy(right = right + imageDelta.x)
        DragHandle.BottomRight -> copy(right = right + imageDelta.x, bottom = bottom + imageDelta.y)
        DragHandle.Bottom -> copy(bottom = bottom + imageDelta.y)
        DragHandle.BottomLeft -> copy(left = left + imageDelta.x, bottom = bottom + imageDelta.y)
        DragHandle.Left -> copy(left = left + imageDelta.x)
        DragHandle.None -> this
    }
    if (handle != DragHandle.Move) {
        return changed.coerceToImage(imageWidth, imageHeight)
    }
    val dx = when {
        changed.left < 0f -> -changed.left
        changed.right > imageWidth -> imageWidth - changed.right
        else -> 0f
    }
    val dy = when {
        changed.top < 0f -> -changed.top
        changed.bottom > imageHeight -> imageHeight - changed.bottom
        else -> 0f
    }
    return changed.translate(Offset(dx, dy)).coerceToImage(imageWidth, imageHeight)
}

private fun Rect.copy(
    left: Float = this.left,
    top: Float = this.top,
    right: Float = this.right,
    bottom: Float = this.bottom
) = Rect(left, top, right, bottom)

private fun Offset.distanceTo(other: Offset): Float {
    val dx = x - other.x
    val dy = y - other.y
    return sqrt(dx * dx + dy * dy)
}

private fun List<Offset>.averageOffset(): Offset {
    if (isEmpty()) return Offset.Zero
    val sum = fold(Offset.Zero) { acc, offset -> acc + offset }
    return Offset(sum.x / size, sum.y / size)
}

private fun List<PointerInputChange>.averageDistanceTo(center: Offset): Float {
    if (isEmpty()) return 0f
    return map { it.position.distanceTo(center) }.average().toFloat()
}
