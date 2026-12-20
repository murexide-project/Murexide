package com.juhao.murexide.data

import android.util.Log
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement

data class MessageDisplayItem(
    val message: MessageItem,
    val isFirstFromSender: Boolean,
    val isLastFromSender: Boolean,
    val roleLabel: String?
)

@Serializable
data class MessageItem(
    val msgId: String,
    val senderId: String,
    val senderName: String,
    val senderAvatar: String,
    val senderType: Int = 1,
    val chatId: String = "",
    val chatType: Int = 1,
    val content: String = "",
    val contentType: Int,
    val timestamp: Long,
    val deleteTime: Long = 0,
    val msgSeq: Long = 0,
    val direction: String,
    val isRecalled: Boolean = false,
    val recalledById: String? = null,
    val recalledByName: String? = null,
    val hasReliableSender: Boolean = true,
    val isEdited: Boolean = false,
    val quoteMsgId: String? = null,
    val quoteMsgText: String? = null,
    val quoteImageUrl: String? = null,
    val stickerUrl: String? = null,
    val stickerPackId: Long? = null,
    val imageUrl: String? = null,
    val imageWidth: Long? = null,
    val imageHeight: Long? = null,
    val audioUrl: String? = null,
    val audioTime: Int? = null,
    val videoUrl: String? = null,
    val videoTime: Int? = null,
    val liveJoinToken: String? = null,
    val liveInviteUserIds: List<String> = emptyList(),
    val liveType: String? = null,
    val liveDuration: Long? = null,
    val liveStatus: Int? = null,
    val liveStatusText: String? = null,
    val fileUrl: String? = null,
    val fileName: String? = null,
    val fileSize: Long? = null,
    val cmdName: String? = null,
    val cmdId: Long? = null,
    val cmdType: Int? = null,
    val postId: String? = null,
    val postTitle: String? = null,
    val postContent: String? = null,
    val postContentType: Int? = null,
    val buttons: List<List<MessageButton>> = emptyList(),
    val tags: List<MessageTag> = emptyList(),
    val updateTimestamp: Long = timestamp
) {
    val isMine: Boolean
        get() = direction == "right"

    @kotlinx.serialization.Transient
    val restoredContent: String? = if (contentType == CONTENT_TYPE_MARKDOWN || contentType == CONTENT_TYPE_TEXT) {
        MxMessageCodec.decode(content)
    } else {
        null
    }

    val isObfuscated: Boolean
        get() = restoredContent != null

    val isLiveMessage: Boolean
        get() = contentType == CONTENT_TYPE_LIVE_VIDEO || contentType == CONTENT_TYPE_LIVE_AUDIO

    val readableContent: String
        get() = restoredContent ?: content

    fun getDisplayText(): String = when (contentType) {
        CONTENT_TYPE_TEXT -> "文本消息"
        CONTENT_TYPE_IMAGE -> "图片消息"
        CONTENT_TYPE_MARKDOWN -> "Markdown消息"
        CONTENT_TYPE_FILE -> "文件消息"
        CONTENT_TYPE_POST -> "文章消息"
        CONTENT_TYPE_STICKER -> "表情消息"
        CONTENT_TYPE_HTML -> "HTML消息"
        CONTENT_TYPE_TIP -> "提示消息"
        CONTENT_TYPE_VIDEO -> "视频消息"
        CONTENT_TYPE_AUDIO -> "语音消息"
        CONTENT_TYPE_LIVE_VIDEO -> "视频直播消息"
        CONTENT_TYPE_LIVE_AUDIO -> "语音直播消息"
        CONTENT_TYPE_A2UI -> "A2UI消息"
        else -> "未知消息（$contentType）"
    }

    fun getDisplayContent(): String {
        if (isRecalled) return "此消息已被撤回"
        restoredContent?.let { return it }
        return when (contentType) {
            CONTENT_TYPE_IMAGE -> "[图片消息]"
            CONTENT_TYPE_FILE -> "[文件消息]"
            CONTENT_TYPE_STICKER -> "[表情消息]"
            CONTENT_TYPE_VIDEO -> "[视频消息]"
            CONTENT_TYPE_AUDIO -> "[语音消息]"
            CONTENT_TYPE_LIVE_VIDEO -> "[视频直播]"
            CONTENT_TYPE_LIVE_AUDIO -> "[语音直播]"
            CONTENT_TYPE_MARKDOWN -> "[Markdown消息]"
            CONTENT_TYPE_HTML -> "[HTML消息]"
            CONTENT_TYPE_A2UI -> "[A2UI消息]"
            CONTENT_TYPE_POST -> "[文章]"
            else -> content.takeIf { it.isNotEmpty() } ?: "[消息]"
        }
    }

    fun getQuoteText(): String {
        val text = when {
            isRecalled -> getRecallDisplayContent()
            contentType == CONTENT_TYPE_FILE && !fileName.isNullOrBlank() -> "[文件] $fileName"
            contentType in setOf(CONTENT_TYPE_TEXT, CONTENT_TYPE_MARKDOWN, CONTENT_TYPE_HTML) ->
                readableContent.ifBlank { getDisplayContent().ifBlank { "[消息]" } }
            else -> getDisplayContent().ifBlank { "[消息]" }
        }
        return "$senderName: $text"
    }

    fun getRecallDisplayContent(): String = "此消息已被撤回"

    companion object {
        const val CONTENT_TYPE_TEXT = 1
        const val CONTENT_TYPE_IMAGE = 2
        const val CONTENT_TYPE_MARKDOWN = 3
        const val CONTENT_TYPE_FILE = 4
        const val CONTENT_TYPE_POST = 6
        const val CONTENT_TYPE_STICKER = 7
        const val CONTENT_TYPE_HTML = 8
        const val CONTENT_TYPE_TIP = 9
        const val CONTENT_TYPE_VIDEO = 10
        const val CONTENT_TYPE_AUDIO = 11
        const val CONTENT_TYPE_LIVE_VIDEO = 12
        const val CONTENT_TYPE_LIVE_AUDIO = 13
        const val CONTENT_TYPE_A2UI = 14
    }
}

