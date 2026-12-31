package com.juhao.murexide.ui.tips

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.juhao.murexide.ui.icons.AppIcons
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
private fun IllustrationFrame(content: @Composable BoxScope.() -> Unit) {
    Box(
        modifier = Modifier
            .size(width = 200.dp, height = 132.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        content = content
    )
}

@Composable
private fun TipPointer(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(
        modifier = modifier
            .graphicsLayer {
                alpha = progress.coerceIn(0f, 1f)
                scaleX = lerp(0.6f, 1f, progress)
                scaleY = lerp(0.6f, 1f, progress)
            }
            .size(24.dp)
    ) {
        val w = size.width
        val h = size.height
        val pointer = Path().apply {
            moveTo(w * 0.25f, h * 0.25f)
            lineTo(w * 0.96f, h * 0.48f)
            lineTo(w * 0.63f, h * 0.63f)
            lineTo(w * 0.52f, h * 0.96f)
            close()
        }
        drawPath(pointer, color = color)
    }
}

@Composable
fun AvatarQuickActionTipIllustration() {
    val arrowProgress = remember { Animatable(0f) }
    val pressProgress = remember { Animatable(0f) }
    val holdProgress = remember { Animatable(0f) }
    val menuProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            arrowProgress.snapTo(0f)
            pressProgress.snapTo(0f)
            holdProgress.snapTo(0f)
            menuProgress.snapTo(0f)
            delay(500)
            arrowProgress.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f))
            delay(350)
            pressProgress.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 500f))
            holdProgress.animateTo(1f, tween(durationMillis = 900, easing = FastOutSlowInEasing))
            menuProgress.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 420f))
            arrowProgress.animateTo(0f, tween(durationMillis = 200))
            delay(2200)
            menuProgress.animateTo(0f, tween(durationMillis = 200))
            pressProgress.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 420f))
            holdProgress.animateTo(0f, tween(durationMillis = 150))
            delay(500)
        }
    }
    val arrow = arrowProgress.value
    val press = pressProgress.value.coerceIn(0f, 1f)
    val hold = holdProgress.value.coerceIn(0f, 1f)
    val menu = menuProgress.value
    IllustrationFrame {
        Column(
            modifier = Modifier.fillMaxSize().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "群聊",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary)
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = "在线",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer {
                                scaleX = 1f + hold * 0.9f
                                scaleY = 1f + hold * 0.9f
                                alpha = (1f - hold) * 0.35f
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .graphicsLayer {
                                scaleX = 1f - press * 0.16f
                                scaleY = 1f - press * 0.16f
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.Person,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    CircularProgressIndicator(
                        progress = { holdProgress.value.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .size(32.dp)
                            .graphicsLayer {
                                alpha = hold * arrow.coerceIn(0f, 1f)
                            },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                        strokeWidth = 2.dp
                    )
                }
                Spacer(Modifier.width(8.dp))
                MockMessageBar(
                    width = 116.dp,
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MockMessageBar(
                    width = 76.dp,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                )
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.tertiaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.ChatBubble,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .graphicsLayer {
                    alpha = menu.coerceIn(0f, 1f) * 0.16f
                }
                .background(Color.Black)
        )
        TipPointer(
            progress = arrow,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 20.dp, y = 44.dp)
                .graphicsLayer {
                    translationX = lerp(62.dp.toPx(), 0f, arrow)
                    translationY = lerp(26.dp.toPx(), 0f, arrow)
                }
        )
        Box(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 8.dp)
                .graphicsLayer {
                    alpha = menu.coerceIn(0f, 1f)
                    scaleX = lerp(0.65f, 1f, menu)
                    scaleY = lerp(0.65f, 1f, menu)
                    transformOrigin = TransformOrigin(1f, 0.5f)
                }
                .clip(RoundedCornerShape(16.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                .padding(5.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MockMenuRow(AppIcons.AlternateEmail, "提及")
                MockMenuRow(AppIcons.MicOff, "禁言")
                MockMenuRow(AppIcons.Report, "举报", error = true)
            }
        }
    }
}

@Composable
private fun MockMessageBar(
    width: Dp,
    color: Color,
    contentColor: Color
) {
    Row(
        modifier = Modifier
            .width(width)
            .height(24.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(color)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .width(width * 0.5f)
                .height(4.dp)
                .clip(CircleShape)
                .background(contentColor.copy(alpha = 0.7f))
        )
        Box(
            modifier = Modifier
                .width(width * 0.22f)
                .height(4.dp)
                .clip(CircleShape)
                .background(contentColor.copy(alpha = 0.4f))
        )
    }
}

@Composable
private fun MockMenuRow(
    icon: ImageVector,
    label: String,
    error: Boolean = false
) {
    val color = if (error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(horizontal = 7.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(11.dp),
            tint = color
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = color
        )
    }
}

@Composable
fun SendFormatTipIllustration() {
    val arrowProgress = remember { Animatable(0f) }
    val press = remember { Animatable(0f) }
    val holdProgress = remember { Animatable(0f) }
    val picker = remember { Animatable(0f) }
    val selection = remember { Animatable(3f) }
    LaunchedEffect(Unit) {
        while (true) {
            arrowProgress.snapTo(0f)
            press.snapTo(0f)
            holdProgress.snapTo(0f)
            picker.snapTo(0f)
            selection.snapTo(3f)
            delay(500)
            arrowProgress.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 300f))
            delay(350)
            press.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 520f))
            holdProgress.animateTo(1f, tween(durationMillis = 900, easing = FastOutSlowInEasing))
            selection.snapTo(3f)
            picker.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 380f))
            arrowProgress.animateTo(0f, tween(durationMillis = 200))
            delay(700)
            selection.animateTo(2f, spring(dampingRatio = 0.6f, stiffness = 500f))
            delay(550)
            selection.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 500f))
            delay(550)
            selection.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 500f))
            delay(650)
            picker.animateTo(0f, tween(durationMillis = 200))
            press.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 500f))
            holdProgress.animateTo(0f, tween(durationMillis = 150))
            delay(600)
        }
    }
    val arrow = arrowProgress.value
    val pressValue = press.value.coerceIn(0f, 1f)
    val holdValue = holdProgress.value.coerceIn(0f, 1f)
    val pickerValue = picker.value
    val selectionValue = selection.value
    IllustrationFrame {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "长按发送键",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                        .padding(horizontal = 10.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                        Box(
                            modifier = Modifier
                                .width(62.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                        )
                        Box(
                            modifier = Modifier
                                .width(24.dp)
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f))
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier.size(40.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .graphicsLayer {
                                scaleX = 1f + pressValue * 0.5f
                                scaleY = 1f + pressValue * 0.5f
                                alpha = (1f - pressValue) * 0.25f
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .graphicsLayer {
                                scaleX = 1f - pressValue * 0.12f
                                scaleY = 1f - pressValue * 0.12f
                            }
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.Send,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    CircularProgressIndicator(
                        progress = { holdProgress.value.coerceIn(0f, 1f) },
                        modifier = Modifier
                            .size(40.dp)
                            .graphicsLayer {
                                alpha = holdValue * arrow.coerceIn(0f, 1f)
                            },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                        strokeWidth = 2.dp
                    )
                }
            }
        }
        TipPointer(
            progress = arrow,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-14).dp, y = (-14).dp)
                .graphicsLayer {
                    translationX = lerp(-42.dp.toPx(), 0f, arrow)
                    translationY = lerp(-30.dp.toPx(), 0f, arrow)
                }
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 10.dp, bottom = 50.dp)
                .graphicsLayer {
                    alpha = pickerValue.coerceIn(0f, 1f)
                    scaleX = lerp(0.6f, 1f, pickerValue)
                    scaleY = lerp(0.6f, 1f, pickerValue)
                    transformOrigin = TransformOrigin(1f, 1f)
                }
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(4.dp)
        ) {
            Box(contentAlignment = Alignment.CenterStart) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            translationX = selectionValue.coerceIn(0f, 3f) * 28.dp.toPx()
                        }
                        .width(28.dp)
                        .height(28.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                )
                Row {
                    FormatOptionIcon(AppIcons.Close)
                    FormatOptionIcon(AppIcons.TextFields)
                    FormatOptionIcon(AppIcons.Code)
                    FormatOptionIcon(AppIcons.Description)
                }
            }
        }
    }
}

