package com.kiro.finddevicetracker.ui.screens

import android.annotation.SuppressLint
import android.webkit.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.webkit.WebViewAssetLoader
import com.google.gson.Gson
import com.kiro.finddevicetracker.net.Device
import com.kiro.finddevicetracker.ui.components.BatteryIndicator
import com.kiro.finddevicetracker.ui.components.EmptyState
import com.kiro.finddevicetracker.ui.components.deviceStatusOf
import com.kiro.finddevicetracker.ui.repositoryOf
import com.kiro.finddevicetracker.ui.theme.isAppInDarkTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 设备详情页（单设备视角）：
 * - 地图嵌入（WebViewAssetLoader + Leaflet + 高德瓦片）
 * - 三个独立图层开关：当前位置 / 历史轨迹 / 活动范围
 * - 底部响应式滚动卡片：设备状态、定位操作、按天时间轴回放、活动范围快捷入口
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    deviceKey: String,
    themeMode: String = "system",
    onNavigateUp: () -> Unit,
    onActivityRangeClick: () -> Unit,
    onNavigateToLogin: () -> Unit = {}
) {
    val context = LocalContext.current
    val repo = remember { repositoryOf(context) }
    val scope = rememberCoroutineScope()
    val gson = remember { Gson() }
    val isDark = isAppInDarkTheme(themeMode)

    var device by remember { mutableStateOf<Device?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var mapReady by remember { mutableStateOf(false) }
    var mapError by remember { mutableStateOf<String?>(null) }

    var showCurrentLocation by remember { mutableStateOf(true) }
    var showTrack by remember { mutableStateOf(false) }
    var showRange by remember { mutableStateOf(false) }

    var isLocating by remember { mutableStateOf(false) }
    var isAutoRefresh by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isAuthExpired by remember { mutableStateOf(false) }

    var timelineExpanded by remember { mutableStateOf(false) }
    var timelineProgress by remember { mutableStateOf(1f) } // 0..1，1 表示回放到最新
    var dayPoints by remember { mutableStateOf<List<com.kiro.finddevicetracker.data.TrackPoint>>(emptyList()) }

    val assetLoader = remember {
        WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
            .build()
    }

    suspend fun loadDevice() {
        var d = repo.cachedDevices().firstOrNull { it.key == deviceKey }
        if (d == null) {
            repo.refreshDevices()
            d = repo.cachedDevices().firstOrNull { it.key == deviceKey }
        }
        device = d
    }

    suspend fun refreshMapLayers() {
        val d = device ?: return
        val mapData = repo.mapData(deviceKey)
        webViewRef?.takeIf { mapReady }?.let { wv ->
            wv.evaluateJavascript("setTheme('${if (isDark) "dark" else "light"}')", null)

            if (showCurrentLocation) {
                if (mapData.latest != null) {
                    val it = mapData.latest
                    val nameJson = gson.toJson(d.name)
                    wv.evaluateJavascript(
                        "updateDevice(${it.gcjLat}, ${it.gcjLng}, $nameJson, '', ${it.accuracy ?: 0})", null
                    )
                } else {
                    wv.evaluateJavascript("setHud('暂无该设备历史定位，请点击下方“立即定位”')", null)
                }
            }
            if (showTrack) {
                val trackJson = gson.toJson(mapData.trackGcj02.map { listOf(it.first, it.second) })
                wv.evaluateJavascript("drawTrack($trackJson)", null)
            } else {
                wv.evaluateJavascript("drawTrack([])", null)
            }
            if (showRange) {
                val hullJson = gson.toJson(mapData.hullGcj02.map { listOf(it.first, it.second) })
                wv.evaluateJavascript("drawHull($hullJson)", null)
                val bubblesJson = gson.toJson(mapData.bubbles.map {
                    mapOf("lat" to it.lat, "lng" to it.lng, "visitCount" to it.visitCount, "radiusMeters" to it.radiusMeters)
                })
                wv.evaluateJavascript("drawBubbles($bubblesJson)", null)
            } else {
                wv.evaluateJavascript("drawHull([])", null)
                wv.evaluateJavascript("drawBubbles([])", null)
            }
        }
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date())
        dayPoints = repo.pointsByDay(deviceKey, 1)[today] ?: emptyList()
    }

    LaunchedEffect(deviceKey) {
        loadDevice()
    }

    LaunchedEffect(webViewRef, mapReady, mapError) {
        if (webViewRef != null && !mapReady && mapError == null) {
            delay(15_000)
            if (!mapReady) mapError = "地图组件加载超时，请重试"
        }
    }

    LaunchedEffect(device, mapReady, showCurrentLocation, showTrack, showRange, isDark) {
        if (device != null && mapReady) {
            refreshMapLayers()
        }
    }

    // 自动刷新：只查云端最新结果，不唤醒设备
    LaunchedEffect(isAutoRefresh) {
        while (isAutoRefresh) {
            device?.let { d ->
                val result = repo.pollOnce(d)
                statusMessage = result.message
                if (result.message.contains("登录") || result.message.contains("失效") || result.message.contains("过期")) {
                    isAuthExpired = true
                }
            }
            refreshMapLayers()
            delay(10_000)
        }
    }

    // 时间轴拖拽联动：按进度截取当天轨迹并高亮
    fun applyTimelineHighlight(progress: Float) {
        if (dayPoints.isEmpty()) return
        val count = (dayPoints.size * progress).toInt().coerceIn(1, dayPoints.size)
        val subset = dayPoints.take(count)
        val highlightJson = gson.toJson(subset.map { listOf(it.gcjLat, it.gcjLng) })
        webViewRef?.evaluateJavascript("highlightTrack($highlightJson)", null)
    }

    val currentDevice = device
    if (currentDevice == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("设备详情") },
                    navigationIcon = {
                        IconButton(onClick = onNavigateUp) {
                            Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                        }
                    }
                )
            }
        ) { padding ->
            EmptyState(
                icon = Icons.Default.PhoneAndroid,
                title = "找不到这台设备",
                description = "设备可能已被移除，返回设备列表重试",
                actionLabel = "返回",
                onAction = onNavigateUp,
                modifier = Modifier.padding(padding)
            )
        }
        return
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(currentDevice.name) },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = onActivityRangeClick) {
                        Icon(Icons.Default.Map, contentDescription = "活动范围")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            // 本地地图接口就绪后立即注入数据，远程底图单独加载和重试。
            Box(modifier = Modifier.fillMaxWidth().height(280.dp)) {
                AndroidView(
                    factory = { ctx ->
                        WebView(ctx).apply {
                            val mapView = this
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.loadWithOverviewMode = true
                            settings.useWideViewPort = true
                            settings.cacheMode = WebSettings.LOAD_DEFAULT

                            addJavascriptInterface(object {
                                @JavascriptInterface
                                fun onReady() {
                                    mapView.post {
                                        if (webViewRef === mapView) {
                                            mapError = null
                                            mapReady = true
                                        }
                                    }
                                }
                            }, "MapHost")
                            webChromeClient = object : WebChromeClient() {
                                override fun onConsoleMessage(msg: ConsoleMessage): Boolean {
                                    android.util.Log.d("FDT_MAP_JS", "${msg.message()} [${msg.sourceId()}:${msg.lineNumber()}]")
                                    return true
                                }
                            }
                            webViewClient = object : WebViewClient() {
                                override fun shouldInterceptRequest(
                                    view: WebView?,
                                    request: WebResourceRequest?
                                ): WebResourceResponse? {
                                    val url = request?.url ?: return null
                                    return assetLoader.shouldInterceptRequest(url)
                                }

                                override fun onPageStarted(view: WebView?, url: String?, favicon: android.graphics.Bitmap?) {
                                    if (webViewRef === view) {
                                        mapReady = false
                                        mapError = null
                                    }
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    view?.evaluateJavascript("window.isMapReady === true") { ready ->
                                        if (webViewRef === view && ready == "true") {
                                            mapError = null
                                            mapReady = true
                                        }
                                    }
                                }

                                override fun onReceivedError(
                                    view: WebView?,
                                    request: WebResourceRequest?,
                                    error: WebResourceError?
                                ) {
                                    if (webViewRef === view && request?.isForMainFrame == true) {
                                        mapReady = false
                                        mapError = "地图页面加载失败，请重试"
                                        android.util.Log.e("FDT_MAP", "${error?.errorCode}: ${error?.description}")
                                    }
                                }
                            }
                            webViewRef = this
                            loadUrl("https://appassets.androidplatform.net/assets/map/map.html")
                        }
                    },
                    onRelease = { view ->
                        if (webViewRef === view) {
                            webViewRef = null
                            mapReady = false
                        }
                        view.removeJavascriptInterface("MapHost")
                        view.stopLoading()
                        view.destroy()
                    },
                    modifier = Modifier.fillMaxSize()
                )
                if (!mapReady) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            if (mapError == null) {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.height(8.dp))
                                Text("正在加载地图…", style = MaterialTheme.typography.bodySmall)
                            } else {
                                Text(mapError.orEmpty(), style = MaterialTheme.typography.bodySmall)
                                TextButton(onClick = {
                                    mapError = null
                                    webViewRef?.reload()
                                }) {
                                    Text("重新加载")
                                }
                            }
                        }
                    }
                }
            }

            // 可滚动的操作与信息面板
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (isAuthExpired) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "登录状态已过期，请重新登录",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            TextButton(onClick = onNavigateToLogin) {
                                Text("去登录")
                            }
                        }
                    }
                }

                // 图层开关
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            "地图图层",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = showCurrentLocation,
                                onClick = { showCurrentLocation = !showCurrentLocation },
                                label = { Text("当前位置") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.LocationOn,
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = showTrack,
                                onClick = { showTrack = !showTrack },
                                label = { Text("历史轨迹") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Timeline,
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            FilterChip(
                                selected = showRange,
                                onClick = { showRange = !showRange },
                                label = { Text("活动范围") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Map,
                                        contentDescription = null,
                                        modifier = Modifier.size(FilterChipDefaults.IconSize)
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 设备信息卡
                val status = deviceStatusOf(currentDevice)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    currentDevice.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    "${status.description} · ${status.timeAgo}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = status.textColor
                                )
                            }
                            currentDevice.lastLocation?.battery?.let {
                                BatteryIndicator(
                                    level = it,
                                    isCharging = currentDevice.lastLocation?.charging == true
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceAround
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("记录轨迹", style = MaterialTheme.typography.bodyMedium)
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = currentDevice.trackEnabled,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            repo.setTrackEnabled(currentDevice.key, checked)
                                            device = currentDevice.copy(trackEnabled = checked)
                                        }
                                    }
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("事件通知", style = MaterialTheme.typography.bodyMedium)
                                Spacer(modifier = Modifier.width(8.dp))
                                Switch(
                                    checked = currentDevice.notifyEnabled,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            repo.setNotifyEnabled(currentDevice.key, checked)
                                            device = currentDevice.copy(notifyEnabled = checked)
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // 操作按钮：立即定位 vs 自动刷新
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    statusMessage?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = {
                                scope.launch {
                                    isLocating = true
                                    isAuthExpired = false
                                    val result = repo.locateAndRecord(currentDevice)
                                    statusMessage = result.message
                                    if (result.message.contains("登录") || result.message.contains("失效") || result.message.contains("过期")) {
                                        isAuthExpired = true
                                    }
                                    refreshMapLayers()
                                    isLocating = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !isLocating
                        ) {
                            if (isLocating) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("定位中…")
                            } else {
                                Icon(Icons.Default.LocationSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("立即定位")
                            }
                        }
                        OutlinedButton(
                            onClick = { isAutoRefresh = !isAutoRefresh },
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isAutoRefresh) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("停止刷新")
                            } else {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("自动刷新")
                            }
                        }
                    }
                }

                // 时间轴回放卡片
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Schedule, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    "当天轨迹回放",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            IconButton(
                                onClick = { timelineExpanded = !timelineExpanded },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = if (timelineExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (timelineExpanded) "收起" else "展开"
                                )
                            }
                        }
                        if (timelineExpanded) {
                            Spacer(modifier = Modifier.height(12.dp))
                            if (dayPoints.isEmpty()) {
                                Text(
                                    "今天暂无历史轨迹记录",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                Slider(
                                    value = timelineProgress,
                                    onValueChange = {
                                        timelineProgress = it
                                        applyTimelineHighlight(it)
                                    },
                                    valueRange = 0f..1f,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                val idx = (dayPoints.size * timelineProgress).toInt().coerceIn(0, dayPoints.size - 1)
                                val point = dayPoints[idx]
                                val timeFmt = java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINA)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        "共 ${dayPoints.size} 个轨迹点",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        timeFmt.format(java.util.Date(point.time)),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                    }
                }

                // 活动范围快捷入口
                Card(
                    onClick = onActivityRangeClick,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Place, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(12.dp))
                            Column {
                                Text("常去地点与地理围栏", style = MaterialTheme.typography.titleSmall)
                                Text("查看停留统计与区域告警", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
                    }
                }
            }
        }
    }
}
