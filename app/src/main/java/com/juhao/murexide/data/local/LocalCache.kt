package com.juhao.murexide.data.local

import android.content.Context
import androidx.room.withTransaction
import com.juhao.murexide.data.BlacklistedUserItem
import com.juhao.murexide.data.CoinRecordItem
import com.juhao.murexide.data.ConversationItem
import com.juhao.murexide.data.ConversationKey
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.data.MessageTag
import com.juhao.murexide.data.StickyItem
import com.juhao.murexide.data.withEditedLatestMessage
import com.juhao.murexide.data.withLatestMessage
import com.juhao.murexide.data.withRecalledLatestMessage
import com.juhao.murexide.datastore.SettingsStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.round

object LocalCache {
    const val KIND_CONTACTS = "contacts"
    const val KIND_REQUESTS = "requests"
    const val KIND_PROFILE = "profile"
    const val KIND_DETAIL = "detail"
    const val KIND_MEMBERS = "members"
    const val KIND_BLACKLIST = "blacklist"
    const val KIND_COIN_HISTORY = "coin_history"

    private const val CONVERSATION_MD5_KEY = "conversation_md5"
    private const val CONTACT_MD5_KEY = "contact_md5"
    private const val CONVERSATION_READ_GUARD_PREFIX = "conversation_read_guard:"
    private const val CONVERSATION_READ_GUARD_TTL_MS = 60_000L
    private const val MAX_MESSAGES_PER_ACCOUNT = 20_000
    private const val MAX_MESSAGES_PER_CONVERSATION = 2_000

    private val json = Json {
        encodeDefaults = true
        ignoreUnknownKeys = true
    }

    @Volatile private var database: LocalCacheDatabase? = null
    @Volatile private var activeAccountId: String? = null
    @Volatile private var cacheEnabled: Boolean = true
    private var settingsStorage: SettingsStorage? = null
    private var settingsJob: Job? = null
    private val inMemoryBlacklists = ConcurrentHashMap<String, List<BlacklistedUserItem>>()
    private val inMemoryCoinRecords = ConcurrentHashMap<String, List<CoinRecordItem>>()

    fun initialize(context: Context, scope: CoroutineScope, initialCacheEnabled: Boolean) {
        database = LocalCacheDatabase.getInstance(context)
        val storage = SettingsStorage(context)
        settingsStorage = storage
        cacheEnabled = initialCacheEnabled
        settingsJob?.cancel()
        settingsJob = scope.launch {
            storage.cacheEnabledFlow.collect { cacheEnabled = it }
        }
    }

    fun setActiveAccount(accountId: String?) {
        activeAccountId = accountId?.takeIf { it.isNotBlank() }
    }

    fun currentAccountId(): String? = activeAccountId

    fun isCacheEnabled(): Boolean = cacheEnabled

    fun observeConversations(accountId: String): Flow<List<ConversationItem>> =
        if (cacheEnabled) {
            db().conversations()
                .observeConversations(accountId)
                .map { rows -> rows.map { it.toModel() } }
                .flowOn(Dispatchers.Default)
        } else {
            flowOf(emptyList())
        }

    fun observeUnreadTotal(accountId: String, chatId: String? = null, chatType: Int? = null): Flow<Int> =
        if (cacheEnabled) {
            db().conversations().observeUnreadTotal(accountId, chatId, chatType)
                .map { it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt() }
                .distinctUntilChanged()
        } else {
            flowOf(0)
        }

    fun observeSticky(accountId: String): Flow<List<StickyItem>> =
        if (cacheEnabled) {
            db().conversations()
                .observeSticky(accountId)
                .map { rows -> rows.map { it.toModel() } }
                .flowOn(Dispatchers.Default)
        } else {
            flowOf(emptyList())
        }

