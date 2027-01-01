package com.juhao.murexide.datastore

import android.content.Context
import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.juhao.murexide.ui.navigation.defaultHomeNavRoutes
import com.juhao.murexide.ui.navigation.normalizeHomeNavRoutes
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "app_preferences")

enum class AdvancedMaterialMode {
    FROSTED, LIQUID
}

enum class MaterialOutline {
    STROKE, LIQUID, NONE
}

enum class LoadingIndicatorStyle {
    CONTAINED, CIRCULAR, WAVY
}

enum class ScreenshotBackgroundMode {
    FOLLOW_CHAT, CUSTOM, NONE
}

internal data class StartupSettings(
    val customBaseUrl: String,
    val appLockEnabled: Boolean,
    val lockOnBackground: Boolean,
    val cacheEnabled: Boolean,
    val themeMode: String,
    val themeColor: String,
    val squareAvatar: Boolean,
    val blockedUserIds: Set<String>,
    val codeHighlightEnabled: Boolean,
    val codeShowLineNumbers: Boolean,
    val codeShowDownloadButton: Boolean,
    val codeCollapsibleEnabled: Boolean,
    val codeAutoCollapseLines: Int
)

class SettingsStorage(private val context: Context) {

    private val dataStore: DataStore<Preferences>
        get() = context.settingsDataStore

