package com.juhao.murexide.ui.chat.components

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon

import android.content.ClipData
import android.view.View
import android.widget.Toast
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.videoFrameMillis
import com.juhao.murexide.data.MessageButton
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.resolveLiveMessageInfo
import com.juhao.murexide.data.resolveStickerMessageUrl
import com.juhao.murexide.datastore.LoadingIndicatorStyle
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.theme.UiState
import com.juhao.murexide.ui.theme.usesDarkTheme
import com.juhao.murexide.ui.community.detail.PostDetailActivity

import com.juhao.murexide.repository.AudioTranscriptionState
import com.juhao.murexide.repository.SpeechTranscriptionRepository
import com.juhao.murexide.utils.*
import com.juhao.murexide.utils.splitfile.RickkobeSplitProtocol
import com.juhao.murexide.utils.splitfile.SplitFileTransfer

import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.core.graphics.toColorInt

private val WhiteThemeIncomingBubbleColor = Color(0xFFEEEEF0)
private val IMG_SRC_REGEX = Regex("""<img[^>]+src\s*=\s*["']([^"']+)["'][^>]*>""", RegexOption.IGNORE_CASE)
private val QUOTE_PREFIX_REGEX = Regex("^[^:：]+[:：]\\s*(.*)$")

private const val AVATAR_SIZE_DP = 36
private const val QUOTE_PREVIEW_SIZE_DP = 40
private const val IMAGE_MAX_LANDSCAPE_DP = 240
private const val IMAGE_MAX_PORTRAIT_DP = 160
private const val VIDEO_WIDTH_DP = 200
private const val STICKER_MAX_DP = 120

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MessageBubble(
    modifier: Modifier = Modifier,
    message: MessageItem,
    animateEnter: Boolean = false,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongPress: (MessageItem) -> Unit = {},
    onClickInSelectionMode: (MessageItem) -> Unit = {},
    onRecall: () -> Unit = {},
    onEdit: () -> Unit = {},
    onReply: () -> Unit = {},
    swipeToReplyEnabled: Boolean = false,
    onForward: () -> Unit = {},
    onRepeat: () -> Unit = {},
    onLiveClick: (MessageItem) -> Unit = {},
    onQuoteClick: ((MessageItem) -> Unit)? = null,
    isAdmin: Boolean = false,
    isLastFromSender: Boolean = true,
    isFirstFromSender: Boolean = true,
    drawAvatar: Boolean = true,
    showTags: Boolean = true,
    showMenu: Boolean = false,
    showMenuMsgId: String? = null,
    showMenuChanged: (String?) -> Unit = {},
    onImageClick: (MessageItem) -> Unit = {},
    onMarkdownImageClick: (String) -> Unit = {},
    onAvatarClick: () -> Unit = {},
    onAvatarLongClick: () -> Unit = {},
    bubbleCornerRadius: Float = 18f,
    bubbleOpacity: Float = 0.9f,
    showMyBubbleAvatarSetting: Boolean = true,
    downloadProgress: Float? = null,
    isDownloaded: Boolean = false,
    onDownloadClick: (MessageItem) -> Unit = {},
    onButtonClick: (MessageItem, MessageButton) -> Unit = { _, _ -> },
    onEditIconClick: (String) -> Unit = {},
    hideSenderInfo: Boolean = false,
    hideMyInfo: Boolean = false,
    hideImages: Boolean = false,
    anonymousNameProvider: ((String) -> String)? = null,
    roleLabel: String? = null,
    isHighlighted: Boolean = false,
    onCreateExpression: (String) -> Unit = {},
    avatarThemeEnabled: Boolean = false,
    senderRemarks: Map<String, String> = emptyMap()
) {
    val blockedUserIds by UiState.blockedUserIds
    if (message.senderId.isNotBlank() && message.senderId in blockedUserIds) {
        Box(modifier = modifier.fillMaxWidth()) {
            TipContent(content = "被拒收的消息")
        }
        return
    }

    var showDetails by remember(message.msgId) { mutableStateOf(false) }
    val clipboardManager = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val swipeReplyThresholdPx = with(LocalDensity.current) { 72.dp.toPx() }
    val currentOnReply = rememberUpdatedState(onReply)
    var swipeOffsetPx by remember(message.msgId) { mutableFloatStateOf(0f) }
    var swipeReturnJob by remember(message.msgId) { mutableStateOf<Job?>(null) }
    val swipeIconProgress = (-swipeOffsetPx / swipeReplyThresholdPx).coerceIn(0f, 1f)

    DisposableEffect(message.msgId) {
        onDispose { swipeReturnJob?.cancel() }
    }

    fun returnSwipe(confirmed: Boolean) {
        swipeReturnJob?.cancel()
        swipeReturnJob = scope.launch {
            if (confirmed) delay(60L)
            animate(
                initialValue = swipeOffsetPx,
                targetValue = 0f,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium
                )
            ) { value, _ -> swipeOffsetPx = value }
        }
    }

    val isMine = if (hideMyInfo) false else message.isMine

    val enterProgress = remember(message.msgId) {
        Animatable(if (animateEnter) 0f else 1f)
    }
    LaunchedEffect(message.msgId) {
        if (enterProgress.value < 1f) {
            enterProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 220,
                    easing = FastOutSlowInEasing
                )
            )
        }
    }
    val enterSlidePx = with(LocalDensity.current) { 10.dp.toPx() }

    val themeColor by UiState.themeColor
    val themeMode by UiState.themeMode
    val isSystemDark = isSystemInDarkTheme()
    val isWhiteLightTheme = themeColor == "WHITE" && !usesDarkTheme(themeMode, isSystemDark)
    val isWhiteDarkTheme = themeColor == "WHITE" && themeMode != "oled" && usesDarkTheme(themeMode, isSystemDark)

    val incomingBubbleColor = when {
        isWhiteLightTheme -> WhiteThemeIncomingBubbleColor
        isWhiteDarkTheme -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp).copy(alpha = bubbleOpacity)
    }
    val incomingAttachmentBackgroundColor = when {
        isWhiteLightTheme -> WhiteThemeIncomingBubbleColor
        isWhiteDarkTheme -> MaterialTheme.colorScheme.surfaceContainerHigh
        else -> MaterialTheme.colorScheme.surfaceColorAtElevation(8.dp)
    }

    val context = LocalContext.current
    val layoutDirection = LocalConfiguration.current.layoutDirection
    val defaultLayoutDirection = remember(layoutDirection) {
        if (layoutDirection == View.LAYOUT_DIRECTION_RTL) LayoutDirection.Rtl else LayoutDirection.Ltr
    }

    val timestampDisplay = remember(message.timestamp) { formatTimestamp(message.timestamp) }

    val targetAlpha = when {
        showMenuMsgId != null && !showMenu -> 0.5f
        message.isRecalled -> 0.6f
        else -> 1f
    }

    val animatedAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(durationMillis = 300),
        label = "message_alpha"
    )

    val highlightColor by animateColorAsState(
        targetValue = when {
            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
            isHighlighted -> MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
            else -> Color.Transparent
        },
        animationSpec = tween(durationMillis = 250),
        label = "message_highlight"
    )

    if (showDetails) {
        MessageDetailsBottomSheet(
            message = message,
            onDismiss = { showDetails = false }
        ) {
            MessageBubble(
                message = message,
                isSelectionMode = true,
                bubbleCornerRadius = bubbleCornerRadius,
                bubbleOpacity = bubbleOpacity,
                showMyBubbleAvatarSetting = showMyBubbleAvatarSetting,
                showTags = showTags,
                downloadProgress = downloadProgress,
                isDownloaded = isDownloaded,
                hideSenderInfo = hideSenderInfo,
                hideMyInfo = hideMyInfo,
                hideImages = hideImages,
                anonymousNameProvider = anonymousNameProvider,
                roleLabel = roleLabel,
                avatarThemeEnabled = avatarThemeEnabled,
                senderRemarks = senderRemarks
            )
        }
    }

    val bubbleLayoutDirection = if (isMine) defaultLayoutDirection.opposite() else defaultLayoutDirection

    CompositionLocalProvider(LocalLayoutDirection provides bubbleLayoutDirection) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val progress = enterProgress.value
                    alpha = progress
                    translationY = (1f - progress) * enterSlidePx
                }
                .alpha(animatedAlpha),
            contentAlignment = Alignment.CenterEnd
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .absoluteOffset { IntOffset(swipeOffsetPx.roundToInt(), 0) }
                    .background(highlightColor, shape = RoundedCornerShape(12.dp))
                    .pointerInput(
                        message.msgId,
                        swipeToReplyEnabled,
                        isSelectionMode,
                        message.isRecalled,
                        message.contentType,
                        swipeReplyThresholdPx
                    ) {
                        if (swipeToReplyEnabled && !isSelectionMode && !message.isRecalled &&
                            message.contentType != MessageItem.CONTENT_TYPE_TIP
                        ) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val touchSlop = viewConfiguration.touchSlop
                                var started = false
                                var totalDx = 0f
                                var totalDy = 0f
                                while (true) {
                                    val event = awaitPointerEvent()
                                    val change = event.changes.firstOrNull { it.id == down.id }
                                        ?: break
                                    if (!change.pressed && change.previousPressed) break
                                    if (!started && change.isConsumed) break
                                    val delta = change.positionChange()
                                    totalDx += delta.x
                                    totalDy += delta.y
                                    val horizontal = abs(totalDx)
                                    val vertical = abs(totalDy)
                                    if (!started) {
                                        if (horizontal > touchSlop && horizontal > vertical * 1.6f) {
                                            started = true
                                            swipeReturnJob?.cancel()
                                        } else if (vertical > touchSlop) {
                                            // 更像是在上下滚动，交给列表处理
                                            break
                                        }
                                    }
                                    if (started && (delta.x != 0f || delta.y != 0f)) {
                                        swipeOffsetPx = (swipeOffsetPx + delta.x)
                                            .coerceIn(-swipeReplyThresholdPx * 1.35f, 0f)
                                        change.consume()
                                    }
                                }
                                if (started) {
                                    val shouldReply = swipeOffsetPx <= -swipeReplyThresholdPx
                                    returnSwipe(confirmed = shouldReply)
                                    if (shouldReply) {
                                        currentOnReply.value()
                                    }
                                }
                            }
                        }
                    }
                    .combinedClickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (isSelectionMode) {
                                onClickInSelectionMode(message)
                            } else if (!message.isRecalled && message.isLiveMessage) {
                                onLiveClick(message)
                            } else if (!message.isRecalled && message.contentType != MessageItem.CONTENT_TYPE_TIP) {
                                showMenuChanged(message.msgId)
                            }
                        },
                        onLongClick = {
                            if (!isSelectionMode) onLongPress(message)
                        }
                    )
            ) {
                if (message.contentType == MessageItem.CONTENT_TYPE_TIP) {
                    TipContent(content = message.content)
                } else {
                    MessageBubbleBody(
                        message = message,
                        isMine = isMine,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        onLongPress = onLongPress,
                        onClickInSelectionMode = onClickInSelectionMode,
                        onRecall = onRecall,
                        onEdit = onEdit,
                        onReply = onReply,
                        onForward = onForward,
                        onRepeat = onRepeat,
                        onDetails = { showDetails = true },
                        onQuoteClick = onQuoteClick,
                        isAdmin = isAdmin,
                        isLastFromSender = isLastFromSender,
                        isFirstFromSender = isFirstFromSender,
                        drawAvatar = drawAvatar,
                        showMyBubbleAvatarSetting = showMyBubbleAvatarSetting,
                        showTags = showTags,
                        showMenu = showMenu,
                        showMenuChanged = showMenuChanged,
                        onImageClick = onImageClick,
                        onMarkdownImageClick = onMarkdownImageClick,
                        onAvatarClick = onAvatarClick,
                        onAvatarLongClick = onAvatarLongClick,
                        bubbleCornerRadius = bubbleCornerRadius,
                        bubbleOpacity = bubbleOpacity,
                        downloadProgress = downloadProgress,
                        isDownloaded = isDownloaded,
                        onDownloadClick = onDownloadClick,
                        onButtonClick = onButtonClick,
                        onEditIconClick = onEditIconClick,
                        hideSenderInfo = hideSenderInfo,
                        hideImages = hideImages,
                        anonymousNameProvider = anonymousNameProvider,
                        roleLabel = roleLabel,
                        incomingBubbleColor = incomingBubbleColor,
                        incomingAttachmentBackgroundColor = incomingAttachmentBackgroundColor,
                        defaultLayoutDirection = defaultLayoutDirection,
                        layoutDirection = layoutDirection,
                        timestampDisplay = timestampDisplay,
                        clipboardManager = clipboardManager,
                        scope = scope,
                        context = context,
                        onCreateExpression = onCreateExpression,
                        avatarThemeEnabled = avatarThemeEnabled,
                        isDay = !usesDarkTheme(themeMode, isSystemDark),
                        senderRemarks = senderRemarks
                    )
                }
            }

            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .size(36.dp)
                    .graphicsLayer {
                        alpha = swipeIconProgress
                        scaleX = 0.75f + swipeIconProgress * 0.25f
                        scaleY = 0.75f + swipeIconProgress * 0.25f
                    }
                    .background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.FormatQuote,
                    contentDescription = "引用",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun TipContent(content: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Text(
                text = content,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MessageBubbleBody(
    message: MessageItem,
    isMine: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onLongPress: (MessageItem) -> Unit,
    onClickInSelectionMode: (MessageItem) -> Unit,
    onRecall: () -> Unit,
    onEdit: () -> Unit,
    onReply: () -> Unit,
    onForward: () -> Unit,
    onRepeat: () -> Unit,
    onDetails: () -> Unit,
    onQuoteClick: ((MessageItem) -> Unit)?,
    isAdmin: Boolean,
    isLastFromSender: Boolean,
    isFirstFromSender: Boolean,
    drawAvatar: Boolean = true,
    showMyBubbleAvatarSetting: Boolean = true,
    showTags: Boolean,
    showMenu: Boolean,
    showMenuChanged: (String?) -> Unit,
    onImageClick: (MessageItem) -> Unit,
    onMarkdownImageClick: (String) -> Unit,
    onAvatarClick: () -> Unit,
    onAvatarLongClick: () -> Unit,
    bubbleCornerRadius: Float,
    bubbleOpacity: Float,
    downloadProgress: Float?,
    isDownloaded: Boolean,
    onDownloadClick: (MessageItem) -> Unit,
    onButtonClick: (MessageItem, MessageButton) -> Unit,
    onEditIconClick: (String) -> Unit,
    hideSenderInfo: Boolean,
    hideImages: Boolean,
    anonymousNameProvider: ((String) -> String)?,
    roleLabel: String?,
    incomingBubbleColor: Color,
    incomingAttachmentBackgroundColor: Color,
    defaultLayoutDirection: LayoutDirection,
    layoutDirection: Int,
    timestampDisplay: String,
    clipboardManager: androidx.compose.ui.platform.Clipboard,
    scope: kotlinx.coroutines.CoroutineScope,
    context: android.content.Context,
    onCreateExpression: (String) -> Unit = {},
    avatarThemeEnabled: Boolean = false,
    isDay: Boolean = false,
    senderRemarks: Map<String, String> = emptyMap()
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 8.dp,
                end = 8.dp,
                top = if (!isLastFromSender) 0.dp else 2.dp,
                bottom = if (!isFirstFromSender) 0.dp else 2.dp
            ),
        verticalAlignment = Alignment.Bottom
    ) {
        val hideMyAvatar = isMine && !showMyBubbleAvatarSetting

        if (!hideMyAvatar) {
            if (drawAvatar) {
                if (hideSenderInfo) {
                    PlaceholderAvatar()
                } else {
                    Avatar(
                        url = message.senderAvatar,
                        modifier = Modifier.combinedClickable(
                            onClick = { onAvatarClick() },
                            onLongClick = { onAvatarLongClick() }
                        ),
                        size = AVATAR_SIZE_DP.dp
                    )
                }
            } else {
                Spacer(modifier = Modifier.width(AVATAR_SIZE_DP.dp))
            }
        }

        val splitManifest = remember(message.contentType, message.content) {
            if (message.contentType == MessageItem.CONTENT_TYPE_TEXT) {
                RickkobeSplitProtocol.parse(message.content)?.manifest
            } else null
        }
        val isFileContent = message.contentType == MessageItem.CONTENT_TYPE_FILE || splitManifest != null

        val hideCard = (message.contentType == MessageItem.CONTENT_TYPE_IMAGE
            || message.contentType == MessageItem.CONTENT_TYPE_STICKER
            || message.contentType == MessageItem.CONTENT_TYPE_VIDEO
            || isFileContent)
            && !message.isRecalled

        val hasQuote = message.quoteMsgText != null

        AvatarBubbleTheme(
            avatarUrl = message.senderAvatar,
            enabled = avatarThemeEnabled && !hideSenderInfo,
            isDay = isDay
        ) {
            Box(modifier = Modifier.weight(1f, fill = false)) {
                val cardColor = if (isMine)
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = bubbleOpacity)
                else
                    incomingBubbleColor

                val cardShape = RoundedCornerShape(
                    topStart = if (!isLastFromSender) (bubbleCornerRadius / 4).dp else bubbleCornerRadius.dp,
                    topEnd = bubbleCornerRadius.dp,
                    bottomStart = if (isFirstFromSender && (hideCard && !isFileContent))
                        bubbleCornerRadius.dp
                    else if (isFirstFromSender)
                        0.dp
                    else
                        (bubbleCornerRadius / 4).dp,
                    bottomEnd = bubbleCornerRadius.dp
                )

                Row(verticalAlignment = Alignment.Bottom) {
                    if (isFirstFromSender && (!hideCard || isFileContent)) {
                        Spacer(Modifier.size(4.dp))
                        QuarterCircleCorner(
                            color = cardColor,
                            isMine = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) !isMine else isMine,
                            defaultLayoutDirection = defaultLayoutDirection
                        )
                    } else {
                        Spacer(Modifier.size(12.dp))
                    }

                    Card(
                        shape = cardShape,
                        colors = CardDefaults.cardColors(containerColor = cardColor),
                        modifier = Modifier.weight(1f, fill = false)
                    ) {
                        CompositionLocalProvider(LocalLayoutDirection provides defaultLayoutDirection) {
                            Box {
                                Column(modifier = Modifier.padding(if (hideCard) 0.dp else 8.dp)) {
                                    val displayName = if (hideSenderInfo && anonymousNameProvider != null) {
                                        anonymousNameProvider(message.senderId)
                                    } else {
                                        senderRemarks[message.senderId]
                                            ?: senderRemarks[message.senderName]
                                            ?: message.senderName
                                    }
    
                                    if (!hideCard && !isMine && isLastFromSender) {
                                        SenderHeader(
                                            displayName = displayName,
                                            roleLabel = roleLabel,
                                            message = message,
                                            showTags = showTags,
                                            hideSenderInfo = hideSenderInfo
                                        )
                                    }
    
                                    message.cmdName?.let {
                                        Text(
                                            text = "/$it",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
                                        )
                                    }
    
                                    if (hasQuote && !hideCard) {
                                        QuoteCard(
                                            message = message,
                                            hideSenderInfo = hideSenderInfo,
                                            hideImages = hideImages,
                                            onQuoteClick = onQuoteClick,
                                            senderRemarks = senderRemarks
                                        )
                                    }
    
                                    CompositionLocalProvider(LocalLayoutDirection provides defaultLayoutDirection) {
                                        MessageMenu(
                                            message = message,
                                            showMenu = showMenu,
                                            showMenuChanged = showMenuChanged,
                                            isMine = isMine,
                                            isAdmin = isAdmin,
                                            onRecall = onRecall,
                                            onEdit = onEdit,
                                            onReply = onReply,
                                            onForward = onForward,
                                            onRepeat = onRepeat,
                                            onDetails = onDetails,
                                            onEditIconClick = onEditIconClick,
                                            clipboardManager = clipboardManager,
                                            scope = scope,
                                            context = context,
                                            onCreateExpression = onCreateExpression
                                        )
    
                                        MessageContentRouter(
                                            message = message,
                                            isMine = isMine,
                                            isSelected = isSelected,
                                            isSelectionMode = isSelectionMode,
                                            onLongPress = onLongPress,
                                            onImageClick = onImageClick,
                                            onMarkdownImageClick = onMarkdownImageClick,
                                            onDownloadClick = onDownloadClick,
                                            downloadProgress = downloadProgress,
                                            isDownloaded = isDownloaded,
                                            hideImages = hideImages,
                                            timestampDisplay = timestampDisplay,
                                            incomingAttachmentBackgroundColor = incomingAttachmentBackgroundColor,
                                            context = context,
                                            bubbleCornerRadius = bubbleCornerRadius,
                                            bubbleOpacity = bubbleOpacity,
                                            incomingBubbleColor = incomingBubbleColor,
                                            onA2uiAction = { button -> onButtonClick(message, button) },
                                            onSelectionClick = { onClickInSelectionMode(message) }
                                        )
    
                                        if (!message.isRecalled && message.buttons.isNotEmpty()) {
                                            MessageButtons(
                                                buttons = message.buttons,
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(
                                                        top = if (hideCard) 4.dp else 6.dp,
                                                        start = if (hideCard) 8.dp else 0.dp,
                                                        end = if (hideCard) 8.dp else 0.dp,
                                                        bottom = if (hideCard) 4.dp else 0.dp
                                                    ),
                                                onButtonClick = { button -> onButtonClick(message, button) }
                                            )
                                        }
                                    }
                                }

                                MessageFooter(
                                    timestampDisplay = timestampDisplay,
                                    isEdited = message.isEdited,
                                    isRecalled = message.isRecalled,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp)
                                        .then(
                                            if (hideCard) Modifier.background(cardColor.copy(alpha = 0.6f), RoundedCornerShape(24.dp)) else Modifier
                                        )
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    if (hideCard && hasQuote) {
                        Spacer(modifier = Modifier.width(8.dp))
                        QuoteCard(
                            message = message,
                            hideSenderInfo = hideSenderInfo,
                            hideImages = hideImages,
                            onQuoteClick = onQuoteClick,
                            modifier = Modifier.weight(1f, fill = false),
                            senderRemarks = senderRemarks
                        )
                    }
                }
            }
        }
        Spacer(modifier = Modifier.width(32.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SenderHeader(
    displayName: String,
    roleLabel: String?,
    message: MessageItem,
    showTags: Boolean,
    hideSenderInfo: Boolean
) {
    FlowRow(
        modifier = Modifier.padding(bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        itemVerticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = displayName,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold
        )

        if (roleLabel != null) {
            val roleColor = if (roleLabel == "群主") Color(0xFFE6A23C) else MaterialTheme.colorScheme.tertiary
            TagChip(
                text = roleLabel,
                containerColor = roleColor.copy(alpha = 0.2f),
                contentColor = roleColor,
                type = 0
            )
        }

        if (message.senderType == 3) {
            TagChip(
                text = "机器人",
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                contentColor = MaterialTheme.colorScheme.primary,
                type = 1
            )
        }

        if (showTags && !hideSenderInfo && message.tags.isNotEmpty()) {
            message.tags.forEach { tag ->
                val color = tag.color.toColorOrNull() ?: return@forEach
                TagChip(
                    text = tag.text,
                    containerColor = color.copy(alpha = 0.2f),
                    contentColor = lerp(color, MaterialTheme.colorScheme.onSurface, 0.5f)
                )
            }
        }
    }
}

@Composable
private fun PlaceholderAvatar() {
    Surface(
        modifier = Modifier.size(AVATAR_SIZE_DP.dp),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(AppIcons.Person, contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun MessageMenu(
    message: MessageItem,
    showMenu: Boolean,
    showMenuChanged: (String?) -> Unit,
    isMine: Boolean,
    isAdmin: Boolean,
    onRecall: () -> Unit,
    onEdit: () -> Unit,
    onReply: () -> Unit,
    onForward: () -> Unit,
    onRepeat: () -> Unit,
    onDetails: () -> Unit,
    onEditIconClick: (String) -> Unit,
    clipboardManager: androidx.compose.ui.platform.Clipboard,
    scope: kotlinx.coroutines.CoroutineScope,
    context: android.content.Context,
    onCreateExpression: (String) -> Unit = {}
) {
    var showSelectTextDialog by remember(message.msgId) { mutableStateOf(false) }
    var subMenu by remember(message.msgId) { mutableStateOf<String?>(null) }

    if (showSelectTextDialog) {
        SelectTextDialog(
            text = message.content,
            onDismiss = { showSelectTextDialog = false }
        )
    }

    Box {
        DropdownMenu(
            expanded = showMenu && subMenu == null,
            onDismissRequest = { showMenuChanged(null) },
            shape = MenuDefaults.standaloneGroupShape,
            modifier = Modifier.widthIn(min = 224.dp, max = 280.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = {
                        showMenuChanged(null)
                        onReply()
                    }
                ) {
                    Icon(AppIcons.FormatQuote, contentDescription = "引用", modifier = Modifier.size(20.dp))
                }
                if (isMine && message.content.isNotBlank()) {
                    IconButton(
                        onClick = {
                            showMenuChanged(null)
                            onEdit()
                        }
                    ) {
                        Icon(AppIcons.Edit, contentDescription = "编辑", modifier = Modifier.size(20.dp))
                    }
                }
                if (isMine || isAdmin) {
                    IconButton(
                        onClick = {
                            showMenuChanged(null)
                            onRecall()
                        }
                    ) {
                        AutoMirroredIcon(AppIcons.Undo, contentDescription = "撤回", modifier = Modifier.size(20.dp))
                    }
                }
            }
            HorizontalDivider()
            if (message.contentType == MessageItem.CONTENT_TYPE_AUDIO && !message.audioUrl.isNullOrBlank()) {
                DropdownMenuItem(
                    text = { Text("转文字") },
                    onClick = {
                        showMenuChanged(null)
                        SpeechTranscriptionRepository.transcribeMessage(context, message)
                    },
                    leadingIcon = {
                        Icon(AppIcons.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("转发") },
                onClick = {
                    showMenuChanged(null)
                    onForward()
                },
                leadingIcon = {
                    AutoMirroredIcon(AppIcons.Redo, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            )
            val imageUrl = message.imageUrl
            if (imageUrl != null && imageUrl.isNotBlank()) {
                DropdownMenuItem(
                    text = { Text("收藏") },
                    onClick = {
                        showMenuChanged(null)
                        onCreateExpression(imageUrl)
                    },
                    leadingIcon = {
                        Icon(AppIcons.Favorite, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                )
            }
            if (message.content.isNotBlank()) {
                DropdownMenuItem(
                    text = { Text("复制") },
                    trailingIcon = {
                        Icon(AppIcons.KeyboardArrowRight, contentDescription = "展开子菜单", modifier = Modifier.size(18.dp))
                    },
                    onClick = { subMenu = "copy" },
                    leadingIcon = {
                        Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                )
            }
            DropdownMenuItem(
                text = { Text("更多") },
                trailingIcon = {
                    Icon(AppIcons.KeyboardArrowRight, contentDescription = "展开子菜单", modifier = Modifier.size(18.dp))
                },
                onClick = { subMenu = "more" },
                leadingIcon = {
                    Icon(AppIcons.MoreHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            )
        }

        DropdownMenu(
            expanded = showMenu && subMenu != null,
            onDismissRequest = { subMenu = null },
            shape = MenuDefaults.standaloneGroupShape
        ) {
            DropdownMenuItem(
                text = {
                    Text(
                        if (subMenu == "copy") "复制" else "更多",
                        style = MaterialTheme.typography.titleSmall
                    )
                },
                leadingIcon = {
                    AutoMirroredIcon(
                        AppIcons.ArrowBack,
                        contentDescription = "返回上一级",
                        modifier = Modifier.size(18.dp)
                    )
                },
                onClick = { subMenu = null }
            )
            HorizontalDivider()
            when (subMenu) {
                "copy" -> {
                    DropdownMenuItem(
                        text = { Text("复制全部") },
                        onClick = {
                            subMenu = null
                            showMenuChanged(null)
                            scope.launch {
                                clipboardManager.setClipEntry(ClipEntry(ClipData.newPlainText("msg", message.content)))
                            }
                            Toast.makeText(context, "复制成功", Toast.LENGTH_SHORT).show()
                        },
                        leadingIcon = {
                            Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("选择复制") },
                        onClick = {
                            subMenu = null
                            showMenuChanged(null)
                            showSelectTextDialog = true
                        },
                        leadingIcon = {
                            Icon(AppIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    )
                }
                "more" -> {
                    DropdownMenuItem(
                        text = { Text("+1") },
                        onClick = {
                            subMenu = null
                            showMenuChanged(null)
                            onRepeat()
                        },
                        leadingIcon = {
                            Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    )
                    if (message.isEdited) {
                        DropdownMenuItem(
                            text = { Text("编辑历史") },
                            onClick = {
                                subMenu = null
                                showMenuChanged(null)
                                onEditIconClick(message.msgId)
                            },
                            leadingIcon = {
                                Icon(AppIcons.History, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("消息详情") },
                        onClick = {
                            subMenu = null
                            showMenuChanged(null)
                            onDetails()
                        },
                        leadingIcon = {
                            Icon(AppIcons.Info, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun MessageContentRouter(
    message: MessageItem,
    isMine: Boolean,
    isSelected: Boolean,
    isSelectionMode: Boolean,
    onLongPress: (MessageItem) -> Unit,
    onImageClick: (MessageItem) -> Unit,
    onMarkdownImageClick: (String) -> Unit,
    onDownloadClick: (MessageItem) -> Unit,
    downloadProgress: Float?,
    isDownloaded: Boolean,
    hideImages: Boolean,
    timestampDisplay: String,
    incomingAttachmentBackgroundColor: Color,
    context: android.content.Context,
    bubbleCornerRadius: Float,
    bubbleOpacity: Float,
    incomingBubbleColor: Color,
    onA2uiAction: (MessageButton) -> Unit,
    onSelectionClick: () -> Unit
) {
    val reserve = remember(timestampDisplay, message.isEdited, message.isRecalled) {
        val timeCharCount = timestampDisplay.length + if (message.isEdited && !message.isRecalled) 4 else 0
        val count = (timeCharCount * 2).coerceAtLeast(6)
        "\u202F".repeat(count)
    }

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val timeTextStyle = remember { TextStyle(fontSize = 10.sp, lineHeight = 16.sp) }
    val textReserveWidthPx = remember(timestampDisplay, message.isEdited, message.isRecalled, density) {
        val timeText = timestampDisplay + if (message.isEdited && !message.isRecalled) " 已编辑" else ""
        textMeasurer.measure(
            text = AnnotatedString(timeText),
            style = timeTextStyle
        ).size.width + with(density) { 16.dp.roundToPx() }
    }
    
    if (message.isRecalled) {
        Text(
            text = message.getRecallDisplayContent() + reserve,
            style = MaterialTheme.typography.bodySmall.copy(
                color = MaterialTheme.colorScheme.onSurface
            )
        )
        return
    }

    when (message.contentType) {
        MessageItem.CONTENT_TYPE_TEXT -> {
            val split = remember(message.content) {
                RickkobeSplitProtocol.parse(message.content)
            }
            if (split != null) {
                FileContent(
                    message = message,
                    onLongPress = onLongPress,
                    onDownloadClick = onDownloadClick,
                    downloadProgress = downloadProgress,
                    isDownloaded = isDownloaded
                )
            } else {
                MessageText(
                    text = message.content,
                    bodyStyle = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurface),
                    trailingReserveWidthPx = textReserveWidthPx
                )
            }
        }

        MessageItem.CONTENT_TYPE_MARKDOWN -> MarkdownContent(
            text = message.content + reserve,
            isSelected = isSelected,
            onMarkdownImageClick = onMarkdownImageClick
        )

        MessageItem.CONTENT_TYPE_HTML -> HtmlContent(
            text = message.content + reserve,
            isMine = isMine,
            incomingAttachmentBackgroundColor = incomingAttachmentBackgroundColor,
            context = context
        )

        MessageItem.CONTENT_TYPE_AUDIO -> AudioContent(
            message = message,
            isMine = isMine,
            isSelectionMode = isSelectionMode,
            incomingAttachmentBackgroundColor = incomingAttachmentBackgroundColor,
            context = context
        )

        MessageItem.CONTENT_TYPE_IMAGE,
        MessageItem.CONTENT_TYPE_STICKER,
        MessageItem.CONTENT_TYPE_VIDEO -> MediaContent(
            message = message,
            isSelectionMode = isSelectionMode,
            onLongPress = onLongPress,
            onImageClick = onImageClick,
            hideImages = hideImages,
            incomingAttachmentBackgroundColor = incomingAttachmentBackgroundColor,
            context = context
        )

        MessageItem.CONTENT_TYPE_FILE -> FileContent(
            message = message,
            onLongPress = onLongPress,
            onDownloadClick = onDownloadClick,
            downloadProgress = downloadProgress,
            isDownloaded = isDownloaded
        )

        MessageItem.CONTENT_TYPE_POST -> PostContent(message = message)

        MessageItem.CONTENT_TYPE_LIVE_VIDEO,
        MessageItem.CONTENT_TYPE_LIVE_AUDIO -> LiveContent(message = message, isMine = isMine)

        MessageItem.CONTENT_TYPE_A2UI -> A2uiContent(
            content = message.content,
            hideImages = hideImages,
            isSelectionMode = isSelectionMode,
            onSelectionClick = onSelectionClick,
            onButtonClick = onA2uiAction
        )

        else -> UnsupportedContent(contentType = message.contentType)
    }
}

@Composable
private fun MarkdownContent(
    text: String,
    isSelected: Boolean,
    onMarkdownImageClick: (String) -> Unit
) {
    MarkdownText(
        markdown = text,
        enableTextSelection = isSelected,
        onImageClick = onMarkdownImageClick
    )
}

@Composable
private fun HtmlContent(
    text: String,
    isMine: Boolean,
    incomingAttachmentBackgroundColor: Color,
    context: android.content.Context
) {
    LiteHtmlContent(
        htmlContent = text,
        modifier = Modifier.fillMaxWidth(),
        onImageClick = { imageUrl ->
            val allImages = extractImageUrls(text)
            showMediaViewer(
                context = context,
                items = allImages.map { imageMediaItem(it) },
                initialIndex = allImages.indexOf(imageUrl).coerceAtLeast(0)
            )
        },
        backgroundColor = if (isMine)
            MaterialTheme.colorScheme.primaryContainer
        else
            incomingAttachmentBackgroundColor
    )
}

@Composable
private fun AudioContent(
    message: MessageItem,
    isMine: Boolean,
    isSelectionMode: Boolean,
    incomingAttachmentBackgroundColor: Color,
    context: android.content.Context
) {
    val audioUrl = message.audioUrl
    val audioDuration = message.audioTime?.coerceAtLeast(0) ?: 0
    val isPlaying by remember(message.msgId) {
        AudioPlaybackManager.state
            .map { it.messageId == message.msgId && it.isPlaying }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = false)
    val transcriptionState by remember(message.msgId) {
        SpeechTranscriptionRepository.states
            .map { it[message.msgId] }
            .distinctUntilChanged()
    }.collectAsStateWithLifecycle(initialValue = null)
    val clipboardManager = LocalClipboard.current
    val scope = rememberCoroutineScope()

    val durationText = formatAudioDuration(audioDuration)
    val audioWidth = (120 + audioDuration * 4).coerceIn(120, 240).dp

    Column(
        modifier = Modifier.animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Surface(
            modifier = Modifier
                .width(audioWidth)
                .height(48.dp)
                .clip(RoundedCornerShape(16.dp))
                .clickable(enabled = !isSelectionMode && !message.isRecalled && audioUrl != null) {
                    audioUrl?.let {
                        AudioPlaybackManager.toggle(context = context, messageId = message.msgId, url = it)
                    }
                },
            shape = RoundedCornerShape(16.dp),
            color = if (isMine) MaterialTheme.colorScheme.primaryContainer else incomingAttachmentBackgroundColor
        ) {
            Row(
                modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (isPlaying) AppIcons.Pause else AppIcons.PlayArrow,
                    contentDescription = if (isPlaying) "暂停语音" else "播放语音",
                    modifier = Modifier.size(24.dp),
                    tint = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = durationText,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
        }

        when (val state = transcriptionState) {
            is AudioTranscriptionState.Loading -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.65f),
                    modifier = Modifier.widthIn(min = 120.dp, max = 248.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AppLoadingIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                            style = LoadingIndicatorStyle.CIRCULAR
                        )
                        Text(
                            text = "正在转为文字...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            is AudioTranscriptionState.Success -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f),
                    modifier = Modifier
                        .widthIn(min = 120.dp, max = 248.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !isSelectionMode) {
                            scope.launch {
                                clipboardManager.setClipEntry(
                                    ClipEntry(ClipData.newPlainText("voice_text", state.text))
                                )
                            }
                            Toast.makeText(context, "已复制转写文字", Toast.LENGTH_SHORT).show()
                        }
                ) {
                    Text(
                        text = state.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
            is AudioTranscriptionState.Error -> {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.78f),
                    modifier = Modifier
                        .widthIn(min = 120.dp, max = 248.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(enabled = !isSelectionMode) {
                            SpeechTranscriptionRepository.dismiss(message.msgId)
                        }
                ) {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                    )
                }
            }
            null -> Unit
        }
    }
}

@Composable
private fun MediaContent(
    message: MessageItem,
    isSelectionMode: Boolean,
    onLongPress: (MessageItem) -> Unit,
    onImageClick: (MessageItem) -> Unit,
    hideImages: Boolean,
    incomingAttachmentBackgroundColor: Color,
    context: android.content.Context
) {
    if (hideImages) {
        HiddenMediaPlaceholder(
            contentType = message.contentType,
            incomingAttachmentBackgroundColor = incomingAttachmentBackgroundColor
        )
        return
    }

    val isImageMessage = message.contentType == MessageItem.CONTENT_TYPE_IMAGE
    val isVideoMessage = message.contentType == MessageItem.CONTENT_TYPE_VIDEO
    val isStickerMessage = message.contentType == MessageItem.CONTENT_TYPE_STICKER
    val mediaUrl = when (message.contentType) {
        MessageItem.CONTENT_TYPE_STICKER -> resolveStickerMessageUrl(
            imageUrl = message.imageUrl,
            stickerUrl = message.stickerUrl
        )
        MessageItem.CONTENT_TYPE_VIDEO -> message.videoUrl
        else -> message.imageUrl
    } ?: return

    val videoDuration = if (isVideoMessage) formatVideoDuration(message.videoTime) else null
    val imageRatio = if (isVideoMessage) {
        videoAspectRatio(message.imageWidth, message.imageHeight)
    } else {
        imageAspectRatio(message.imageWidth, message.imageHeight)
    }
    val imageMaxWidth = when {
        isStickerMessage -> STICKER_MAX_DP.dp
        imageRatio >= 1f -> IMAGE_MAX_LANDSCAPE_DP.dp
        else -> IMAGE_MAX_PORTRAIT_DP.dp
    }
    val displayUrl = if (isImageMessage) imageThumbnailUrl(mediaUrl) else mediaUrl
    var retryCount by remember(mediaUrl) { mutableIntStateOf(0) }
    var loadState by remember(mediaUrl, retryCount) { mutableIntStateOf(0) }

    val imageRequest = remember(displayUrl, message.contentType, retryCount) {
        val request = ImageRequest.Builder(context)
            .data(displayUrl)
            .setParameter("retry", retryCount)
            .apply {
                if (!chatMediaAllowsHardwareBitmaps(message.contentType)) {
                    allowHardware(false)
                }
            }
        if (isVideoMessage) request.videoFrameMillis(0)
        request.build()
    }

    Box(
        modifier = Modifier
            .then(
                if (isVideoMessage) {
                    Modifier.width(VIDEO_WIDTH_DP.dp).aspectRatio(imageRatio)
                } else {
                    Modifier
                        .widthIn(min = if (isStickerMessage) 48.dp else 100.dp, max = imageMaxWidth)
                        .aspectRatio(imageRatio)
                }
            )
            .background(
                if (isImageMessage || isVideoMessage) incomingAttachmentBackgroundColor else Color.Transparent
            )
            .combinedClickable(
                onClick = {
                    onImageClick(message)
                },
                onLongClick = { onLongPress(message) }
            )
    ) {
        AsyncImage(
            model = imageRequest,
            contentDescription = if (isVideoMessage) "视频缩略图" else null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
            onLoading = { loadState = 0 },
            onSuccess = { loadState = 1 },
            onError = { loadState = 2 }
        )

        if (loadState == 0) {
            MediaLoadingIcon(isVideoMessage = isVideoMessage, isImageMessage = isImageMessage)
        } else if (loadState == 2) {
            IconButton(
                onClick = { retryCount++ },
                modifier = Modifier.align(Alignment.Center)
            ) {
                Icon(
                    imageVector = AppIcons.Refresh,
                    contentDescription = if (isVideoMessage) "重试加载视频缩略图" else "重试加载图片"
                )
            }
        }

        if (isVideoMessage && loadState == 1) {
            VideoPlayOverlay()
        }

        videoDuration?.let { duration ->
            VideoDurationBadge(duration = duration)
        }
    }
}

@Composable
private fun HiddenMediaPlaceholder(
    contentType: Int,
    incomingAttachmentBackgroundColor: Color
) {
    Surface(
        modifier = Modifier.fillMaxWidth().height(120.dp),
        color = incomingAttachmentBackgroundColor
    ) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                AppIcons.ImageNotSupported,
                contentDescription = null,
                modifier = Modifier.size(48.dp),
                tint = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = when (contentType) {
                    MessageItem.CONTENT_TYPE_STICKER -> "表情包已隐藏"
                    MessageItem.CONTENT_TYPE_VIDEO -> "视频已隐藏"
                    else -> "图片已隐藏"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun BoxScope.MediaLoadingIcon(isVideoMessage: Boolean, isImageMessage: Boolean) {
    Icon(
        imageVector = when {
            isVideoMessage -> AppIcons.VideoFile
            isImageMessage -> AppIcons.Image
            else -> AppIcons.Mood
        },
        contentDescription = null,
        modifier = Modifier.size(28.dp).align(Alignment.Center),
        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    )
}

@Composable
private fun BoxScope.VideoPlayOverlay() {
    Surface(
        modifier = Modifier.size(48.dp).align(Alignment.Center),
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.5f)
    ) {
        Icon(
            imageVector = AppIcons.PlayArrow,
            contentDescription = "播放视频",
            modifier = Modifier.padding(8.dp),
            tint = Color.White
        )
    }
}

@Composable
private fun BoxScope.VideoDurationBadge(duration: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(start = 6.dp, bottom = 6.dp)
            .background(color = Color.Black.copy(alpha = 0.45f), shape = RoundedCornerShape(50.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp)
    ) {
        Icon(
            imageVector = AppIcons.PlayCircle,
            contentDescription = null,
            modifier = Modifier.size(12.dp),
            tint = Color.White
        )
        Text(text = duration, fontSize = 10.sp, lineHeight = 16.sp, maxLines = 1, color = Color.White)
    }
}

@Composable
private fun FileContent(
    message: MessageItem,
    onLongPress: (MessageItem) -> Unit,
    onDownloadClick: (MessageItem) -> Unit,
    downloadProgress: Float?,
    isDownloaded: Boolean
) {
    val splitManifest = remember(message.contentType, message.content) {
        if (message.contentType == MessageItem.CONTENT_TYPE_TEXT) {
            RickkobeSplitProtocol.parse(message.content)?.manifest
        } else null
    }
    val fileName = splitManifest?.name ?: message.fileName ?: return
    val fileSize = splitManifest?.size ?: message.fileSize
    val details = buildList {
        fileSize?.let { add(formatFileSize(it)) }
        if (splitManifest != null) {
            add("${splitManifest.count} 个分块")
        } else if (SplitFileTransfer.isManifest(message.fileName)) {
            add("分块文件")
        }
    }.joinToString(" · ")
    val progress = downloadProgress ?: 0f
    val isDownloading = downloadProgress != null && downloadProgress < 1f
    val isComplete = isDownloaded || (downloadProgress != null && progress >= 1f)

    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 100, easing = LinearEasing),
        label = "file_progress_animated"
    )

    Row(
        modifier = Modifier
            .widthIn(min = 240.dp)
            .combinedClickable(
                onClick = { if (!isDownloading) onDownloadClick(message) },
                onLongClick = { onLongPress(message) }
            )
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            onClick = { onDownloadClick(message) },
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(40.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (isDownloading) {
                    val rotation by rememberInfiniteTransition(label = "file_progress_rotation")
                        .animateFloat(
                            initialValue = 0f,
                            targetValue = 360f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(durationMillis = 1000, easing = LinearEasing),
                                repeatMode = RepeatMode.Restart
                            ),
                            label = "rotation"
                        )

                    AppLoadingIndicator(
                        progress = { animatedProgress.coerceIn(0.01f, 1f) },
                        modifier = Modifier
                            .fillMaxSize()
                            .size(36.dp)
                            .graphicsLayer { rotationZ = rotation },
                        color = MaterialTheme.colorScheme.onPrimary,
                        trackColor = MaterialTheme.colorScheme.primary,
                        strokeWidth = 3.dp,
                        style = LoadingIndicatorStyle.CIRCULAR
                    )
                }

                when {
                    isDownloading -> Icon(
                        imageVector = AppIcons.Close,
                        contentDescription = "取消下载",
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                    isComplete -> Icon(
                        imageVector = getFileIcon(fileName),
                        contentDescription = null,
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                    else -> Icon(
                        imageVector = AppIcons.Download,
                        contentDescription = "下载",
                        modifier = Modifier.size(24.dp),
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column {
            Text(
                text = fileName,
                fontSize = 14.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(modifier = Modifier.padding(top = 2.dp)) {
                if (details.isNotEmpty()) {
                    Text(
                        text = details,
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        modifier = Modifier.padding(end = 4.dp)
                    )
                }

                if (isDownloading) {
                    Text(
                        text = "${(progress * 100).toInt()}%",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                } else if (isComplete) {
                    Text(
                        text = "已下载",
                        fontSize = 12.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun PostContent(message: MessageItem) {
    PostCard(
        message.postId?.toIntOrNull() ?: 0,
        message.postTitle ?: "文章",
        message.postContent ?: "内容"
    )
}

@Composable
private fun LiveContent(
    message: MessageItem,
    isMine: Boolean
) {
    val info = remember(
        message.contentType,
        message.content,
        message.liveType,
        message.liveStatusText,
        message.liveJoinToken,
        message.msgId
    ) {
        message.resolveLiveMessageInfo()
    } ?: return
    val primary = MaterialTheme.colorScheme.primary
    val background = if (isMine) {
        primary.copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(primary.copy(alpha = 0.15f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (info.isVideo) AppIcons.Videocam else AppIcons.GraphicEq,
                contentDescription = null,
                tint = primary,
                modifier = Modifier.size(20.dp)
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = info.title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = info.statusText.ifBlank {
                    if (info.isVideo) "点击加入视频直播间" else "点击加入语音直播间"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = "加入",
            style = MaterialTheme.typography.labelLarge,
            color = primary
        )
    }
}

@Composable
private fun PostCard(
    postId: Int,
    postTitle: String,
    postContent: String
) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable {
                PostDetailActivity.start(context, postId)
            }
            .padding(8.dp)
    ) {
        Text(
            postTitle,
            fontWeight = FontWeight.Bold,
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(6.dp))
        Text(
            postContent,
            maxLines = 5,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "点击查看文章详情",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun UnsupportedContent(contentType: Int) {
    Text(
        text = "暂不支持解析此消息：$contentType",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
    )
}

@Composable
private fun MessageFooter(
    timestampDisplay: String,
    isEdited: Boolean,
    isRecalled: Boolean,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = timestampDisplay,
            fontSize = 10.sp,
            lineHeight = 16.sp,
            maxLines = 1,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
        if (isEdited && !isRecalled) {
            Text(
                text = "已编辑",
                fontSize = 10.sp,
                lineHeight = 16.sp,
                maxLines = 1,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                modifier = Modifier.padding(start = 4.dp)
            )
        }
    }
}

private fun LayoutDirection.opposite(): LayoutDirection = when (this) {
    LayoutDirection.Ltr -> LayoutDirection.Rtl
    LayoutDirection.Rtl -> LayoutDirection.Ltr
}

@Composable
private fun QuoteCard(
    message: MessageItem,
    hideSenderInfo: Boolean,
    hideImages: Boolean,
    onQuoteClick: ((MessageItem) -> Unit)?,
    modifier: Modifier = Modifier,
    senderRemarks: Map<String, String> = emptyMap()
) {
    val quoteText = message.quoteMsgText ?: return
    val leadingName = quoteText.substringBefore(":", "").takeIf { it.isNotBlank() && (quoteText.contains(":") || quoteText.contains("：")) }
    val resolvedQuoteText = leadingName?.let { name ->
        senderRemarks[name]?.takeIf { it.isNotBlank() }?.let { remark ->
            val rest = quoteText.substringAfter(":")
                .let { if (it == quoteText) quoteText.substringAfter("：") else it }
            "$remark: $rest"
        }
    } ?: quoteText
    val context = LocalContext.current
    val shape = RoundedCornerShape(6.dp)
    val clickable = !message.quoteMsgId.isNullOrBlank() &&
        onQuoteClick != null

    Column(
        modifier = modifier
            .padding(bottom = 4.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f))
            .clickable(enabled = clickable) {
                onQuoteClick?.invoke(message)
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(IntrinsicSize.Max)
        ) {
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.primary)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(8.dp)
            ) {
                if (message.quoteImageUrl != null && !hideImages) {
                    val builder = ImageRequest.Builder(context)
                        .data(message.quoteImageUrl)
                    if (isYunhuImageUrl(message.quoteImageUrl)) {
                        builder.setHeader("Referer", "https://myapp.jwznb.com")
                    }
                    AsyncImage(
                        model = builder.build(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(QUOTE_PREVIEW_SIZE_DP.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                }
                Text(
                    text = if (hideSenderInfo) processQuoteText(resolvedQuoteText) else resolvedQuoteText,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun TagChip(
    text: String,
    containerColor: Color,
    contentColor: Color,
    type: Int? = null
) {
    Surface(shape = RoundedCornerShape(50.dp), color = containerColor) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(6.dp))
            type?.let {
                if (type == 0) {
                    Icon(
                        imageVector = AppIcons.Person,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = contentColor
                    )
                } else if (type == 1) {
                    Icon(
                        imageVector = AppIcons.Robot,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = contentColor
                    )
                }
                Spacer(Modifier.width(2.dp))
            }
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall,
                color = contentColor,
                maxLines = 1,
                modifier = Modifier.padding(vertical = 2.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
    }
}

private fun String?.toColorOrNull(): Color? {
    if (this.isNullOrBlank()) return null
    return runCatching { Color(this.toColorInt()) }.getOrNull()
}

@Composable
private fun MessageButtons(
    buttons: List<List<MessageButton>>,
    modifier: Modifier = Modifier,
    onButtonClick: (MessageButton) -> Unit
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        buttons.forEach { row ->
            if (row.isEmpty()) return@forEach
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                row.forEach { button ->
                    val leadingIcon = when (button.actionType) {
                        MessageButton.ACTION_JUMP -> AppIcons.Link
                        MessageButton.ACTION_COPY -> AppIcons.ContentCopy
                        else -> null
                    }
                    OutlinedButton(
                        onClick = { onButtonClick(button) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        if (leadingIcon != null) {
                            Icon(
                                imageVector = leadingIcon,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                        }
                        Text(
                            text = button.text,
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun QuarterCircleCorner(
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primaryContainer,
    size: Dp = 16.dp,
    isMine: Boolean,
    defaultLayoutDirection: LayoutDirection = LayoutDirection.Ltr
) {
    val halfWidth = size / 2

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Canvas(modifier = modifier.size(width = halfWidth, height = size)) {
            val w = this.size.width
            val h = this.size.height
            val cx = if (isMine) w else 0f
            val cy = 0f
            val left = cx - w
            val top = cy - h
            val right = cx + w
            val bottom = cy + h

            val rectPath = Path().apply { addRect(Rect(left, top, right, bottom)) }
            val ovalPath = Path().apply { addOval(Rect(left, top, right, bottom)) }
            val diffPath = Path().apply { op(rectPath, ovalPath, PathOperation.Difference) }

            clipRect(left = 0f, top = 0f, right = w, bottom = h) {
                drawPath(path = diffPath, color = color)
            }
        }
    }
}

@Composable
private fun SelectTextDialog(
    text: String,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("选择文本") },
        text = {
            AppOutlinedTextField(
                value = text,
                onValueChange = { },
                readOnly = true,
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("确定")
            }
        }
    )
}

private fun formatAudioDuration(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
}

private fun formatFileSize(size: Long): String {
    return when {
        size < 1024 -> "${size}B"
        size < 1024 * 1024 -> "${size / 1024}KB"
        size < 1024 * 1024 * 1024 -> String.format(Locale.ROOT, "%.1fMB", size.toFloat() / (1024 * 1024))
        else -> String.format(Locale.ROOT, "%.2fGB", size.toFloat() / (1024 * 1024 * 1024))
    }
}

internal fun formatVideoDuration(totalSeconds: Int?): String? {
    val duration = totalSeconds?.takeIf { it >= 0 } ?: return null
    val hours = duration / 3600
    val minutes = (duration % 3600) / 60
    val seconds = duration % 60
    return if (hours > 0) {
        String.format(Locale.ROOT, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.ROOT, "%d:%02d", minutes, seconds)
    }
}

internal fun chatMediaAllowsHardwareBitmaps(contentType: Int): Boolean {
    return contentType != MessageItem.CONTENT_TYPE_IMAGE
}

private fun extractImageUrls(html: String): List<String> {
    return IMG_SRC_REGEX.findAll(html).map { it.groupValues[1] }.toList()
}

private fun processQuoteText(quoteText: String): String {
    if (quoteText.isBlank()) return quoteText
    val matchResult = QUOTE_PREFIX_REGEX.find(quoteText)
    return if (matchResult != null) {
        val content = matchResult.groupValues.getOrNull(1)
        if (!content.isNullOrBlank()) "用户：$content" else quoteText
    } else {
        quoteText
    }
}
