package com.juhao.murexide.ui.chat

import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.utils.BrushStroke
import com.juhao.murexide.utils.ImageMetadata
import com.juhao.murexide.utils.ImageMetadataUtils
import com.juhao.murexide.utils.ImageTextMark
import com.juhao.murexide.utils.cropEditorBitmap
import com.juhao.murexide.utils.decodeEditorBitmap
import com.juhao.murexide.utils.flipEditorBitmap
import com.juhao.murexide.utils.readMediaMetadata
import com.juhao.murexide.utils.renderEditorImage
import com.juhao.murexide.utils.rotateEditorBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin

private data class EditSnapshot(
    val bitmap: Bitmap,
    val strokes: List<BrushStroke> = emptyList(),
    val texts: List<ImageTextMark> = emptyList(),
    val clearMetadata: Boolean = false,
    val modified: Boolean = false
)

private data class EditHistory(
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

private fun rotatePoint(point: Pair<Float, Float>): Pair<Float, Float> = (1f - point.second) to point.first

private fun flipPoint(point: Pair<Float, Float>): Pair<Float, Float> = (1f - point.first) to point.second

private fun rotateSnapshot(snapshot: EditSnapshot, bitmap: Bitmap): EditSnapshot =
    snapshot.copy(
        bitmap = bitmap,
        strokes = snapshot.strokes.map { stroke ->
            stroke.copy(points = stroke.points.map(::rotatePoint))
        },
        texts = snapshot.texts.map { text ->
            text.copy(x = 1f - text.y, y = text.x)
        },
        modified = true
    )

private fun flipSnapshot(snapshot: EditSnapshot, bitmap: Bitmap): EditSnapshot =
    snapshot.copy(
        bitmap = bitmap,
        strokes = snapshot.strokes.map { stroke ->
            stroke.copy(points = stroke.points.map(::flipPoint))
        },
        texts = snapshot.texts.map { text -> text.copy(x = 1f - text.x) },
        modified = true
    )

private fun cropSnapshot(
    snapshot: EditSnapshot,
    bitmap: Bitmap,
    left: Float,
    top: Float,
    right: Float,
    bottom: Float
): EditSnapshot {
    val width = (right - left).coerceAtLeast(0.01f)
    val height = (bottom - top).coerceAtLeast(0.01f)
    fun mapPoint(point: Pair<Float, Float>): Pair<Float, Float> =
        ((point.first - left) / width) to ((point.second - top) / height)
    return snapshot.copy(
        bitmap = bitmap,
        strokes = snapshot.strokes.map { stroke ->
            stroke.copy(points = stroke.points.map(::mapPoint))
        },
        texts = snapshot.texts.map { text ->
            text.copy(
                x = (text.x - left) / width,
                y = (text.y - top) / height
            )
        },
        modified = true
    )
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

@Composable
fun ImageEditScreen(
    initialUris: List<Uri>,
    onBack: () -> Unit,
    onConfirm: (List<Uri>) -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val metadata = remember { mutableStateMapOf<Int, ImageMetadata>() }
    val histories = remember { mutableStateMapOf<Int, EditHistory>() }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showClearMetadataDialog by remember { mutableStateOf(false) }
    var showMetadataDialog by remember { mutableStateOf(false) }
    var showBrushColorDialog by remember { mutableStateOf(false) }
    var showBrushWidthDialog by remember { mutableStateOf(false) }
    var showBrushShapeDialog by remember { mutableStateOf(false) }
    var freeCropMode by remember { mutableStateOf(false) }
    var brushMode by remember { mutableStateOf(false) }
    var activeTool by remember { mutableStateOf("draw") }
    var brushColor by remember { mutableStateOf(Color.Red) }
    var brushWidth by remember { mutableFloatStateOf(0.012f) }
    var brushShape by remember { mutableStateOf("画笔") }
    var fillShape by remember { mutableStateOf(false) }
    var cropLeft by remember { mutableFloatStateOf(0f) }
    var cropTop by remember { mutableFloatStateOf(0f) }
    var cropRight by remember { mutableFloatStateOf(1f) }
    var cropBottom by remember { mutableFloatStateOf(1f) }
    var previewSize by remember { mutableStateOf(IntSize.Zero) }
    var previewScale by remember { mutableFloatStateOf(1f) }
    var previewOffset by remember { mutableStateOf(Offset.Zero) }
    var rotationOffset by remember { mutableFloatStateOf(0f) }
    var flipScale by remember { mutableFloatStateOf(1f) }
    var transforming by remember { mutableStateOf(false) }
    var activeStroke by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var activeEraserPoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var pendingTextPosition by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var textDialogInput by remember { mutableStateOf("") }
    var textSizeFraction by remember { mutableFloatStateOf(0.06f) }
    val previewTransformState = rememberTransformableState { zoomChange, panChange, _ ->
        previewScale = (previewScale * zoomChange).coerceIn(1f, 4f)
        previewOffset = if (previewScale <= 1.01f) Offset.Zero else previewOffset + panChange
    }

    val selectedUri = initialUris[selectedIndex]
    val mime = context.contentResolver.getType(selectedUri).orEmpty()
    val isVideo = mime.startsWith("video/")
    val history = histories[selectedIndex]
    val snapshot = history?.current
    val cropColor = MaterialTheme.colorScheme.primary
    val cropShade = MaterialTheme.colorScheme.scrim.copy(alpha = .55f)
    val cropHandleHalfPx = with(density) { 24.dp.toPx().roundToInt() }

    fun pushSnapshot(next: EditSnapshot) {
        val existing = histories[selectedIndex] ?: return
        histories[selectedIndex] = existing.push(next)
    }

    LaunchedEffect(selectedIndex, selectedUri) {
        cropLeft = 0f
        cropTop = 0f
        cropRight = 1f
        cropBottom = 1f
        freeCropMode = false
        brushMode = false
        activeTool = "draw"
        activeStroke = emptyList()
        activeEraserPoints = emptyList()
        pendingTextPosition = null
        previewScale = 1f
        previewOffset = Offset.Zero
        if (!isVideo && !histories.containsKey(selectedIndex)) {
            loading = true
            try {
                val bitmap = decodeEditorBitmap(context, selectedUri)
                histories[selectedIndex] = EditHistory(EditSnapshot(bitmap))
            } catch (failure: Throwable) {
                error = failure.message ?: "图片加载失败"
            }
            loading = false
        }
        if (!isVideo && !metadata.containsKey(selectedIndex)) {
            metadata[selectedIndex] = try {
                readMediaMetadata(context, selectedUri)
            } catch (_: Throwable) {
                ImageMetadata(null, null, mime, null, null, null, null, null, null, null, null, null, null, null, null, null, null)
            }
        }
    }

    LaunchedEffect(brushMode, freeCropMode) {
        if (brushMode || freeCropMode) {
            previewScale = 1f
            previewOffset = Offset.Zero
        }
    }

    fun undo() {
        val existing = histories[selectedIndex] ?: return
        histories[selectedIndex] = existing.undo()
    }

    fun redo() {
        val existing = histories[selectedIndex] ?: return
        histories[selectedIndex] = existing.redo()
    }

    fun rotateImage() {
        val current = snapshot ?: return
        if (isVideo || loading || transforming) return
        transforming = true
        scope.launch {
            try {
                val nextBitmap = async(Dispatchers.Default) {
                    rotateEditorBitmap(current.bitmap, 90f)
                }.await()
                pushSnapshot(rotateSnapshot(current, nextBitmap))
                rotationOffset = -90f
                val animation = Animatable(-90f)
                animation.animateTo(0f, tween(170)) {
                    rotationOffset = value
                }
                rotationOffset = 0f
            } catch (failure: Throwable) {
                error = failure.message ?: "旋转失败"
                rotationOffset = 0f
            } finally {
                transforming = false
            }
        }
    }

    fun flipImage() {
        val current = snapshot ?: return
        if (isVideo || loading || transforming) return
        transforming = true
        scope.launch {
            try {
                val nextBitmap = async(Dispatchers.Default) {
                    flipEditorBitmap(current.bitmap)
                }.await()
                pushSnapshot(flipSnapshot(current, nextBitmap))
                flipScale = -1f
                val animation = Animatable(-1f)
                animation.animateTo(1f, tween(170)) {
                    flipScale = value
                }
                flipScale = 1f
            } catch (failure: Throwable) {
                error = failure.message ?: "翻转失败"
                flipScale = 1f
            } finally {
                transforming = false
            }
        }
    }

    fun applyCrop() {
        val current = snapshot ?: return
        if (isVideo || transforming) return
        if (cropLeft <= 0.001f && cropTop <= 0.001f && cropRight >= 0.999f && cropBottom >= 0.999f) {
            freeCropMode = false
            return
        }
        scope.launch {
            loading = true
            try {
                val bitmap = cropEditorBitmap(current.bitmap, cropLeft, cropTop, cropRight, cropBottom)
                pushSnapshot(cropSnapshot(current, bitmap, cropLeft, cropTop, cropRight, cropBottom))
                cropLeft = 0f
                cropTop = 0f
                cropRight = 1f
                cropBottom = 1f
                freeCropMode = false
            } catch (failure: Throwable) {
                error = failure.message ?: "裁剪失败"
            }
            loading = false
        }
    }

    fun sendAll() {
        if (loading) return
        scope.launch {
            loading = true
            try {
                val result = initialUris.mapIndexed { index, uri ->
                    val current = histories[index]?.current
                    if (current == null || !current.modified) {
                        uri
                    } else {
                        renderEditorImage(context, current.bitmap, current.strokes, current.texts)
                    }
                }
                loading = false
                onConfirm(result)
            } catch (failure: Throwable) {
                error = failure.message ?: "导出图片失败"
                loading = false
            }
        }
    }

    fun handleBack() {
        when {
            brushMode -> {
                brushMode = false
                activeStroke = emptyList()
                activeEraserPoints = emptyList()
                pendingTextPosition = null
            }
            freeCropMode -> {
                freeCropMode = false
            }
            else -> onBack()
        }
    }

    BackHandler(onBack = ::handleBack)

    Scaffold(
        topBar = {
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.statusBars)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = ::handleBack) { Icon(AppIcons.ArrowBack, "返回") }
                    Column(Modifier.padding(start = 4.dp)) {
                        Text(
                            when {
                                freeCropMode -> "裁剪图片"
                                brushMode -> "标注"
                                else -> "编辑图片"
                            },
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (initialUris.size > 1) {
                            Text(
                                "${selectedIndex + 1} / ${initialUris.size} 项",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { undo() }, enabled = !loading && !history?.undo.isNullOrEmpty()) {
                        Icon(AppIcons.Undo, "撤销")
                    }
                    IconButton(onClick = { redo() }, enabled = !loading && !history?.redo.isNullOrEmpty()) {
                        Icon(AppIcons.Redo, "重做")
                    }
                    IconButton(onClick = { showMetadataDialog = true }) { Icon(AppIcons.Info, "元数据") }
                    Surface(Modifier.clip(CircleShape), color = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary) {
                        IconButton(
                            onClick = {
                                when {
                                    freeCropMode -> applyCrop()
                                    brushMode -> {
                                        brushMode = false
                                        activeStroke = emptyList()
                                        activeEraserPoints = emptyList()
                                    }
                                    else -> sendAll()
                                }
                            },
                            enabled = !loading && !transforming
                        ) {
                            Icon(
                                AppIcons.Check,
                                when {
                                    freeCropMode -> "应用裁剪"
                                    brushMode -> "完成标注"
                                    else -> "发送"
                                }
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Surface(shadowElevation = 10.dp, color = MaterialTheme.colorScheme.surface) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .windowInsetsPadding(WindowInsets.navigationBars)
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    if (initialUris.size > 1) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            initialUris.indices.forEach { index ->
                                val uri = initialUris[index]
                                Box(
                                    Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable(enabled = !loading && !transforming) {
                                            selectedIndex = index
                                        }
                                        .background(
                                            if (index == selectedIndex) MaterialTheme.colorScheme.primaryContainer
                                            else MaterialTheme.colorScheme.surfaceContainerHigh
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    val thumb = histories[index]?.current?.bitmap
                                    if (thumb != null) {
                                        Image(
                                            bitmap = thumb.asImageBitmap(),
                                            contentDescription = "第 ${index + 1} 项",
                                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        AsyncImage(
                                            model = uri,
                                            contentDescription = "第 ${index + 1} 项",
                                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(6.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    if (brushMode) {
                        val showColor = activeTool == "draw" || activeTool == "highlight" || activeTool == "text"
                        val showWidth = activeTool != "text"
                        if (showColor || showWidth) {
                            BrushOptions(
                                color = brushColor,
                                width = brushWidth,
                                showColor = showColor,
                                showWidth = showWidth,
                                onColorChange = { brushColor = it },
                                onWidthChange = { brushWidth = it }
                            )
                        }
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EditorTool(
                                icon = AppIcons.Brush,
                                label = "画笔",
                                selected = activeTool == "draw",
                                onClick = { activeTool = "draw"; activeStroke = emptyList(); activeEraserPoints = emptyList() }
                            )
                            EditorTool(
                                icon = AppIcons.FormatPaint,
                                label = "高亮",
                                selected = activeTool == "highlight",
                                onClick = { activeTool = "highlight"; activeStroke = emptyList(); activeEraserPoints = emptyList() }
                            )
                            EditorTool(
                                icon = AppIcons.Colorize,
                                label = "马赛克",
                                selected = activeTool == "mosaic",
                                onClick = { activeTool = "mosaic"; activeStroke = emptyList(); activeEraserPoints = emptyList() }
                            )
                            EditorTool(
                                icon = AppIcons.Close,
                                label = "橡皮擦",
                                selected = activeTool == "eraser",
                                onClick = { activeTool = "eraser"; activeStroke = emptyList(); activeEraserPoints = emptyList() }
                            )
                            EditorTool(
                                icon = AppIcons.TextFields,
                                label = "文字",
                                selected = activeTool == "text",
                                onClick = { activeTool = "text"; activeStroke = emptyList(); activeEraserPoints = emptyList() }
                            )
                            if (activeTool == "draw") {
                                EditorTool(
                                    icon = AppIcons.Draw,
                                    label = "形状",
                                    value = brushShape,
                                    onClick = { showBrushShapeDialog = true }
                                )
                            }
                        }
                    } else if (freeCropMode) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            listOf("自由" to null, "1:1" to (1 to 1), "4:3" to (4 to 3), "16:9" to (16 to 9), "3:4" to (3 to 4), "9:16" to (9 to 16)).forEach { (label, ratio) ->
                                CropPreset(
                                    label = label,
                                    selected = false,
                                    enabled = !loading && !transforming,
                                    onClick = {
                                        if (ratio == null) {
                                            cropLeft = 0f
                                            cropTop = 0f
                                            cropRight = 1f
                                            cropBottom = 1f
                                        } else {
                                            snapshot?.let { current ->
                                                val imageRatio = current.bitmap.width.toFloat() / current.bitmap.height.toFloat()
                                                val targetRatio = ratio.first.toFloat() / ratio.second.toFloat()
                                                val cropWidth = if (imageRatio > targetRatio) targetRatio / imageRatio else 1f
                                                val cropHeight = if (imageRatio > targetRatio) 1f else imageRatio / targetRatio
                                                cropLeft = (1f - cropWidth) / 2f
                                                cropRight = cropLeft + cropWidth
                                                cropTop = (1f - cropHeight) / 2f
                                                cropBottom = cropTop + cropHeight
                                            }
                                        }
                                    }
                                )
                            }
                        }
                    } else {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            EditorTool(
                                icon = AppIcons.Refresh,
                                label = "旋转",
                                enabled = !isVideo && !loading && !transforming && snapshot != null,
                                onClick = { rotateImage() }
                            )
                            EditorTool(
                                icon = AppIcons.Tune,
                                label = "镜像",
                                enabled = !isVideo && !loading && !transforming && snapshot != null,
                                onClick = { flipImage() }
                            )
                            EditorTool(
                                icon = AppIcons.Brush,
                                label = "标注",
                                selected = brushMode,
                                enabled = !isVideo && !loading && !transforming && snapshot != null,
                                onClick = {
                                    brushMode = true
                                    activeTool = "draw"
                                    freeCropMode = false
                                    activeStroke = emptyList()
                                    activeEraserPoints = emptyList()
                                }
                            )
                            EditorTool(
                                icon = AppIcons.Crop,
                                label = "裁剪",
                                selected = freeCropMode,
                                enabled = !isVideo && !loading && !transforming && snapshot != null,
                                onClick = {
                                    cropLeft = 0f
                                    cropTop = 0f
                                    cropRight = 1f
                                    cropBottom = 1f
                                    freeCropMode = true
                                    brushMode = false
                                }
                            )
                            EditorTool(
                                icon = AppIcons.Delete,
                                label = "清除元数据",
                                enabled = !isVideo && !loading && snapshot != null,
                                onClick = { showClearMetadataDialog = true }
                            )
                        }
                    }
                }
            }
        }
    ) { padding ->
        Box(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val imageWidth = snapshot?.bitmap?.width
                val imageHeight = snapshot?.bitmap?.height
                val imageRatio = if (imageWidth != null && imageHeight != null && imageHeight > 0) {
                    imageWidth.toFloat() / imageHeight
                } else {
                    metadata[selectedIndex]?.let { info ->
                        info.width?.toFloat()?.let { width ->
                            info.height?.toFloat()?.takeIf { it > 0f }?.let { height -> width / height }
                        }
                    } ?: 1f
                }
                val availableWidth = maxOf(maxWidth - 32.dp, 1.dp)
                val availableHeight = maxOf(maxHeight - 24.dp, 1.dp)
                val availableRatio = availableWidth.value / availableHeight.value.coerceAtLeast(1f)
                val imageModifier = if ((snapshot != null || metadata[selectedIndex] != null) && !isVideo) {
                    if (availableRatio > imageRatio) {
                        Modifier.size(width = availableHeight * imageRatio, height = availableHeight)
                    } else {
                        Modifier.size(width = availableWidth, height = availableWidth / imageRatio)
                    }
                } else {
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp).heightIn(max = availableHeight)
                }
                val rotationRadians = abs(rotationOffset) * PI.toFloat() / 180f
                val rotationFit = 1f / (abs(cos(rotationRadians)) + abs(sin(rotationRadians))).coerceAtLeast(0.01f)
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .then(
                            if (!brushMode && !freeCropMode && !isVideo && snapshot != null && !transforming) {
                                Modifier.transformable(state = previewTransformState)
                            } else Modifier
                        )
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Box(
                            imageModifier
                                .animateContentSize(tween(170))
                                .graphicsLayer {
                                    rotationZ = rotationOffset
                                    scaleX = previewScale * flipScale * rotationFit
                                    scaleY = previewScale * rotationFit
                                    translationX = previewOffset.x
                                    translationY = previewOffset.y
                                }
                                .onSizeChanged { previewSize = it },
                            contentAlignment = Alignment.Center
                        ) {
                            if (snapshot != null && !isVideo) {
                                Image(
                                    bitmap = remember(snapshot.bitmap) { snapshot.bitmap.asImageBitmap() },
                                    contentDescription = "待发送图片",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            } else {
                                AsyncImage(
                                    model = selectedUri,
                                    contentDescription = "待发送图片",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            }
                            if (snapshot != null && !isVideo && (brushMode || snapshot.strokes.isNotEmpty() || snapshot.texts.isNotEmpty())) {
                                val eraserRadiusPx = maxOf(snapshot.bitmap.width, snapshot.bitmap.height) * brushWidth * 0.7f
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            drawContent()
                                            val displayedStrokes = if (activeTool == "eraser" && activeEraserPoints.isNotEmpty()) {
                                                eraseStrokes(snapshot.strokes, activeEraserPoints, eraserRadiusPx, snapshot.bitmap.width, snapshot.bitmap.height)
                                            } else {
                                                snapshot.strokes
                                            }
                                            displayedStrokes.forEach { stroke ->
                                                drawEditorStroke(stroke, snapshot.bitmap)
                                            }
                                            if (activeTool != "text" && activeTool != "eraser" && activeStroke.isNotEmpty()) {
                                                val shapeName = when (activeTool) {
                                                    "highlight" -> "高亮"
                                                    "mosaic" -> "马赛克"
                                                    else -> brushShape
                                                }
                                                drawEditorStroke(
                                                    BrushStroke(
                                                        points = normalizePoints(activeStroke, activeTool, brushShape),
                                                        colorArgb = brushColor.toArgb(),
                                                        widthFraction = brushWidth,
                                                        shape = shapeName,
                                                        filled = activeTool == "draw" && fillShape && (brushShape == "矩形" || brushShape == "圆形")
                                                    ),
                                                    snapshot.bitmap
                                                )
                                            }
                                            if (activeTool == "eraser" && activeEraserPoints.isNotEmpty()) {
                                                drawEraserCursor(activeEraserPoints)
                                            }
                                            drawEditorTexts(snapshot.texts)
                                        }
                                        .pointerInput(selectedIndex, brushMode, activeTool, brushShape, brushColor, brushWidth) {
                                            if (!brushMode) return@pointerInput
                                            if (activeTool == "text") {
                                                detectTapGestures { tap ->
                                                    pendingTextPosition = (
                                                        (tap.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f) to
                                                            (tap.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                    )
                                                    textDialogInput = ""
                                                }
                                            } else {
                                                awaitEachGesture {
                                                    val down = awaitFirstDown(requireUnconsumed = false)
                                                    val start = (
                                                        (down.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f) to
                                                            (down.position.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                    )
                                                    if (activeTool == "eraser") activeEraserPoints = listOf(start)
                                                    else activeStroke = listOf(start)
                                                    while (true) {
                                                        val event = awaitPointerEvent()
                                                        val change = event.changes.firstOrNull() ?: break
                                                        if (!change.pressed) break
                                                        val delta = change.positionChange()
                                                        if (delta != Offset.Zero) {
                                                            change.consume()
                                                            if (activeTool == "eraser") {
                                                                val last = activeEraserPoints.lastOrNull() ?: break
                                                                val x = (last.first + delta.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                                val y = (last.second + delta.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                                activeEraserPoints = activeEraserPoints + (x to y)
                                                            } else {
                                                                val last = activeStroke.lastOrNull() ?: break
                                                                val x = (last.first + delta.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                                val y = (last.second + delta.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                                                activeStroke = activeStroke + (x to y)
                                                            }
                                                        }
                                                    }
                                                    val latest = histories[selectedIndex]?.current ?: run {
                                                        activeStroke = emptyList()
                                                        activeEraserPoints = emptyList()
                                                        return@awaitEachGesture
                                                    }
                                                    if (activeTool == "eraser") {
                                                        if (activeEraserPoints.isNotEmpty()) {
                                                            val erased = eraseStrokes(
                                                                latest.strokes,
                                                                activeEraserPoints,
                                                                maxOf(latest.bitmap.width, latest.bitmap.height) * brushWidth * 0.7f,
                                                                latest.bitmap.width,
                                                                latest.bitmap.height
                                                            )
                                                            if (erased != latest.strokes) {
                                                                pushSnapshot(latest.copy(strokes = erased, modified = true))
                                                            }
                                                        }
                                                        activeEraserPoints = emptyList()
                                                    } else {
                                                        if (activeStroke.isNotEmpty()) {
                                                            val shapeName = when (activeTool) {
                                                                "highlight" -> "高亮"
                                                                "mosaic" -> "马赛克"
                                                                else -> brushShape
                                                            }
                                                            pushSnapshot(
                                                                latest.copy(
                                                                    strokes = latest.strokes + BrushStroke(
                                                                        points = normalizePoints(activeStroke, activeTool, brushShape),
                                                                        colorArgb = brushColor.toArgb(),
                                                                        widthFraction = brushWidth,
                                                                        shape = shapeName,
                                                                        filled = activeTool == "draw" && fillShape && (brushShape == "矩形" || brushShape == "圆形")
                                                                    ),
                                                                    modified = true
                                                                )
                                                            )
                                                        }
                                                        activeStroke = emptyList()
                                                    }
                                                }
                                            }
                                        }
                                )
                            }
                            if (isVideo) {
                                Surface(Modifier.align(Alignment.Center), shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.scrim.copy(alpha = .62f)) {
                                    Text("视频将原样发送", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp))
                                }
                            }
                            if (loading) {
                                Surface(Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp), shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.scrim.copy(alpha = .7f)) {
                                    Text("处理中…", color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                                }
                            }
                            if (freeCropMode && !isVideo) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .drawWithContent {
                                            drawContent()
                                            val left = size.width * cropLeft
                                            val top = size.height * cropTop
                                            val right = size.width * cropRight
                                            val bottom = size.height * cropBottom
                                            drawRect(cropShade, size = Size(size.width, top))
                                            drawRect(cropShade, topLeft = Offset(0f, bottom), size = Size(size.width, size.height - bottom))
                                            drawRect(cropShade, topLeft = Offset(0f, top), size = Size(left, bottom - top))
                                            drawRect(cropShade, topLeft = Offset(right, top), size = Size(size.width - right, bottom - top))
                                            drawRect(cropColor, Offset(left, top), Size(right - left, bottom - top), style = Stroke(width = 4f))
                                            val thirdX = (right - left) / 3f
                                            val thirdY = (bottom - top) / 3f
                                            repeat(2) { index ->
                                                drawLine(cropColor.copy(alpha = .7f), Offset(left + thirdX * (index + 1), top), Offset(left + thirdX * (index + 1), bottom), strokeWidth = 2f)
                                                drawLine(cropColor.copy(alpha = .7f), Offset(left, top + thirdY * (index + 1)), Offset(right, top + thirdY * (index + 1)), strokeWidth = 2f)
                                            }
                                        }
                                        .pointerInput(selectedIndex, previewSize) {
                                            var movingCrop = false
                                            detectDragGestures(
                                                onDragStart = { offset ->
                                                    val x = offset.x / size.width.toFloat().coerceAtLeast(1f)
                                                    val y = offset.y / size.height.toFloat().coerceAtLeast(1f)
                                                    movingCrop = x in cropLeft..cropRight && y in cropTop..cropBottom
                                                },
                                                onDragEnd = { movingCrop = false },
                                                onDragCancel = { movingCrop = false }
                                            ) { change, dragAmount ->
                                                if (!movingCrop) return@detectDragGestures
                                                change.consume()
                                                val dx = dragAmount.x / size.width.toFloat().coerceAtLeast(1f)
                                                val dy = dragAmount.y / size.height.toFloat().coerceAtLeast(1f)
                                                val cropWidth = cropRight - cropLeft
                                                val cropHeight = cropBottom - cropTop
                                                val newLeft = (cropLeft + dx).coerceIn(0f, 1f - cropWidth)
                                                val newTop = (cropTop + dy).coerceIn(0f, 1f - cropHeight)
                                                cropLeft = newLeft
                                                cropRight = newLeft + cropWidth
                                                cropTop = newTop
                                                cropBottom = newTop + cropHeight
                                            }
                                        }
                                )
                                listOf(cropLeft to cropTop, cropRight to cropTop, cropLeft to cropBottom, cropRight to cropBottom).forEachIndexed { index, point ->
                                    Box(
                                        Modifier
                                            .align(Alignment.TopStart)
                                            .size(48.dp)
                                            .offset {
                                                IntOffset(
                                                    (previewSize.width * point.first).roundToInt() - cropHandleHalfPx,
                                                    (previewSize.height * point.second).roundToInt() - cropHandleHalfPx
                                                )
                                            }
                                            .drawWithContent {
                                                val strokeWidth = with(density) { 4.dp.toPx() }
                                                val arm = with(density) { 16.dp.toPx() }
                                                val corner = Offset(size.width / 2f, size.height / 2f)
                                                val directions = when (index) {
                                                    0 -> listOf(Offset(arm, 0f), Offset(0f, arm))
                                                    1 -> listOf(Offset(-arm, 0f), Offset(0f, arm))
                                                    2 -> listOf(Offset(arm, 0f), Offset(0f, -arm))
                                                    else -> listOf(Offset(-arm, 0f), Offset(0f, -arm))
                                                }
                                                directions.forEach { dir ->
                                                    drawLine(cropColor, corner, corner + dir, strokeWidth, StrokeCap.Square)
                                                }
                                            }
                                            .pointerInput(selectedIndex, index, previewSize) {
                                                detectDragGestures { change, dragAmount ->
                                                    change.consume()
                                                    if (previewSize.width == 0 || previewSize.height == 0) return@detectDragGestures
                                                    val dx = dragAmount.x / previewSize.width
                                                    val dy = dragAmount.y / previewSize.height
                                                    when (index) {
                                                        0 -> {
                                                            cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - .05f)
                                                            cropTop = (cropTop + dy).coerceIn(0f, cropBottom - .05f)
                                                        }
                                                        1 -> {
                                                            cropRight = (cropRight + dx).coerceIn(cropLeft + .05f, 1f)
                                                            cropTop = (cropTop + dy).coerceIn(0f, cropBottom - .05f)
                                                        }
                                                        2 -> {
                                                            cropLeft = (cropLeft + dx).coerceIn(0f, cropRight - .05f)
                                                            cropBottom = (cropBottom + dy).coerceIn(cropTop + .05f, 1f)
                                                        }
                                                        else -> {
                                                            cropRight = (cropRight + dx).coerceIn(cropLeft + .05f, 1f)
                                                            cropBottom = (cropBottom + dy).coerceIn(cropTop + .05f, 1f)
                                                        }
                                                    }
                                                }
                                            }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearMetadataDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showClearMetadataDialog = false },
            title = { Text("清除图片元数据") },
            text = { Text("将移除拍摄时间、设备信息和定位等 EXIF 数据，并生成一份新的图片。") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    showClearMetadataDialog = false
                    snapshot?.let { current ->
                        pushSnapshot(current.copy(clearMetadata = true, modified = true))
                    }
                }) { Text("清除") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showClearMetadataDialog = false }) { Text("取消") }
            }
        )
    }

    if (showMetadataDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showMetadataDialog = false },
            title = { Text("文件信息与元数据") },
            text = {
                MetadataCard(
                    info = metadata[selectedIndex],
                    isVideo = isVideo,
                    cleared = snapshot?.clearMetadata == true
                )
            },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { showMetadataDialog = false }) { Text("关闭") }
            }
        )
    }

    if (showBrushColorDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showBrushColorDialog = false },
            title = { Text("标注颜色") },
            text = {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    listOf(Color.Red, Color.Yellow, Color.Blue, Color.White, Color.Black).forEach { color ->
                        Box(
                            Modifier.size(36.dp).clip(CircleShape).background(color).clickable {
                                brushColor = color
                                showBrushColorDialog = false
                            }
                        )
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { showBrushColorDialog = false }) { Text("关闭") } }
        )
    }

    if (showBrushWidthDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showBrushWidthDialog = false },
            title = { Text("笔刷粗细") },
            text = {
                Column {
                    Text("${(brushWidth * 1000).roundToInt()}")
                    Slider(value = brushWidth, onValueChange = { brushWidth = it }, valueRange = 0.003f..0.06f)
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { showBrushWidthDialog = false }) { Text("完成") } }
        )
    }

    if (showBrushShapeDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showBrushShapeDialog = false },
            title = { Text("画笔形状") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf(
                        "画笔" to AppIcons.Draw,
                        "直线" to AppIcons.Edit,
                        "矩形" to AppIcons.Crop,
                        "圆形" to AppIcons.Circle
                    ).chunked(2).forEach { rowShapes ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowShapes.forEach { (shape, icon) ->
                                val selected = brushShape == shape
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(62.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { brushShape = shape },
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                    shape = RoundedCornerShape(16.dp)
                                ) {
                                    Column(
                                        Modifier.fillMaxSize(),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(icon, null, Modifier.size(22.dp))
                                        Spacer(Modifier.height(5.dp))
                                        Text(shape, style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("填充图形", style = MaterialTheme.typography.bodyMedium)
                                Text(
                                    if (brushShape == "矩形" || brushShape == "圆形") "绘制实心填充形状" else "仅矩形和圆形支持填充",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = fillShape && (brushShape == "矩形" || brushShape == "圆形"),
                                onCheckedChange = { fillShape = it },
                                enabled = brushShape == "矩形" || brushShape == "圆形"
                            )
                        }
                    }
                }
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { showBrushShapeDialog = false }) { Text("完成") } }
        )
    }

    val textPosition = pendingTextPosition
    if (textPosition != null) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingTextPosition = null },
            title = { Text("添加文字") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = textDialogInput,
                        onValueChange = { textDialogInput = it },
                        label = { Text("文字内容") },
                        singleLine = false,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("字号 ${(textSizeFraction * 100).roundToInt()}", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = textSizeFraction,
                        onValueChange = { textSizeFraction = it },
                        valueRange = 0.03f..0.18f,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        val value = textDialogInput.trim()
                        val current = snapshot
                        if (value.isNotEmpty() && current != null) {
                            pushSnapshot(
                                current.copy(
                                    texts = current.texts + ImageTextMark(
                                        text = value,
                                        x = textPosition.first,
                                        y = textPosition.second,
                                        colorArgb = brushColor.toArgb(),
                                        sizeFraction = textSizeFraction
                                    ),
                                    modified = true
                                )
                            )
                        }
                        pendingTextPosition = null
                        textDialogInput = ""
                    }
                ) { Text("添加") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = {
                    pendingTextPosition = null
                    textDialogInput = ""
                }) { Text("取消") }
            }
        )
    }

    error?.let { message ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("操作失败") },
            text = { Text(message) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = { error = null }) { Text("知道了") }
            }
        )
    }
}

