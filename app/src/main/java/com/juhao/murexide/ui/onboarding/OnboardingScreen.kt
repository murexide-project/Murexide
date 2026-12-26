package com.juhao.murexide.ui.onboarding

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp as lerpColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.juhao.murexide.R
import com.juhao.murexide.ui.icons.AppIcons
import kotlinx.coroutines.launch
import kotlin.math.absoluteValue

private data class OnboardingPage(
    val eyebrow: String,
    val title: String,
    val description: String,
    val features: List<String>
)

private val onboardingPages = listOf(
    OnboardingPage(
        eyebrow = "云湖第三方客户端",
        title = "欢迎使用\nMurexide",
        description = "为云湖打造的新一代客户端，聊天、社区与发现都焕然一新。",
        features = listOf("消息", "社区", "发现")
    ),
    OnboardingPage(
        eyebrow = "聊天",
        title = "消息，一屏掌握",
        description = "单聊、群聊集中呈现，发消息、传文件、语音沟通都更顺手。",
        features = listOf("实时消息", "文件传输", "语音")
    ),
    OnboardingPage(
        eyebrow = "社区与发现",
        title = "发现更多同好",
        description = "在社区里刷帖、评论和互动，也可以到发现页寻找喜欢的机器人与群组。",
        features = listOf("社区帖子", "机器人", "发现群组")
    ),
    OnboardingPage(
        eyebrow = "个性化",
        title = "按你的方式使用",
        description = "动态取色、液体玻璃、插件扩展、应用锁与多账号切换，设置里都能找到。",
        features = listOf("动态取色", "插件扩展", "应用锁")
    )
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(onFinish: () -> Unit) {
    val pagerState = rememberPagerState(pageCount = { onboardingPages.size })
    val scope = rememberCoroutineScope()
    val currentPage = pagerState.currentPage
    val isLastPage = currentPage == onboardingPages.lastIndex

    BackHandler(enabled = currentPage > 0) {
        scope.launch {
            pagerState.animateScrollToPage(currentPage - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 12.dp),
            contentAlignment = Alignment.CenterEnd
        ) {
            SkipButton(
                visible = !isLastPage,
                onClick = onFinish
            )
        }

        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { page ->
            OnboardingPageContent(
                index = page,
                page = onboardingPages[page],
                pagerState = pagerState
            )
        }

        PageIndicator(
            count = onboardingPages.size,
            current = currentPage,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 16.dp)
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 24.dp, end = 24.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PreviousButton(
                visible = currentPage > 0,
                onClick = {
                    scope.launch {
                        pagerState.animateScrollToPage(currentPage - 1)
                    }
                }
            )
            Button(
                onClick = {
                    if (isLastPage) {
                        onFinish()
                    } else {
                        scope.launch {
                            pagerState.animateScrollToPage(currentPage + 1)
                        }
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(56.dp),
                shape = CircleShape
            ) {
                AnimatedContent(
                    targetState = isLastPage,
                    transitionSpec = {
                        (fadeIn(tween(durationMillis = 200)) +
                                scaleIn(initialScale = 0.9f)) togetherWith
                                (fadeOut(tween(durationMillis = 120)) +
                                        scaleOut(targetScale = 0.9f))
                    },
                    label = "primary_button_label"
                ) { last ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = if (last) "开始使用" else "下一步",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(
                            imageVector = if (last) AppIcons.Check else AppIcons.ArrowForward,
                            contentDescription = null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SkipButton(
    visible: Boolean,
    onClick: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(durationMillis = 200)),
        exit = fadeOut(tween(durationMillis = 150))
    ) {
        TextButton(onClick = onClick) {
            Text("跳过")
        }
    }
}

@Composable
private fun PreviousButton(
    visible: Boolean,
    onClick: () -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(durationMillis = 220)) +
                scaleIn(
                    initialScale = 0.8f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) +
                expandHorizontally(
                    animationSpec = tween(durationMillis = 240),
                    expandFrom = Alignment.End
                ),
        exit = fadeOut(tween(durationMillis = 150)) +
                scaleOut(
                    targetScale = 0.8f,
                    animationSpec = tween(durationMillis = 150)
                ) +
                shrinkHorizontally(
                    animationSpec = tween(durationMillis = 200),
                    shrinkTowards = Alignment.End
                )
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FilledTonalIconButton(
                onClick = onClick,
                modifier = Modifier.size(56.dp)
            ) {
                Icon(AppIcons.ArrowBack, contentDescription = "上一步")
            }
            Spacer(Modifier.width(12.dp))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun OnboardingPageContent(
    index: Int,
    page: OnboardingPage,
    pagerState: PagerState
) {
    val pageOffset = ((pagerState.currentPage - index) + pagerState.currentPageOffsetFraction).absoluteValue
    val isNearby = pageOffset < 0.98f
    val reveal = remember { Animatable(0f) }

    LaunchedEffect(isNearby) {
        if (isNearby) {
            reveal.snapTo(0f)
            reveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 900,
                    easing = FastOutSlowInEasing
                )
            )
        } else {
            reveal.snapTo(0f)
        }
    }

    val progressValue = reveal.value

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clipToBounds(),
            contentAlignment = Alignment.Center
        ) {
            OnboardingHero(
                index = index,
                progress = progressValue,
                modifier = Modifier.graphicsLayer {
                    val progress = elementProgress(progressValue, 0)
                    alpha = progress
                    translationY = (1f - progress) * 24.dp.toPx()
                }
            )
        }
        Text(
            text = page.eyebrow,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.graphicsLayer {
                val progress = elementProgress(progressValue, 1)
                alpha = progress
                translationY = (1f - progress) * 18.dp.toPx()
            }
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = page.title,
            style = MaterialTheme.typography.headlineLarge,
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.Center,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.graphicsLayer {
                val progress = elementProgress(progressValue, 2)
                alpha = progress
                translationY = (1f - progress) * 18.dp.toPx()
            }
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = page.description,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                val progress = elementProgress(progressValue, 3)
                alpha = progress
                translationY = (1f - progress) * 18.dp.toPx()
            }
        )
        Spacer(Modifier.height(18.dp))
        OnboardingFeatures(
            features = page.features,
            modifier = Modifier.graphicsLayer {
                val progress = elementProgress(progressValue, 4)
                alpha = progress
                translationY = (1f - progress) * 18.dp.toPx()
            }
        )
        Spacer(Modifier.height(12.dp))
    }
}

private fun elementProgress(progress: Float, index: Int): Float {
    val start = index * 0.08f
    return ((progress - start) / 0.6f).coerceIn(0f, 1f)
}

private fun stagedProgress(progress: Float, delay: Float, duration: Float): Float {
    return ((progress - delay) / duration).coerceIn(0f, 1f)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OnboardingFeatures(
    features: List<String>,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        features.forEach { feature ->
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant
            ) {
                Text(
                    text = feature,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}

@Composable
private fun PageIndicator(
    count: Int,
    current: Int,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        repeat(count) { index ->
            val selected = index == current
            val width by animateDpAsState(
                targetValue = if (selected) 28.dp else 8.dp,
                label = "page_indicator_width"
            )
            Box(
                modifier = Modifier
                    .padding(horizontal = 4.dp)
                    .height(8.dp)
                    .width(width)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    )
            )
        }
    }
}

@Composable
private fun OnboardingHero(
    index: Int,
    progress: Float,
    modifier: Modifier = Modifier
) {
    when (index) {
        0 -> WelcomeHero(progress, modifier)
        1 -> ChatHero(progress, modifier)
        2 -> DiscoverHero(progress, modifier)
        else -> PersonalizeHero(progress, modifier)
    }
}

@Composable
private fun HeroStage(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier.size(300.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(220.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.28f))
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-14).dp, y = 14.dp)
                .size(72.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f))
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 6.dp, y = (-12).dp)
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f))
        )
        content()
    }
}

