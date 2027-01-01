package com.juhao.murexide.ui.components
import com.juhao.murexide.ui.components.AppOutlinedTextField

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.juhao.murexide.repository.ReportRepository
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.utils.QiniuUploader
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ReportDialog(
    token: String,
    chatId: String,
    chatType: Int,
    chatName: String,
    onDismiss: () -> Unit,
    onSuccess: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember { ReportRepository() }
    var reason by remember { mutableStateOf("") }
    var content by remember { mutableStateOf("") }
    var imageUrl by remember { mutableStateOf("") }
    var isUploadingImage by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val imagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        scope.launch {
            isUploadingImage = true
            QiniuUploader(
                context = context,
                userToken = token,
                uploadType = 1
            ).uploadFromUri(context, uri)
                .onSuccess { response ->
                    imageUrl = response.key
                    error = null
                }
                .onFailure { e ->
                    Toast.makeText(context, e.message ?: "截图上传失败", Toast.LENGTH_SHORT).show()
                }
            isUploadingImage = false
        }
    }

    val reasons = listOf(
        "色情低俗",
        "时政不实信息",
        "垃圾广告",
        "青少年不易",
        "辱骂攻击",
        "侵犯权益",
        "违法犯罪",
        "开盒网暴",
        "其他"
    )

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        icon = { Icon(AppIcons.Report, contentDescription = null) },
        title = { Text("举报") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "举报理由",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                reasons.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = !isSubmitting) {
                                reason = item
                                error = null
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = reason == item,
                            onClick = {
                                reason = item
                                error = null
                            },
                            enabled = !isSubmitting
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = item,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                AppOutlinedTextField(
                    value = content,
                    onValueChange = { content = it },
                    label = { Text("补充说明") },
                    minLines = 3,
                    maxLines = 6,
                    enabled = !isSubmitting,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                if (imageUrl.isBlank()) {
                    OutlinedButton(
                        onClick = {
                            imagePicker.launch(
                                PickVisualMediaRequest(
                                    ActivityResultContracts.PickVisualMedia.ImageOnly
                                )
                            )
                        },
                        enabled = !isSubmitting && !isUploadingImage,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (isUploadingImage) {
                            AppLoadingIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("上传中…")
                        } else {
                            Icon(AppIcons.Image, null, Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("添加截图（可选）")
                        }
                    }
                } else {
                    Box {
                        val reportImageRequest = remember(imageUrl) {
                            ImageRequest.Builder(context)
                                .data("https://chat-img.jwznb.com/${imageUrl}")
                                .setHeader("Referer", "https://myapp.jwznb.com")
                                .crossfade(true)
                                .build()
                        }
                        AsyncImage(
                            model = reportImageRequest,
                            contentDescription = "举报截图",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(12.dp)),
                            contentScale = ContentScale.Crop
                        )
                        if (!isSubmitting) {
                            IconButton(
                                onClick = { imageUrl = "" },
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Icon(AppIcons.Close, contentDescription = "移除截图")
                            }
                        }
                    }
                }
                error?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (!isSubmitting) {
                        when {
                            reason.isBlank() -> error = "请选择举报理由"
                            content.isBlank() -> error = "请填写举报内容"
                            else -> {
                                isSubmitting = true
                                error = null
                                scope.launch {
                                    repository.submitReport(
                                        token = token,
                                        chatId = chatId,
                                        chatType = chatType,
                                        chatName = chatName,
                                        content = content.trim(),
                                        reason = reason,
                                        url = imageUrl
                                    ).onSuccess {
                                        isSubmitting = false
                                        onSuccess()
                                    }.onFailure { e ->
                                        isSubmitting = false
                                        error = e.message ?: "举报失败，请稍后重试"
                                    }
                                }
                            }
                        }
                    }
                },
                enabled = !isSubmitting &&
                        !isUploadingImage &&
                        reason.isNotBlank() &&
                        content.isNotBlank()
            ) {
                if (isSubmitting) {
                    AppLoadingIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("提交")
                }
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                enabled = !isSubmitting
            ) {
                Text("取消")
            }
        }
    )
}
