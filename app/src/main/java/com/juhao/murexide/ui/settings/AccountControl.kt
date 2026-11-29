package com.juhao.murexide.ui.settings

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.datastore.UserAccount
import com.juhao.murexide.repository.UserInfo
import com.juhao.murexide.ui.components.*
import com.juhao.murexide.ui.settings.switchAccount.SwitchAccountActivity
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountControl(
    highlightId: String? = null,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    onLogout: () -> Unit = {},
    currentUserInfo: UserInfo? = null,
    onUserInfoChanged: (UserInfo) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showLogoutDialog by remember { mutableStateOf(false) }
    var showGetTokenDialog by remember { mutableStateOf(false) }
    var showOnlineDevicesDialog by remember { mutableStateOf(false) }

    if (showOnlineDevicesDialog) {
        OnlineDevicesDialog(onDismiss = { showOnlineDevicesDialog = false })
    }
    var securityAction by remember { mutableStateOf<AccountSecurityAction?>(null) }

    securityAction?.let { action ->
        key(action) {
            AccountSecurityDialog(
                action = action,
                currentEmail = currentUserInfo?.email.orEmpty(),
                onDismiss = { securityAction = null },
                onSuccess = { value ->
                    currentUserInfo?.let { info ->
                        onUserInfoChanged(
                            when (action) {
                                AccountSecurityAction.Email, AccountSecurityAction.BindEmail -> info.copy(email = value)
                                AccountSecurityAction.Phone -> info.copy(phone = value)
                                AccountSecurityAction.Password -> info
                            }
                        )
                    }
                }
            )
        }
    }

    val clipboardManager = LocalClipboard.current
    val accountStorage = remember(context.applicationContext) {
        AccountStorage.getInstance(context.applicationContext)
    }

    var currentAccount by remember { mutableStateOf<UserAccount?>(null) }
    LaunchedEffect(Unit) { currentAccount = accountStorage.getCurrentAccount() }

    if (showGetTokenDialog) {
        AlertDialog(
            onDismissRequest = { showGetTokenDialog = false },
            icon = { AutoMirroredIcon(AppIcons.Info, contentDescription = null) },
            title = { Text("提取当前 Token") },
            text = {
                Text(
                    "点击确定按钮复制 Token，请注意不要泄露你的 Token，泄露后果自负！",
                    color = MaterialTheme.colorScheme.error
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showGetTokenDialog = false
                        scope.launch {
                            clipboardManager.setClipEntry(
                                ClipEntry(
                                    ClipData.newPlainText(
                                        "token",
                                        accountStorage.getCurrentToken() ?: ""
                                    )
                                )
                            )
                        }
                        Toast.makeText(context, "复制成功", Toast.LENGTH_SHORT).show()
                    }
                ) { Text("确定", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showGetTokenDialog = false }) { Text("取消") }
            }
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = { showLogoutDialog = false },
            icon = { AutoMirroredIcon(AppIcons.Logout, contentDescription = null) },
            title = { Text("退出登录") },
            text = { Text("确定要退出当前账号吗？") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showLogoutDialog = false
                        onLogout()
                    }
                ) { Text("退出", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showLogoutDialog = false }) { Text("取消") }
            }
        )
    }

    val securityActions = AccountSecurityAction.entries.filter { action ->
        when (action) {
            AccountSecurityAction.BindEmail -> currentUserInfo?.email?.isBlank() == true
            AccountSecurityAction.Email -> currentUserInfo?.email?.isNotBlank() == true
            else -> true
        }
    }
    val allIds = buildList {
        if (currentAccount != null) addAll(listOf("header_current_account", "current_account"))
        add("header_account")
        add("account_switch")
        addAll(securityActions.map { it.id })
        addAll(listOf("account_devices", "account_token", "account_logout"))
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
            bottom = contentPadding.calculateBottomPadding() + 16.dp
        )
    ) {
        currentAccount?.let { account ->
            item { SettingsGroupHeader("当前账号") }
            item {
                SettingsGroupSurface(isTop = true, isBottom = true) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Avatar(url = account.avatar, size = 52.dp)
                        Spacer(Modifier.width(16.dp))
                        Column {
                            Text(account.username, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                "ID: ${account.id}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        item { SettingsGroupHeader("账号") }
        item {
            SettingsGroupSurface(isTop = true, isBottom = false, id = "account_switch", highlightId = highlightId) {
                SettingsItem(
                    icon = AppIcons.People,
                    title = "切换账号",
                    onClick = {
                        context.startActivity(Intent(context, SwitchAccountActivity::class.java))
                    }
                )
            }
        }
        securityActions.forEach { action ->
            item(key = action.id) {
                SettingsGroupSurface(isTop = false, isBottom = false, id = action.id, highlightId = highlightId) {
                    SettingsItem(
                        icon = if (action == AccountSecurityAction.Password) AppIcons.Lock else AppIcons.Edit,
                        title = action.title,
                        subtitle = when (action) {
                            AccountSecurityAction.Email -> currentUserInfo?.email
                            AccountSecurityAction.Phone -> currentUserInfo?.phone?.ifBlank { "未绑定手机号" }
                            else -> null
                        },
                        onClick = {
                            when {
                                action == AccountSecurityAction.Password && currentUserInfo == null ->
                                    Toast.makeText(context, "暂未获取账号信息，请稍后重试", Toast.LENGTH_SHORT).show()
                                action == AccountSecurityAction.Password && currentUserInfo?.email?.isBlank() == true ->
                                    Toast.makeText(context, "请先绑定邮箱后再修改密码", Toast.LENGTH_SHORT).show()
                                else -> securityAction = action
                            }
                        }
                    )
                }
            }
        }
        item(key = "account_devices") {
            SettingsGroupSurface(isTop = false, isBottom = false, id = "account_devices", highlightId = highlightId) {
                SettingsItem(
                    icon = AppIcons.LaptopChromebook,
                    title = "在线设备",
                    onClick = { showOnlineDevicesDialog = true }
                )
            }
        }
        item {
            SettingsGroupSurface(isTop = false, isBottom = false, id = "account_token", highlightId = highlightId) {
                SettingsItem(
                    icon = AppIcons.Key,
                    title = "提取账号 Token",
                    subtitle = "提取当前账号的 Token 至剪贴板",
                    isDestructive = true,
                    onClick = { showGetTokenDialog = true }
                )
            }
        }
        item {
            SettingsGroupSurface(isTop = false, isBottom = true, id = "account_logout", highlightId = highlightId) {
                SettingsItem(
                    icon = AppIcons.Logout,
                    title = "退出登录",
                    isDestructive = true,
                    onClick = { showLogoutDialog = true }
                )
            }
        }
    }
}