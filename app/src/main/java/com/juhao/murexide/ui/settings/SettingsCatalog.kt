package com.juhao.murexide.ui.settings

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.juhao.murexide.ui.icons.AppIcons

@Immutable
data class SettingsItemSpec(
    val id: String,
    val page: Int,
    val group: String,
    val title: String,
    val icon: ImageVector
)

val SettingsPageTitles: Map<Int, String> = mapOf(
    1 to "外观设置",
    2 to "消息气泡设置",
    3 to "行为设置",
    4 to "更新",
    5 to "WebSocket 设置",
    6 to "截图设置",
    7 to "账号设置",
    8 to "高级材质",
    9 to "分块文件传输",
    10 to "开发者选项",
    11 to "应用字体",
    12 to "文本显示",
    13 to "语音转文字设置"
)

val AllSettingsIndex: List<SettingsItemSpec> = listOf(
    SettingsItemSpec("appearance_theme_mode", 1, "外观", "主题模式", AppIcons.WbSunny),
    SettingsItemSpec("appearance_oled", 1, "外观", "纯黑模式", AppIcons.Contrast),
    SettingsItemSpec("appearance_theme_color", 1, "外观", "主题颜色", AppIcons.Draw),
    SettingsItemSpec("appearance_advanced_materials", 1, "外观", "高级材质", AppIcons.Opacity),
    SettingsItemSpec("appearance_font", 11, "外观", "应用字体", AppIcons.TextFields),
    SettingsItemSpec("materials_enabled", 8, "高级材质", "启用高级材质", AppIcons.Opacity),
    SettingsItemSpec("materials_frosted", 8, "高级材质", "毛玻璃（模糊）", AppIcons.Opacity),
    SettingsItemSpec("materials_liquid", 8, "高级材质", "液态玻璃", AppIcons.Opacity),
    SettingsItemSpec("appearance_liquid_glass_blur", 8, "高级材质", "液态玻璃模糊", AppIcons.Opacity),
    SettingsItemSpec("materials_outline_stroke", 8, "高级材质", "描边样式：描边", AppIcons.Opacity),
    SettingsItemSpec("materials_outline_liquid", 8, "高级材质", "描边样式：液态玻璃", AppIcons.Opacity),
    SettingsItemSpec("materials_outline_none", 8, "高级材质", "描边样式：无", AppIcons.Opacity),
    SettingsItemSpec("appearance_background", 1, "外观", "显示会话背景", AppIcons.Image),
    SettingsItemSpec("appearance_background_opacity", 1, "外观", "背景不透明度", AppIcons.Image),
    SettingsItemSpec("appearance_background_blur", 1, "外观", "背景模糊度", AppIcons.Opacity),
    SettingsItemSpec("appearance_loading_indicator", 1, "外观", "加载圈样式", AppIcons.Refresh),
    SettingsItemSpec("appearance_square_avatar", 1, "外观", "圆角矩形头像", AppIcons.People),
    SettingsItemSpec("appearance_float_bar", 1, "外观", "主页悬浮底栏", AppIcons.BottomBar),
    SettingsItemSpec("appearance_float_top_bar", 1, "外观", "悬浮顶栏", AppIcons.ArrowUpward),
    SettingsItemSpec("appearance_merge_sticky", 1, "外观", "合并置顶会话", AppIcons.Keep),
    SettingsItemSpec("appearance_home_bottom_conversations", 1, "外观", "主页底栏：消息", AppIcons.ChatBubble),
    SettingsItemSpec("appearance_home_bottom_contacts", 1, "外观", "主页底栏：通讯录", AppIcons.Contacts),
    SettingsItemSpec("appearance_home_bottom_community", 1, "外观", "主页底栏：社区", AppIcons.Forum),
    SettingsItemSpec("appearance_home_bottom_discover", 1, "外观", "主页底栏：发现", AppIcons.Explore),
    SettingsItemSpec("appearance_home_bottom_mine", 1, "外观", "主页底栏：我的", AppIcons.Person),

    SettingsItemSpec("bubble_corner", 2, "气泡", "气泡圆角", AppIcons.RoundedCorner),
    SettingsItemSpec("bubble_opacity", 2, "气泡", "气泡不透明度", AppIcons.Opacity),
    SettingsItemSpec("bubble_avatar_theme", 2, "气泡", "跟随头像配色", AppIcons.Palette),
    SettingsItemSpec("bubble_my_avatar", 2, "气泡", "显示我的头像", AppIcons.Face),
    SettingsItemSpec("bubble_tags", 2, "气泡", "显示用户标签", AppIcons.Tag),

    SettingsItemSpec("split_enabled", 9, "文件传输", "分块文件上传", AppIcons.FolderZip),
    SettingsItemSpec("split_threshold", 9, "文件传输", "自动分块阈值", AppIcons.FolderZip),
    SettingsItemSpec("split_protocol", 9, "文件传输", "分块上传协议", AppIcons.List),
    SettingsItemSpec("split_chunk", 9, "文件传输", "分块大小", AppIcons.FolderZip),

    SettingsItemSpec("action_notification", 3, "行为", "消息通知", AppIcons.Notifications),
    SettingsItemSpec("action_cache", 3, "行为", "本地缓存", AppIcons.SaveAlt),
    SettingsItemSpec("action_storage", 3, "行为", "存储权限", AppIcons.FolderZip),
    SettingsItemSpec("action_big_screen", 3, "行为", "大屏模式", AppIcons.LaptopChromebook),
    SettingsItemSpec("action_enter_send", 3, "行为", "按回车键发送", AppIcons.Keyboard),
    SettingsItemSpec("action_swipe_reply", 3, "行为", "左滑引用消息", AppIcons.FormatQuote),
    SettingsItemSpec("action_blocked_users", 3, "行为", "屏蔽用户", AppIcons.Person),
    SettingsItemSpec("action_app_lock", 3, "行为", "应用锁", AppIcons.Lock),
    SettingsItemSpec("action_lock_background", 3, "行为", "切到后台后重新锁定", AppIcons.Lock),
    SettingsItemSpec("action_change_pin", 3, "行为", "修改应用锁密码", AppIcons.Edit),
    SettingsItemSpec("action_text_display", 3, "行为", "文本显示", AppIcons.Code),
    SettingsItemSpec("action_stt_api", 3, "行为", "语音转文字设置", AppIcons.GraphicEq),
    SettingsItemSpec("action_screenshot", 3, "行为", "截图设置", AppIcons.Screenshot),

    SettingsItemSpec("stt_api_enable", 13, "语音转文字", "启用自定义语音转文字 API", AppIcons.GraphicEq),
    SettingsItemSpec("stt_api_presets", 13, "语音转文字", "语音转文字服务预设", AppIcons.Tune),
    SettingsItemSpec("stt_api_url", 13, "语音转文字", "语音转文字 API 接口地址", AppIcons.Link),
    SettingsItemSpec("stt_api_key", 13, "语音转文字", "语音转文字 API Key", AppIcons.Key),
    SettingsItemSpec("stt_api_model", 13, "语音转文字", "语音转文字模型名称", AppIcons.SmartToy),
    SettingsItemSpec("stt_api_language", 13, "语音转文字", "语音转文字识别语言", AppIcons.TextFields),
    SettingsItemSpec("stt_api_prompt", 13, "语音转文字", "语音转文字提示词与热词", AppIcons.Edit),

    SettingsItemSpec("text_display_code_highlight", 12, "文本显示", "开启代码高亮", AppIcons.Code),
    SettingsItemSpec("text_display_line_numbers", 12, "文本显示", "显示代码块行号", AppIcons.List),
    SettingsItemSpec("text_display_download_button", 12, "文本显示", "显示代码块下载按钮", AppIcons.Download),
    SettingsItemSpec("text_display_collapsible", 12, "文本显示", "支持折叠代码块", AppIcons.ExpandLess),
    SettingsItemSpec("text_display_auto_collapse", 12, "文本显示", "长代码块自动折叠", AppIcons.ExpandMore),

    SettingsItemSpec("update_channel", 4, "更新", "更新频道", AppIcons.List),
    SettingsItemSpec("update_auto_check", 4, "更新", "自动检查更新", AppIcons.Refresh),
    SettingsItemSpec("update_qq", 4, "更新", "前往交流群更新", AppIcons.Download),

    SettingsItemSpec("ws_enable", 5, "WebSocket", "启用 WebSocket", AppIcons.Link),
    SettingsItemSpec("ws_battery", 5, "WebSocket", "忽略电池优化", AppIcons.BatteryPlus),
    SettingsItemSpec("ws_reconnect", 5, "WebSocket", "重启连接", AppIcons.Refresh),

    SettingsItemSpec("account_switch", 7, "账号", "切换账号", AppIcons.People),
    SettingsItemSpec("account_password", 7, "账号", "修改密码", AppIcons.Lock),
    SettingsItemSpec("account_email", 7, "账号", "修改邮箱", AppIcons.Edit),
    SettingsItemSpec("account_phone", 7, "账号", "修改手机号", AppIcons.Edit),
    SettingsItemSpec("account_bind_email", 7, "账号", "绑定邮箱", AppIcons.Edit),
    SettingsItemSpec("account_devices", 7, "账号", "在线设备", AppIcons.LaptopChromebook),
    SettingsItemSpec("account_token", 7, "账号", "提取账号 Token", AppIcons.Key),
    SettingsItemSpec("account_logout", 7, "账号", "退出登录", AppIcons.Logout),

    SettingsItemSpec("screenshot_sender", 6, "截图", "隐藏发送者信息", AppIcons.Person),
    SettingsItemSpec("screenshot_my_info", 6, "截图", "信息发送方匿名化", AppIcons.PersonOutline),
    SettingsItemSpec("screenshot_session", 6, "截图", "隐藏会话信息", AppIcons.ChatBubble),
    SettingsItemSpec("screenshot_images", 6, "截图", "隐藏图片及表情包", AppIcons.Image),
    SettingsItemSpec("screenshot_background", 6, "截图", "截图背景", AppIcons.Image),
    SettingsItemSpec("screenshot_background_image", 6, "截图", "选择背景图片", AppIcons.Image),
    SettingsItemSpec("screenshot_background_preview", 6, "截图", "背景预览", AppIcons.Image),
    SettingsItemSpec("screenshot_background_limit", 6, "截图", "消息超过 10 条时关闭背景", AppIcons.Image)
)