@Composable
private fun WelcomeHero(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val backProgress = stagedProgress(progress, 0.04f, 0.42f)
    val frontProgress = stagedProgress(progress, 0.16f, 0.42f)
    val firstBadgeProgress = stagedProgress(progress, 0.34f, 0.38f)
    val secondBadgeProgress = stagedProgress(progress, 0.46f, 0.38f)
    HeroStage(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(172.dp)
                .graphicsLayer {
                    alpha = backProgress
                    rotationZ = lerp(-18f, -8f, backProgress)
                    scaleX = lerp(0.7f, 1f, backProgress)
                    scaleY = lerp(0.7f, 1f, backProgress)
                }
                .clip(RoundedCornerShape(50.dp))
                .background(MaterialTheme.colorScheme.secondaryContainer)
        )
        Box(
            modifier = Modifier
                .size(158.dp)
                .graphicsLayer {
                    alpha = frontProgress
                    scaleX = lerp(0.78f, 1f, frontProgress)
                    scaleY = lerp(0.78f, 1f, frontProgress)
                }
                .clip(RoundedCornerShape(46.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(R.drawable.app_icon),
                contentDescription = null,
                modifier = Modifier
                    .size(112.dp)
                    .clip(RoundedCornerShape(32.dp)),
                contentScale = ContentScale.Crop
            )
        }
        FloatingIconBadge(
            icon = AppIcons.ChatBubble,
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 38.dp, y = 62.dp)
                .graphicsLayer {
                    alpha = firstBadgeProgress
                    translationX = lerp(-28.dp.toPx(), 0f, firstBadgeProgress)
                    translationY = lerp(18.dp.toPx(), 0f, firstBadgeProgress)
                    scaleX = lerp(0.6f, 1f, firstBadgeProgress)
                    scaleY = lerp(0.6f, 1f, firstBadgeProgress)
                }
        )
        FloatingIconBadge(
            icon = AppIcons.Palette,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-34).dp, y = (-66).dp)
                .graphicsLayer {
                    alpha = secondBadgeProgress
                    translationX = lerp(28.dp.toPx(), 0f, secondBadgeProgress)
                    translationY = lerp(18.dp.toPx(), 0f, secondBadgeProgress)
                    scaleX = lerp(0.6f, 1f, secondBadgeProgress)
                    scaleY = lerp(0.6f, 1f, secondBadgeProgress)
                }
        )
    }
}

