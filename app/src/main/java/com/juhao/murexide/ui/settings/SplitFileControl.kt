package com.juhao.murexide.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.utils.splitfile.SplitFileSettings
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SplitFileControl(
    highlightId: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(SplitFileSettings.enabled(context)) }
    var protocol by remember { mutableStateOf(SplitFileSettings.protocol(context)) }
    var threshold by remember { mutableFloatStateOf(SplitFileSettings.thresholdMb(context).toFloat()) }
    var chunk by remember { mutableFloatStateOf(SplitFileSettings.chunkMb(context).toFloat()) }
    val maxChunk = if (protocol == SplitFileSettings.RICKKOBE) 32 else 40
    val listState = rememberLazyListState()
    val ids = listOf("split_header", "split_enabled", "split_threshold", "split_protocol", "split_chunk", "split_info")
    LaunchedEffect(highlightId) {
        val index = ids.indexOf(highlightId)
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
        item { SettingsGroupHeader("大文件传输") }
        item {
            SettingsSwitchItem(
                icon = AppIcons.FolderZip,
                title = "分块文件上传",
                subtitle = "开启后，超过 ${threshold.roundToInt()} MiB 的文件自动使用分块发送",
                checked = enabled,
                onCheckedChange = {
                    enabled = it
                    SplitFileSettings.setEnabled(context, it)
                },
                isTop = true,
                isBottom = false,
                id = "split_enabled",
                highlightId = highlightId
            )
        }
        item {
            SettingsGroupSurface(
                isTop = false,
                isBottom = false,
                id = "split_threshold",
                highlightId = highlightId,
                enabled = enabled
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text("自动分块阈值：${threshold.roundToInt()} MiB", style = MaterialTheme.typography.titleMedium)
                    AppSlider(
                        value = threshold,
                        onValueChange = { threshold = it.roundToInt().toFloat() },
                        onValueChangeFinished = { SplitFileSettings.setThresholdMb(context, threshold.roundToInt()) },
                        enabled = enabled,
                        valueRange = 5f..40f,
                        steps = 34
                    )
                    Text("文件超过此大小时自动分块，范围 5–40 MiB，默认 20 MiB；开启分块文件上传后可调整", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            SettingsDropdownItem(
                icon = AppIcons.List,
                title = "分块上传协议",
                subtitle = if (protocol == SplitFileSettings.CANARY) "发送 .splitfiles 清单文件，兼容 Yhchat_MD3" else "发送文本清单和分块消息，兼容 yh-laoda v2",
                options = listOf(SplitFileSettings.CANARY to "Canary (.splitfiles)", SplitFileSettings.RICKKOBE to "Yunhu-rickkobe"),
                selectedValue = protocol,
                onOptionSelected = {
                    protocol = it
                    SplitFileSettings.setProtocol(context, it)
                    if (it == SplitFileSettings.RICKKOBE && chunk > 32f) {
                        chunk = 32f
                        SplitFileSettings.setChunkMb(context, 32)
                    }
                },
                isTop = false,
                isBottom = false,
                id = "split_protocol",
                highlightId = highlightId
            )
        }
        item {
            SettingsGroupSurface(isTop = false, isBottom = true, id = "split_chunk", highlightId = highlightId) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp)) {
                    Text("分块大小：${chunk.roundToInt()} MiB", style = MaterialTheme.typography.titleMedium)
                    AppSlider(
                        value = chunk.coerceIn(1f, maxChunk.toFloat()),
                        onValueChange = { chunk = it.roundToInt().toFloat() },
                        onValueChangeFinished = { SplitFileSettings.setChunkMb(context, chunk.roundToInt()) },
                        valueRange = 1f..maxChunk.toFloat(),
                        steps = maxChunk - 2
                    )
                    Text("可调范围 1–$maxChunk MiB，默认 32 MiB", style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        item {
            Text(
                "接收端需支持所选协议。点击聊天中的 .splitfiles 文件或分块文件卡片，可下载并还原原文件，保存到 Download/Murexide。接收功能始终可用，无需开启上传开关。",
                modifier = Modifier.padding(20.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
