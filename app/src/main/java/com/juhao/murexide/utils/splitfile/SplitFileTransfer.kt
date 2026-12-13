package com.juhao.murexide.utils.splitfile

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.juhao.murexide.data.MessageContent
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.utils.QiniuUploader
import com.juhao.murexide.utils.sanitizeDownloadFileName
import com.juhao.murexide.utils.saveMediaFileToDownloads
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import com.juhao.murexide.network.NetworkClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit

object SplitFileTransfer {
    private const val MIB = 1024L * 1024
    private const val MAX_MANIFEST = 4 * 1024 * 1024
    private val client = NetworkClient.okHttpClient.newBuilder().connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(120, TimeUnit.SECONDS).followRedirects(false).followSslRedirects(false).build()
    private val hosts = setOf("chat-file.jwznb.com", "chat-file-oss.jwznb.com", "chat-storage1.jwznb.com")

    data class SavedFile(val path: String, val name: String)
    private data class Part(val index: Int, val key: String, val size: Long, val hash: String = "", val sha: String = "")

    fun isManifest(name: String?) = name?.endsWith(".splitfiles", true) == true

    suspend fun send(
        context: Context,
        uri: Uri,
        token: String,
        onProgress: (Float) -> Unit,
        sendMessage: suspend (MessageContent, Int) -> Unit
    ) = withContext(Dispatchers.IO) {
        var name = uri.lastPathSegment?.substringAfterLast('/') ?: "file"
        var size = -1L
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIndex >= 0) name = cursor.getString(nameIndex) ?: name
                if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
            }
        }
        name = sanitizeDownloadFileName(name)
        val uploader = QiniuUploader(context, token, uploadType = 3)
        val threshold = SplitFileSettings.thresholdBytes(context)
        if (!SplitFileSettings.enabled(context) || size in 0..threshold || isManifest(name)) {
            val uploaded = uploader.uploadFromUri(context, uri, onProgress).getOrThrow()
            currentCoroutineContext().ensureActive()
            sendMessage(MessageContent(fileKey = uploaded.key, fileName = name, fileSize = uploaded.fsize), MessageItem.CONTENT_TYPE_FILE)
            return@withContext
        }
        val rickkobe = SplitFileSettings.protocol(context) == SplitFileSettings.RICKKOBE
        val chunkSize = SplitFileSettings.chunkMb(context).coerceAtMost(if (rickkobe) 32 else 40) * MIB
        val folder = File(context.cacheDir, "split_upload_${UUID.randomUUID()}")
        check(folder.mkdir()) { "无法创建分块缓存" }
        try {
            val source = File(folder, "source")
            val sha = MessageDigest.getInstance("SHA-256")
            val md5 = MessageDigest.getInstance("MD5")
            val coroutine = currentCoroutineContext()
            context.contentResolver.openInputStream(uri)?.use { input ->
                source.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var copied = 0L
                    while (true) {
                        coroutine.ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        if (n == 0) continue
                        copied += n
                        check(copied <= RickkobeSplitProtocol.MAX_PARTS * chunkSize) { "文件分块数量超过上限" }
                        output.write(buffer, 0, n)
                        sha.update(buffer, 0, n)
                        md5.update(buffer, 0, n)
                    }
                }
            } ?: error("无法读取文件")
            size = source.length()
            check(size > 0) { "文件为空" }
            val count = ((size + chunkSize - 1) / chunkSize).toInt()
            val mime = context.contentResolver.getType(uri)?.takeIf {
                it.length <= 160 && it.none { c -> c.code < 32 }
            } ?: "application/octet-stream"
            val id = UUID.randomUUID().toString().replace("-", "")
            if (rickkobe) {
                require(RickkobeSplitProtocol.safeName(name)) { "文件名不符合 Yunhu-rickkobe 协议" }
                val manifest = RickkobeSplitProtocol.Manifest(id, name, size, mime, chunkSize, count, hex(sha.digest()), hex(md5.digest()))
                sendMessage(MessageContent(text = RickkobeSplitProtocol.serialize(manifest)), MessageItem.CONTENT_TYPE_TEXT)
            }
            val entries = JSONArray()
            var sentBytes = 0L
            source.inputStream().use { input ->
                repeat(count) { index ->
                    coroutine.ensureActive()
                    val piece = File(folder, "piece.bin")
                    val digest = MessageDigest.getInstance("SHA-256")
                    val partSize = minOf(chunkSize, size - sentBytes)
                    piece.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var remaining = partSize
                        while (remaining > 0) {
                            coroutine.ensureActive()
                            val n = input.read(buffer, 0, minOf(buffer.size.toLong(), remaining).toInt())
                            check(n > 0) { "源文件提前结束" }
                            output.write(buffer, 0, n)
                            digest.update(buffer, 0, n)
                            remaining -= n
                        }
                    }
                    val partName = RickkobeSplitProtocol.partName(id, index, hex(digest.digest()))
                    val uploaded = uploader.upload(piece.absolutePath, onProgress = { fraction ->
                        onProgress(((sentBytes + partSize * fraction) / size).coerceIn(0f, 0.98f))
                    }, resourceKey = if (rickkobe) partName else null).getOrThrow()
                    coroutine.ensureActive()
                    check(uploaded.fsize == partSize) { "第 ${index + 1} 块上传大小不符" }
                    if (rickkobe) {
                        sendMessage(MessageContent(fileKey = uploaded.key, fileName = partName, fileSize = partSize), MessageItem.CONTENT_TYPE_FILE)
                    } else {
                        entries.put(JSONObject().put("index", index).put("key", uploaded.key).put("hash", uploaded.hash).put("size", partSize))
                    }
                    sentBytes += partSize
                    check(piece.delete()) { "无法清理分块缓存" }
                }
            }
            if (!rickkobe) {
                val manifest = JSONObject().put("protocol", "yhchat-splitfiles").put("version", 1)
                    .put("name", name).put("size", size).put("chunkSize", chunkSize).put("count", count)
                    .put("mime", mime).put("createdAt", System.currentTimeMillis()).put("parts", entries)
                val manifestName = name.substringBeforeLast('.', name) + ".splitfiles"
                val file = File(folder, "manifest.splitfiles")
                file.writeText(manifest.toString(), Charsets.UTF_8)
                check(file.length() <= MAX_MANIFEST) { "分块清单过大" }
                val uploaded = uploader.upload(file.absolutePath).getOrThrow()
                coroutine.ensureActive()
                sendMessage(MessageContent(fileKey = uploaded.key, fileName = manifestName, fileSize = uploaded.fsize), MessageItem.CONTENT_TYPE_FILE)
            }
            onProgress(1f)
        } finally {
            check(folder.canonicalFile.parentFile == context.cacheDir.canonicalFile)
            folder.deleteRecursively()
        }
    }

    suspend fun download(
        context: Context,
        anchor: MessageItem,
        initialMessages: List<MessageItem>,
        loadPage: suspend (String?) -> List<MessageItem>,
        onProgress: (Float) -> Unit,
        onCallCreated: (Call) -> Unit
    ): SavedFile = withContext(Dispatchers.IO) {
        val envelope = if (anchor.contentType == MessageItem.CONTENT_TYPE_TEXT) RickkobeSplitProtocol.parse(anchor.content) else null
        val rick = envelope?.manifest
        val name: String
        val size: Long
        val mime: String?
        val parts: List<Part>
        if (rick != null) {
            name = rick.name
            size = rick.size
            mime = rick.mime
            val found = sortedMapOf<Int, RickkobeSplitProtocol.Part>()
            fun ingest(messages: List<MessageItem>) {
                for (message in messages) {
                    if (message.isRecalled || message.deleteTime != 0L || message.senderId != anchor.senderId ||
                        message.senderType != anchor.senderType || message.chatId != anchor.chatId || message.chatType != anchor.chatType) continue
                    val other = if (message.contentType == MessageItem.CONTENT_TYPE_TEXT) RickkobeSplitProtocol.parse(message.content) else null
                    val candidates = if (other != null && other.manifest.id == rick.id) {
                        check(other.manifest == rick) { "同一传输的清单内容冲突" }
                        other.parts
                    } else listOfNotNull(RickkobeSplitProtocol.fromMessage(message, rick))
                    for (part in candidates) {
                        val old = found[part.index]
                        check(old == null || (old.key == part.key && old.size == part.size && old.sha256 == part.sha256)) { "分块索引冲突" }
                        found[part.index] = part
                    }
                }
            }
            ingest(initialMessages)
            var cursor: String? = null
            val visited = hashSetOf<String>()
            for (page in 0 until 1000) {
                currentCoroutineContext().ensureActive()
                if (found.size == rick.count) break
                val messages = loadPage(cursor)
                if (messages.isEmpty()) break
                ingest(messages)
                val oldest = messages.minWithOrNull(compareBy<MessageItem> { it.msgSeq.takeIf { seq -> seq > 0 } ?: Long.MAX_VALUE }.thenBy { it.timestamp }) ?: break
                if (!visited.add(oldest.msgId)) break
                cursor = oldest.msgId
            }
            check(found.size == rick.count) { "分块尚未收齐（${found.size}/${rick.count}），请等待发送完成后重试" }
            parts = found.values.map { Part(it.index, it.key, it.size, sha = it.sha256) }
        } else {
            require(isManifest(anchor.fileName)) { "不支持的分块清单" }
            val manifest = openResource(anchor.fileUrl ?: error("清单地址为空"), onCallCreated).use { response ->
                check(response.isSuccessful) { "清单下载失败：HTTP ${response.code}" }
                val body = response.body
                check(body.contentLength() <= MAX_MANIFEST) { "分块清单过大" }
                val bytes = body.byteStream().use { it.readBytesLimited(MAX_MANIFEST) }
                JSONObject(bytes.toString(Charsets.UTF_8))
            }
            require(manifest.getString("protocol") == "yhchat-splitfiles" && manifest.getInt("version") == 1) { "不支持的分块协议或版本" }
            name = sanitizeDownloadFileName(manifest.getString("name"))
            size = manifest.getLong("size")
            mime = manifest.optString("mime").takeIf { it.isNotBlank() && it != "null" && it.length <= 160 && it.none { c -> c.code < 32 } }
            val chunk = manifest.getLong("chunkSize")
            val entries = manifest.getJSONArray("parts")
            require(entries.length() in 1..RickkobeSplitProtocol.MAX_PARTS && manifest.getInt("count") == entries.length()) { "分块数量无效" }
            require(chunk in 1..40 * MIB && size > 0 && size <= entries.length() * (chunk + 64 * 1024)) { "分块大小无效" }
            parts = (0 until entries.length()).map { n ->
                val entry = entries.getJSONObject(n)
                Part(entry.getInt("index"), entry.getString("key"), entry.getLong("size"), entry.optString("hash"))
            }.sortedBy { it.index }
            require(parts.withIndex().all { (index, part) -> part.index == index && part.size in 1..(chunk + 64 * 1024) } && parts.sumOf { it.size } == size) { "分块索引或大小不符" }
        }
        val folder = File(context.cacheDir, "split_download_${UUID.randomUUID()}")
        check(folder.mkdir()) { "无法创建下载缓存" }
        try {
            val file = File(folder, "merged")
            val wholeSha = MessageDigest.getInstance("SHA-256")
            val wholeMd5 = MessageDigest.getInstance("MD5")
            val coroutine = currentCoroutineContext()
            var total = 0L
            file.outputStream().use { output ->
                for (part in parts) {
                    coroutine.ensureActive()
                    val sha = MessageDigest.getInstance("SHA-256")
                    val etag = QiniuEtag()
                    var written = 0L
                    openResource(part.key, onCallCreated).use { response ->
                        check(response.isSuccessful) { "第 ${part.index + 1} 块下载失败：HTTP ${response.code}" }
                        response.body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                coroutine.ensureActive()
                                val n = input.read(buffer)
                                if (n < 0) break
                                if (n == 0) continue
                                written += n
                                check(written <= part.size) { "第 ${part.index + 1} 块长度超出清单" }
                                output.write(buffer, 0, n)
                                sha.update(buffer, 0, n)
                                etag.update(buffer, n)
                                wholeSha.update(buffer, 0, n)
                                wholeMd5.update(buffer, 0, n)
                                total += n
                                onProgress((total.toFloat() / size).coerceIn(0f, 0.99f))
                            }
                        }
                    }
                    check(written == part.size) { "第 ${part.index + 1} 块大小不符" }
                    check(part.sha.isEmpty() || hex(sha.digest()) == part.sha) { "第 ${part.index + 1} 块 SHA-256 校验失败" }
                    check(part.hash.isEmpty() || etag.finish() == part.hash) { "第 ${part.index + 1} 块 ETag 校验失败" }
                }
            }
            check(file.length() == size) { "合并后文件大小不符" }
            if (rick != null) {
                check(hex(wholeSha.digest()) == rick.sha256 && hex(wholeMd5.digest()) == rick.md5) { "完整文件校验失败" }
            }
            coroutine.ensureActive()
            val saved = saveMediaFileToDownloads(context, file, name, mime)
            SavedFile(saved, name)
        } finally {
            check(folder.canonicalFile.parentFile == context.cacheDir.canonicalFile)
            folder.deleteRecursively()
        }
    }

    private suspend fun openResource(value: String, onCallCreated: (Call) -> Unit): Response {
        var url = (if (value.startsWith("https://") || value.startsWith("http://")) value else "https://chat-file.jwznb.com/${value.trimStart('/')}").toHttpUrl()
        repeat(5) { hop ->
            currentCoroutineContext().ensureActive()
            require(url.isHttps && url.port == 443 && url.host in hosts && url.username.isEmpty() && url.password.isEmpty()) { "不支持的分块资源地址" }
            val call = client.newCall(Request.Builder().url(url).header("Referer", "https://myapp.jwznb.com").build())
            onCallCreated(call)
            val response = call.execute()
            if (response.code !in setOf(301, 302, 303, 307, 308)) return response
            val location = response.header("Location")
            response.close()
            check(hop < 4 && location != null) { "分块资源重定向失败" }
            url = url.resolve(location) ?: error("分块资源地址无效")
        }
        error("分块资源重定向失败")
    }

    private suspend fun InputStream.readBytesLimited(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            currentCoroutineContext().ensureActive()
            val n = read(buffer)
            if (n < 0) break
            check(output.size() + n <= limit) { "分块清单过大" }
            output.write(buffer, 0, n)
        }
        return output.toByteArray()
    }

    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it.toInt() and 255) }

    private class QiniuEtag {
        private val block = MessageDigest.getInstance("SHA-1")
        private val hashes = java.io.ByteArrayOutputStream()
        private var blockBytes = 0
        fun update(buffer: ByteArray, count: Int) {
            var offset = 0
            while (offset < count) {
                val n = minOf(count - offset, 4 * 1024 * 1024 - blockBytes)
                block.update(buffer, offset, n)
                offset += n
                blockBytes += n
                if (blockBytes == 4 * 1024 * 1024) {
                    hashes.write(block.digest())
                    blockBytes = 0
                }
            }
        }
        fun finish(): String {
            if (blockBytes > 0 || hashes.size() == 0) hashes.write(block.digest())
            val bytes = hashes.toByteArray()
            val result = if (bytes.size == 20) byteArrayOf(0x16) + bytes
                else byteArrayOf(0x96.toByte()) + MessageDigest.getInstance("SHA-1").digest(bytes)
            return Base64.encodeToString(result, Base64.URL_SAFE or Base64.NO_WRAP)
        }
    }
}
