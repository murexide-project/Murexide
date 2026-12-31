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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.juhao.murexide.R
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.utils.BrowserLauncher
import kotlinx.coroutines.delay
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
    ),
    OnboardingPage(
        eyebrow = "技巧中心",
        title = "技巧，藏在长按里",
        description = "长按群聊头像或发送键都有惊喜。更多技巧可以在 设置 → 技巧中心 里随时查看。",
        features = listOf("长按头像", "长按发送", "设置 → 技巧中心")
    ),
    OnboardingPage(
        eyebrow = "开源与声明",
        title = "兴趣使然，源码开放",
        description = "仅为个人兴趣开发，只可用于学习和测试，请于下载后 24 小时内删除。API 均来自官方网站，不提供任何破解内容。",
        features = listOf("兴趣开发", "仅供学习", "不提供破解")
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
                        (fadeIn(tween(durationMillis = 180)) +
                                scaleIn(
                                    initialScale = 0.85f,
                                    animationSpec = spring(
                                        dampingRatio = 0.55f,
                                        stiffness = 400f
                                    )
                                )) togetherWith
                                (fadeOut(tween(durationMillis = 120)) +
                                        scaleOut(
                                            targetScale = 0.85f,
                                            animationSpec = spring(
                                                dampingRatio = 0.7f,
                                                stiffness = 400f
                                            )
                                        ))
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
    val heroEntrance = rememberEntrance(
        active = isNearby,
        dampingRatio = 0.58f,
        stiffness = 260f
    )
    val eyebrowEntrance = rememberEntrance(isNearby, delayMillis = 90)
    val titleEntrance = rememberEntrance(isNearby, delayMillis = 170)
    val descriptionEntrance = rememberEntrance(isNearby, delayMillis = 250)
    val featuresEntrance = rememberEntrance(isNearby, delayMillis = 330)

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
                active = isNearby,
                modifier = Modifier.graphicsLayer {
                    alpha = heroEntrance.coerceIn(0f, 1f)
                    translationY = (1f - heroEntrance) * 24.dp.toPx()
                    scaleX = lerp(0.92f, 1f, heroEntrance)
                    scaleY = lerp(0.92f, 1f, heroEntrance)
                }
            )
        }
        Text(
            text = page.eyebrow,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.graphicsLayer {
                alpha = eyebrowEntrance.coerceIn(0f, 1f)
                translationY = (1f - eyebrowEntrance) * 16.dp.toPx()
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
                alpha = titleEntrance.coerceIn(0f, 1f)
                translationY = (1f - titleEntrance) * 16.dp.toPx()
            }
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = page.description,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.graphicsLayer {
                alpha = descriptionEntrance.coerceIn(0f, 1f)
                translationY = (1f - descriptionEntrance) * 16.dp.toPx()
            }
        )
        Spacer(Modifier.height(18.dp))
        OnboardingFeatures(
            features = page.features,
            modifier = Modifier.graphicsLayer {
                alpha = featuresEntrance.coerceIn(0f, 1f)
                translationY = (1f - featuresEntrance) * 16.dp.toPx()
            }
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun rememberEntrance(
    active: Boolean,
    delayMillis: Int = 0,
    dampingRatio: Float = 0.62f,
    stiffness: Float = 360f
): Float {
    val animation = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (active) {
            if (delayMillis > 0) {
                delay(delayMillis.toLong())
            }
            animation.animateTo(
                targetValue = 1f,
                animationSpec = spring(
                    dampingRatio = dampingRatio,
                    stiffness = stiffness
                )
            )
        } else {
            animation.snapTo(0f)
        }
    }
    return animation.value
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
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioMediumBouncy,
                    stiffness = Spring.StiffnessMedium
                ),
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
    active: Boolean,
    modifier: Modifier = Modifier
) {
    when (index) {
        0 -> WelcomeHero(active, modifier)
        1 -> ChatHero(active, modifier)
        2 -> DiscoverHero(active, modifier)
        3 -> PersonalizeHero(active, modifier)
        4 -> TipsCenterHero(active, modifier)
        else -> RepositoryHero(active, modifier)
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
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val backProgress = rememberEntrance(active, dampingRatio = 0.55f, stiffness = 320f)
    val frontProgress = rememberEntrance(active, delayMillis = 90, dampingRatio = 0.55f, stiffness = 320f)
    val firstBadgeProgress = rememberEntrance(active, delayMillis = 230, dampingRatio = 0.52f, stiffness = 340f)
    val secondBadgeProgress = rememberEntrance(active, delayMillis = 310, dampingRatio = 0.52f, stiffness = 340f)
    HeroStage(modifier = modifier) {
        Box(
            modifier = Modifier
                .size(172.dp)
                .graphicsLayer {
                    alpha = backProgress.coerceIn(0f, 1f)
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
                    alpha = frontProgress.coerceIn(0f, 1f)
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
                    alpha = firstBadgeProgress.coerceIn(0f, 1f)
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
                    alpha = secondBadgeProgress.coerceIn(0f, 1f)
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
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val firstProgress = rememberEntrance(active, delayMillis = 80, dampingRatio = 0.55f, stiffness = 320f)
    val secondProgress = rememberEntrance(active, delayMillis = 170, dampingRatio = 0.55f, stiffness = 320f)
    val thirdProgress = rememberEntrance(active, delayMillis = 260, dampingRatio = 0.55f, stiffness = 320f)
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
                    alpha = firstProgress.coerceIn(0f, 1f)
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
                    alpha = secondProgress.coerceIn(0f, 1f)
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
                    alpha = thirdProgress.coerceIn(0f, 1f)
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
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val firstProgress = rememberEntrance(active, delayMillis = 70, dampingRatio = 0.55f, stiffness = 320f)
    val secondProgress = rememberEntrance(active, delayMillis = 140, dampingRatio = 0.55f, stiffness = 320f)
    val thirdProgress = rememberEntrance(active, delayMillis = 210, dampingRatio = 0.55f, stiffness = 320f)
    val fourthProgress = rememberEntrance(active, delayMillis = 280, dampingRatio = 0.55f, stiffness = 320f)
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
                            alpha = firstProgress.coerceIn(0f, 1f)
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
                            alpha = secondProgress.coerceIn(0f, 1f)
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
                            alpha = thirdProgress.coerceIn(0f, 1f)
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
                            alpha = fourthProgress.coerceIn(0f, 1f)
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
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val firstSwatch = rememberEntrance(active, delayMillis = 60, dampingRatio = 0.5f, stiffness = 340f)
    val secondSwatch = rememberEntrance(active, delayMillis = 120, dampingRatio = 0.5f, stiffness = 340f)
    val thirdSwatch = rememberEntrance(active, delayMillis = 180, dampingRatio = 0.5f, stiffness = 340f)
    val fourthSwatch = rememberEntrance(active, delayMillis = 240, dampingRatio = 0.5f, stiffness = 340f)
    val firstRow = rememberEntrance(active, delayMillis = 300, dampingRatio = 0.6f, stiffness = 340f)
    val secondRow = rememberEntrance(active, delayMillis = 380, dampingRatio = 0.6f, stiffness = 340f)
    val lockToggle = rememberEntrance(active, delayMillis = 430, dampingRatio = 0.55f, stiffness = 340f)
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
                        alpha = firstSwatch.coerceIn(0f, 1f)
                        translationY = lerp(-22.dp.toPx(), 0f, firstSwatch)
                        scaleX = lerp(0.3f, 1f, firstSwatch)
                        scaleY = lerp(0.3f, 1f, firstSwatch)
                    }
                )
                ColorSwatch(
                    color = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.graphicsLayer {
                        alpha = secondSwatch.coerceIn(0f, 1f)
                        translationY = lerp(-22.dp.toPx(), 0f, secondSwatch)
                        scaleX = lerp(0.3f, 1f, secondSwatch)
                        scaleY = lerp(0.3f, 1f, secondSwatch)
                    }
                )
                ColorSwatch(
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.graphicsLayer {
                        alpha = thirdSwatch.coerceIn(0f, 1f)
                        translationY = lerp(-22.dp.toPx(), 0f, thirdSwatch)
                        scaleX = lerp(0.3f, 1f, thirdSwatch)
                        scaleY = lerp(0.3f, 1f, thirdSwatch)
                    }
                )
                ColorSwatch(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.graphicsLayer {
                        alpha = fourthSwatch.coerceIn(0f, 1f)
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
                    alpha = firstRow.coerceIn(0f, 1f)
                    translationY = (1f - firstRow) * 16.dp.toPx()
                }
            )
            SettingPreviewRow(
                icon = AppIcons.Build,
                label = "插件",
                toggleProgress = 0f,
                modifier = Modifier.graphicsLayer {
                    alpha = secondRow.coerceIn(0f, 1f)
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
    val toggle = toggleProgress.coerceIn(0f, 1f)
    val trackColor = lerpColor(
        MaterialTheme.colorScheme.surfaceVariant,
        MaterialTheme.colorScheme.primary,
        toggle
    )
    val thumbColor = lerpColor(
        MaterialTheme.colorScheme.onSurfaceVariant,
        MaterialTheme.colorScheme.onPrimary,
        toggle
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
                    toggle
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
                            translationX = toggle * 16.dp.toPx()
                        }
                        .clip(CircleShape)
                        .background(thumbColor)
                )
            }
        }
    }
}

