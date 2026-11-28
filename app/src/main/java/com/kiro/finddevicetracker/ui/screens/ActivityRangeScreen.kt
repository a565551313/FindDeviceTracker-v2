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
import com.kiro.finddevicetracker.data.GeofenceEntity
import com.kiro.finddevicetracker.range.RangeCalculator
import com.kiro.finddevicetracker.ui.components.EmptyState
import com.kiro.finddevicetracker.ui.repositoryOf
import kotlinx.coroutines.launch

/**
 * 活动范围页：常去地点列表（卡片：到访次数、最近到访时间）+ 地理围栏管理（列表，新增/删除）。
 * 凸包/聚类算法复用 RangeCalculator，这里只做可视化呈现。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ActivityRangeScreen(
    deviceKey: String,
    onNavigateUp: () -> Unit
) {
    val context = LocalContext.current
    val repo = remember { repositoryOf(context) }
    val scope = rememberCoroutineScope()

    var places by remember { mutableStateOf<List<RangeCalculator.HotSpot>>(emptyList()) }
    var fences by remember { mutableStateOf<List<GeofenceEntity>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var showAddFenceDialog by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }

    suspend fun load() {
        places = repo.frequentPlaces(deviceKey)
        fences = repo.geofencesFor(deviceKey)
        isLoading = false
    }

    LaunchedEffect(deviceKey) { load() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("活动范围") },
                navigationIcon = {
                    IconButton(onClick = onNavigateUp) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "返回")
                    }
                }
            )
        },
        floatingActionButton = {
            if (selectedTab == 1) {
                FloatingActionButton(onClick = { showAddFenceDialog = true }) {
                    Icon(Icons.Default.Add, contentDescription = "新增围栏")
                }
            }
        }
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("常去地点") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("地理围栏") })
            }

            if (isLoading) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else when (selectedTab) {
                0 -> if (places.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.Place,
                        title = "暂无常去地点",
                        description = "累积足够的定位数据后，会在这里展示经常停留的地方"
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(places) { place ->
                            val fmt = java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
                            Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(
                                            "常去地点 (${String.format("%.4f", place.center.lat)}, ${String.format("%.4f", place.center.lng)})",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        Text(
                                            "最近到访 ${fmt.format(java.util.Date(place.lastSeen))}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            "到访 ${place.pointCount} 次",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> if (fences.isEmpty()) {
                    EmptyState(
                        icon = Icons.Default.Shield,
                        title = "还没有设置围栏",
                        description = "添加围栏后，设备进出该区域会推送通知",
                        actionLabel = "新增围栏",
                        onAction = { showAddFenceDialog = true }
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(fences, key = { it.id }) { fence ->
                            Surface(shape = RoundedCornerShape(12.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column {
                                        Text(fence.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            "半径 ${fence.radiusMeters.toInt()} 米",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Switch(
                                            checked = fence.enabled,
                                            onCheckedChange = { checked ->
                                                scope.launch {
                                                    repo.saveGeofence(fence.copy(enabled = checked))
                                                    load()
                                                }
                                            }
                                        )
                                        IconButton(onClick = {
                                            scope.launch { repo.deleteGeofence(fence.id); load() }
                                        }) {
                                            Icon(Icons.Default.Delete, contentDescription = "删除")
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

    if (showAddFenceDialog) {
        AddGeofenceDialog(
            onDismiss = { showAddFenceDialog = false },
            onConfirm = { name, lat, lng, radius ->
                scope.launch {
                    repo.saveGeofence(
                        GeofenceEntity(
                            name = name, deviceId = deviceKey,
                            centerLat = lat, centerLng = lng, radiusMeters = radius
                        )
                    )
                    load()
                }
                showAddFenceDialog = false
            }
        )
    }
}

@Composable
private fun AddGeofenceDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, lat: Double, lng: Double, radius: Float) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf("") }
    var lng by remember { mutableStateOf("") }
    var radius by remember { mutableStateOf("300") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("新增围栏") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("围栏名称，如“家”") }, singleLine = true)
                OutlinedTextField(value = lat, onValueChange = { lat = it }, label = { Text("中心点纬度") }, singleLine = true)
                OutlinedTextField(value = lng, onValueChange = { lng = it }, label = { Text("中心点经度") }, singleLine = true)
                OutlinedTextField(value = radius, onValueChange = { radius = it }, label = { Text("半径（米）") }, singleLine = true)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val la = lat.toDoubleOrNull()
                val ln = lng.toDoubleOrNull()
                val r = radius.toFloatOrNull()
                if (name.isNotBlank() && la != null && ln != null && r != null) {
                    onConfirm(name, la, ln, r)
                }
            }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        }
    )
}
