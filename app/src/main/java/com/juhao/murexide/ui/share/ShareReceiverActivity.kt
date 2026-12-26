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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.juhao.murexide.data.ConversationItem
import com.juhao.murexide.data.MessageContent
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.MyApplication
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.repository.ForwardReceiveRequest
import com.juhao.murexide.repository.MessageRepository
import com.juhao.murexide.ui.chat.ChatActivity
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.Avatar
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon
import com.juhao.murexide.ui.theme.MurexideTheme
import com.juhao.murexide.utils.QiniuUploader
import com.juhao.murexide.utils.splitfile.SplitFileTransfer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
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
            MurexideTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val payload = payloadState.value
                    val accountId = accountIdState.value
                    val token = tokenState.value
                    if (payload != null && accountId != null && token != null) {
                        ShareTargetScreen(
                            payload = payload,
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

    private fun parseSingle(intent: Intent): SharePayload? {
        val type = intent.type ?: return null
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)
        @Suppress("DEPRECATION")
        val uri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            intent.getParcelableExtra(Intent.EXTRA_STREAM)
        }

        return when {
            type == "text/html" && !text.isNullOrBlank() ->
                SharePayload.Text(text, isHtml = true)
            type.startsWith("text/") && !text.isNullOrBlank() ->
                SharePayload.Text(text, isHtml = false)
            type.startsWith("image/") && uri != null -> SharePayload.Images(listOf(uri))
            type.startsWith("video/") && uri != null -> SharePayload.Video(uri)
            uri != null -> SharePayload.File(uri)
            !text.isNullOrBlank() -> SharePayload.Text(text, isHtml = false)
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
        if (uris.isNullOrEmpty()) return null

        val type = intent.type.orEmpty()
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
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val conversations by LocalCache.observeConversations(accountId)
        .collectAsStateWithLifecycle(initialValue = emptyList<ConversationItem>())

    var query by remember { mutableStateOf("") }
    var selectedKeys by remember { mutableStateOf<List<String>>(emptyList()) }
    var sending by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf(0f) }
    var progressText by remember { mutableStateOf("") }
    var shareResult by remember { mutableStateOf<ShareDispatchResult?>(null) }

    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 150),
        label = "share_progress"
    )

    val filtered = remember(conversations, query) {
        if (query.isBlank()) conversations
        else conversations.filter { it.displayName.contains(query, ignoreCase = true) }
    }

    val conversationsByKey = remember(conversations) {
        conversations.associateBy { conversationKey(it.chatType, it.chatId) }
    }
    val selectedConversations = selectedKeys.mapNotNull { conversationsByKey[it] }

    BackHandler(enabled = sending) {}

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
                    IconButton(onClick = onDismiss, enabled = !sending) {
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
                        }
                        Spacer(Modifier.height(8.dp))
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
                                ShareDispatcher.dispatch(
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
                                        sending = false
                                        progress = 0f
                                        progressText = ""
                                        shareResult = result
                                    }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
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
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                enabled = !sending,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("搜索会话…") },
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

            when {
                conversations.isEmpty() -> CenterLoading()
                filtered.isEmpty() -> CenterHint("未找到相关会话")
                else -> {
                    LazyColumn(
                        contentPadding = PaddingValues(vertical = 8.dp)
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
                    "已分享给「${first?.chatName.orEmpty()}」，并转发到其余 ${result.succeededTargets.size - 1} 个会话"
                } else {
                    "已分享给「${first?.chatName.orEmpty()}」"
                }
            }
            result.firstShared -> {
                "已分享给「${first?.chatName.orEmpty()}」，转发到其余 ${result.failedTargets.size} 个会话失败：${result.error?.takeIf { it.isNotBlank() } ?: "未知错误"}"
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
                            ChatActivity.start(
                                context = context,
                                chatId = first.chatId,
                                chatType = first.chatType,
                                chatName = first.chatName,
                                chatAvatar = first.chatAvatar
                            )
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

@Composable
private fun ShareTargetItem(
    conversation: ConversationItem,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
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
            Text(
                text = conversation.displayName,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = conversation.chatContent,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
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
        onComplete: (ShareDispatchResult) -> Unit
    ) {
        if (targets.isEmpty()) return
        val appContext = context.applicationContext
        val first = targets.first()
        val rest = targets.drop(1)
        scope.launch {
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
            } catch (e: Exception) {
                complete(onComplete, ShareDispatchResult(
                    succeededTargets = emptyList(),
                    failedTargets = targets,
                    firstShared = false,
                    error = e.message ?: "分享失败"
                ))
                return@launch
            }

            if (rest.isEmpty()) {
                complete(onComplete, ShareDispatchResult(
                    succeededTargets = listOf(first),
                    failedTargets = emptyList(),
                    firstShared = true,
                    error = null
                ))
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
        }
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
            val msgId = repository.sendMessage(
                token = token,
                chatId = target.chatId,
                chatType = target.chatType,
                content = MessageContent(text = payload.text),
                contentType = if (payload.isHtml) MessageItem.CONTENT_TYPE_HTML else MessageItem.CONTENT_TYPE_TEXT
            ).getOrThrow()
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