@Composable
private fun FormatOptionIcon(icon: ImageVector) {
    Box(modifier = Modifier.size(28.dp), contentAlignment = Alignment.Center) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
fun SwipeReplyTipIllustration() {
    val swipe = remember { Animatable(0f) }
    val reply = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(700)
            swipe.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 420f))
            reply.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 520f))
            delay(1400)
            swipe.animateTo(0f, spring(dampingRatio = 0.7f, stiffness = 380f))
            reply.animateTo(0f, tween(durationMillis = 200))
            delay(600)
        }
    }
    IllustrationFrame {
        Text(
            text = "左滑引用",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 12.dp, top = 10.dp)
        )
        Row(
            modifier = Modifier.align(Alignment.CenterStart).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.tertiaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = AppIcons.Person,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = MaterialTheme.colorScheme.onTertiaryContainer
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .width(104.dp)
                    .height(38.dp)
                    .graphicsLayer {
                        translationX = -swipe.value.coerceIn(0f, 1.2f) * 30.dp.toPx()
                    }
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(
                        modifier = Modifier
                            .width(46.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                    )
                    Box(
                        modifier = Modifier
                            .width(20.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.25f))
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp)
                .graphicsLayer {
                    alpha = reply.value.coerceIn(0f, 1f)
                    scaleX = lerp(0.5f, 1f, reply.value)
                    scaleY = lerp(0.5f, 1f, reply.value)
                    transformOrigin = TransformOrigin(1f, 0.5f)
                }
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primaryContainer)
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = AppIcons.FormatQuote,
                contentDescription = null,
                modifier = Modifier.size(14.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = "引用",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer
            )
        }
    }
}

