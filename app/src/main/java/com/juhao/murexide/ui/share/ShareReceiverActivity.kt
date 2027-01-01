package com.juhao.murexide.ui.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.juhao.murexide.MainActivity
import com.juhao.murexide.MyApplication
import com.juhao.murexide.data.ContactGroup
import com.juhao.murexide.data.ConversationItem
import com.juhao.murexide.data.MessageContent
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.StickyItem
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.repository.ConversationRepository
import com.juhao.murexide.repository.ForwardReceiveRequest
import com.juhao.murexide.repository.FriendRepository
import com.juhao.murexide.repository.MessageRepository
import com.juhao.murexide.ui.chat.ChatActivity
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.Avatar
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon
import com.juhao.murexide.ui.theme.MurexideTheme
import com.juhao.murexide.ui.theme.UiCache
import com.juhao.murexide.utils.QiniuUploader
import com.juhao.murexide.utils.splitfile.SplitFileTransfer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext

sealed class SharePayload {
    data class Text(
        val text: String,
        val isHtml: Boolean = false
    ) : SharePayload()
    data class Images(val uris: List<Uri>) : SharePayload()
    data class Video(val uri: Uri) : SharePayload()
    data class File(val uri: Uri) : SharePayload()
    data class Multiple(val items: List<SharePayload>) : SharePayload()
}

private enum class ShareTargetFilter(val label: String, val chatType: Int?) {
    ALL("全部", null),
    GROUP("群聊", 2),
    USER("私聊", 1),
    BOT("机器人", 3)
}

private data class ShareTarget(
    val chatId: String,
    val chatType: Int,
    val chatName: String,
    val chatAvatar: String
)

private data class SharedMessage(
    val msgId: String,
    val chatType: Int
)

private data class ShareDispatchResult(
    val succeededTargets: List<ShareTarget>,
    val failedTargets: List<ShareTarget>,
    val firstShared: Boolean,
    val error: String?
) {
    val allSuccess: Boolean
        get() = firstShared && failedTargets.isEmpty()
}

private fun conversationKey(chatType: Int, chatId: String): String = "$chatType:$chatId"

class ShareReceiverActivity : ComponentActivity() {

    private val payloadState = mutableStateOf<SharePayload?>(null)
    private val accountIdState = mutableStateOf<String?>(null)
    private val tokenState = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val payload = parseIntent(intent)
        if (payload == null) {
            finish()
            return
        }
        payloadState.value = payload

        lifecycleScope.launch {
            val app = application as? MyApplication
            app?.awaitStartup()
            app?.checkAppLock(this@ShareReceiverActivity)
            val account = AccountStorage.getInstance(this@ShareReceiverActivity)
                .getCurrentUserInfo()
            if (account == null || account.token.isBlank()) {
                finish()
                return@launch
            }
            accountIdState.value = account.id
            tokenState.value = account.token
        }

        setContent {
            // Disable window backdrop/RenderEffect when hosted inside another app's task
            // to avoid rendering stalls on Android 12+ system share transitions.
            MurexideTheme(windowBackdrop = false) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val currentPayload = payloadState.value
                    val accountId = accountIdState.value
                    val token = tokenState.value
                    if (currentPayload != null && accountId != null && token != null) {
                        ShareTargetScreen(
                            payload = currentPayload,
                            accountId = accountId,
                            token = token,
                            onDismiss = { finish() }
                        )
                    } else {
                        CenterLoading()
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val payload = parseIntent(intent)
        if (payload != null) {
            payloadState.value = payload
        } else {
            finish()
        }
    }

    private fun parseIntent(intent: Intent): SharePayload? = when (intent.action) {
        Intent.ACTION_SEND -> parseSingle(intent)
        Intent.ACTION_SEND_MULTIPLE -> parseMultiple(intent)
        else -> null
    }

    private fun extractSharedText(intent: Intent): Pair<String, Boolean>? {
        val type = intent.type.orEmpty()
        val htmlExtra = intent.getStringExtra(Intent.EXTRA_HTML_TEXT)?.takeIf { it.isNotBlank() }
        val textExtra = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()?.takeIf { it.isNotBlank() }
            ?: intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }
        val clipText = runCatching {
            val clip = intent.clipData ?: return@runCatching null
            buildString {
                for (i in 0 until clip.itemCount) {
                    val part = clip.getItemAt(i)?.coerceToText(this@ShareReceiverActivity)?.toString()
                    if (!part.isNullOrBlank()) {
                        if (isNotEmpty()) append('\n')
                        append(part)
                    }
                }
            }.takeIf { it.isNotBlank() }
        }.getOrNull()
        val subjectExtra = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }

