package com.juhao.murexide.ui.settings

import android.content.Intent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.utils.BrowserLauncher
import com.juhao.murexide.utils.UpdateInfo
import com.juhao.murexide.utils.checkForUpdateWithDetails
import com.juhao.murexide.utils.getAppVersionInfo
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UpdateControl(
    highlightId: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val settingsStorage = remember { SettingsStorage(context) }
    val scope = rememberCoroutineScope()
    val autoUpdateCheck by settingsStorage.autoUpdateCheckFlow.collectAsStateWithLifecycle(initialValue = false)

    var loading by remember { mutableStateOf(false) }
    var updateInfo by remember { mutableStateOf<UpdateInfo?>(null) }
    var updateChannel by remember { mutableStateOf("stable") }

    fun check() {
        loading = true
        scope.launch {
            val info = checkForUpdateWithDetails(
                context = context,
                includeBuilds = updateChannel == "build"
            )
            updateInfo = info
            loading = false
        }
    }

    LaunchedEffect(Unit) {
        val savedChannel = settingsStorage.getUpdateChannel()
        val channel = if (savedChannel == "stable") "stable" else "build"
        if (savedChannel != channel) settingsStorage.setUpdateChannel(channel)
        updateChannel = channel
        check()
    }

    val newestVersion = updateInfo?.version ?: "null"
    val versionInfo = context.getAppVersionInfo()

    val shouldUpdate = updateInfo?.shouldUpdate == true

    val (cardBgColor, cardTextColor) = if (shouldUpdate)
        Pair(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
    else
        Pair(MaterialTheme.colorScheme.tertiaryContainer, MaterialTheme.colorScheme.onTertiaryContainer)

    val subtitle = buildString {
        appendLine("最新版本: $newestVersion")
        append("当前版本: ${versionInfo.versionName}")
        if (shouldUpdate) {
            append("\n")
            val type = if (updateInfo?.isPreRelease == true) "构建版" else "正式版"
            append("新版本类型：$type")
        }
    }

    val allIds = listOf("header_update", "update_status", "header_update_actions", "update_channel", "update_qq")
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
        item {
            SettingsGroupSurface(isTop = true, isBottom = true, id = "update_status", highlightId = highlightId) {
                Surface(
                    color = cardBgColor,
                    contentColor = cardTextColor,
                    onClick = {
                        if (shouldUpdate) {
                            BrowserLauncher.open(context, updateInfo?.releaseUrl.orEmpty())
                        } else {
                            check()
                        }
                    }
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Spacer(modifier = Modifier.height(8.dp))
                        if (loading) {
                            AppLoadingIndicator(Modifier.size(64.dp))
                        } else {
                            Surface(
                                modifier = Modifier.size(64.dp),
                                shape = MaterialShapes.Pill.toShape(),
                                color = if (shouldUpdate)
                                    MaterialTheme.colorScheme.primary
                                else
                                    MaterialTheme.colorScheme.tertiary
                            ) {
                                Icon(
                                    imageVector = if (shouldUpdate) AppIcons.Download else AppIcons.Check,
                                    contentDescription = null,
                                    modifier = Modifier.requiredSize(32.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = when {
                                loading -> "正在检测更新"
                                shouldUpdate -> "更新可用"
                                else -> "已是最新版本"
                            },
                            style = MaterialTheme.typography.bodyLarge
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        if (!loading && !shouldUpdate) {
                            Icon(
                                AppIcons.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }

        item { SettingsGroupHeader("更新操作") }
        item {
            SettingsDropdownItem(
                icon = AppIcons.List,
                title = "更新频道",
                subtitle = if (updateChannel == "stable") "仅检查正式版本" else "检查构建版本",
                options = listOf(
                    "stable" to "正式版",
                    "build" to "构建版"
                ),
                selectedValue = updateChannel,
                onOptionSelected = { selected ->
                    updateChannel = selected
                    scope.launch { settingsStorage.setUpdateChannel(selected) }
                    check()
                },
                isTop = true,
                isBottom = false,
                id = "update_channel",
                highlightId = highlightId
            )
        }
        item {
            SettingsSwitchItem(
                icon = AppIcons.Update,
                title = "自动检查更新",
                subtitle = "启动应用时自动检查新版本",
                checked = autoUpdateCheck,
                onCheckedChange = { enabled ->
                    scope.launch { settingsStorage.setAutoUpdateCheck(enabled) }
                },
                isTop = false,
                isBottom = false,
                id = "update_auto_check",
                highlightId = highlightId
            )
        }
        item {
            SettingsItem(
                icon = AppIcons.Download,
                title = "前往交流群更新",
                subtitle = "如果你无法检测更新或难以访问 Github，可点此直接进群下载",
                isTop = false,
                isBottom = true,
                id = "update_qq",
                highlightId = highlightId,
                onClick = {
                    BrowserLauncher.open(context, "yunhu://chat-add?id=476660997&type=group")
                }
            )
        }
    }
}
