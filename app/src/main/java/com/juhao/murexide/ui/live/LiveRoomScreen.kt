package com.juhao.murexide.ui.live

import android.view.ViewGroup
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.juhao.murexide.ui.components.AppLoadingIndicator
import com.juhao.murexide.ui.components.Avatar
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AutoMirroredIcon
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
internal fun LiveRoomScreen(
    config: LiveRoomSessionConfig,
    state: LiveRoomUiState,
    webView: WebView,
    onToggleMic: () -> Unit,
    onToggleCamera: () -> Unit,
    onShowMenu: () -> Unit,
    onToggleAudio: () -> Unit,
    onToggleFullscreen: () -> Unit,
    onExitFullscreen: () -> Unit,
    onStartAudio: () -> Unit,
    onLeave: () -> Unit,
    minimized: Boolean,
    onMinimize: () -> Unit,
    onExpand: () -> Unit,
    onMiniDrag: (Float, Float) -> Unit,
    onThemeChanged: (Map<String, String>) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val density = LocalDensity.current
    val densityValue = density.density
    val statusBarTop = WindowInsets.statusBars.getTop(density) / densityValue
    val navigationBarBottom = WindowInsets.navigationBars.getBottom(density) / densityValue
    val topInset = statusBarTop + 76f
    val bottomInset = navigationBarBottom + 112f

    LaunchedEffect(
        scheme.primary,
        scheme.onPrimary,
        scheme.surfaceContainerLow,
        scheme.surfaceContainer,
        scheme.surfaceContainerHigh,
        scheme.onSurface,
        scheme.onSurfaceVariant,
        scheme.outlineVariant,
        scheme.error,
        topInset,
        bottomInset
    ) {
        onThemeChanged(
            mapOf(
                "--live-surface-low" to scheme.surfaceContainerLow.toCss(),
                "--live-surface" to scheme.surfaceContainer.toCss(),
                "--live-surface-high" to scheme.surfaceContainerHigh.toCss(),
                "--live-primary" to scheme.primary.toCss(),
                "--live-on-primary" to scheme.onPrimary.toCss(),
                "--live-on-surface" to scheme.onSurface.toCss(),
                "--live-on-surface-variant" to scheme.onSurfaceVariant.toCss(),
                "--live-outline" to scheme.outlineVariant.copy(alpha = 0.7f).toCss(),
                "--live-error" to scheme.error.toCss(),
                "--live-tile-radius" to "24px",
                "--live-gap" to "12px",
                "--live-top-inset" to "${topInset.roundToInt()}px",
                "--live-bottom-inset" to "${bottomInset.roundToInt()}px"
            )
        )
    }

    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.connected, state.joinedAt) {
        while (state.connected) {
            now = System.currentTimeMillis()
            delay(1000L)
        }
    }

    BackHandler(enabled = !minimized) {
        if (state.fullscreen) onExitFullscreen() else onMinimize()
    }

    val title = config.roomTitle.ifBlank { "语音房间" }
    val active = state.connected && !state.closing && !state.failed
    val statusText = when {
        state.connecting && !state.connected -> "正在连接…"
        state.reconnecting -> "网络波动，正在重连…"
        state.connected -> {
            val elapsed = if (state.joinedAt > 0L) formatElapsed(now - state.joinedAt) else ""
            if (elapsed.isNotBlank()) "${state.count} 人在线 · $elapsed" else "${state.count} 人在线"
        }
        else -> "未连接"
    }
    val metaText = if (config.hostNickname.isNotBlank()) {
        "主持人：${config.hostNickname} · $statusText"
    } else {
        statusText
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (minimized) Modifier else Modifier.background(Color.Black))
    ) {
        AndroidView(
            modifier = Modifier
                .fillMaxSize()
                .then(if (minimized) Modifier.alpha(0f) else Modifier),
            factory = {
                (webView.parent as? ViewGroup)?.removeView(webView)
                webView
            }
        )

        if (minimized) {
            LiveRoomMiniScreen(
                config = config,
                state = state,
                onExpand = onExpand,
                onToggleMic = onToggleMic,
                onToggleCamera = onToggleCamera,
                onLeave = onLeave,
                onMiniDrag = onMiniDrag,
                modifier = Modifier.fillMaxSize()
            )
        } else {
        if (!state.fullscreen) {
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    onClick = onMinimize,
                    shape = CircleShape,
                    color = scheme.surfaceContainer.copy(alpha = 0.9f),
                    contentColor = scheme.onSurface,
                    tonalElevation = 2.dp,
                    shadowElevation = 3.dp,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        AutoMirroredIcon(
                            imageVector = AppIcons.ArrowBack,
                            contentDescription = "最小化房间",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = scheme.surfaceContainer.copy(alpha = 0.9f),
                    contentColor = scheme.onSurface,
                    tonalElevation = 2.dp,
                    shadowElevation = 3.dp,
                    modifier = Modifier
                        .weight(1f)
                        .height(56.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = 6.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(scheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = firstChar(title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onPrimaryContainer
                            )
                            if (config.roomAvatarUrl.isNotBlank()) {
                                Avatar(
                                    url = config.roomAvatarUrl,
                                    size = 42.dp,
                                    alwaysCircle = true
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = metaText,
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    onClick = onShowMenu,
                    shape = CircleShape,
                    color = scheme.surfaceContainer.copy(alpha = 0.9f),
                    contentColor = scheme.onSurface,
                    tonalElevation = 2.dp,
                    shadowElevation = 3.dp,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = AppIcons.MoreVert,
                            contentDescription = "房间设置",
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (active && state.audioBlocked) {
                Surface(
                    onClick = onStartAudio,
                    shape = CircleShape,
                    color = scheme.primary,
                    contentColor = scheme.onPrimary,
                    shadowElevation = 6.dp,
                    modifier = Modifier.padding(bottom = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = AppIcons.VolumeUp,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = "点击开启房间声音",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
            if (!state.fullscreen) {
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = scheme.surfaceContainerHigh.copy(alpha = 0.94f),
                    contentColor = scheme.onSurface,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 6.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiveControlButton(
                            icon = when {
                                state.audioOn -> AppIcons.GraphicEq
                                state.micOn -> AppIcons.Mic
                                else -> AppIcons.MicOff
                            },
                            label = when {
                                state.audioOn && state.screenAudioMode == "system" -> "系统声音"
                                state.audioOn -> "共享声音"
                                state.micOn -> "麦克风开"
                                else -> "麦克风关"
                            },
                            active = state.micOn || state.audioOn,
                            enabled = active && !state.micBusy,
                            loading = state.micBusy,
                            onClick = onToggleMic,
                            modifier = Modifier.weight(1f)
                        )
                        LiveControlButton(
                            icon = when {
                                state.screenOn -> AppIcons.Screenshot
                                state.camOn -> AppIcons.Videocam
                                else -> AppIcons.VideocamOff
                            },
                            label = when {
                                state.screenOn -> "屏幕共享"
                                state.camOn -> "摄像头开"
                                else -> "摄像头关"
                            },
                            active = state.camOn || state.screenOn,
                            enabled = active && !state.camBusy && !state.screenBusy,
                            loading = state.camBusy || state.screenBusy,
                            onClick = onToggleCamera,
                            modifier = Modifier.weight(1f)
                        )
                        LiveControlButton(
                            icon = if (state.audioMutedAll) AppIcons.VolumeOff else AppIcons.VolumeUp,
                            label = if (state.audioMutedAll) "声音关" else "声音开",
                            active = !state.audioMutedAll,
                            enabled = active,
                            onClick = onToggleAudio,
                            modifier = Modifier.weight(1f)
                        )
                        LiveControlButton(
                            icon = if (state.fullscreen) AppIcons.FullscreenExit else AppIcons.Fullscreen,
                            label = if (state.fullscreen) "退出全屏" else "全屏",
                            active = state.fullscreen,
                            enabled = active && state.count > 0,
                            onClick = if (state.fullscreen) onExitFullscreen else onToggleFullscreen,
                            modifier = Modifier.weight(1f)
                        )
                        LiveControlButton(
                            icon = AppIcons.CallEnd,
                            label = "离开",
                            active = true,
                            enabled = !state.closing,
                            hangUp = true,
                            onClick = onLeave,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        if (state.connecting && !state.connected && !state.failed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.92f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = scheme.surfaceContainerHigh,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 34.dp, vertical = 30.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        AppLoadingIndicator()
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "正在连接房间…",
                            style = MaterialTheme.typography.bodyLarge,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (state.failed) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(32.dp),
                    color = scheme.surfaceContainerHigh,
                    tonalElevation = 3.dp,
                    shadowElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = scheme.errorContainer,
                            contentColor = scheme.onErrorContainer,
                            modifier = Modifier.size(56.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = AppIcons.Error,
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                        Text(
                            text = "无法进入房间",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = state.error.ifBlank { "连接房间失败" },
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(20.dp))
                        Button(
                            onClick = onLeave,
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Text("返回")
                        }
                    }
                }
            }
        }
        }
    }
}

@Composable
private fun LiveRoomMiniScreen(
    config: LiveRoomSessionConfig,
    state: LiveRoomUiState,
    onExpand: () -> Unit,
    onToggleMic: () -> Unit,
    onToggleCamera: () -> Unit,
    onLeave: () -> Unit,
    onMiniDrag: (Float, Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.connected, state.joinedAt) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000L)
        }
    }
    val elapsed = if (state.joinedAt > 0L && state.connected) {
        formatElapsed(now - state.joinedAt)
    } else {
        ""
    }
    val statusText = when {
        state.connecting && !state.connected -> "连接中…"
        state.reconnecting -> "重连中…"
        state.connected -> if (elapsed.isNotBlank()) {
            "${state.count} 人在线 · $elapsed"
        } else {
            "${state.count} 人在线"
        }
        else -> "未连接"
    }
    val active = state.connected && !state.closing && !state.failed
    val title = config.roomTitle.ifBlank { "语音房间" }
    Surface(
        onClick = onExpand,
        shape = RoundedCornerShape(20.dp),
        color = scheme.surfaceContainerHigh,
        contentColor = scheme.onSurface,
        border = BorderStroke(1.dp, scheme.outlineVariant.copy(alpha = 0.6f)),
        tonalElevation = 3.dp,
        modifier = modifier.pointerInput(Unit) {
            detectDragGestures { change, dragAmount ->
                change.consume()
                onMiniDrag(dragAmount.x, dragAmount.y)
            }
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = firstChar(title),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = scheme.onPrimaryContainer
                    )
                    if (config.roomAvatarUrl.isNotBlank()) {
                        Avatar(
                            url = config.roomAvatarUrl,
                            size = 30.dp,
                            alwaysCircle = true
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = AppIcons.Fullscreen,
                    contentDescription = "展开房间",
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(Modifier.weight(1f))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                MiniControlButton(
                    icon = when {
                        state.audioOn -> AppIcons.GraphicEq
                        state.micOn -> AppIcons.Mic
                        else -> AppIcons.MicOff
                    },
                    contentDescription = when {
                        state.audioOn -> "系统声音录制中"
                        state.micOn -> "关闭麦克风"
                        else -> "声音"
                    },
                    active = state.micOn || state.audioOn,
                    enabled = active && !state.micBusy,
                    loading = state.micBusy,
                    onClick = onToggleMic
                )
                MiniControlButton(
                    icon = when {
                        state.screenOn -> AppIcons.Screenshot
                        state.camOn -> AppIcons.Videocam
                        else -> AppIcons.VideocamOff
                    },
                    contentDescription = when {
                        state.screenOn -> "屏幕共享中"
                        state.camOn -> "关闭摄像头"
                        else -> "视频"
                    },
                    active = state.camOn || state.screenOn,
                    enabled = active && !state.camBusy && !state.screenBusy,
                    loading = state.camBusy || state.screenBusy,
                    onClick = onToggleCamera
                )
                MiniControlButton(
                    icon = AppIcons.CallEnd,
                    contentDescription = "离开房间",
                    hangUp = true,
                    enabled = !state.closing,
                    onClick = onLeave
                )
            }
        }
    }
}

@Composable
private fun MiniControlButton(
    icon: ImageVector,
    contentDescription: String,
    active: Boolean = false,
    enabled: Boolean = true,
    loading: Boolean = false,
    hangUp: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor = when {
        hangUp -> scheme.errorContainer
        active -> scheme.primary
        else -> scheme.surfaceContainerHighest
    }
    val contentColor = when {
        hangUp -> scheme.onErrorContainer
        active -> scheme.onPrimary
        else -> scheme.onSurface
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = containerColor,
        contentColor = contentColor,
        modifier = modifier.size(30.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (loading) {
                AppLoadingIndicator(
                    modifier = Modifier.size(14.dp),
                    color = contentColor,
                    strokeWidth = 2.dp
                )
            } else {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun LiveControlButton(
    icon: ImageVector,
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    hangUp: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val containerColor = when {
        hangUp -> scheme.errorContainer
        active -> scheme.primary
        else -> scheme.surfaceContainerHighest
    }
    val contentColor = when {
        hangUp -> scheme.onErrorContainer
        active -> scheme.onPrimary
        else -> scheme.onSurface
    }
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(
                enabled = enabled,
                role = Role.Button,
                onClick = onClick
            )
            .padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Surface(
            shape = CircleShape,
            color = containerColor,
            contentColor = contentColor,
            modifier = Modifier.size(44.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (loading) {
                    AppLoadingIndicator(
                        modifier = Modifier.size(20.dp),
                        color = contentColor,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = icon,
                        contentDescription = label,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private fun Color.toCss(): String {
    val r = (red * 255f).roundToInt().coerceIn(0, 255)
    val g = (green * 255f).roundToInt().coerceIn(0, 255)
    val b = (blue * 255f).roundToInt().coerceIn(0, 255)
    val a = (alpha * 1000f).roundToInt().coerceIn(0, 1000) / 1000f
    return "rgba($r,$g,$b,$a)"
}

private fun firstChar(value: String): String {
    val trimmed = value.trim()
    return if (trimmed.isEmpty()) "语" else trimmed.substring(0, 1)
}

private fun formatElapsed(milliseconds: Long): String {
    val total = milliseconds.coerceAtLeast(0L) / 1000L
    val hours = total / 3600L
    val minutes = (total % 3600L) / 60L
    val seconds = total % 60L
    return if (hours > 0L) {
        String.format(java.util.Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(java.util.Locale.US, "%02d:%02d", minutes, seconds)
    }
}