@Composable
private fun FloatingIconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(26.dp),
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun ChatHero(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val firstProgress = stagedProgress(progress, 0.14f, 0.36f)
    val secondProgress = stagedProgress(progress, 0.28f, 0.36f)
    val thirdProgress = stagedProgress(progress, 0.42f, 0.36f)
    HeroStage(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(228.dp)
                .clip(RoundedCornerShape(56.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
        )
        Column(
            modifier = Modifier.width(196.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ChatBubbleRow(
                icon = AppIcons.Person,
                fromMe = false,
                bubbleWidth = 118.dp,
                modifier = Modifier.graphicsLayer {
                    alpha = firstProgress
                    translationX = lerp(-32.dp.toPx(), 0f, firstProgress)
                    translationY = lerp(16.dp.toPx(), 0f, firstProgress)
                    scaleX = lerp(0.86f, 1f, firstProgress)
                    scaleY = lerp(0.86f, 1f, firstProgress)
                }
            )
            ChatBubbleRow(
                icon = AppIcons.ChatBubble,
                fromMe = true,
                bubbleWidth = 138.dp,
                modifier = Modifier.graphicsLayer {
                    alpha = secondProgress
                    translationX = lerp(32.dp.toPx(), 0f, secondProgress)
                    translationY = lerp(16.dp.toPx(), 0f, secondProgress)
                    scaleX = lerp(0.86f, 1f, secondProgress)
                    scaleY = lerp(0.86f, 1f, secondProgress)
                }
            )
            ChatBubbleRow(
                icon = AppIcons.Person,
                fromMe = false,
                bubbleWidth = 96.dp,
                modifier = Modifier.graphicsLayer {
                    alpha = thirdProgress
                    translationX = lerp(-32.dp.toPx(), 0f, thirdProgress)
                    translationY = lerp(16.dp.toPx(), 0f, thirdProgress)
                    scaleX = lerp(0.86f, 1f, thirdProgress)
                    scaleY = lerp(0.86f, 1f, thirdProgress)
                }
            )
        }
    }
}

@Composable
private fun ChatBubbleRow(
    icon: ImageVector,
    fromMe: Boolean,
    bubbleWidth: Dp,
    modifier: Modifier = Modifier
) {
    val bubbleColor = if (fromMe) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHighest
    }
    val contentColor = if (fromMe) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (fromMe) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (!fromMe) {
            ChatAvatar(icon)
            Spacer(Modifier.width(8.dp))
        }
        Box(
            modifier = Modifier
                .width(bubbleWidth)
                .height(40.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(bubbleColor),
            contentAlignment = Alignment.Center
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .width(52.dp)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(contentColor.copy(alpha = 0.8f))
                )
                Box(
                    modifier = Modifier
                        .width(20.dp)
                        .height(8.dp)
                        .clip(CircleShape)
                        .background(contentColor.copy(alpha = 0.45f))
                )
            }
        }
        if (fromMe) {
            Spacer(Modifier.width(8.dp))
            ChatAvatar(icon)
        }
    }
}

