package com.juhao.murexide.ui.navigation

import androidx.compose.ui.graphics.vector.ImageVector
import com.juhao.murexide.ui.icons.AppFilledIcons
import com.juhao.murexide.ui.icons.AppIcons

data class HomeNavItem(
    val route: String,
    val title: String,
    val outlineIcon: ImageVector,
    val filledIcon: ImageVector,
    val required: Boolean = false
)

val homeNavItems = listOf(
    HomeNavItem("conversations", "消息", AppIcons.ChatBubble, AppFilledIcons.ChatBubble, required = true),
    HomeNavItem("contacts", "通讯录", AppIcons.Contacts, AppFilledIcons.Contacts),
    HomeNavItem("community", "社区", AppIcons.Forum, AppFilledIcons.Forum),
    HomeNavItem("discover", "发现", AppIcons.Explore, AppFilledIcons.Explore),
    HomeNavItem("mine", "我的", AppIcons.Person, AppFilledIcons.Person, required = true)
)

val defaultHomeNavRoutes: Set<String> = homeNavItems.map { it.route }.toSet()

val requiredHomeNavRoutes: Set<String> = homeNavItems.filter { it.required }.map { it.route }.toSet()

fun normalizeHomeNavRoutes(routes: Set<String>): Set<String> =
    routes.intersect(defaultHomeNavRoutes) + requiredHomeNavRoutes