@Composable
fun DynamicColorTipIllustration() {
    val phase = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(900)
            phase.animateTo(1f, tween(durationMillis = 450, easing = FastOutSlowInEasing))
            delay(550)
            phase.animateTo(2f, tween(durationMillis = 450, easing = FastOutSlowInEasing))
            delay(550)
            phase.animateTo(3f, tween(durationMillis = 450, easing = FastOutSlowInEasing))
            delay(550)
            phase.animateTo(0f, tween(durationMillis = 450, easing = FastOutSlowInEasing))
            delay(550)
        }
    }
    val palette = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.primaryContainer
    )
    val value = phase.value
    val index = value.toInt().coerceIn(0, palette.lastIndex)
    val fraction = (value - index).coerceIn(0f, 1f)
    val nextIndex = (index + 1) % palette.size
    val currentColor = lerpColor(palette[index], palette[nextIndex], fraction)
    IllustrationFrame {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "主题颜色",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "动态取色",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(26.dp)
                        .background(currentColor)
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                    )
                    Box(
                        modifier = Modifier
                            .width(22.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f))
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                palette.forEachIndexed { swatchIndex, color ->
                    val distance = abs(value - swatchIndex.toFloat()).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .graphicsLayer {
                                scaleX = 1f + (1f - distance) * 0.22f
                                scaleY = 1f + (1f - distance) * 0.22f
                            }
                            .clip(CircleShape)
                            .background(color)
                    )
                }
            }
        }
    }
}

