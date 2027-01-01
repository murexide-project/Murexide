package com.juhao.murexide.ui.settings

import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.repository.SpeechTranscriptionRepository
import com.juhao.murexide.ui.components.CustomItemCell
import com.juhao.murexide.ui.components.SettingsGroupHeader
import com.juhao.murexide.ui.components.SettingsGroupSurface
import com.juhao.murexide.ui.components.SettingsSwitchItem
import com.juhao.murexide.ui.components.rememberSyncedTextFieldState
import com.juhao.murexide.ui.icons.AppIcons
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

private data class SttServicePreset(
    val id: String,
    val label: String,
    val url: String,
    val model: String
)

private val SttPresets = listOf(
    SttServicePreset(
        id = "siliconflow",
        label = "硅基流动 SenseVoice",
        url = "https://api.siliconflow.cn/v1/audio/transcriptions",
        model = "FunAudioLLM/SenseVoiceSmall"
    ),
    SttServicePreset(
        id = "openai",
        label = "OpenAI Whisper",
        url = "https://api.openai.com/v1/audio/transcriptions",
        model = "whisper-1"
    ),
    SttServicePreset(
        id = "groq",
        label = "Groq Whisper",
        url = "https://api.groq.com/openai/v1/audio/transcriptions",
        model = "whisper-large-v3-turbo"
    )
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SpeechToTextControl(
    highlightId: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp)
) {
    val context = LocalContext.current
    val settingsStorage = remember(context.applicationContext) {
        SettingsStorage(context.applicationContext)
    }
    val scope = rememberCoroutineScope()

    val sttEnabled by settingsStorage.sttApiEnabledFlow.collectAsStateWithLifecycle(initialValue = false)

    var urlInput by remember { mutableStateOf("") }
    var apiKeyInput by remember { mutableStateOf("") }
    var modelInput by remember { mutableStateOf(SettingsStorage.DEFAULT_STT_MODEL) }
    var languageInput by remember { mutableStateOf("") }
    var promptInput by remember { mutableStateOf("") }
    var showApiKey by remember { mutableStateOf(false) }
    var urlError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        urlInput = settingsStorage.getSttApiUrl()
        apiKeyInput = settingsStorage.getSttApiKey()
        modelInput = settingsStorage.getSttApiModel()
        languageInput = settingsStorage.getSttApiLanguage()
        promptInput = settingsStorage.getSttApiPrompt()
    }

    val urlState = rememberSyncedTextFieldState(urlInput) {
        urlInput = it
        urlError = null
    }
    val apiKeyState = rememberSyncedTextFieldState(apiKeyInput) { apiKeyInput = it }
    val modelState = rememberSyncedTextFieldState(modelInput) { modelInput = it }
    val languageState = rememberSyncedTextFieldState(languageInput) { languageInput = it }
    val promptState = rememberSyncedTextFieldState(promptInput) { promptInput = it }

    val resolvedEndpoint = remember(urlInput) {
        SpeechTranscriptionRepository.resolveSttEndpointUrl(urlInput)
    }

    fun validateUrlOrShowError(raw: String, requireNonEmpty: Boolean): Boolean {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            if (requireNonEmpty) {
                urlError = "启用自定义 API 时请填写接口地址"
                return false
            }
            urlError = null
            return true
        }
        val resolved = SpeechTranscriptionRepository.resolveSttEndpointUrl(trimmed)
        val parsed = resolved.toHttpUrlOrNull()
        if (parsed == null || (parsed.scheme != "https" && parsed.scheme != "http")) {
            urlError = "请输入有效的 http:// 或 https:// 接口地址"
            return false
        }
        urlError = null
        return true
    }

    val allIds = remember {
        listOf(
            "header_stt_switch",
            "stt_api_enable",
            "header_stt_config",
            "stt_api_presets",
            "stt_api_url",
            "stt_api_key",
            "stt_api_model",
            "stt_api_language",
            "stt_api_prompt",
            "stt_api_actions"
        )
    }

    val listState = rememberLazyListState()
    LaunchedEffect(highlightId, allIds) {
        if (!highlightId.isNullOrBlank()) {
            val index = allIds.indexOf(highlightId)
            if (index >= 0) listState.animateScrollToItem(index)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = contentPadding.calculateTopPadding(),
            bottom = contentPadding.calculateBottomPadding() + 24.dp
        )
    ) {
        item { SettingsGroupHeader("语音转文字引擎") }
        item {
            SettingsSwitchItem(
                icon = AppIcons.GraphicEq,
                title = "启用自定义语音转文字 API",
                subtitle = if (sttEnabled) {
                    "已启用：语音消息「转文字」与聊天输入「语音转文字」均使用下方自定义 API"
                } else {
                    "未启用：默认使用系统官方语音识别引擎；开启后接入兼容 OpenAI /v1/audio/transcriptions 的接口"
                },
                checked = sttEnabled,
                onCheckedChange = { checked ->
                    if (checked && !validateUrlOrShowError(urlInput, requireNonEmpty = true)) {
                        Toast.makeText(context, "请先填写有效的 API 接口地址", Toast.LENGTH_SHORT).show()
                        return@SettingsSwitchItem
                    }
                    scope.launch {
                        if (checked) {
                            settingsStorage.setSttApiConfig(
                                url = urlInput,
                                apiKey = apiKeyInput,
                                model = modelInput.ifBlank { SettingsStorage.DEFAULT_STT_MODEL },
                                language = languageInput,
                                prompt = promptInput
                            )
                        }
                        settingsStorage.setSttApiEnabled(checked)
                    }
                },
                isTop = true,
                isBottom = true,
                id = "stt_api_enable",
                highlightId = highlightId
            )
        }

        item { SettingsGroupHeader("API 接口配置") }
        item {
            SettingsGroupSurface(
                isTop = true,
                isBottom = false,
                id = "stt_api_presets",
                highlightId = highlightId
            ) {
                CustomItemCell {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = AppIcons.Tune,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "常用服务快捷填充",
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            SttPresets.forEach { preset ->
                                val selected = resolvedEndpoint.equals(preset.url, ignoreCase = true) &&
                                    modelInput.trim() == preset.model
                                FilterChip(
                                    selected = selected,
                                    onClick = {
                                        urlInput = preset.url
                                        modelInput = preset.model
                                        urlError = null
                                    },
                                    label = { Text(preset.label) },
                                    modifier = Modifier.testTag("stt_preset_${preset.id}")
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            SettingsGroupSurface(
                isTop = false,
                isBottom = false,
                id = "stt_api_url",
                highlightId = highlightId
            ) {
                CustomItemCell {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            state = urlState,
                            label = { Text("API 接口地址") },
                            placeholder = { Text("https://api.openai.com/v1/audio/transcriptions") },
                            leadingIcon = {
                                Icon(AppIcons.Link, contentDescription = null)
                            },
                            isError = urlError != null,
                            supportingText = {
                                when {
                                    urlError != null -> Text(urlError.orEmpty())
                                    resolvedEndpoint.isNotBlank() && resolvedEndpoint != urlInput.trim() -> {
                                        Text("实际请求地址：$resolvedEndpoint")
                                    }
                                    else -> {
                                        Text("支持填写完整接口路径或基础域名（自动补全 /v1/audio/transcriptions）")
                                    }
                                }
                            },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                            lineLimits = TextFieldLineLimits.SingleLine,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("stt_api_url_input")
                        )
                    }
                }
            }
        }

        item {
            SettingsGroupSurface(
                isTop = false,
                isBottom = false,
                id = "stt_api_key",
                highlightId = highlightId
            ) {
                CustomItemCell {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (showApiKey) {
                            OutlinedTextField(
                                state = apiKeyState,
                                label = { Text("API Key（可选）") },
                                placeholder = { Text("sk-...") },
                                leadingIcon = {
                                    Icon(AppIcons.Key, contentDescription = null)
                                },
                                trailingIcon = {
                                    IconButton(onClick = { showApiKey = false }) {
                                        Icon(AppIcons.VisibilityOff, contentDescription = "隐藏 API Key")
                                    }
                                },
                                supportingText = {
                                    Text("作为 Authorization: Bearer 请求头发送，自建免鉴权接口可留空")
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                lineLimits = TextFieldLineLimits.SingleLine,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("stt_api_key_input")
                            )
                        } else {
                            OutlinedSecureTextField(
                                state = apiKeyState,
                                label = { Text("API Key（可选）") },
                                placeholder = { Text("sk-...") },
                                leadingIcon = {
                                    Icon(AppIcons.Key, contentDescription = null)
                                },
                                trailingIcon = {
                                    IconButton(onClick = { showApiKey = true }) {
                                        Icon(AppIcons.Visibility, contentDescription = "显示 API Key")
                                    }
                                },
                                supportingText = {
                                    Text("作为 Authorization: Bearer 请求头发送，自建免鉴权接口可留空")
                                },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("stt_api_key_input")
                            )
                        }
                    }
                }
            }
        }

        item {
            SettingsGroupSurface(
                isTop = false,
                isBottom = false,
                id = "stt_api_model",
                highlightId = highlightId
            ) {
                CustomItemCell {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            state = modelState,
                            label = { Text("模型名称") },
                            placeholder = { Text(SettingsStorage.DEFAULT_STT_MODEL) },
                            leadingIcon = {
                                Icon(AppIcons.SmartToy, contentDescription = null)
                            },
                            supportingText = {
                                Text("例如 whisper-1、FunAudioLLM/SenseVoiceSmall、whisper-large-v3-turbo")
                            },
                            lineLimits = TextFieldLineLimits.SingleLine,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("stt_api_model_input")
                        )
                    }
                }
            }
        }

        item {
            SettingsGroupSurface(
                isTop = false,
                isBottom = false,
                id = "stt_api_language",
                highlightId = highlightId
            ) {
                CustomItemCell {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            state = languageState,
                            label = { Text("识别语言代码（可选）") },
                            placeholder = { Text("留空自动检测，如 zh、en、ja") },
                            leadingIcon = {
                                Icon(AppIcons.TextFields, contentDescription = null)
                            },
                            lineLimits = TextFieldLineLimits.SingleLine,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("stt_api_language_input")
                        )
                    }
                }
            }
        }

        item {
            SettingsGroupSurface(
                isTop = false,
                isBottom = false,
                id = "stt_api_prompt",
                highlightId = highlightId
            ) {
                CustomItemCell {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            state = promptState,
                            label = { Text("提示词 / 热词（可选）") },
                            placeholder = { Text("提供专有名词或标点示例以提升识别准确度") },
                            leadingIcon = {
                                Icon(AppIcons.Edit, contentDescription = null)
                            },
                            lineLimits = TextFieldLineLimits.MultiLine(
                                minHeightInLines = 1,
                                maxHeightInLines = 3
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("stt_api_prompt_input")
                        )
                    }
                }
            }
        }

        item {
            SettingsGroupSurface(
                isTop = false,
                isBottom = true,
                id = "stt_api_actions",
                highlightId = highlightId
            ) {
                CustomItemCell {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    settingsStorage.clearSttApiConfig()
                                    urlInput = ""
                                    apiKeyInput = ""
                                    modelInput = SettingsStorage.DEFAULT_STT_MODEL
                                    languageInput = ""
                                    promptInput = ""
                                    urlError = null
                                    Toast.makeText(context, "已清空自定义 API 配置", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("stt_reset_config_button")
                        ) {
                            Text("清空配置")
                        }

                        Button(
                            onClick = {
                                if (!validateUrlOrShowError(urlInput, requireNonEmpty = sttEnabled)) {
                                    return@Button
                                }
                                val finalModel = modelInput.trim().ifEmpty {
                                    SettingsStorage.DEFAULT_STT_MODEL
                                }
                                modelInput = finalModel
                                scope.launch {
                                    settingsStorage.setSttApiConfig(
                                        url = urlInput,
                                        apiKey = apiKeyInput,
                                        model = finalModel,
                                        language = languageInput,
                                        prompt = promptInput
                                    )
                                    Toast.makeText(context, "语音转文字 API 配置已保存", Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("stt_save_config_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("保存配置")
                        }
                    }
                }
            }
        }
    }
}
