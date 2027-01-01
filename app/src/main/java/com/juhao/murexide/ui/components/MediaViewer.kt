package com.juhao.murexide.ui.components

import android.app.Activity
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Parcelable
import android.util.Log
import android.widget.Toast
import androidx.compose.ui.geometry.Offset
import coil.compose.rememberAsyncImagePainter
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.FileProvider
import androidx.core.content.IntentCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import coil.compose.AsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.NullRequestDataException
import coil.size.Precision
import coil.size.Scale
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.repository.MessageRepository
import com.juhao.murexide.ui.chat.ChatMediaGalleryEntry
import com.juhao.murexide.ui.chat.ChatMediaKind
import com.juhao.murexide.ui.chat.buildEarlierChatMediaPage
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.theme.MurexideTheme
import com.juhao.murexide.utils.BrowserLauncher
import com.juhao.murexide.utils.QrCodeDecoder
import com.juhao.murexide.utils.QrScanResult
import com.juhao.murexide.utils.downloadedMediaFileName
import com.juhao.murexide.utils.requestLegacyStoragePermission
import com.juhao.murexide.utils.requiresLegacyWritePermission
import com.juhao.murexide.utils.saveMediaFileToDownloads
import com.juhao.murexide.utils.LegacyStoragePermissionRequester
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.parcelize.Parcelize
import okhttp3.Request
import java.io.File
import java.util.Collections

enum class MediaViewerKind { IMAGE, VIDEO }

@Parcelize
data class MediaViewerItem(
    val url: String,
    val messageId: String? = null,
    val sequence: Long? = null,
    val kind: MediaViewerKind = MediaViewerKind.IMAGE
) : Parcelable

data class MediaViewerPagination(val chatId: String, val chatType: Int)

fun imageMediaItem(url: String, messageId: String? = null, sequence: Long? = null) =
    MediaViewerItem(url = url, messageId = messageId, sequence = sequence, kind = MediaViewerKind.IMAGE)

fun videoMediaItem(url: String, messageId: String? = null, sequence: Long? = null) =
    MediaViewerItem(url = url, messageId = messageId, sequence = sequence, kind = MediaViewerKind.VIDEO)

