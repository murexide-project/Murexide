package com.juhao.murexide.ui.chat.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons

import android.Manifest
import android.app.Activity
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.view.View
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur as blurBackground
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.Coil
import coil.compose.AsyncImage
import coil.compose.LocalImageLoader
import coil.request.ImageRequest
import androidx.compose.ui.viewinterop.AndroidView
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.MessageDisplayItem
import com.juhao.murexide.data.local.ScreenshotBackgroundRepository
import com.juhao.murexide.datastore.ScreenshotBackgroundMode
import com.juhao.murexide.ui.chat.computeDisplayItems
import com.juhao.murexide.ui.chat.ChatBackgroundBlurTransformation
import com.juhao.murexide.ui.components.Avatar
import com.juhao.murexide.ui.theme.MurexideTheme
import com.juhao.murexide.ui.theme.UiState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.*
import java.io.File
import java.io.IOException
import java.util.concurrent.CancellationException
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.ui.settings.SettingsActivity

private const val SCREENSHOT_TAG = "ScreenshotBottomSheet"

private enum class ScreenshotAction {
    SAVE,
    SHARE
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenshotBottomSheet(
    messages: List<MessageItem>,
    chatType: Int,
    ownerId: String?,
    adminIds: Set<String>,
    chatName: String,
    chatId: String,
    chatAvatar: String,
    chatBackgroundUrl: String? = null,
    senderRemarks: Map<String, String> = emptyMap(),
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? Activity ?: return
    val scope = rememberCoroutineScope()
    var screenshotView by remember { mutableStateOf<View?>(null) }
    var pendingLegacyAction by remember { mutableStateOf<ScreenshotAction?>(null) }
    val backgroundReady = remember { mutableStateOf(false) }
    val settingsStorage = remember { SettingsStorage(context) }
    val currentChatBackgroundUrl by rememberUpdatedState(chatBackgroundUrl)
    val displayItems by rememberUpdatedState(
        remember(messages, chatType, ownerId, adminIds) {
            computeDisplayItems(messages.asReversed(), chatType, ownerId, adminIds).asReversed()
        }
    )

    val hideSenderInfo by settingsStorage.screenshotHideSenderInfoFlow.collectAsStateWithLifecycle(initialValue = false)
    val hideMyInfo by settingsStorage.screenshotHideMyInfoFlow.collectAsStateWithLifecycle(initialValue = false)
    val hideSessionInfo by settingsStorage.screenshotHideSessionInfoFlow.collectAsStateWithLifecycle(initialValue = false)
    val hideImages by settingsStorage.screenshotHideImagesFlow.collectAsStateWithLifecycle(initialValue = false)

    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))

    val screenshotImageLoader = remember(context) {
        Coil.imageLoader(context).newBuilder()
            .memoryCache(null)
            .allowHardware(false)
            .crossfade(false)
            .build()
    }

    DisposableEffect(screenshotImageLoader) {
        onDispose { screenshotImageLoader.shutdown() }
    }

    val performScreenshotAction: (ScreenshotAction) -> Unit = { action ->
        scope.launch {
            withTimeoutOrNull(5000L) {
                snapshotFlow { backgroundReady.value }.first { it }
            }
            val bitmap = try {
                withContext(Dispatchers.Main) {
                    val view = checkNotNull(screenshotView) { "截图视图尚未准备好" }
                    check(view.width > 0 && view.height > 0) { "截图视图尚未完成布局" }
                    val captured = createBitmap(view.width, view.height)
                    try {
                        view.draw(Canvas(captured))
                        captured
                    } catch (error: Throwable) {
                        captured.recycle()
                        throw error
                    }
                }
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                Log.e(SCREENSHOT_TAG, "Failed to render screenshot", error)
                showScreenshotFailure(context, "截图生成失败", error)
                return@launch
            } catch (error: OutOfMemoryError) {
                Log.e(SCREENSHOT_TAG, "Not enough memory to render screenshot", error)
                showScreenshotFailure(context, "截图生成失败", error)
                return@launch
            }

            val succeeded = try {
                when (action) {
                    ScreenshotAction.SAVE -> saveBitmapToGallery(context, bitmap)
                    ScreenshotAction.SHARE -> saveAndShareBitmap(context, bitmap)
                }
            } finally {
                bitmap.recycle()
            }
            if (succeeded) {
                onDismiss()
            }
        }
    }

    val writePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingLegacyAction
        pendingLegacyAction = null
        if (granted && action != null) {
            performScreenshotAction(action)
        } else if (action != null) {
            Toast.makeText(context, "需要存储权限才能保存截图", Toast.LENGTH_SHORT).show()
        }
    }

    val requestOrPerformScreenshotAction: (ScreenshotAction) -> Unit = { action ->
        val permissionGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        if (action == ScreenshotAction.SAVE &&
            requiresLegacyWritePermission(Build.VERSION.SDK_INT, permissionGranted)
        ) {
            pendingLegacyAction = action
            writePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            performScreenshotAction(action)
        }
    }

    ModalBottomSheet(
        sheetState = sheetState,
        onDismissRequest = onDismiss
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .padding(bottom = 16.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            AndroidView(
                factory = { _ ->
                    ComposeView(activity).apply {
                        setContent {
                            CompositionLocalProvider(
                                LocalImageLoader provides screenshotImageLoader
                            ) {
                                MurexideTheme {
                                    ScreenshotContent(
                                        displayItems = displayItems,
                                        chatName = chatName,
                                        chatId = chatId,
                                        chatAvatar = chatAvatar,
                                        hideSenderInfo = hideSenderInfo,
                                        hideMyInfo = hideMyInfo,
                                        hideSessionInfo = hideSessionInfo,
                                        hideImages = hideImages,
                                        chatBackgroundUrl = currentChatBackgroundUrl,
                                        senderRemarks = senderRemarks,
                                        backgroundReady = backgroundReady
                                    )
                                }
                            }
                        }
                        screenshotView = this
                    }
                },
                modifier = Modifier.wrapContentSize()
            )

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScreenshotActionCard(
                    icon = AppIcons.SaveAlt,
                    label = "保存图片",
                    onClick = { requestOrPerformScreenshotAction(ScreenshotAction.SAVE) }
                )
                Spacer(modifier = Modifier.width(25.dp))
                ScreenshotActionCard(
                    icon = AppIcons.Share,
                    label = "分享",
                    onClick = { requestOrPerformScreenshotAction(ScreenshotAction.SHARE) }
                )
                Spacer(modifier = Modifier.width(25.dp))
                ScreenshotActionCard(
                    icon = AppIcons.Settings,
                    label = "截图设置",
                    onClick = {
                        val intent = Intent(context, SettingsActivity::class.java).apply{
                            putExtra("page", 6)
                        }
                        context.startActivity(intent)
                    }
                )
            }
        }
    }
}

