@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.juhao.murexide.ui.webview
import com.juhao.murexide.ui.components.AppOutlinedTextField

import androidx.lifecycle.compose.collectAsStateWithLifecycle

import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.util.Log
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.juhao.murexide.ui.icons.AppIcons
import com.juhao.murexide.ui.theme.MurexideTheme
import com.juhao.murexide.utils.BrowserLauncher
import com.juhao.murexide.utils.UrlSchemeHandler
import com.juhao.murexide.utils.WebDownloadFileResolver

class WebViewActivity : ComponentActivity() {
    private val viewModel: WebViewViewModel by viewModels()

    companion object {
        private const val EXTRA_URL = "extra_url"
        private const val EXTRA_TITLE = "extra_title"
        private const val EXTRA_SAVED_URL = "extra_saved_url"

        fun start(context: Context, url: String, title: String? = null) {
            val intent = Intent(context, WebViewActivity::class.java).apply {
                putExtra(EXTRA_URL, url)
                putExtra(EXTRA_TITLE, title)
                if (context !is android.app.Activity) {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
            }
            context.startActivity(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val url = savedInstanceState?.getString(EXTRA_SAVED_URL)?.takeIf { it.isNotBlank() }
            ?: intent.getStringExtra(EXTRA_URL).orEmpty()
        val title = intent.getStringExtra(EXTRA_TITLE) ?: "加载中..."
        if (url.isBlank()) {
            finish()
            return
        }

        setContent {
            MurexideTheme(windowBackdrop = false) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    WebViewScreen(
                        initialUrl = url,
                        initialTitle = title,
                        viewModel = viewModel,
                        onBack = { finish() }
                    )
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        val currentUrl = viewModel.uiState.value.url.takeIf { it.isNotBlank() }
            ?: intent.getStringExtra(EXTRA_URL)
        if (!currentUrl.isNullOrBlank()) {
            outState.putString(EXTRA_SAVED_URL, currentUrl)
        }
    }
}

@Composable
fun WebViewScreen(
    initialUrl: String,
    initialTitle: String,
    viewModel: WebViewViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var webView by remember { mutableStateOf<WebView?>(null) }

    LaunchedEffect(initialUrl, initialTitle) {
        viewModel.initialize(initialUrl, initialTitle)
    }

    BackHandler(enabled = uiState.canGoBack) {
        webView?.goBack()
    }

    DisposableEffect(Unit) {
        onDispose {
            webView?.stopLoading()
            webView?.loadUrl("about:blank")
            webView?.destroy()
            webView = null
        }
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Text(
                            text = uiState.title,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(AppIcons.ArrowBack, contentDescription = "关闭")
                        }
                    },
                    actions = {
                        Box {
                            IconButton(onClick = { viewModel.setMenuVisible(true) }) {
                                Icon(AppIcons.MoreVert, contentDescription = "更多")
                            }
                            DropdownMenu(
                                expanded = uiState.showMenu,
                                onDismissRequest = { viewModel.setMenuVisible(false) }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("刷新") },
                                    onClick = {
                                        viewModel.setMenuVisible(false)
                                        webView?.reload()
                                    },
                                    leadingIcon = { Icon(AppIcons.Refresh, null) }
                                )
                                DropdownMenuItem(
                                    text = { Text("在浏览器中打开") },
                                    onClick = {
                                        viewModel.setMenuVisible(false)
                                        if (uiState.url.startsWith("http://") || uiState.url.startsWith("https://")) {
                                            BrowserLauncher.openExternal(context, uiState.url)
                                        } else {
                                            Toast.makeText(context, "当前内容没有可打开的链接", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    leadingIcon = { Icon(AppIcons.Link, null) }
                                )
                                DropdownMenuItem(
                                    text = { Text("复制链接") },
                                    onClick = {
                                        viewModel.setMenuVisible(false)
                                        if (uiState.url.isNotBlank()) {
                                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("url", uiState.url))
                                            Toast.makeText(context, "已复制到剪贴板", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "当前内容没有可复制的链接", Toast.LENGTH_SHORT).show()
                                        }
                                    },
                                    leadingIcon = { Icon(AppIcons.ContentCopy, null) }
                                )
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text("关闭") },
                                    onClick = {
                                        viewModel.setMenuVisible(false)
                                        onBack()
                                    },
                                    leadingIcon = { Icon(AppIcons.Close, null) }
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        scrolledContainerColor = MaterialTheme.colorScheme.background
                    )
                )
                if (uiState.progress < 1.0f) {
                    LinearProgressIndicator(
                        progress = { uiState.progress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                }
            }
        },
        bottomBar = {
            BottomAppBar(
                containerColor = MaterialTheme.colorScheme.surface,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp)
            ) {
                IconButton(
                    onClick = { webView?.goBack() },
                    enabled = uiState.canGoBack,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(AppIcons.ArrowBack, contentDescription = "后退")
                }
                IconButton(
                    onClick = { webView?.goForward() },
                    enabled = uiState.canGoForward,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(AppIcons.ArrowForward, contentDescription = "前进")
                }
                IconButton(
                    onClick = {
                        if (uiState.progress < 1.0f) {
                            webView?.stopLoading()
                        } else {
                            webView?.reload()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = if (uiState.progress < 1.0f) AppIcons.Close else AppIcons.Refresh,
                        contentDescription = if (uiState.progress < 1.0f) "停止" else "刷新"
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
        ) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        setupWebViewSettings()
                        webViewClient = object : WebViewClient() {
                            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                viewModel.onPageStarted(
                                    url = url,
                                    canGoBack = view?.canGoBack() ?: false,
                                    canGoForward = view?.canGoForward() ?: false
                                )
                            }

                            override fun onPageFinished(view: WebView?, url: String?) {
                                viewModel.onPageFinished(
                                    url = url,
                                    title = view?.title,
                                    canGoBack = view?.canGoBack() ?: false,
                                    canGoForward = view?.canGoForward() ?: false
                                )
                            }

                            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                val url = request?.url?.toString() ?: return false
                                if (BrowserLauncher.openInApp(context, url)) return true
                                if (!url.startsWith("http://") && !url.startsWith("https://")) {
                                    viewModel.requestExternalJump(url)
                                    return true
                                }
                                return false
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                viewModel.onProgressChanged(newProgress)
                            }

                            override fun onReceivedTitle(view: WebView?, title: String?) {
                                viewModel.onReceivedTitle(title)
                            }
                        }
                        setDownloadListener { downloadUrl, userAgent, contentDisposition, mimetype, _ ->
                            viewModel.requestDownload(
                                url = downloadUrl,
                                contentDisposition = contentDisposition,
                                mimeType = mimetype,
                                userAgent = userAgent,
                                referer = this.url
                            )
                        }
                        loadUrl(initialUrl)
                        webView = this
                    }
                },
                modifier = Modifier.fillMaxSize(),
                update = { view ->
                    webView = view
                }
            )
        }
    }

