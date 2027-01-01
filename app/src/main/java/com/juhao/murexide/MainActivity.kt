package com.juhao.murexide

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.icons.AppFilledIcons
import com.juhao.murexide.ui.icons.AnimatedNavigationSymbol
import com.juhao.murexide.ui.navigation.HomeNavItem
import com.juhao.murexide.ui.navigation.defaultHomeNavRoutes
import com.juhao.murexide.ui.navigation.homeNavItems

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.lifecycleScope
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.launch
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteDefaults
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import com.juhao.murexide.ui.chat.ChatActivity
import com.juhao.murexide.ui.contact.ContactListScreen
import com.juhao.murexide.ui.contact.ContactViewModel
import com.juhao.murexide.ui.conversation.ConversationListScreen
import com.juhao.murexide.ui.conversation.CreationActivity
import com.juhao.murexide.ui.login.LoginActivity
import com.juhao.murexide.ui.mine.MineScreen
import com.juhao.murexide.ui.onboarding.OnboardingActivity
import com.juhao.murexide.ui.theme.MurexideTheme
import com.juhao.murexide.ui.theme.UiState
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.data.ConversationItem
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.datastore.UserAccount
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.ui.chat.ChatScreen
import com.juhao.murexide.ui.chat.ChatViewModel
import com.juhao.murexide.ui.components.UnreadCountBadge
import com.juhao.murexide.ui.components.Avatar
import com.juhao.murexide.ui.components.AccountQuickSwitchMenu
import com.juhao.murexide.ui.community.CommunityScreen
import com.juhao.murexide.ui.discover.DiscoverScreen
import com.juhao.murexide.ui.settings.SettingsActivity
import com.juhao.murexide.utils.UpdateInfo
import com.juhao.murexide.utils.checkForUpdateWithDetails
import androidx.compose.foundation.combinedClickable
import dev.chrisbanes.haze.HazeState
import com.juhao.murexide.ui.theme.materialSource
import dev.chrisbanes.haze.blur.materials.HazeMaterials
import com.juhao.murexide.ui.theme.materialOutline
import com.juhao.murexide.ui.theme.materialBlur
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.juhao.murexide.ui.theme.LocalLiquidGlassEnabled
import com.juhao.murexide.ui.theme.LocalLiquidGlassBlur
import com.juhao.murexide.ui.theme.liquidGlass
import com.juhao.murexide.ui.theme.liquidGlassContentColor
import com.juhao.murexide.ui.theme.liquidglass.LiquidBottomTabs
import androidx.compose.material3.VerticalDivider

private const val TAB_TRANSITION_DURATION_MILLIS = 300

private data class HomeBadges(val conversations: Int, val contacts: Int) {
    fun countFor(route: String): Int = when (route) {
        "conversations" -> conversations
        "contacts" -> contacts
        else -> 0
    }
}

@Composable
private fun HomeNavigationIcon(
    item: HomeNavItem,
    selected: Boolean,
    badges: HomeBadges
) {
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val inheritedGlassContentColor = LocalContentColor.current
    val icon: @Composable () -> Unit = {
        AnimatedNavigationSymbol(
            outlineIcon = item.outlineIcon,
            filledIcon = item.filledIcon,
            selected = selected,
            contentDescription = item.title,
            tint = if (selected) {
                MaterialTheme.colorScheme.primary
            } else if (liquidGlassEnabled) {
                inheritedGlassContentColor
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            }
        )
    }

    when (item.route) {
        "conversations", "contacts" -> {
            BadgedBox(badge = { UnreadCountBadge(badges.countFor(item.route)) }) {
                icon()
            }
        }

        else -> icon()
    }
}

@Composable
private fun HomeNavigationText(
    item: HomeNavItem,
    compact: Boolean = false,
) {
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val inheritedGlassContentColor = LocalContentColor.current

    Text(
        text = item.title,
        style = if (compact) {
            MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.sp)
        } else {
            LocalTextStyle.current
        },
        color = if (liquidGlassEnabled) {
            inheritedGlassContentColor
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    )
}