    companion object {
        private val THEME_MODE_KEY = stringPreferencesKey("theme_mode")
        private val THEME_COLOR_KEY = stringPreferencesKey("theme_color")
        private val CUSTOM_FONT_KEY = stringPreferencesKey("custom_font")
        private val LOADING_INDICATOR_STYLE_KEY = stringPreferencesKey("loading_indicator_style")
        private val NOTIFICATION_ENABLED_KEY = booleanPreferencesKey("notification_enabled")
        private val SQUARE_AVATAR_KEY = booleanPreferencesKey("square_avatar")
        private val BIG_SCREEN_KEY = booleanPreferencesKey("big_screen")
        private val UPDATE_CHANNEL_KEY = stringPreferencesKey("update_channel")
        private val AUTO_UPDATE_CHECK_KEY = booleanPreferencesKey("auto_update_check")
        private val FLOAT_BOTTOM_BAR_KEY = booleanPreferencesKey("float_bottom_bar")
        private val HOME_BOTTOM_BAR_ITEMS_KEY = stringSetPreferencesKey("home_bottom_bar_items")
        private val SHOW_STICKY_KEY = booleanPreferencesKey("show_sticky")
        private val MERGE_STICKY_KEY = booleanPreferencesKey("merge_sticky")
        private val MSG_SHOW_TAGS_KEY = booleanPreferencesKey("msg_show_tags")
        private val BUBBLE_CORNER_RADIUS_KEY = floatPreferencesKey("bubble_corner_radius")
        private val BUBBLE_OPACITY_KEY = floatPreferencesKey("bubble_opacity")
        private val BUBBLE_AVATAR_THEME_KEY = booleanPreferencesKey("bubble_avatar_theme")
        private val SHOW_BACKGROUND_KEY = booleanPreferencesKey("show_background")
        private val BACKGROUND_OPACITY_KEY = floatPreferencesKey("background_opacity")
        private val BACKGROUND_BLUR_KEY = floatPreferencesKey("background_blur")
        private val SHOW_MY_BUBBLE_AVATAR_KEY = booleanPreferencesKey("show_my_bubble_avatar")
        val advancedMaterialsEnabledByDefault = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        private val ADVANCED_MATERIALS_ENABLED_KEY = booleanPreferencesKey("advanced_materials_enabled")
        private val ADVANCED_MATERIAL_MODE_KEY = stringPreferencesKey("advanced_material_mode")
        private val MATERIAL_OUTLINE_KEY = stringPreferencesKey("material_outline")
        private val LIQUID_GLASS_ENABLED_KEY = booleanPreferencesKey("liquid_glass_enabled")
        private val LIQUID_GLASS_BLUR_KEY = floatPreferencesKey("liquid_glass_blur")
        private val SCREENSHOT_HIDE_SENDER_INFO_KEY = booleanPreferencesKey("screenshot_hide_sender_info")
        private val SCREENSHOT_HIDE_MY_INFO_KEY = booleanPreferencesKey("screenshot_hide_my_info")
        private val SCREENSHOT_HIDE_SESSION_INFO_KEY = booleanPreferencesKey("screenshot_hide_session_info")
        private val SCREENSHOT_HIDE_IMAGES_KEY = booleanPreferencesKey("screenshot_hide_images")
        private val SCREENSHOT_BACKGROUND_MODE_KEY = stringPreferencesKey("screenshot_background_mode")
        private val SCREENSHOT_BACKGROUND_IMAGE_KEY = stringPreferencesKey("screenshot_background_image")
        private val SCREENSHOT_DISABLE_BACKGROUND_OVER_LIMIT_KEY =
            booleanPreferencesKey("screenshot_disable_background_over_limit")
        private val CACHE_ENABLED_KEY = booleanPreferencesKey("cache_enabled")
        private val BASE_URL_KEY = stringPreferencesKey("custom_base_url")
        private val WS_ENABLED_KEY = booleanPreferencesKey("ws_enabled")
        private val APP_LOCK_ENABLED_KEY = booleanPreferencesKey("app_lock_enabled")
        private val APP_LOCK_PIN_HASH_KEY = stringPreferencesKey("app_lock_pin_hash")
        private val APP_LOCK_LOCK_ON_BACKGROUND_KEY = booleanPreferencesKey("app_lock_lock_on_background")
        private val ENTER_KEY_TO_SEND_KEY = booleanPreferencesKey("enter_key_to_send")
        private val BLOCKED_USER_IDS_KEY = stringSetPreferencesKey("blocked_user_ids")
        private val SWIPE_TO_REPLY_ENABLED_KEY = booleanPreferencesKey("swipe_to_reply_enabled")
        private val FLOATING_TOP_BAR_KEY = booleanPreferencesKey("floating_top_bar_key")
        private val ONBOARDING_COMPLETED_KEY = booleanPreferencesKey("onboarding_completed")
        private val CODE_HIGHLIGHT_ENABLED_KEY = booleanPreferencesKey("code_highlight_enabled")
        private val CODE_SHOW_LINE_NUMBERS_KEY = booleanPreferencesKey("code_show_line_numbers")
        private val CODE_SHOW_DOWNLOAD_BUTTON_KEY = booleanPreferencesKey("code_show_download_button")
        private val CODE_COLLAPSIBLE_ENABLED_KEY = booleanPreferencesKey("code_collapsible_enabled")
        private val CODE_AUTO_COLLAPSE_LINES_KEY = intPreferencesKey("code_auto_collapse_lines")
        private val STT_API_ENABLED_KEY = booleanPreferencesKey("stt_api_enabled")
        private val STT_API_URL_KEY = stringPreferencesKey("stt_api_url")
        private val STT_API_KEY_KEY = stringPreferencesKey("stt_api_key")
        private val STT_API_MODEL_KEY = stringPreferencesKey("stt_api_model")
        private val STT_API_LANGUAGE_KEY = stringPreferencesKey("stt_api_language")
        private val STT_API_PROMPT_KEY = stringPreferencesKey("stt_api_prompt")
        const val DEFAULT_STT_MODEL = "whisper-1"
    }

    internal suspend fun getStartupSettings(): StartupSettings {
        val preferences = dataStore.data.first()
        return StartupSettings(
            customBaseUrl = preferences[BASE_URL_KEY].orEmpty(),
            appLockEnabled = preferences[APP_LOCK_ENABLED_KEY] ?: false,
            lockOnBackground = preferences[APP_LOCK_LOCK_ON_BACKGROUND_KEY] ?: true,
            cacheEnabled = preferences[CACHE_ENABLED_KEY] ?: true,
            themeMode = preferences[THEME_MODE_KEY] ?: "system",
            themeColor = preferences[THEME_COLOR_KEY] ?: "DYNAMIC",
            squareAvatar = preferences[SQUARE_AVATAR_KEY] ?: false,
            blockedUserIds = preferences[BLOCKED_USER_IDS_KEY] ?: emptySet(),
            codeHighlightEnabled = preferences[CODE_HIGHLIGHT_ENABLED_KEY] ?: true,
            codeShowLineNumbers = preferences[CODE_SHOW_LINE_NUMBERS_KEY] ?: true,
            codeShowDownloadButton = preferences[CODE_SHOW_DOWNLOAD_BUTTON_KEY] ?: true,
            codeCollapsibleEnabled = preferences[CODE_COLLAPSIBLE_ENABLED_KEY] ?: true,
            codeAutoCollapseLines = (preferences[CODE_AUTO_COLLAPSE_LINES_KEY] ?: 0).coerceAtLeast(0)
        )
    }

