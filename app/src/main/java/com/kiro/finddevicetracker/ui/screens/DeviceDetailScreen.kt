package com.kiro.finddevicetracker.ui.screens

import android.annotation.SuppressLint
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
import com.google.gson.Gson
import com.kiro.finddevicetracker.net.Device
import com.kiro.finddevicetracker.ui.components.BatteryIndicator
import com.kiro.finddevicetracker.ui.components.EmptyState
import com.kiro.finddevicetracker.ui.components.deviceStatusOf
import com.kiro.finddevicetracker.ui.repositoryOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 设备详情页（单设备视角，重写核心页面）：
 * - 大地图嵌入（WebView + Leaflet + 高德瓦片），三个独立图层开关：当前位置 / 历史轨迹 / 活动范围
 * - 底部可拖拽时间轴，按天回放：拖动时地图联动高亮对应时刻的轨迹
 * - "立即定位"（唤醒设备）与"自动刷新"（只读云端最新结果，不唤醒设备）明确分离
 * - 设备专属设置：记录轨迹、事件通知开关
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DeviceDetailScreen(
    deviceKey: String,
    onNavigateUp: () -> Unit,
    onActivityRangeClick: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember { repositoryOf(context) }
    val scope = rememberCoroutineScope()
    val gson = remember { Gson() }

    var device by remember { mutableStateOf<Device?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var mapReady by remember { mutableStateOf(false) }

    var showCurrentLocation by remember { mutableStateOf(true) }
    var showTrack by remember { mutableStateOf(false) }
    var showRange by remember { mutableStateOf(false) }

    var isLocating by remember { mutableStateOf(false) }
    var isAutoRefresh by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }

    var timelineExpanded by remember { mutableStateOf(false) }
    var timelineProgress by remember { mutableStateOf(1f) } // 0..1，1 表示回放到最新
    var dayPoints by remember { mutableStateOf<List<com.kiro.finddevicetracker.data.TrackPoint>>(emptyList()) }

    suspend fun loadDevice() {
        device = repo.cachedDevices().firstOrNull { it.key == deviceKey }
    }

    suspend fun refreshMapLayers() {
        val d = device ?: return
        val mapData = repo.mapData(deviceKey)
        webViewRef?.takeIf { mapReady }?.let { wv ->
            if (showCurrentLocation) {
                mapData.latest?.let {
                    wv.evaluateJavascript(
                        "updateDevice(${it.gcjLat}, ${it.gcjLng}, '${d.name}', '', ${it.accuracy ?: 0})", null
                    )
                }
            }
            if (showTrack) {
                wv.evaluateJavascript("drawTrack('${gson.toJson(mapData.trackGcj02.map { listOf(it.first, it.second) })}')", null)
            } else {
                wv.evaluateJavascript("drawTrack('[]')", null)
            }
            if (showRange) {
                wv.evaluateJavascript("drawHull('${gson.toJson(mapData.hullGcj02.map { listOf(it.first, it.second) })}')", null)
                wv.evaluateJavascript(
                    "drawBubbles('${gson.toJson(mapData.bubbles.map {
                        mapOf("lat" to it.lat, "lng" to it.lng, "visitCount" to it.visitCount, "radiusMeters" to it.radiusMeters)
                    })}')", null
                )
            } else {
                wv.evaluateJavascript("drawHull('[]')", null)
                wv.evaluateJavascript("drawBubbles('[]')", null)
            }
        }
        // 为时间轴回放准备当天轨迹点
        val today = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA).format(java.util.Date())
        dayPoints = repo.pointsByDay(deviceKey, 1)[today] ?: emptyList()
    }

    LaunchedEffect(deviceKey) {
        loadDevice()
        refreshMapLayers()
    }

    LaunchedEffect(showCurrentLocation, showTrack, showRange) { refreshMapLayers() }

    // WebView 的 map.html 加载完成（onPageFinished）后再补一次刷新，避免页面脚本未就绪时静默失败
    LaunchedEffect(mapReady) { if (mapReady) refreshMapLayers() }

    // 自动刷新：只查云端最新结果，不唤醒设备
    LaunchedEffect(isAutoRefresh) {
        while (isAutoRefresh) {
            device?.let { d ->
                val result = repo.pollOnce(d)
                statusMessage = result.message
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
        webViewRef?.evaluateJavascript(
            "highlightTrack('${gson.toJson(subset.map { listOf(it.gcjLat, it.gcjLng) })}')", null
        )
    }

    val currentDevice = device
    if (currentDevice == null) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text("设备") },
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
                }
            )
        }
    ) { paddingValues ->
        Box(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            // 真实地图：WebView + Leaflet + 高德瓦片
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.loadWithOverviewMode = true
                        settings.useWideViewPort = true
                        settings.allowFileAccess = true
                        webChromeClient = object : android.webkit.WebChromeClient() {
                            override fun onConsoleMessage(msg: android.webkit.ConsoleMessage): Boolean {
                                // 把地图页内部的 JS 报错/日志打到 Logcat，方便排查 Leaflet/瓦片加载问题
                                android.util.Log.d("FDT_MAP_JS", "${msg.message()} [${msg.sourceId()}:${msg.lineNumber()}]")
                                return true
                            }
                        }
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                super.onPageFinished(view, url)
                                // map.html 的脚本已就位，此时才能安全调用 updateDevice/drawTrack 等 JS 接口
                                mapReady = true
                            }
                        }
                        loadUrl("file:///android_asset/map/map.html")
                        webViewRef = this
                    }
                },
                modifier = Modifier.fillMaxWidth().height(320.dp)
            )

            // 图层开关
            Box(modifier = Modifier.fillMaxWidth().padding(top = 336.dp, start = 16.dp, end = 16.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("地图图层", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            FilterChip(
                                selected = showCurrentLocation,
                                onClick = { showCurrentLocation = !showCurrentLocation },
                                label = { Text("当前位置") },
                                leadingIcon = { Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                            )
                            FilterChip(
                                selected = showTrack,
                                onClick = { showTrack = !showTrack },
                                label = { Text("历史轨迹") },
                                leadingIcon = { Icon(Icons.Default.Timeline, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                            )
                            FilterChip(
                                selected = showRange,
                                onClick = { showRange = !showRange },
                                label = { Text("活动范围") },
                                leadingIcon = { Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                            )
                        }
                    }
                }
            }

            // 设备信息卡
            Box(modifier = Modifier.fillMaxWidth().padding(top = 440.dp, start = 16.dp, end = 16.dp)) {
                val status = deviceStatusOf(currentDevice)
                Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Column {
                                Text(currentDevice.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text("${status.description} · ${status.timeAgo}", style = MaterialTheme.typography.bodySmall, color = status.textColor)
                            }
                            currentDevice.lastLocation?.battery?.let {
                                BatteryIndicator(level = it, isCharging = currentDevice.lastLocation?.charging == true)
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Switch(
                                    checked = currentDevice.trackEnabled,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            repo.setTrackEnabled(currentDevice.key, checked)
                                            device = currentDevice.copy(trackEnabled = checked)
                                        }
                                    }
                                )
                                Text("记录轨迹", style = MaterialTheme.typography.labelSmall)
                            }
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Switch(
                                    checked = currentDevice.notifyEnabled,
                                    onCheckedChange = { checked ->
                                        scope.launch {
                                            repo.setNotifyEnabled(currentDevice.key, checked)
                                            device = currentDevice.copy(notifyEnabled = checked)
                                        }
                                    }
                                )
                                Text("事件通知", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
            }

            // 操作按钮：立即定位（唤醒设备） vs 自动刷新（只读云端，不唤醒）——两种机制明确分离
            Box(
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = if (timelineExpanded) 150.dp else 100.dp)
                    .align(Alignment.BottomCenter)
            ) {
                Column {
                    statusMessage?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 6.dp))
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                scope.launch {
                                    isLocating = true
                                    val result = repo.locateAndRecord(currentDevice)
                                    statusMessage = result.message
                                    refreshMapLayers()
                                    isLocating = false
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = !isLocating
                        ) {
                            if (isLocating) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("定位中…")
                            } else {
                                Icon(Icons.Default.LocationSearching, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("立即定位")
                            }
                        }
                        OutlinedButton(
                            onClick = { isAutoRefresh = !isAutoRefresh },
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isAutoRefresh) {
                                Icon(Icons.Default.Stop, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("停止自动刷新")
                            } else {
                                Icon(Icons.Default.PlayArrow, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("自动刷新")
                            }
                        }
                    }
                }
            }

            // 时间轴回放（按天）
            Box(modifier = Modifier.fillMaxWidth().padding(16.dp).align(Alignment.BottomCenter)) {
                Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("今天的轨迹回放", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                            IconButton(onClick = { timelineExpanded = !timelineExpanded }, modifier = Modifier.size(36.dp)) {
                                Icon(
                                    imageVector = if (timelineExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                    contentDescription = if (timelineExpanded) "收起" else "展开"
                                )
                            }
                        }
                        if (timelineExpanded) {
                            Spacer(modifier = Modifier.height(12.dp))
                            if (dayPoints.isEmpty()) {
                                Text("今天还没有轨迹数据", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("今天", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Text(timeFmt.format(java.util.Date(point.time)), style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
