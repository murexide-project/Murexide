package com.juhao.murexide.ui.conversationdetail

import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juhao.murexide.data.DiskFileItem
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.EmptyPlaceholder
import com.juhao.murexide.ui.components.ExpressiveDropdownMenu
import com.juhao.murexide.ui.components.StyledScaffold
import com.juhao.murexide.ui.components.rememberSyncedTextFieldState
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon
import com.juhao.murexide.utils.FileDownloader
import com.juhao.murexide.utils.getFileIcon
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiskScreen(
    viewModel: DiskViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<DiskFileItem?>(null) }
    var deleteTarget by remember { mutableStateOf<DiskFileItem?>(null) }
    var showBatchDeleteConfirm by remember { mutableStateOf(false) }

    var downloadingId by remember { mutableStateOf<Long?>(null) }
    var downloadProgress by remember { mutableFloatStateOf(0f) }

    val animatedUploadProgress by animateFloatAsState(
        targetValue = state.uploadProgress.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 150),
        label = "disk_upload_progress"
    )

    val uploadPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        val fileName = queryDisplayName(context, uri)
        viewModel.uploadUriToDisk(
            context = context,
            uri = uri,
            fileName = fileName
        )
    }

    fun downloadFile(item: DiskFileItem) {
        if (downloadingId != null) return
        if (item.qiniuKey.isBlank()) {
            Toast.makeText(context, "文件地址为空", Toast.LENGTH_SHORT).show()
            return
        }
        val url = if (item.qiniuKey.startsWith("http")) {
            item.qiniuKey
        } else {
            "https://chat-file.jwznb.com/${item.qiniuKey}"
        }
        scope.launch {
            downloadingId = item.id
            downloadProgress = 0f
            FileDownloader.downloadFileWithProgress(
                url = url,
                fileName = item.name,
                context = context,
                onProgress = { downloadProgress = it },
                onComplete = { path ->
                    downloadingId = null
                    Toast.makeText(context, "已保存到 Download/Murexide ($path)", Toast.LENGTH_SHORT).show()
                },
                onError = { error ->
                    downloadingId = null
                    Toast.makeText(context, "下载失败: $error", Toast.LENGTH_SHORT).show()
                },
                onCallCreated = { }
            )
        }
    }

    LaunchedEffect(state.error) {
        state.error?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearError()
        }
    }

    LaunchedEffect(state.message) {
        state.message?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            viewModel.clearMessage()
        }
    }

    BackHandler(enabled = state.isSelectionMode || state.folderStack.isNotEmpty()) {
        viewModel.goBack()
    }

    val deletableItems = remember(state.files, state.canManageAll, state.currentUserId) {
        state.deletableItems
    }
    val allDeletableSelected = deletableItems.isNotEmpty() &&
        state.selectedIds.containsAll(deletableItems.map { it.id })

    StyledScaffold(
        title = {
            if (state.isSelectionMode) {
                Text("已选择 ${state.selectedIds.size} 项")
            } else {
                Text(
                    if (state.folderStack.isEmpty()) "群云盘"
                    else state.folderStack.last().second
                )
            }
        },
        subtitle = {
            if (state.isSelectionMode) {
                Text(text = "当前目录共 ${deletableItems.size} 项可删除")
            } else {
                Text(text = "已用 ${formatSize(state.totalSize)}")
            }
        },
        navigationIcon = {
            if (state.isSelectionMode) {
                IconButton(
                    onClick = viewModel::exitSelectionMode,
                    modifier = Modifier.testTag("disk_exit_selection_button")
                ) {
                    Icon(AppIcons.Close, contentDescription = "退出多选")
                }
            } else {
                IconButton(
                    onClick = {
                        if (!viewModel.goBack()) onBack()
                    },
                    modifier = Modifier.testTag("disk_back_button")
                ) {
                    AutoMirroredIcon(AppIcons.ArrowBack, contentDescription = "返回")
                }
            }
        },
        actions = {
            if (state.isSelectionMode) {
                IconButton(
                    onClick = viewModel::toggleSelectAllDeletable,
                    enabled = deletableItems.isNotEmpty() && !state.isDeleting,
                    modifier = Modifier.testTag("disk_select_all_button")
                ) {
                    Icon(
                        imageVector = if (allDeletableSelected) {
                            AppIcons.CheckBox
                        } else {
                            AppIcons.CheckBoxOutlineBlank
                        },
                        contentDescription = if (allDeletableSelected) "取消全选" else "全选可删除项"
                    )
                }
            } else {
                if (deletableItems.isNotEmpty()) {
                    IconButton(
                        onClick = { viewModel.enterSelectionMode() },
                        enabled = !state.isDeleting,
                        modifier = Modifier.testTag("disk_enter_selection_button")
                    ) {
                        Icon(AppIcons.CheckBoxOutlineBlank, contentDescription = "多选删除")
                    }
                }
                IconButton(
                    onClick = { showCreateDialog = true },
                    enabled = !state.isDeleting,
                    modifier = Modifier.testTag("disk_create_folder_button")
                ) {
                    Icon(AppIcons.Add, contentDescription = "新建文件夹")
                }
                IconButton(
                    onClick = { uploadPicker.launch("*/*") },
                    enabled = !state.isUploading && !state.isDeleting,
                    modifier = Modifier.testTag("disk_upload_file_button")
                ) {
                    Icon(AppIcons.FileUpload, contentDescription = "上传文件")
                }
            }
        },
        extraContent = {
            DiskBreadcrumb(
                folderStack = state.folderStack,
                onRootClick = { viewModel.jumpTo(0L, emptyList()) },
                onFolderClick = { index ->
                    val newStack = state.folderStack.take(index + 1)
                    val targetId = newStack.lastOrNull()?.first ?: 0L
                    viewModel.jumpTo(targetId, newStack)
                },
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
        },
        bottomBar = {
            AnimatedVisibility(
                visible = state.isSelectionMode,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Surface(
                    tonalElevation = 3.dp,
                    shadowElevation = 4.dp,
                    color = MaterialTheme.colorScheme.surfaceContainer
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = if (state.selectedIds.isEmpty()) {
                                "点击勾选需要删除的文件或文件夹"
                            } else {
                                "已选 ${state.selectedIds.size} 项"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                        Button(
                            onClick = { showBatchDeleteConfirm = true },
                            enabled = state.selectedIds.isNotEmpty() && !state.isDeleting,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            modifier = Modifier.testTag("disk_batch_delete_button")
                        ) {
                            Icon(
                                imageVector = AppIcons.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("批量删除 (${state.selectedIds.size})")
                        }
                    }
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = padding.calculateTopPadding())
        ) {
            AnimatedVisibility(
                visible = state.isUploading,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                DiskUploadProgressCard(
                    fileName = state.uploadingFileName,
                    progress = animatedUploadProgress,
                    isRegistering = state.isRegisteringUpload,
                    onCancel = viewModel::cancelUpload
                )
            }

            AnimatedVisibility(
                visible = state.isDeleting,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                DiskDeleteProgressCard(
                    completed = state.batchDeleteCompleted,
                    total = state.batchDeleteTotal
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                when {
                    state.isLoading && state.files.isEmpty() -> Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = padding.calculateBottomPadding()),
                        contentAlignment = Alignment.Center
                    ) {
                        AppLoadingIndicator()
                    }

                    state.files.isEmpty() -> EmptyPlaceholder(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = padding.calculateBottomPadding()),
                        icon = AppIcons.Inbox,
                        title = "空文件夹",
                        subtitle = "点击右上角上传文件或新建文件夹"
                    )

                    else -> LazyColumn(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("disk_file_list"),
                        contentPadding = PaddingValues(
                            top = 4.dp,
                            bottom = padding.calculateBottomPadding() + 16.dp
                        )
                    ) {
                        items(state.files, key = { "${it.objectType}_${it.id}" }) { item ->
                            val canManageItem = state.canManageItem(item)
                            val isSelected = item.id in state.selectedIds
                            DiskFileRow(
                                modifier = Modifier.animateItem(),
                                item = item,
                                canManageItem = canManageItem,
                                isSelectionMode = state.isSelectionMode,
                                isSelected = isSelected,
                                downloading = downloadingId == item.id,
                                downloadProgress = if (downloadingId == item.id) downloadProgress else 0f,
                                onClick = {
                                    if (state.isSelectionMode) {
                                        if (canManageItem) {
                                            viewModel.toggleSelection(item)
                                        } else {
                                            Toast.makeText(context, "仅群主、管理员或上传者可删除该项", Toast.LENGTH_SHORT).show()
                                        }
                                    } else if (item.isFolder) {
                                        viewModel.enterFolder(item)
                                    } else {
                                        downloadFile(item)
                                    }
                                },
                                onLongClick = {
                                    if (!state.isSelectionMode && canManageItem) {
                                        viewModel.enterSelectionMode(item)
                                    }
                                },
                                onRename = { renameTarget = item },
                                onDelete = { deleteTarget = item }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        val nameState = rememberSyncedTextFieldState(name) { name = it }
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("新建文件夹") },
            text = {
                OutlinedTextField(
                    state = nameState,
                    label = { Text("名称") },
                    lineLimits = TextFieldLineLimits.SingleLine
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            viewModel.createFolder(name.trim())
                            showCreateDialog = false
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text("创建") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) { Text("取消") }
            }
        )
    }

    renameTarget?.let { target ->
        var name by remember(target.id) { mutableStateOf(target.name) }
        val nameState = rememberSyncedTextFieldState(name) { name = it }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text(if (target.isFolder) "重命名文件夹" else "重命名文件") },
            text = {
                OutlinedTextField(
                    state = nameState,
                    lineLimits = TextFieldLineLimits.SingleLine
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (name.isNotBlank()) {
                            viewModel.rename(target, name.trim())
                            renameTarget = null
                        }
                    },
                    enabled = name.isNotBlank()
                ) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("取消") }
            }
        )
    }

    deleteTarget?.let { target ->
        val kindLabel = if (target.isFolder) "文件夹" else "文件"
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("删除$kindLabel") },
            text = {
                Text(
                    if (target.isFolder) {
                        "确定删除文件夹「${target.name}」吗？"
                    } else {
                        "确定从群云盘删除文件「${target.name}」吗？"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.remove(target)
                        deleteTarget = null
                    },
                    modifier = Modifier.testTag("disk_confirm_single_delete_button")
                ) {
                    Text("删除", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("取消") }
            }
        )
    }

    if (showBatchDeleteConfirm) {
        val count = state.selectedIds.size
        AlertDialog(
            onDismissRequest = { showBatchDeleteConfirm = false },
            title = { Text("批量删除确认") },
            text = { Text("确定从群云盘永久删除已勾选的 $count 个文件/文件夹吗？此操作不可撤销。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatchDeleteConfirm = false
                        viewModel.removeSelected()
                    },
                    modifier = Modifier.testTag("disk_confirm_batch_delete_button")
                ) {
                    Text("删除 ($count)", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDeleteConfirm = false }) { Text("取消") }
            }
        )
    }
}

