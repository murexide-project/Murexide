package com.juhao.murexide.ui.tips

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.juhao.murexide.ui.icons.AppIcons

@Immutable
data class Tip(
    val id: String,
    val title: String,
    val summary: String,
    val content: List<String>,
    val icon: ImageVector,
    val illustration: @Composable () -> Unit
)

internal val featuredTips = listOf(
    Tip(
        id = "avatar_quick_action",
        title = "长按头像快捷操作",
        summary = "群聊里长按头像，提及、管理或举报一步到位",
        content = listOf(
            "在群聊聊天页，长按任意一条消息旁的头像，就能打开快捷操作菜单。",
            "你可以查看对方资料、直接提及 TA；如果你是群主或管理员，还可以禁言成员、设置或取消管理员。",
            "对非机器人用户，还可以直接举报。"
        ),
        icon = AppIcons.Person,
        illustration = { AvatarQuickActionTipIllustration() }
    ),
    Tip(
        id = "send_format",
        title = "长按发送键选格式",
        summary = "长按并左右滑动，以文本、HTML 或 Markdown 发送",
        content = listOf(
            "长按发送按钮，会出现消息格式选择条。",
            "保持按住并左右滑动，可以选择 Markdown、HTML 或文本；滑到最左侧的取消即可放弃发送。",
            "松开手指后，消息会以你选中的格式发出。"
        ),
        icon = AppIcons.Send,
        illustration = { SendFormatTipIllustration() }
    )
)

internal val regularTips = listOf(
    Tip(
        id = "swipe_reply",
        title = "左滑引用消息",
        summary = "在聊天页左滑消息，快速引用回复",
        content = listOf(
            "在聊天页，左滑任意一条消息，就能快速引用它进行回复。",
            "如果不想用这个手势，可以在 设置 → 行为 → 左滑引用消息 里关闭。"
        ),
        icon = AppIcons.FormatQuote,
        illustration = { SwipeReplyTipIllustration() }
    ),
    Tip(
        id = "dynamic_color",
        title = "动态取色与主题",
        summary = "换一种颜色，整个界面跟着变",
        content = listOf(
            "在 设置 → 应用外观 → 主题颜色 里，可以选择一个喜欢的主题色。",
            "选择「动态取色」后，界面配色会跟随系统壁纸变化，让 Murexide 和你的手机风格保持一致。"
        ),
        icon = AppIcons.Palette,
        illustration = { DynamicColorTipIllustration() }
    ),
    Tip(
        id = "multi_account",
        title = "多账号快捷切换",
        summary = "长按底部导航的「我的」，快速切换账号",
        content = listOf(
            "在底部导航栏长按「我的」，可以打开已登录账号的快捷切换菜单。",
            "也可以在 设置 → 账号 里切换、添加或管理多个账号。"
        ),
        icon = AppIcons.SwitchAccount,
        illustration = { MultiAccountTipIllustration() }
    ),
    Tip(
        id = "app_lock",
        title = "应用锁保护隐私",
        summary = "开启后，切到后台再回来需要验证",
        content = listOf(
            "在 设置 → 行为 → 应用锁 里开启应用锁，并设置一个解锁密码。",
            "开启「切到后台后重新锁定」后，每次从后台回到应用都需要验证，避免别人翻看你的聊天记录。"
        ),
        icon = AppIcons.Lock,
        illustration = { AppLockTipIllustration() }
    ),
    Tip(
        id = "chunked_file",
        title = "大文件分块传输",
        summary = "大文件自动拆分上传，接收后还原",
        content = listOf(
            "在 设置 → 分块文件传输 里可以开启分块上传，并调整自动分块阈值、协议和分块大小。",
            "发送超过阈值的大文件时，会按分块拆分传输；接收方下载后会还原成完整文件。"
        ),
        icon = AppIcons.FolderZip,
        illustration = { ChunkedFileTipIllustration() }
    )
)
