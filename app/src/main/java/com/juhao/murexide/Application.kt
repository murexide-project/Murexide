package com.juhao.murexide

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.Bundle
import android.util.Log
import androidx.core.content.ContextCompat
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.juhao.murexide.datastore.AccountStorage
import com.juhao.murexide.datastore.SettingsStorage
import com.juhao.murexide.data.local.LocalCache
import com.juhao.murexide.data.local.CacheSyncCoordinator
import com.juhao.murexide.network.NetworkClient
import com.juhao.murexide.network.WebSocketManager
import com.juhao.murexide.plugin.*
import com.juhao.murexide.repository.ConversationRepository
import com.juhao.murexide.ui.lock.AppLockState
import com.juhao.murexide.ui.lock.GateActivity
import com.juhao.murexide.ui.theme.UiCache
import com.juhao.murexide.ui.theme.UiState
import com.juhao.murexide.utils.AppForegroundState
import com.juhao.murexide.utils.NotificationHelper
import com.juhao.murexide.utils.isYunhuImageUrl
import com.juhao.murexide.plugin.PluginActivityTracker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MyApplication : Application(), ImageLoaderFactory {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private val accountStorage by lazy { AccountStorage.getInstance(this) }
    private val conversationRepository by lazy { ConversationRepository() }
    private val settingsStorage by lazy { SettingsStorage(this) }

    private val wsDeviceId by lazy { UUID.randomUUID().toString().replace("-", "") }
    private val startupComplete = CompletableDeferred<Unit>()

    @Volatile
    private var appLockEnabled: Boolean = false

    @Volatile
    private var appLockLockOnBackground: Boolean = true

    private fun showGateIfLocked(activity: Activity) {
        if (!appLockEnabled || AppLockState.unlocked) return
        if (activity is GateActivity || AppLockState.gateVisible) return
        AppLockState.gateVisible = true
        try {
            activity.startActivity(GateActivity.intentFor(activity))
        } catch (error: Exception) {
            AppLockState.gateVisible = false
            throw error
        }
    }

    private val activityLifecycleCallbacks = object : ActivityLifecycleCallbacks {

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
            showGateIfLocked(activity)
        }

        override fun onActivityStarted(activity: Activity) {
            showGateIfLocked(activity)
        }

        override fun onActivityResumed(activity: Activity) { }

        override fun onActivityPaused(activity: Activity) { }

        override fun onActivityStopped(activity: Activity) {
            if (activity.isChangingConfigurations) return
            if (!AppForegroundState.isInForeground && appLockEnabled && appLockLockOnBackground) {
                AppLockState.reset()
            }
        }

        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) { }

        override fun onActivityDestroyed(activity: Activity) { }
    }

    override fun onCreate() {
        super.onCreate()
    
        val plugins = applicationScope.async(Dispatchers.IO) { PluginLoader.load(this@MyApplication) }
        applicationScope.launch {
            settingsStorage.customBaseUrlFlow.collect { url ->
                if (NetworkClient.customBaseUrl != url) {
                    NetworkClient.customBaseUrl = url
                    val manager = WebSocketManager.getInstance()
                    if (manager.loggedInUserId != null) manager.manualReconnect()
                }
            }
        }
        NotificationHelper.createNotificationChannel(this)
        PluginNotification.ensureChannel(this)
        registerActivityLifecycleCallbacks(PluginActivityTracker)
        registerActivityLifecycleCallbacks(PluginActivityCallbacks())
        AppForegroundState.init(this)
        observeAvatarSetting()
        observeTextDisplaySettings()
        applicationScope.launch {
            settingsStorage.blockedUserIdsFlow.collect { userIds ->
                UiState.blockedUserIds.value = userIds
            }
        }
        registerActivityLifecycleCallbacks(activityLifecycleCallbacks)
        observePluginEvents()
        observeNetworkStatus()
        observeMessages(this)
        applicationScope.launch {
            try {
                val startup = withContext(Dispatchers.IO) { settingsStorage.getStartupSettings() }
                NetworkClient.customBaseUrl = startup.customBaseUrl
                appLockEnabled = startup.appLockEnabled
                appLockLockOnBackground = startup.lockOnBackground
                UiState.themeMode.value = startup.themeMode
                UiState.themeColor.value = startup.themeColor
                UiState.squareAvatar.value = startup.squareAvatar
                UiState.blockedUserIds.value = startup.blockedUserIds
                UiState.codeHighlightEnabled.value = startup.codeHighlightEnabled
                UiState.codeShowLineNumbers.value = startup.codeShowLineNumbers
                UiState.codeShowDownloadButton.value = startup.codeShowDownloadButton
                UiState.codeCollapsibleEnabled.value = startup.codeCollapsibleEnabled
                UiState.codeAutoCollapseLines.intValue = startup.codeAutoCollapseLines
                LocalCache.initialize(this@MyApplication, applicationScope, startup.cacheEnabled)
                withContext(Dispatchers.IO) { accountStorage.getCurrentAccount() }
                val loadedPlugins = withContext(Dispatchers.IO) { plugins.await() }
                PluginManager.init(this@MyApplication, loadedPlugins)
                initWebSocket()
                CacheSyncCoordinator(
                    dismissConversationNotification = { chatId ->
                        val account = accountStorage.getCurrentUserInfo()
                        if (account != null && account.token.isNotEmpty()) {
                            conversationRepository.dismissNotification(account.token, chatId)
                                .onFailure { error ->
                                    Log.w("MyApplication", "Failed to mark $chatId as read", error)
                                }
                        }
                    }
                ).start(applicationScope)
            } catch (error: Exception) {
                Log.e("MyApplication", "Startup initialization failed", error)
            } finally {
                startupComplete.complete(Unit)
                PluginActivityTracker.currentActivity()?.let { showGateIfLocked(it) }
            }
        }
    }

    suspend fun awaitStartup() {
        startupComplete.await()
    }

    fun checkAppLock(activity: Activity) {
        showGateIfLocked(activity)
    }

    fun refreshAppLockState() {
        applicationScope.launch {
            appLockEnabled = settingsStorage.getAppLockEnabled()
            appLockLockOnBackground = settingsStorage.getAppLockLockOnBackground()
        }
    }

    private fun observePluginEvents() {
        val app = this
        applicationScope.launch {
            AppForegroundState.returnedToForeground.collect {
                PluginDispatcher.dispatchAppEvent(app, "app.foreground")
            }
        }
        applicationScope.launch {
            WebSocketManager.getInstance().connectionState.collect { connected ->
                PluginSystem.wsConnected = connected
                PluginDispatcher.dispatchAppEvent(app, if (connected) "ws.connected" else "ws.disconnected")
            }
        }
        applicationScope.launch {
            WebSocketManager.getInstance().messageFlow.collect { event ->
                PluginDispatcher.dispatchMessageEvent(app, event)
            }
        }
        applicationScope.launch {
            accountStorage.currentAccountFlow.collect { acc ->
                PluginDispatcher.dispatchAppEvent(
                    app, "account.changed",
                    extras = mapOf(
                        "accountId" to acc?.id,
                        "username" to acc?.username,
                        "avatar" to acc?.avatar
                    )
                )
            }
        }
    }

    private fun observeMessages(context: Context) {
        applicationScope.launch {
            WebSocketManager.getInstance().messageFlow.collect { event ->
                if (event is WebSocketManager.WsEvent.NewMessage) {
                    applicationScope.launch {
                        showMessageNotification(context, event)
                    }
                }
            }
        }
    }

    private suspend fun showMessageNotification(
        context: Context,
        event: WebSocketManager.WsEvent.NewMessage
    ) {
        if (AppForegroundState.isInForeground) {
            Log.d("MyApplication", "App in foreground, skip notification")
            return
        }

        val msg = event.message
        if (msg.isRecalled || msg.isMine) {
            return
        }

        val notificationAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            true
        } else {
            settingsStorage.notificationEnabledFlow.first()
        }

        if (!notificationAllowed) {
            Log.d("MyApplication", "Notification disabled, skip")
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val permission = Manifest.permission.POST_NOTIFICATIONS
            if (ContextCompat.checkSelfPermission(
                    this@MyApplication,
                    permission
                ) != PackageManager.PERMISSION_GRANTED
            ) {
                Log.d("MyApplication", "Notification permission denied, skip sending")
                return
            }
        }

        val currentConversation = UiCache.conversation.value.firstOrNull { it.chatId == msg.chatId && it.chatType == msg.chatType }

        if (currentConversation?.doNotDisturb == 1) {
            return
        }

        val content = msg.getDisplayContent()
        val chatName = currentConversation?.displayName ?: "会话"
        val chatAvatarBitmap = loadAvatarBitmap(context, currentConversation?.avatarUrl)

        NotificationHelper.sendNotification(
            context = this@MyApplication,
            chatId = msg.chatId,
            chatType = msg.chatType,
            chatName = chatName,
            chatAvatar = currentConversation?.avatarUrl,
            avatarBitmap = chatAvatarBitmap,
            content = content
        )
    }

    private suspend fun loadAvatarBitmap(context: Context, avatarUrl: String?): Bitmap? {
        if (avatarUrl.isNullOrEmpty()) {
            return null
        }

        return try {
            val imageLoader = coil.Coil.imageLoader(context)
            val request = ImageRequest.Builder(context)
                .data(avatarUrl)
                .addHeader("Referer", "https://myapp.jwznb.com")
                .addHeader("User-Agent", "Mozilla/5.0 (Linux; Android 10; Mobile) AppleWebKit/537.36")
                .allowHardware(false)
                .size(128, 128)
                .build()

            val result = imageLoader.execute(request)
            if (result is SuccessResult) {
                val drawable = result.drawable
                if (drawable is BitmapDrawable) {
                    drawable.bitmap
                } else {
                    null
                }
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun observeNetworkStatus() {
        val connectivityManager = getSystemService(CONNECTIVITY_SERVICE) as ConnectivityManager
        val networkRequest = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()

        connectivityManager.registerNetworkCallback(networkRequest, object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                PluginSystem.setNetworkOnline(true)
                PluginDispatcher.dispatchAppEvent(this@MyApplication, "network.online")
                applicationScope.launch {
                    if (settingsStorage.getWsEnabled()) {
                        WebSocketManager.getInstance().manualReconnect()
                    }
                }
            }
            
            override fun onLost(network: Network) {
                PluginSystem.setNetworkOnline(false)
                PluginDispatcher.dispatchAppEvent(this@MyApplication, "network.offline")
                WebSocketManager.getInstance().notifyNetworkLost()
            }
        })
    }

    private fun initWebSocket() {
        applicationScope.launch {
            accountStorage.currentAccountFlow.collect { account ->
                LocalCache.setActiveAccount(account?.id)
                if (account != null && account.token.isNotEmpty()) {
                    if (settingsStorage.getWsEnabled()) {
                        WebSocketManager.getInstance().connect(
                            userId = account.id,
                            token = account.token,
                            deviceId = wsDeviceId
                        )
                    } else {
                        WebSocketManager.getInstance().disconnect()
                    }
                } else {
                    WebSocketManager.getInstance().disconnect()
                }
            }
        }
    }

    private fun observeAvatarSetting() {
        applicationScope.launch {
            settingsStorage.squareAvatarFlow.collect { squareAvatar ->
                UiState.squareAvatar.value = squareAvatar
            }
        }
    }

    private fun observeTextDisplaySettings() {
        applicationScope.launch {
            settingsStorage.codeHighlightEnabledFlow.collect { enabled ->
                UiState.codeHighlightEnabled.value = enabled
            }
        }
        applicationScope.launch {
            settingsStorage.codeShowLineNumbersFlow.collect { enabled ->
                UiState.codeShowLineNumbers.value = enabled
            }
        }
        applicationScope.launch {
            settingsStorage.codeShowDownloadButtonFlow.collect { enabled ->
                UiState.codeShowDownloadButton.value = enabled
            }
        }
        applicationScope.launch {
            settingsStorage.codeCollapsibleEnabledFlow.collect { enabled ->
                UiState.codeCollapsibleEnabled.value = enabled
            }
        }
        applicationScope.launch {
            settingsStorage.codeAutoCollapseLinesFlow.collect { lines ->
                UiState.codeAutoCollapseLines.intValue = lines
            }
        }
    }

    override fun newImageLoader(): ImageLoader {
        return ImageLoader.Builder(this)
            .allowHardware(Build.VERSION.SDK_INT >= Build.VERSION_CODES.S)
            .okHttpClient {
                NetworkClient.okHttpClient.newBuilder()
                    .addInterceptor { chain ->
                        val request = chain.request()
                        val imageRequest = if (isYunhuImageUrl(request.url.toString())) {
                            request.newBuilder()
                                .header("Referer", "https://myapp.jwznb.com")
                                .build()
                        } else {
                            request
                        }
                        chain.proceed(imageRequest)
                    }
                    .build()
            }
            .components {
                add(VideoFrameDecoder.Factory())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    add(ImageDecoderDecoder.Factory())
                } else {
                    add(GifDecoder.Factory())
                }
            }
            .crossfade(true)
            .build()
    }
}
