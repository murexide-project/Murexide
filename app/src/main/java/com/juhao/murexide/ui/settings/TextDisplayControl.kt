package com.juhao.murexide.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.ui.components.MarkdownText
import com.juhao.murexide.ui.components.SettingsDropdownItem
import com.juhao.murexide.ui.components.SettingsGroupHeader
import com.juhao.murexide.ui.components.SettingsSwitchItem
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.theme.UiState
import kotlinx.coroutines.launch

private val SamplePreviewMarkdown = """
```kotlin title="MurexidePreview.kt"
package com.juhao.murexide

// 实时代码高亮效果预览
data class HighlightSample(
    val language: String = "Kotlin",
    val fps: Int = 120,
    val enabled: Boolean = true
)

fun renderPreview(sample: HighlightSample): String {
    return if (sample.enabled) {
        "Syntax Ready (${'$'}{sample.language} @ ${'$'}{sample.fps}fps)"
    } else {
        "Plain Text"
    }
}
```
""".trimIndent()

private val AutoCollapseOptions = listOf(
    "0" to "不自动折叠（仅手动折叠）",
    "15" to "超过 15 行自动折叠",
    "25" to "超过 25 行自动折叠",
    "40" to "超过 40 行自动折叠"
)

@Composable
fun TextDisplayControl(
    highlightId: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val settingsStorage = remember { SettingsStorage(context) }
    val scope = rememberCoroutineScope()

    val codeHighlightEnabled by settingsStorage.codeHighlightEnabledFlow
        .collectAsStateWithLifecycle(initialValue = UiState.codeHighlightEnabled.value)
    val codeShowLineNumbers by settingsStorage.codeShowLineNumbersFlow
        .collectAsStateWithLifecycle(initialValue = UiState.codeShowLineNumbers.value)
    val codeShowDownloadButton by settingsStorage.codeShowDownloadButtonFlow
        .collectAsStateWithLifecycle(initialValue = UiState.codeShowDownloadButton.value)
    val codeCollapsibleEnabled by settingsStorage.codeCollapsibleEnabledFlow
        .collectAsStateWithLifecycle(initialValue = UiState.codeCollapsibleEnabled.value)
    val codeAutoCollapseLines by settingsStorage.codeAutoCollapseLinesFlow
        .collectAsStateWithLifecycle(initialValue = UiState.codeAutoCollapseLines.intValue)

    val allIds = remember(codeCollapsibleEnabled) {
        buildList {
            add("header_preview")
            add("preview_card")
            add("header_code_display")
            add("text_display_code_highlight")
            add("text_display_line_numbers")
            add("text_display_download_button")
            add("text_display_collapsible")
            if (codeCollapsibleEnabled) {
                add("text_display_auto_collapse")
            }
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(highlightId, allIds) {
        if (!highlightId.isNullOrBlank()) {
            val index = allIds.indexOf(highlightId)
            if (index >= 0) listState.animateScrollToItem(index)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        )
    ) {
        item(key = "header_preview") {
            SettingsGroupHeader("效果预览")
        }

        item(key = "preview_card") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .padding(14.dp)
            ) {
                MarkdownText(
                    markdown = SamplePreviewMarkdown,
                    enableTextSelection = true
                )
            }
        }

        item(key = "header_code_display") {
            SettingsGroupHeader("代码块与语法高亮")
        }

        item(key = "text_display_code_highlight") {
            SettingsSwitchItem(
                icon = AppIcons.Code,
                title = "开启代码高亮",
                subtitle = "对消息中的代码块及聊天输入框实时进行高性能语法着色",
                checked = codeHighlightEnabled,
                onCheckedChange = { checked ->
                    UiState.codeHighlightEnabled.value = checked
                    scope.launch { settingsStorage.setCodeHighlightEnabled(checked) }
                },
                isTop = true,
                isBottom = false,
                id = "text_display_code_highlight",
                highlightId = highlightId
            )
        }

        item(key = "text_display_line_numbers") {
            SettingsSwitchItem(
                icon = AppIcons.List,
                title = "显示代码块行号",
                subtitle = "在代码块左侧显示独立行号栏，选中复制代码时不会带入行号",
                checked = codeShowLineNumbers,
                onCheckedChange = { checked ->
                    UiState.codeShowLineNumbers.value = checked
                    scope.launch { settingsStorage.setCodeShowLineNumbers(checked) }
                },
                isTop = false,
                isBottom = false,
                id = "text_display_line_numbers",
                highlightId = highlightId
            )
        }

        item(key = "text_display_download_button") {
            SettingsSwitchItem(
                icon = AppIcons.Download,
                title = "显示代码块下载按钮",
                subtitle = "支持一键将代码块按对应语言扩展名保存为源码文件",
                checked = codeShowDownloadButton,
                onCheckedChange = { checked ->
                    UiState.codeShowDownloadButton.value = checked
                    scope.launch { settingsStorage.setCodeShowDownloadButton(checked) }
                },
                isTop = false,
                isBottom = false,
                id = "text_display_download_button",
                highlightId = highlightId
            )
        }

        item(key = "text_display_collapsible") {
            SettingsSwitchItem(
                icon = AppIcons.ExpandLess,
                title = "支持折叠代码块",
                subtitle = "在代码块标题栏显示折叠与展开开关",
                checked = codeCollapsibleEnabled,
                onCheckedChange = { checked ->
                    UiState.codeCollapsibleEnabled.value = checked
                    scope.launch { settingsStorage.setCodeCollapsibleEnabled(checked) }
                },
                isTop = false,
                isBottom = !codeCollapsibleEnabled,
                id = "text_display_collapsible",
                highlightId = highlightId
            )
        }

        if (codeCollapsibleEnabled) {
            item(key = "text_display_auto_collapse") {
                SettingsDropdownItem(
                    icon = AppIcons.ExpandMore,
                    title = "长代码块自动折叠",
                    subtitle = "当代码行数超过阈值时默认折叠显示",
                    options = AutoCollapseOptions,
                    selectedValue = codeAutoCollapseLines.toString(),
                    onOptionSelected = { selected ->
                        val lines = selected.toIntOrNull()?.coerceAtLeast(0) ?: 0
                        UiState.codeAutoCollapseLines.intValue = lines
                        scope.launch { settingsStorage.setCodeAutoCollapseLines(lines) }
                    },
                    isTop = false,
                    isBottom = true,
                    id = "text_display_auto_collapse",
                    highlightId = highlightId
                )
            }
        }
    }
}
