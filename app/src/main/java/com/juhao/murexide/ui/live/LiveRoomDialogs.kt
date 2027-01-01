package com.juhao.murexide.ui.live
import com.juhao.murexide.ui.components.AppOutlinedTextField

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.juhao.murexide.ui.icons.AppIcons

internal sealed interface LiveRoomDialogState {
    data class Options(
        val title: String,
        val options: List<LiveRoomDialogOption>
    ) : LiveRoomDialogState

    data class Input(
        val title: String,
        val initialValue: String,
        val hint: String,
        val confirmLabel: String,
        val onConfirm: (String) -> Unit
    ) : LiveRoomDialogState

    data class Confirm(
        val title: String,
        val message: String,
        val confirmLabel: String,
        val onConfirm: () -> Unit
    ) : LiveRoomDialogState

    data class StreamInfo(
        val url: String,
        val streamKey: String,
        val onCopy: (String) -> Unit
    ) : LiveRoomDialogState
}

internal data class LiveRoomDialogOption(
    val label: String,
    val onClick: () -> Unit
)

private fun dialogIcon(title: String): ImageVector = when (title) {
    "视频" -> AppIcons.Videocam
    "声音" -> AppIcons.GraphicEq
    "房间设置" -> AppIcons.Settings
    "修改房间标题" -> AppIcons.Edit
    "关闭语音频道" -> AppIcons.CallEnd
    "推流信息" -> AppIcons.Info
    else -> AppIcons.Info
}

private fun optionIcon(label: String): ImageVector = when {
    label.contains("摄像头") -> if (label.startsWith("关闭")) {
        AppIcons.VideocamOff
    } else {
        AppIcons.Videocam
    }
    label.contains("麦克风") -> if (label.startsWith("关闭")) {
        AppIcons.MicOff
    } else {
        AppIcons.Mic
    }
    label.contains("屏幕") -> AppIcons.Screenshot
    label.contains("声音") || label.contains("录音") -> AppIcons.GraphicEq
    label.contains("标题") -> AppIcons.Edit
    label.contains("关闭语音频道") -> AppIcons.CallEnd
    label.contains("推流") -> AppIcons.Info
    else -> AppIcons.Circle
}

@Composable
private fun DialogTitle(
    icon: ImageVector,
    title: String
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.size(38.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
internal fun LiveRoomDialogOverlay(
    dialogState: State<LiveRoomDialogState?>,
    onDismiss: () -> Unit
) {
    dialogState.value?.let { state ->
        LiveRoomDialogHost(state, onDismiss)
    }
}

@Composable
private fun LiveRoomDialogHost(
    state: LiveRoomDialogState,
    onDismiss: () -> Unit
) {
    when (state) {
        is LiveRoomDialogState.Options -> OptionsDialog(state, onDismiss)
        is LiveRoomDialogState.Input -> InputDialog(state, onDismiss)
        is LiveRoomDialogState.Confirm -> ConfirmDialog(state, onDismiss)
        is LiveRoomDialogState.StreamInfo -> StreamInfoDialog(state, onDismiss)
    }
}

@Composable
private fun OptionsDialog(
    state: LiveRoomDialogState.Options,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            DialogTitle(dialogIcon(state.title), state.title)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                state.options.forEach { option ->
                    Surface(
                        onClick = {
                            onDismiss()
                            option.onClick()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = optionIcon(option.label),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(12.dp))
                            Text(
                                text = option.label,
                                style = MaterialTheme.typography.bodyLarge
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun InputDialog(
    state: LiveRoomDialogState.Input,
    onDismiss: () -> Unit
) {
    var value by remember(state) { mutableStateOf(state.initialValue) }
    var error by remember(state) { mutableStateOf<String?>(null) }

    fun submit() {
        val text = value.trim()
        if (text.isBlank()) {
            error = "标题不能为空"
            return
        }
        onDismiss()
        state.onConfirm(text)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            DialogTitle(dialogIcon(state.title), state.title)
        },
        text = {
            Column {
                AppOutlinedTextField(
                    value = value,
                    onValueChange = {
                        value = it
                        if (error != null) error = null
                    },
                    label = { Text(state.hint) },
                    singleLine = true,
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { submit() })
                )
                error?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(start = 4.dp, top = 6.dp)
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { submit() }) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(state.confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun ConfirmDialog(
    state: LiveRoomDialogState.Confirm,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            DialogTitle(dialogIcon(state.title), state.title)
        },
        text = {
            Text(
                text = state.message,
                style = MaterialTheme.typography.bodyMedium
            )
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismiss()
                    state.onConfirm()
                }
            ) {
                Icon(
                    imageVector = AppIcons.Check,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = state.confirmLabel,
                    color = MaterialTheme.colorScheme.error
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}

@Composable
private fun StreamInfoDialog(
    state: LiveRoomDialogState.StreamInfo,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            DialogTitle(dialogIcon("推流信息"), "推流信息")
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StreamInfoRow(
                    label = "推流地址",
                    value = state.url,
                    displayValue = state.url.ifBlank { "无" },
                    onCopy = { state.onCopy(state.url) }
                )
                StreamInfoRow(
                    label = "推流码",
                    value = state.streamKey,
                    displayValue = state.streamKey.ifBlank { "无" },
                    onCopy = { state.onCopy(state.streamKey) }
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("关闭")
            }
        }
    )
}

@Composable
private fun StreamInfoRow(
    label: String,
    value: String,
    displayValue: String,
    onCopy: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = displayValue,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            IconButton(
                onClick = onCopy,
                enabled = value.isNotBlank()
            ) {
                Icon(
                    imageVector = AppIcons.ContentCopy,
                    contentDescription = "复制$label",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}
