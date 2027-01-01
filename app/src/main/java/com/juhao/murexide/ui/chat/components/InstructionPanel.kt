package com.juhao.murexide.ui.chat.components

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.juhao.murexide.data.BotItem
import com.juhao.murexide.data.InstructionItem
import com.juhao.murexide.ui.components.AppLoadingIndicator
import kotlinx.coroutines.launch

private val InstructionPanelMinHeight = 280.dp

@Composable
fun InstructionPanel(
    bots: List<BotItem>,
    instructions: List<InstructionItem>,
    isLoading: Boolean,
    onInstructionClick: (InstructionItem) -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = InstructionPanelMinHeight,
    maxHeight: Dp? = null
) {
    val density = LocalDensity.current
    val configuration = LocalConfiguration.current

    val minPx = with(density) { minHeight.toPx() }
    val screenHeightPx = with(density) { configuration.screenHeightDp.dp.toPx() }
    val autoMaxPx = screenHeightPx * 0.75f
    val maxPx = maxHeight?.let { with(density) { it.toPx() } } ?: autoMaxPx
    val safeMaxPx = maxOf(maxPx, autoMaxPx).coerceAtLeast(minPx * 1.5f)

    var panelHeightPx by remember { mutableFloatStateOf(minPx) }
    var listAtTop by remember { mutableStateOf(true) }

    val scope = rememberCoroutineScope()

    val nestedScroll = remember(minPx, safeMaxPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val delta = available.y
                if (delta <= 0f) return Offset.Zero
                if (!listAtTop) return Offset.Zero
                if (panelHeightPx <= minPx) return Offset.Zero
                val newHeight = (panelHeightPx - delta).coerceAtLeast(minPx)
                val consumed = panelHeightPx - newHeight
                panelHeightPx = newHeight
                return Offset(0f, consumed)
            }

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                val delta = available.y
                if (delta >= 0f) return Offset.Zero
                if (panelHeightPx >= safeMaxPx) return Offset.Zero
                val newHeight = (panelHeightPx - delta).coerceAtMost(safeMaxPx)
                val consumedByPanel = panelHeightPx - newHeight
                panelHeightPx = newHeight
                return Offset(0f, consumedByPanel)
            }
        }
    }

    val handleDraggableState = rememberDraggableState { delta ->
        panelHeightPx = (panelHeightPx - delta).coerceIn(minPx, safeMaxPx)
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(with(density) { panelHeightPx.toDp() })
            .navigationBarsPadding()
            .testTag("instruction_panel")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(24.dp)
                .testTag("instruction_panel_drag_handle")
                .draggable(
                    state = handleDraggableState,
                    orientation = Orientation.Vertical,
                    onDragStopped = { velocity ->
                        scope.launch {
                            val target = when {
                                velocity < -1200f -> safeMaxPx
                                velocity > 1200f -> minPx
                                panelHeightPx < minPx -> minPx
                                panelHeightPx > safeMaxPx -> safeMaxPx
                                else -> panelHeightPx
                            }
                            animate(
                                initialValue = panelHeightPx,
                                targetValue = target,
                                animationSpec = tween(260)
                            ) { value, _ ->
                                panelHeightPx = value
                            }
                        }
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
            )
        }

        if (isLoading && bots.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                AppLoadingIndicator(modifier = Modifier.size(24.dp))
            }
            return@Column
        }

        if (bots.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = "暂无指令",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            }
            return@Column
        }

        val pagerState = rememberPagerState(pageCount = { bots.size })

        if (bots.size > 1) {
            PrimaryScrollableTabRow(
                selectedTabIndex = pagerState.currentPage,
                edgePadding = 4.dp,
                containerColor = Color.Transparent,
                modifier = Modifier.fillMaxWidth()
            ) {
                bots.forEachIndexed { index, bot ->
                    Tab(
                        selected = pagerState.currentPage == index,
                        onClick = { scope.launch { pagerState.animateScrollToPage(index) } },
                        text = {
                            Text(text = bot.name, maxLines = 1, fontSize = 13.sp)
                        }
                    )
                }
            }
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .nestedScroll(nestedScroll)
        ) { page ->
            val bot = bots[page]
            val botInstructions = remember(instructions, bot.id) {
                instructions.filter { it.botId == bot.id }
            }
            InstructionListPage(
                instructions = botInstructions,
                isCurrentPage = pagerState.currentPage == page,
                onAtTopChanged = { listAtTop = it },
                onItemClick = onInstructionClick
            )
        }
    }
}

@Composable
private fun InstructionListPage(
    instructions: List<InstructionItem>,
    isCurrentPage: Boolean,
    onAtTopChanged: (Boolean) -> Unit,
    onItemClick: (InstructionItem) -> Unit
) {
    val listState = rememberLazyListState()

    LaunchedEffect(listState, isCurrentPage, instructions.isEmpty()) {
        if (isCurrentPage) {
            if (instructions.isEmpty()) {
                onAtTopChanged(true)
            } else {
                snapshotFlow { !listState.canScrollBackward }.collect(onAtTopChanged)
            }
        }
    }

    if (instructions.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "暂无指令",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 13.sp
            )
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
    ) {
        items(instructions, key = { it.id }) { item ->
            InstructionRow(item = item, onClick = { onItemClick(item) })
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
        }
    }
}

@Composable
private fun InstructionRow(
    item: InstructionItem,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag("instruction_item_${item.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.name,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (item.desc.isNotEmpty()) {
                Text(
                    text = item.desc,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(modifier = Modifier.width(8.dp))
        InstructionTypeTag(type = item.type)
    }
}

@Composable
private fun InstructionTypeTag(type: Int) {
    val label = when (type) {
        2 -> "直发"
        5 -> "自定义"
        else -> "普通"
    }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