    suspend fun getCachedConversation(
        accountId: String,
        chatId: String,
        chatType: Int
    ): ConversationItem? = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext null
        db().conversations().getConversation(accountId, chatId, chatType)?.toModel()
    }

    fun observeMessages(
        accountId: String,
        chatId: String,
        chatType: Int,
        limit: Int
    ): Flow<List<MessageItem>> = if (cacheEnabled) {
        db().messages()
            .observeMessages(accountId, chatId, chatType, limit)
            .map { rows -> rows.mapNotNull(::decodeMessage) }
            .flowOn(Dispatchers.Default)
    } else {
        flowOf(emptyList())
    }

    suspend fun getCachedMessagesBefore(
        accountId: String,
        chatId: String,
        chatType: Int,
        beforeTimestamp: Long,
        beforeMsgSeq: Long,
        beforeMsgId: String,
        limit: Int
    ): List<MessageItem> = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext emptyList()
        db().messages().getMessagesBefore(
            accountId = accountId,
            chatId = chatId,
            chatType = chatType,
            beforeTimestamp = beforeTimestamp,
            beforeMsgSeq = beforeMsgSeq,
            beforeMsgId = beforeMsgId,
            limit = limit
        ).mapNotNull(::decodeMessage)
    }

    suspend fun getCachedConversationMessages(
        accountId: String,
        chatId: String,
        chatType: Int,
        limit: Int = MAX_MESSAGES_PER_CONVERSATION
    ): List<MessageItem> = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext emptyList()
        runCatching {
            db().messages().getAllConversationMessages(
                accountId = accountId,
                chatId = chatId,
                chatType = chatType,
                limit = limit
            ).mapNotNull(::decodeMessage)
        }.getOrDefault(emptyList())
    }

    suspend fun getCachedConversationSenders(
        accountId: String,
        chatId: String,
        chatType: Int
    ): List<CachedMessageSenderEntity> = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext emptyList()
        runCatching {
            db().messages().getConversationSenders(
                accountId = accountId,
                chatId = chatId,
                chatType = chatType
            )
        }.getOrDefault(emptyList())
    }

    suspend fun replaceConversations(
        accountId: String,
        conversations: List<ConversationItem>,
        md5: String?
    ) = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext
        val database = db()
        database.withTransaction {
            val dao = database.conversations()
            dao.replaceConversations(
                accountId,
                conversations.mapIndexed { index, item -> item.toEntity(accountId, index) }
            )
            if (md5 != null) {
                database.states().put(
                    CacheSyncStateEntity(
                        accountId = accountId,
                        key = CONVERSATION_MD5_KEY,
                        value = md5,
                        updatedAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    suspend fun cacheSticky(accountId: String, items: List<StickyItem>) = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext
        db().conversations().replaceSticky(
            accountId,
            items.mapIndexed { index, item -> item.toEntity(accountId, index) }
        )
    }

    suspend fun conversationMd5(accountId: String): String {
        if (!cacheEnabled) return ""
        return db().states().get(accountId, CONVERSATION_MD5_KEY)?.value.orEmpty()
    }

    suspend fun contactMd5(accountId: String): String {
        if (!cacheEnabled) return ""
        return db().states().get(accountId, CONTACT_MD5_KEY)?.value.orEmpty()
    }

    suspend fun setContactMd5(accountId: String, md5: String) {
        if (!cacheEnabled) return
        setState(accountId, CONTACT_MD5_KEY, md5)
    }

    suspend fun clearUnread(accountId: String, chatId: String, chatType: Int) =
        withContext(Dispatchers.IO) {
            val database = db()
            val now = System.currentTimeMillis()
            database.withTransaction {
                database.conversations().clearUnread(accountId, chatId, chatType)
                database.states().deleteOlderThanByPrefix(
                    accountId = accountId,
                    prefix = CONVERSATION_READ_GUARD_PREFIX,
                    updatedBefore = now - CONVERSATION_READ_GUARD_TTL_MS
                )
                database.states().put(
                    CacheSyncStateEntity(
                        accountId = accountId,
                        key = conversationReadGuardKey(ConversationKey(chatId, chatType)),
                        updatedAt = now
                    )
                )
            }
        }

    suspend fun setConversationMuted(accountId: String, chatId: String, chatType: Int, muted: Boolean) =
        withContext(Dispatchers.IO) {
            db().conversations().setDoNotDisturb(accountId, chatId, chatType, if (muted) 1 else 0)
        }

    suspend fun setConversationRemark(accountId: String, chatId: String, chatType: Int, remark: String?) =
        withContext(Dispatchers.IO) {
            if (!cacheEnabled) return@withContext
            val normalized = remark?.trim()?.takeIf { it.isNotEmpty() }
            val dao = db().conversations()
            val existing = dao.getConversation(accountId, chatId, chatType)
            if (existing != null) {
                dao.upsertConversations(listOf(existing.copy(remark = normalized)))
            }
            val detailCached = db().payloads().get(accountId, KIND_DETAIL, "$chatType:$chatId")
            if (detailCached != null) {
                db().payloads().delete(accountId, KIND_DETAIL, "$chatType:$chatId")
            }
            setState(accountId, CONTACT_MD5_KEY, "")
        }

    suspend fun removeConversation(accountId: String, chatId: String, chatType: Int) =
        withContext(Dispatchers.IO) {
            val database = db()
            database.withTransaction {
                database.conversations().deleteConversation(accountId, chatId, chatType)
                database.payloads().delete(accountId, KIND_DETAIL, "$chatType:$chatId")
                database.payloads().deleteByScopePrefix(accountId, KIND_MEMBERS, "$chatId:%")
            }
        }

    suspend fun applyNewMessageToConversation(
        accountId: String,
        message: MessageItem,
        incrementUnread: Boolean
    ) = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext
        val database = db()
        database.withTransaction {
            val dao = database.conversations()
            val currentEntity = dao.getConversationForMessage(
                accountId,
                message.chatId,
                message.chatType,
                message.senderId
            ) ?: return@withTransaction
            val current = currentEntity.toModel()
            val isStrictlyNewer = message.isStrictlyNewerThan(current)
            val changed = listOf(current).withLatestMessage(message, incrementUnread)?.singleOrNull()
                ?: return@withTransaction

            val entity = changed.toEntity(accountId, currentEntity.listPosition)

            if (isStrictlyNewer) {
                dao.moveConversationToFront(entity)
            } else {
                dao.upsertConversations(listOf(entity))
            }
        }
    }

    suspend fun applyMessageMutationToConversation(
        accountId: String,
        message: MessageItem,
        recalled: Boolean
    ) = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext
        val dao = db().conversations()
        val currentEntity = dao.getConversationForMessage(
            accountId,
            message.chatId,
            message.chatType,
            message.senderId
        ) ?: return@withContext
        val current = currentEntity.toModel()
        val changed = if (recalled) {
            listOf(current).withRecalledLatestMessage(message.copy(isRecalled = true))
        } else {
            listOf(current).withEditedLatestMessage(message.copy(isEdited = true))
        }
        changed.singleOrNull()?.let {
            dao.upsertConversations(listOf(it.toEntity(accountId, currentEntity.listPosition)))
        }
    }

    suspend fun cacheMessages(accountId: String, messages: List<MessageItem>) = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext
        if (messages.isEmpty()) return@withContext
        val messageEntities = messages.map { it.toEntity(accountId, json) }
        val senderEntities = messages
            .filter { it.senderId.isNotBlank() }
            .map { it.toSenderEntity(accountId, json) }
            .distinctBy { listOf(it.chatType, it.chatId, it.senderType, it.senderId) }
        db().messages().upsertBatch(messageEntities, senderEntities)

        messages.map { it.chatType to it.chatId }.distinct().forEach { (chatType, chatId) ->
            trimConversationMessages(accountId, chatId, chatType)
        }
        trimAccountMessages(accountId)
    }

    suspend fun putPayload(
        accountId: String,
        kind: String,
        payload: String,
        scope: String = "",
        ttlMs: Long = 0L
    ) = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext
        val now = System.currentTimeMillis()
        db().payloads().put(
            CachedPayloadEntity(
                accountId = accountId,
                kind = kind,
                scope = scope,
                payload = payload,
                updatedAt = now,
                expiresAt = if (ttlMs > 0) now + ttlMs else 0L
            )
        )
    }

    suspend fun getPayload(accountId: String, kind: String, scope: String = ""): CachedPayloadEntity? =
        withContext(Dispatchers.IO) {
            if (!cacheEnabled) return@withContext null
            db().payloads().get(accountId, kind, scope)
        }

    suspend fun deletePayloadsByScopePrefix(accountId: String, kind: String, scopePrefix: String) =
        withContext(Dispatchers.IO) { db().payloads().deleteByScopePrefix(accountId, kind, scopePrefix) }

    suspend fun isPayloadFresh(accountId: String, kind: String, scope: String = ""): Boolean {
        if (!cacheEnabled) return false
        val cached = getPayload(accountId, kind, scope) ?: return false
        return cached.expiresAt == 0L || cached.expiresAt > System.currentTimeMillis()
    }

    suspend fun getBlacklistedUsers(accountId: String): List<BlacklistedUserItem> =
        withContext(Dispatchers.IO) {
            if (accountId.isBlank()) return@withContext emptyList()
            val raw = runCatching {
                database?.payloads()?.get(accountId, KIND_BLACKLIST, "users")?.payload
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                val decoded = runCatching {
                    json.decodeFromString(ListSerializer(BlacklistedUserItem.serializer()), raw)
                }.getOrNull()
                if (decoded != null) {
                    inMemoryBlacklists[accountId] = decoded
                    return@withContext decoded
                }
            }
            inMemoryBlacklists[accountId].orEmpty()
        }

    suspend fun putBlacklistedUsers(accountId: String, items: List<BlacklistedUserItem>) =
        withContext(Dispatchers.IO) {
            if (accountId.isBlank()) return@withContext
            val deduped = items.distinctBy { it.userId }
            inMemoryBlacklists[accountId] = deduped
            runCatching {
                val payload = json.encodeToString(
                    ListSerializer(BlacklistedUserItem.serializer()),
                    deduped
                )
                database?.payloads()?.put(
                    CachedPayloadEntity(
                        accountId = accountId,
                        kind = KIND_BLACKLIST,
                        scope = "users",
                        payload = payload,
                        updatedAt = System.currentTimeMillis(),
                        expiresAt = 0L
                    )
                )
            }
        }

    suspend fun getLocalCoinRecords(accountId: String): List<CoinRecordItem> =
        withContext(Dispatchers.IO) {
            if (accountId.isBlank()) return@withContext emptyList()
            val raw = runCatching {
                database?.payloads()?.get(accountId, KIND_COIN_HISTORY, "records")?.payload
            }.getOrNull()
            if (!raw.isNullOrBlank()) {
                val decoded = runCatching {
                    json.decodeFromString(ListSerializer(CoinRecordItem.serializer()), raw)
                }.getOrNull()
                if (decoded != null) {
                    inMemoryCoinRecords[accountId] = decoded
                    return@withContext decoded
                }
            }
            inMemoryCoinRecords[accountId].orEmpty()
        }

    suspend fun recordCoinBalanceDeltaIfChanged(accountId: String, newCoin: Double) =
        withContext(Dispatchers.IO) {
            if (accountId.isBlank()) return@withContext
            val previousCoin = runCatching {
                val cachedInfo = database?.payloads()?.get(accountId, KIND_PROFILE, "info")?.payload
                if (cachedInfo.isNullOrBlank()) {
                    null
                } else {
                    val obj = json.parseToJsonElement(cachedInfo) as? JsonObject
                    (obj?.get("coin") as? JsonPrimitive)?.doubleOrNull
                }
            }.getOrNull() ?: return@withContext

            val delta = round((newCoin - previousCoin) * 100.0) / 100.0
            if (abs(delta) < 0.005) return@withContext

            val now = System.currentTimeMillis()
            val timeStr = runCatching {
                SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(now))
            }.getOrDefault("")
            val entry = CoinRecordItem(
                id = now,
                amount = delta,
                reason = if (delta >= 0) "金币余额增加" else "金币余额支出",
                timeText = timeStr,
                balance = round(newCoin * 100.0) / 100.0
            )
            val existing = getLocalCoinRecords(accountId)
            val updated = (listOf(entry) + existing).take(100)
            inMemoryCoinRecords[accountId] = updated
            runCatching {
                val payload = json.encodeToString(
                    ListSerializer(CoinRecordItem.serializer()),
                    updated
                )
                database?.payloads()?.put(
                    CachedPayloadEntity(
                        accountId = accountId,
                        kind = KIND_COIN_HISTORY,
                        scope = "records",
                        payload = payload,
                        updatedAt = now,
                        expiresAt = 0L
                    )
                )
            }
        }

    suspend fun purgeAccount(accountId: String) = withContext(Dispatchers.IO) {
        inMemoryBlacklists.remove(accountId)
        inMemoryCoinRecords.remove(accountId)
        val database = db()
        database.states().deleteAccount(accountId)
        database.openHelper.writableDatabase.execSQL("PRAGMA wal_checkpoint(TRUNCATE)")
        database.openHelper.writableDatabase.execSQL("VACUUM")
    }

    private suspend fun setState(accountId: String, key: String, value: String) = withContext(Dispatchers.IO) {
        if (!cacheEnabled) return@withContext
        db().states().put(CacheSyncStateEntity(accountId, key, value, System.currentTimeMillis()))
    }

    private fun conversationReadGuardKey(conversation: ConversationKey): String =
        "$CONVERSATION_READ_GUARD_PREFIX${conversation.chatType}:${conversation.chatId}"

    private suspend fun trimConversationMessages(accountId: String, chatId: String, chatType: Int) {
        val excess = db().messages().oldestMessageIdsAfter(
            accountId,
            chatId,
            chatType,
            MAX_MESSAGES_PER_CONVERSATION
        )
        if (excess.isNotEmpty()) db().messages().deleteMessages(accountId, excess)
    }

    private suspend fun trimAccountMessages(accountId: String) {
        val excess = db().messages().accountOldestMessageIdsAfter(accountId, MAX_MESSAGES_PER_ACCOUNT)
        if (excess.isNotEmpty()) db().messages().deleteMessages(accountId, excess)
    }

    private fun db(): LocalCacheDatabase = checkNotNull(database) {
        "LocalCache.initialize must run from Application.onCreate before use"
    }

    private fun CachedConversationEntity.toModel() = ConversationItem(
        chatId = chatId,
        chatType = chatType,
        name = name,
        remark = remark,
        chatContent = chatContent,
        timestampMs = timestampMs,
        unreadMessage = unreadMessage,
        at = at,
        avatarUrl = avatarUrl,
        doNotDisturb = doNotDisturb,
        certificationLevel = certificationLevel,
        sendTimestamp = sendTimestamp,
        latestMessageId = latestMessageId,
        latestMessageSeq = latestMessageSeq,
        latestContentType = latestContentType
    )
    
    suspend fun getCachedConversations(accountId: String): List<ConversationItem> =
        withContext(Dispatchers.IO) {
            if (!cacheEnabled) return@withContext emptyList()
            db().conversations().getConversations(accountId).map { it.toModel() }
        }

    private fun ConversationItem.toEntity(accountId: String, listPosition: Int) = CachedConversationEntity(
        accountId, chatType, chatId, name, remark, chatContent, timestampMs, unreadMessage, at,
        avatarUrl, doNotDisturb, certificationLevel, sendTimestamp, latestMessageId,
        latestMessageSeq, latestContentType, listPosition
    )

    private fun CachedStickyEntity.toModel() = StickyItem(
        id, chatType, chatId, chatName, avatarUrl, certificationLevel
    )

    private fun StickyItem.toEntity(accountId: String, listPosition: Int) = CachedStickyEntity(
        accountId, id, chatType, chatId, chatName, avatarUrl, certificationLevel, listPosition
    )

    private fun MessageItem.toEntity(accountId: String, json: Json): CachedMessageEntity =
        CachedMessageEntity(
            accountId = accountId,
            msgId = msgId,
            chatId = chatId,
            chatType = chatType,
            senderId = senderId,
            senderType = senderType,
            timestamp = timestamp,
            msgSeq = msgSeq,
            updateTimestamp = updateTimestamp,
            payload = json.encodeToString(
                MessageItem.serializer(),
                copy(senderName = "", senderAvatar = "", tags = emptyList())
            )
        )

    private fun MessageItem.toSenderEntity(accountId: String, json: Json) = CachedMessageSenderEntity(
        accountId = accountId,
        chatType = chatType,
        chatId = chatId,
        senderType = senderType,
        senderId = senderId,
        name = senderName,
        avatarUrl = senderAvatar,
        tagsJson = json.encodeToString(ListSerializer(MessageTag.serializer()), tags)
    )

    private fun decodeMessage(row: CachedMessageRow): MessageItem? = runCatching {
        val payload = json.decodeFromString(MessageItem.serializer(), row.payload)
        payload.copy(
            senderName = row.senderName.orEmpty(),
            senderAvatar = row.senderAvatarUrl.orEmpty(),
            tags = row.senderTagsJson
                ?.let { json.decodeFromString(ListSerializer(MessageTag.serializer()), it) }
                .orEmpty()
        )
    }.getOrNull()

    private fun MessageItem.isStrictlyNewerThan(conversation: ConversationItem): Boolean {
        if (msgId.isNotBlank() && msgId == conversation.latestMessageId) return false
        if (msgSeq > 0L && conversation.latestMessageSeq > 0L && msgSeq != conversation.latestMessageSeq) {
            return msgSeq > conversation.latestMessageSeq
        }
        val latestTimestamp = conversation.latestMessageTimestamp
        return timestamp > 0L && (latestTimestamp <= 0L || timestamp > latestTimestamp)
    }
}