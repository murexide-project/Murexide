package com.juhao.murexide.repository

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Build
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.RequiresApi
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.network.NetworkClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed interface AudioTranscriptionState {
    data object Loading : AudioTranscriptionState
    data class Success(val text: String) : AudioTranscriptionState
    data class Error(val message: String) : AudioTranscriptionState
}

/**
 * 语音消息转文字仓储：
 * 1. 优先尝试云湖服务端候选语音转文字接口（若服务端未开放 404 则自动记忆并跳过，避免重复请求）；
 * 2. 回退使用 Android 13+ 官方 [SpeechRecognizer] + [RecognizerIntent.EXTRA_AUDIO_SOURCE]
 *    解码 `.m4a` 语音流为 16-bit 单声道 PCM 进行系统级本地/官方语音转文字。
 */
object SpeechTranscriptionRepository {

    private const val REFERER_KEY = "Referer"
    private const val REFERER_VALUE = "https://myapp.jwznb.com"
    private const val MAX_AUDIO_BYTES = 15L * 1024L * 1024L

    private val candidateApiPaths = listOf(
        "/v1/msg/audio-to-text",
        "/v1/misc/audio-to-text",
        "/v1/audio/to-text"
    )
    private val unsupportedApiPaths: MutableSet<String> =
        Collections.synchronizedSet(mutableSetOf())

