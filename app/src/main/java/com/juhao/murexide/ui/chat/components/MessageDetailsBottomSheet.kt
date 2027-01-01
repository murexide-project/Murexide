package com.juhao.murexide.ui.chat.components
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.utils.formatTimestamp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MessageDetailsBottomSheet(
    message: MessageItem,
    onDismiss: () -> Unit,
    bubble: @Composable () -> Unit
) {
    val details = remember(message) {
        buildList {
            add("消息 ID" to message.msgId)
            add("消息类型" to message.getDisplayText())
            add("发送者 ID" to message.senderId)
            add("发送者名称" to message.senderName)
            add("会话 ID" to message.chatId)
            add("消息序号" to message.msgSeq.toString())
            add("发送时间" to formatTimestamp(message.timestamp, alwaysFullDate = true))
            add("时间戳" to message.timestamp.toString())
            add("消息方向" to if (message.isMine) "发送" else "接收")
            add("已编辑" to if (message.isEdited) "是" else "否")
            add("已撤回" to if (message.isRecalled) "是" else "否")
            message.quoteMsgId?.takeIf { it.isNotBlank() }?.let {
                add("引用消息 ID" to it)
            }
            message.fileName?.takeIf { it.isNotBlank() }?.let {
                add("文件名" to it)
            }
            message.fileSize?.let { add("文件大小" to "$it 字节") }
            message.cmdId?.let { add("指令 ID" to it.toString()) }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    ) {
        LazyColumn(modifier = Modifier.fillMaxWidth()) {
            item {
                Text(
                    text = "消息详情",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
            }
            item {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 16.dp)) {
                    bubble()
                }
                HorizontalDivider()
            }
            items(details, key = { it.first }) { (label, value) ->
                ListItem(
                    supportingContent = {
                        SelectionContainer {
                            Text(value.ifBlank { "无" })
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = Color.Transparent)
                ) {
                    Text(label)
                }
            }
        }
    }
}
