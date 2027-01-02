package com.juhao.murexide.ui.chat

import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon

import android.Manifest
import android.content.ClipData
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.view.View
import android.view.WindowInsets as AndroidWindowInsets
import android.view.WindowInsetsAnimationControlListener
import android.view.WindowInsetsAnimationController
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur as blurBackground
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.sp
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.chat.components.MessageBubble
import com.juhao.murexide.ui.chat.components.BoardPanel
import com.juhao.murexide.ui.chat.components.MessageInput
import com.juhao.murexide.ui.chat.components.EmojiPanel
import com.juhao.murexide.ui.chat.components.EditHistoryDialog
import com.juhao.murexide.ui.chat.components.FullScreenComposerOverlay
import com.juhao.murexide.ui.chat.components.InstructionPanel
import com.juhao.murexide.ui.chat.components.InstructionFormDialog
import com.juhao.murexide.ui.chat.components.UploadProgressBar
import com.juhao.murexide.ui.chat.components.VoiceRecordingBar
import com.juhao.murexide.ui.chat.components.ScreenshotBottomSheet
import com.juhao.murexide.ui.chat.components.GroupMemberSheet
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.datastore.UserAccount
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.MessageDisplayItem
import com.juhao.murexide.data.ForwardTarget
import com.juhao.murexide.data.resolveStickerMessageUrl
import com.juhao.murexide.repository.ConversationDetailRepository
import com.juhao.murexide.ui.conversationdetail.ConversationDetailActivity
import com.juhao.murexide.ui.live.LiveRoomLauncher
import com.juhao.murexide.ui.live.LiveRoomsBottomSheet
import com.juhao.murexide.ui.live.LiveRoomsViewModel
import com.juhao.murexide.ui.sticker.*
import com.juhao.murexide.ui.chatsearch.ChatSearchActivity
import com.juhao.murexide.ui.theme.UiState
import com.juhao.murexide.utils.NotificationHelper
import com.juhao.murexide.utils.formatTimestamp
import com.juhao.murexide.ui.theme.LocalLiquidGlassEnabled
import com.juhao.murexide.ui.theme.LocalLiquidGlassBlur
import com.juhao.murexide.ui.theme.liquidglass.glassControl
import com.juhao.murexide.utils.requiresLegacyWritePermission
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.chrisbanes.haze.HazeState
import com.juhao.murexide.ui.theme.materialSource
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.milliseconds

private enum class ChatInputPanel {
    Emoji,
    Instruction
}

private val DefaultInputPanelHeight = 280.dp

private suspend fun View.measureShownImeHeight(): Int? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null

    return suspendCancellableCoroutine { continuation ->
        val cancellationSignal = CancellationSignal()
        continuation.invokeOnCancellation { cancellationSignal.cancel() }

        val controller = windowInsetsController
        if (controller == null) {
            continuation.resume(null)
            return@suspendCancellableCoroutine
        }

        controller.controlWindowInsetsAnimation(
            AndroidWindowInsets.Type.ime(),
            -1L,
            null,
            cancellationSignal,
            object : WindowInsetsAnimationControlListener {
                override fun onReady(
                    animationController: WindowInsetsAnimationController,
                    types: Int
                ) {
                    val height = animationController.shownStateInsets.bottom.takeIf { it > 0 }
                    animationController.finish(false)
                    if (continuation.isActive) continuation.resume(height)
                }

                override fun onFinished(
                    animationController: WindowInsetsAnimationController
                ) = Unit

                override fun onCancelled(
                    animationController: WindowInsetsAnimationController?
                ) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }
        )
    }
}

@Composable
private fun ChatComposer(
    viewModel: ChatViewModel,
    chatType: Int,
    isSending: Boolean,
    isEmojiPanelVisible: Boolean,
    onEmojiClick: () -> Unit,
    isInstructionPanelVisible: Boolean,
    onInstructionClick: () -> Unit,
    onAddAlbumClick: () -> Unit,
    onAddFileClick: () -> Unit,
    isRecordingVoice: Boolean,
    voiceRecordingSeconds: Int,
    onVoiceClick: () -> Unit,
    onCancelRecording: () -> Unit,
    onSendRecording: () -> Unit,
    onPickVoiceFile: () -> Unit = {},
    onOpenFullScreen: () -> Unit = {},
    focusRequester: FocusRequester,
    onInputFocused: () -> Unit,
    limitedMsgType: List<Int> = emptyList(),
    accounts: List<UserAccount>,
    activeAccountId: String,
    onSwitchAccount: (UserAccount) -> Unit,
    placeholder: String = ""
) {
    val composerState by viewModel.composerState.collectAsStateWithLifecycle()
    if (isRecordingVoice) {
        VoiceRecordingBar(
            seconds = voiceRecordingSeconds,
            onCancel = onCancelRecording,
            onSend = onSendRecording,
            onPickVoiceFile = onPickVoiceFile
        )
    } else {
        MessageInput(
            inputText = composerState.text,
            inputSelectionStart = composerState.selectionStart,
            inputSelectionEnd = composerState.selectionEnd,
            sendType = composerState.sendType,
            onSendTypeChange = viewModel::setSendType,
            isSending = isSending,
            onTextChange = { text, mentions, selectionStart, selectionEnd ->
                viewModel.updateInputText(
                    text = text,
                    mentions = mentions,
                    selectionStart = selectionStart,
                    selectionEnd = selectionEnd
                )
            },
            onSendClick = { viewModel.sendMessage() },
            onCancelSend = viewModel::cancelSend,
            onSendWithType = { type -> viewModel.sendMessage(type) },
            onAddAlbumClick = onAddAlbumClick,
            onAddFileClick = onAddFileClick,
            isEmojiPanelVisible = isEmojiPanelVisible,
            onEmojiClick = onEmojiClick,
            isInstructionPanelVisible = isInstructionPanelVisible,
            onInstructionClick = onInstructionClick,
            onVoiceClick = onVoiceClick,
            onOpenFullScreen = onOpenFullScreen,
            mentions = composerState.mentions,
            onMentionTriggered = { position ->
                if (chatType == 2) viewModel.showMentionPicker(position)
            },
            focusRequester = focusRequester,
            onInputFocused = onInputFocused,
            limitedMsgType = limitedMsgType,
            accounts = accounts,
            activeAccountId = activeAccountId,
            onSwitchAccount = onSwitchAccount,
            placeholder = placeholder
        )
    }
}

