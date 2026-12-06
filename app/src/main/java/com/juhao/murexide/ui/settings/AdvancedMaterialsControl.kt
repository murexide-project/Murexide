package com.juhao.murexide.ui.settings

import android.os.Build
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.juhao.murexide.datastore.MaterialOutline
import com.juhao.murexide.datastore.AdvancedMaterialMode
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.ui.components.CustomItemCell
import com.juhao.murexide.ui.components.SettingsGroupHeader
import com.juhao.murexide.ui.components.SettingsGroupSurface
import com.juhao.murexide.ui.components.SettingsSwitchItem
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.theme.LocalMaterialOutline
import com.juhao.murexide.ui.theme.LocalLiquidGlassEnabled
import com.juhao.murexide.ui.theme.liquidglass.glassControl
import com.juhao.murexide.ui.theme.materialSource
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import dev.chrisbanes.haze.HazeState
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun AdvancedMaterialsControl(
    highlightId: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val storage = remember(context) { SettingsStorage(context.applicationContext) }
    val scope = rememberCoroutineScope()
    val enabled by storage.advancedMaterialsEnabledFlow.collectAsState(
        initial = SettingsStorage.advancedMaterialsEnabledByDefault
    )
    val mode by storage.advancedMaterialModeFlow.collectAsState(
        initial = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AdvancedMaterialMode.LIQUID
        } else {
            AdvancedMaterialMode.FROSTED
        }
    )
    val selectedOutline = LocalMaterialOutline.current
    val savedBlur by storage.liquidGlassBlurFlow.collectAsState(initial = 3f)
    var blur by remember { mutableFloatStateOf(3f) }
    LaunchedEffect(savedBlur) { blur = savedBlur }
    val showBlur = enabled && mode == AdvancedMaterialMode.LIQUID &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val ids = remember(enabled, showBlur) {
        buildList {
            add("header_preview")
            add("materials_preview")
            add("header_materials")
            add("materials_enabled")
            if (enabled) {
                add("header_mode")
                add("materials_frosted")
                add("materials_liquid")
                if (showBlur) add("appearance_liquid_glass_blur")
            }
            add("header_outline")
            MaterialOutline.entries.forEach { outline ->
                add("materials_outline_${outline.name.lowercase(Locale.ROOT)}")
            }
        }
    }
    val listState = rememberLazyListState()
    LaunchedEffect(highlightId, ids) {
        val target = when {
            !enabled && highlightId in listOf(
                "materials_frosted", "materials_liquid", "appearance_liquid_glass_blur"
            ) -> "materials_enabled"
            highlightId == "appearance_liquid_glass_blur" && !showBlur -> "materials_liquid"
            else -> highlightId
        }
        val index = ids.indexOf(target)
        if (index >= 0) listState.animateScrollToItem(index)
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        )
    ) {
        item { SettingsGroupHeader("预览") }
        item {
            SettingsGroupSurface(isTop = true, isBottom = true) {
                MaterialPreview(
                    label = when {
                        !enabled -> "半透明遮罩"
                        mode == AdvancedMaterialMode.LIQUID -> "液态玻璃"
                        else -> "毛玻璃（模糊）"
                    }
                )
            }
        }
        item { SettingsGroupHeader("高级材质") }
        item {
            SettingsGroupSurface(
                isTop = true,
                isBottom = true,
                id = "materials_enabled",
                highlightId = highlightId
            ) {
                SettingsSwitchItem(
                    icon = AppIcons.Opacity,
                    title = "启用高级材质",
                    subtitle = "关闭后使用半透明遮罩，Android 12 及以上默认开启",
                    checked = enabled,
                    onCheckedChange = { value ->
                        scope.launch { storage.setAdvancedMaterialsEnabled(value) }
                    }
                )
            }
        }
        if (enabled) {
            item { SettingsGroupHeader("材质模式") }
            item {
                MaterialChoiceItem(
                    title = "毛玻璃（模糊）",
                    subtitle = "柔和的背景模糊效果",
                    selected = mode == AdvancedMaterialMode.FROSTED,
                    isTop = true,
                    isBottom = false,
                    id = "materials_frosted",
                    highlightId = highlightId,
                    onClick = { scope.launch { storage.setAdvancedMaterialMode(AdvancedMaterialMode.FROSTED) } }
                )
            }
            item {
                MaterialChoiceItem(
                    title = "液态玻璃",
                    subtitle = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        "带折射与交互效果的玻璃材质"
                    } else {
                        "当前系统使用兼容模糊效果"
                    },
                    selected = mode == AdvancedMaterialMode.LIQUID,
                    isTop = false,
                    isBottom = !showBlur,
                    id = "materials_liquid",
                    highlightId = highlightId,
                    onClick = { scope.launch { storage.setAdvancedMaterialMode(AdvancedMaterialMode.LIQUID) } }
                )
            }
            if (showBlur) {
                item {
                    SettingsGroupSurface(
                        isTop = false,
                        isBottom = true,
                        id = "appearance_liquid_glass_blur",
                        highlightId = highlightId
                    ) {
                        CustomItemCell {
                            Column(Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text("液态玻璃模糊", style = MaterialTheme.typography.bodyMedium)
                                    Text(
                                        "${String.format(Locale.US, "%.1f", blur)}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Slider(
                                    value = blur,
                                    onValueChange = { blur = it },
                                    onValueChangeFinished = {
                                        scope.launch { storage.setLiquidGlassBlur(blur) }
                                    },
                                    valueRange = 0f..4f,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        }
        item { SettingsGroupHeader("描边样式") }
        MaterialOutline.entries.forEachIndexed { index, outline ->
            val id = "materials_outline_${outline.name.lowercase(Locale.ROOT)}"
            item(key = id) {
                MaterialChoiceItem(
                    title = when (outline) {
                        MaterialOutline.STROKE -> "描边"
                        MaterialOutline.LIQUID -> "液态玻璃"
                        MaterialOutline.NONE -> "无"
                    },
                    subtitle = when (outline) {
                        MaterialOutline.STROKE -> "使用细线描边"
                        MaterialOutline.LIQUID -> "使用液态玻璃高光边缘"
                        MaterialOutline.NONE -> "不绘制描边"
                    },
                    selected = selectedOutline == outline,
                    enabled = enabled || outline != MaterialOutline.LIQUID,
                    isTop = index == 0,
                    isBottom = index == MaterialOutline.entries.lastIndex,
                    id = id,
                    highlightId = highlightId,
                    onClick = { scope.launch { storage.setMaterialOutline(outline) } }
                )
            }
        }
    }
}

@Composable
private fun MaterialChoiceItem(
    title: String,
    subtitle: String,
    selected: Boolean,
    isTop: Boolean,
    isBottom: Boolean,
    id: String,
    highlightId: String?,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    SettingsGroupSurface(isTop = isTop, isBottom = isBottom, id = id, highlightId = highlightId) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .selectable(
                    selected = selected,
                    enabled = enabled,
                    role = Role.RadioButton,
                    onClick = onClick
                )
                .alpha(if (enabled) 1f else 0.38f)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.width(12.dp))
            RadioButton(selected = selected, onClick = null, enabled = enabled)
        }
    }
}

@Composable
private fun MaterialPreview(label: String) {
    val hazeState = remember { HazeState() }
    val liquid = LocalLiquidGlassEnabled.current
    val backdrop = if (liquid) rememberLayerBackdrop() else null
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(28.dp)
    var previewOffset by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .height(200.dp)
            .clip(RoundedCornerShape(24.dp))
            .pointerInput(Unit) {
                detectDragGestures { change, amount ->
                    change.consume()
                    previewOffset = Offset(
                        (previewOffset.x + amount.x).coerceIn(-size.width / 2f, size.width / 2f),
                        (previewOffset.y + amount.y).coerceIn(-size.height / 2f, size.height / 2f)
                    )
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            Modifier
                .matchParentSize()
                .then(if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier)
                .materialSource(hazeState)
                .background(scheme.surface)
        ) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(scheme.primary, size.minDimension * 0.48f, Offset(size.width * 0.25f, size.height * 0.3f) + previewOffset)
                drawCircle(scheme.tertiary, size.minDimension * 0.42f, Offset(size.width * 0.76f, size.height * 0.72f) + previewOffset)
                drawCircle(scheme.secondaryContainer, size.minDimension * 0.28f, center - previewOffset)
                for (index in 0..12) {
                    val x = size.width * index / 12f + previewOffset.x % (size.width / 12f)
                    drawLine(scheme.onSurface.copy(alpha = 0.2f), Offset(x, 0f), Offset(x, size.height), 3.dp.toPx())
                }
            }
        }
        Row(
            modifier = Modifier
                .padding(horizontal = 24.dp)
                .fillMaxWidth()
                .glassControl(shape, backdrop, hazeState, liquid, isInteractive = false)
                .padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(AppIcons.Opacity, contentDescription = null, modifier = Modifier.size(28.dp))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(label, style = MaterialTheme.typography.titleMedium)
                Text("拖动背景查看动态效果", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
