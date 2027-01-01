package com.juhao.murexide.ui.conversationdetail
import com.juhao.murexide.ui.components.AppOutlinedTextField
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.SheetValue

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.juhao.murexide.data.ConversationDetail
import com.juhao.murexide.data.ExtraRemarkItem
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.icons.AppIcons

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FriendRemarkBottomSheet(
    detail: ConversationDetail,
    isSaving: Boolean,
    onDismiss: () -> Unit,
    onSave: (remarkName: String, phoneNumber: String, extraRemarks: List<ExtraRemarkItem>) -> Unit
) {
    val sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden, enabledValues = setOf(SheetValue.Hidden, SheetValue.Expanded))
    var remarkName by remember(detail.chatId, detail.remarkName) {
        mutableStateOf(detail.remarkName.orEmpty())
    }
    var remarkPhone by remember(detail.chatId, detail.remarkPhone) {
        mutableStateOf(detail.remarkPhone.orEmpty())
    }
    val extraList = remember(detail.chatId, detail.extraRemarks) {
        mutableStateListOf<ExtraRemarkItem>().apply {
            addAll(detail.extraRemarks)
        }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isSaving) onDismiss() },
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .animateContentSize(),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "设置好友备注",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "原昵称：${detail.name}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            AppOutlinedTextField(
                value = remarkName,
                onValueChange = { remarkName = it },
                label = { Text("备注名") },
                placeholder = { Text("输入好友备注名（留空恢复原昵称）") },
                singleLine = true,
                enabled = !isSaving,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    if (remarkName.isNotEmpty()) {
                        IconButton(onClick = { remarkName = "" }, enabled = !isSaving) {
                            Icon(AppIcons.Close, contentDescription = "清空备注名", modifier = Modifier.size(20.dp))
                        }
                    }
                }
            )

            AppOutlinedTextField(
                value = remarkPhone,
                onValueChange = { remarkPhone = it },
                label = { Text("电话号码") },
                placeholder = { Text("选填联系号码") },
                singleLine = true,
                enabled = !isSaving,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "扩展备注标签",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                FilledTonalButton(
                    onClick = { extraList.add(ExtraRemarkItem("", "")) },
                    enabled = !isSaving && extraList.size < 10,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("添加字段")
                }
            }

            AnimatedVisibility(
                visible = extraList.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    extraList.forEachIndexed { index, item ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AppOutlinedTextField(
                                    value = item.key,
                                    onValueChange = { extraList[index] = item.copy(key = it) },
                                    label = { Text("标题") },
                                    singleLine = true,
                                    enabled = !isSaving,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(0.42f)
                                )
                                AppOutlinedTextField(
                                    value = item.value,
                                    onValueChange = { extraList[index] = item.copy(value = it) },
                                    label = { Text("内容") },
                                    singleLine = true,
                                    enabled = !isSaving,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(0.58f)
                                )
                                IconButton(
                                    onClick = { extraList.removeAt(index) },
                                    enabled = !isSaving
                                ) {
                                    Icon(
                                        AppIcons.Delete,
                                        contentDescription = "删除此条扩展备注",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isSaving,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Text("取消")
                }
                Button(
                    onClick = { onSave(remarkName, remarkPhone, extraList.toList()) },
                    enabled = !isSaving,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    if (isSaving) {
                        AppLoadingIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Text("保存备注")
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
        }
    }
}