@OptIn(
    ExperimentalMaterial3Api::class, FlowPreview::class, ExperimentalComposeUiApi::class,
    ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class
)
@Composable
fun ChatScreen(
    modifier: Modifier = Modifier,
    chatType: Int,
    chatName: String,
    chatAvatar: String,
    chatId: String,
    onBackClick: () -> Unit = {},
    onOpenConversation: (ForwardTarget) -> Unit = {},
    bigScreenMode: Boolean = false,
    backUnreadCount: Int = 0,
    initialUnreadCount: Int = 0,
    searchTargetMsgId: String? = null,
    searchTargetMsgSeq: Long? = null,
    viewModel: ChatViewModel
) {
    val density = LocalDensity.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboard.current
    val uiState by viewModel.screenState.collectAsStateWithLifecycle()
    LifecycleResumeEffect(viewModel) {
        viewModel.refreshSenderRemarks()
        onPauseOrDispose { }
    }
    val avatarMenuState by viewModel.avatarMenuState.collectAsStateWithLifecycle()
    val memberActionState by viewModel.memberActionState.collectAsStateWithLifecycle()
    val themeColor by UiState.themeColor
    val chatBackgroundColor = if (themeColor == "WHITE") {
        MaterialTheme.colorScheme.surfaceContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val forwardViewModel: ForwardViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        key = "forward_${chatType}_$chatId",
        factory = object : androidx.lifecycle.ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                return ForwardViewModel(token = viewModel.token) as T
            }
        }
    )
    val forwardState by forwardViewModel.uiState.collectAsStateWithLifecycle()
    val liveRoomsViewModel: LiveRoomsViewModel = androidx.lifecycle.viewmodel.compose.viewModel(
        key = "live_rooms_${chatType}_$chatId",
        factory = remember(viewModel.token, chatId, viewModel.currentUserId) {
            object : androidx.lifecycle.ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T {
                    return LiveRoomsViewModel(
                        token = viewModel.token,
                        groupId = chatId,
                        currentUserId = viewModel.currentUserId
                    ) as T
                }
            }
        }
    )
    val liveRoomsState by liveRoomsViewModel.uiState.collectAsStateWithLifecycle()
    var showLiveRoomsSheet by rememberSaveable(chatId) { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val forwardSendingState = rememberUpdatedState(forwardState.isSending)
    val forwardSheetState = rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = setOf(SheetValue.Hidden, SheetValue.PartiallyExpanded, SheetValue.Expanded),
        confirmValueChange = { value ->
            value != SheetValue.Hidden || !forwardSendingState.value
        }
    )
    val expressions by viewModel.stickerPanel.collectAsStateWithLifecycle()
    val instructionPanel = uiState.instructionPanel
    val instructionForm by viewModel.instructionForm.collectAsStateWithLifecycle()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val inputFocusRequester = remember { FocusRequester() }
    val composeView = LocalView.current

    val imeInsets = WindowInsets.ime
    val imeTargetInsets = WindowInsets.imeAnimationTarget
    var pendingInputPanel by remember { mutableStateOf<ChatInputPanel?>(null) }
    var isMeasuringIme by remember { mutableStateOf(false) }
    var isReturningToKeyboard by remember { mutableStateOf(false) }
    var inputPanelHeightPx by remember { mutableIntStateOf(0) }

    var currentMsgHistoryToShow by remember { mutableStateOf<String?>(null) }
    var reportMessage by remember { mutableStateOf<MessageItem?>(null) }
    var showStickerStoreSheet by remember { mutableStateOf(false) }
    var showFullScreenComposer by rememberSaveable { mutableStateOf(false) }
    currentMsgHistoryToShow?.let {
        EditHistoryDialog(
            token = viewModel.token,
            msgId = it,
            currentText = uiState.messages.firstOrNull { message -> message.msgId == it }?.content,
            onDismiss = {
                currentMsgHistoryToShow = null
            }
        )
    }

    fun showInputPanel(panel: ChatInputPanel) {
        when (panel) {
            ChatInputPanel.Emoji -> {
                if (!expressions.isVisible) viewModel.toggleStickerPanel()
            }

            ChatInputPanel.Instruction -> {
                if (!instructionPanel.isVisible) viewModel.toggleInstructionPanel()
            }
        }
    }

    fun returnToKeyboard() {
        isMeasuringIme = false
        pendingInputPanel = null
        isReturningToKeyboard = true
        viewModel.hideStickerPanel()
        viewModel.hideInstructionPanel()
    }

    fun requestInputPanel(panel: ChatInputPanel) {
        val isCurrentPanel = when (panel) {
            ChatInputPanel.Emoji -> expressions.isVisible
            ChatInputPanel.Instruction -> instructionPanel.isVisible
        }

        if (isCurrentPanel || pendingInputPanel == panel) {
            returnToKeyboard()
            return
        }

        isReturningToKeyboard = false
        pendingInputPanel = panel

        val keyboardHeightPx = maxOf(
            imeInsets.getBottom(density),
            imeTargetInsets.getBottom(density)
        )
        if (keyboardHeightPx > 0) {
            inputPanelHeightPx = keyboardHeightPx
            isMeasuringIme = false
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        } else if (inputPanelHeightPx == 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            isMeasuringIme = true
        } else {
            isMeasuringIme = false
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }

    LaunchedEffect(isMeasuringIme) {
        if (!isMeasuringIme) return@LaunchedEffect

        inputFocusRequester.requestFocus()
        withFrameNanos { }
        val measuredHeightPx = withTimeoutOrNull(500.milliseconds) {
            composeView.measureShownImeHeight()
        }
        if (!isMeasuringIme || pendingInputPanel == null) return@LaunchedEffect

        if (measuredHeightPx != null) {
            inputPanelHeightPx = measuredHeightPx
        }
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        isMeasuringIme = false
    }

    LaunchedEffect(imeTargetInsets, density) {
        snapshotFlow { imeTargetInsets.getBottom(density) }
            .collect { targetBottomPx ->
                if (targetBottomPx > 0) {
                    inputPanelHeightPx = targetBottomPx
                }
            }
    }

    LaunchedEffect(
        pendingInputPanel,
        isMeasuringIme,
        expressions.isVisible,
        instructionPanel.isVisible
    ) {
        val panel = pendingInputPanel ?: return@LaunchedEffect
        if (isMeasuringIme) return@LaunchedEffect
        snapshotFlow {
            imeInsets.getBottom(density) to imeTargetInsets.getBottom(density)
        }.first { (bottom, target) -> bottom == 0 && target == 0 }
        if (pendingInputPanel != panel || isMeasuringIme) return@LaunchedEffect

        val isPanelVisible = when (panel) {
            ChatInputPanel.Emoji -> expressions.isVisible
            ChatInputPanel.Instruction -> instructionPanel.isVisible
        }
        if (isPanelVisible) {
            pendingInputPanel = null
        } else {
            showInputPanel(panel)
        }
    }

    LaunchedEffect(isReturningToKeyboard) {
        if (!isReturningToKeyboard) return@LaunchedEffect
        withFrameNanos { }
        if (pendingInputPanel != null) {
            isReturningToKeyboard = false
            return@LaunchedEffect
        }
        inputFocusRequester.requestFocus()
        keyboardController?.show()
        delay(800.milliseconds)
        if (isReturningToKeyboard) {
            isReturningToKeyboard = false
        }
    }

    LaunchedEffect(isReturningToKeyboard, imeInsets, imeTargetInsets, density) {
        if (!isReturningToKeyboard) return@LaunchedEffect
        val (_, targetBottomPx) = snapshotFlow {
            imeInsets.getBottom(density) to imeTargetInsets.getBottom(density)
        }.first { (bottom, target) -> target > 0 && bottom >= target }
        inputPanelHeightPx = targetBottomPx
        isReturningToKeyboard = false
    }

    var showMenuMsgId by remember { mutableStateOf<String?>(null) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showEditNickNameDialog by remember { mutableStateOf(false) }

    val recallDialog by viewModel.recallDialog.collectAsStateWithLifecycle()

    val listState = rememberLazyListState()

    LaunchedEffect(showMenuMsgId) {
        val targetMsgId = showMenuMsgId ?: return@LaunchedEffect
        snapshotFlow {
            listState.isScrollInProgress to
                listState.layoutInfo.visibleItemsInfo.any { it.key == targetMsgId }
        }.collect { (isScrolling, isVisible) ->
            if (isScrolling && !isVisible) {
                showMenuMsgId = null
                return@collect
            }
        }
    }

    val composerHeightPx = remember { mutableIntStateOf(0) }
    val listHeightPx = remember { mutableIntStateOf(0) }
    var showScrollToBottom by remember { mutableStateOf(false) }
    var liveUnreadCount by remember { mutableIntStateOf(0) }
    var hasJumpedToUnread by remember { mutableStateOf(false) }
    var firstMessageId by remember { mutableStateOf<String?>(null) }
    var highlightedMessageId by remember { mutableStateOf<String?>(null) }
    var highlightRequest by remember { mutableIntStateOf(0) }
    var quoteJumpJob by remember { mutableStateOf<Job?>(null) }

    var jumpConfirmVisible by remember { mutableStateOf(false) }
    var jumpProgress by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    
    LaunchedEffect(initialUnreadCount) {
        viewModel.setInitialUnreadCount(initialUnreadCount)
    }

    val showUnreadJumpButton = !viewModel.isJumpedToUnread() &&
        viewModel.getOpenedUnreadCount() > 0 &&
        viewModel.getJumpTargetIndex() >= 0

    val unreadDividerMsgId = remember(
        viewModel.getJumpTargetIndex(),
        uiState.messages,
        uiState.hasNewer
    ) {
        if (uiState.hasNewer) null
        else uiState.messages.getOrNull(viewModel.getJumpTargetIndex())?.msgId
    }

    val downloadingFiles by viewModel.downloadingFiles.collectAsStateWithLifecycle()

    val settingsStorage = remember { SettingsStorage(context) }
    val bubbleCornerRadius by settingsStorage.bubbleCornerRadiusFlow.collectAsStateWithLifecycle(initialValue = 18f)
    val bubbleOpacity by settingsStorage.bubbleOpacityFlow.collectAsStateWithLifecycle(initialValue = 0.9f)
    val bubbleAvatarTheme by settingsStorage.bubbleAvatarThemeFlow.collectAsStateWithLifecycle(initialValue = true)
    val showMyBubbleAvatarSetting by settingsStorage.showMyBubbleAvatarFlow.collectAsStateWithLifecycle(initialValue = true)
    val showMsgTagsSetting by settingsStorage.showMsgTagsFlow.collectAsStateWithLifecycle(initialValue = false)
    val swipeToReplyEnabled by settingsStorage.swipeToReplyEnabledFlow.collectAsStateWithLifecycle(initialValue = true)

    val showBackground by settingsStorage.showBackgroundFlow.collectAsStateWithLifecycle(initialValue = true)
    val backgroundOpacity by settingsStorage.backgroundOpacityFlow.collectAsStateWithLifecycle(initialValue = 0.5f)
    val backgroundBlur by settingsStorage.backgroundBlurFlow.collectAsStateWithLifecycle(initialValue = 0f)
    val backgroundBlurPx = with(LocalDensity.current) { backgroundBlur.dp.toPx() }
    val legacyBackgroundBlurPx = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        backgroundBlurPx
    } else {
        0f
    }

    val hazeState = remember { HazeState() }
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val liquidGlassBlur = LocalLiquidGlassBlur.current
    val liquidBackdrop = if (liquidGlassEnabled) {
        rememberLayerBackdrop {
            drawRect(chatBackgroundColor)
            drawContent()
        }
    } else {
        null
    }

    val imageEditLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            val editedUris = result.data
                ?.let { IntentCompat.getParcelableArrayListExtra(it, ImageEditActivity.EXTRA_RESULT_URIS, Uri::class.java) }
                .orEmpty()
            if (editedUris.isNotEmpty()) {
                viewModel.uploadAndSendMedia(editedUris, context)
            }
        }
    }

    val albumPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 9)
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            imageEditLauncher.launch(ImageEditActivity.intent(context, uris.take(9)))
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { viewModel.uploadAndSendFile(it, context) }
    }

    val voiceFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) viewModel.sendFileAsVoice(uri, context)
    }

    var pendingDownloadMessage by remember { mutableStateOf<MessageItem?>(null) }
    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val message = pendingDownloadMessage
        pendingDownloadMessage = null
        if (granted && message != null) {
            viewModel.startDownload(message, context)
        } else if (message != null) {
            Toast.makeText(context, "需要存储权限才能下载文件", Toast.LENGTH_SHORT).show()
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startVoiceRecording(context)
        } else {
            Toast.makeText(context, "需要录音权限才能发送语音", Toast.LENGTH_SHORT).show()
        }
    }

    fun startVoiceRecording() {
        val state = uiState
        if (state.editingMessage != null) {
            Toast.makeText(context, "编辑消息时暂不支持发送语音", Toast.LENGTH_SHORT).show()
            return
        }
        if (state.isSending || state.isUploading) return
        isMeasuringIme = false
        pendingInputPanel = null
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
        viewModel.hideStickerPanel()
        viewModel.hideInstructionPanel()
        if (ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.startVoiceRecording(context)
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    fun openAlbumPicker() {
        albumPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
        )
    }

    fun openFilePicker() {
        filePickerLauncher.launch("*/*")
    }

    // 录音中点击「选文件」：先取消当前录音（不发送），再选择设备内音频以语音模式发送
    fun pickVoiceFile() {
        if (!uiState.isRecordingVoice) return
        viewModel.cancelVoiceRecording()
        voiceFilePickerLauncher.launch("audio/*")
    }

    val selectionMode = uiState.selectionMode
    val selectedMessages = uiState.selectedMessages

    fun startDownload(message: MessageItem) {
        if (requiresLegacyWritePermission(context)) {
            pendingDownloadMessage = message
            storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        } else {
            viewModel.startDownload(message, context)
        }
    }

    fun openForward(messages: List<MessageItem>) {
        val validMessages = messages.filter {
            it.msgId.isNotBlank() &&
                    !it.isRecalled &&
                    it.contentType != MessageItem.CONTENT_TYPE_TIP
        }
        if (validMessages.size != messages.size) {
            Toast.makeText(context, "已撤回或提示消息不可转发", Toast.LENGTH_SHORT).show()
            return
        }
        if (validMessages.isEmpty()) return
        forwardViewModel.open(
            sourceChatType = chatType,
            sourceMsgIds = validMessages.map { it.msgId }.distinct()
        )
    }

    fun dismissForward() {
        scope.launch {
            if (forwardSheetState.isVisible) forwardSheetState.hide()
            forwardViewModel.close()
        }
    }

    LaunchedEffect(forwardState.isOpen) {
        if (forwardState.isOpen && !forwardSheetState.isVisible) {
            forwardSheetState.show()
        } else if (!forwardState.isOpen && forwardSheetState.isVisible) {
            forwardSheetState.hide()
        }
    }

    LaunchedEffect(forwardViewModel) {
        forwardViewModel.events.collect { event ->
            when (event) {
                is ForwardEvent.SourceForwarded -> viewModel.removeForwardedMessage(event.msgId)
                is ForwardEvent.Completed -> {
                    viewModel.exitSelectionMode()
                    if (forwardSheetState.isVisible) forwardSheetState.hide()
                    forwardViewModel.close()
                    viewModel.refresh()

                    val target = event.recipients.singleOrNull()
                    val result = snackbarHostState.showSnackbar(
                        message = if (target == null) {
                            "消息已转发到${event.recipients.size}个对话当中"
                        } else {
                            "消息已转发到${target.displayName}中"
                        },
                        actionLabel = target?.let { "查看" },
                        duration = if (target == null) SnackbarDuration.Short else SnackbarDuration.Long
                    )
                    if (result == SnackbarResult.ActionPerformed && target != null) {
                        onOpenConversation(target)
                    }
                }
            }
        }
    }

    BackHandler(enabled = selectionMode) {
        viewModel.exitSelectionMode()
    }

    BackHandler(enabled = !selectionMode && showMenuMsgId != null) {
        showMenuMsgId = null
    }

    val displayItems by rememberUpdatedState(
        remember(uiState.messages, chatType, uiState.ownerId, uiState.adminIds) {
            computeDisplayItems(
                messages = uiState.messages,
                chatType = chatType,
                ownerId = uiState.ownerId,
                adminIds = uiState.adminIds
            )
        }
    )

    LaunchedEffect(showMenuMsgId, displayItems) {
        val targetMsgId = showMenuMsgId ?: return@LaunchedEffect
        if (displayItems.none { it.message.msgId == targetMsgId }) {
            showMenuMsgId = null
        }
    }

    LaunchedEffect(Unit) {
        NotificationHelper.clearNotification(context, chatId)
    }

    LaunchedEffect(chatType, chatId, viewModel.token) {
        if (chatType != 2) return@LaunchedEffect
        liveRoomsViewModel.refresh()
        while (true) {
            delay(15000L)
            liveRoomsViewModel.refresh(silent = true)
        }
    }

    LaunchedEffect(chatType, chatId) {
        liveRoomsViewModel.launchEvents.collect { payload ->
            showLiveRoomsSheet = false
            val launched = LiveRoomLauncher.open(context, payload)
            if (!launched) {
                Toast.makeText(context, "语音房间页面打开失败", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(Unit) {
        liveRoomsViewModel.toastEvents.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.toastMessage.collect { message ->
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.buttonEvent.collect { event ->
            when (event) {
                is ButtonEvent.OpenUrl -> {
                    handleStaticHtmlLink(context, event.url)
                }

                is ButtonEvent.CopyText -> {
                    clipboardManager.setClipEntry(
                        ClipEntry(ClipData.newPlainText("button", event.text))
                    )
                    Toast.makeText(context, "已复制", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    LaunchedEffect(
        listState,
        uiState.hasMore,
        uiState.isLoadingMore,
        uiState.isRefreshing
    ) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val visibleItems = layoutInfo.visibleItemsInfo

            val shouldLoadMore = if (visibleItems.isNotEmpty()) {
                val lastVisibleIndex = visibleItems.last().index
                val totalItems = layoutInfo.totalItemsCount
                lastVisibleIndex >= totalItems - 5 &&
                    uiState.hasMore &&
                    !uiState.isLoadingMore &&
                    !uiState.isRefreshing
            } else {
                false
            }

            val atBottom = if (visibleItems.isNotEmpty()) {
                !listState.canScrollBackward
            } else {
                true
            }

            Pair(shouldLoadMore, atBottom)
        }
            .collect { (shouldLoadMore, atBottom) ->
                if (shouldLoadMore) {
                    viewModel.loadMore()
                }

                showScrollToBottom = !atBottom
                if (atBottom) {
                    liveUnreadCount = 0
                }
            }
    }

    LaunchedEffect(searchTargetMsgId, searchTargetMsgSeq) {
        val target = searchTargetMsgId ?: return@LaunchedEffect
        if (target.isBlank()) return@LaunchedEffect
        delay(500)
        if (viewModel.loadQuotedMessage(target, searchTargetMsgSeq)) {
            val targetIndex = withTimeoutOrNull(2_000.milliseconds) {
                snapshotFlow {
                    displayItems.indexOfFirst { it.message.msgId == target }
                }.first { it >= 0 }
            }
            if (targetIndex != null) {
                listState.animateScrollToCenteredItem(targetIndex)
                highlightedMessageId = target
                highlightRequest++
            }
        }
    }

    LaunchedEffect(Unit) {
        var lastMsgId: String? = null
        var pendingCount = 0

        snapshotFlow { uiState.messages.firstOrNull() }
            .collect { message: MessageItem? ->
                val msgId = message?.msgId
                if (message == null) return@collect
                if (msgId == lastMsgId) return@collect
                lastMsgId = msgId

                pendingCount++

                if (firstMessageId == null) {
                    firstMessageId = msgId
                    pendingCount = 0
                    return@collect
                }

                if (msgId == firstMessageId) {
                    pendingCount = 0
                    return@collect
                }

                val isAtBottom = !listState.canScrollBackward

                firstMessageId = msgId

                if (uiState.hasNewer) return@collect

                if (isAtBottom && !listState.isScrollInProgress) {
                    listState.animateScrollToItem(0)
                    liveUnreadCount = 0
                    pendingCount = 0
                } else {
                    if (!message.isMine) {
                        liveUnreadCount += pendingCount
                    }
                    pendingCount = 0
                }
            }
    }

    val scrollToBottom: () -> Unit = {
        scope.launch {
            listState.animateScrollToItem(0)
            liveUnreadCount = 0
            if (uiState.messages.isNotEmpty()) {
                firstMessageId = uiState.messages.first().msgId
            }
        }
    }

    var showScreenshotSheet by remember { mutableStateOf(false) }

    if (showLiveRoomsSheet && chatType == 2) {
        LiveRoomsBottomSheet(
            rooms = liveRoomsState.rooms,
            isLoading = liveRoomsState.isLoading,
            joiningRoomId = liveRoomsState.joiningRoomId,
            error = liveRoomsState.error,
            onDismiss = { showLiveRoomsSheet = false },
            onRetry = {
                liveRoomsViewModel.clearError()
                liveRoomsViewModel.refresh()
            },
            onJoin = { room ->
                liveRoomsViewModel.join(room)
            }
        )
    }

    if (showScreenshotSheet) {
        val orderedSelected = uiState.messages
            .filter { it in selectedMessages }
            .reversed()

        ScreenshotBottomSheet(
            messages = orderedSelected,
            chatType = chatType,
            ownerId = uiState.ownerId,
            adminIds = uiState.adminIds,
            chatName = chatName,
            chatId = chatId,
            chatAvatar = chatAvatar,
            chatBackgroundUrl = uiState.backgroundUrl,
            senderRemarks = uiState.senderRemarks,
            onDismiss = { showScreenshotSheet = false }
        )
    }

    if (forwardState.isOpen) {
        ForwardBottomSheet(
            state = forwardState,
            sheetState = forwardSheetState,
            onDismiss = ::dismissForward,
            onQueryChange = forwardViewModel::updateQuery,
            onRetry = forwardViewModel::retryLoad,
            onTargetClick = forwardViewModel::toggleTarget,
            onSend = forwardViewModel::send
        )
    }

    if (jumpConfirmVisible) {
        AlertDialog(
            onDismissRequest = { jumpConfirmVisible = false },
            title = { Text("跳转到未读消息") },
            text = {
                Text("需要加载 ${viewModel.getOpenedUnreadCount()} 条未读消息，可能耗时较长，确定开始跳转？")
            },
            confirmButton = {
                TextButton(onClick = {
                    jumpConfirmVisible = false
                    scope.launch {
                        viewModel.jumpToUnread { current, total ->
                            jumpProgress = current to total
                        }
                        jumpProgress = null
                        val target = viewModel.getJumpTargetIndex()
                        if (target >= 0) {
                            listState.animateScrollToItem(target)
                        }
                        hasJumpedToUnread = true
                    }
                }) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { jumpConfirmVisible = false }) {
                    Text("取消")
                }
            }
        )
    }

    jumpProgress?.let { (current, total) ->
        if (current < total) {
            AlertDialog(
                onDismissRequest = { },
                title = { Text("正在加载未读消息") },
                text = {
                    Column {
                        Text("已加载 $current / $total 条")
                        Spacer(Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { if (total > 0) current.toFloat() / total else 0f },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                },
                confirmButton = { }
            )
        }
    }
    
    val accountStorage = remember { com.juhao.murexide.datastore.AccountStorage.getInstance(context) }
    var sendAccounts by remember { mutableStateOf<List<UserAccount>>(emptyList()) }
    var activeSendAccountId by remember { mutableStateOf(viewModel.currentUserId) }
    
    LaunchedEffect(Unit) {
        val accounts = accountStorage.getAccounts().filter { it.token.isNotBlank() }
        sendAccounts = accounts
        val initial = accounts.firstOrNull { it.id == viewModel.currentUserId }
            ?: accounts.firstOrNull()
        if (initial != null) {
            activeSendAccountId = initial.id
            viewModel.switchSendToken(initial.token)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = chatBackgroundColor,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) {}
            ) {
                FloatingTopBar(
                    hazeState = hazeState,
                    liquidBackdrop = liquidBackdrop,
                    navigationIcon = if (selectionMode || !bigScreenMode) {
                        {
                            Crossfade(targetState = selectionMode) { isSelectionMode ->
                                if (isSelectionMode) {
                                    IconButton(
                                        onClick = { viewModel.exitSelectionMode() },
                                        modifier = Modifier.size(46.dp)
                                    ) {
                                        Icon(
                                            AppIcons.Close,
                                            contentDescription = "退出多选",
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                } else {
                                    Box {
                                        IconButton(
                                            modifier = Modifier.size(46.dp),
                                            onClick = onBackClick
                                        ) {
                                            AutoMirroredIcon(
                                                imageVector = AppIcons.ArrowBack,
                                                contentDescription = "返回",
                                                modifier = Modifier.size(24.dp)
                                            )
                                        }
                                        if (backUnreadCount > 0) {
                                            Badge(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(6.dp),
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                                            ) {
                                                Text(
                                                    text = if (backUnreadCount > 99) "99+" else backUnreadCount.toString(),
                                                    style = MaterialTheme.typography.labelSmall
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        null
                    },
                    avatar = if (!selectionMode) {
                        {
                            Avatar(
                                url = chatAvatar,
                                alwaysCircle = true,
                                size = 40.dp
                            )
                        }
                    } else null,
                    title = {
                        Crossfade(targetState = selectionMode) { isSelectionMode ->
                            if (isSelectionMode) {
                                Row(
                                    modifier = Modifier.height(46.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        "已选中",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    AnimatedContent(
                                        targetState = selectedMessages.size,
                                        transitionSpec = {
                                            if (targetState < initialState) {
                                                slideInVertically(
                                                    initialOffsetY = { fullHeight -> fullHeight },
                                                    animationSpec = tween(200)
                                                ) togetherWith slideOutVertically(
                                                    targetOffsetY = { fullHeight -> -fullHeight },
                                                    animationSpec = tween(200)
                                                )
                                            } else {
                                                slideInVertically(
                                                    initialOffsetY = { fullHeight -> -fullHeight },
                                                    animationSpec = tween(200)
                                                ) togetherWith slideOutVertically(
                                                    targetOffsetY = { fullHeight -> fullHeight },
                                                    animationSpec = tween(200)
                                                )
                                            }
                                        },
                                        label = "selected_count"
                                    ) { count ->
                                        Text(
                                            text = "$count",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Text(
                                        "条",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            } else {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.height(46.dp)
                                ) {
                                    Column {
                                        Text(
                                            text = chatName,
                                            style = MaterialTheme.typography.bodyLarge,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (uiState.isLoading) {
                                            Text(
                                                text = "拉取中...",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        } else {
                                            if (chatType == 2 && uiState.memberCount != null) {
                                                Text(
                                                    text = "${uiState.memberCount} 位成员",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                            if (chatType == 3 && uiState.usageCount != null) {
                                                Text(
                                                    text = "${uiState.usageCount} 人使用",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                            if (chatType == 1 && uiState.continuousOnlineDay != null) {
                                                Text(
                                                    text = "连续在线 ${uiState.continuousOnlineDay} 天",
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    },
                    onTitleClick = {
                        if (!selectionMode) {
                            ConversationDetailActivity.start(
                                context = context,
                                chatId = viewModel.chatId,
                                chatType = chatType,
                                chatName = chatName,
                                chatAvatar = chatAvatar
                            )
                        }
                    },
                    extraButton = if (selectionMode || uiState.boardPanel.boards.isEmpty()) null else {
                        {
                            Icon(
                                imageVector = if (uiState.boardPanel.isExpanded) {
                                    AppIcons.KeyboardArrowUp
                                } else {
                                    AppIcons.KeyboardArrowDown
                                },
                                contentDescription = if (uiState.boardPanel.isExpanded) "收起看板" else "展开看板",
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    },
                    onExtraButtonClick = {
                        viewModel.toggleBoard()
                    },
                    actions = {
                        Row(
                            modifier = Modifier.animateContentSize()
                        ) {
                            if (selectionMode) {
                                val canBatchRecall = selectedMessages.any {
                                    !it.isRecalled && (it.isMine || uiState.isAdmin)
                                }
                                IconButton(
                                    onClick = { viewModel.recallSelectedMessages() },
                                    enabled = canBatchRecall
                                ) {
                                    AutoMirroredIcon(
                                        AppIcons.Undo,
                                        contentDescription = "撤回",
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                if (selectedMessages.size == 1) {
                                    val message = selectedMessages.firstOrNull()
                                    message?.let {
                                        if (it.content.isNotBlank() && !it.isRecalled) {
                                            IconButton(
                                                onClick = {
                                                    scope.launch {
                                                        clipboardManager.setClipEntry(
                                                            ClipEntry(
                                                                ClipData.newPlainText(
                                                                    "msg",
                                                                    it.content
                                                                )
                                                            )
                                                        )
                                                    }
                                                    Toast.makeText(
                                                        context,
                                                        "复制成功",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                    viewModel.exitSelectionMode()
                                                }
                                            ) {
                                                Icon(
                                                    AppIcons.ContentCopy,
                                                    contentDescription = "复制",
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                                IconButton(
                                    onClick = { showScreenshotSheet = true }
                                ) {
                                    Icon(
                                        AppIcons.Screenshot,
                                        contentDescription = "截图",
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            } else {
                                if (chatType == 2 && liveRoomsState.rooms.isNotEmpty()) {
                                    LiveRoomEntryButton(
                                        onClick = {
                                            showLiveRoomsSheet = true
                                            liveRoomsViewModel.refresh()
                                        }
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(CircleShape)
                                        .clickable { showMoreMenu = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    ExpressiveDropdownMenu(
                                        expanded = showMoreMenu,
                                        onDismissRequest = { showMoreMenu = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("刷新") },
                                            onClick = {
                                                showMoreMenu = false
                                                viewModel.refresh()
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    AppIcons.Refresh,
                                                    contentDescription = null
                                                )
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("搜索聊天记录") },
                                            leadingIcon = { Icon(AppIcons.Search, null) },
                                            onClick = {
                                                showMoreMenu = false
                                                ChatSearchActivity.start(
                                                    context = context,
                                                    chatId = chatId,
                                                    chatType = chatType,
                                                    chatName = chatName
                                                )
                                            }
                                        )
                                        if (chatType == 2) {
                                            DropdownMenuItem(
                                                text = { Text("我的群名称") },
                                                onClick = {
                                                    showMoreMenu = false
                                                    showEditNickNameDialog = true
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        AppIcons.DriveFileRenameOutline,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("语音通话") },
                                                onClick = {
                                                    showMoreMenu = false
                                                    liveRoomsViewModel.createRoom()
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        AppIcons.Call,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(24.dp)
                                                    )
                                                }
                                            )
                                        }
                                        DropdownMenuItem(
                                            text = { Text("会话详情") },
                                            onClick = {
                                                showMoreMenu = false
                                                ConversationDetailActivity.start(
                                                    context = context,
                                                    chatId = viewModel.chatId,
                                                    chatType = chatType,
                                                    chatName = chatName,
                                                    chatAvatar = chatAvatar
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    AppIcons.Info,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        )
                                    }
                                    Icon(
                                        imageVector = AppIcons.MoreVert,
                                        contentDescription = "更多",
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                )

                val panelShape = RoundedCornerShape(28.dp)
                val panelGlassColor = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.8f)
                val panelModifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp, vertical = 4.dp)
                    .glassControl(
                        shape = panelShape,
                        liquidBackdrop = liquidBackdrop,
                        hazeState = hazeState,
                        useGlassBar = liquidGlassEnabled,
                        isInteractive = false
                    )

                AnimatedVisibility(
                    visible = !selectionMode && uiState.boardPanel.isExpanded && uiState.boardPanel.boards.isNotEmpty(),
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Box(modifier = panelModifier) {
                        BoardPanel(
                            boards = uiState.boardPanel.boards,
                            onImageClick = { url ->
                                showMediaViewer(
                                    context = context,
                                    items = listOf(imageMediaItem(url))
                                )
                            }
                        )
                    }
                }

                AnimatedVisibility(
                    visible = uiState.locatingMessage,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically()
                ) {
                    Box(modifier = panelModifier) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "正在定位消息…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { composerHeightPx.intValue = it.height }
                    .clickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() }
                    ) {}
            ) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
                                )
                            )
                        )
                )

                AnimatedContent(
                    modifier = Modifier
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 6.dp, vertical = 8.dp)
                        .glassControl(
                            shape = RoundedCornerShape(24.dp),
                            liquidBackdrop = liquidBackdrop,
                            hazeState = hazeState,
                            useGlassBar = liquidGlassEnabled,
                            isInteractive = false
                        ),
                    targetState = selectionMode,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(200)) togetherWith
                                fadeOut(animationSpec = tween(200))
                    },
                    label = "bottom_bar_transition"
                ) { isSelectionMode ->
                    if (isSelectionMode) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .navigationBarsPadding(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            val message = selectedMessages.firstOrNull()
                            message?.let {
                                Button(
                                    onClick = {
                                        viewModel.setReplyTo(it)
                                        viewModel.exitSelectionMode()
                                    },
                                    modifier = Modifier.weight(1f),
                                    enabled = selectedMessages.size == 1 && !it.isRecalled
                                ) {
                                    Icon(AppIcons.FormatQuote, contentDescription = null)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("引用")
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                            }
                            val forwardableMessages = remember(uiState.messages, selectedMessages) {
                                uiState.messages.asReversed().filter {
                                    it in selectedMessages &&
                                        !it.isRecalled &&
                                        it.contentType != MessageItem.CONTENT_TYPE_TIP
                                }
                            }
                            TextButton(
                                onClick = {
                                    openForward(forwardableMessages)
                                },
                                enabled = forwardableMessages.isNotEmpty(),
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    AutoMirroredIcon(
                                        AppIcons.Redo,
                                        contentDescription = null
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        if (forwardableMessages.size > 1) {
                                            "转发 (${forwardableMessages.size})"
                                        } else {
                                            "转发"
                                        }
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (uiState.isGag) {
                                val gagUntilTimestamp = uiState.gagUntilTimestamp

                                val gagUntilTime = if (gagUntilTimestamp != null) {
                                    if (gagUntilTimestamp == -1L) "永久" else formatTimestamp(gagUntilTimestamp, true)
                                } else {
                                    "未知时间"
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        AppIcons.MicOff,
                                        contentDescription = null,
                                        modifier = Modifier.size(24.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "你已被禁言，直到 " + gagUntilTime,
                                        fontSize = 14.sp
                                    )
                                }
                                return@Column
                            }

                            if (uiState.isUploading) {
                                UploadProgressBar(
                                    progress = uiState.uploadProgress,
                                    imagePath = uiState.uploadImagePath ?: "",
                                    onCancel = { viewModel.cancelUpload() }
                                )
                            }

                            AnimatedVisibility(
                                visible = uiState.replyTo != null,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .height(16.dp)
                                            .background(
                                                MaterialTheme.colorScheme.primary,
                                                RoundedCornerShape(2.dp)
                                            )
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = uiState.replyTo?.senderName ?: "用户",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = uiState.replyTo?.getDisplayContent()
                                                ?: "消息",
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(
                                        onClick = { viewModel.clearReplyTo() },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            AppIcons.Close,
                                            contentDescription = "取消引用",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = uiState.editingMessage != null,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        AppIcons.Edit,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "编辑中……",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = uiState.editingMessage?.getDisplayContent()
                                            ?: "",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { viewModel.cancelEdit() },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            AppIcons.Close,
                                            contentDescription = "取消编辑",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = uiState.pendingCommandId != null,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        AppIcons.Code,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = "指令: ${uiState.pendingCommandName ?: ""}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    IconButton(
                                        onClick = { viewModel.clearPendingCommand() },
                                        modifier = Modifier.size(24.dp)
                                    ) {
                                        Icon(
                                            AppIcons.Close,
                                            contentDescription = "取消指令",
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = instructionPanel.menus.isNotEmpty() && !uiState.isRecordingVoice,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                com.juhao.murexide.ui.chat.components.BotQuickMenuBar(
                                    menus = instructionPanel.menus,
                                    onMenuClick = { menu, option ->
                                        viewModel.onBotMenuClick(menu, option)
                                    }
                                )
                            }

                            ChatComposer(
                                viewModel = viewModel,
                                chatType = chatType,
                                isSending = uiState.isSending,
                                onAddAlbumClick = { openAlbumPicker() },
                                onAddFileClick = { openFilePicker() },
                                isEmojiPanelVisible =
                                    expressions.isVisible ||
                                            pendingInputPanel == ChatInputPanel.Emoji,
                                onEmojiClick = { requestInputPanel(ChatInputPanel.Emoji) },
                                isInstructionPanelVisible =
                                    instructionPanel.isVisible ||
                                            pendingInputPanel == ChatInputPanel.Instruction,
                                onInstructionClick = {
                                    requestInputPanel(ChatInputPanel.Instruction)
                                },
                                isRecordingVoice = uiState.isRecordingVoice,
                                voiceRecordingSeconds = uiState.voiceRecordingSeconds,
                                onVoiceClick = { startVoiceRecording() },
                                onCancelRecording = { viewModel.cancelVoiceRecording() },
                                onSendRecording = { viewModel.stopVoiceRecording() },
                                onPickVoiceFile = { pickVoiceFile() },
                                onOpenFullScreen = {
                                    isMeasuringIme = false
                                    pendingInputPanel = null
                                    viewModel.hideStickerPanel()
                                    viewModel.hideInstructionPanel()
                                    showFullScreenComposer = true
                                },
                                focusRequester = inputFocusRequester,
                                onInputFocused = {
                                    if (pendingInputPanel != null) return@ChatComposer
                                    if (showMenuMsgId != null) return@ChatComposer
                                    if (expressions.isVisible) viewModel.hideStickerPanel()
                                    if (instructionPanel.isVisible) viewModel.hideInstructionPanel()
                                    pendingInputPanel = null
                                    isReturningToKeyboard = false
                                    isMeasuringIme = false
                                },
                                limitedMsgType = if (uiState.isAdmin) emptyList() else uiState.limitedMsgType,
                                accounts = sendAccounts,
                                activeAccountId = activeSendAccountId,
                                onSwitchAccount = { account ->
                                    activeSendAccountId = account.id
                                    viewModel.switchSendToken(account.token)
                                },
                                placeholder = uiState.pendingCommandHint ?: ""
                            )

                            BackHandler(
                                enabled = uiState.isRecordingVoice
                            ) {
                                viewModel.cancelVoiceRecording()
                            }

                            BackHandler(
                                enabled = pendingInputPanel != null ||
                                        expressions.isVisible ||
                                        instructionPanel.isVisible
                            ) {
                                isMeasuringIme = false
                                pendingInputPanel = null
                                focusManager.clearFocus(force = true)
                                keyboardController?.hide()
                                viewModel.hideStickerPanel()
                                viewModel.hideInstructionPanel()
                            }

                            AnimatedVisibility(
                                visible = expressions.isVisible,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                EmojiPanel(
                                    expressions = expressions.expressions,
                                    isLoading = expressions.isLoading,
                                    onExpressionClick = { expression ->
                                        viewModel.sendExpression(expression)
                                    },
                                    onStickerItemClick = { stickerItem ->
                                        viewModel.sendStickerItem(stickerItem)
                                    },
                                    onEmojiTextSelected = { emoji ->
                                        viewModel.appendEmojiToInput(emoji)
                                    },
                                    onStickerPackHeaderClick = { pack ->
                                        StickerDetailActivity.start(
                                            context = context,
                                            packId = pack.id,
                                            token = viewModel.token,
                                            currentUserId = viewModel.currentUserId
                                        )
                                    },
                                    onDeleteExpression = { id ->
                                        viewModel.deleteExpression(id)
                                    },
                                    onTopExpression = { id ->
                                        viewModel.topExpression(id)
                                    },
                                    stickerPacks = expressions.stickerPacks,
                                    modifier = Modifier.fillMaxWidth(),
                                    minHeight = DefaultInputPanelHeight,
                                    maxHeight = if (inputPanelHeightPx > 0) {
                                        with(LocalDensity.current) { inputPanelHeightPx.toDp() }
                                    } else {
                                        null
                                    },
                                    onOpenStickerStore = {
                                        showStickerStoreSheet = true
                                    },
                                    onManageStickerPacks = {
                                        StickerPackManagerActivity.start(
                                            context = context,
                                            token = viewModel.token
                                        )
                                    }
                                )
                            }

                            AnimatedVisibility(
                                visible = instructionPanel.isVisible,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                InstructionPanel(
                                    bots = instructionPanel.bots,
                                    instructions = instructionPanel.instructions,
                                    isLoading = instructionPanel.isLoading,
                                    onInstructionClick = { viewModel.onInstructionClick(it) },
                                    modifier = Modifier.fillMaxWidth(),
                                    minHeight = DefaultInputPanelHeight,
                                    maxHeight = if (inputPanelHeightPx > 0) {
                                        with(LocalDensity.current) { inputPanelHeightPx.toDp() }
                                    } else {
                                        null
                                    }
                                )
                            }


                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (liquidBackdrop != null) {
                        Modifier
                            .layerBackdrop(liquidBackdrop)
                            .materialSource(hazeState)
                    } else {
                        Modifier.materialSource(hazeState)
                    }
                )
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .background(chatBackgroundColor)
            ) {
                uiState.backgroundUrl?.takeIf { showBackground && it.isNotEmpty() }
                    ?.let { bgUrl ->
                        val bgRequest = remember(bgUrl, legacyBackgroundBlurPx) {
                            ImageRequest.Builder(context)
                                .data(bgUrl)
                                .apply {
                                    if (bgUrl.contains("jwznb.com")) {
                                        setHeader("Referer", "https://myapp.jwznb.com")
                                    }
                                    if (legacyBackgroundBlurPx > 0f) {
                                        transformations(ChatBackgroundBlurTransformation(legacyBackgroundBlurPx))
                                    }
                                }
                                .build()
                        }
                        AsyncImage(
                            model = bgRequest,
                            contentDescription = null,
                            modifier = Modifier
                                .fillMaxSize()
                                .alpha(backgroundOpacity)
                                .then(
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && backgroundBlur > 0f) {
                                        Modifier.blurBackground(backgroundBlur.dp, BlurredEdgeTreatment.Rectangle)
                                    } else {
                                        Modifier
                                    }
                                ),
                            contentScale = ContentScale.Crop
                        )
                    }
            }

            if (uiState.error != null && uiState.messages.isEmpty()) {
                EmptyPlaceholder(
                    icon = AppIcons.Warning,
                    title = "加载失败",
                    subtitle = uiState.error ?: "未知错误",
                    modifier = Modifier.padding(top = innerPadding.calculateTopPadding()),
                    primaryButton = {
                        Button(onClick = { viewModel.refresh() }) {
                            Text("重试")
                        }
                    }
                )
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { listHeightPx.intValue = it.height },
                    reverseLayout = true,
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = innerPadding.calculateBottomPadding()
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(
                        items = displayItems,
                        key = { _, item -> item.message.msgId },
                        contentType = { _, item -> item.message.contentType }
                    ) { _, item ->
                        val message = item.message
                        val animateEnter = remember(message.msgId) {
                            viewModel.consumeFreshMessage(message.msgId)
                        }

                        MessageBubble(
                            modifier = Modifier.animateItem(
                                fadeInSpec = null,
                                placementSpec = tween(220, easing = FastOutSlowInEasing),
                                fadeOutSpec = tween(120)
                            ),
                            animateEnter = animateEnter,
                            message = message,
                            roleLabel = item.roleLabel,
                            senderRemarks = uiState.senderRemarks,
                            onRecall = { viewModel.showRecallDialog(message.msgId) },
                            onEdit = { viewModel.startEditMessage(message) },
                            onReply = { viewModel.setReplyTo(message) },
                            onForward = { openForward(listOf(message)) },
                            onRepeat = { viewModel.repeatMessage(message) },
                            onLiveClick = { msg -> liveRoomsViewModel.joinLiveMessage(msg) },
                            onQuoteClick = { quotedMessage ->
                                val quoteMsgId = quotedMessage.quoteMsgId
                                if (!quoteMsgId.isNullOrBlank()) {
                                    showMenuMsgId = null
                                    quoteJumpJob?.cancel()
                                    quoteJumpJob = scope.launch {
                                        if (viewModel.loadQuotedMessage(quoteMsgId)) {
                                            val targetIndex =
                                                withTimeoutOrNull(2_000.milliseconds) {
                                                    snapshotFlow {
                                                        displayItems.indexOfFirst {
                                                            it.message.msgId == quoteMsgId
                                                        }
                                                    }.first { it >= 0 }
                                                }
                                            if (targetIndex != null) {
                                                listState.animateScrollToCenteredItem(
                                                    targetIndex
                                                )
                                                highlightedMessageId = quoteMsgId
                                                highlightRequest++
                                            }
                                        }
                                    }
                                }
                            },
                            isAdmin = uiState.isAdmin,
                            isLastFromSender = item.isLastFromSender,
                            isFirstFromSender = item.isFirstFromSender,
                            drawAvatar = false,
                            swipeToReplyEnabled = swipeToReplyEnabled,
                            showTags = showMsgTagsSetting,
                            showMyBubbleAvatarSetting = showMyBubbleAvatarSetting,
                            bubbleOpacity = bubbleOpacity,
                            avatarThemeEnabled = bubbleAvatarTheme,
                            bubbleCornerRadius = bubbleCornerRadius,
                            isSelectionMode = selectionMode,
                            isSelected = message in selectedMessages,
                            onLongPress = { msg -> viewModel.enterSelectionMode(msg) },
                            onClickInSelectionMode = { msg ->
                                viewModel.toggleMessageSelection(
                                    msg
                                )
                            },
                            showMenu = showMenuMsgId == message.msgId && !selectionMode,
                            showMenuMsgId = showMenuMsgId,
                            showMenuChanged = { msgId ->
                                if (!selectionMode) {
                                    if (msgId != null) {
                                        focusManager.clearFocus(force = true)
                                        keyboardController?.hide()
                                    }
                                    showMenuMsgId = msgId
                                }
                            },
                            onImageClick = { msg ->
                                if (!selectionMode) {
                                    when (msg.contentType) {
                                        MessageItem.CONTENT_TYPE_IMAGE,
                                        MessageItem.CONTENT_TYPE_VIDEO -> {
                                            buildChatMediaGallery(
                                                messages = uiState.messages,
                                                selectedMessageId = msg.msgId
                                            )?.let { gallery ->
                                                showMediaViewer(
                                                    context = context,
                                                    items = gallery.entries.map { entry ->
                                                        when (entry.kind) {
                                                            ChatMediaKind.IMAGE -> imageMediaItem(
                                                                url = entry.url,
                                                                messageId = entry.messageId,
                                                                sequence = entry.sequence
                                                            )
                                                            ChatMediaKind.VIDEO -> videoMediaItem(
                                                                url = entry.url,
                                                                messageId = entry.messageId,
                                                                sequence = entry.sequence
                                                            )
                                                        }
                                                    },
                                                    initialIndex = gallery.initialIndex,
                                                    pagination = MediaViewerPagination(chatId, chatType)
                                                )
                                            }
                                        }
                                        MessageItem.CONTENT_TYPE_STICKER -> {
                                            val packId = msg.stickerPackId
                                            if (packId != null && packId != 0L) {
                                                val stickerUrl = resolveStickerMessageUrl(
                                                    imageUrl = msg.imageUrl,
                                                    stickerUrl = msg.stickerUrl
                                                )
                                                StickerDetailActivity.start(
                                                    context = context,
                                                    packId = packId,
                                                    token = viewModel.token,
                                                    currentUserId = viewModel.currentUserId,
                                                    stickerUrl = stickerUrl
                                                )
                                            } else {
                                                resolveStickerMessageUrl(
                                                    imageUrl = msg.imageUrl,
                                                    stickerUrl = msg.stickerUrl
                                                )?.let { url ->
                                                    showMediaViewer(
                                                        context = context,
                                                        items = listOf(imageMediaItem(url))
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    viewModel.toggleMessageSelection(msg)
                                }
                            },
                            onMarkdownImageClick = { url ->
                                showMediaViewer(
                                    context = context,
                                    items = listOf(imageMediaItem(url))
                                )
                            },
                            downloadProgress = downloadingFiles[message.msgId],
                            isDownloaded = message.msgId in uiState.downloadedFiles,
                            onDownloadClick = { msg ->
                                when {
                                    selectionMode -> viewModel.toggleMessageSelection(msg)
                                    downloadingFiles.containsKey(msg.msgId) -> viewModel.cancelDownload(msg.msgId)
                                    msg.msgId in uiState.downloadedFiles -> viewModel.openDownloadedFile(msg, context)
                                    else -> startDownload(msg)
                                }
                            },
                            onButtonClick = { msg, button ->
                                if (!selectionMode) {
                                    viewModel.onButtonClick(msg, button)
                                } else {
                                    viewModel.toggleMessageSelection(msg)
                                }
                            },
                            onEditIconClick = { msgId ->
                                currentMsgHistoryToShow = msgId
                            },
                            isHighlighted = highlightedMessageId == message.msgId,
                            onCreateExpression = {
                                viewModel.createExpression(it)
                            }
                        )
                        
                        if (unreadDividerMsgId != null && message.msgId == unreadDividerMsgId) {
                            LaunchedEffect(Unit) {
                                hasJumpedToUnread = true
                            }
                            UnreadDivider()
                        }
                    }

                    if (uiState.isLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                AppLoadingIndicator()
                            }
                        }
                    }
                }

                FloatingAvatarsLayer(
                    listState = listState,
                    items = displayItems,
                    listHeightPx = listHeightPx,
                    composerHeightPx = composerHeightPx,
                    showMyAvatar = showMyBubbleAvatarSetting,
                    dividerMsgId = unreadDividerMsgId,
                    onAvatarClick = { message ->
                        viewModel.closeAvatarMenu()
                        ConversationDetailActivity.start(
                            context = context,
                            chatId = message.senderId,
                            chatType = message.senderType,
                            chatName = message.senderName,
                            chatAvatar = message.senderAvatar
                        )
                    },
                    onAvatarLongClick = { message ->
                        viewModel.toggleAvatarMenu(message)
                    },
                    menuTargetMsgId = avatarMenuState.target?.msgId,
                    onAvatarMenuDismiss = { msgId -> viewModel.closeAvatarMenu(msgId) },
                    avatarMenuContent = { message ->
                        val member = avatarMenuState.member?.takeIf { it.userId == message.senderId }
                        val isSelf = message.senderId == viewModel.currentUserId
                        val isBot = message.senderType == 3
                        val targetPermission = member?.permissionLevel ?: when {
                            message.senderId == uiState.ownerId -> 100
                            message.senderId in uiState.adminIds -> 2
                            else -> 0
                        }
                        val canManage = chatType == 2 &&
                                uiState.permissionLevel >= 2 &&
                                targetPermission != 100 &&
                                !isSelf &&
                                !isBot
                        val canSetAdmin = chatType == 2 &&
                                uiState.permissionLevel == 100 &&
                                targetPermission != 100 &&
                                !isSelf &&
                                !isBot
                        val canMention = chatType == 2 &&
                                !message.isMine
                        AvatarActionMenuContent(
                            message = message,
                            canMention = canMention,
                            canManage = canManage,
                            canSetAdmin = canSetAdmin,
                            isTargetAdmin = targetPermission == 2,
                            isGagged = member?.isGag == true,
                            isLoadingMember = avatarMenuState.isLoadingMember,
                            canReport = !isBot,
                            onProfile = {
                                viewModel.closeAvatarMenu()
                                ConversationDetailActivity.start(
                                    context = context,
                                    chatId = message.senderId,
                                    chatType = message.senderType,
                                    chatName = message.senderName,
                                    chatAvatar = message.senderAvatar
                                )
                            },
                            onMention = {
                                viewModel.closeAvatarMenu()
                                viewModel.mentionUser(message.senderId, message.senderName)
                            },
                            onGagToggle = { viewModel.requestAvatarGag() },
                            onAdminToggle = { viewModel.requestAvatarAdminToggle() },
                            onReport = {
                                viewModel.closeAvatarMenu()
                                reportMessage = message
                            }
                        )
                    },
                    modifier = Modifier
                        .matchParentSize()
                        .clipToBounds()
                )

                AnimatedVisibility(
                    visible = showUnreadJumpButton && !hasJumpedToUnread,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(
                            top = innerPadding.calculateTopPadding() + 12.dp,
                            end = 12.dp
                        )
                ) {
                    BadgedBox(
                        badge = {
                            Badge(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ) {
                                val unread = viewModel.getOpenedUnreadCount()
                                Text(
                                    text = if (unread > 99) "99+" else unread.toString(),
                                    fontSize = 10.sp
                                )
                            }
                        }
                    ) {
                        SmallFloatingActionButton(
                            onClick = {
                                if (viewModel.shouldConfirmUnreadJump()) {
                                    jumpConfirmVisible = true
                                } else {
                                    scope.launch {
                                        viewModel.jumpToUnread { current, total ->
                                            jumpProgress = current to total
                                        }
                                        jumpProgress = null
                                        val target = viewModel.getJumpTargetIndex()
                                        if (target >= 0) {
                                            listState.animateScrollToItem(target)
                                        }
                                        hasJumpedToUnread = true
                                        liveUnreadCount = 0
                                    }
                                }
                            },
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = AppIcons.ArrowUpward,
                                contentDescription = "跳转到未读消息",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }

                AnimatedScrollToBottomButton(
                    visible = showScrollToBottom || uiState.hasNewer,
                    unreadCount = liveUnreadCount,
                    loadNewerMode = uiState.hasNewer && !showScrollToBottom,
                    onClick = {
                        if (showScrollToBottom) {
                            scrollToBottom()
                        } else if (uiState.hasNewer) {
                            viewModel.loadNewer()
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .offset {
                            IntOffset(0, -composerHeightPx.intValue)
                        }
                )
            }
        }
    }

    AnimatedVisibility(
        visible = showFullScreenComposer,
        enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 6 },
        exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 6 }
    ) {
        val fullComposerState by viewModel.composerState.collectAsStateWithLifecycle()
        val effectiveLimitedMsgType = if (uiState.isAdmin) emptyList() else uiState.limitedMsgType
        val contextTitle = when {
            uiState.editingMessage != null -> "编辑消息"
            uiState.pendingCommandId != null -> "指令：${uiState.pendingCommandName.orEmpty()}"
            uiState.replyTo != null -> "回复 ${uiState.replyTo?.senderName ?: "用户"}"
            else -> "全屏编辑"
        }
        val contextSubtitle = when {
            uiState.editingMessage != null -> uiState.editingMessage?.getDisplayContent()
            uiState.replyTo != null -> uiState.replyTo?.getDisplayContent()
            else -> null
        }
        FullScreenComposerOverlay(
            inputText = fullComposerState.text,
            inputSelectionStart = fullComposerState.selectionStart,
            inputSelectionEnd = fullComposerState.selectionEnd,
            mentions = fullComposerState.mentions,
            sendType = fullComposerState.sendType,
            isSending = uiState.isSending,
            chatType = chatType,
            limitedMsgType = effectiveLimitedMsgType,
            contextBannerTitle = contextTitle,
            contextBannerSubtitle = contextSubtitle,
            placeholder = uiState.pendingCommandHint ?: "",
            onSendTypeChange = viewModel::setSendType,
            onTextChange = { text, mentions, selectionStart, selectionEnd ->
                viewModel.updateInputText(
                    text = text,
                    mentions = mentions,
                    selectionStart = selectionStart,
                    selectionEnd = selectionEnd
                )
            },
            onMentionTriggered = { position ->
                if (chatType == 2) viewModel.showMentionPicker(position)
            },
            onSendClick = { viewModel.sendMessage() },
            onCancelSend = viewModel::cancelSend,
            onDismiss = { showFullScreenComposer = false }
        )
    }
    }

    if (uiState.mentionPicker.isVisible) {
        GroupMemberSheet(
            title = "选择要@的成员",
            members = uiState.groupMembers.members,
            isLoading = uiState.groupMembers.isLoading,
            hasMore = uiState.groupMembers.hasMore,
            onLoadMore = { viewModel.loadGroupMembers() },
            onMemberClick = { member -> viewModel.selectMention(member) },
            onDismiss = { viewModel.hideMentionPicker() },
            searchQuery = uiState.mentionPicker.keyword,
            onSearchChange = { viewModel.searchMentionMembers(it) }
        )
    }

    MemberManagementDialogs(
        kickTarget = null,
        gagTarget = memberActionState.gagTarget,
        adminTarget = memberActionState.adminTarget,
        showKickConfirm = false,
        showGagDialog = memberActionState.showGagDialog,
        showAdminConfirm = memberActionState.showAdminConfirm,
        onDismiss = viewModel::dismissMemberActionDialogs,
        onConfirmKick = {},
        onConfirmGag = viewModel::confirmGagMember,
        onConfirmAdminToggle = viewModel::confirmAdminToggle
    )

    reportMessage?.let { target ->
        ReportDialog(
            token = viewModel.token,
            chatId = target.senderId,
            chatType = target.senderType.takeIf { it > 0 } ?: 1,
            chatName = target.senderName.ifBlank { "用户" },
            onDismiss = { reportMessage = null },
            onSuccess = {
                reportMessage = null
                Toast.makeText(context, "举报已提交，感谢你的反馈", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (recallDialog.isOpen) {
        val batchCount = recallDialog.batchMsgIds.size
        AlertDialog(
            onDismissRequest = {
                if (!recallDialog.isSubmitting) viewModel.hideRecallDialog()
            },
            title = { Text(if (batchCount > 1) "批量撤回消息" else "撤回消息") },
            text = {
                Text(
                    if (batchCount > 1) {
                        "确定要撤回选中的 $batchCount 条消息吗？"
                    } else {
                        "确定要撤回这条消息吗？"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.recallMessage() },
                    enabled = !recallDialog.isSubmitting
                ) {
                    Text(if (recallDialog.isSubmitting) "撤回中…" else "确定")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.hideRecallDialog() },
                    enabled = !recallDialog.isSubmitting
                ) {
                    Text("取消")
                }
            }
        )
    }

    instructionForm?.let { item ->
        InstructionFormDialog(
            item = item,
            onDismiss = { viewModel.dismissInstructionForm() },
            onSubmit = { formJson -> viewModel.submitInstructionForm(item, formJson) }
        )
    }

    if (showStickerStoreSheet) {
        com.juhao.murexide.ui.sticker.StickerStoreBottomSheet(
            token = viewModel.token,
            currentUserId = viewModel.currentUserId,
            collectedPackIds = remember(expressions.stickerPacks) {
                expressions.stickerPacks.map { it.id }.toSet()
            },
            onDismiss = { showStickerStoreSheet = false },
            onPackAdded = { viewModel.refreshStickerData() }
        )
    }

    val conversationDetailRepository = ConversationDetailRepository()

    if (showEditNickNameDialog) {
        val nicknameState = rememberSyncedTextFieldState(
            value = uiState.myGroupNickname ?: "",
            onValueChange = viewModel::updateNickName
        )
        AlertDialog(
            onDismissRequest = { showEditNickNameDialog = false },
            icon = { Icon(AppIcons.DriveFileRenameOutline, contentDescription = null) },
            title = { Text("我的群名称") },
            text = {
                OutlinedTextField(
                    state = nicknameState,
                    label = { Text("群名称（为空复原）") },
                    lineLimits = TextFieldLineLimits.SingleLine,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showEditNickNameDialog = false
                    scope.launch {
                        conversationDetailRepository.editMyGroupNickname(
                            viewModel.token,
                            chatId,
                            uiState.myGroupNickname ?: ""
                        ).onSuccess {
                            Toast.makeText(context, "修改成功", Toast.LENGTH_SHORT).show()
                        }.onFailure {
                            Toast.makeText(context, "修改失败", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditNickNameDialog = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun UnreadDivider(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
        )
        Text(
            text = "以下为新消息",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        HorizontalDivider(
            modifier = Modifier.weight(1f),
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
        )
    }
}


@Composable
private fun LiveRoomEntryButton(
    onClick: () -> Unit
) {
    val transition = rememberInfiniteTransition(label = "live_wave")
    val scales = listOf(0, 140, 280).mapIndexed { index, delayMillis ->
        transition.animateFloat(
            initialValue = 0.4f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(
                    durationMillis = 700,
                    delayMillis = delayMillis,
                    easing = LinearEasing
                ),
                repeatMode = RepeatMode.Reverse
            ),
            label = "live_bar_$index"
        )
    }
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            scales.forEach { scale ->
                Box(
                    modifier = Modifier
                        .size(width = 3.dp, height = 16.dp)
                        .graphicsLayer { scaleY = scale.value }
                        .clip(RoundedCornerShape(999.dp))
                        .background(Color.White)
                )
            }
        }
    }
}