@Composable
private fun DiskUploadProgressCard(
    fileName: String,
    progress: Float,
    isRegistering: Boolean,
    onCancel: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("disk_upload_progress_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = AppIcons.CloudUpload,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = fileName.ifBlank { "正在上传文件…" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isRegistering) {
                            "上传完成，正在写入群云盘…"
                        } else {
                            "正在上传至群云盘 · ${(progress * 100).toInt()}%"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!isRegistering) {
                    IconButton(
                        onClick = onCancel,
                        modifier = Modifier.testTag("disk_cancel_upload_button")
                    ) {
                        Icon(
                            imageVector = AppIcons.Close,
                            contentDescription = "取消上传",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            if (isRegistering) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp)
                        .height(4.dp)
                )
            } else {
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 8.dp)
                        .height(4.dp)
                )
            }
        }
    }
}

@Composable
private fun DiskDeleteProgressCard(
    completed: Int,
    total: Int
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = if (total > 1) {
                    "正在批量删除 ($completed / $total)…"
                } else {
                    "正在删除…"
                },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onErrorContainer
            )
            if (total > 1) {
                LinearProgressIndicator(
                    progress = { (completed.toFloat() / total.coerceAtLeast(1)).coerceIn(0f, 1f) },
                    color = MaterialTheme.colorScheme.error,
                    trackColor = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.16f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                )
            } else {
                LinearProgressIndicator(
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                )
            }
        }
    }
}