@Composable
private fun ChatAvatar(icon: ImageVector) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.tertiaryContainer),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(18.dp),
            tint = MaterialTheme.colorScheme.onTertiaryContainer
        )
    }
}

@Composable
private fun DiscoverHero(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val firstProgress = stagedProgress(progress, 0.12f, 0.4f)
    val secondProgress = stagedProgress(progress, 0.22f, 0.4f)
    val thirdProgress = stagedProgress(progress, 0.32f, 0.4f)
    val fourthProgress = stagedProgress(progress, 0.42f, 0.4f)
    HeroStage(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(228.dp)
                .clip(RoundedCornerShape(56.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
        )
        Column(
            modifier = Modifier.width(184.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DiscoverTile(
                    icon = AppIcons.Forum,
                    label = "社区",
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            alpha = firstProgress
                            scaleX = lerp(0.7f, 1f, firstProgress)
                            scaleY = lerp(0.7f, 1f, firstProgress)
                            rotationZ = lerp(-6f, 0f, firstProgress)
                            translationY = lerp(18.dp.toPx(), 0f, firstProgress)
                        }
                )
                DiscoverTile(
                    icon = AppIcons.Explore,
                    label = "发现",
                    containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            alpha = secondProgress
                            scaleX = lerp(0.7f, 1f, secondProgress)
                            scaleY = lerp(0.7f, 1f, secondProgress)
                            rotationZ = lerp(6f, 0f, secondProgress)
                            translationY = lerp(18.dp.toPx(), 0f, secondProgress)
                        }
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                DiscoverTile(
                    icon = AppIcons.Groups,
                    label = "群组",
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            alpha = thirdProgress
                            scaleX = lerp(0.7f, 1f, thirdProgress)
                            scaleY = lerp(0.7f, 1f, thirdProgress)
                            rotationZ = lerp(-6f, 0f, thirdProgress)
                            translationY = lerp(18.dp.toPx(), 0f, thirdProgress)
                        }
                )
                DiscoverTile(
                    icon = AppIcons.Robot,
                    label = "机器人",
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                    contentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .weight(1f)
                        .graphicsLayer {
                            alpha = fourthProgress
                            scaleX = lerp(0.7f, 1f, fourthProgress)
                            scaleY = lerp(0.7f, 1f, fourthProgress)
                            rotationZ = lerp(6f, 0f, fourthProgress)
                            translationY = lerp(18.dp.toPx(), 0f, fourthProgress)
                        }
                )
            }
        }
    }
}

