package com.juhao.murexide.ui.live

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.media.projection.MediaProjectionManager
import android.view.Gravity
import android.view.WindowManager
import android.annotation.SuppressLint
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import com.juhao.murexide.data.LiveUserProfile
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.repository.LiveRepository
import com.juhao.murexide.ui.theme.MurexideTheme
import com.juhao.murexide.ui.theme.UiState
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import java.io.InputStream

class LiveRoomActivity : ComponentActivity() {

    companion object {
        private const val ASSET_HOST = "appassets.androidplatform.net"
        private const val LIVE_PAGE_URL = "https://$ASSET_HOST/assets/live/room.html"
        private const val LIVEKIT_SCRIPT_PATH = "/assets/live/livekit-client.umd.js"
        private const val ROOM_PAGE_ASSET = "live/room.html"
        private const val LIVEKIT_SCRIPT_ASSET = "live/livekit-client.umd.js"
    }

    private var roomConfig by mutableStateOf(LiveRoomSessionConfig())
    private val repository = LiveRepository()
    private val viewModel: LiveRoomViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return LiveRoomViewModel(repository) as T
            }
        }
    }

    private var roomWebView: WebView? = null
    private var pendingWebPermission: PermissionRequest? = null
    private var configSent = false
    private var pageLoaded = false
    private var leaving = false
    private var latestTheme: Map<String, String> = emptyMap()
    private val requestedProfiles = mutableSetOf<String>()
    private val profileCache = mutableMapOf<String, LiveUserProfile>()
    private var roomState by mutableStateOf(LiveRoomUiState())
    private var minimized by mutableStateOf(false)
    private var miniWindowX = -1
    private var miniWindowY = -1

    private val activityLifecycleCallbacks = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) {
            if (!minimized || activity === this@LiveRoomActivity ||
                activity is com.juhao.murexide.ui.lock.GateActivity
            ) return
            window.decorView.post {
                if (!minimized || isFinishing || isDestroyed) return@post
                runCatching {
                    startActivity(
                        Intent(this@LiveRoomActivity, LiveRoomActivity::class.java).addFlags(
                            Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        )
                    )
                }
            }
        }
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) = Unit
    }

    private var pendingActionPermissionGranted: (() -> Unit)? = null
    private var pendingActionPermissionMessage: String = ""
    private var pendingScreenShareOptions: ScreenCaptureOptions? = null

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        grantPendingWebPermission()
    }

    private val actionPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingActionPermissionGranted
        pendingActionPermissionGranted = null
        if (granted) {
            action?.invoke()
        } else {
            Toast.makeText(this, pendingActionPermissionMessage, Toast.LENGTH_SHORT).show()
        }
    }

    private val screenCaptureLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val options = pendingScreenShareOptions
        pendingScreenShareOptions = null
        if (options == null) return@registerForActivityResult
        if (result.resultCode != Activity.RESULT_OK || result.data == null) {
            LiveScreenCaptureBus.emit("error", "已取消屏幕共享授权")
            return@registerForActivityResult
        }
        if (options.audioMode != "none" &&
            !hasRuntimePermission(Manifest.permission.RECORD_AUDIO)
        ) {
            LiveScreenCaptureBus.emit("error", "没有录音权限，无法携带共享音频")
            return@registerForActivityResult
        }
        LiveScreenCaptureBus.resetPipes()
        runCatching {
            LiveScreenCaptureService.start(this, result.resultCode, result.data!!, options)
        }.onFailure {
            LiveScreenCaptureBus.closePipes()
            LiveScreenCaptureBus.emit(
                "error",
                "无法启动屏幕共享服务：${it.message ?: it.javaClass.simpleName}"
            )
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        window.setBackgroundDrawableResource(android.R.color.transparent)
        applyWindowMode(false)
        application.registerActivityLifecycleCallbacks(activityLifecycleCallbacks)
        val account = runCatching {
            runBlocking { AccountStorage.getInstance(this@LiveRoomActivity).getCurrentAccount() }
        }.getOrNull()
        roomConfig = LiveRoomSessionConfig(
            roomId = intent.getStringExtra(LiveRoomLauncher.EXTRA_ROOM_ID).orEmpty(),
            chatId = intent.getStringExtra(LiveRoomLauncher.EXTRA_CHAT_ID).orEmpty(),
            roomTitle = intent.getStringExtra(LiveRoomLauncher.EXTRA_ROOM_TITLE).orEmpty(),
            joinToken = intent.getStringExtra(LiveRoomLauncher.EXTRA_JOIN_TOKEN).orEmpty(),
            roomAvatarUrl = intent.getStringExtra(LiveRoomLauncher.EXTRA_ROOM_AVATAR_URL).orEmpty(),
            hostNickname = intent.getStringExtra(LiveRoomLauncher.EXTRA_HOST_NICKNAME).orEmpty(),
            roomOwnerId = intent.getStringExtra(LiveRoomLauncher.EXTRA_ROOM_OWNER_ID).orEmpty(),
            userToken = intent.getStringExtra(LiveRoomLauncher.EXTRA_USER_TOKEN)
                .orEmpty().ifBlank { account?.token.orEmpty() },
            currentUserId = intent.getStringExtra(LiveRoomLauncher.EXTRA_CURRENT_USER_ID)
                .orEmpty().ifBlank { account?.id.orEmpty() },
            currentUserName = account?.username.orEmpty(),
            currentUserAvatar = account?.avatar.orEmpty()
        )
        val webView = createRoomWebView()
        roomWebView = webView
        LiveScreenCaptureBus.listener = { payload ->
            runOnUiThread {
                if (!leaving && !isFinishing && !isDestroyed) {
                    val quoted = JSONObject.quote(payload)
                    roomWebView?.evaluateJavascript(
                        "if (window.liveScreenShareEvent) window.liveScreenShareEvent($quoted);",
                        null
                    )
                }
            }
        }
        setContent {
            MurexideTheme(windowBackdrop = false) {
                SideEffect { applySystemBars(minimized) }
                LiveRoomScreen(
                    config = roomConfig,
                    state = roomState,
                    webView = webView,
                    minimized = minimized,
                    onMinimize = { setRoomMinimized(true) },
                    onExpand = { setRoomMinimized(false) },
                    onMiniDrag = { dx, dy -> moveMiniWindowBy(dx, dy) },
                    onToggleMic = { showAudioSourceDialog() },
                    onToggleCamera = { showVideoSourceDialog() },
                    onShowMenu = { showRoomMenu() },
                    onToggleAudio = { evaluateJs("window.liveToggleMasterAudio && window.liveToggleMasterAudio()") },
                    onToggleFullscreen = { evaluateJs("window.liveToggleFullscreen && window.liveToggleFullscreen()") },
                    onExitFullscreen = { evaluateJs("window.liveExitFullscreen && window.liveExitFullscreen()") },
                    onStartAudio = { evaluateJs("window.liveStartAudio && window.liveStartAudio()") },
                    onLeave = { requestLeave() },
                    onThemeChanged = { theme -> updateLiveTheme(theme) }
                )
            }
        }
    }

    private fun setRoomMinimized(value: Boolean) {
        if (minimized == value) return
        if (value) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            evaluateJs("window.liveExitFullscreen && window.liveExitFullscreen()")
        }
        minimized = value
        applyWindowMode(value)
    }

    private fun applyWindowMode(minimizedMode: Boolean) {
        val density = resources.displayMetrics.density
        val window = window
        val lp = window.attributes
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.addFlags(WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (minimizedMode) {
            val width = (196f * density).toInt()
            val height = (88f * density).toInt()
            val margin = (12f * density).toInt()
            val screenWidth = screenWidthPx()
            val screenHeight = screenHeightPx()
            if (miniWindowX < 0 || miniWindowY < 0) {
                miniWindowX = (screenWidth - width - margin).coerceAtLeast(0)
                miniWindowY = statusBarHeightPx() + margin
            }
            miniWindowX = miniWindowX.coerceIn(0, (screenWidth - width).coerceAtLeast(0))
            miniWindowY = miniWindowY.coerceIn(0, (screenHeight - height).coerceAtLeast(0))
            lp.width = width
            lp.height = height
            lp.gravity = Gravity.TOP or Gravity.START
            lp.x = miniWindowX
            lp.y = miniWindowY
            lp.flags = (lp.flags or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH or
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE) and
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS.inv()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lp.setFitInsetsTypes(
                    android.view.WindowInsets.Type.systemBars() or
                        android.view.WindowInsets.Type.ime()
                )
            }
        } else {
            lp.width = WindowManager.LayoutParams.MATCH_PARENT
            lp.height = WindowManager.LayoutParams.MATCH_PARENT
            lp.gravity = Gravity.TOP or Gravity.START
            lp.x = 0
            lp.y = 0
            lp.flags = (lp.flags and
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL.inv() and
                WindowManager.LayoutParams.FLAG_SPLIT_TOUCH.inv() and
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE.inv()) or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                lp.setFitInsetsTypes(0)
                lp.setFitInsetsIgnoringVisibility(true)
                lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            }
        }
        window.attributes = lp
        window.setLayout(lp.width, lp.height)
        applySystemBars(minimizedMode)
    }

    @Suppress("DEPRECATION")
    private fun applySystemBars(minimizedMode: Boolean) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (minimizedMode) {
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            val systemNight = (resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val dark = when (UiState.themeMode.value) {
                "light" -> false
                "dark", "oled" -> true
                else -> systemNight
            }
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
        } else {
            window.statusBarColor = android.graphics.Color.BLACK
            window.navigationBarColor = android.graphics.Color.BLACK
            controller.isAppearanceLightStatusBars = false
            controller.isAppearanceLightNavigationBars = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
    }

    private fun moveMiniWindowBy(dx: Float, dy: Float) {
        if (!minimized) return
        val density = resources.displayMetrics.density
        val width = (196f * density).toInt()
        val height = (88f * density).toInt()
        val screenWidth = screenWidthPx()
        val screenHeight = screenHeightPx()
        miniWindowX = (miniWindowX + dx.toInt()).coerceIn(0, (screenWidth - width).coerceAtLeast(0))
        miniWindowY = (miniWindowY + dy.toInt()).coerceIn(0, (screenHeight - height).coerceAtLeast(0))
        val lp = window.attributes
        lp.gravity = Gravity.TOP or Gravity.START
        lp.x = miniWindowX
        lp.y = miniWindowY
        window.attributes = lp
    }

    private fun screenWidthPx(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.width()
        } else {
            resources.displayMetrics.widthPixels
        }
    }

    private fun screenHeightPx(): Int {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.currentWindowMetrics.bounds.height()
        } else {
            resources.displayMetrics.heightPixels
        }
    }

    private fun statusBarHeightPx(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) {
            resources.getDimensionPixelSize(id)
        } else {
            (24f * resources.displayMetrics.density).toInt()
        }
    }

    override fun onResume() {
        super.onResume()
        applyWindowMode(minimized)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyWindowMode(minimized)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
    }

    private fun ensurePermission(
        permission: String,
        deniedMessage: String,
        action: () -> Unit
    ) {
        if (ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED) {
            action()
            return
        }
        pendingActionPermissionMessage = deniedMessage
        pendingActionPermissionGranted = action
        actionPermissionLauncher.launch(permission)
    }

    private fun showVideoSourceDialog() {
        if (!roomState.connected || roomState.closing) return
        val options = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        if (roomState.camOn) {
            options.add("关闭摄像头")
            actions.add {
                evaluateJs("window.liveToggleCamera && window.liveToggleCamera()")
            }
        } else {
            options.add("开启摄像头")
            actions.add {
                if (roomState.screenOn) {
                    evaluateJs("window.liveStopScreenShare && window.liveStopScreenShare()")
                }
                ensurePermission(
                    Manifest.permission.CAMERA,
                    "需要摄像头权限才能开启摄像头"
                ) {
                    evaluateJs("window.liveToggleCamera && window.liveToggleCamera()")
                }
            }
        }
        if (roomState.screenOn) {
            options.add(
                if (roomState.audioOn) "停止屏幕共享（保留声音）" else "停止屏幕共享"
            )
            actions.add {
                if (roomState.audioOn) {
                    evaluateJs("window.liveSwitchToAudioOnly && window.liveSwitchToAudioOnly()")
                } else {
                    evaluateJs("window.liveStopScreenShare && window.liveStopScreenShare()")
                }
            }
        } else {
            options.add("共享屏幕")
            actions.add {
                if (roomState.camOn) {
                    evaluateJs("window.liveToggleCamera && window.liveToggleCamera()")
                }
                if (roomState.audioOn && roomState.audioOnly) {
                    val mode = roomState.screenAudioMode
                    evaluateJs(
                        "window.liveRestartScreenShare && window.liveRestartScreenShare(${JSONObject.quote(mode)})"
                    )
                } else {
                    evaluateJs("window.liveStartScreenShare && window.liveStartScreenShare()")
                }
            }
        }
        AlertDialog.Builder(this)
            .setTitle("视频")
            .setItems(options.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showAudioSourceDialog() {
        if (!roomState.connected || roomState.closing) return
        val options = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        if (roomState.micOn) {
            options.add("关闭麦克风")
            actions.add {
                evaluateJs("window.liveToggleMicrophone && window.liveToggleMicrophone()")
            }
        } else {
            options.add("开启麦克风")
            actions.add {
                ensurePermission(
                    Manifest.permission.RECORD_AUDIO,
                    "需要麦克风权限才能开启麦克风"
                ) {
                    evaluateJs("window.liveToggleMicrophone && window.liveToggleMicrophone()")
                }
            }
        }
        val systemActive = roomState.audioOn &&
            (roomState.screenAudioMode == "system" || roomState.screenAudioMode == "mix")
        if (systemActive) {
            options.add("停止系统内部声音录制")
            actions.add {
                if (roomState.audioOnly) {
                    evaluateJs("window.liveStopScreenShare && window.liveStopScreenShare()")
                } else {
                    evaluateJs("window.liveRestartScreenShare && window.liveRestartScreenShare('none')")
                }
            }
        } else {
            options.add("录制系统内部声音")
            actions.add {
                evaluateJs("window.liveStartSystemAudio && window.liveStartSystemAudio()")
            }
        }
        AlertDialog.Builder(this)
            .setTitle("声音")
            .setItems(options.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun requestNativeScreenShare(rawOptions: String) {
        if (leaving || isFinishing || pendingScreenShareOptions != null) return
        val options = ScreenCaptureOptions.parse(rawOptions)
        if (options.audioMode != "none" &&
            !hasRuntimePermission(Manifest.permission.RECORD_AUDIO)
        ) {
            ensurePermission(
                Manifest.permission.RECORD_AUDIO,
                "需要录音权限才能录制共享声音"
            ) {
                launchScreenProjection(options)
            }
            return
        }
        launchScreenProjection(options)
    }

    private fun launchScreenProjection(options: ScreenCaptureOptions) {
        if (leaving || isFinishing || pendingScreenShareOptions != null) return
        pendingScreenShareOptions = options
        val manager = getSystemService(MediaProjectionManager::class.java)
        runCatching {
            screenCaptureLauncher.launch(manager.createScreenCaptureIntent())
        }.onFailure {
            pendingScreenShareOptions = null
            LiveScreenCaptureBus.emit(
                "error",
                "无法打开屏幕共享授权：${it.message ?: it.javaClass.simpleName}"
            )
        }
    }

    private fun showRoomMenu() {
        if (leaving) return
        val isOwner = roomConfig.roomOwnerId.isNotBlank() &&
            roomConfig.currentUserId == roomConfig.roomOwnerId
        val options = mutableListOf<String>()
        val actions = mutableListOf<() -> Unit>()
        if (isOwner) {
            options.add("修改房间标题")
            actions.add { showEditTitleDialog() }
            options.add("关闭语音频道")
            actions.add { confirmCloseRoom() }
        }
        options.add("推流信息")
        actions.add { fetchStreamInfo() }
        AlertDialog.Builder(this)
            .setTitle("房间设置")
            .setItems(options.toTypedArray()) { _, which -> actions.getOrNull(which)?.invoke() }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun showEditTitleDialog() {
        val input = EditText(this).apply {
            setText(roomConfig.roomTitle)
            setHint("房间标题")
            setSingleLine(true)
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle("修改房间标题")
            .setView(input)
            .setPositiveButton("保存") { _, _ ->
                val title = input.text?.toString()?.trim().orEmpty()
                if (title.isBlank()) {
                    Toast.makeText(this, "标题不能为空", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                lifecycleScope.launch {
                    repository.editLiveRoomTitle(roomConfig.userToken, roomConfig.roomId, title)
                        .onSuccess {
                            roomConfig = roomConfig.copy(roomTitle = title)
                            evaluateJs(
                                "window.liveSetRoomTitle && window.liveSetRoomTitle(${JSONObject.quote(title)});"
                            )
                            Toast.makeText(this@LiveRoomActivity, "标题已修改", Toast.LENGTH_SHORT).show()
                        }
                        .onFailure {
                            Toast.makeText(
                                this@LiveRoomActivity,
                                it.message ?: "修改房间标题失败",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun confirmCloseRoom() {
        AlertDialog.Builder(this)
            .setTitle("关闭语音频道")
            .setMessage("关闭后房间内所有人都会离开")
            .setPositiveButton("关闭") { _, _ ->
                lifecycleScope.launch {
                    repository.closeLiveRoom(roomConfig.userToken, roomConfig.roomId)
                        .onSuccess {
                            Toast.makeText(this@LiveRoomActivity, "语音频道已关闭", Toast.LENGTH_SHORT).show()
                            requestLeave()
                        }
                        .onFailure {
                            Toast.makeText(
                                this@LiveRoomActivity,
                                it.message ?: "关闭语音频道失败",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                }
            }
            .setNegativeButton("取消", null)
            .show()
    }

    private fun fetchStreamInfo() {
        lifecycleScope.launch {
            repository.getLiveStreamInfo(roomConfig.userToken, roomConfig.roomId)
                .onSuccess { info ->
                    val url = info.url.ifBlank { "无" }
                    val key = info.streamKey.ifBlank { "无" }
                    AlertDialog.Builder(this@LiveRoomActivity)
                        .setTitle("推流信息")
                        .setMessage("推流地址：$url\n推流码：$key")
                        .setPositiveButton("复制推流地址") { _, _ -> copyText(info.url) }
                        .setNeutralButton("复制推流码") { _, _ -> copyText(info.streamKey) }
                        .setNegativeButton("关闭", null)
                        .show()
                }
                .onFailure {
                    Toast.makeText(
                        this@LiveRoomActivity,
                        it.message ?: "获取推流信息失败",
                        Toast.LENGTH_SHORT
                    ).show()
                }
        }
    }

    private fun copyText(text: String) {
        if (text.isBlank()) return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText("live", text))
        Toast.makeText(this, "已复制", Toast.LENGTH_SHORT).show()
    }

    private fun evaluateJs(script: String) {
        runOnUiThread {
            if (leaving) return@runOnUiThread
            roomWebView?.evaluateJavascript(script, null)
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createRoomWebView(): WebView {
        val webView = WebView(this)
        webView.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        webView.setBackgroundColor(android.graphics.Color.TRANSPARENT)
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            mediaPlaybackRequiresUserGesture = false
            allowFileAccess = false
            allowContentAccess = false
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val resourceRequest = request ?: return null
                val url = resourceRequest.url
                if (resourceRequest.method == "GET" && url.scheme == "https" &&
                    url.host == ASSET_HOST && url.path == "/assets/live/screen-video"
                ) {
                    return streamResponse("video/avc", LiveScreenCaptureBus.claimVideo())
                }
                if (resourceRequest.method == "GET" && url.scheme == "https" &&
                    url.host == ASSET_HOST && url.path == "/assets/live/screen-audio"
                ) {
                    return streamResponse("application/octet-stream", LiveScreenCaptureBus.claimAudio())
                }
                if (url.scheme == "https" && url.host == ASSET_HOST) {
                    return when (url.path) {
                        "/assets/live/room.html" -> assetResponse("text/html", ROOM_PAGE_ASSET)
                        LIVEKIT_SCRIPT_PATH -> assetResponse("application/javascript", LIVEKIT_SCRIPT_ASSET)
                        else -> null
                    }
                }
                val accept = resourceRequest.requestHeaders?.get("Accept").orEmpty()
                if (url.scheme == "https" &&
                    (accept.contains("image/") || url.toString().contains("jwznb.com"))
                ) {
                    return avatarResponse(url.toString())
                }
                return null
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url ?: return true
                return !(url.scheme == "https" && url.host == ASSET_HOST &&
                    url.path?.startsWith("/assets/live/") == true)
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (url == LIVE_PAGE_URL) {
                    configSent = false
                    pageLoaded = false
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (url == LIVE_PAGE_URL) {
                    pageLoaded = true
                    sendTheme()
                    sendRoomConfig()
                }
            }
        }
        webView.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                val permissionRequest = request ?: return
                runOnUiThread {
                    handleWebPermissionRequest(permissionRequest)
                }
            }
        }
        webView.addJavascriptInterface(LiveJsBridge(), "AndroidLive")
        webView.loadUrl(LIVE_PAGE_URL)
        return webView
    }

    private fun assetResponse(mimeType: String, assetPath: String): WebResourceResponse? {
        return runCatching {
            WebResourceResponse(mimeType, "utf-8", assets.open(assetPath))
        }.getOrNull()
    }

    private fun streamResponse(mimeType: String, stream: InputStream?): WebResourceResponse {
        if (stream == null) {
            return WebResourceResponse(
                "text/plain",
                "utf-8",
                404,
                "No active capture stream",
                mapOf("Cache-Control" to "no-store"),
                java.io.ByteArrayInputStream(ByteArray(0))
            )
        }
        return WebResourceResponse(
            mimeType,
            null,
            200,
            "OK",
            mapOf("Cache-Control" to "no-store", "Connection" to "keep-alive"),
            stream
        )
    }

    private fun avatarResponse(url: String): WebResourceResponse? {
        return runCatching {
            val request = okhttp3.Request.Builder()
                .url(url)
                .header("Referer", "https://myapp.jwznb.com")
                .build()
            val response = NetworkClient.okHttpClient.newCall(request).execute()
            if (!response.isSuccessful) {
                response.close()
                return null
            }
            val contentType = response.header("Content-Type") ?: "image/*"
            val mime = contentType.substringBefore(';').ifBlank { "image/*" }
            val bytes = response.body.bytes()
            response.close()
            WebResourceResponse(mime, null, java.io.ByteArrayInputStream(bytes))
        }.getOrNull()
    }

    private fun sendRoomConfig() {
        if (configSent) return
        val webView = roomWebView ?: return
        configSent = true
        val payload = JSONObject().apply {
            put("token", roomConfig.joinToken)
            put("title", roomConfig.roomTitle.ifBlank { "语音房间" })
            put("roomId", roomConfig.roomId)
            put("hostNickname", roomConfig.hostNickname)
            put("roomAvatarUrl", roomConfig.roomAvatarUrl)
            put("userId", roomConfig.currentUserId)
            put("currentUserId", roomConfig.currentUserId)
            put("currentUserName", roomConfig.currentUserName)
            put("currentUserAvatar", roomConfig.currentUserAvatar)
            put("nativeUi", true)
        }.toString()
        webView.evaluateJavascript("window.startLiveRoom($payload);", null)
    }

    private fun updateLiveTheme(theme: Map<String, String>) {
        latestTheme = theme
        sendTheme()
    }

    private fun sendTheme() {
        if (!pageLoaded) return
        val webView = roomWebView ?: return
        if (latestTheme.isEmpty()) return
        val payload = JSONObject().apply {
            latestTheme.forEach { (name, value) -> put(name, value) }
        }.toString()
        webView.evaluateJavascript("window.setLiveTheme && window.setLiveTheme($payload);", null)
    }

    private fun handleState(payload: String?) {
        val json = runCatching { JSONObject(payload ?: "{}") }.getOrNull() ?: return
        val previousFullscreen = roomState.fullscreen
        roomState = LiveRoomUiState(
            connected = json.optBoolean("connected"),
            connecting = json.optBoolean("connecting"),
            closing = json.optBoolean("closing"),
            failed = json.optBoolean("failed"),
            reconnecting = json.optBoolean("reconnecting"),
            micOn = json.optBoolean("micOn"),
            camOn = json.optBoolean("camOn"),
            screenOn = json.optBoolean("screenOn"),
            screenAudioMode = json.optString("screenAudioMode", "none"),
            audioOn = json.optBoolean("audioOn"),
            audioOnly = json.optBoolean("audioOnly"),
            audioMutedAll = json.optBoolean("audioMutedAll"),
            micBusy = json.optBoolean("micBusy"),
            camBusy = json.optBoolean("camBusy"),
            screenBusy = json.optBoolean("screenBusy"),
            paused = json.optBoolean("paused"),
            fullscreen = json.optBoolean("fullscreen"),
            count = json.optInt("count"),
            joinedAt = json.optLong("joinedAt"),
            error = json.optString("error"),
            audioBlocked = json.optBoolean("audioBlocked")
        )
        if (roomState.fullscreen != previousFullscreen) {
            updateOrientation(roomState.fullscreen)
        }
    }

    private fun updateOrientation(fullscreen: Boolean) {
        if (leaving) return
        requestedOrientation = if (fullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    private fun requestParticipantProfile(identity: String) {
        val id = identity.trim()
        if (id.isBlank()) return
        if (!requestedProfiles.add(id)) return
        val cached = profileCache[id]
        if (cached != null) {
            sendParticipantProfile(id, cached.name, cached.avatarUrl)
            return
        }
        lifecycleScope.launch {
            val profile = repository.getUserProfile(roomConfig.userToken, id).getOrNull()
            if (profile != null && (profile.name.isNotBlank() || profile.avatarUrl.isNotBlank())) {
                profileCache[id] = profile
                sendParticipantProfile(id, profile.name, profile.avatarUrl)
            }
        }
    }

    private fun sendParticipantProfile(identity: String, name: String, avatarUrl: String) {
        val script = "window.liveSetParticipantProfile && window.liveSetParticipantProfile(" +
            JSONObject.quote(identity) + "," +
            JSONObject.quote(name) + "," +
            JSONObject.quote(avatarUrl) + ");"
        evaluateJs(script)
    }

    private fun handleWebPermissionRequest(request: PermissionRequest) {
        val supported = request.resources?.filter {
            it == PermissionRequest.RESOURCE_AUDIO_CAPTURE || it == PermissionRequest.RESOURCE_VIDEO_CAPTURE
        }.orEmpty()
        if (supported.isEmpty()) {
            runCatching { request.deny() }
            return
        }
        val missing = supported.mapNotNull { permissionForResource(it) }
            .filterNot { hasRuntimePermission(it) }
            .distinct()
        if (missing.isEmpty()) {
            runCatching { request.grant(supported.toTypedArray()) }
            return
        }
        pendingWebPermission?.let { runCatching { it.deny() } }
        pendingWebPermission = request
        permissionLauncher.launch(missing.toTypedArray())
    }

    private fun permissionForResource(resource: String): String? = when (resource) {
        PermissionRequest.RESOURCE_AUDIO_CAPTURE -> Manifest.permission.RECORD_AUDIO
        PermissionRequest.RESOURCE_VIDEO_CAPTURE -> Manifest.permission.CAMERA
        else -> null
    }

    private fun hasRuntimePermission(permission: String): Boolean {
        return ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED
    }

    private fun grantPendingWebPermission() {
        val pending = pendingWebPermission ?: return
        pendingWebPermission = null
        val grantedResources = pending.resources?.filter { resource ->
            permissionForResource(resource)?.let { hasRuntimePermission(it) } == true
        }.orEmpty()
        runCatching {
            if (grantedResources.isEmpty()) pending.deny() else pending.grant(grantedResources.toTypedArray())
        }
    }

    private fun requestLeave() {
        if (leaving) return
        leaving = true
        pendingScreenShareOptions = null
        LiveScreenCaptureService.stop(this)
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        roomWebView?.evaluateJavascript(
            "if (window.closeLiveRoom) window.closeLiveRoom();",
            null
        )
        viewModel.leaveRoom(roomConfig.userToken, roomConfig.roomId) { finish() }
    }

    private inner class LiveJsBridge {
        @JavascriptInterface
        fun hangUp() {
            runOnUiThread { requestLeave() }
        }

        @JavascriptInterface
        fun setFullscreen(fullscreen: Boolean) {
            runOnUiThread { updateOrientation(fullscreen) }
        }

        @JavascriptInterface
        fun onState(payload: String?) {
            runOnUiThread { handleState(payload) }
        }

        @JavascriptInterface
        fun onToast(message: String?) {
            runOnUiThread {
                if (!message.isNullOrBlank() && !isFinishing) {
                    Toast.makeText(this@LiveRoomActivity, message, Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun requestScreenShare(optionsJson: String?) {
            runOnUiThread {
                if (!leaving && !isFinishing) {
                    requestNativeScreenShare(optionsJson.orEmpty())
                }
            }
        }

        @JavascriptInterface
        fun stopScreenShare() {
            runOnUiThread {
                pendingScreenShareOptions = null
                LiveScreenCaptureService.stop(this@LiveRoomActivity)
            }
        }

        @JavascriptInterface
        fun resolveParticipant(identity: String?) {
            val id = identity?.trim().orEmpty()
            if (id.isBlank()) return
            runOnUiThread { requestParticipantProfile(id) }
        }
    }

    override fun onDestroy() {
        application.unregisterActivityLifecycleCallbacks(activityLifecycleCallbacks)
        LiveScreenCaptureBus.listener = null
        LiveScreenCaptureService.stop(this)
        LiveScreenCaptureBus.closePipes()
        pendingWebPermission?.let { runCatching { it.deny() } }
        pendingWebPermission = null
        roomWebView?.let { webView ->
            webView.stopLoading()
            webView.removeJavascriptInterface("AndroidLive")
            (webView.parent as? ViewGroup)?.removeView(webView)
            webView.destroy()
        }
        roomWebView = null
        super.onDestroy()
    }
}