@Composable
private fun TipsCenterHero(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val cardProgress = rememberEntrance(active, dampingRatio = 0.55f, stiffness = 320f)
    val firstChipProgress = rememberEntrance(active, delayMillis = 160, dampingRatio = 0.5f, stiffness = 360f)
    val secondChipProgress = rememberEntrance(active, delayMillis = 240, dampingRatio = 0.5f, stiffness = 360f)
    HeroStage(modifier = modifier) {
        Column(
            modifier = Modifier
                .width(240.dp)
                .height(150.dp)
                .graphicsLayer {
                    alpha = cardProgress.coerceIn(0f, 1f)
                    scaleX = lerp(0.75f, 1f, cardProgress)
                    scaleY = lerp(0.75f, 1f, cardProgress)
                    translationY = lerp(24.dp.toPx(), 0f, cardProgress)
                }
                .clip(RoundedCornerShape(40.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .padding(16.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = AppIcons.Star,
                        contentDescription = null,
                        modifier = Modifier.size(26.dp),
                        tint = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "技巧中心",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "设置 → 技巧中心",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = AppIcons.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GestureHintChip(
                    icon = AppIcons.Person,
                    label = "长按头像",
                    modifier = Modifier.graphicsLayer {
                        alpha = firstChipProgress.coerceIn(0f, 1f)
                        scaleX = lerp(0.6f, 1f, firstChipProgress)
                        scaleY = lerp(0.6f, 1f, firstChipProgress)
                    }
                )
                GestureHintChip(
                    icon = AppIcons.Send,
                    label = "长按发送",
                    modifier = Modifier.graphicsLayer {
                        alpha = secondChipProgress.coerceIn(0f, 1f)
                        scaleX = lerp(0.6f, 1f, secondChipProgress)
                        scaleY = lerp(0.6f, 1f, secondChipProgress)
                    }
                )
            }
        }
    }
}

@Composable
private fun GestureHintChip(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(14.dp),
            tint = MaterialTheme.colorScheme.onPrimaryContainer
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer
        )
    }
}