        return when {
            type == "text/html" && !htmlExtra.isNullOrBlank() -> htmlExtra to true
            type == "text/html" && !textExtra.isNullOrBlank() -> textExtra to true
            !textExtra.isNullOrBlank() -> textExtra to false
            !clipText.isNullOrBlank() -> clipText to false
            !htmlExtra.isNullOrBlank() -> htmlExtra to true
            !subjectExtra.isNullOrBlank() -> subjectExtra to false
            else -> null
        }
    }

    private fun parseSingle(intent: Intent): SharePayload? {
        val type = intent.type.orEmpty()
        @Suppress("DEPRECATION")
        val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        } ?: runCatching {
            intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        }.getOrNull()

        val sharedText = extractSharedText(intent)

        return when {
            type.startsWith("text/") && sharedText != null ->
                SharePayload.Text(sharedText.first, isHtml = sharedText.second)
            type.startsWith("image/") && uri != null -> SharePayload.Images(listOf(uri))
            type.startsWith("video/") && uri != null -> SharePayload.Video(uri)
            uri != null -> SharePayload.File(uri)
            sharedText != null -> SharePayload.Text(sharedText.first, isHtml = sharedText.second)
            else -> null
        }
    }

    private fun parseMultiple(intent: Intent): SharePayload? {
        @Suppress("DEPRECATION")
        val uris: List<Uri>? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
        }
        val type = intent.type.orEmpty()
        if (uris.isNullOrEmpty()) {
            val sharedText = extractSharedText(intent)
            return sharedText?.let { SharePayload.Text(it.first, isHtml = it.second) }
        }

        return when {
            type.startsWith("image/") -> SharePayload.Images(uris)
            type.startsWith("video/") && uris.size == 1 -> SharePayload.Video(uris.first())
            else -> SharePayload.Multiple(uris.map { SharePayload.File(it) })
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareTargetScreen(
    payload: SharePayload,
    accountId: String,
    token: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val settingsStorage = remember { SettingsStorage(context.applicationContext) }
    val bigScreenEnabled by settingsStorage.bigScreenFlow.collectAsStateWithLifecycle(initialValue = true)
    val isBigScreenMode = configuration.screenWidthDp >= 600 && bigScreenEnabled
    val mainHandler = remember { Handler(Looper.getMainLooper()) }

    // CRITICAL: remember Room Flow instances per accountId so recompositions
    // never recreate SQLite queries on every animation/input frame.
    val cachedConversationsFlow = remember(accountId) {
        LocalCache.observeConversations(accountId)
    }
    val cachedStickyFlow = remember(accountId) {
        LocalCache.observeSticky(accountId)
    }
    val cachedConversations by cachedConversationsFlow
        .collectAsStateWithLifecycle(initialValue = emptyList<ConversationItem>())
    val cachedSticky by cachedStickyFlow
        .collectAsStateWithLifecycle(initialValue = emptyList<StickyItem>())

    val uiCachedConversations by UiCache.conversation
    val uiCachedSticky by UiCache.stickyConversations

    var remoteConversations by remember(accountId) { mutableStateOf<List<ConversationItem>>(emptyList()) }
    var remoteSticky by remember(accountId) { mutableStateOf<List<StickyItem>>(emptyList()) }
    var addressBookGroups by remember(accountId) { mutableStateOf<List<ContactGroup>>(emptyList()) }
    var loadingRemote by remember(accountId) { mutableStateOf(true) }
    var reloadTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(accountId, token, reloadTick) {
        loadingRemote = true
        val convRepo = ConversationRepository()
        val friendRepo = FriendRepository()
        try {
            supervisorScope {
                val convDeferred = async {
                    convRepo.getConversationList(token).getOrNull()
                }
                val stickyDeferred = async {
                    convRepo.getStickyList(token, accountId).getOrNull()
                }
                val bookDeferred = async {
                    friendRepo.getAddressBook(token).getOrNull()
                }
                convDeferred.await()?.let { list ->
                    remoteConversations = list
                }
                stickyDeferred.await()?.let { list ->
                    remoteSticky = list
                }
                bookDeferred.await()?.let { groups ->
                    addressBookGroups = groups
                }
            }
        } catch (_: CancellationException) {
            // Cancelled when Activity closes or reloads
        } catch (_: Throwable) {
            // Keep cached/partial results without blocking UI
        } finally {
            loadingRemote = false
        }
    }

    val allTargets = remember(
        remoteConversations,
        cachedConversations,
        uiCachedConversations,
        remoteSticky,
        cachedSticky,
        uiCachedSticky,
        addressBookGroups
    ) {
        mergeShareTargets(
            remoteConversations = remoteConversations,
            cachedConversations = cachedConversations,
            uiCachedConversations = uiCachedConversations,
            stickyItems = remoteSticky.ifEmpty { cachedSticky.ifEmpty { uiCachedSticky } },
            contactGroups = addressBookGroups
        )
    }

    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(ShareTargetFilter.ALL) }
    var selectedKeys by remember { mutableStateOf<List<String>>(emptyList()) }
    var sending by remember { mutableStateOf(false) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var progressText by remember { mutableStateOf("") }
    var shareResult by remember { mutableStateOf<ShareDispatchResult?>(null) }

    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 150),
        label = "share_progress"
    )

    val filtered = remember(allTargets, query, selectedFilter) {
        val typeFiltered = selectedFilter.chatType?.let { targetType ->
            allTargets.filter { it.chatType == targetType }
        } ?: allTargets
        if (query.isBlank()) {
            typeFiltered
        } else {
            val keyword = query.trim()
            typeFiltered.filter { item ->
                item.displayName.contains(keyword, ignoreCase = true) ||
                    item.name.contains(keyword, ignoreCase = true) ||
                    item.chatId.contains(keyword, ignoreCase = true)
            }
        }
    }

    val targetsByKey = remember(allTargets) {
        allTargets.associateBy { conversationKey(it.chatType, it.chatId) }
    }
    val selectedConversations = remember(selectedKeys, targetsByKey) {
        selectedKeys.mapNotNull { targetsByKey[it] }
    }

    val cancelActiveSend: () -> Unit = {
        activeJob?.cancel()
        activeJob = null
        sending = false
        progress = 0f
        progressText = ""
    }

    DisposableEffect(Unit) {
        onDispose {
            activeJob?.cancel()
        }
    }

    BackHandler(enabled = sending) {
        cancelActiveSend()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (selectedConversations.isEmpty()) "分享到"
                        else "分享到（${selectedConversations.size}）"
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            if (sending) {
                                cancelActiveSend()
                            } else {
                                onDismiss()
                            }
                        },
                        modifier = Modifier.testTag("share_close_button")
                    ) {
                        AutoMirroredIcon(AppIcons.ArrowBack, contentDescription = "取消")
                    }
                }
            )
        },
        bottomBar = {
            if (sending) {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = progressText.ifBlank { "正在分享…" },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.width(4.dp))
                            TextButton(
                                onClick = cancelActiveSend,
                                modifier = Modifier.testTag("share_cancel_send_button")
                            ) {
                                Text("取消")
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        LinearProgressIndicator(
                            progress = { animatedProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    }
                }
            } else if (selectedConversations.isNotEmpty()) {
                Surface(tonalElevation = 3.dp) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Text(
                            text = if (selectedConversations.size == 1) {
                                "将分享到「${selectedConversations.first().displayName}」"
                            } else if (payload is SharePayload.Text) {
                                "将依次发送到所选的 ${selectedConversations.size} 个会话"
                            } else {
                                "先分享到「${selectedConversations.first().displayName}」，再转发到其余 ${selectedConversations.size - 1} 个会话"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                if (sending) return@Button
                                val targets = selectedConversations.map {
                                    ShareTarget(
                                        chatId = it.chatId,
                                        chatType = it.chatType,
                                        chatName = it.displayName,
                                        chatAvatar = it.avatarUrl
                                    )
                                }
                                if (targets.isEmpty()) return@Button
                                sending = true
                                progress = 0f
                                progressText = if (payload.hasUpload()) {
                                    "正在上传到「${targets.first().chatName}」…"
                                } else {
                                    "正在发送到「${targets.first().chatName}」…"
                                }
                                activeJob = ShareDispatcher.dispatch(
                                    context = context,
                                    token = token,
                                    payload = payload,
                                    targets = targets,
                                    onProgress = { value, text ->
                                        mainHandler.post {
                                            if (sending) {
                                                progress = value
                                                progressText = text
                                            }
                                        }
                                    },
                                    onComplete = { result ->
                                        activeJob = null
                                        sending = false
                                        progress = 0f
                                        progressText = ""
                                        shareResult = result
                                    },
                                    onCancel = {
                                        activeJob = null
                                        sending = false
                                        progress = 0f
                                        progressText = ""
                                    }
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("share_confirm_button")
                        ) {
                            Icon(
                                AppIcons.Send,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("分享到 ${selectedConversations.size} 个会话")
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (payload is SharePayload.Text) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = payload.text.trim(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                enabled = !sending,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp)
                    .testTag("share_search_input"),
                placeholder = { Text("搜索会话、群聊或好友…") },
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                leadingIcon = {
                    Icon(AppIcons.Search, contentDescription = null)
                },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { query = "" }, enabled = !sending) {
                            Icon(AppIcons.Close, contentDescription = "清除")
                        }
                    }
                }
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                items(ShareTargetFilter.entries, key = { it.name }) { filter ->
                    FilterChip(
                        selected = selectedFilter == filter,
                        onClick = { if (!sending) selectedFilter = filter },
                        enabled = !sending,
                        label = { Text(filter.label) },
                        modifier = Modifier.testTag("share_filter_${filter.name.lowercase()}")
                    )
                }
            }

            when {
                allTargets.isEmpty() && loadingRemote -> CenterLoading()
                allTargets.isEmpty() -> {
                    Box(Modifier.fillMaxSize(), Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("暂无可分享的会话", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            OutlinedButton(onClick = { reloadTick += 1 }) {
                                Text("重新加载")
                            }
                        }
                    }
                }
                filtered.isEmpty() -> CenterHint("未找到相关会话")
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        items(filtered, key = { conversationKey(it.chatType, it.chatId) }) { conversation ->
                            val key = conversationKey(conversation.chatType, conversation.chatId)
                            ShareTargetItem(
                                conversation = conversation,
                                selected = key in selectedKeys,
                                enabled = !sending,
                                onClick = {
                                    if (sending) return@ShareTargetItem
                                    selectedKeys = if (key in selectedKeys) {
                                        selectedKeys - key
                                    } else {
                                        selectedKeys + key
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    shareResult?.let { result ->
        val first = result.succeededTargets.firstOrNull()
        val message = when {
            result.allSuccess -> {
                if (result.succeededTargets.size > 1) {
                    "已成功分享到「${first?.chatName.orEmpty()}」等 ${result.succeededTargets.size} 个会话"
                } else {
                    "已分享给「${first?.chatName.orEmpty()}」"
                }
            }
            result.firstShared -> {
                "已分享给 ${result.succeededTargets.size} 个会话，其余 ${result.failedTargets.size} 个会话失败：${result.error?.takeIf { it.isNotBlank() } ?: "未知错误"}"
            }
            else -> {
                "分享失败：${result.error?.takeIf { it.isNotBlank() } ?: "未知错误"}"
            }
        }
        AlertDialog(
            onDismissRequest = {
                shareResult = null
                if (result.firstShared) onDismiss()
            },
            title = {
                Text(
                    when {
                        result.allSuccess -> "分享成功"
                        result.firstShared -> "部分分享成功"
                        else -> "分享失败"
                    }
                )
            },
            text = { Text(message) },
            confirmButton = {
                if (first != null) {
                    TextButton(
                        onClick = {
                            shareResult = null
                            if (isBigScreenMode) {
                                MainActivity.openConversationInBigScreen(
                                    context = context,
                                    chatId = first.chatId,
                                    chatType = first.chatType,
                                    chatName = first.chatName,
                                    chatAvatar = first.chatAvatar
                                )
                            } else {
                                val chatIntent = Intent(context, ChatActivity::class.java).apply {
                                    putExtra("chat_id", first.chatId)
                                    putExtra("chat_type", first.chatType)
                                    putExtra("chat_name", first.chatName)
                                    putExtra("chat_avatar", first.chatAvatar)
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                                context.startActivity(chatIntent)
                            }
                            onDismiss()
                        }
                    ) {
                        Text("打开会话")
                    }
                } else {
                    TextButton(onClick = { shareResult = null }) {
                        Text("确定")
                    }
                }
            },
            dismissButton = {
                if (result.firstShared) {
                    TextButton(
                        onClick = {
                            shareResult = null
                            onDismiss()
                        }
                    ) {
                        Text("回到原应用")
                    }
                }
            }
        )
    }
}

private fun mergeShareTargets(
    remoteConversations: List<ConversationItem>,
    cachedConversations: List<ConversationItem>,
    uiCachedConversations: List<ConversationItem>,
    stickyItems: List<StickyItem>,
    contactGroups: List<ContactGroup>
): List<ConversationItem> {
    val merged = LinkedHashMap<String, ConversationItem>()

    // 1. Live recent conversations first, then Room cache, then in-memory UiCache
    val conversationSources = listOf(remoteConversations, cachedConversations, uiCachedConversations)
    for (source in conversationSources) {
        for (item in source) {
            if (item.chatId.isBlank() || item.chatType !in 1..3) continue
            val key = conversationKey(item.chatType, item.chatId)
            if (key !in merged) {
                merged[key] = item
            }
        }
    }

    // 2. Sticky conversations not already present
    for (sticky in stickyItems) {
        if (sticky.chatId.isBlank() || sticky.chatType !in 1..3) continue
        val key = conversationKey(sticky.chatType, sticky.chatId)
        if (key !in merged) {
            merged[key] = ConversationItem(
                chatId = sticky.chatId,
                chatType = sticky.chatType,
                name = sticky.chatName.ifBlank { sticky.chatId },
                remark = null,
                chatContent = defaultSubtitleForChatType(sticky.chatType),
                timestampMs = 0L,
                avatarUrl = sticky.avatarUrl,
                certificationLevel = sticky.certificationLevel
            )
        }
    }

    // 3. Full address book (all joined groups, friends, and bots)
    for (group in contactGroups) {
        for (contact in group.contacts) {
            val effectiveType = contact.chatType.takeIf { it in 1..3 }
                ?: group.chatType.takeIf { it in 1..3 }
                ?: continue
            if (contact.chatId.isBlank()) continue
            val key = conversationKey(effectiveType, contact.chatId)
            if (key !in merged) {
                merged[key] = ConversationItem(
                    chatId = contact.chatId,
                    chatType = effectiveType,
                    name = contact.name.ifBlank { contact.chatId },
                    remark = contact.remark,
                    chatContent = defaultSubtitleForChatType(effectiveType),
                    timestampMs = 0L,
                    avatarUrl = contact.avatarUrl
                )
            }
        }
    }

    return merged.values.toList()
}

private fun defaultSubtitleForChatType(chatType: Int): String = when (chatType) {
    2 -> "群聊"
    3 -> "机器人"
    else -> "好友"
}

@Composable
private fun ShareTargetItem(
    conversation: ConversationItem,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val badgeText = when (conversation.chatType) {
        2 -> "群聊"
        3 -> "机器人"
        else -> null
    }
    ListItem(
        onClick = onClick,
        enabled = enabled,
        leadingContent = {
            Avatar(url = conversation.avatarUrl, size = 44.dp)
        },
        trailingContent = {
            Checkbox(
                checked = selected,
                onCheckedChange = null,
                enabled = enabled
            )
        },
        colors = ListItemDefaults.colors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.surface
            }
        )
    ) {
        Column {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = conversation.displayName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (badgeText != null) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = badgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                }
            }
            Text(
                text = conversation.chatContent,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun CenterLoading() = Box(Modifier.fillMaxSize(), Alignment.Center) {
    AppLoadingIndicator()
}

@Composable
private fun CenterHint(text: String) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

private class ProgressThrottle(private val onUpdate: (Float) -> Unit) {
    private var last = -1f

    fun update(value: Float) {
        val clamped = value.coerceIn(0f, 1f)
        if (last < 0f || clamped >= 1f || clamped - last >= 0.005f) {
            last = clamped
            onUpdate(clamped)
        }
    }
}

private fun SharePayload.unitCount(): Int = when (this) {
    is SharePayload.Text -> 1
    is SharePayload.Images -> uris.size
    is SharePayload.Video -> 1
    is SharePayload.File -> 1
    is SharePayload.Multiple -> items.sumOf { it.unitCount() }
}

private fun SharePayload.hasUpload(): Boolean = when (this) {
    is SharePayload.Text -> false
    is SharePayload.Images, is SharePayload.Video, is SharePayload.File -> true
    is SharePayload.Multiple -> items.any { it.hasUpload() }
}

private object ShareDispatcher {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val repository = MessageRepository()

    fun dispatch(
        context: Context,
        token: String,
        payload: SharePayload,
        targets: List<ShareTarget>,
        onProgress: (Float, String) -> Unit,
        onComplete: (ShareDispatchResult) -> Unit,
        onCancel: () -> Unit
    ): Job {
        if (targets.isEmpty()) {
            return Job().apply { complete() }
        }
        val appContext = context.applicationContext
        return scope.launch {
            try {
                // For text shares, send directly to each target (including groups) instead of
                // relying on /v1/msg/msg-forward, and fall back from HTML to plain text if rejected.
                if (payload is SharePayload.Text) {
                    dispatchTextDirect(
                        token = token,
                        payload = payload,
                        targets = targets,
                        onProgress = onProgress,
                        onComplete = onComplete
                    )
                    return@launch
                }

                val first = targets.first()
                val rest = targets.drop(1)
                val firstProgressText = if (payload.hasUpload()) {
                    "正在上传到「${first.chatName}」…"
                } else {
                    "正在发送到「${first.chatName}」…"
                }
                val firstProgress = ProgressThrottle { value ->
                    onProgress(value, firstProgressText)
                }
                val sentMessages = mutableListOf<SharedMessage>()
                try {
                    val totalUnits = payload.unitCount().coerceAtLeast(1)
                    firstProgress.update(0f)
                    sendPayload(
                        context = appContext,
                        token = token,
                        target = first,
                        payload = payload,
                        totalUnits = totalUnits,
                        startUnit = 0,
                        onProgress = firstProgress::update,
                        onMessageSent = { sentMessages += it }
                    )
                    firstProgress.update(1f)
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    complete(
                        onComplete,
                        ShareDispatchResult(
                            succeededTargets = emptyList(),
                            failedTargets = targets,
                            firstShared = false,
                            error = t.message ?: "分享失败"
                        )
                    )
                    return@launch
                }

                if (rest.isEmpty()) {
                    complete(
                        onComplete,
                        ShareDispatchResult(
                            succeededTargets = listOf(first),
                            failedTargets = emptyList(),
                            firstShared = true,
                            error = null
                        )
                    )
                    return@launch
                }

                val recipients = rest.map {
                    ForwardReceiveRequest(chatId = it.chatId, chatType = it.chatType)
                }
                val forwardProgressText = "正在转发到其余 ${rest.size} 个会话…"
                val forwardProgress = ProgressThrottle { value ->
                    onProgress(value, forwardProgressText)
                }
                var forwardError: String? = if (sentMessages.isEmpty()) "没有可转发的消息" else null

                if (forwardError == null) {
                    val count = sentMessages.size
                    for ((index, message) in sentMessages.withIndex()) {
                        forwardProgress.update(index.toFloat() / count)
                        val result = repository.forwardMessage(
                            token = token,
                            msgId = message.msgId,
                            sourceChatType = message.chatType,
                            recipients = recipients
                        )
                        if (result.isFailure) {
                            forwardError = result.exceptionOrNull()?.message ?: "转发失败"
                            break
                        }
                        forwardProgress.update((index + 1).toFloat() / count)
                    }
                }

                val result = if (forwardError == null) {
                    ShareDispatchResult(
                        succeededTargets = listOf(first) + rest,
                        failedTargets = emptyList(),
                        firstShared = true,
                        error = null
                    )
                } else {
                    ShareDispatchResult(
                        succeededTargets = listOf(first),
                        failedTargets = rest,
                        firstShared = true,
                        error = forwardError
                    )
                }
                complete(onComplete, result)
            } catch (_: CancellationException) {
                withContext(Dispatchers.Main) { onCancel() }
            } catch (t: Throwable) {
                complete(
                    onComplete,
                    ShareDispatchResult(
                        succeededTargets = emptyList(),
                        failedTargets = targets,
                        firstShared = false,
                        error = t.message ?: "分享失败"
                    )
                )
            }
        }
    }

    private suspend fun dispatchTextDirect(
        token: String,
        payload: SharePayload.Text,
        targets: List<ShareTarget>,
        onProgress: (Float, String) -> Unit,
        onComplete: (ShareDispatchResult) -> Unit
    ) {
        val succeeded = mutableListOf<ShareTarget>()
        val failed = mutableListOf<ShareTarget>()
        var lastError: String? = null
        val total = targets.size.coerceAtLeast(1)

        targets.forEachIndexed { index, target ->
            onProgress(index.toFloat() / total, "正在发送到「${target.chatName}」…")
            val sendResult = sendTextMessage(token = token, target = target, payload = payload)
            if (sendResult.isSuccess) {
                succeeded += target
            } else {
                failed += target
                lastError = sendResult.exceptionOrNull()?.message ?: "发送失败"
            }
            onProgress((index + 1).toFloat() / total, "正在发送到「${target.chatName}」…")
        }

        complete(
            onComplete,
            ShareDispatchResult(
                succeededTargets = succeeded,
                failedTargets = failed,
                firstShared = succeeded.isNotEmpty(),
                error = if (failed.isEmpty()) null else lastError
            )
        )
    }

    private suspend fun sendTextMessage(
        token: String,
        target: ShareTarget,
        payload: SharePayload.Text
    ): Result<String> {
        val primaryType = if (payload.isHtml) {
            MessageItem.CONTENT_TYPE_HTML
        } else {
            MessageItem.CONTENT_TYPE_TEXT
        }
        val primaryResult = repository.sendMessage(
            token = token,
            chatId = target.chatId,
            chatType = target.chatType,
            content = MessageContent(text = payload.text),
            contentType = primaryType
        )
        if (primaryResult.isSuccess || !payload.isHtml) {
            return primaryResult
        }
        // Some groups disallow HTML messages; retry cleanly as plain text
        return repository.sendMessage(
            token = token,
            chatId = target.chatId,
            chatType = target.chatType,
            content = MessageContent(text = payload.text),
            contentType = MessageItem.CONTENT_TYPE_TEXT
        )
    }

    private suspend fun complete(
        onComplete: (ShareDispatchResult) -> Unit,
        result: ShareDispatchResult
    ) {
        withContext(Dispatchers.Main) { onComplete(result) }
    }

    private suspend fun sendPayload(
        context: Context,
        token: String,
        target: ShareTarget,
        payload: SharePayload,
        totalUnits: Int,
        startUnit: Int,
        onProgress: (Float) -> Unit,
        onMessageSent: (SharedMessage) -> Unit
    ): Int = when (payload) {
        is SharePayload.Text -> {
            onProgress(startUnit.toFloat() / totalUnits)
            val msgId = sendTextMessage(token = token, target = target, payload = payload).getOrThrow()
            onMessageSent(SharedMessage(msgId, target.chatType))
            onProgress((startUnit + 1).toFloat() / totalUnits)
            startUnit + 1
        }
        is SharePayload.Images -> {
            var unit = startUnit
            payload.uris.forEach { uri ->
                val uploader = QiniuUploader(
                    context = context,
                    userToken = token,
                    uploadType = 1
                )
                val response = uploader.uploadFromUri(
                    context = context,
                    uri = uri,
                    onProgress = { fraction ->
                        onProgress(((unit + fraction.coerceIn(0f, 1f)) / totalUnits).coerceIn(0f, 1f))
                    }
                ).getOrThrow()
                val msgId = repository.sendMessage(
                    token = token,
                    chatId = target.chatId,
                    chatType = target.chatType,
                    content = MessageContent(
                        image = response.key,
                        media = response.toMessageMedia()
                    ),
                    contentType = MessageItem.CONTENT_TYPE_IMAGE
                ).getOrThrow()
                onMessageSent(SharedMessage(msgId, target.chatType))
                unit += 1
                onProgress(unit.toFloat() / totalUnits)
            }
            unit
        }
        is SharePayload.Video -> {
            val uploader = QiniuUploader(
                context = context,
                userToken = token,
                uploadType = 2
            )
            val response = uploader.uploadFromUri(
                context = context,
                uri = payload.uri,
                onProgress = { fraction ->
                    onProgress(((startUnit + fraction.coerceIn(0f, 1f)) / totalUnits).coerceIn(0f, 1f))
                }
            ).getOrThrow()
            val msgId = repository.sendMessage(
                token = token,
                chatId = target.chatId,
                chatType = target.chatType,
                content = MessageContent(
                    video = response.key,
                    media = response.toMessageMedia()
                ),
                contentType = MessageItem.CONTENT_TYPE_VIDEO
            ).getOrThrow()
            onMessageSent(SharedMessage(msgId, target.chatType))
            onProgress((startUnit + 1).toFloat() / totalUnits)
            startUnit + 1
        }
        is SharePayload.File -> {
            onProgress(startUnit.toFloat() / totalUnits)
            SplitFileTransfer.send(
                context = context,
                uri = payload.uri,
                token = token,
                onProgress = { fraction ->
                    onProgress(((startUnit + fraction.coerceIn(0f, 1f)) / totalUnits).coerceIn(0f, 1f))
                }
            ) { content, contentType ->
                val msgId = repository.sendMessage(
                    token = token,
                    chatId = target.chatId,
                    chatType = target.chatType,
                    content = content,
                    contentType = contentType
                ).getOrThrow()
                onMessageSent(SharedMessage(msgId, target.chatType))
            }
            onProgress((startUnit + 1).toFloat() / totalUnits)
            startUnit + 1
        }
        is SharePayload.Multiple -> {
            var unit = startUnit
            payload.items.forEach { item ->
                unit = sendPayload(
                    context = context,
                    token = token,
                    target = target,
                    payload = item,
                    totalUnits = totalUnits,
                    startUnit = unit,
                    onProgress = onProgress,
                    onMessageSent = onMessageSent
                )
            }
            unit
        }
    }
}