data class LiveMessageInfo(
    val roomId: String,
    val title: String,
    val statusText: String,
    val joinToken: String,
    val isVideo: Boolean
)

private val liveMessageJson = Json { ignoreUnknownKeys = true; isLenient = true }

private fun parseLiveContentObject(raw: String): JsonObject? {
    var text = raw.trim()
    repeat(3) {
        if (text.startsWith("\"")) {
            val primitive = runCatching {
                liveMessageJson.parseToJsonElement(text) as? JsonPrimitive
            }.getOrNull() ?: return null
            if (!primitive.isString) return null
            text = primitive.content.trim()
        } else if (text.startsWith("{")) {
            return runCatching {
                liveMessageJson.parseToJsonElement(text) as? JsonObject
            }.getOrNull()
        } else {
            return null
        }
    }
    return null
}

private fun JsonObject.liveString(vararg keys: String): String =
    keys.firstNotNullOfOrNull { key ->
        val element = this[key] as? JsonPrimitive ?: return@firstNotNullOfOrNull null
        element.contentOrNull?.takeIf { it.isNotBlank() }
    }.orEmpty()

fun MessageItem.resolveLiveMessageInfo(): LiveMessageInfo? {
    if (!isLiveMessage) return null
    val parsed = parseLiveContentObject(content)
    val roomId = parsed?.liveString(
        "roomId", "room_id", "roomID", "liveRoomId", "live_room_id"
    ).orEmpty().ifBlank { msgId }
    val rawText = content.trim().takeIf { it.isNotEmpty() && !it.startsWith("{") && !it.startsWith("[") && !it.startsWith("\"") }.orEmpty()
    val title = liveType?.takeIf { it.isNotBlank() }
        ?: parsed?.liveString("liveType", "live_type", "title", "roomTitle", "room_title", "liveTitle").orEmpty().ifBlank { rawText }
        .ifBlank { if (contentType == MessageItem.CONTENT_TYPE_LIVE_VIDEO) "视频房间" else "语音房间" }
    val status = liveStatusText?.takeIf { it.isNotBlank() }
        ?: parsed?.liveString("liveStatusText", "live_status_text", "statusText").orEmpty()
    val token = liveJoinToken?.takeIf { it.isNotBlank() }
        ?: parsed?.liveString("liveJoinToken", "live_join_token", "joinToken", "token").orEmpty()
    return LiveMessageInfo(
        roomId = roomId,
        title = title,
        statusText = status,
        joinToken = token,
        isVideo = contentType == MessageItem.CONTENT_TYPE_LIVE_VIDEO
    )
}

@Serializable
data class MessageButton(
    val text: String = "",
    val actionType: Int = 0, // 1-跳转URL，2-复制，3-上报点击事件
    val url: String? = null,
    val value: String? = null
) {
    companion object {
        const val ACTION_JUMP = 1
        const val ACTION_COPY = 2
        const val ACTION_REPORT = 3
    }
}

private val buttonsJson = Json { ignoreUnknownKeys = true }


private fun decodeButton(el: JsonElement): MessageButton? =
    runCatching { buttonsJson.decodeFromJsonElement<MessageButton>(el) }.getOrNull()