    private fun <T> preferenceFlow(key: Preferences.Key<T>, default: T): Flow<T> =
        dataStore.data.map { it[key] ?: default }

    private suspend fun <T> getPreference(key: Preferences.Key<T>, default: T): T =
        dataStore.data.first()[key] ?: default

    private suspend fun <T> setPreference(key: Preferences.Key<T>, value: T) {
        dataStore.edit { it[key] = value }
    }

    val customBaseUrlFlow = preferenceFlow(BASE_URL_KEY, "")

    suspend fun setCustomBaseUrl(url: String) {
        dataStore.edit {
            if (url.isBlank()) it.remove(BASE_URL_KEY) else it[BASE_URL_KEY] = url
        }
    }

    suspend fun isOnboardingCompleted(): Boolean =
        getPreference(ONBOARDING_COMPLETED_KEY, false)

    suspend fun setOnboardingCompleted(completed: Boolean) =
        setPreference(ONBOARDING_COMPLETED_KEY, completed)

    val themeModeFlow = preferenceFlow(THEME_MODE_KEY, "system")
    suspend fun getThemeMode() = getPreference(THEME_MODE_KEY, "system")
    suspend fun setThemeMode(mode: String) = setPreference(THEME_MODE_KEY, mode)

    val themeColorFlow = preferenceFlow(THEME_COLOR_KEY, "DYNAMIC")
    suspend fun getThemeColor() = getPreference(THEME_COLOR_KEY, "DYNAMIC")
    suspend fun setThemeColor(mode: String) = setPreference(THEME_COLOR_KEY, mode)

    val customFontFlow = preferenceFlow(CUSTOM_FONT_KEY, "")
    suspend fun setCustomFont(fileName: String) {
        dataStore.edit {
            if (fileName.isBlank()) it.remove(CUSTOM_FONT_KEY)
            else it[CUSTOM_FONT_KEY] = fileName
        }
    }

    val loadingIndicatorStyleFlow: Flow<LoadingIndicatorStyle> = dataStore.data.map { preferences ->
        LoadingIndicatorStyle.entries.firstOrNull {
            it.name == preferences[LOADING_INDICATOR_STYLE_KEY]
        } ?: LoadingIndicatorStyle.CONTAINED
    }

    suspend fun setLoadingIndicatorStyle(style: LoadingIndicatorStyle) =
        setPreference(LOADING_INDICATOR_STYLE_KEY, style.name)

    val squareAvatarFlow = preferenceFlow(SQUARE_AVATAR_KEY, false)
    suspend fun getSquareAvatar() = getPreference(SQUARE_AVATAR_KEY, false)
    suspend fun setSquareAvatar(enabled: Boolean) = setPreference(SQUARE_AVATAR_KEY, enabled)

    val notificationEnabledFlow = preferenceFlow(NOTIFICATION_ENABLED_KEY, true)
    suspend fun getNotificationEnabled() = getPreference(NOTIFICATION_ENABLED_KEY, true)
    suspend fun setNotificationEnabled(enabled: Boolean) =
        setPreference(NOTIFICATION_ENABLED_KEY, enabled)

    val bigScreenFlow = preferenceFlow(BIG_SCREEN_KEY, true)
    suspend fun getBigScreen() = getPreference(BIG_SCREEN_KEY, true)
    suspend fun setBigScreen(enabled: Boolean) = setPreference(BIG_SCREEN_KEY, enabled)

