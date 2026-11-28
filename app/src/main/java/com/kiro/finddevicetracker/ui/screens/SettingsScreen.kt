package com.kiro.finddevicetracker.ui.screens

import androidx.compose.foundation.clickable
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
import com.kiro.finddevicetracker.net.CookieStore

/**
 * "我的"页：账号信息 + 全局设置（主题、采样间隔）+ 登录状态与重新登录入口。
 * Cookie 过期（约7天有效期）时，这里是重新登录的直接入口，而不是让用户自己摸索设置路径。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    onNavigateUp: () -> Unit,
    onNotificationSettingsClick: () -> Unit,
    onPrivacySettingsClick: () -> Unit,
    onAboutClick: () -> Unit,
    onLogout: () -> Unit
) {
    val context = LocalContext.current
    val store = remember { CookieStore(context) }

    var themeMode by remember { mutableStateOf(store.themeMode) }
    var intervalMinutes by remember { mutableStateOf(store.intervalMinutes) }
    val isLoggedIn = remember { store.isCookieUsable() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("我的") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier.fillMaxSize().padding(paddingValues).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 登录状态卡片
            Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            if (isLoggedIn) "已登录华为账号" else "登录状态已过期",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            if (isLoggedIn) "设备位置与轨迹正常同步中" else "请重新登录以继续查看设备位置",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (!isLoggedIn) {
                        Button(onClick = onLogout) { Text("重新登录") }
                    } else {
                        TextButton(onClick = onLogout) { Text("退出登录") }
                    }
                }
            }

            // 主题设置
            Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("外观", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(bottom = 12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("light" to "浅色", "dark" to "深色", "system" to "跟随系统").forEach { (value, label) ->
                            FilterChip(
                                selected = themeMode == value,
                                onClick = { themeMode = value; store.themeMode = value },
                                label = { Text(label) }
                            )
                        }
                    }
                }
            }

            // 采样间隔
            Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("后台采样间隔", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Text("$intervalMinutes 分钟", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Slider(
                        value = intervalMinutes.toFloat(),
                        onValueChange = {
                            intervalMinutes = it.toInt()
                            store.intervalMinutes = it.toInt()
                        },
                        valueRange = 5f..720f,
                        steps = 0
                    )
                    Text(
                        "5–720 分钟，间隔越短越耗电",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 其它入口
            Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                Column {
                    SettingsRow(icon = Icons.Default.Notifications, title = "通知与免打扰", onClick = onNotificationSettingsClick)
                    HorizontalDivider()
                    SettingsRow(icon = Icons.Default.Lock, title = "隐私与数据", onClick = onPrivacySettingsClick)
                    HorizontalDivider()
                    SettingsRow(icon = Icons.Default.Info, title = "关于", onClick = onAboutClick)
                }
            }
        }
    }
}

@Composable
private fun SettingsRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.bodyLarge)
        }
        Icon(Icons.Default.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}