@Composable
fun MultiAccountTipIllustration() {
    val position = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000)
            position.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 320f))
            delay(1200)
            position.animateTo(0f, spring(dampingRatio = 0.55f, stiffness = 320f))
            delay(800)
        }
    }
    val pos = position.value
    IllustrationFrame {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "我的",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                Icon(
                    imageVector = AppIcons.SwitchAccount,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                val gap = 10.dp
                val cardWidth = (maxWidth - gap) * 0.5f
                Box(
                    modifier = Modifier
                        .width(cardWidth)
                        .fillMaxHeight()
                        .graphicsLayer {
                            translationX = pos.coerceIn(-0.2f, 1.2f) * (cardWidth + gap).toPx()
                        }
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                )
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(gap)
                ) {
                    AccountChip(
                        label = "账号 A",
                        avatarColor = MaterialTheme.colorScheme.tertiaryContainer,
                        iconTint = MaterialTheme.colorScheme.onTertiaryContainer,
                        active = 1f - pos.coerceIn(0f, 1f),
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    AccountChip(
                        label = "账号 B",
                        avatarColor = MaterialTheme.colorScheme.secondaryContainer,
                        iconTint = MaterialTheme.colorScheme.onSecondaryContainer,
                        active = pos.coerceIn(0f, 1f),
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
            Text(
                text = "长按「我的」快速切换",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AccountChip(
    label: String,
    avatarColor: Color,
    iconTint: Color,
    active: Float,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(avatarColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Person,
                contentDescription = null,
                modifier = Modifier.size(15.dp),
                tint = iconTint
            )
        }
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = lerpColor(
                MaterialTheme.colorScheme.onSurfaceVariant,
                MaterialTheme.colorScheme.onPrimaryContainer,
                active
            ),
            maxLines = 1
        )
    }
}

@Composable
fun AppLockTipIllustration() {
    val lock = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(900)
            lock.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = 320f))
            delay(1400)
            lock.animateTo(0f, spring(dampingRatio = 0.72f, stiffness = 300f))
            delay(800)
        }
    }
    val lockValue = lock.value
    val lockAmount = lockValue.coerceIn(0f, 1f)
    IllustrationFrame {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            ) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.tertiaryContainer)
                        )
                        Spacer(Modifier.width(6.dp))
                        Box(
                            modifier = Modifier
                                .width(46.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
                        )
                    }
                    Box(
                        modifier = Modifier
                            .width(110.dp)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f))
                    )
                    Box(
                        modifier = Modifier
                            .width(74.dp)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
                    )
                }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            alpha = lockAmount * 0.55f
                        }
                        .background(Color.Black)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .graphicsLayer {
                            alpha = lockAmount
                            scaleX = lerp(0.55f, 1f, lockValue)
                            scaleY = lerp(0.55f, 1f, lockValue)
                        }
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Lock,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (lockAmount > 0.5f) AppIcons.Lock else AppIcons.LockOpen,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = lerpColor(
                        MaterialTheme.colorScheme.onSurfaceVariant,
                        MaterialTheme.colorScheme.primary,
                        lockAmount
                    )
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "应用锁",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.weight(1f))
                MockSwitch(progress = lockAmount)
            }
        }
    }
}

@Composable
private fun MockSwitch(progress: Float) {
    Box(
        modifier = Modifier
            .width(38.dp)
            .height(22.dp)
            .clip(CircleShape)
            .background(
                lerpColor(
                    MaterialTheme.colorScheme.surfaceVariant,
                    MaterialTheme.colorScheme.primary,
                    progress
                )
            )
            .padding(3.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer {
                    translationX = progress * 16.dp.toPx()
                }
                .clip(CircleShape)
                .background(
                    lerpColor(
                        MaterialTheme.colorScheme.onSurfaceVariant,
                        MaterialTheme.colorScheme.onPrimary,
                        progress
                    )
                )
        )
    }
}

@Composable
fun ChunkedFileTipIllustration() {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            progress.snapTo(0f)
            delay(500)
            progress.animateTo(1f, tween(durationMillis = 2600, easing = FastOutSlowInEasing))
            delay(1100)
        }
    }
    val amount = progress.value.coerceIn(0f, 1f)
    val segmentCount = 5
    IllustrationFrame {
        Column(
            modifier = Modifier.fillMaxSize().padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.FolderZip,
                        contentDescription = null,
                        modifier = Modifier.size(22.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "video.mp4",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "大文件分块传输",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = "${(amount * 100).toInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                repeat(segmentCount) { index ->
                    val segmentProgress = ((amount * segmentCount) - index).coerceIn(0f, 1f)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp))
                            .background(
                                lerpColor(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    MaterialTheme.colorScheme.primary,
                                    segmentProgress
                                )
                            )
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = AppIcons.CloudUpload,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = if (amount >= 1f) "传输完成" else "分块上传中",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
