package com.juhao.murexide.ui.settings
import com.juhao.murexide.ui.components.AppOutlinedTextField

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.ui.components.SettingsGroupHeader
import com.juhao.murexide.ui.components.SettingsItem
import com.juhao.murexide.ui.icons.AppIcons
import kotlinx.coroutines.launch
import java.io.IOException

@Composable
internal fun DeveloperControl(highlightId: String?, contentPadding: PaddingValues) {
    val context = LocalContext.current.applicationContext
    val storage = remember(context) { SettingsStorage(context) }
    val current by storage.customBaseUrlFlow.collectAsStateWithLifecycle(initialValue = NetworkClient.customBaseUrl)
    var editing by rememberSaveable { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().padding(contentPadding).verticalScroll(rememberScrollState())) {
        SettingsGroupHeader("网络")
        SettingsItem(
            icon = AppIcons.Link,
            title = "修改 Base URL",
            subtitle = current.ifBlank { "使用默认地址" },
            isTop = true,
            isBottom = true,
            id = "developer_base_url",
            highlightId = highlightId,
            onClick = { editing = true }
        )
    }

    if (editing) {
        val scope = rememberCoroutineScope()
        var address by rememberSaveable { mutableStateOf(current.substringAfter("://")) }
        var https by rememberSaveable { mutableStateOf(!current.startsWith("http://")) }
        var saving by remember { mutableStateOf(false) }
        var failed by remember { mutableStateOf(false) }
        val url = remember(address, https) { NetworkClient.parseBaseUrl(address, https) }
        AlertDialog(
            onDismissRequest = { if (!saving) editing = false },
            title = { Text("修改 Base URL") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    AppOutlinedTextField(
                        value = address,
                        onValueChange = { address = it },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving,
                        label = { Text("服务器地址") },
                        placeholder = { Text("example.com:8080") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        isError = url == null,
                        supportingText = {
                            Text(if (url == null) "请输入有效地址，无需协议前缀" else "无需填写协议，留空保存恢复默认地址")
                        }
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("使用 HTTPS", Modifier.weight(1f))
                        Switch(checked = https, onCheckedChange = { https = it }, enabled = !saving)
                    }
                    if (address.isNotBlank()) {
                        Text("API 和 WebSocket 将向该服务器发送登录凭证，请仅使用可信地址。")
                        if (!https) Text("HTTP 和 WS 将明文传输数据。", color = MaterialTheme.colorScheme.error)
                    }
                    if (failed) Text("保存失败，请重试", color = MaterialTheme.colorScheme.error)
                }
            },
            confirmButton = {
                TextButton(enabled = url != null && !saving, onClick = {
                    val value = url ?: return@TextButton
                    saving = true
                    scope.launch {
                        try {
                            storage.setCustomBaseUrl(value)
                            editing = false
                        } catch (_: IOException) {
                            failed = true
                        } finally {
                            saving = false
                        }
                    }
                }) { Text("保存") }
            },
            dismissButton = {
                TextButton(enabled = !saving, onClick = { editing = false }) { Text("取消") }
            }
        )
    }
}