    data class CustomSttApiConfig(
        val enabled: Boolean,
        val url: String,
        val apiKey: String,
        val model: String,
        val language: String,
        val prompt: String
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val sttHttpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    private val _states = MutableStateFlow<Map<String, AudioTranscriptionState>>(emptyMap())
    val states: StateFlow<Map<String, AudioTranscriptionState>> = _states.asStateFlow()

    fun resolveSttEndpointUrl(rawUrl: String): String {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return ""
        val parsed = trimmed.toHttpUrlOrNull() ?: return trimmed
        val cleanPath = parsed.encodedPath.trimEnd('/')
        return when {
            cleanPath.isEmpty() -> {
                parsed.newBuilder()
                    .encodedPath("/v1/audio/transcriptions")
                    .build()
                    .toString()
            }
            cleanPath.endsWith("/v1") -> {
                parsed.newBuilder()
                    .encodedPath("$cleanPath/audio/transcriptions")
                    .build()
                    .toString()
            }
            else -> parsed.toString()
        }
    }

    suspend fun loadCustomSttConfig(context: Context): CustomSttApiConfig {
        val storage = SettingsStorage(context.applicationContext)
        return CustomSttApiConfig(
            enabled = storage.getSttApiEnabled(),
            url = storage.getSttApiUrl(),
            apiKey = storage.getSttApiKey(),
            model = storage.getSttApiModel(),
            language = storage.getSttApiLanguage(),
            prompt = storage.getSttApiPrompt()
        )
    }

    suspend fun transcribeLocalAudioFile(context: Context, audioFile: File): String {
        val config = loadCustomSttConfig(context)
        if (!config.enabled || config.url.isBlank()) {
            throw IllegalStateException("未启用或未配置自定义语音转文字 API")
        }
        return transcribeAudioFileWithCustomApi(audioFile, config)
    }

    fun dismiss(msgId: String) {
        _states.update { it - msgId }
    }

    fun transcribeMessage(context: Context, message: MessageItem) {
        val msgId = message.msgId
        val audioUrl = message.audioUrl?.trim().orEmpty()
        if (msgId.isBlank() || audioUrl.isBlank()) return

        val existing = _states.value[msgId]
        if (existing is AudioTranscriptionState.Loading) return

        val appContext = context.applicationContext
        _states.update { it + (msgId to AudioTranscriptionState.Loading) }

        scope.launch {
            val result = runCatching {
                transcribeInternal(appContext, message, audioUrl)
            }
            result.fold(
                onSuccess = { text ->
                    _states.update {
                        it + (msgId to AudioTranscriptionState.Success(text))
                    }
                },
                onFailure = { err ->
                    if (err is CancellationException) throw err
                    _states.update {
                        it + (msgId to AudioTranscriptionState.Error(
                            err.message?.takeIf { m -> m.isNotBlank() } ?: "语音转文字失败"
                        ))
                    }
                }
            )
        }
    }

    private suspend fun transcribeInternal(
        context: Context,
        message: MessageItem,
        audioUrl: String
    ): String {
        val customConfig = loadCustomSttConfig(context)
        if (customConfig.enabled && customConfig.url.isNotBlank()) {
            val downloadedFile = File.createTempFile("yh_stt_api_", ".m4a", context.cacheDir)
            try {
                downloadAudioToFile(audioUrl, downloadedFile)
                return transcribeAudioFileWithCustomApi(downloadedFile, customConfig)
            } finally {
                runCatching { downloadedFile.delete() }.let { }
            }
        }

        val token = AccountStorage.getInstance(context).getCurrentToken().orEmpty()
        if (token.isNotBlank()) {
            tryYunhuServerTranscription(
                token = token,
                message = message,
                audioUrl = audioUrl
            )?.let { serverText ->
                return serverText
            }
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            throw IllegalStateException("云湖开放 API 暂未提供语音转写接口，可在设置中配置语音转文字 API，或升级至 Android 13+")
        }

        return transcribeWithOfficialAndroidAudioSource(context, audioUrl)
    }

    private suspend fun transcribeAudioFileWithCustomApi(
        audioFile: File,
        config: CustomSttApiConfig
    ): String = withContext(Dispatchers.IO) {
        val endpointUrl = resolveSttEndpointUrl(config.url)
        val parsedUrl = endpointUrl.toHttpUrlOrNull()
            ?: throw IllegalStateException("自定义语音转文字 API 地址格式无效")

        if (!audioFile.exists() || audioFile.length() <= 0L) {
            throw IllegalStateException("语音音频文件为空，无法转写")
        }
        if (audioFile.length() > MAX_AUDIO_BYTES) {
            throw IllegalStateException("语音文件过大，暂不支持转写")
        }

        val fileName = audioFile.name.ifBlank { "voice.m4a" }
        val mimeType = when (audioFile.extension.lowercase(Locale.ROOT)) {
            "mp3" -> "audio/mpeg"
            "wav" -> "audio/wav"
            "ogg", "opus" -> "audio/ogg"
            "webm" -> "audio/webm"
            "flac" -> "audio/flac"
            else -> "audio/mp4"
        }

        val multipartBuilder = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart("file", fileName, audioFile.asRequestBody(mimeType.toMediaType()))
            .addFormDataPart("response_format", "json")

        val model = config.model.trim()
        if (model.isNotEmpty()) {
            multipartBuilder.addFormDataPart("model", model)
        }
        val language = config.language.trim()
        if (language.isNotEmpty()) {
            multipartBuilder.addFormDataPart("language", language)
        }
        val prompt = config.prompt.trim()
        if (prompt.isNotEmpty()) {
            multipartBuilder.addFormDataPart("prompt", prompt)
        }

        val requestBuilder = Request.Builder()
            .url(parsedUrl)
            .post(multipartBuilder.build())
            .header("Accept", "application/json, text/plain;q=0.9")

        val apiKey = config.apiKey.trim()
        if (apiKey.isNotEmpty()) {
            requestBuilder.header("Authorization", "Bearer $apiKey")
        }

        sttHttpClient.newCall(requestBuilder.build()).execute().use { resp ->
            val bodyStr = resp.body.string().trim()
            if (!resp.isSuccessful) {
                val errMsg = extractApiErrorMessage(bodyStr)
                    ?: bodyStr.takeIf { it.isNotBlank() && !it.startsWith("<") }?.take(140)
                    ?: "请求失败"
                throw IllegalStateException("API 转写失败（HTTP ${resp.code}）：$errMsg")
            }
            if (bodyStr.isEmpty()) {
                throw IllegalStateException("API 返回内容为空")
            }
            val parsedJson = runCatching {
                json.parseToJsonElement(bodyStr) as? JsonObject
            }.getOrNull()

            val extracted = if (parsedJson != null) {
                extractTranscribedText(parsedJson)
            } else if (!bodyStr.startsWith("<")) {
                bodyStr
            } else {
                null
            }

            extracted?.trim()?.takeIf { it.isNotEmpty() }
                ?: throw IllegalStateException("未识别出有效文字内容")
        }
    }

    private fun extractApiErrorMessage(rawBody: String): String? {
        if (rawBody.isBlank()) return null
        val root = runCatching {
            json.parseToJsonElement(rawBody) as? JsonObject
        }.getOrNull() ?: return null

        val errorObj = root["error"]
        if (errorObj is JsonObject) {
            (errorObj["message"] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                return it.trim()
            }
        } else if (errorObj is JsonPrimitive) {
            errorObj.contentOrNull?.takeIf { it.isNotBlank() }?.let {
                return it.trim()
            }
        }
        return listOf("message", "msg", "detail").firstNotNullOfOrNull { key ->
            (root[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }?.trim()
        }
    }

    private suspend fun tryYunhuServerTranscription(
        token: String,
        message: MessageItem,
        audioUrl: String
    ): String? = withContext(Dispatchers.IO) {
        val baseUrl = NetworkClient.BASE_URL
        val client = NetworkClient.okHttpClient
        val payload = buildJsonObject {
            put("msgId", message.msgId)
            put("chatId", message.chatId)
            put("chatType", message.chatType)
            put("audioUrl", audioUrl)
            put("url", audioUrl)
        }.toString()

        for (path in candidateApiPaths) {
            if (path in unsupportedApiPaths) continue
            try {
                val request = Request.Builder()
                    .url("$baseUrl$path")
                    .post(payload.toRequestBody("application/json".toMediaType()))
                    .header("token", token)
                    .build()
                val text = client.newCall(request).execute().use { resp ->
                    if (resp.code == 404 || resp.code == 405) {
                        unsupportedApiPaths.add(path)
                        return@use null
                    }
                    if (!resp.isSuccessful) return@use null
                    val bodyStr = resp.body.string()
                    val root = runCatching {
                        json.parseToJsonElement(bodyStr) as? JsonObject
                    }.getOrNull() ?: return@use null
                    val code = (root["code"] as? JsonPrimitive)?.intOrNull ?: 0
                    if (code != 1) return@use null
                    extractTranscribedText(root)
                }
                if (!text.isNullOrBlank()) {
                    return@withContext text.trim()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // Ignore and fall back to official Android SpeechRecognizer
            }
        }
        null
    }

    private fun extractTranscribedText(root: JsonObject): String? {
        val direct = listOf("text", "content", "result", "transcript").firstNotNullOfOrNull { key ->
            (root[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        }
        if (direct != null) return direct

        val dataElement = root["data"]
        if (dataElement is JsonPrimitive) {
            return dataElement.contentOrNull?.takeIf { it.isNotBlank() }
        }
        if (dataElement is JsonObject) {
            return listOf("text", "content", "result", "transcript").firstNotNullOfOrNull { key ->
                (dataElement[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
            }
        }
        val segments = root["segments"] as? JsonArray
        if (segments != null && segments.isNotEmpty()) {
            val joined = segments.mapNotNull { seg ->
                ((seg as? JsonObject)?.get("text") as? JsonPrimitive)?.contentOrNull
            }.joinToString("").trim()
            if (joined.isNotEmpty()) return joined
        }
        return null
    }

    private data class DecodedPcmInfo(
        val pcmFile: File,
        val sampleRate: Int,
        val byteCount: Long
    )

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun transcribeWithOfficialAndroidAudioSource(
        context: Context,
        audioUrl: String
    ): String {
        val isOnDevice = runCatching {
            SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        }.getOrDefault(false)
        val isStandard = runCatching {
            SpeechRecognizer.isRecognitionAvailable(context)
        }.getOrDefault(false)

        if (!isOnDevice && !isStandard) {
            throw IllegalStateException("当前系统未安装支持音频转写的官方语音识别服务")
        }

        val downloadedFile = File.createTempFile("yh_voice_", ".m4a", context.cacheDir)
        var decodedPcm: DecodedPcmInfo? = null
        try {
            downloadAudioToFile(audioUrl, downloadedFile)
            decodedPcm = decodeAudioToMono16BitPcm(context, downloadedFile)
            if (decodedPcm.byteCount <= 0L) {
                throw IllegalStateException("语音音频内容为空，无法转写")
            }

            if (isOnDevice) {
                val onDeviceResult = runCatching {
                    recognizePcmFileOnce(
                        context = context,
                        pcmInfo = decodedPcm,
                        preferOnDevice = true
                    )
                }.getOrNull()
                if (!onDeviceResult.isNullOrBlank()) {
                    return onDeviceResult
                }
            }

            if (isStandard) {
                val standardResult = recognizePcmFileOnce(
                    context = context,
                    pcmInfo = decodedPcm,
                    preferOnDevice = false
                )
                if (standardResult.isNotBlank()) {
                    return standardResult
                }
            }

            throw IllegalStateException("未识别出有效文字内容")
        } finally {
            runCatching { downloadedFile.delete() }.let { }
            runCatching { decodedPcm?.pcmFile?.delete() }.let { }
        }
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private suspend fun recognizePcmFileOnce(
        context: Context,
        pcmInfo: DecodedPcmInfo,
        preferOnDevice: Boolean
    ): String {
        val pipe = ParcelFileDescriptor.createPipe()
        val readPfd = pipe[0]
        val writePfd = pipe[1]

        val writerJob = scope.launch {
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(writePfd).use { out ->
                    pcmInfo.pcmFile.inputStream().use { input ->
                        val buffer = ByteArray(4096)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                }
            }.onFailure {
                runCatching { writePfd.close() }.let { }
            }
        }

        try {
            val recognized = withTimeoutOrNull(35_000L) {
                withContext(Dispatchers.Main) {
                    suspendCancellableCoroutine<Result<String>> { cont ->
                        val recognizer = runCatching {
                            if (preferOnDevice) {
                                SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                            } else {
                                SpeechRecognizer.createSpeechRecognizer(context)
                            }
                        }.getOrElse { err ->
                            runCatching { readPfd.close() }.let { }
                            if (cont.isActive) cont.resume(Result.failure(err))
                            return@suspendCancellableCoroutine
                        }

                        var latestPartial = ""
                        var finished = false

                        fun finishWith(res: Result<String>) {
                            if (finished) return
                            finished = true
                            runCatching { readPfd.close() }.let { }
                            runCatching {
                                recognizer.cancel()
                                recognizer.destroy()
                            }.let { }
                            if (cont.isActive) {
                                cont.resume(res)
                            }
                        }

                        cont.invokeOnCancellation {
                            runCatching { readPfd.close() }.let { }
                            runCatching {
                                recognizer.cancel()
                                recognizer.destroy()
                            }.let { }
                        }

                        recognizer.setRecognitionListener(object : RecognitionListener {
                            override fun onReadyForSpeech(params: Bundle?) = Unit
                            override fun onBeginningOfSpeech() = Unit
                            override fun onRmsChanged(rmsdB: Float) = Unit
                            override fun onBufferReceived(buffer: ByteArray?) = Unit
                            override fun onEndOfSpeech() = Unit
                            override fun onEvent(eventType: Int, params: Bundle?) = Unit

                            override fun onPartialResults(partialResults: Bundle?) {
                                val partial = partialResults
                                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    ?.firstOrNull { it.isNotBlank() }
                                    ?.trim()
                                if (!partial.isNullOrEmpty()) {
                                    latestPartial = partial
                                }
                            }

                            override fun onResults(results: Bundle?) {
                                val best = results
                                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                                    ?.firstOrNull { it.isNotBlank() }
                                    ?.trim()
                                    .orEmpty()
                                    .ifBlank { latestPartial }
                                if (best.isNotBlank()) {
                                    finishWith(Result.success(best))
                                } else {
                                    finishWith(Result.failure(IllegalStateException("未识别到有效语音内容")))
                                }
                            }

                            override fun onError(error: Int) {
                                if (latestPartial.isNotBlank()) {
                                    finishWith(Result.success(latestPartial))
                                    return
                                }
                                val message = when (error) {
                                    SpeechRecognizer.ERROR_NO_MATCH,
                                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "未听清语音内容"
                                    SpeechRecognizer.ERROR_NETWORK,
                                    SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "语音识别网络异常，请检查网络"
                                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                                    SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "系统语音服务暂不支持当前语言包"
                                    SpeechRecognizer.ERROR_CANNOT_CHECK_SUPPORT,
                                    SpeechRecognizer.ERROR_CLIENT,
                                    SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "当前系统语音引擎不支持音频流转文字"
                                    else -> "语音转文字失败（错误码 $error）"
                                }
                                finishWith(Result.failure(IllegalStateException(message)))
                            }
                        })

                        val languageTag = Locale.getDefault().toLanguageTag()
                        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                            putExtra(
                                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                            )
                            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
                            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readPfd)
                            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, 1)
                            putExtra(
                                RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING,
                                AudioFormat.ENCODING_PCM_16BIT
                            )
                            putExtra(
                                RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE,
                                pcmInfo.sampleRate
                            )
                        }

                        runCatching {
                            recognizer.startListening(intent)
                        }.onFailure { err ->
                            finishWith(Result.failure(err))
                        }
                    }
                }
            } ?: throw IllegalStateException("语音转文字超时，请重试")

            return recognized.getOrThrow()
        } finally {
            writerJob.cancel()
            runCatching { readPfd.close() }.let { }
            runCatching { writePfd.close() }.let { }
        }
    }

    private suspend fun downloadAudioToFile(url: String, targetFile: File) = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).get()
        if (
            url.contains("chat-img.jwznb.com") ||
            url.contains("jwznb.com") ||
            url.contains("myapp.jwznb.com")
        ) {
            builder.header(REFERER_KEY, REFERER_VALUE)
        }
        NetworkClient.okHttpClient.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) {
                throw IllegalStateException("下载语音失败（HTTP ${response.code}）")
            }
            FileOutputStream(targetFile).use { out ->
                response.body.byteStream().use { input ->
                    val buf = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_AUDIO_BYTES) {
                            throw IllegalStateException("语音文件过大，暂不支持转写")
                        }
                        out.write(buf, 0, read)
                    }
                }
            }
        }
    }

    private suspend fun decodeAudioToMono16BitPcm(
        context: Context,
        audioFile: File
    ): DecodedPcmInfo = withContext(Dispatchers.IO) {
        val pcmFile = File.createTempFile("yh_voice_pcm_", ".pcm", context.cacheDir)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(audioFile.absolutePath)
            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val format = extractor.getTrackFormat(i)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    trackFormat = format
                    break
                }
            }
            val inputFormat = trackFormat ?: throw IllegalStateException("无法解析语音音频轨道")
            val mime = inputFormat.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("不支持的语音编码格式")

            extractor.selectTrack(trackIndex)
            var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else {
                16000
            }
            var channelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            } else {
                1
            }

            val decoder = MediaCodec.createDecoderByType(mime)
            codec = decoder
            decoder.configure(inputFormat, null, null, 0)
            decoder.start()

            val bufferInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var writtenBytes = 0L

            FileOutputStream(pcmFile).use { pcmOut ->
                while (!outputDone) {
                    if (!inputDone) {
                        val inBufIndex = decoder.dequeueInputBuffer(10_000L)
                        if (inBufIndex >= 0) {
                            val inBuf = decoder.getInputBuffer(inBufIndex)
                            if (inBuf != null) {
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    decoder.queueInputBuffer(
                                        inBufIndex,
                                        0,
                                        0,
                                        0L,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    inputDone = true
                                } else {
                                    val presentationTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                                    decoder.queueInputBuffer(
                                        inBufIndex,
                                        0,
                                        sampleSize,
                                        presentationTimeUs,
                                        0
                                    )
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIndex = decoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val newFormat = decoder.outputFormat
                            if (newFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = newFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (newFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channelCount = newFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                                    .coerceAtLeast(1)
                            }
                        }
                        outIndex >= 0 -> {
                            val outBuf = decoder.getOutputBuffer(outIndex)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                val chunk = ByteArray(bufferInfo.size)
                                outBuf.get(chunk)
                                val monoChunk = if (channelCount <= 1) {
                                    chunk
                                } else {
                                    downmix16BitPcmToMono(chunk, channelCount)
                                }
                                pcmOut.write(monoChunk)
                                writtenBytes += monoChunk.size
                            }
                            decoder.releaseOutputBuffer(outIndex, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
                pcmOut.flush()
            }

            DecodedPcmInfo(
                pcmFile = pcmFile,
                sampleRate = sampleRate.coerceIn(8000, 48000),
                byteCount = writtenBytes
            )
        } catch (e: Exception) {
            runCatching { pcmFile.delete() }.let { }
            throw e
        } finally {
            runCatching { codec?.stop() }.let { }
            runCatching { codec?.release() }.let { }
            runCatching { extractor.release() }.let { }
        }
    }

    private fun downmix16BitPcmToMono(interleaved: ByteArray, channels: Int): ByteArray {
        if (channels <= 1 || interleaved.size < channels * 2) return interleaved
        val frameBytes = channels * 2
        val frameCount = interleaved.size / frameBytes
        val src = ByteBuffer.wrap(interleaved).order(ByteOrder.LITTLE_ENDIAN)
        val dst = ByteBuffer.allocate(frameCount * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (frame in 0 until frameCount) {
            var sum = 0
            for (ch in 0 until channels) {
                sum += src.short.toInt()
            }
            val avg = (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
            dst.putShort(avg.toShort())
        }
        return dst.array()
    }
}
