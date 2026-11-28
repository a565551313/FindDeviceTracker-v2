package com.kiro.finddevicetracker.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import com.kiro.finddevicetracker.data.DoNotDisturbTime
import com.kiro.finddevicetracker.net.Device
import com.kiro.finddevicetracker.ui.repositoryOf
import kotlinx.coroutines.launch

/**
 * 通知免打扰矩阵设置：每设备 + 时间段独立配置。
 * 不同设备的免打扰需求往往不同（如小孩设备全天通知、自己的平板不用）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationSettingsScreen(
    onNavigateUp: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember { repositoryOf(context) }
    val scope = rememberCoroutineScope()

    var devices by remember { mutableStateOf<List<Device>>(emptyList()) }
    var rulesByDevice by remember { mutableStateOf<Map<String, List<DoNotDisturbTime>>>(emptyMap()) }
    var showAddDialogFor by remember { mutableStateOf<String?>(null) }

    suspend fun load() {
        val list = repo.cachedDevices()
        devices = list
        rulesByDevice = list.associate { it.key to repo.doNotDisturbTimes(it.key) }
    }

    LaunchedEffect(Unit) { load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("通知与免打扰") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier.fillMaxSize().padding(paddingValues).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            items(devices, key = { it.key }) { device ->
                val rules = rulesByDevice[device.key].orEmpty()
                Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(device.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            TextButton(onClick = { showAddDialogFor = device.key }) {
                                Text("添加时间段")
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        if (rules.isEmpty()) {
                            Text(
                                "全天接收该设备的通知",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            rules.forEach { rule ->
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            "%02d:%02d - %02d:%02d".format(rule.startHour, rule.startMinute, rule.endHour, rule.endMinute),
                                            style = MaterialTheme.typography.bodyMedium
                                        )
                                        Text(
                                            weekdaysLabel(rule.weekdays),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(
                                            checked = rule.enabled,
                                            onCheckedChange = { checked ->
                                                scope.launch { repo.saveDoNotDisturbTime(rule.copy(enabled = checked)); load() }
                                            }
                                        )
                                        IconButton(onClick = {
                                            scope.launch { repo.deleteDoNotDisturbTime(rule.id); load() }
                                        }) {
                                            Icon(androidx.compose.material.icons.Icons.Default.Close, contentDescription = "删除")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    showAddDialogFor?.let { deviceKey ->
        AddDndDialog(
            onDismiss = { showAddDialogFor = null },
            onConfirm = { startH, startM, endH, endM, weekdays ->
                scope.launch {
                    repo.saveDoNotDisturbTime(
                        DoNotDisturbTime(
                            deviceId = deviceKey,
                            startHour = startH, startMinute = startM,
                            endHour = endH, endMinute = endM,
                            weekdays = weekdays.joinToString(",")
                        )
                    )
                    load()
                }
                showAddDialogFor = null
            }
        )
    }
}

private fun weekdaysLabel(csv: String): String {
    val names = listOf("周日", "周一", "周二", "周三", "周四", "周五", "周六")
    val days = csv.split(",").mapNotNull { it.toIntOrNull() }.sorted()
    if (days.size == 7) return "每天"
    if (days == listOf(1, 2, 3, 4, 5)) return "工作日"
    if (days == listOf(0, 6)) return "周末"
    return days.joinToString("、") { names.getOrElse(it) { "" } }
}

@Composable
private fun AddDndDialog(
    onDismiss: () -> Unit,
    onConfirm: (startH: Int, startM: Int, endH: Int, endM: Int, weekdays: List<Int>) -> Unit
) {
    var startHour by remember { mutableStateOf("22") }
    var endHour by remember { mutableStateOf("7") }
    var preset by remember { mutableStateOf(0) } // 0=每天 1=工作日 2=周末

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("添加免打扰时间段") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = startHour, onValueChange = { startHour = it },
                        label = { Text("开始（时）") }, modifier = Modifier.weight(1f), singleLine = true
                    )
                    OutlinedTextField(
                        value = endHour, onValueChange = { endHour = it },
                        label = { Text("结束（时）") }, modifier = Modifier.weight(1f), singleLine = true
                    )
                }
                Text("适用范围", style = MaterialTheme.typography.labelMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = preset == 0, onClick = { preset = 0 }, label = { Text("每天") })
                    FilterChip(selected = preset == 1, onClick = { preset = 1 }, label = { Text("工作日") })
                    FilterChip(selected = preset == 2, onClick = { preset = 2 }, label = { Text("周末") })
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val sh = startHour.toIntOrNull() ?: return@TextButton
                val eh = endHour.toIntOrNull() ?: return@TextButton
                val days = when (preset) {
                    1 -> listOf(1, 2, 3, 4, 5)
                    2 -> listOf(0, 6)
                    else -> listOf(0, 1, 2, 3, 4, 5, 6)
                }
                onConfirm(sh, 0, eh, 0, days)
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