    val updateChannelFlow = preferenceFlow(UPDATE_CHANNEL_KEY, "stable")
    suspend fun getUpdateChannel() = getPreference(UPDATE_CHANNEL_KEY, "stable")
    suspend fun setUpdateChannel(channel: String) = setPreference(UPDATE_CHANNEL_KEY, channel)

    val autoUpdateCheckFlow = preferenceFlow(AUTO_UPDATE_CHECK_KEY, false)
    suspend fun getAutoUpdateCheck() = getPreference(AUTO_UPDATE_CHECK_KEY, false)
    suspend fun setAutoUpdateCheck(enabled: Boolean) = setPreference(AUTO_UPDATE_CHECK_KEY, enabled)

    val showStickyFlow = preferenceFlow(SHOW_STICKY_KEY, true)
    suspend fun getShowSticky() = getPreference(SHOW_STICKY_KEY, true)
    suspend fun setShowSticky(value: Boolean) = setPreference(SHOW_STICKY_KEY, value)

    val mergeStickyFlow = preferenceFlow(MERGE_STICKY_KEY, false)
    suspend fun getMergeSticky() = getPreference(MERGE_STICKY_KEY, false)
    suspend fun setMergeSticky(value: Boolean) = setPreference(MERGE_STICKY_KEY, value)

    val isFloatBottomBarEnabledFlow = preferenceFlow(FLOAT_BOTTOM_BAR_KEY, true)
    suspend fun getFloatBottomBar() = getPreference(FLOAT_BOTTOM_BAR_KEY, true)
    suspend fun setFloatBottomBar(value: Boolean) = setPreference(FLOAT_BOTTOM_BAR_KEY, value)

    val homeBottomBarItemsFlow: Flow<Set<String>> =
        preferenceFlow(HOME_BOTTOM_BAR_ITEMS_KEY, defaultHomeNavRoutes)
            .map { normalizeHomeNavRoutes(it) }
            .distinctUntilChanged()
    suspend fun getHomeBottomBarItems(): Set<String> =
        normalizeHomeNavRoutes(getPreference(HOME_BOTTOM_BAR_ITEMS_KEY, defaultHomeNavRoutes))
    suspend fun setHomeBottomBarItems(routes: Set<String>) =
        setPreference(HOME_BOTTOM_BAR_ITEMS_KEY, normalizeHomeNavRoutes(routes))

    val floatingTopBarFlow = preferenceFlow(FLOATING_TOP_BAR_KEY, true)
    suspend fun getFloatingTopBar() = getPreference(FLOATING_TOP_BAR_KEY, true)
    suspend fun setFloatingTopBar(value: Boolean) = setPreference(FLOATING_TOP_BAR_KEY, value)

    val showMsgTagsFlow = preferenceFlow(MSG_SHOW_TAGS_KEY, true)
    suspend fun getShowMsgTags() = getPreference(MSG_SHOW_TAGS_KEY, true)
    suspend fun setShowMsgTags(enabled: Boolean) = setPreference(MSG_SHOW_TAGS_KEY, enabled)

    val bubbleCornerRadiusFlow = preferenceFlow(BUBBLE_CORNER_RADIUS_KEY, 18f)
    suspend fun getBubbleCornerRadius() = getPreference(BUBBLE_CORNER_RADIUS_KEY, 18f)
    suspend fun setBubbleCornerRadius(radius: Float) =
        setPreference(BUBBLE_CORNER_RADIUS_KEY, radius)

    val bubbleOpacityFlow = preferenceFlow(BUBBLE_OPACITY_KEY, 0.9f)
    suspend fun getBubbleOpacity() = getPreference(BUBBLE_OPACITY_KEY, 0.9f)
    suspend fun setBubbleOpacity(opacity: Float) = setPreference(BUBBLE_OPACITY_KEY, opacity)

    val bubbleAvatarThemeFlow = preferenceFlow(BUBBLE_AVATAR_THEME_KEY, true)
    suspend fun setBubbleAvatarTheme(enabled: Boolean) = setPreference(BUBBLE_AVATAR_THEME_KEY, enabled)

    val showBackgroundFlow = preferenceFlow(SHOW_BACKGROUND_KEY, true)
    suspend fun getShowBackground() = getPreference(SHOW_BACKGROUND_KEY, true)
    suspend fun setShowBackground(value: Boolean) = setPreference(SHOW_BACKGROUND_KEY, value)