fun showMediaViewer(
    context: Context,
    items: List<MediaViewerItem>,
    initialIndex: Int = 0,
    pagination: MediaViewerPagination? = null
): Boolean {
    val activity = context.findActivity() ?: return false
    if (items.isEmpty()) return false
    val intent = Intent(activity, MediaViewerActivity::class.java).apply {
        putParcelableArrayListExtra(MediaViewerActivity.EXTRA_ITEMS, ArrayList(items))
        putExtra(MediaViewerActivity.EXTRA_INITIAL_INDEX, initialIndex.coerceIn(items.indices))
        pagination?.let {
            putExtra(MediaViewerActivity.EXTRA_CHAT_ID, it.chatId)
            putExtra(MediaViewerActivity.EXTRA_CHAT_TYPE, it.chatType)
        }
    }
    activity.startActivity(intent)
    return true
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

class MediaViewerActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val items = try {
            intent.setExtrasClassLoader(MediaViewerItem::class.java.classLoader)
            IntentCompat.getParcelableArrayListExtra(intent, EXTRA_ITEMS, MediaViewerItem::class.java).orEmpty()
        } catch (error: RuntimeException) {
            Log.w("MediaViewer", "Unable to read media items", error)
            Toast.makeText(this, "无法读取媒体信息，请重新打开", Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        val initialIndex = intent.getIntExtra(EXTRA_INITIAL_INDEX, 0)
        val chatId = intent.getStringExtra(EXTRA_CHAT_ID)
        val chatType = intent.getIntExtra(EXTRA_CHAT_TYPE, 0)
        if (items.isEmpty()) {
            finish()
            return
        }
        setContent {
            MurexideTheme {
                MediaViewerScreen(
                    initialItems = items,
                    initialIndex = initialIndex,
                    pagination = if (chatId != null && chatType in 1..3)
                        MediaViewerPagination(chatId, chatType) else null,
                    onClose = { finish() }
                )
            }
        }
    }

    companion object {
        const val EXTRA_ITEMS = "viewer_items"
        const val EXTRA_INITIAL_INDEX = "viewer_initial_index"
        const val EXTRA_CHAT_ID = "viewer_chat_id"
        const val EXTRA_CHAT_TYPE = "viewer_chat_type"
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MediaViewerScreen(
    initialItems: List<MediaViewerItem>,
    initialIndex: Int,
    pagination: MediaViewerPagination?,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isLowRam = remember {
        (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).isLowRamDevice
    }
    val items = remember { mutableStateListOf<MediaViewerItem>().apply { addAll(initialItems) } }
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, items.lastIndex),
        pageCount = { items.size }
    )
    var controlsVisible by remember { mutableStateOf(true) }
    val currentItem = items.getOrNull(pagerState.currentPage)
    val zoomStates = remember { mutableStateMapOf<Int, Boolean>() }
    val isZoomed = zoomStates[pagerState.currentPage] == true
    var loadingEarlier by remember { mutableStateOf(false) }
    var hasEarlier by remember { mutableStateOf(true) }
    var loadingLater by remember { mutableStateOf(false) }
    var hasLater by remember { mutableStateOf(true) }

    val qrCache = remember { mutableStateMapOf<String, List<QrScanResult>>() }
    val qrScanningUrls = remember { mutableStateMapOf<String, Boolean>() }
    var manualScanning by remember { mutableStateOf(false) }
    var activeQrResults by remember { mutableStateOf<List<QrScanResult>?>(null) }
    var longPressItem by remember { mutableStateOf<MediaViewerItem?>(null) }

    val currentQrResults = currentItem?.takeIf { it.kind == MediaViewerKind.IMAGE }?.let { qrCache[it.url] }.orEmpty()

    val triggerQrScan: (MediaViewerItem, Boolean) -> Unit = { target, openSheetWhenFound ->
        if (target.kind == MediaViewerKind.IMAGE) {
            val cached = qrCache[target.url]
            if (cached != null && cached.isNotEmpty()) {
                if (openSheetWhenFound) {
                    activeQrResults = cached
                }
            } else if (!manualScanning) {
                manualScanning = true
                scope.launch {
                    try {
                        val decoded = QrCodeDecoder.decodeFromUrl(context, target.url)
                        qrCache[target.url] = decoded
                        if (decoded.isNotEmpty()) {
                            if (openSheetWhenFound) {
                                activeQrResults = decoded
                            }
                        } else {
                            Toast.makeText(context, "未识别到二维码", Toast.LENGTH_SHORT).show()
                        }
                    } finally {
                        manualScanning = false
                    }
                }
            }
        }
    }

    LaunchedEffect(pagerState.currentPage, pagination, hasEarlier) {
        if (pagination == null || items.isEmpty() || loadingEarlier || !hasEarlier) return@LaunchedEffect
        if (pagerState.currentPage > 1) return@LaunchedEffect
        loadingEarlier = true
        try {
            val firstItem = items.firstOrNull()
            val token = AccountStorage.getInstance(context).getCurrentToken()
            if (firstItem == null || token == null) {
                hasEarlier = false
                return@LaunchedEffect
            }
            val knownIds = items.mapNotNullTo(mutableSetOf()) { it.messageId }
            val knownUrls = items.mapTo(mutableSetOf()) { it.url }
            val repo = MessageRepository()

            val anchorSeq = firstItem.sequence?.takeIf { it > 0L }
            var loadedByPicApi = false
            if (anchorSeq != null) {
                repo.getPictureMessagesAroundSeq(
                    token = token,
                    chatId = pagination.chatId,
                    chatType = pagination.chatType,
                    imageSeq = anchorSeq,
                    earlierQuantities = 20,
                    latestQuantities = 0
                ).onSuccess { picMsgs ->
                    loadedByPicApi = true
                    val earlierItems = picMsgs
                        .filter { !it.isRecalled && (it.msgSeq < anchorSeq || it.msgId !in knownIds) }
                        .sortedWith(compareBy<com.juhao.murexide.data.MessageItem> { it.msgSeq }.thenBy { it.timestamp })
                        .mapNotNull { msg ->
                            val imgUrl = msg.imageUrl?.takeIf { it.isNotBlank() }
                            val vidUrl = msg.videoUrl?.takeIf { it.isNotBlank() }
                            when {
                                imgUrl != null -> imageMediaItem(imgUrl, msg.msgId, msg.msgSeq)
                                vidUrl != null -> videoMediaItem(vidUrl, msg.msgId, msg.msgSeq)
                                else -> null
                            }
                        }
                        .filter { item ->
                            val idOk = item.messageId == null || item.messageId !in knownIds
                            idOk && item.url !in knownUrls
                        }
                    if (earlierItems.isEmpty()) {
                        hasEarlier = false
                    } else {
                        items.addAll(0, earlierItems)
                        pagerState.scrollToPage(pagerState.currentPage + earlierItems.size)
                        if (picMsgs.size < 20) hasEarlier = false
                    }
                }
            }

            if (!loadedByPicApi) {
                val anchorId = firstItem.messageId
                if (anchorId == null) {
                    hasEarlier = false
                    return@LaunchedEffect
                }
                repo.getMessageList(
                    token = token,
                    chatId = pagination.chatId,
                    chatType = pagination.chatType,
                    msgId = anchorId
                ).onSuccess { page ->
                    val mediaPage = buildEarlierChatMediaPage(
                        messages = page,
                        knownMessageIds = knownIds,
                        currentAnchorMessageId = anchorId,
                        pageSize = 20
                    )
                    val newItems = mediaPage.entries.map { entry ->
                        when (entry.kind) {
                            ChatMediaKind.IMAGE -> imageMediaItem(entry.url, entry.messageId, entry.sequence)
                            ChatMediaKind.VIDEO -> videoMediaItem(entry.url, entry.messageId, entry.sequence)
                        }
                    }.filter { it.url !in knownUrls }
                    if (newItems.isNotEmpty()) {
                        items.addAll(0, newItems)
                        pagerState.scrollToPage(pagerState.currentPage + newItems.size)
                    } else {
                        hasEarlier = false
                    }
                    if (!mediaPage.hasMoreMessages) hasEarlier = false
                }.onFailure { error ->
                    Log.w("MediaViewer", "load earlier failed", error)
                }
            }
        } finally {
            loadingEarlier = false
        }
    }

    LaunchedEffect(pagerState.currentPage, pagination, hasLater, items.size) {
        if (pagination == null || items.isEmpty() || loadingLater || !hasLater) return@LaunchedEffect
        if (pagerState.currentPage < items.lastIndex - 1) return@LaunchedEffect
        val lastItem = items.lastOrNull()
        val anchorSeq = lastItem?.sequence?.takeIf { it > 0L }
        if (anchorSeq == null) {
            hasLater = false
            return@LaunchedEffect
        }
        loadingLater = true
        try {
            val token = AccountStorage.getInstance(context).getCurrentToken()
            if (token == null) {
                hasLater = false
                return@LaunchedEffect
            }
            val knownIds = items.mapNotNullTo(mutableSetOf()) { it.messageId }
            val knownUrls = items.mapTo(mutableSetOf()) { it.url }
            MessageRepository().getPictureMessagesAroundSeq(
                token = token,
                chatId = pagination.chatId,
                chatType = pagination.chatType,
                imageSeq = anchorSeq,
                earlierQuantities = 0,
                latestQuantities = 20
            ).onSuccess { picMsgs ->
                val laterItems = picMsgs
                    .filter { !it.isRecalled && it.msgSeq > anchorSeq }
                    .sortedWith(compareBy<com.juhao.murexide.data.MessageItem> { it.msgSeq }.thenBy { it.timestamp })
                    .mapNotNull { msg ->
                        val imgUrl = msg.imageUrl?.takeIf { it.isNotBlank() }
                        val vidUrl = msg.videoUrl?.takeIf { it.isNotBlank() }
                        when {
                            imgUrl != null -> imageMediaItem(imgUrl, msg.msgId, msg.msgSeq)
                            vidUrl != null -> videoMediaItem(vidUrl, msg.msgId, msg.msgSeq)
                            else -> null
                        }
                    }
                    .filter { item ->
                        val idOk = item.messageId == null || item.messageId !in knownIds
                        idOk && item.url !in knownUrls
                    }
                if (laterItems.isEmpty()) {
                    hasLater = false
                } else {
                    items.addAll(laterItems)
                    if (picMsgs.size < 20) hasLater = false
                }
            }.onFailure {
                hasLater = false
            }
        } finally {
            loadingLater = false
        }
    }

    if (!isLowRam) {
        LaunchedEffect(pagerState.currentPage, items.size) {
            val start = (pagerState.currentPage - 1).coerceAtLeast(0)
            val end = (pagerState.currentPage + 1).coerceAtMost(items.lastIndex)
            for (i in start..end) {
                val item = items.getOrNull(i) ?: continue
                if (item.kind == MediaViewerKind.IMAGE && i != pagerState.currentPage) {
                    context.preloadImage(item.url)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !isZoomed,
            modifier = Modifier.fillMaxSize(),
            key = { page -> items.getOrNull(page)?.url ?: page.toString() }
        ) { page ->
            val item = items.getOrNull(page) ?: return@HorizontalPager
            when (item.kind) {
                MediaViewerKind.IMAGE -> ZoomableImagePage(
                    item = item,
                    onZoomChange = { zoomStates[page] = it },
                    onTap = { controlsVisible = !controlsVisible },
                    onLongPress = { longPressItem = item },
                    onBitmapDecoded = { bitmap ->
                        if (item.url !in qrCache && qrScanningUrls[item.url] != true) {
                            qrScanningUrls[item.url] = true
                            scope.launch {
                                try {
                                    qrCache[item.url] = QrCodeDecoder.decodeFromBitmap(bitmap)
                                } finally {
                                    qrScanningUrls.remove(item.url)
                                }
                            }
                        }
                    }
                )
                MediaViewerKind.VIDEO -> VideoPage(
                    item = item,
                    isCurrentPage = page == pagerState.currentPage,
                    onTap = { controlsVisible = !controlsVisible }
                )
            }
        }

        AnimatedVisibility(
            visible = controlsVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onClose) {
                    Icon(AppIcons.Close, contentDescription = "关闭", tint = Color.White)
                }
                Text(
                    text = "${pagerState.currentPage + 1} / ${items.size}",
                    color = Color.White,
                    style = MaterialTheme.typography.labelLarge
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (currentItem?.kind == MediaViewerKind.IMAGE) {
                        IconButton(
                            onClick = {
                                triggerQrScan(currentItem, true)
                            },
                            enabled = !manualScanning,
                            modifier = Modifier.testTag("media_viewer_qr_scan_button")
                        ) {
                            if (manualScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.White,
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Icon(
                                    AppIcons.QrCodeScanner,
                                    contentDescription = "识别二维码",
                                    tint = if (currentQrResults.isNotEmpty()) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        Color.White
                                    }
                                )
                            }
                        }
                    }
                    IconButton(onClick = {
                        currentItem?.let { item ->
                            scope.launch { downloadMedia(context, item) }
                        }
                    }) {
                        Icon(AppIcons.Download, contentDescription = "保存", tint = Color.White)
                    }
                    IconButton(onClick = {
                        currentItem?.let { item ->
                            scope.launch { shareMedia(context, item) }
                        }
                    }) {
                        Icon(AppIcons.Share, contentDescription = "分享", tint = Color.White)
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = currentItem?.kind == MediaViewerKind.IMAGE && currentQrResults.isNotEmpty(),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 24.dp)
        ) {
            val singleNavigable = currentQrResults.singleOrNull()?.navigableUrl
            FilledTonalButton(
                onClick = {
                    if (singleNavigable != null) {
                        BrowserLauncher.open(context, singleNavigable)
                    } else {
                        activeQrResults = currentQrResults
                    }
                },
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.testTag("media_viewer_qr_jump_pill")
            ) {
                Icon(
                    imageVector = AppIcons.QrCodeScanner,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = when {
                        singleNavigable != null -> "识别到二维码 · 点击跳转"
                        currentQrResults.size > 1 -> "识别到 ${currentQrResults.size} 个二维码 · 点击查看"
                        else -> "识别到二维码 · 点击查看"
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }

    longPressItem?.let { item ->
        ImageLongPressActionSheet(
            hasDetectedQr = qrCache[item.url]?.isNotEmpty() == true,
            onDismiss = { longPressItem = null },
            onScanQr = {
                longPressItem = null
                triggerQrScan(item, true)
            },
            onSave = {
                longPressItem = null
                scope.launch { downloadMedia(context, item) }
            },
            onShare = {
                longPressItem = null
                scope.launch { shareMedia(context, item) }
            },
            onCopyUrl = {
                longPressItem = null
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Media URL", item.url))
                Toast.makeText(context, "链接已复制", Toast.LENGTH_SHORT).show()
            }
        )
    }

    activeQrResults?.let { results ->
        QrCodeResultSheet(
            results = results,
            onDismiss = { activeQrResults = null },
            onOpenInApp = { url ->
                activeQrResults = null
                BrowserLauncher.open(context, url)
            },
            onOpenExternal = { url ->
                activeQrResults = null
                BrowserLauncher.openExternal(context, url)
            },
            onCopy = { text ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("QR Code", text))
                Toast.makeText(context, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ImageLongPressActionSheet(
    hasDetectedQr: Boolean,
    onDismiss: () -> Unit,
    onScanQr: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onCopyUrl: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp)
        ) {
            ListItem(
                onClick = onScanQr,
                leadingContent = { Icon(AppIcons.QrCodeScanner, contentDescription = null) },
                modifier = Modifier.testTag("media_viewer_sheet_scan_qr")
            ) {
                Text(if (hasDetectedQr) "查看识别到的二维码" else "识别图中二维码")
            }
            ListItem(
                onClick = onSave,
                leadingContent = { Icon(AppIcons.Download, contentDescription = null) }
            ) {
                Text("保存图片")
            }
            ListItem(
                onClick = onShare,
                leadingContent = { Icon(AppIcons.Share, contentDescription = null) }
            ) {
                Text("分享图片")
            }
            ListItem(
                onClick = onCopyUrl,
                leadingContent = { Icon(AppIcons.ContentCopy, contentDescription = null) }
            ) {
                Text("复制图片链接")
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QrCodeResultSheet(
    results: List<QrScanResult>,
    onDismiss: () -> Unit,
    onOpenInApp: (String) -> Unit,
    onOpenExternal: (String) -> Unit,
    onCopy: (String) -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = AppIcons.QrCodeScanner,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = if (results.size > 1) "识别到 ${results.size} 个二维码" else "二维码识别结果",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            results.forEachIndexed { index, qr ->
                if (index > 0) {
                    HorizontalDivider()
                }
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    SelectionContainer {
                        Text(
                            text = qr.rawText,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { onCopy(qr.rawText) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("复制")
                    }
                    val url = qr.navigableUrl
                    if (url != null) {
                        val isHttp = url.startsWith("http://", ignoreCase = true) ||
                            url.startsWith("https://", ignoreCase = true)
                        if (isHttp) {
                            OutlinedButton(
                                onClick = { onOpenExternal(url) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("浏览器")
                            }
                        }
                        Button(
                            onClick = { onOpenInApp(url) },
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("qr_result_jump_button_$index")
                        ) {
                            Icon(AppIcons.Link, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("立即跳转")
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ZoomableImagePage(
    item: MediaViewerItem,
    onZoomChange: (Boolean) -> Unit,
    onTap: () -> Unit,
    onLongPress: () -> Unit,
    onBitmapDecoded: (android.graphics.Bitmap) -> Unit = {}
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val screenWidthPx = with(density) { configuration.screenWidthDp.dp.roundToPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.roundToPx() }

    var scale by remember(item.url) { mutableFloatStateOf(1f) }
    var offsetX by remember(item.url) { mutableFloatStateOf(0f) }
    var offsetY by remember(item.url) { mutableFloatStateOf(0f) }
    var containerSize by remember(item.url) { mutableStateOf(Size.Zero) }
    var fittedSize by remember(item.url) { mutableStateOf(Size.Zero) }

    var stableTier by remember(item.url) { mutableIntStateOf(1) }
    LaunchedEffect(scale) {
        val targetTier = when {
            scale <= 1.3f -> 1
            scale <= 2.8f -> 2
            else -> 3
        }
        if (targetTier == stableTier) return@LaunchedEffect
        delay(300)
        stableTier = targetTier
    }

    val tierMultiplier = when (stableTier) {
        1 -> 1
        2 -> 3
        else -> 5
    }

    val requestWidth = (screenWidthPx * tierMultiplier).coerceAtLeast(1)
    val requestHeight = (screenHeightPx * tierMultiplier).coerceAtLeast(1)

    val imageRequest = remember(context, item.url, requestWidth, requestHeight) {
        item.url.toImageRequest(context, requestWidth, requestHeight)
    }

    val painter = rememberAsyncImagePainter(model = imageRequest)

    var lastBitmap by remember(item.url) {
        mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null)
    }
    LaunchedEffect(painter.state) {
        val state = painter.state
        if (state is AsyncImagePainter.State.Success) {
            val drawable = state.result.drawable
            val bitmap = when (drawable) {
                is android.graphics.drawable.BitmapDrawable -> drawable.bitmap
                else -> runCatching { drawable.toBitmap() }.getOrNull()
            }
            if (bitmap != null) {
                lastBitmap = bitmap.asImageBitmap()
                onBitmapDecoded(bitmap)
            }
        }
    }

    val intrinsicSize = painter.intrinsicSize
    val hasIntrinsic = intrinsicSize.width > 0f && intrinsicSize.height > 0f

    LaunchedEffect(hasIntrinsic, intrinsicSize, containerSize) {
        if (!hasIntrinsic || containerSize.width <= 0f || containerSize.height <= 0f) {
            fittedSize = containerSize
            return@LaunchedEffect
        }
        val imageAspect = intrinsicSize.width / intrinsicSize.height
        val containerAspect = containerSize.width / containerSize.height
        fittedSize = if (imageAspect > containerAspect) {
            Size(containerSize.width, containerSize.width / imageAspect)
        } else {
            Size(containerSize.height * imageAspect, containerSize.height)
        }
    }

    val transformState = rememberTransformableState { zoomChange, panChange, _ ->
        val newScale = (scale * zoomChange).coerceIn(1f, 5f)
        if (newScale <= 1f) {
            scale = 1f
            offsetX = 0f
            offsetY = 0f
            return@rememberTransformableState
        }
        val bounded = boundImageOffset(
            fittedSize = fittedSize,
            scale = newScale,
            desiredOffset = Offset(offsetX + panChange.x, offsetY + panChange.y)
        )
        scale = newScale
        offsetX = bounded.x
        offsetY = bounded.y
    }

    LaunchedEffect(scale) { onZoomChange(scale > 1.02f) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = Size(it.width.toFloat(), it.height.toFloat()) }
            .transformable(state = transformState, canPan = { scale > 1.02f })
            .pointerInput(item.url) {
                detectTapGestures(
                    onTap = { onTap() },
                    onLongPress = { onLongPress() },
                    onDoubleTap = { tapOffset ->
                        if (scale > 1f) {
                            scale = 1f
                            offsetX = 0f
                            offsetY = 0f
                        } else {
                            val targetScale = 2.5f
                            val cx = tapOffset.x - containerSize.width / 2f
                            val cy = tapOffset.y - containerSize.height / 2f
                            val bounded = boundImageOffset(
                                fittedSize = fittedSize,
                                scale = targetScale,
                                desiredOffset = Offset(
                                    -cx * (targetScale - 1f),
                                    -cy * (targetScale - 1f)
                                )
                            )
                            scale = targetScale
                            offsetX = bounded.x
                            offsetY = bounded.y
                        }
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        when (val state = painter.state) {
            is AsyncImagePainter.State.Loading -> {
                val fallback = lastBitmap
                if (fallback != null) {
                    Image(
                        bitmap = fallback,
                        contentDescription = null,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offsetX,
                                translationY = offsetY
                            ),
                        contentScale = ContentScale.Fit
                    )
                } else {
                    AppLoadingIndicator(color = Color.White)
                }
            }
            is AsyncImagePainter.State.Error -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "图片加载失败",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge
                    )
                    Text(
                        text = item.url,
                        color = Color.White.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 24.dp)
                    )
                }
            }
            else -> {
                Image(
                    painter = painter,
                    contentDescription = null,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale,
                            scaleY = scale,
                            translationX = offsetX,
                            translationY = offsetY
                        ),
                    contentScale = ContentScale.Fit
                )
            }
        }
    }
}

@Composable
private fun VideoPage(
    item: MediaViewerItem,
    isCurrentPage: Boolean,
    onTap: () -> Unit
) {
    val context = LocalContext.current
    var playbackPosition by remember(item.url) { mutableLongStateOf(0L) }
    val player = remember(item.url) {
        val httpDataSource = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
            .setDefaultRequestProperties(
                Collections.singletonMap("Referer", "http://myapp.jwznb.com")
            )
        val dataSource = DefaultDataSource.Factory(context, httpDataSource)
        val mediaSource = DefaultMediaSourceFactory(dataSource)
        ExoPlayer.Builder(context)
            .setMediaSourceFactory(mediaSource)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                setMediaItem(MediaItem.fromUri(item.url))
                prepare()
            }
    }

    DisposableEffect(player) {
        onDispose { player.release() }
    }

    LaunchedEffect(isCurrentPage) {
        if (isCurrentPage) {
            if (playbackPosition > 0L) player.seekTo(playbackPosition)
            player.play()
        } else {
            playbackPosition = player.currentPosition
            player.pause()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        contentAlignment = Alignment.Center
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    useController = true
                    controllerAutoShow = true
                    controllerShowTimeoutMs = 3_000
                    setShowBuffering(PlayerView.SHOW_BUFFERING_ALWAYS)
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    keepScreenOn = true
                    setShutterBackgroundColor(android.graphics.Color.BLACK)
                    setBackgroundColor(android.graphics.Color.BLACK)
                    this.player = player
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

private fun String.toImageRequest(
    context: Context,
    width: Int,
    height: Int
): ImageRequest =
    ImageRequest.Builder(context)
        .data(this)
        .size(width, height)
        .scale(Scale.FIT)
        .precision(Precision.INEXACT)
        .apply {
            if (contains("jwznb.com")) {
                setHeader("Referer", "https://myapp.jwznb.com")
                setHeader("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36")
            }
        }
        .crossfade(true)
        .build()

private fun Context.preloadImage(url: String) {
    if (url.isBlank()) return
    val configuration = resources.configuration
    val density = resources.displayMetrics.density
    val width = (configuration.screenWidthDp * density).toInt().coerceAtLeast(1)
    val height = (configuration.screenHeightDp * density).toInt().coerceAtLeast(1)
    coil.Coil.imageLoader(this).enqueue(url.toImageRequest(applicationContext, width, height))
}

private fun boundImageOffset(
    fittedSize: Size,
    scale: Float,
    desiredOffset: Offset
): Offset {
    val width = if (fittedSize.width > 0f) fittedSize.width else return Offset.Zero
    val height = if (fittedSize.height > 0f) fittedSize.height else return Offset.Zero
    val maxX = ((width * scale) - width) / 2f
    val maxY = ((height * scale) - height) / 2f
    return Offset(
        x = desiredOffset.x.coerceIn(-maxX, maxX),
        y = desiredOffset.y.coerceIn(-maxY, maxY)
    )
}

private suspend fun downloadMedia(context: Context, item: MediaViewerItem) {
    val isVideo = item.kind == MediaViewerKind.VIDEO
    withContext(Dispatchers.IO) {
        try {
            if (requiresLegacyWritePermission(context)) {
                val granted = suspendCoroutineResult<Boolean> { callback ->
                    val activity = context as? Activity
                    if (activity == null) {
                        callback(false)
                        return@suspendCoroutineResult
                    }
                    requestLegacyStoragePermission(activity) { callback(it) }
                }
                if (!granted) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(context, "需要存储权限才能保存", Toast.LENGTH_SHORT).show()
                    }
                    return@withContext
                }
            }
            val request = Request.Builder()
                .url(item.url)
                .apply {
                    if (item.url.contains("jwznb.com")) header("Referer", "https://myapp.jwznb.com")
                }
                .build()
            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val mimeType = response.body.contentType()?.toString()
                val ext = item.url.substringAfterLast('.', if (isVideo) "mp4" else "jpg").substringBefore('?')
                val cacheFile = File(context.cacheDir, "download_${System.currentTimeMillis()}.$ext")
                response.body.byteStream().use { input ->
                    cacheFile.outputStream().use { output -> input.copyTo(output) }
                }
                val savedPath = runCatching {
                    saveMediaFileToDownloads(
                        context = context,
                        sourceFile = cacheFile,
                        displayName = downloadedMediaFileName(
                            sourceFile = cacheFile,
                            isVideo = isVideo,
                            mimeType = mimeType
                        ),
                        mimeType = mimeType
                    )
                }.getOrNull()
                withContext(Dispatchers.Main) {
                    if (savedPath.isNullOrEmpty()) {
                        Toast.makeText(context, "保存失败", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "已保存", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "保存失败: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

private suspend fun shareMedia(context: Context, item: MediaViewerItem) {
    val isVideo = item.kind == MediaViewerKind.VIDEO
    withContext(Dispatchers.IO) {
        try {
            val request = Request.Builder()
                .url(item.url)
                .apply {
                    if (item.url.contains("jwznb.com")) header("Referer", "https://myapp.jwznb.com")
                }
                .build()
            NetworkClient.okHttpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                val ext = item.url.substringAfterLast('.', if (isVideo) "mp4" else "jpg").substringBefore('?')
                val file = File(context.cacheDir, "share_${System.currentTimeMillis()}.$ext")
                response.body.byteStream().use { input ->
                    file.outputStream().use { output -> input.copyTo(output) }
                }
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                withContext(Dispatchers.Main) {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = if (isVideo) "video/*" else "image/*"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "分享"))
                }
            }
        } catch (e: Exception) {
            withContext(Dispatchers.Main) {
                Toast.makeText(context, "分享失败: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }
}

private suspend fun <T> suspendCoroutineResult(block: (callback: (T) -> Unit) -> Unit): T =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        block { value -> if (cont.isActive) cont.resume(value) { _, _, _ -> } }
    }