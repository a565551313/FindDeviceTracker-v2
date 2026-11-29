package com.kiro.finddevicetracker.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kiro.finddevicetracker.net.*
import com.kiro.finddevicetracker.ui.components.DeviceCard
import com.kiro.finddevicetracker.ui.components.EmptyState
import com.kiro.finddevicetracker.ui.repositoryOf
import kotlinx.coroutines.launch

/**
 * 首页（设备总览）：登录后进入，设备为中心的导航入口。
 * 按分组展示："我的设备" + 按联系人分组的"XX共享给我"。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    onDeviceClick: (String) -> Unit,
    onActivityRangeClick: (String) -> Unit,
    onSettingsClick: () -> Unit,
    onNavigateToLogin: () -> Unit = {}
) {
    val context = LocalContext.current
    val repo = remember { repositoryOf(context) }
    val scope = rememberCoroutineScope()

    var devices by remember { mutableStateOf<List<Device>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var isRefreshing by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var isAuthExpired by remember { mutableStateOf(false) }

    suspend fun load(forceRefresh: Boolean) {
        loadError = null
        isAuthExpired = false
        val cached = repo.cachedDevices()
        if (cached.isNotEmpty() && !forceRefresh) {
            devices = cached
            isLoading = false
            return
        }
        repo.refreshDevices().fold(
            onSuccess = { devices = it },
            onFailure = { e ->
                if (cached.isNotEmpty()) devices = cached
                if (e is AuthExpiredException || e.message?.contains("990") == true || e.message?.contains("401") == true) {
                    isAuthExpired = true
                }
                loadError = friendlyError(e)
            }
        )
        isLoading = false
    }

    LaunchedEffect(Unit) { load(forceRefresh = false) }

    val contactGroups = remember(devices) {
        devices.filter { it.isShared }
            .groupBy { it.ownerName ?: it.senderUserId }
            .map { (name, list) -> ContactGroup(list.first().senderUserId, name.toString(), list) }
    }
    val myDevices = remember(devices) { devices.filter { !it.isShared } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("查找设备") },
                actions = {
                    IconButton(onClick = {
                        scope.launch {
                            isRefreshing = true
                            load(forceRefresh = true)
                            isRefreshing = false
                        }
                    }) {
                        if (isRefreshing) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "刷新设备")
                        }
                    }
                    IconButton(onClick = onSettingsClick) {
                        Icon(Icons.Default.Settings, contentDescription = "设置")
                    }
                }
            )
        }
    ) { paddingValues ->
        when {
            isLoading -> Box(
                modifier = Modifier.fillMaxSize().padding(paddingValues),
                contentAlignment = Alignment.Center
            ) { CircularProgressIndicator() }

            devices.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize().padding(paddingValues)
            ) {
                if (isAuthExpired) {
                    EmptyState(
                        icon = Icons.Default.Lock,
                        title = "登录状态已过期",
                        description = "华为账号登录会话已失效，请重新登录以同步设备列表",
                        actionLabel = "重新登录",
                        onAction = onNavigateToLogin
                    )
                } else {
                    EmptyState(
                        icon = Icons.Default.PhoneAndroid,
                        title = if (loadError != null) "暂时无法获取设备" else "还没有设备",
                        description = loadError
                            ?: "登录账号下没有找到可用设备，确认账号下有已绑定的设备后，点击刷新重试",
                        actionLabel = "重新获取",
                        onAction = { scope.launch { isRefreshing = true; load(true); isRefreshing = false } }
                    )
                }
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize().padding(paddingValues).padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(vertical = 16.dp)
            ) {
                if (isAuthExpired) {
                    item {
                        Surface(
                            shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "登录态已失效，无法获取最新位置",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                TextButton(onClick = onNavigateToLogin) {
                                    Text("重新登录")
                                }
                            }
                        }
                    }
                }

                if (myDevices.isNotEmpty()) {
                    item {
                        Text(
                            text = "我的设备",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    items(myDevices, key = { it.key }) { device ->
                        DeviceCard(device = device, onClick = { onDeviceClick(device.key) })
                    }
                }

                contactGroups.forEach { group ->
                    item {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "${group.contactName}共享给我",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                    items(group.devices, key = { it.key }) { device ->
                        DeviceCard(device = device, onClick = { onDeviceClick(device.key) })
                    }
                }

                item {
                    Spacer(modifier = Modifier.height(8.dp))
                    Card(onClick = { onActivityRangeClick(devices.first().key) }, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(24.dp))
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text("查看活动范围", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("常去地点与地理围栏", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }
}

/** 把异常转成人话提示，不暴露内部错误码/技术词汇。 */
fun friendlyError(e: Throwable): String = when {
    e is AuthExpiredException || e.message?.contains("990") == true || e.message?.contains("401") == true ->
        "登录状态已过期，请重新登录"
    else -> "网络出现问题，请检查网络后重试"
}