    val backgroundOpacityFlow = preferenceFlow(BACKGROUND_OPACITY_KEY, 0.4f)
    suspend fun getBackgroundOpacity() = getPreference(BACKGROUND_OPACITY_KEY, 0.4f)
    suspend fun setBackgroundOpacity(opacity: Float) =
        setPreference(BACKGROUND_OPACITY_KEY, opacity)

    val backgroundBlurFlow: Flow<Float> = dataStore.data.map { preferences ->
        preferences[BACKGROUND_BLUR_KEY]?.takeIf { it.isFinite() }?.coerceIn(0f, 40f) ?: 0f
    }
    suspend fun getBackgroundBlur() = backgroundBlurFlow.first()
    suspend fun setBackgroundBlur(radius: Float) =
        setPreference(BACKGROUND_BLUR_KEY, radius.takeIf { it.isFinite() }?.coerceIn(0f, 40f) ?: 0f)

    val showMyBubbleAvatarFlow = preferenceFlow(SHOW_MY_BUBBLE_AVATAR_KEY, true)
    suspend fun getShowMyBubbleAvatar() = getPreference(SHOW_MY_BUBBLE_AVATAR_KEY, true)
    suspend fun setShowMyBubbleAvatar(show: Boolean) =
        setPreference(SHOW_MY_BUBBLE_AVATAR_KEY, show)

    val advancedMaterialsEnabledFlow = preferenceFlow(
        ADVANCED_MATERIALS_ENABLED_KEY,
        advancedMaterialsEnabledByDefault
    )

    suspend fun setAdvancedMaterialsEnabled(enabled: Boolean) =
        setPreference(ADVANCED_MATERIALS_ENABLED_KEY, enabled)