    if (uiState.showJumpDialog) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissJumpDialog() },
            title = { Text("外部应用跳转请求") },
            text = {
                Column {
                    Text("该网页请求打开外部应用，是否允许？")
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = uiState.pendingJumpUrl,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val jumpUrl = uiState.pendingJumpUrl
                    viewModel.dismissJumpDialog()
                    if (UrlSchemeHandler.isYunhuScheme(jumpUrl)) {
                        UrlSchemeHandler.handle(context, jumpUrl)
                    } else {
                        BrowserLauncher.openExternal(context, jumpUrl)
                    }
                }) {
                    Text("确定")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissJumpDialog() }) {
                    Text("忽略")
                }
            }
        )
    }

    if (uiState.showDownloadDialog) {
        val resolvedDownload = remember(
            uiState.pendingDownloadUrl,
            uiState.pendingContentDisposition,
            uiState.pendingMimeType
        ) {
            WebDownloadFileResolver.resolve(
                url = uiState.pendingDownloadUrl,
                contentDisposition = uiState.pendingContentDisposition,
                mimeType = uiState.pendingMimeType
            )
        }
        var editableFileName by remember(resolvedDownload) {
            mutableStateOf(resolvedDownload.fileName)
        }

        AlertDialog(
            onDismissRequest = { viewModel.dismissDownloadDialog() },
            title = { Text("下载文件") },
            text = {
                Column {
                    Text("该网站请求下载文件，是否继续？")
                    Spacer(Modifier.height(10.dp))
                    AppOutlinedTextField(
                        value = editableFileName,
                        onValueChange = { editableFileName = it },
                        label = { Text("文件名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    val downloadUrl = uiState.pendingDownloadUrl
                    val originalMimeType = uiState.pendingMimeType
                    val userAgent = uiState.pendingDownloadUserAgent
                    val referer = uiState.pendingDownloadReferer
                    val finalFileName = WebDownloadFileResolver.sanitizeFileName(editableFileName)
                        .ifBlank { resolvedDownload.fileName }
                    val safeMimeType = WebDownloadFileResolver.resolveSafeMimeTypeForName(
                        fileName = finalFileName,
                        originalMimeType = originalMimeType
                    )
                    viewModel.dismissDownloadDialog()
                    if (!downloadUrl.startsWith("http://", ignoreCase = true) &&
                        !downloadUrl.startsWith("https://", ignoreCase = true)
                    ) {
                        Toast.makeText(context, "不支持该下载链接协议", Toast.LENGTH_LONG).show()
                        return@Button
                    }
                    if (Environment.getExternalStorageState() != Environment.MEDIA_MOUNTED) {
                        Toast.makeText(context, "外部存储不可用", Toast.LENGTH_LONG).show()
                        return@Button
                    }
                    try {
                        val request = DownloadManager.Request(Uri.parse(downloadUrl)).apply {
                            if (!safeMimeType.isNullOrBlank()) {
                                setMimeType(safeMimeType)
                            }
                            runCatching { CookieManager.getInstance().getCookie(downloadUrl) }
                                .getOrNull()
                                ?.takeIf { it.isNotBlank() }
                                ?.let { addRequestHeader("Cookie", it) }
                            userAgent?.takeIf { it.isNotBlank() }?.let {
                                addRequestHeader("User-Agent", it)
                            }
                            referer?.takeIf { it.isNotBlank() }?.let {
                                addRequestHeader("Referer", it)
                            }
                            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, finalFileName)
                            setTitle(finalFileName)
                            setDescription("正在下载文件...")
                            setAllowedOverRoaming(true)
                            setAllowedOverMetered(true)
                        }
                        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
                        dm.enqueue(request)
                        Toast.makeText(context, "开始下载: $finalFileName", Toast.LENGTH_SHORT).show()
                    } catch (e: Exception) {
                        Toast.makeText(context, "下载失败: ${e.message}", Toast.LENGTH_LONG).show()
                    }
                }) {
                    Text("下载")
                }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissDownloadDialog() }) {
                    Text("取消")
                }
            }
        )
    }
}

@SuppressLint("SetJavaScriptEnabled")
private fun WebView.setupWebViewSettings() {
    settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        useWideViewPort = true
        loadWithOverviewMode = true
        setSupportZoom(true)
        builtInZoomControls = true
        displayZoomControls = false
        mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
        cacheMode = WebSettings.LOAD_DEFAULT
        userAgentString = "$userAgentString Murexide"
    }
    try {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(this, true)
    } catch (e: Exception) {
        Log.w("WebViewActivity", "设置CookieManager失败", e)
    }
}