@Composable
private fun ScreenshotContent(
    displayItems: List<MessageDisplayItem>,
    chatName: String,
    chatId: String,
    chatAvatar: String,
    hideSenderInfo: Boolean = false,
    hideMyInfo: Boolean = false,
    hideSessionInfo: Boolean = false,
    hideImages: Boolean = false,
    chatBackgroundUrl: String? = null,
    senderRemarks: Map<String, String> = emptyMap(),
    backgroundReady: MutableState<Boolean>
) {
    val context = LocalContext.current
    val settingsStorage = remember(context) { SettingsStorage(context) }
    val bubbleAvatarTheme by settingsStorage.bubbleAvatarThemeFlow.collectAsStateWithLifecycle(initialValue = true)
    val screenshotBackgroundMode by settingsStorage.screenshotBackgroundModeFlow.collectAsStateWithLifecycle(
        initialValue = ScreenshotBackgroundMode.FOLLOW_CHAT
    )
    val customBackgroundPath by settingsStorage.screenshotBackgroundImageFlow.collectAsStateWithLifecycle(
        initialValue = ""
    )
    val showBackground by settingsStorage.showBackgroundFlow.collectAsStateWithLifecycle(initialValue = true)
    val backgroundOpacity by settingsStorage.backgroundOpacityFlow.collectAsStateWithLifecycle(initialValue = 0.4f)
    val backgroundBlur by settingsStorage.backgroundBlurFlow.collectAsStateWithLifecycle(initialValue = 0f)
    val disableBackgroundOverLimit by settingsStorage.screenshotDisableBackgroundOverLimitFlow
        .collectAsStateWithLifecycle(initialValue = true)
    val themeColor by UiState.themeColor
    val backgroundRepository = remember(context.applicationContext) {
        ScreenshotBackgroundRepository(context.applicationContext)
    }
    val customBackgroundFile = remember(customBackgroundPath) {
        backgroundRepository.file(customBackgroundPath)
    }
    val backgroundModel: Any? = if (disableBackgroundOverLimit && displayItems.size > 10) {
        null
    } else {
        when (screenshotBackgroundMode) {
            ScreenshotBackgroundMode.FOLLOW_CHAT ->
                chatBackgroundUrl?.takeIf { showBackground && it.isNotBlank() }
            ScreenshotBackgroundMode.CUSTOM -> customBackgroundFile
            ScreenshotBackgroundMode.NONE -> null
        }
    }
    val blurPx = with(LocalDensity.current) { backgroundBlur.dp.toPx() }
    val legacyBlurPx = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        blurPx
    } else {
        0f
    }
    val backgroundRequest = remember(backgroundModel, legacyBlurPx) {
        backgroundModel?.let { model ->
            ImageRequest.Builder(context)
                .data(model)
                .apply {
                    val url = model as? String
                    if (url != null && url.contains("jwznb.com")) {
                        setHeader("Referer", "https://myapp.jwznb.com")
                    }
                    if (legacyBlurPx > 0f) {
                        transformations(ChatBackgroundBlurTransformation(legacyBlurPx))
                    }
                }
                .build()
        }
    }
    LaunchedEffect(backgroundRequest) {
        backgroundReady.value = backgroundRequest == null
    }
    val anonymousCache = remember { mutableMapOf<String, String>() }
    var counter by remember { mutableIntStateOf(0) }
    val hasBackground = backgroundRequest != null
    val messageBaseColor = if (
        screenshotBackgroundMode == ScreenshotBackgroundMode.FOLLOW_CHAT &&
        themeColor == "WHITE"
    ) {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val frameColor = if (hasBackground) {
        MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
    } else {
        Color.Transparent
    }
    val messageColor = if (hasBackground) Color.Transparent else MaterialTheme.colorScheme.surface
    
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = if (hasBackground) messageBaseColor else MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(16.dp)
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            if (backgroundRequest != null) {
                AsyncImage(
                    model = backgroundRequest,
                    contentDescription = null,
                    modifier = Modifier
                        .matchParentSize()
                        .alpha(backgroundOpacity)
                        .then(
                            if (
                                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                                backgroundBlur > 0f
                            ) {
                                Modifier.blurBackground(backgroundBlur.dp, BlurredEdgeTreatment.Rectangle)
                            } else {
                                Modifier
                            }
                        ),
                    contentScale = ContentScale.Crop,
                    onSuccess = { backgroundReady.value = true },
                    onError = { backgroundReady.value = true }
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(frameColor)
                        .padding(top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (hideSessionInfo) {
                        Surface(
                            modifier = Modifier.size(24.dp),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surface
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(AppIcons.VisibilityOff, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        }
                    } else {
                        Avatar(url = chatAvatar, size = 36.dp)
                    }
                    Spacer(modifier = Modifier.width(8.dp))

                    Column {
                        Text(
                            text = if (hideSessionInfo) "会话" else chatName,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (!hideSessionInfo) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "ID:$chatId",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(messageColor)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        displayItems.forEach { item ->
                            MessageBubble(
                                message = item.message,
                                avatarThemeEnabled = bubbleAvatarTheme,
                                roleLabel = item.roleLabel,
                                isLastFromSender = item.isLastFromSender,
                                isFirstFromSender = item.isFirstFromSender,
                                drawAvatar = item.isFirstFromSender,
                                hideSenderInfo = hideSenderInfo,
                                hideMyInfo = hideMyInfo,
                                hideImages = hideImages,
                                senderRemarks = senderRemarks,
                                anonymousNameProvider = { senderId ->
                                    anonymousCache.getOrPut(senderId) {
                                        counter++
                                        "用户$counter"
                                    }
                                }
                            )
                        }
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(frameColor)
                        .padding(top = 8.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "由 Murexide 生成",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ScreenshotActionCard(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = false
) {
    Column(
        modifier = Modifier.clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            modifier = Modifier.size(44.dp),
            shape = RoundedCornerShape(22.dp),
            color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

internal fun requiresLegacyWritePermission(sdkInt: Int, permissionGranted: Boolean): Boolean {
    return sdkInt <= Build.VERSION_CODES.P && !permissionGranted
}

private suspend fun saveBitmapToMediaStore(
    context: Context,
    bitmap: Bitmap,
    filenamePrefix: String
): Result<Uri> = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    var insertedUri: Uri? = null
    try {
        val filename = "${filenamePrefix}_${System.currentTimeMillis()}.webp"
        val contentValues = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, filename)
            put(MediaStore.Images.Media.MIME_TYPE, "image/webp")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val uri = resolver.insert(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI, contentValues
        ) ?: throw IOException("MediaStore insert returned null")
        insertedUri = uri

        val output = resolver.openOutputStream(uri)
            ?: throw IOException("MediaStore output stream is unavailable")
        output.use { stream ->
            if (!bitmap.compress(Bitmap.CompressFormat.WEBP, 90, stream)) {
                throw IOException("Bitmap compression failed")
            }
            stream.flush()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val published = ContentValues().apply {
                put(MediaStore.Images.Media.IS_PENDING, 0)
            }
            if (resolver.update(uri, published, null, null) <= 0) {
                throw IOException("Failed to publish MediaStore image")
            }
        }
        Result.success(uri)
    } catch (error: Exception) {
        insertedUri?.let { uri ->
            runCatching { resolver.delete(uri, null, null) }
                .onFailure { cleanupError ->
                    Log.w(SCREENSHOT_TAG, "Failed to remove incomplete MediaStore image", cleanupError)
                }
        }
        if (error is CancellationException) throw error
        Log.e(SCREENSHOT_TAG, "Failed to save screenshot to MediaStore", error)
        Result.failure(error)
    }
}

suspend fun saveBitmapToGallery(
    context: Context,
    bitmap: Bitmap,
    filenamePrefix: String = "chat_screenshot",
    successMessage: String = "截图已保存到相册"
): Boolean {
    val result = saveBitmapToMediaStore(context, bitmap, filenamePrefix)
    return withContext(Dispatchers.Main) {
        if (result.isSuccess) {
            Toast.makeText(context, successMessage, Toast.LENGTH_SHORT).show()
            true
        } else {
            showScreenshotFailure(context, "保存失败", result.exceptionOrNull())
            false
        }
    }
}

private fun showScreenshotFailure(context: Context, action: String, error: Throwable?) {
    val reason = when (error) {
        is OutOfMemoryError -> "内存不足，请减少截图消息数量后重试"
        is SecurityException -> "没有访问图片存储的权限：${error.message ?: error.javaClass.simpleName}"
        else -> error?.message?.takeIf { it.isNotBlank() }
            ?: error?.javaClass?.simpleName
            ?: "未知错误"
    }
    Toast.makeText(context, "$action：$reason", Toast.LENGTH_LONG).show()
}

private data class SharedBitmap(val uri: Uri, val file: File)

private suspend fun saveBitmapToShareCache(
    context: Context,
    bitmap: Bitmap
): Result<SharedBitmap> = withContext(Dispatchers.IO) {
    val directory = File(context.cacheDir, "shared_screenshots")
    val file = File(directory, "chat_share_${System.currentTimeMillis()}.webp")
    try {
        if (!directory.exists() && !directory.mkdirs()) {
            throw IOException("Unable to create screenshot cache directory")
        }
        file.outputStream().use { stream ->
            if (!bitmap.compress(Bitmap.CompressFormat.WEBP, 90, stream)) {
                throw IOException("Bitmap compression failed")
            }
            stream.flush()
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        Result.success(SharedBitmap(uri, file))
    } catch (error: Exception) {
        if (file.exists() && !file.delete()) {
            Log.w(SCREENSHOT_TAG, "Failed to remove incomplete shared screenshot")
        }
        if (error is CancellationException) throw error
        Log.e(SCREENSHOT_TAG, "Failed to save screenshot to cache", error)
        Result.failure(error)
    }
}

suspend fun saveAndShareBitmap(context: Context, bitmap: Bitmap): Boolean {
    val sharedBitmap = saveBitmapToShareCache(context, bitmap).getOrElse { error ->
        withContext(Dispatchers.Main) {
            showScreenshotFailure(context, "分享失败", error)
        }
        return false
    }

    return withContext(Dispatchers.Main) {
        try {
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "image/webp"
                putExtra(Intent.EXTRA_STREAM, sharedBitmap.uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(shareIntent, "分享截图").apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(chooser)
            true
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            if (!sharedBitmap.file.delete()) {
                Log.w(SCREENSHOT_TAG, "Failed to remove unshared cached screenshot")
            }
            Log.e(SCREENSHOT_TAG, "Failed to launch screenshot share sheet", error)
            showScreenshotFailure(context, "分享失败", error)
            false
        }
    }
}
