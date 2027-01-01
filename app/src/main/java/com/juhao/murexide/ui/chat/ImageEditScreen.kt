package com.juhao.murexide.ui.chat

import android.graphics.Bitmap
import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSliderState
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.utils.ImageMetadata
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
import kotlin.math.abs

private val FULL_CROP = Rect(0f, 0f, 1f, 1f)

private fun rotatePoint(point: Pair<Float, Float>): Pair<Float, Float> = (1f - point.second) to point.first

private fun flipPoint(point: Pair<Float, Float>): Pair<Float, Float> = (1f - point.first) to point.second

private fun rotateSnapshot(snapshot: EditSnapshot, bitmap: Bitmap): EditSnapshot =
    snapshot.copy(
        bitmap = bitmap,
        strokes = snapshot.strokes.map { stroke ->
            stroke.copy(points = stroke.points.map(::rotatePoint))
        },
        texts = snapshot.texts.map { text ->
            text.copy(x = 1f - text.y, y = text.x, rotation = text.rotation + 90f)
        },
        modified = true
    )

private fun flipSnapshot(snapshot: EditSnapshot, bitmap: Bitmap): EditSnapshot =
    snapshot.copy(
        bitmap = bitmap,
        strokes = snapshot.strokes.map { stroke ->
            stroke.copy(points = stroke.points.map(::flipPoint))
        },
        texts = snapshot.texts.map { text ->
            text.copy(x = 1f - text.x, rotation = -text.rotation)
        },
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

private fun safeCrop(rect: Rect): Rect {
    val left = rect.left.coerceIn(0f, 0.98f)
    val top = rect.top.coerceIn(0f, 0.98f)
    val right = rect.right.coerceIn(left + 0.01f, 1f)
    val bottom = rect.bottom.coerceIn(top + 0.01f, 1f)
    return Rect(left, top, right, bottom)
}

@Composable
fun ImageEditScreen(
    initialUris: List<Uri>,
    onBack: () -> Unit,
    onConfirm: (List<Uri>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val metadata = remember { mutableStateMapOf<Int, ImageMetadata>() }
    val histories = remember { mutableStateMapOf<Int, EditHistory>() }
    var selectedIndex by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var showClearMetadataDialog by remember { mutableStateOf(false) }
    var showMetadataDialog by remember { mutableStateOf(false) }
    var showBrushShapeDialog by remember { mutableStateOf(false) }
    var tool by remember { mutableStateOf(EditorTool.View) }
    var brushColor by remember { mutableStateOf(Color(0xFF00A7F7)) }
    var brushWidth by remember { mutableFloatStateOf(0.012f) }
    val brushWidthState = rememberSliderState(value = brushWidth, trackRange = 0.003f..0.06f)
    brushWidthState.value = brushWidth
    var brushShape by remember { mutableStateOf("画笔") }
    var fillShape by remember { mutableStateOf(false) }
    var cropRect by remember { mutableStateOf(FULL_CROP) }
    var rotationOffset by remember { mutableFloatStateOf(0f) }
    var flipScale by remember { mutableFloatStateOf(1f) }
    var transforming by remember { mutableStateOf(false) }

    val selectedUri = initialUris[selectedIndex]
    val mime = context.contentResolver.getType(selectedUri).orEmpty()
    val isVideo = mime.startsWith("video/")
    val history = histories[selectedIndex]
    val snapshot = history?.current

    fun pushSnapshot(next: EditSnapshot) {
        val existing = histories[selectedIndex] ?: return
        histories[selectedIndex] = existing.push(next)
    }

    LaunchedEffect(selectedIndex, selectedUri) {
        tool = EditorTool.View
        cropRect = FULL_CROP
        rotationOffset = 0f
        flipScale = 1f
        transforming = false
        if (!isVideo && !histories.containsKey(selectedIndex)) {
            loading = true
            try {
                histories[selectedIndex] = EditHistory(EditSnapshot(decodeEditorBitmap(context, selectedUri)))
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
                val animation = androidx.compose.animation.core.Animatable(-90f)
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
                val animation = androidx.compose.animation.core.Animatable(-1f)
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
        if (cropRect.left <= 0.001f && cropRect.top <= 0.001f && cropRect.right >= 0.999f && cropRect.bottom >= 0.999f) {
            cropRect = FULL_CROP
            tool = EditorTool.View
            return
        }
        val crop = safeCrop(cropRect)
        scope.launch {
            loading = true
            try {
                val bitmap = cropEditorBitmap(current.bitmap, crop.left, crop.top, crop.right, crop.bottom)
                pushSnapshot(cropSnapshot(current, bitmap, crop.left, crop.top, crop.right, crop.bottom))
                cropRect = FULL_CROP
                tool = EditorTool.View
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
            tool == EditorTool.Crop -> {
                tool = EditorTool.View
                cropRect = FULL_CROP
            }
            tool != EditorTool.View -> {
                tool = EditorTool.View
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
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = ::handleBack) { Icon(AppIcons.ArrowBack, "返回") }
                    Column(Modifier.weight(1f).padding(start = 4.dp)) {
                        Text(
                            when (tool) {
                                EditorTool.Crop -> "裁剪图片"
                                EditorTool.View -> "编辑图片"
                                else -> "标注"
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
                    IconButton(
                        onClick = { undo() },
                        enabled = !loading && !history?.undo.isNullOrEmpty()
                    ) { Icon(AppIcons.Undo, "撤销") }
                    IconButton(
                        onClick = { redo() },
                        enabled = !loading && !history?.redo.isNullOrEmpty()
                    ) { Icon(AppIcons.Redo, "重做") }
                    IconButton(onClick = { showMetadataDialog = true }) { Icon(AppIcons.Info, "元数据") }
                    FilledIconButton(
                        onClick = {
                            when (tool) {
                                EditorTool.Crop -> applyCrop()
                                EditorTool.View -> sendAll()
                                else -> tool = EditorTool.View
                            }
                        },
                        enabled = !loading && !transforming
                    ) {
                        Icon(
                            AppIcons.Check,
                            when (tool) {
                                EditorTool.Crop -> "应用裁剪"
                                EditorTool.View -> "发送"
                                else -> "完成标注"
                            }
                        )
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
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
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
                                        .clip(RoundedCornerShape(10.dp))
                                        .border(
                                            width = if (index == selectedIndex) 2.dp else 0.dp,
                                            color = if (index == selectedIndex) MaterialTheme.colorScheme.primary else Color.Transparent,
                                            shape = RoundedCornerShape(10.dp)
                                        )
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
                                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    } else {
                                        AsyncImage(
                                            model = uri,
                                            contentDescription = "第 ${index + 1} 项",
                                            modifier = Modifier.size(48.dp).clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    when {
                        tool == EditorTool.Crop -> {
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(30.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val presets = listOf(
                                    "自由" to null,
                                    "1:1" to (1 to 1),
                                    "4:3" to (4 to 3),
                                    "16:9" to (16 to 9),
                                    "3:4" to (3 to 4),
                                    "9:16" to (9 to 16)
                                )
                                val currentAspect = snapshot?.let { current ->
                                    if (cropRect.height > 0f) {
                                        current.bitmap.width * cropRect.width /
                                            (current.bitmap.height * cropRect.height)
                                    } else {
                                        0f
                                    }
                                } ?: 0f
                                val selectedPreset = presets.firstOrNull { (_, ratio) ->
                                    ratio != null &&
                                        abs(currentAspect - ratio.first.toFloat() / ratio.second) < 0.01f
                                }?.first ?: "自由"
                                presets.forEach { (label, ratio) ->
                                    CropPreset(
                                        label = label,
                                        selected = selectedPreset == label,
                                        enabled = !loading && !transforming && snapshot != null,
                                        onClick = {
                                            if (ratio == null) {
                                                cropRect = FULL_CROP
                                            } else {
                                                snapshot?.let { current ->
                                                    val imageRatio = current.bitmap.width.toFloat() / current.bitmap.height.toFloat()
                                                    val targetRatio = ratio.first.toFloat() / ratio.second
                                                    val cropWidth = if (imageRatio > targetRatio) targetRatio / imageRatio else 1f
                                                    val cropHeight = if (imageRatio > targetRatio) 1f else imageRatio / targetRatio
                                                    val left = (1f - cropWidth) / 2f
                                                    val top = (1f - cropHeight) / 2f
                                                    cropRect = Rect(left, top, left + cropWidth, top + cropHeight)
                                                }
                                            }
                                        }
                                    )
                                }
                            }
                        }
                        tool == EditorTool.View -> {
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(30.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val editable = !isVideo && !loading && !transforming && snapshot != null
                                EditorToolButton(
                                    icon = AppIcons.Refresh,
                                    label = "旋转",
                                    enabled = editable,
                                    onClick = { rotateImage() }
                                )
                                EditorToolButton(
                                    icon = AppIcons.Flip,
                                    label = "镜像",
                                    enabled = editable,
                                    onClick = { flipImage() }
                                )
                                EditorToolButton(
                                    icon = AppIcons.Brush,
                                    label = "标注",
                                    enabled = editable,
                                    onClick = { tool = EditorTool.Pen }
                                )
                                EditorToolButton(
                                    icon = AppIcons.Crop,
                                    label = "裁剪",
                                    enabled = editable,
                                    onClick = {
                                        cropRect = FULL_CROP
                                        tool = EditorTool.Crop
                                    }
                                )
                                EditorToolButton(
                                    icon = AppIcons.Delete,
                                    label = "清除元数据",
                                    enabled = !isVideo && !loading && snapshot != null,
                                    onClick = { showClearMetadataDialog = true }
                                )
                            }
                        }
                        else -> {
                            val showColor = tool == EditorTool.Pen || tool == EditorTool.Highlighter || tool == EditorTool.Text
                            val showWidth = tool == EditorTool.Pen || tool == EditorTool.Highlighter ||
                                tool == EditorTool.Mosaic || tool == EditorTool.Eraser
                            AnimatedVisibility(visible = showColor || showWidth) {
                                Column(
                                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (showColor) {
                                        EditorColorStrip(
                                            color = brushColor,
                                            onColorChange = { brushColor = it }
                                        )
                                    }
                                    if (showColor && showWidth) Spacer(Modifier.height(6.dp))
                                    if (showWidth) {
                                        Slider(
                                            state = brushWidthState,
                                            onValueChange = { brushWidth = it },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 28.dp)
                                        )
                                    }
                                }
                            }
                            Row(
                                Modifier
                                    .clip(RoundedCornerShape(30.dp))
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                    .horizontalScroll(rememberScrollState())
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val enabled = !loading && !transforming && snapshot != null
                                EditorToolButton(
                                    icon = AppIcons.Draw,
                                    label = "画笔",
                                    selected = tool == EditorTool.Pen,
                                    enabled = enabled,
                                    onClick = { tool = EditorTool.Pen }
                                )
                                EditorToolButton(
                                    icon = AppIcons.FormatPaint,
                                    label = "高亮",
                                    selected = tool == EditorTool.Highlighter,
                                    enabled = enabled,
                                    onClick = { tool = EditorTool.Highlighter }
                                )
                                EditorToolButton(
                                    icon = AppIcons.Colorize,
                                    label = "马赛克",
                                    selected = tool == EditorTool.Mosaic,
                                    enabled = enabled,
                                    onClick = { tool = EditorTool.Mosaic }
                                )
                                EditorToolButton(
                                    icon = AppIcons.Close,
                                    label = "橡皮擦",
                                    selected = tool == EditorTool.Eraser,
                                    enabled = enabled,
                                    onClick = { tool = EditorTool.Eraser }
                                )
                                EditorToolButton(
                                    icon = AppIcons.TextFields,
                                    label = "文字",
                                    selected = tool == EditorTool.Text,
                                    enabled = enabled,
                                    onClick = { tool = EditorTool.Text }
                                )
                                if (tool == EditorTool.Pen) {
                                    EditorToolButton(
                                        icon = AppIcons.Circle,
                                        label = "形状：$brushShape",
                                        enabled = enabled,
                                        onClick = { showBrushShapeDialog = true }
                                    )
                                }
                            }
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
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            if (snapshot != null && !isVideo) {
                ImageEditCanvas(
                    modifier = Modifier.fillMaxSize(),
                    image = snapshot.bitmap,
                    snapshot = snapshot,
                    tool = tool,
                    color = brushColor,
                    strokeWidth = brushWidth,
                    brushShape = brushShape,
                    fillShape = fillShape,
                    cropRect = cropRect,
                    rotationOffset = rotationOffset,
                    flipScale = flipScale,
                    gesturesEnabled = !loading && !transforming,
                    onCropChange = { cropRect = it },
                    onCommit = { pushSnapshot(it) }
                )
            } else {
                Box(
                    Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = selectedUri,
                        contentDescription = "待发送图片",
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
            }
            if (isVideo) {
                Surface(
                    Modifier.align(Alignment.Center),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = .62f)
                ) {
                    Text(
                        "视频将原样发送",
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            if (loading) {
                Surface(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.scrim.copy(alpha = .7f)
                ) {
                    Text(
                        "处理中…",
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }
            }
        }
    }

    if (showClearMetadataDialog) {
        AlertDialog(
            onDismissRequest = { showClearMetadataDialog = false },
            title = { Text("清除图片元数据") },
            text = { Text("将移除拍摄时间、设备信息和定位等 EXIF 数据，并生成一份新的图片。") },
            confirmButton = {
                TextButton(onClick = {
                    showClearMetadataDialog = false
                    snapshot?.let { current ->
                        pushSnapshot(current.copy(clearMetadata = true, modified = true))
                    }
                }) { Text("清除") }
            },
            dismissButton = {
                TextButton(onClick = { showClearMetadataDialog = false }) { Text("取消") }
            }
        )
    }

    if (showMetadataDialog) {
        AlertDialog(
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
                TextButton(onClick = { showMetadataDialog = false }) { Text("关闭") }
            }
        )
    }

    if (showBrushShapeDialog) {
        AlertDialog(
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
            confirmButton = {
                TextButton(onClick = { showBrushShapeDialog = false }) { Text("完成") }
            }
        )
    }

    error?.let { message ->
        AlertDialog(
            onDismissRequest = { error = null },
            title = { Text("操作失败") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { error = null }) { Text("知道了") }
            }
        )
    }
}

@Composable
private fun EditorToolButton(
    icon: ImageVector,
    label: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val scale by animateFloatAsState(
        targetValue = if (selected) 1.08f else 1f,
        animationSpec = spring(stiffness = 700f),
        label = "editorToolScale"
    )
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.graphicsLayer(scaleX = scale, scaleY = scale),
        colors = if (selected) {
            IconButtonDefaults.iconButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer
            )
        } else {
            IconButtonDefaults.iconButtonColors()
        }
    ) {
        Icon(icon, contentDescription = label)
    }
}

@Composable
private fun EditorColorStrip(
    color: Color,
    onColorChange: (Color) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        listOf(
            Color(0xFF00A7F7),
            Color(0xFFFF4D4D),
            Color(0xFFFFC107),
            Color(0xFF39B36E),
            Color(0xFF222222),
            Color.White
        ).forEach { item ->
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(item)
                    .border(
                        width = if (item == color) 4.dp else 1.dp,
                        color = if (item == color) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
                    .clickable { onColorChange(item) }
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
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable(enabled = enabled, onClick = onClick),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (selected) 3.dp else 1.dp
    ) {
        Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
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
                Text(
                    if (isVideo) "视频将原样发送" else "正在读取图片信息…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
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
