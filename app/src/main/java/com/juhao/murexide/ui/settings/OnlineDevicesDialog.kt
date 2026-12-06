package com.juhao.murexide.ui.settings

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.proto.user.DeviceInfo
import com.juhao.murexide.repository.AuthRepository
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.utils.DeviceIdProvider
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun OnlineDevicesDialog(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { AuthRepository() }
    val storage = remember(context.applicationContext) {
        AccountStorage.getInstance(context.applicationContext)
    }
    val currentDeviceId = remember { DeviceIdProvider.get(context) }
    val dateFormat = remember { SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()) }
    var devices by remember { mutableStateOf<List<DeviceInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    var refreshKey by remember { mutableIntStateOf(0) }

    LaunchedEffect(refreshKey) {
        loading = true
        error = null
        val token = storage.getCurrentToken()
        if (token.isNullOrBlank()) {
            error = "当前账号未登录，请重新登录"
        } else {
            repository.getOnlineDevices(token)
                .onSuccess { result ->
                    devices = result.sortedWith(
                        compareByDescending<DeviceInfo> { it.device_id == currentDeviceId }
                            .thenByDescending { it.login_timestamp }
                    )
                }
                .onFailure { error = it.message ?: "获取在线设备失败" }
        }
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("在线设备") },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (loading) {
                    item {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            AppLoadingIndicator(modifier = Modifier.size(24.dp))
                        }
                    }
                }
                error?.let { message ->
                    item { Text(message, color = MaterialTheme.colorScheme.error) }
                }
                if (!loading && error == null && devices.isEmpty()) {
                    item { Text("暂无在线设备") }
                }
                itemsIndexed(devices) { index, device ->
                    val platform = when (device.platform.lowercase(Locale.ROOT)) {
                        "android" -> "Android"
                        "windows" -> "Windows"
                        "web" -> "网页版"
                        "ios" -> "iOS"
                        "mac", "macos" -> "macOS"
                        "linux" -> "Linux"
                        else -> device.platform.ifBlank { "未知平台" }
                    }
                    val loginTime = remember(device.login_timestamp) {
                        if (device.login_timestamp <= 0L) "未知时间"
                        else runCatching {
                            dateFormat.format(Date(Math.multiplyExact(device.login_timestamp, 1000L)))
                        }.getOrDefault("未知时间")
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = if (device.device_id == currentDeviceId) "$platform · 当前设备" else platform,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text("设备 ID：${device.device_id.ifBlank { "未知" }}", style = MaterialTheme.typography.bodySmall)
                        Text("登录时间：$loginTime", style = MaterialTheme.typography.bodySmall)
                    }
                    if (index < devices.lastIndex) {
                        Spacer(Modifier.height(12.dp))
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    loading = true
                    refreshKey++
                },
                enabled = !loading
            ) { Text("刷新") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("关闭") }
        }
    )
}
