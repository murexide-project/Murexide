package com.juhao.murexide.ui.components
import com.juhao.murexide.ui.components.AppSlider

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.juhao.murexide.data.GroupMember

@Composable
internal fun MemberManagementDialogs(
    kickTarget: GroupMember?,
    gagTarget: GroupMember?,
    adminTarget: GroupMember?,
    showKickConfirm: Boolean,
    showGagDialog: Boolean,
    showAdminConfirm: Boolean,
    onDismiss: () -> Unit,
    onConfirmKick: () -> Unit,
    onConfirmGag: (Int) -> Unit,
    onConfirmAdminToggle: () -> Unit
) {
    val gagOptions = listOf(
        600 to "10分钟",
        3600 to "1小时",
        21600 to "6小时",
        43200 to "12小时",
        -1 to "永久"
    )
    var selectedGagIndex by remember(gagTarget?.userId) { mutableIntStateOf(0) }
    if (showKickConfirm) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text("踢出成员") },
            text = { Text("确定要踢出 ${kickTarget?.name ?: "该成员"} 吗？") },
            confirmButton = {
                TextButton(onClick = onConfirmKick) {
                    Text("踢出", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
        )
    }
    if (showGagDialog) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(if (gagTarget?.isGag == true) "取消禁言" else "禁言 ${gagTarget?.name ?: ""}") },
            text = {
                if (gagTarget?.isGag == true) {
                    Text("确定要取消 ${gagTarget.name} 的禁言吗？")
                } else {
                    Column {
                        Text("禁言时长：${gagOptions[selectedGagIndex].second}")
                        AppSlider(
                            value = selectedGagIndex.toFloat(),
                            onValueChange = { selectedGagIndex = it.toInt() },
                            valueRange = 0f..gagOptions.lastIndex.toFloat(),
                            steps = gagOptions.lastIndex - 1
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("10分钟", style = MaterialTheme.typography.labelSmall)
                            Text("永久", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onConfirmGag(if (gagTarget?.isGag == true) 0 else gagOptions[selectedGagIndex].first)
                    }
                ) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
        )
    }
    if (showAdminConfirm) {
        val target = adminTarget ?: return
        val isAdmin = target.permissionLevel == 2
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(if (isAdmin) "取消管理员" else "设置管理员") },
            text = {
                Text(
                    if (isAdmin) {
                        "确定要取消 ${target.name.ifBlank { "该成员" }} 的管理员权限吗？"
                    } else {
                        "确定要设置 ${target.name.ifBlank { "该成员" }} 为管理员吗？"
                    }
                )
            },
            confirmButton = { TextButton(onClick = onConfirmAdminToggle) { Text("确定") } },
            dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } }
        )
    }
}