@Composable
private fun DiskBreadcrumb(
    folderStack: List<Pair<Long, String>>,
    onRootClick: () -> Unit,
    onFolderClick: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "群云盘",
            style = MaterialTheme.typography.bodySmall,
            color = if (folderStack.isEmpty()) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier
                .clickable(enabled = folderStack.isNotEmpty()) { onRootClick() }
                .padding(vertical = 4.dp)
        )
        folderStack.forEachIndexed { index, (_, name) ->
            Text(
                text = " / ",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = name,
                style = MaterialTheme.typography.bodySmall,
                color = if (index == folderStack.lastIndex) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .clickable(enabled = index != folderStack.lastIndex) {
                        onFolderClick(index)
                    }
                    .padding(vertical = 4.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DiskFileRow(
    modifier: Modifier = Modifier,
    item: DiskFileItem,
    canManageItem: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    downloading: Boolean,
    downloadProgress: Float,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .alpha(if (isSelectionMode && !canManageItem) 0.55f else 1f)
            .testTag("disk_item_row_${item.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = if (item.isFolder) AppIcons.Folder else getFileIcon(item.name),
                contentDescription = null,
                tint = if (item.isFolder) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(28.dp)
            )

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val metaText = when {
                    downloading -> {
                        if (downloadProgress >= 0f) {
                            "下载中 ${(downloadProgress.coerceIn(0f, 1f) * 100).toInt()}%"
                        } else {
                            "正在下载…"
                        }
                    }
                    item.isFolder -> buildString {
                        append("文件夹")
                        if (item.uploadByName.isNotBlank()) {
                            append(" · ")
                            append(item.uploadByName)
                        }
                        if (item.uploadTime > 0L) {
                            append(" · ")
                            append(formatTime(item.uploadTime))
                        }
                    }
                    else -> buildString {
                        append(formatSize(item.fileSize))
                        if (item.uploadByName.isNotBlank()) {
                            append(" · ")
                            append(item.uploadByName)
                        }
                        if (item.uploadTime > 0L) {
                            append(" · ")
                            append(formatTime(item.uploadTime))
                        }
                    }
                }
                Text(
                    text = metaText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (downloading) {
                    if (downloadProgress >= 0f) {
                        LinearProgressIndicator(
                            progress = { downloadProgress.coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                        )
                    }
                }
            }

            if (isSelectionMode) {
                Box(
                    modifier = Modifier.size(48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = null,
                        enabled = canManageItem
                    )
                }
            } else if (canManageItem) {
                Box {
                    IconButton(
                        onClick = { expanded = true },
                        modifier = Modifier.testTag("disk_item_more_${item.id}")
                    ) {
                        Icon(AppIcons.MoreVert, contentDescription = "更多操作")
                    }
                    ExpressiveDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("重命名") },
                            leadingIcon = { Icon(AppIcons.Edit, contentDescription = null) },
                            onClick = {
                                expanded = false
                                onRename()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("多选删除") },
                            leadingIcon = { Icon(AppIcons.CheckBoxOutlineBlank, contentDescription = null) },
                            onClick = {
                                expanded = false
                                onLongClick()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("删除", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    imageVector = AppIcons.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                expanded = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
    }
}

private fun queryDisplayName(context: android.content.Context, uri: android.net.Uri): String {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (index >= 0) {
                cursor.getString(index)?.let { return it }
            }
        }
    }
    return uri.lastPathSegment?.substringAfterLast("/") ?: "file"
}

private fun formatSize(size: Long): String = when {
    size < 1024 -> "${size}B"
    size < 1024 * 1024 -> "${size / 1024}KB"
    size < 1024L * 1024 * 1024 -> String.format(Locale.ROOT, "%.1fMB", size / 1024f / 1024f)
    else -> String.format(Locale.ROOT, "%.2fGB", size / 1024f / 1024f / 1024f)
}

private fun formatTime(ts: Long): String {
    val millis = if (ts in 1..999_999_999_999L) ts * 1000L else ts
    return SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault()).format(Date(millis))
}