private fun normalizePoints(points: List<Pair<Float, Float>>, tool: String, shape: String): List<Pair<Float, Float>> {
    if (points.size < 2 || tool != "draw" || shape == "画笔") return points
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

private fun DrawScope.drawEditorStroke(stroke: BrushStroke, bitmap: Bitmap) {
    if (stroke.points.isEmpty()) return
    val raw = Color(
        red = android.graphics.Color.red(stroke.colorArgb) / 255f,
        green = android.graphics.Color.green(stroke.colorArgb) / 255f,
        blue = android.graphics.Color.blue(stroke.colorArgb) / 255f,
        alpha = 1f
    )
    if (stroke.shape == "马赛克") {
        drawMosaicPreview(stroke, bitmap)
        return
    }
    val color = when (stroke.shape) {
        "高亮" -> raw.copy(alpha = .42f)
        else -> raw
    }
    val widthMultiplier = if (stroke.shape == "高亮") 1.8f else 1f
    val strokeWidth = (stroke.widthFraction * widthMultiplier * size.maxDimension).coerceAtLeast(3f)
    if (stroke.points.size == 1) {
        val point = stroke.points.first()
        drawCircle(color, strokeWidth / 2f, Offset(point.first * size.width, point.second * size.height))
        return
    }
    val path = Path()
    stroke.points.forEachIndexed { index, point ->
        val x = point.first * size.width
        val y = point.second * size.height
        if (index == 0) {
            path.moveTo(x, y)
        } else if (stroke.shape == "画笔") {
            val previous = stroke.points[index - 1]
            val previousX = previous.first * size.width
            val previousY = previous.second * size.height
            path.quadraticTo(previousX, previousY, (previousX + x) / 2f, (previousY + y) / 2f)
            if (index == stroke.points.lastIndex) path.lineTo(x, y)
        } else {
            path.lineTo(x, y)
        }
    }
    if (stroke.shape == "矩形" || stroke.shape == "圆形") path.close()
    if (stroke.filled && (stroke.shape == "矩形" || stroke.shape == "圆形")) {
        drawPath(path, color)
    } else {
        drawPath(path, color, style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

private fun DrawScope.drawMosaicPreview(stroke: BrushStroke, bitmap: Bitmap) {
    if (stroke.points.isEmpty()) return
    val blockSize = maxOf(3f, stroke.widthFraction * size.maxDimension * 2f / 3f)
    val radius = stroke.widthFraction * size.maxDimension
    val visited = HashSet<Long>()
    stroke.points.forEach { point ->
        val cx = point.first * size.width
        val cy = point.second * size.height
        val startX = (((cx - radius).coerceAtLeast(0f)) / blockSize).toInt() * blockSize
        val endX = (((cx + radius).coerceAtMost(size.width - 1f)) / blockSize).toInt() * blockSize
        val startY = (((cy - radius).coerceAtLeast(0f)) / blockSize).toInt() * blockSize
        val endY = (((cy + radius).coerceAtMost(size.height - 1f)) / blockSize).toInt() * blockSize
        var y = startY
        while (y <= endY) {
            var x = startX
            while (x <= endX) {
                val centerX = x + blockSize / 2f
                val centerY = y + blockSize / 2f
                if (hypot((centerX - cx).toDouble(), (centerY - cy).toDouble()) <= radius + blockSize * .72f) {
                    val key = (x.toLong() shl 32) xor y.toLong()
                    if (visited.add(key)) {
                        val sampleX = ((centerX / size.width) * bitmap.width).toInt().coerceIn(0, bitmap.width - 1)
                        val sampleY = ((centerY / size.height) * bitmap.height).toInt().coerceIn(0, bitmap.height - 1)
                        drawRect(
                            Color(bitmap.getPixel(sampleX, sampleY)),
                            topLeft = Offset(x, y),
                            size = Size(
                                (x + blockSize).coerceAtMost(size.width) - x,
                                (y + blockSize).coerceAtMost(size.height) - y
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

private fun DrawScope.drawEraserCursor(points: List<Pair<Float, Float>>) {
    val radius = 8f
    points.takeLast(12).forEach { point ->
        drawCircle(Color.White.copy(alpha = .55f), radius, Offset(point.first * size.width, point.second * size.height))
    }
}

private fun DrawScope.drawEditorTexts(texts: List<ImageTextMark>) {
    texts.forEach { mark ->
        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = mark.colorArgb
            textSize = (size.maxDimension * mark.sizeFraction).coerceAtLeast(12f)
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
        drawContext.canvas.nativeCanvas.drawText(
            mark.text,
            mark.x * size.width,
            mark.y * size.height,
            paint
        )
    }
}

@Composable
private fun EditorTool(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    value: String? = null,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "editorToolScale"
    )
    Surface(
        modifier = Modifier
            .height(56.dp)
            .clip(RoundedCornerShape(16.dp))
            .graphicsLayer(scaleX = scale, scaleY = scale)
            .clickable(enabled = enabled, onClick = onClick),
        color = when {
            selected -> MaterialTheme.colorScheme.primaryContainer
            enabled -> MaterialTheme.colorScheme.surfaceContainerHigh
            else -> MaterialTheme.colorScheme.surfaceContainer
        },
        contentColor = when {
            selected -> MaterialTheme.colorScheme.onPrimaryContainer
            enabled -> MaterialTheme.colorScheme.onSurface
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = .38f)
        },
        tonalElevation = if (selected) 3.dp else 2.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(icon, contentDescription = label, modifier = Modifier.size(21.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.labelSmall)
                if (value != null) {
                    Spacer(Modifier.width(4.dp))
                    Text(value, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

@Composable
private fun BrushOptions(
    color: Color,
    width: Float,
    showColor: Boolean = true,
    showWidth: Boolean = true,
    onColorChange: (Color) -> Unit,
    onWidthChange: (Float) -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (showColor) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(
                    Color(0xFF00A7F7), Color.Red, Color.Yellow,
                    Color(0xFF39B36E), Color(0xFF222222), Color.White
                ).forEach { item ->
                    Box(
                        Modifier
                            .size(30.dp)
                            .clip(CircleShape)
                            .background(item)
                            .border(
                                width = if (item == color) 3.dp else 1.dp,
                                color = if (item == color) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                shape = CircleShape
                            )
                            .clickable { onColorChange(item) }
                    )
                }
            }
        }
        if (showWidth) {
            Slider(
                value = width,
                onValueChange = onWidthChange,
                valueRange = 0.003f..0.06f,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )
        }
    }
}

@Composable
private fun CropPreset(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .height(44.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (selected) 3.dp else 1.dp
    ) {
        Box(Modifier.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            Text(label, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun MetadataCard(
    info: ImageMetadata?,
    isVideo: Boolean,
    cleared: Boolean = false
) {
    val context = LocalContext.current
    if (info == null) {
        Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
                Text(if (isVideo) "视频将原样发送" else "正在读取图片信息…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
        return
    }
    val baseRows = listOfNotNull(
        info.displayName?.let { "文件名" to it },
        (info.width?.let { width -> info.height?.let { height -> "尺寸" to "${width} × ${height}" } }),
        info.mimeType?.let { "格式" to it },
        info.sizeBytes?.let { "大小" to Formatter.formatFileSize(context, it) }
    )
    val exifRows = listOfNotNull(
        info.dateTime?.let { "拍摄时间" to it },
        info.make?.let { make ->
            "设备" to listOfNotNull(make, info.model).joinToString(" ")
        },
        info.exposureTime?.let { "曝光时间" to it },
        info.iso?.let { "ISO" to it },
        info.fNumber?.let { "光圈" to it },
        info.focalLength?.let { "焦距" to it },
        info.flash?.let { "闪光灯" to it },
        info.whiteBalance?.let { "白平衡" to it },
        if (info.latitude != null && info.longitude != null) "位置" to String.format(Locale.US, "%.5f, %.5f", info.latitude, info.longitude) else null
    )
    val rows = if (cleared) baseRows else baseRows + exifRows
    Card(Modifier.fillMaxWidth(), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (cleared) {
                Text(
                    "元数据已清除",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (rows.isEmpty()) {
                Text(
                    "没有可读取的图片元数据。部分图片会移除 EXIF 信息，或当前来源不允许读取文件详情。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                rows.forEach { (label, value) ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            label,
                            modifier = Modifier.width(72.dp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            value,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