    private fun resolveMaterialMode(preferences: Preferences): AdvancedMaterialMode =
        AdvancedMaterialMode.entries.firstOrNull { it.name == preferences[ADVANCED_MATERIAL_MODE_KEY] }
            ?: if (preferences[LIQUID_GLASS_ENABLED_KEY]
                ?: (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            ) {
                AdvancedMaterialMode.LIQUID
            } else {
                AdvancedMaterialMode.FROSTED
            }

    val advancedMaterialModeFlow: Flow<AdvancedMaterialMode> = dataStore.data.map(::resolveMaterialMode)

    val materialOutlineFlow: Flow<MaterialOutline> = dataStore.data.map { preferences ->
        MaterialOutline.entries.firstOrNull { it.name == preferences[MATERIAL_OUTLINE_KEY] }
            ?: if (resolveMaterialMode(preferences) == AdvancedMaterialMode.LIQUID) {
                MaterialOutline.LIQUID
            } else {
                MaterialOutline.STROKE
            }
    }

    suspend fun setMaterialOutline(outline: MaterialOutline) =
        setPreference(MATERIAL_OUTLINE_KEY, outline.name)

    suspend fun setAdvancedMaterialMode(mode: AdvancedMaterialMode) =
        setPreference(ADVANCED_MATERIAL_MODE_KEY, mode.name)

    val liquidGlassBlurFlow: Flow<Float> = dataStore.data.map { preferences ->
        preferences[LIQUID_GLASS_BLUR_KEY]?.coerceIn(0f, 4f) ?: 3f
    }

    suspend fun getLiquidGlassBlur() = liquidGlassBlurFlow.first()
    suspend fun setLiquidGlassBlur(value: Float) =
        setPreference(LIQUID_GLASS_BLUR_KEY, value.coerceIn(0f, 4f))

    val screenshotHideSenderInfoFlow = preferenceFlow(SCREENSHOT_HIDE_SENDER_INFO_KEY, false)
    suspend fun getScreenshotHideSenderInfo() = getPreference(SCREENSHOT_HIDE_SENDER_INFO_KEY, false)
    suspend fun setScreenshotHideSenderInfo(enabled: Boolean) =
        setPreference(SCREENSHOT_HIDE_SENDER_INFO_KEY, enabled)

    val screenshotHideMyInfoFlow = preferenceFlow(SCREENSHOT_HIDE_MY_INFO_KEY, false)
    suspend fun getScreenshotHideMyInfo() = getPreference(SCREENSHOT_HIDE_MY_INFO_KEY, false)
    suspend fun setScreenshotHideMyInfo(enabled: Boolean) =
        setPreference(SCREENSHOT_HIDE_MY_INFO_KEY, enabled)

    val screenshotHideSessionInfoFlow = preferenceFlow(SCREENSHOT_HIDE_SESSION_INFO_KEY, false)
    suspend fun getScreenshotHideSessionInfo() =
        getPreference(SCREENSHOT_HIDE_SESSION_INFO_KEY, false)

    suspend fun setScreenshotHideSessionInfo(enabled: Boolean) =
        setPreference(SCREENSHOT_HIDE_SESSION_INFO_KEY, enabled)

    val screenshotHideImagesFlow = preferenceFlow(SCREENSHOT_HIDE_IMAGES_KEY, false)
    suspend fun getScreenshotHideImages() = getPreference(SCREENSHOT_HIDE_IMAGES_KEY, false)
    suspend fun setScreenshotHideImages(enabled: Boolean) =
        setPreference(SCREENSHOT_HIDE_IMAGES_KEY, enabled)

    val screenshotBackgroundModeFlow: Flow<ScreenshotBackgroundMode> = dataStore.data.map { preferences ->
        ScreenshotBackgroundMode.entries.firstOrNull {
            it.name == preferences[SCREENSHOT_BACKGROUND_MODE_KEY]
        } ?: ScreenshotBackgroundMode.FOLLOW_CHAT
    }
    suspend fun getScreenshotBackgroundMode() = screenshotBackgroundModeFlow.first()
    suspend fun setScreenshotBackgroundMode(mode: ScreenshotBackgroundMode) =
        setPreference(SCREENSHOT_BACKGROUND_MODE_KEY, mode.name)

    val screenshotBackgroundImageFlow = preferenceFlow(SCREENSHOT_BACKGROUND_IMAGE_KEY, "")
    suspend fun getScreenshotBackgroundImage() =
        getPreference(SCREENSHOT_BACKGROUND_IMAGE_KEY, "")
    suspend fun setScreenshotBackgroundImage(path: String) {
        dataStore.edit {
            if (path.isBlank()) it.remove(SCREENSHOT_BACKGROUND_IMAGE_KEY)
            else it[SCREENSHOT_BACKGROUND_IMAGE_KEY] = path
        }
    }

    val screenshotDisableBackgroundOverLimitFlow =
        preferenceFlow(SCREENSHOT_DISABLE_BACKGROUND_OVER_LIMIT_KEY, true)
    suspend fun getScreenshotDisableBackgroundOverLimit() =
        getPreference(SCREENSHOT_DISABLE_BACKGROUND_OVER_LIMIT_KEY, true)
    suspend fun setScreenshotDisableBackgroundOverLimit(enabled: Boolean) =
        setPreference(SCREENSHOT_DISABLE_BACKGROUND_OVER_LIMIT_KEY, enabled)

    val cacheEnabledFlow = preferenceFlow(CACHE_ENABLED_KEY, true)
    suspend fun getCacheEnabled() = getPreference(CACHE_ENABLED_KEY, true)
    suspend fun setCacheEnabled(enabled: Boolean) = setPreference(CACHE_ENABLED_KEY, enabled)

    val wsEnabledFlow = preferenceFlow(WS_ENABLED_KEY, true)
    suspend fun getWsEnabled() = getPreference(WS_ENABLED_KEY, true)
    suspend fun setWsEnabled(enabled: Boolean) = setPreference(WS_ENABLED_KEY, enabled)

    val appLockEnabledFlow = preferenceFlow(APP_LOCK_ENABLED_KEY, false)
    suspend fun getAppLockEnabled() = getPreference(APP_LOCK_ENABLED_KEY, false)
    suspend fun setAppLockEnabled(enabled: Boolean) =
        setPreference(APP_LOCK_ENABLED_KEY, enabled)

    val appLockLockOnBackgroundFlow =
        preferenceFlow(APP_LOCK_LOCK_ON_BACKGROUND_KEY, true)
    suspend fun getAppLockLockOnBackground() =
        getPreference(APP_LOCK_LOCK_ON_BACKGROUND_KEY, true)
    suspend fun setAppLockLockOnBackground(enabled: Boolean) =
        setPreference(APP_LOCK_LOCK_ON_BACKGROUND_KEY, enabled)

    val enterKeyToSendFlow = preferenceFlow(ENTER_KEY_TO_SEND_KEY, false)
    suspend fun getEnterKeyToSend() = getPreference(ENTER_KEY_TO_SEND_KEY, false)
    suspend fun setEnterKeyToSend(enabled: Boolean) = setPreference(ENTER_KEY_TO_SEND_KEY, enabled)

    val blockedUserIdsFlow = preferenceFlow(BLOCKED_USER_IDS_KEY, emptySet<String>())
    suspend fun setBlockedUserIds(userIds: Set<String>) = setPreference(
        BLOCKED_USER_IDS_KEY,
        userIds.map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    )

    val swipeToReplyEnabledFlow = preferenceFlow(SWIPE_TO_REPLY_ENABLED_KEY, true)
    suspend fun getSwipeToReplyEnabled() = getPreference(SWIPE_TO_REPLY_ENABLED_KEY, true)
    suspend fun setSwipeToReplyEnabled(enabled: Boolean) = setPreference(SWIPE_TO_REPLY_ENABLED_KEY, enabled)

    val codeHighlightEnabledFlow = preferenceFlow(CODE_HIGHLIGHT_ENABLED_KEY, true)
    suspend fun getCodeHighlightEnabled() = getPreference(CODE_HIGHLIGHT_ENABLED_KEY, true)
    suspend fun setCodeHighlightEnabled(enabled: Boolean) = setPreference(CODE_HIGHLIGHT_ENABLED_KEY, enabled)

    val codeShowLineNumbersFlow = preferenceFlow(CODE_SHOW_LINE_NUMBERS_KEY, true)
    suspend fun getCodeShowLineNumbers() = getPreference(CODE_SHOW_LINE_NUMBERS_KEY, true)
    suspend fun setCodeShowLineNumbers(enabled: Boolean) = setPreference(CODE_SHOW_LINE_NUMBERS_KEY, enabled)

    val codeShowDownloadButtonFlow = preferenceFlow(CODE_SHOW_DOWNLOAD_BUTTON_KEY, true)
    suspend fun getCodeShowDownloadButton() = getPreference(CODE_SHOW_DOWNLOAD_BUTTON_KEY, true)
    suspend fun setCodeShowDownloadButton(enabled: Boolean) = setPreference(CODE_SHOW_DOWNLOAD_BUTTON_KEY, enabled)

    val codeCollapsibleEnabledFlow = preferenceFlow(CODE_COLLAPSIBLE_ENABLED_KEY, true)
    suspend fun getCodeCollapsibleEnabled() = getPreference(CODE_COLLAPSIBLE_ENABLED_KEY, true)
    suspend fun setCodeCollapsibleEnabled(enabled: Boolean) = setPreference(CODE_COLLAPSIBLE_ENABLED_KEY, enabled)

    val codeAutoCollapseLinesFlow: Flow<Int> = dataStore.data.map { preferences ->
        (preferences[CODE_AUTO_COLLAPSE_LINES_KEY] ?: 0).coerceAtLeast(0)
    }
    suspend fun getCodeAutoCollapseLines() = codeAutoCollapseLinesFlow.first()
    suspend fun setCodeAutoCollapseLines(lines: Int) =
        setPreference(CODE_AUTO_COLLAPSE_LINES_KEY, lines.coerceAtLeast(0))

    suspend fun getAppLockPinHash(): String? =
        dataStore.data.first()[APP_LOCK_PIN_HASH_KEY]

    suspend fun setAppLockPin(pin: String) {
        val hash = hashPin(pin)
        dataStore.edit {
            it[APP_LOCK_PIN_HASH_KEY] = hash
            it[APP_LOCK_ENABLED_KEY] = true
        }
    }

    suspend fun verifyAppLockPin(pin: String): Boolean {
        val stored = getAppLockPinHash() ?: return false
        return stored == hashPin(pin)
    }

    suspend fun clearAppLock() {
        dataStore.edit {
            it.remove(APP_LOCK_ENABLED_KEY)
            it.remove(APP_LOCK_PIN_HASH_KEY)
            it.remove(APP_LOCK_LOCK_ON_BACKGROUND_KEY)
        }
    }

    private fun hashPin(pin: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(("murexide_app_lock_v1:" + pin).toByteArray())
        return bytes.joinToString("") { "%02x".format(it) }
    }

    val sttApiEnabledFlow: Flow<Boolean> = dataStore.data
        .map { it[STT_API_ENABLED_KEY] ?: false }
        .distinctUntilChanged()

    val sttApiUrlFlow: Flow<String> = dataStore.data
        .map { it[STT_API_URL_KEY].orEmpty() }
        .distinctUntilChanged()

    val sttApiKeyFlow: Flow<String> = dataStore.data
        .map { it[STT_API_KEY_KEY].orEmpty() }
        .distinctUntilChanged()

    val sttApiModelFlow: Flow<String> = dataStore.data
        .map { it[STT_API_MODEL_KEY] ?: DEFAULT_STT_MODEL }
        .distinctUntilChanged()

    val sttApiLanguageFlow: Flow<String> = dataStore.data
        .map { it[STT_API_LANGUAGE_KEY].orEmpty() }
        .distinctUntilChanged()

    val sttApiPromptFlow: Flow<String> = dataStore.data
        .map { it[STT_API_PROMPT_KEY].orEmpty() }
        .distinctUntilChanged()

    suspend fun getSttApiEnabled(): Boolean = dataStore.data.first()[STT_API_ENABLED_KEY] ?: false
    suspend fun getSttApiUrl(): String = dataStore.data.first()[STT_API_URL_KEY].orEmpty()
    suspend fun getSttApiKey(): String = dataStore.data.first()[STT_API_KEY_KEY].orEmpty()
    suspend fun getSttApiModel(): String = dataStore.data.first()[STT_API_MODEL_KEY] ?: DEFAULT_STT_MODEL
    suspend fun getSttApiLanguage(): String = dataStore.data.first()[STT_API_LANGUAGE_KEY].orEmpty()
    suspend fun getSttApiPrompt(): String = dataStore.data.first()[STT_API_PROMPT_KEY].orEmpty()

    suspend fun setSttApiEnabled(enabled: Boolean) {
        dataStore.edit { it[STT_API_ENABLED_KEY] = enabled }
    }

    suspend fun setSttApiConfig(
        url: String,
        apiKey: String,
        model: String,
        language: String,
        prompt: String
    ) {
        val trimmedUrl = url.trim()
        val trimmedKey = apiKey.trim()
        val trimmedModel = model.trim()
        val trimmedLang = language.trim()
        val trimmedPrompt = prompt.trim()
        dataStore.edit { prefs ->
            if (trimmedUrl.isEmpty()) prefs.remove(STT_API_URL_KEY) else prefs[STT_API_URL_KEY] = trimmedUrl
            if (trimmedKey.isEmpty()) prefs.remove(STT_API_KEY_KEY) else prefs[STT_API_KEY_KEY] = trimmedKey
            if (trimmedModel.isEmpty()) prefs.remove(STT_API_MODEL_KEY) else prefs[STT_API_MODEL_KEY] = trimmedModel
            if (trimmedLang.isEmpty()) prefs.remove(STT_API_LANGUAGE_KEY) else prefs[STT_API_LANGUAGE_KEY] = trimmedLang
            if (trimmedPrompt.isEmpty()) prefs.remove(STT_API_PROMPT_KEY) else prefs[STT_API_PROMPT_KEY] = trimmedPrompt
        }
    }

    suspend fun clearSttApiConfig() {
        dataStore.edit { prefs ->
            prefs[STT_API_ENABLED_KEY] = false
            prefs.remove(STT_API_URL_KEY)
            prefs.remove(STT_API_KEY_KEY)
            prefs.remove(STT_API_MODEL_KEY)
            prefs.remove(STT_API_LANGUAGE_KEY)
            prefs.remove(STT_API_PROMPT_KEY)
        }
    }
}