@Composable
private fun RepositoryHero(
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val cardProgress = rememberEntrance(active, delayMillis = 70, dampingRatio = 0.55f, stiffness = 320f)
    val badgeProgress = rememberEntrance(active, delayMillis = 230, dampingRatio = 0.52f, stiffness = 340f)
    HeroStage(modifier = modifier) {
        Box(
            modifier = Modifier
                .width(240.dp)
                .height(150.dp)
                .graphicsLayer {
                    alpha = cardProgress.coerceIn(0f, 1f)
                    scaleX = lerp(0.75f, 1f, cardProgress)
                    scaleY = lerp(0.75f, 1f, cardProgress)
                    translationY = lerp(24.dp.toPx(), 0f, cardProgress)
                }
                .clip(RoundedCornerShape(40.dp))
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable {
                    BrowserLauncher.open(
                        context,
                        "https://github.com/murexide-project/Murexide"
                    )
                }
                .padding(20.dp)
        ) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = AppIcons.Code,
                            contentDescription = null,
                            modifier = Modifier.size(26.dp),
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "GitHub",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Murexide",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Icon(
                        imageVector = AppIcons.ChevronRight,
                        contentDescription = "打开仓库",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "murexide-project",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = "查看源码",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
        FloatingIconBadge(
            icon = AppIcons.Star,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-8).dp, y = (-36).dp)
                .graphicsLayer {
                    alpha = badgeProgress.coerceIn(0f, 1f)
                    translationX = lerp(30.dp.toPx(), 0f, badgeProgress)
                    translationY = lerp(16.dp.toPx(), 0f, badgeProgress)
                    scaleX = lerp(0.6f, 1f, badgeProgress)
                    scaleY = lerp(0.6f, 1f, badgeProgress)
                }
        )
    }
}