private fun normalizeMessageButtons(root: JsonElement): List<List<MessageButton>> {
    if (root !is JsonArray) return emptyList()

    val allArrays = root.all { it is JsonArray || it is JsonNull }

    if (allArrays) {
        return root.filterIsInstance<JsonArray>()
            .map { arr -> arr.mapNotNull { decodeButton(it) } }
            .filter { it.isNotEmpty() }
    }

    val flat = root.flatMap { el ->
        when (el) {
            is JsonObject -> listOfNotNull(decodeButton(el))
            is JsonArray  -> el.mapNotNull { decodeButton(it) }
            else          -> emptyList()
        }
    }

    return if (flat.isEmpty()) emptyList() else listOf(flat)
}

fun parseMessageButtons(raw: String?): List<List<MessageButton>> {
    if (raw.isNullOrBlank()) return emptyList()
    val text = raw.trim()
    if (text.equals("null", ignoreCase = true)) return emptyList()
    if (!text.startsWith("[")) return emptyList()

    return try {
        val root = buttonsJson.parseToJsonElement(text)
        normalizeMessageButtons(root)
    } catch (e: Exception) {
        Log.w("MessageButtons", "解析按钮失败: $text", e)
        emptyList()
    }
}

@Serializable
data class MessageTag(
    val id: Long,
    val text: String,
    val color: String
)

@Serializable
data class MessageMedia(
    val fileKey: String,
    val fileHash: String = "",
    val fileType: String = "application/octet-stream",
    val width: Long? = null,
    val height: Long? = null,
    val fileSize: Long = 0L,
    val fileSuffix: String = ""
)

@Serializable
data class MessageContent(
    val text: String = "",
    val image: String? = null,
    val quoteMsgText: String? = null,
    val quoteImageUrl: String? = null,
    val quoteImageName: String? = null,
    val fileKey: String? = null,
    val fileName: String? = null,
    val fileSize: Long? = null,
    val audio: String? = null,
    val audioTime: Int? = null,
    val video: String? = null,
    val postType: String? = null,
    val expressionId: String? = null,
    val stickerItemId: Long? = null,
    val stickerPackId: Long? = null,
    val mentionedId: List<String> = emptyList(),
    val commandId: Long? = null,
    val form: String? = null,
    val roomName: String? = null,
    val liveInvite: String? = null,
    val media: MessageMedia? = null
)

data class MentionToken(
    val userId: String,
    val displayName: String,
    val start: Int,
    val endExclusive: Int
) {
    val displayText: String
        get() = "@$displayName"
}

data class ChatUiState(
    val messages: List<MessageItem> = emptyList(),
    val isLoading: Boolean = false,
    val isLoadingMore: Boolean = false,
    val isRefreshing: Boolean = false,
    val error: String? = null,
    val inputText: String = "",
    val draftText: String = "",
    val inputSelectionStart: Int = 0,
    val inputSelectionEnd: Int = 0,
    val replyTo: MessageItem? = null,
    val sendType: String = "text",
    val hasMore: Boolean = true,
    val chatName: String = "",
    val chatAvatar: String = "",
    val isSending: Boolean = false,
    val backgroundUrl: String? = null,
    val isUploading: Boolean = false,
    val uploadProgress: Float = 0f,
    val uploadImagePath: String? = null,
    val isRecordingVoice: Boolean = false,
    val voiceRecordingSeconds: Int = 0,
    val selectionMode: Boolean = false,
    val selectedMessages: Set<MessageItem> = emptySet(),
    val downloadedFiles: Set<String> = emptySet(),
    val instructionPanel: InstructionPanelState = InstructionPanelState(),
    val pendingCommandId: Long? = null,
    val pendingCommandName: String? = null,
    val pendingCommandHint: String? = null,
    val editingMessage: MessageItem? = null,
    val boardPanel: BoardPanelState = BoardPanelState(),
    val isLoadingNewer: Boolean = false,
    val hasNewer: Boolean = false,
    val locatingMessage: Boolean = false,
    
    // -----群聊专属-----
    val isAdmin: Boolean = false,
    val isGag: Boolean = false,
    val gagUntilTimestamp: Long? = null,
    val limitedMsgType: List<Int> = emptyList(),
    val memberCount: Long? = null,
    val myGroupNickname: String? = null,
    val ownerId: String? = null,
    val adminIds: Set<String> = emptySet(),
    val permissionLevel: Int = 0,      // 群主 100 / 管理员 2 / 普通 0
    val groupMembers: GroupMembersState = GroupMembersState(),
    val mentionPicker: MentionPickerState = MentionPickerState(),
    val mentions: List<MentionToken> = emptyList(),
    
    // -----机器人专属-----
    val usageCount: Long? = null,

    // -----私信专属-----
    val continuousOnlineDay: Int? = null
)