@Composable
private fun HomeAccountAvatar(
    account: UserAccount,
    size: Dp = 40.dp,
) {
    if (account.avatar.isNotBlank()) {
        Avatar(url = account.avatar, size = size)
    } else {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = AppIcons.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeWideNavigationRail(
    currentRoute: String?,
    navItems: List<HomeNavItem>,
    badges: HomeBadges,
    account: UserAccount,
    accounts: List<UserAccount>,
    showAccountMenu: Boolean,
    onNavigate: (String) -> Unit,
    onShowAccountMenu: () -> Unit,
    onDismissAccountMenu: () -> Unit,
) {
    val state = rememberWideNavigationRailState()
    val scope = rememberCoroutineScope()
    val expanded = state.targetValue == WideNavigationRailValue.Expanded
    val toggleDescription = if (expanded) "收起侧边栏" else "展开侧边栏"
    WideNavigationRail(
        modifier = Modifier.fillMaxHeight(),
        state = state,
        header = {
            Column(
                modifier = Modifier.padding(start = 24.dp),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = {
                        scope.launch {
                            if (state.targetValue == WideNavigationRailValue.Expanded) {
                                state.collapse()
                            } else {
                                state.expand()
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (expanded) AppIcons.MenuOpen else AppIcons.Menu,
                        contentDescription = toggleDescription
                    )
                }
                Box {
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .combinedClickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = onShowAccountMenu,
                                onLongClick = onShowAccountMenu,
                                onLongClickLabel = "打开账号菜单"
                            ),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.size(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            HomeAccountAvatar(account)
                        }
                        AnimatedVisibility(
                            visible = expanded,
                            enter = expandHorizontally(
                                animationSpec = tween(TAB_TRANSITION_DURATION_MILLIS),
                                expandFrom = Alignment.Start
                            ) + fadeIn(tween(TAB_TRANSITION_DURATION_MILLIS)),
                            exit = shrinkHorizontally(
                                animationSpec = tween(TAB_TRANSITION_DURATION_MILLIS),
                                shrinkTowards = Alignment.Start
                            ) + fadeOut(tween(TAB_TRANSITION_DURATION_MILLIS))
                        ) {
                            Text(
                                text = account.username,
                                modifier = Modifier.padding(start = 8.dp),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    AccountQuickSwitchMenu(
                        expanded = showAccountMenu,
                        accounts = accounts,
                        currentAccountId = account.id,
                        onDismissRequest = onDismissAccountMenu
                    )
                }
            }
        },
        windowInsets = WindowInsets.safeDrawing.only(
            WindowInsetsSides.Start + WindowInsetsSides.Vertical
        ),
        contentPadding = PaddingValues(0.dp)
    ) {
        Column(
            modifier = Modifier.verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            horizontalAlignment = if (expanded) Alignment.Start else Alignment.CenterHorizontally
        ) {
            navItems.forEach { item ->
                val selected = currentRoute == item.route
                WideNavigationRailItem(
                    railExpanded = expanded,
                    icon = {
                        HomeNavigationIcon(
                            item = item,
                            selected = selected,
                            badges = badges
                        )
                    },
                    label = { Text(item.title) },
                    selected = selected,
                    onClick = { onNavigate(item.route) }
                )
            }
        }
    }
}

@Composable
private fun TelegramFloatingNavigationBar(
    currentRoute: String?,
    navItems: List<HomeNavItem>,
    badges: HomeBadges,
    showAccountMenu: Boolean,
    accounts: List<UserAccount>,
    currentAccountId: String,
    selectedIndicatorColor: Color,
    hazeState: HazeState,
    liquidBackdrop: Backdrop?,
    onNavigate: (String) -> Unit,
    onShowAccountMenu: () -> Unit,
    onDismissAccountMenu: () -> Unit,
) {
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val liquidGlassBlur = LocalLiquidGlassBlur.current
    val shape = RoundedCornerShape(32.dp)
    val navigationBarHeight = 64.dp
    val indicatorInset = 5.dp
    val indicatorHeight = navigationBarHeight - indicatorInset * 2f
    val indicatorShape = RoundedCornerShape(26.dp)
    val navigationSurfaceColor = MaterialTheme.colorScheme.surfaceContainer.copy(
        alpha = if (liquidGlassEnabled && liquidBackdrop != null) 0.56f else 0.72f
    )
    val navigationContentColor = liquidGlassContentColor(
        preferredColor = MaterialTheme.colorScheme.onSurfaceVariant,
        glassColor = navigationSurfaceColor,
        backgroundColor = MaterialTheme.colorScheme.background,
    )

    val containerModifier = if (liquidGlassEnabled && liquidBackdrop != null) {
        Modifier.liquidGlass(
            enabled = true,
            backdrop = liquidBackdrop,
            shape = shape,
            surfaceColor = navigationSurfaceColor,
            blurRadius = 16.dp * liquidGlassBlur,
            lensHeight = 12.dp,
            lensAmount = 22.dp
        )
    } else {
        Modifier
            .materialOutline(shape)
            .clip(shape)
            .materialBlur(
                state = hazeState,
                style = HazeMaterials.thin().then {
                    blurRadius(28.dp)
                    noiseFactor(0f)
                }
            )
    }

    NavigationBar(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 10.dp)
            .shadow(elevation = 2.dp, shape = shape, clip = false)
            .then(containerModifier)
            .height(navigationBarHeight),
        containerColor = Color.Transparent,
        tonalElevation = 0.dp,
        windowInsets = WindowInsets(0)
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize()
        ) {
            val contentInset = 12.dp
            val itemWidth = (maxWidth - contentInset * 2f) / navItems.size
            val selectionWidth = itemWidth + (contentInset - indicatorInset) * 2f

            navItems.forEachIndexed { index, item ->
                val selected = currentRoute == item.route
                val indicatorProgress by animateFloatAsState(
                    targetValue = if (selected) 1f else 0f,
                    animationSpec = tween(
                        durationMillis = if (selected) 220 else 160,
                        easing = if (selected) {
                            LinearOutSlowInEasing
                        } else {
                            FastOutLinearInEasing
                        }
                    ),
                    label = "${item.route} bottom navigation indicator"
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = itemWidth * index.toFloat() + indicatorInset)
                        .width(selectionWidth)
                        .height(indicatorHeight)
                        .graphicsLayer {
                            transformOrigin = TransformOrigin.Center
                            scaleX = indicatorProgress
                            scaleY = indicatorProgress
                        }
                        .then(
                            if (liquidGlassEnabled && liquidBackdrop != null) {
                                Modifier.liquidGlass(
                                    enabled = true,
                                    backdrop = liquidBackdrop,
                                    shape = indicatorShape,
                                    surfaceColor = selectedIndicatorColor.copy(alpha = 0.48f),
                                    blurRadius = 6.dp * liquidGlassBlur,
                                    lensHeight = 6.dp,
                                    lensAmount = 10.dp
                                )
                            } else {
                                Modifier
                                    .clip(indicatorShape)
                                    .background(selectedIndicatorColor)
                            }
                        )
                )
            }

            CompositionLocalProvider(LocalContentColor provides navigationContentColor) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = contentInset),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    navItems.forEach { item ->
                        val selected = currentRoute == item.route
                        val interactionSource = remember(item.route) { MutableInteractionSource() }
                        val interactionModifier = if (item.route == "mine") {
                            Modifier.combinedClickable(
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onNavigate(item.route) },
                                onLongClick = onShowAccountMenu,
                                onLongClickLabel = "打开账号菜单"
                            )
                        } else {
                            Modifier.selectable(
                                selected = selected,
                                interactionSource = interactionSource,
                                indication = null,
                                onClick = { onNavigate(item.route) },
                                role = Role.Tab
                            )
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .then(interactionModifier),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                HomeNavigationIcon(
                                    item = item,
                                    selected = selected,
                                    badges = badges
                                )
                                Spacer(modifier = Modifier.height(1.dp))
                                HomeNavigationText(item, compact = true)
                            }
                            if (item.route == "mine") {
                                AccountQuickSwitchMenu(
                                    expanded = showAccountMenu,
                                    accounts = accounts,
                                    currentAccountId = currentAccountId,
                                    onDismissRequest = onDismissAccountMenu
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


private fun AnimatedContentTransitionScope<NavBackStackEntry>.tabSlideDirection(
    navItems: List<HomeNavItem>
):
        AnimatedContentTransitionScope.SlideDirection {
    val initialIndex = navItems.indexOfFirst { it.route == initialState.destination.route }
    val targetIndex = navItems.indexOfFirst { it.route == targetState.destination.route }
    return if (targetIndex > initialIndex) {
        AnimatedContentTransitionScope.SlideDirection.Left
    } else {
        AnimatedContentTransitionScope.SlideDirection.Right
    }
}

data class PendingOpenConversation(
    val chatId: String,
    val chatType: Int,
    val chatName: String,
    val chatAvatar: String,
    val requestId: Long = System.nanoTime()
)

class MainActivity : ComponentActivity() {

    private var pendingOpenConversation by mutableStateOf<PendingOpenConversation?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        readOpenConversationIntent(intent)

        val accountStorage = AccountStorage.getInstance(this)
        val settingsStorage = SettingsStorage(this)

        lifecycleScope.launch {
            val app = application as? MyApplication
            app?.awaitStartup()
            app?.checkAppLock(this@MainActivity)
            if (!settingsStorage.isOnboardingCompleted()) {
                OnboardingActivity.start(this@MainActivity)
                finish()
                return@launch
            }

            val account = accountStorage.getCurrentUserInfo()
            if (account == null || account.token.isEmpty()) {
                LoginActivity.start(this@MainActivity)
                finish()
                return@launch
            }

            LocalCache.setActiveAccount(account.id)

            setContent {
                MurexideTheme {
                    Surface(modifier = Modifier.fillMaxSize()) {
                        MainScreen(
                            account = account,
                            pendingOpenConversation = pendingOpenConversation,
                            onConsumePendingOpenConversation = { pendingOpenConversation = null }
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readOpenConversationIntent(intent)
    }

    private fun readOpenConversationIntent(intent: Intent?) {
        val chatId = intent?.getStringExtra(EXTRA_OPEN_CHAT_ID)?.takeIf { it.isNotBlank() } ?: return
        val chatType = intent.getIntExtra(EXTRA_OPEN_CHAT_TYPE, 1)
        val chatName = intent.getStringExtra(EXTRA_OPEN_CHAT_NAME).orEmpty()
        val chatAvatar = intent.getStringExtra(EXTRA_OPEN_CHAT_AVATAR).orEmpty()
        pendingOpenConversation = PendingOpenConversation(
            chatId = chatId,
            chatType = chatType,
            chatName = chatName,
            chatAvatar = chatAvatar
        )
        intent.removeExtra(EXTRA_OPEN_CHAT_ID)
        intent.removeExtra(EXTRA_OPEN_CHAT_TYPE)
        intent.removeExtra(EXTRA_OPEN_CHAT_NAME)
        intent.removeExtra(EXTRA_OPEN_CHAT_AVATAR)
    }

    companion object {
        private const val EXTRA_OPEN_CHAT_ID = "open_chat_id"
        private const val EXTRA_OPEN_CHAT_TYPE = "open_chat_type"
        private const val EXTRA_OPEN_CHAT_NAME = "open_chat_name"
        private const val EXTRA_OPEN_CHAT_AVATAR = "open_chat_avatar"

        fun openConversationInBigScreen(
            context: Context,
            chatId: String,
            chatType: Int,
            chatName: String,
            chatAvatar: String
        ) {
            val intent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_OPEN_CHAT_ID, chatId)
                putExtra(EXTRA_OPEN_CHAT_TYPE, chatType)
                putExtra(EXTRA_OPEN_CHAT_NAME, chatName)
                putExtra(EXTRA_OPEN_CHAT_AVATAR, chatAvatar)
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )
            }
            context.startActivity(intent)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(
    account: UserAccount,
    pendingOpenConversation: PendingOpenConversation? = null,
    onConsumePendingOpenConversation: () -> Unit = {}
) {
    val themeColor by UiState.themeColor
    val token = account.token
    val navController = rememberNavController()
    val hazeState = remember { HazeState() }
    val liquidGlassEnabled = LocalLiquidGlassEnabled.current
    val liquidBackdrop = if (liquidGlassEnabled) rememberLayerBackdrop() else null
    val context = LocalContext.current

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route

    val settingsStorage = remember { SettingsStorage(context) }
    val bigScreenEnabled by settingsStorage.bigScreenFlow.collectAsStateWithLifecycle(initialValue = true)
    val floatBottomBarEnabled by settingsStorage.isFloatBottomBarEnabledFlow.collectAsStateWithLifecycle(initialValue = true)
    val enabledBottomBarRoutes by settingsStorage.homeBottomBarItemsFlow.collectAsStateWithLifecycle(
        initialValue = defaultHomeNavRoutes
    )
    val navItems = remember(enabledBottomBarRoutes) {
        homeNavItems.filter { item ->
            item.required || item.route in enabledBottomBarRoutes
        }
    }

    val configuration = LocalConfiguration.current
    val isBigScreen = configuration.screenWidthDp >= 600

    var currentConversation by remember { mutableStateOf<ConversationItem?>(null) }
    val excludedConversation = currentConversation?.takeIf { isBigScreen && bigScreenEnabled }
    val unreadCount by remember(account.id, excludedConversation?.chatId, excludedConversation?.chatType) {
        LocalCache.observeUnreadTotal(account.id, excludedConversation?.chatId, excludedConversation?.chatType)
    }.collectAsStateWithLifecycle(initialValue = 0)

    val contactViewModel = viewModel<ContactViewModel>(key = "contacts:${account.id}") {
        ContactViewModel(token)
    }
    val contactState by contactViewModel.uiState.collectAsStateWithLifecycle()
    val badges = HomeBadges(unreadCount, contactState.pendingRequestCount)
    var isContactNewMessagesVisible by remember { mutableStateOf(false) }

    var showAccountMenu by remember { mutableStateOf(false) }
    val accountStorage = remember(context.applicationContext) {
        AccountStorage.getInstance(context.applicationContext)
    }
    val loggedInAccounts by accountStorage.userAccountsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var pendingUpdate by remember { mutableStateOf<UpdateInfo?>(null) }

    LaunchedEffect(Unit) {
        if (!settingsStorage.getAutoUpdateCheck()) return@LaunchedEffect
        val info = checkForUpdateWithDetails(
            context = context,
            includeBuilds = settingsStorage.getUpdateChannel() != "stable"
        )
        if (info.shouldUpdate) pendingUpdate = info
    }

    pendingUpdate?.let { update ->
        AlertDialog(
            onDismissRequest = { pendingUpdate = null },
            icon = {
                Icon(
                    imageVector = AppIcons.Update,
                    contentDescription = null
                )
            },
            title = { Text("发现新版本") },
            text = { Text("新版本：${update.version}") },
            confirmButton = {
                TextButton(onClick = {
                    pendingUpdate = null
                    context.startActivity(
                        Intent(context, SettingsActivity::class.java)
                            .putExtra("page", 4)
                            .putExtra("highlight_id", "update_status")
                    )
                }) {
                    Text("前往更新")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingUpdate = null }) {
                    Text("稍后")
                }
            }
        )
    }

    val navigateTo: (String) -> Unit = { route ->
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    LaunchedEffect(enabledBottomBarRoutes) {
        val route = navController.currentDestination?.route ?: return@LaunchedEffect
        if (navItems.none { it.route == route }) {
            navigateTo("conversations")
        }
    }

    LaunchedEffect(pendingOpenConversation, isBigScreen, bigScreenEnabled) {
        val target = pendingOpenConversation ?: return@LaunchedEffect
        val resolved = LocalCache.getCachedConversation(
            accountId = account.id,
            chatId = target.chatId,
            chatType = target.chatType
        ) ?: ConversationItem(
            chatId = target.chatId,
            chatType = target.chatType,
            name = target.chatName,
            chatContent = "",
            timestampMs = System.currentTimeMillis(),
            avatarUrl = target.chatAvatar
        )
        val activeRoute = navController.currentDestination?.route
        if (activeRoute != null && activeRoute != "conversations") {
            navigateTo("conversations")
        }
        if (isBigScreen && bigScreenEnabled) {
            currentConversation = resolved
        } else {
            ChatActivity.start(
                context = context,
                chatId = resolved.chatId,
                chatType = resolved.chatType,
                chatName = resolved.displayName,
                chatAvatar = resolved.avatarUrl,
                initialUnreadCount = resolved.unreadMessage
            )
        }
        onConsumePendingOpenConversation()
    }

    val useWideNavigationRail = bigScreenEnabled && isBigScreen

    NavigationSuiteScaffold(
        layoutType = if (useWideNavigationRail || floatBottomBarEnabled) {
            NavigationSuiteType.None
        } else {
            NavigationSuiteType.NavigationBar
        },
        navigationSuiteColors = if (themeColor == "WHITE") {
            NavigationSuiteDefaults.colors(
                navigationBarContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                navigationRailContainerColor = MaterialTheme.colorScheme.surfaceContainer
            )
        } else {
            NavigationSuiteDefaults.colors()
        },
        navigationSuiteItems = {
            if (!useWideNavigationRail && !floatBottomBarEnabled) {
                navItems.forEach { item ->
                    val selected = currentRoute == item.route
                    item(
                        icon = {
                            when (item.route) {
                                "mine" -> {
                                    Box(
                                        modifier = Modifier.combinedClickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                            onClick = { navigateTo(item.route) },
                                            onLongClick = { showAccountMenu = true }
                                        )
                                    ) {
                                        AnimatedNavigationSymbol(
                                            outlineIcon = item.outlineIcon,
                                            filledIcon = item.filledIcon,
                                            selected = selected,
                                            contentDescription = item.title
                                        )
                                        AccountQuickSwitchMenu(
                                            expanded = showAccountMenu,
                                            accounts = loggedInAccounts,
                                            currentAccountId = account.id,
                                            onDismissRequest = { showAccountMenu = false }
                                        )
                                    }
                                }

                                "conversations", "contacts" -> {
                                    BadgedBox(badge = { UnreadCountBadge(badges.countFor(item.route)) }) {
                                        AnimatedNavigationSymbol(
                                            outlineIcon = item.outlineIcon,
                                            filledIcon = item.filledIcon,
                                            selected = selected,
                                            contentDescription = item.title
                                        )
                                    }
                                }

                                else -> {
                                    AnimatedNavigationSymbol(
                                        outlineIcon = item.outlineIcon,
                                        filledIcon = item.filledIcon,
                                        selected = selected,
                                        contentDescription = item.title
                                    )
                                }
                            }
                        },
                        label = { HomeNavigationText(item) },
                        selected = selected,
                        onClick = { navigateTo(item.route) }
                    )
                }
            }
        }
    ) {
        Scaffold(
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0),
            bottomBar = {
                if (!useWideNavigationRail && floatBottomBarEnabled) {
                    if (liquidGlassEnabled && liquidBackdrop != null) {
                        LiquidBottomTabs(
                            selectedTabIndex = navItems.indexOfFirst { it.route == currentRoute }
                                .coerceAtLeast(0),
                            onTabSelected = { index -> navigateTo(navItems[index].route) },
                            backdrop = liquidBackdrop,
                            tabsCount = navItems.size,
                            modifier = Modifier
                                .fillMaxWidth()
                                .navigationBarsPadding()
                                .padding(start = 20.dp, top = 8.dp, end = 20.dp, bottom = 10.dp),
                            onTabLongClick = { index ->
                                if (navItems[index].route == "mine") showAccountMenu = true
                            },
                            onTabLongClickLabel = { index ->
                                if (navItems[index].route == "mine") "打开账号菜单" else null
                            },
                        ) { index, selected, overlayPass ->
                            val item = navItems[index]
                            if (item.route == "mine") {
                                Box(
                                    modifier = Modifier.fillMaxSize(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(
                                            2.dp,
                                            Alignment.CenterVertically
                                        )
                                    ) {
                                        HomeNavigationIcon(
                                            item = item,
                                            selected = selected,
                                            badges = badges
                                        )
                                        HomeNavigationText(item, compact = true)
                                    }
                                    if (!overlayPass) {
                                        AccountQuickSwitchMenu(
                                            expanded = showAccountMenu,
                                            accounts = loggedInAccounts,
                                            currentAccountId = account.id,
                                            onDismissRequest = { showAccountMenu = false }
                                        )
                                    }
                                }
                            } else {
                                HomeNavigationIcon(
                                    item = item,
                                    selected = selected,
                                    badges = badges
                                )
                                HomeNavigationText(item, compact = true)
                            }
                        }
                    } else {
                        TelegramFloatingNavigationBar(
                            currentRoute = currentRoute,
                            navItems = navItems,
                            badges = badges,
                            showAccountMenu = showAccountMenu,
                            accounts = loggedInAccounts,
                            currentAccountId = account.id,
                            selectedIndicatorColor = if (themeColor == "WHITE") {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.secondaryContainer
                            },
                            hazeState = hazeState,
                            liquidBackdrop = liquidBackdrop,
                            onNavigate = navigateTo,
                            onShowAccountMenu = { showAccountMenu = true },
                            onDismissAccountMenu = { showAccountMenu = false },
                        )
                    }
                }
            }
        ) { innerPadding ->
            val pagePadding = if (useWideNavigationRail) PaddingValues(0.dp) else innerPadding
            Row(
                Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(innerPadding)
            ) {
                if (useWideNavigationRail) {
                    HomeWideNavigationRail(
                        currentRoute = currentRoute,
                        navItems = navItems,
                        badges = badges,
                        account = account,
                        accounts = loggedInAccounts,
                        showAccountMenu = showAccountMenu,
                        onNavigate = navigateTo,
                        onShowAccountMenu = { showAccountMenu = true },
                        onDismissAccountMenu = { showAccountMenu = false }
                    )
                }
                NavHost(
                    navController = navController,
                    startDestination = "conversations",
                    modifier = Modifier
                        .then(
                            if (useWideNavigationRail) {
                                Modifier
                                    .weight(1f)
                                    .consumeWindowInsets(
                                        WindowInsets.safeDrawing.only(WindowInsetsSides.Start)
                                    )
                                    .windowInsetsPadding(
                                        WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)
                                    )
                            } else {
                                Modifier.fillMaxSize()
                            }
                        )
                        .clipToBounds()
                        .materialSource(hazeState)
                        .then(
                            if (liquidBackdrop != null) {
                                Modifier.layerBackdrop(liquidBackdrop)
                            } else {
                                Modifier
                            }
                        ),
                    enterTransition = {
                        slideIntoContainer(
                            towards = tabSlideDirection(navItems),
                            animationSpec = tween(TAB_TRANSITION_DURATION_MILLIS)
                        )
                    },
                    exitTransition = {
                        slideOutOfContainer(
                            towards = tabSlideDirection(navItems),
                            animationSpec = tween(TAB_TRANSITION_DURATION_MILLIS)
                        )
                    },
                    popEnterTransition = {
                        slideIntoContainer(
                            towards = tabSlideDirection(navItems),
                            animationSpec = tween(TAB_TRANSITION_DURATION_MILLIS)
                        )
                    },
                    popExitTransition = {
                        slideOutOfContainer(
                            towards = tabSlideDirection(navItems),
                            animationSpec = tween(TAB_TRANSITION_DURATION_MILLIS)
                        )
                    }
                ) {
                    composable("conversations") {
                        Row(modifier = Modifier.fillMaxSize()) {
                            ConversationListScreen(
                                modifier = Modifier
                                    .weight(if (isBigScreen && bigScreenEnabled) 0.4f else 1f)
                                    .fillMaxHeight(),
                                token = token,
                                accountId = account.id,
                                innerPadding = pagePadding,
                                bigScreenMode = isBigScreen && bigScreenEnabled,
                                currentConversation = if (isBigScreen && bigScreenEnabled) currentConversation else null,
                                onConversationClick = { conversation ->
                                    if (isBigScreen && bigScreenEnabled) {
                                        currentConversation = conversation
                                    } else {
                                        ChatActivity.start(
                                            context = context,
                                            chatId = conversation.chatId,
                                            chatType = conversation.chatType,
                                            chatName = conversation.displayName,
                                            chatAvatar = conversation.avatarUrl,
                                            initialUnreadCount = conversation.unreadMessage
                                        )
                                    }
                                },
                                onCreateClick = { kind -> CreationActivity.start(context, kind) }
                            )

                            if (isBigScreen && bigScreenEnabled) {
                                VerticalDivider()
                                if (currentConversation != null) {
                                    BackHandler {
                                        currentConversation = null
                                    }
                                    key(currentConversation!!.chatId) {
                                        ChatScreen(
                                            modifier = Modifier
                                                .weight(0.6f)
                                                .fillMaxHeight(),
                                            chatAvatar = currentConversation!!.avatarUrl,
                                            chatName = currentConversation!!.name,
                                            chatType = currentConversation!!.chatType,
                                            chatId = currentConversation!!.chatId,
                                            onBackClick = { currentConversation = null },
                                            onOpenConversation = { target ->
                                                currentConversation = target.toConversationItem()
                                            },
                                            bigScreenMode = true,
                                            backUnreadCount = unreadCount,
                                            viewModel = viewModel(
                                                key = "chat_" + currentConversation!!.chatId,
                                                factory = object : ViewModelProvider.Factory {
                                                    @Suppress("UNCHECKED_CAST")
                                                    override fun <T : ViewModel> create(modelClass: Class<T>): T {
                                                        return ChatViewModel(
                                                            token = token,
                                                            chatId = currentConversation!!.chatId,
                                                            chatType = currentConversation!!.chatType,
                                                            accountStorage = accountStorage,
                                                            settingsStorage = settingsStorage,
                                                            currentUserId = account.id,
                                                            currentUserName = account.username,
                                                            currentUserAvatar = account.avatar
                                                        ) as T
                                                    }
                                                }
                                            )
                                        )
                                    }
                                } else {
                                    Column(
                                        modifier = Modifier
                                            .weight(0.6f)
                                            .fillMaxHeight(),
                                        verticalArrangement = Arrangement.Center,
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.ChatBubble,
                                            contentDescription = null,
                                            modifier = Modifier
                                                .size(80.dp)
                                                .alpha(0.6f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    composable("contacts") {
                        ContactListScreen(
                            viewModel = contactViewModel,
                            innerPadding = pagePadding,
                            onNewMessagesVisibilityChanged = { isVisible ->
                                isContactNewMessagesVisible = isVisible
                            },
                            onContactClick = { contact ->
                                ChatActivity.start(
                                    context = context,
                                    chatId = contact.chatId,
                                    chatType = contact.chatType,
                                    chatName = contact.remark ?: contact.name,
                                    chatAvatar = contact.avatarUrl
                                )
                            }
                        )
                    }

                    composable("community") {
                        CommunityScreen(
                            token = token,
                            innerPadding = pagePadding,
                            bigScreenMode = isBigScreen && bigScreenEnabled
                        )
                    }

                    composable("discover") {
                        DiscoverScreen(
                            token = token,
                            innerPadding = pagePadding
                        )
                    }

                    composable("mine") {
                        MineScreen(
                            token = token,
                            innerPadding = pagePadding,
                            onSettingsClick = {
                                context.startActivity(Intent(context, SettingsActivity::class.java))
                            }
                        )
                    }
                }
            }
        }

    }
}
