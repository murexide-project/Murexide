package com.juhao.murexide.ui.settings

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import coil.compose.AsyncImage
import coil.request.ImageRequest
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.juhao.murexide.data.local.ScreenshotBackgroundRepository
import com.juhao.murexide.datastore.ScreenshotBackgroundMode
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.ui.chat.ChatBackgroundBlurTransformation
import com.juhao.murexide.ui.components.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ScreenshotControl(
    highlightId: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val settingsStorage = remember { SettingsStorage(context) }
    val scope = rememberCoroutineScope()

    var hideSenderInfo by remember { mutableStateOf(false) }
    var hideMyInfo by remember { mutableStateOf(false) }
    var hideSessionInfo by remember { mutableStateOf(false) }
    var hideImages by remember { mutableStateOf(false) }
    var importingBackground by remember { mutableStateOf(false) }

    val backgroundRepository = remember(context.applicationContext) {
        ScreenshotBackgroundRepository(context.applicationContext)
    }
    val backgroundMode by settingsStorage.screenshotBackgroundModeFlow.collectAsStateWithLifecycle(
        initialValue = ScreenshotBackgroundMode.FOLLOW_CHAT
    )
    val customBackgroundPath by settingsStorage.screenshotBackgroundImageFlow.collectAsStateWithLifecycle(
        initialValue = ""
    )
    val customBackgroundFile = remember(customBackgroundPath) {
        backgroundRepository.file(customBackgroundPath)
    }
    val backgroundOpacity by settingsStorage.backgroundOpacityFlow.collectAsStateWithLifecycle(
        initialValue = 0.4f
    )
    val backgroundBlur by settingsStorage.backgroundBlurFlow.collectAsStateWithLifecycle(
        initialValue = 0f
    )
    val disableBackgroundOverLimit by settingsStorage.screenshotDisableBackgroundOverLimitFlow
        .collectAsStateWithLifecycle(initialValue = true)
    val previewBlurPx = with(LocalDensity.current) { backgroundBlur.dp.toPx() }
    val previewRequest = remember(customBackgroundFile, previewBlurPx) {
        customBackgroundFile?.let { file ->
            ImageRequest.Builder(context)
                .data(file)
                .apply {
                    if (previewBlurPx > 0f) {
                        transformations(ChatBackgroundBlurTransformation(previewBlurPx))
                    }
                }
                .build()
        }
    }

    val pickBackgroundLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            importingBackground = true
            val saved = withContext(Dispatchers.IO) { backgroundRepository.save(uri) }
            if (saved != null) {
                settingsStorage.setScreenshotBackgroundImage(saved)
                settingsStorage.setScreenshotBackgroundMode(ScreenshotBackgroundMode.CUSTOM)
            } else {
                Toast.makeText(context, "图片导入失败，请重新选择", Toast.LENGTH_SHORT).show()
            }
            importingBackground = false
        }
    }
    val launchBackgroundPicker = {
        pickBackgroundLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    LaunchedEffect(Unit) {
        hideSenderInfo = settingsStorage.getScreenshotHideSenderInfo()
        hideMyInfo = settingsStorage.getScreenshotHideMyInfo()
        hideSessionInfo = settingsStorage.getScreenshotHideSessionInfo()
        hideImages = settingsStorage.getScreenshotHideImages()
    }

    val allIds = buildList {
        add("header_privacy")
        add("screenshot_sender")
        add("screenshot_my_info")
        add("screenshot_session")
        add("screenshot_images")
        add("header_background")
        add("screenshot_background")
        if (backgroundMode == ScreenshotBackgroundMode.CUSTOM) {
            add("screenshot_background_image")
            if (customBackgroundFile != null) add("screenshot_background_preview")
        }
        add("screenshot_background_limit")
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
        item { SettingsGroupHeader("隐私") }
        item {
            SettingsSwitchItem(
                icon = AppIcons.Person,
                title = "隐藏发送者信息",
                subtitle = "隐藏消息发送者的名称和头像",
                checked = hideSenderInfo,
                onCheckedChange = { checked ->
                    hideSenderInfo = checked
                    scope.launch { settingsStorage.setScreenshotHideSenderInfo(checked) }
                },
                isTop = true,
                isBottom = false,
                id = "screenshot_sender",
                highlightId = highlightId
            )
        }
        item {
            SettingsSwitchItem(
                icon = AppIcons.PersonOutline,
                title = "信息发送方匿名化",
                subtitle = "我的信息也显示为对方",
                checked = hideMyInfo,
                onCheckedChange = { checked ->
                    hideMyInfo = checked
                    scope.launch { settingsStorage.setScreenshotHideMyInfo(checked) }
                },
                isTop = false,
                isBottom = false,
                id = "screenshot_my_info",
                highlightId = highlightId
            )
        }
        item {
            SettingsSwitchItem(
                icon = AppIcons.ChatBubble,
                title = "隐藏会话信息",
                subtitle = "隐藏会话名称和会话头像",
                checked = hideSessionInfo,
                onCheckedChange = { checked ->
                    hideSessionInfo = checked
                    scope.launch { settingsStorage.setScreenshotHideSessionInfo(checked) }
                },
                isTop = false,
                isBottom = false,
                id = "screenshot_session",
                highlightId = highlightId
            )
        }
        item {
            SettingsSwitchItem(
                icon = AppIcons.Image,
                title = "隐藏图片及表情包",
                subtitle = "截图中的图片和表情包将被遮挡",
                checked = hideImages,
                onCheckedChange = { checked ->
                    hideImages = checked
                    scope.launch { settingsStorage.setScreenshotHideImages(checked) }
                },
                isTop = false,
                isBottom = true,
                id = "screenshot_images",
                highlightId = highlightId
            )
        }
        item { SettingsGroupHeader("背景") }
        item {
            SettingsDropdownItem(
                icon = AppIcons.Image,
                title = "截图背景",
                subtitle = "截图预览和生成时使用的背景",
                options = listOf(
                    ScreenshotBackgroundMode.FOLLOW_CHAT.name to "跟随会话",
                    ScreenshotBackgroundMode.CUSTOM.name to "自定义图片",
                    ScreenshotBackgroundMode.NONE.name to "关闭"
                ),
                selectedValue = backgroundMode.name,
                onOptionSelected = { value ->
                    ScreenshotBackgroundMode.entries.firstOrNull { it.name == value }?.let { newMode ->
                        if (newMode == ScreenshotBackgroundMode.CUSTOM &&
                            backgroundRepository.file(customBackgroundPath) == null
                        ) {
                            launchBackgroundPicker()
                        } else {
                            scope.launch { settingsStorage.setScreenshotBackgroundMode(newMode) }
                        }
                    }
                },
                isTop = true,
                isBottom = false,
                id = "screenshot_background",
                highlightId = highlightId
            )
        }
        if (backgroundMode == ScreenshotBackgroundMode.CUSTOM) {
            item {
                SettingsItem(
                    icon = AppIcons.Image,
                    title = "选择背景图片",
                    subtitle = "自定义截图背景",
                    selectedText = when {
                        importingBackground -> "正在导入图片"
                        customBackgroundFile != null -> "已选择（点击更换）"
                        else -> "未选择（点击选择）"
                    },
                    isEnabled = !importingBackground,
                    isTop = false,
                    isBottom = false,
                    id = "screenshot_background_image",
                    highlightId = highlightId,
                    endIcon = null,
                    trailingContent = if (importingBackground) {
                        {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        }
                    } else null,
                    onClick = launchBackgroundPicker
                )
            }
        }
        if (backgroundMode == ScreenshotBackgroundMode.CUSTOM &&
            customBackgroundFile != null &&
            previewRequest != null
        ) {
            item {
                SettingsGroupSurface(
                    isTop = false,
                    isBottom = false,
                    id = "screenshot_background_preview",
                    highlightId = highlightId
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    ) {
                        Text(
                            text = "背景预览",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                        ) {
                            AsyncImage(
                                model = previewRequest,
                                contentDescription = "截图背景预览",
                                modifier = Modifier
                                    .matchParentSize()
                                    .alpha(backgroundOpacity),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "不透明度与模糊度沿用外观设置",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item {
            SettingsSwitchItem(
                icon = AppIcons.Image,
                title = "消息超过 10 条时关闭背景",
                subtitle = "长截图时自动不显示背景",
                checked = disableBackgroundOverLimit,
                onCheckedChange = { checked ->
                    scope.launch {
                        settingsStorage.setScreenshotDisableBackgroundOverLimit(checked)
                    }
                },
                isTop = false,
                isBottom = true,
                id = "screenshot_background_limit",
                highlightId = highlightId
            )
        }
    }
}
