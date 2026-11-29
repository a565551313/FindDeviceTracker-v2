package com.kiro.finddevicetracker.ui.screens

import android.annotation.SuppressLint
import android.webkit.*
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.kiro.finddevicetracker.net.CookieStore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 登录页：WebView 包装的原生体验：
 * - 隐藏浏览器外壳（无地址栏/工具栏），自定义标题栏
 * - 进入页面时清空旧会话 Cookie，防止残留过期状态陷入死循环
 * - 自动跳转登录表单页，检测到有效登录态后自动进入主界面
 * - 注入 CSS 隐藏扫码登录等无关入口，只留账号密码表单；验证码保持原生交互
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoginScreen(
    onLoginSuccess: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var isLoading by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loginSucceeded by remember { mutableStateOf(false) }
    var cookiePollJob by remember { mutableStateOf<Job?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    val store = remember { CookieStore(context) }

    // 隐藏华为登录页上扫码登录、广告位等无关元素，只留账号密码表单
    val hideNoiseCss = """
        (function(){
            var style = document.createElement('style');
            style.innerHTML = '.qr-login, .scan-login, .third-login, .ad-banner, .qrcode-wrapper { display:none !important; }';
            document.head.appendChild(style);
        })();
    """.trimIndent()

    fun resetAndReloadWebView(wv: WebView?) {
        store.clearAllAuth()
        val cookieMgr = CookieManager.getInstance()
        cookieMgr.removeAllCookies(null)
        cookieMgr.flush()
        WebStorage.getInstance().deleteAllData()
        wv?.clearCache(true)
        wv?.clearHistory()
        wv?.loadUrl("https://cloud.huawei.com/webFindPhone.html")
    }

    LaunchedEffect(Unit) {
        // 进入登录页面时清除旧 Cookie，确保用户可输入新凭据
        val cookieMgr = CookieManager.getInstance()
        cookieMgr.removeAllCookies(null)
        cookieMgr.flush()
        WebStorage.getInstance().deleteAllData()
        store.clearAllAuth()
    }

    DisposableEffect(Unit) {
        onDispose {
            cookiePollJob?.cancel()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("登录华为账号", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = {
                        isLoading = true
                        errorMessage = null
                        resetAndReloadWebView(webViewRef)
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "刷新重置")
                    }
                }
            )
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            AndroidView(
                factory = { ctx ->
                    val webView = WebView(ctx)
                    webViewRef = webView
                    val webSettings = webView.settings
                    webSettings.javaScriptEnabled = true
                    webSettings.domStorageEnabled = true
                    webSettings.loadWithOverviewMode = true
                    webSettings.useWideViewPort = true
                    webSettings.displayZoomControls = false
                    webSettings.builtInZoomControls = false
                    webSettings.cacheMode = WebSettings.LOAD_NO_CACHE

                    webView.webViewClient = object : WebViewClient() {
                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            isLoading = false
                            view?.evaluateJavascript(hideNoiseCss, null)

                            // 单一 Job 管理 Cookie 检测，避免重复创建多个轮询协程
                            if (cookiePollJob?.isActive != true && !loginSucceeded) {
                                cookiePollJob = scope.launch {
                                    while (isActive && !loginSucceeded) {
                                        val cookieMgr = CookieManager.getInstance()
                                        val c1 = cookieMgr.getCookie(url)
                                        val c2 = cookieMgr.getCookie("https://cloud.huawei.com")
                                        val c3 = cookieMgr.getCookie("https://id1.cloud.huawei.com")
                                        val combined = buildMap {
                                            if (c1 != null) putAll(CookieStore.parseCookie(c1))
                                            if (c2 != null) putAll(CookieStore.parseCookie(c2))
                                            if (c3 != null) putAll(CookieStore.parseCookie(c3))
                                        }

                                        val hasUserId = combined.keys.any { it.equals("USER_ID", ignoreCase = true) }
                                        if (hasUserId) {
                                            loginSucceeded = true
                                            store.mergeCookies(combined)
                                            delay(500)
                                            onLoginSuccess()
                                            break
                                        }
                                        delay(1000)
                                    }
                                }
                            }
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                            super.onPageStarted(view, url, favicon)
                            isLoading = true
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?
                        ) {
                            super.onReceivedError(view, request, error)
                            if (request?.isForMainFrame == true) {
                                errorMessage = "加载登录页面失败，请检查网络后重试"
                            }
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?
                        ): Boolean = false
                    }

                    resetAndReloadWebView(webView)
                    webView
                },
                modifier = Modifier.fillMaxSize()
            )

            // 自定义 Loading 遮罩
            AnimatedVisibility(
                visible = isLoading,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "正在准备登录",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // 失败态
            errorMessage?.let { msg ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(onClick = {
                            errorMessage = null
                            isLoading = true
                            resetAndReloadWebView(webViewRef)
                        }) {
                            Text("重试")
                        }
                    }
                }
            }
        }
    }
}