@Composable
private fun DiscoverTile(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .height(86.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(containerColor),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(30.dp),
            tint = contentColor
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = contentColor
        )
    }
}

@Composable
private fun PersonalizeHero(
    progress: Float,
    modifier: Modifier = Modifier
) {
    val firstSwatch = stagedProgress(progress, 0.1f, 0.35f)
    val secondSwatch = stagedProgress(progress, 0.18f, 0.35f)
    val thirdSwatch = stagedProgress(progress, 0.26f, 0.35f)
    val fourthSwatch = stagedProgress(progress, 0.34f, 0.35f)
    val firstRow = stagedProgress(progress, 0.4f, 0.35f)
    val secondRow = stagedProgress(progress, 0.5f, 0.35f)
    val lockToggle = stagedProgress(progress, 0.58f, 0.3f)
    HeroStage(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(228.dp)
                .clip(RoundedCornerShape(56.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
        )
        Column(
            modifier = Modifier.width(180.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ColorSwatch(
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.graphicsLayer {
                        alpha = firstSwatch
                        translationY = lerp(-22.dp.toPx(), 0f, firstSwatch)
                        scaleX = lerp(0.3f, 1f, firstSwatch)
                        scaleY = lerp(0.3f, 1f, firstSwatch)
                    }
                )
                ColorSwatch(
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.graphicsLayer {
                        alpha = secondSwatch
                        translationY = lerp(-22.dp.toPx(), 0f, secondSwatch)
                        scaleX = lerp(0.3f, 1f, secondSwatch)
                        scaleY = lerp(0.3f, 1f, secondSwatch)
                    }
                )
                ColorSwatch(
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.graphicsLayer {
                        alpha = thirdSwatch
                        translationY = lerp(-22.dp.toPx(), 0f, thirdSwatch)
                        scaleX = lerp(0.3f, 1f, thirdSwatch)
                        scaleY = lerp(0.3f, 1f, thirdSwatch)
                    }
                )
                ColorSwatch(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.graphicsLayer {
                        alpha = fourthSwatch
                        translationY = lerp(-22.dp.toPx(), 0f, fourthSwatch)
                        scaleX = lerp(0.3f, 1f, fourthSwatch)
                        scaleY = lerp(0.3f, 1f, fourthSwatch)
                    }
                )
            }
            SettingPreviewRow(
                icon = AppIcons.Lock,
                label = "应用锁",
                toggleProgress = lockToggle,
                modifier = Modifier.graphicsLayer {
                    alpha = firstRow
                    translationY = (1f - firstRow) * 16.dp.toPx()
                }
            )
            SettingPreviewRow(
                icon = AppIcons.Build,
                label = "插件",
                toggleProgress = 0f,
                modifier = Modifier.graphicsLayer {
                    alpha = secondRow
                    translationY = (1f - secondRow) * 16.dp.toPx()
                }
            )
        }
    }
}

@Composable
private fun ColorSwatch(
    color: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(color)
    )
}

@Composable
private fun SettingPreviewRow(
    icon: ImageVector,
    label: String,
    toggleProgress: Float,
    modifier: Modifier = Modifier
) {
    val trackColor = lerpColor(
        MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.colorScheme.primary,
        toggleProgress
    )
    val thumbColor = lerpColor(
        MaterialTheme.colorScheme.onSurfaceVariant,
        MaterialTheme.colorScheme.onPrimary,
        toggleProgress
    )
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
                tint = lerpColor(
                    MaterialTheme.colorScheme.onSurfaceVariant,
                    MaterialTheme.colorScheme.primary,
                    toggleProgress
                )
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(24.dp)
                    .clip(CircleShape)
                    .background(trackColor)
                    .padding(3.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .graphicsLayer {
                            translationX = toggleProgress * 16.dp.toPx()
                        }
                        .clip(CircleShape)
                        .background(thumbColor)
                )
            }
        }
    }
}
