package com.juhao.murexide.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juhao.murexide.data.local.FontRepository
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.ui.components.SettingsGroupHeader
import com.juhao.murexide.ui.components.SettingsGroupSurface
import com.juhao.murexide.ui.components.SettingsItem
import com.juhao.murexide.ui.icons.AppIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val fontMimeTypes = arrayOf(
    "font/ttf",
    "font/otf",
    "application/x-font-ttf",
    "application/x-font-otf",
    "application/x-font-opentype",
    "application/font-sfnt",
    "application/octet-stream"
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun FontControl(
    highlightId: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val settingsStorage = remember(context.applicationContext) {
        SettingsStorage(context.applicationContext)
    }
    val fontRepository = remember(context.applicationContext) {
        FontRepository(context.applicationContext)
    }
    val scope = rememberCoroutineScope()
    val currentFont by settingsStorage.customFontFlow.collectAsStateWithLifecycle(initialValue = "")
    var fonts by remember { mutableStateOf(fontRepository.listFonts()) }
    var importing by remember { mutableStateOf(false) }

    val pickFont = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importing = true
            val saved = withContext(Dispatchers.IO) { fontRepository.saveFont(uri) }
            importing = false
            if (saved != null) {
                fonts = fontRepository.listFonts()
                settingsStorage.setCustomFont(saved)
                Toast.makeText(context, "字体已导入", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, "导入失败，请选择有效的 .ttf / .otf 字体文件", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        )
    ) {
        item { SettingsGroupHeader("快速预览") }
        item {
            SettingsGroupSurface(
                isTop = true,
                isBottom = true,
                id = "appearance_font",
                highlightId = highlightId
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                    Text(
                        text = "字体预览",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "这是一段用来预览字体的文字，包含中文、English 与 1234567890。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "The quick brown fox jumps over the lazy dog.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item { SettingsGroupHeader("选择字体") }
        item {
            SettingsItem(
                icon = AppIcons.TextFields,
                title = "系统字体",
                subtitle = if (currentFont.isBlank()) "当前使用中" else "使用系统默认字体",
                isTop = true,
                isBottom = fonts.isEmpty(),
                endIcon = null,
                trailingContent = if (currentFont.isBlank()) {
                    {
                        Icon(
                            imageVector = AppIcons.Check,
                            contentDescription = "当前使用",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                } else null,
                onClick = {
                    if (currentFont.isNotBlank()) {
                        scope.launch { settingsStorage.setCustomFont("") }
                    }
                }
            )
        }
        itemsIndexed(fonts, key = { _, name -> name }) { index, name ->
            val selected = currentFont == name
            SettingsItem(
                icon = AppIcons.TextFields,
                title = name,
                subtitle = if (selected) "当前使用中" else "点击应用",
                isTop = false,
                isBottom = index == fonts.lastIndex,
                endIcon = null,
                trailingContent = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (selected) {
                            Icon(
                                imageVector = AppIcons.Check,
                                contentDescription = "当前使用",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                        }
                        IconButton(
                            onClick = {
                                val wasCurrent = currentFont == name
                                if (fontRepository.deleteFont(name)) {
                                    if (wasCurrent) {
                                        scope.launch { settingsStorage.setCustomFont("") }
                                    }
                                    fonts = fontRepository.listFonts()
                                    Toast.makeText(context, "已删除字体", Toast.LENGTH_SHORT).show()
                                } else {
                                    Toast.makeText(context, "删除失败", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = AppIcons.Delete,
                                contentDescription = "删除字体",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                onClick = {
                    if (!selected) {
                        scope.launch { settingsStorage.setCustomFont(name) }
                    }
                }
            )
        }

        item { SettingsGroupHeader("导入字体") }
        item {
            SettingsItem(
                icon = AppIcons.FileUpload,
                title = "从文件选择字体",
                subtitle = "支持 .ttf / .otf，通过系统文件管理器导入",
                isEnabled = !importing,
                isTop = true,
                isBottom = true,
                endIcon = null,
                trailingContent = if (importing) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp
                        )
                    }
                } else null,
                onClick = { pickFont.launch(fontMimeTypes) }
            )
        }
    }
}
