package com.juhao.murexide.ui.chat.components

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.juhao.murexide.R
import com.juhao.murexide.data.MessageItem
import com.juhao.murexide.repository.EditHistoryItem
import com.juhao.murexide.repository.MessageRepository
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.icons.AppIcons
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

private const val DIFF_CHAR_LIMIT = 800

private enum class DiffType {
    Equal,
    Insert,
    Delete,
    Modify
}

private data class DiffSegment(
    val type: DiffType,
    val text: String
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun EditHistoryDialog(
    token: String,
    msgId: String,
    currentText: String? = null,
    onDismiss: () -> Unit
) {
    val repository = MessageRepository()
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var historyList by remember { mutableStateOf<List<EditHistoryItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(false) }
    var hasMore by remember { mutableStateOf(true) }
    var currentPage by remember { mutableIntStateOf(1) }

    fun getEditHistory(
        loadMore: Boolean = false
    ) {
        scope.launch {
            if (!hasMore || isLoading) return@launch
            isLoading = true
            repository.getMessageEditHistory(
                token = token,
                page = currentPage,
                msgId = msgId
            ).onSuccess { list ->
                isLoading = false
                if (list.isEmpty()) {
                    hasMore = false
                    return@onSuccess
                }
                val merged = if (loadMore) historyList + list else list
                historyList = merged.distinctBy { it.id }.sortedByDescending { it.msgTime }
            }.onFailure {
                isLoading = false
            }
        }
    }

    LaunchedEffect(Unit) {
        getEditHistory()
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val lastVisibleItem = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisibleItem to layoutInfo.totalItemsCount
        }.collect { (lastVisibleItem, totalItems) ->
            if (
                totalItems > 0 &&
                lastVisibleItem >= totalItems - 3 &&
                hasMore &&
                !isLoading
            ) {
                currentPage++
                getEditHistory(true)
            }
        }
    }

    val oldTexts = remember(historyList) {
        historyList.map { it.getOldText() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("编辑历史")
        },
        text = {
            LazyColumn(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                state = listState
            ) {
                itemsIndexed(
                    items = historyList,
                    key = { _, item -> item.id }
                ) { index, item ->
                    val oldText = oldTexts[index]
                    val newText = when {
                        index == 0 -> currentText ?: oldText
                        else -> oldTexts[index - 1]
                    }
                    TimelineItem(
                        data = item,
                        oldText = oldText,
                        newText = newText,
                        isLast = index == historyList.lastIndex && !isLoading && !hasMore
                    )
                }

                if (isLoading) {
                    item {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            AppLoadingIndicator()
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = onDismiss
            ) {
                Text("确定")
            }
        }
    )
}

@Composable
private fun TimelineItem(
    data: EditHistoryItem,
    oldText: String,
    newText: String,
    isLast: Boolean
) {
    val timestampDisplay = remember(data.msgTime) {
        try {
            val date = Date(data.msgTime)
            val now = Date()

            val todayCalendar = Calendar.getInstance().apply {
                time = now
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }

            when {
                date.after(todayCalendar.time) -> SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
                date.after(Date(todayCalendar.timeInMillis - 86400000)) -> "昨天 " + SimpleDateFormat("HH:mm", Locale.getDefault()).format(date)
                else -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(date)
            }
        } catch (_: Exception) {
            ""
        }
    }

    val isAdded = oldText.isEmpty() && newText.isNotEmpty()
    val isRemoved = newText.isEmpty() && oldText.isNotEmpty()
    val isModified = !isAdded && !isRemoved && oldText != newText

    val accent = when {
        isAdded -> AddedColor
        isRemoved -> RemovedColor
        isModified -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val label = when {
        isAdded -> "新增"
        isRemoved -> "删除"
        isModified -> "修改"
        else -> "未变更"
    }

    val segments = remember(oldText, newText) {
        diffText(oldText, newText)
    }
    val isDark = isSystemInDarkTheme()
    val addedColor = if (isDark) Color(0xFF7BD88F) else Color(0xFF1B7F3B)
    val removedColor = if (isDark) Color(0xFFFF8A80) else Color(0xFFC62828)
    val modifiedColor = if (isDark) Color(0xFF64B5F6) else Color(0xFF1E88E5)
    val addedBackground = addedColor.copy(alpha = 0.18f)
    val removedBackground = removedColor.copy(alpha = 0.18f)
    val modifiedBackground = modifiedColor.copy(alpha = 0.18f)
    val diffString = remember(segments, addedColor, removedColor, modifiedColor, addedBackground, removedBackground, modifiedBackground) {
        buildAnnotatedString {
            segments.forEach { segment ->
                when (segment.type) {
                    DiffType.Equal -> append(segment.text)
                    DiffType.Insert -> withStyle(
                        SpanStyle(
                            color = addedColor,
                            background = addedBackground
                        )
                    ) {
                        append(segment.text)
                    }
                    DiffType.Delete -> withStyle(
                        SpanStyle(
                            color = removedColor,
                            background = removedBackground,
                            textDecoration = TextDecoration.LineThrough
                        )
                    ) {
                        append(segment.text)
                    }
                    DiffType.Modify -> withStyle(
                        SpanStyle(
                            color = modifiedColor,
                            background = modifiedBackground
                        )
                    ) {
                        append(segment.text)
                    }
                }
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = 2.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            modifier = Modifier
                .width(40.dp)
                .heightIn(min = 64.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier.size(36.dp),
                shape = CircleShape,
                color = accent.copy(alpha = 0.12f)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    MessageTypeIcon(
                        contentType = data.contentType,
                        modifier = Modifier.size(19.dp),
                        tint = accent
                    )
                }
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .weight(1f)
                        .heightIn(min = 24.dp)
                        .padding(top = 4.dp)
                        .background(MaterialTheme.colorScheme.outlineVariant)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(top = 2.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = accent
                )
                Text(
                    text = timestampDisplay,
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SelectionContainer {
                Text(
                    text = diffString,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

private val AddedColor = Color(0xFF43A047)
private val RemovedColor = Color(0xFFE53935)

@Composable
private fun MessageTypeIcon(
    contentType: Int,
    modifier: Modifier = Modifier,
    tint: Color
) {
    when (contentType) {
        MessageItem.CONTENT_TYPE_MARKDOWN -> Icon(
            painter = painterResource(R.drawable.markdown),
            contentDescription = null,
            modifier = modifier,
            tint = tint
        )
        MessageItem.CONTENT_TYPE_HTML -> Icon(
            imageVector = AppIcons.Code,
            contentDescription = null,
            modifier = modifier,
            tint = tint
        )
        MessageItem.CONTENT_TYPE_A2UI -> Icon(
            imageVector = AppIcons.Layers,
            contentDescription = null,
            modifier = modifier,
            tint = tint
        )
        else -> Icon(
            imageVector = AppIcons.TextFields,
            contentDescription = null,
            modifier = modifier,
            tint = tint
        )
    }
}

private fun diffText(
    old: String,
    new: String
): List<DiffSegment> {
    if (old == new) {
        return if (old.isEmpty()) emptyList() else listOf(DiffSegment(DiffType.Equal, old))
    }

    val minLength = minOf(old.length, new.length)
    var prefixLength = 0
    while (prefixLength < minLength && old[prefixLength] == new[prefixLength]) {
        prefixLength++
    }
    var suffixLength = 0
    while (
        suffixLength < minLength - prefixLength &&
        old[old.length - 1 - suffixLength] == new[new.length - 1 - suffixLength]
    ) {
        suffixLength++
    }

    val oldMiddle = old.substring(prefixLength, old.length - suffixLength)
    val newMiddle = new.substring(prefixLength, new.length - suffixLength)
    val result = ArrayList<DiffSegment>()

    if (prefixLength > 0) {
        result.add(DiffSegment(DiffType.Equal, old.substring(0, prefixLength)))
    }

    when {
        oldMiddle.isNotEmpty() && newMiddle.isNotEmpty() -> {
            if (oldMiddle.length + newMiddle.length <= DIFF_CHAR_LIMIT) {
                result.addAll(myersDiff(oldMiddle, newMiddle))
            } else {
                result.add(DiffSegment(DiffType.Delete, oldMiddle))
                result.add(DiffSegment(DiffType.Insert, newMiddle))
            }
        }
        oldMiddle.isNotEmpty() -> result.add(DiffSegment(DiffType.Delete, oldMiddle))
        newMiddle.isNotEmpty() -> result.add(DiffSegment(DiffType.Insert, newMiddle))
    }

    if (suffixLength > 0) {
        result.add(DiffSegment(DiffType.Equal, new.substring(new.length - suffixLength)))
    }

    return classifySegments(mergeSegments(result))
}

private fun myersDiff(
    old: String,
    new: String
): List<DiffSegment> {
    val n = old.length
    val m = new.length
    if (n == 0) {
        return if (m == 0) emptyList() else listOf(DiffSegment(DiffType.Insert, new))
    }
    if (m == 0) {
        return listOf(DiffSegment(DiffType.Delete, old))
    }

    val max = n + m
    val offset = max + 1
    val v = IntArray(2 * max + 3)
    val trace = ArrayList<IntArray>()
    var finalD = 0

    outer@ for (d in 0..max) {
        trace.add(v.copyOf())
        var k = -d
        while (k <= d) {
            val index = k + offset
            var x = if (
                k == -d ||
                (k != d && v[index - 1] < v[index + 1])
            ) {
                v[index + 1]
            } else {
                v[index - 1] + 1
            }
            var y = x - k
            while (x < n && y < m && old[x] == new[y]) {
                x++
                y++
            }
            v[index] = x
            if (x >= n && y >= m) {
                finalD = d
                break@outer
            }
            k += 2
        }
    }

    val edits = ArrayList<DiffSegment>()
    var x = n
    var y = m
    for (d in finalD downTo 1) {
        val previousV = trace[d]
        val k = x - y
        val previousK = if (
            k == -d ||
            (k != d && previousV[k - 1 + offset] < previousV[k + 1 + offset])
        ) {
            k + 1
        } else {
            k - 1
        }
        val previousX = previousV[previousK + offset]
        val previousY = previousX - previousK

        while (x > previousX && y > previousY) {
            edits.add(DiffSegment(DiffType.Equal, old[x - 1].toString()))
            x--
            y--
        }
        if (x == previousX) {
            edits.add(DiffSegment(DiffType.Insert, new[previousY].toString()))
            y--
        } else {
            edits.add(DiffSegment(DiffType.Delete, old[previousX].toString()))
            x--
        }
        x = previousX
        y = previousY
    }
    if (x > 0 && y > 0) {
        edits.add(DiffSegment(DiffType.Equal, old.substring(0, x)))
    }
    edits.reverse()
    return mergeSegments(edits)
}

private fun classifySegments(
    segments: List<DiffSegment>
): List<DiffSegment> {
    if (segments.isEmpty()) return segments
    val result = ArrayList<DiffSegment>()
    var index = 0
    while (index < segments.size) {
        val segment = segments[index]
        if (segment.type == DiffType.Equal) {
            result.add(segment)
            index++
            continue
        }
        val block = ArrayList<DiffSegment>()
        var next = index
        while (next < segments.size && segments[next].type != DiffType.Equal) {
            block.add(segments[next])
            next++
        }
        val hasDelete = block.any { it.type == DiffType.Delete }
        val hasInsert = block.any { it.type == DiffType.Insert }
        when {
            hasDelete && hasInsert -> {
                val newText = block.filter { it.type == DiffType.Insert }.joinToString("") { it.text }
                if (newText.isNotEmpty()) {
                    result.add(DiffSegment(DiffType.Modify, newText))
                }
            }
            hasDelete -> {
                val oldText = block.filter { it.type == DiffType.Delete }.joinToString("") { it.text }
                if (oldText.isNotEmpty()) {
                    result.add(DiffSegment(DiffType.Delete, oldText))
                }
            }
            else -> {
                val newText = block.filter { it.type == DiffType.Insert }.joinToString("") { it.text }
                if (newText.isNotEmpty()) {
                    result.add(DiffSegment(DiffType.Insert, newText))
                }
            }
        }
        index = next
    }
    return result
}

private fun mergeSegments(
    segments: List<DiffSegment>
): List<DiffSegment> {
    if (segments.isEmpty()) return segments
    val merged = ArrayList<DiffSegment>()
    segments.forEach { segment ->
        if (segment.text.isEmpty()) return@forEach
        val last = merged.lastOrNull()
        if (last != null && last.type == segment.type) {
            merged[merged.lastIndex] = DiffSegment(last.type, last.text + segment.text)
        } else {
            merged.add(segment)
        }
    }
    return merged
}
