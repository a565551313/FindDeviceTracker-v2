package com.kiro.finddevicetracker.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kiro.finddevicetracker.net.Device
import com.kiro.finddevicetracker.ui.theme.*

/**
 * 设备卡片：图标 + 名字 + 人话状态行（如"3分钟前 · 家附近"）+ 电量图标。
 * 共享设备在名字旁加"共享自XX"小标签。
 */
@Composable
fun DeviceCard(
    device: Device,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val status = deviceStatusOf(device)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        tonalElevation = 1.dp,
        color = MaterialTheme.colorScheme.surface,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Default.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = device.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (device.isShared && device.ownerName != null) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                modifier = Modifier.height(20.dp)
                            ) {
                                Text(
                                    text = "共享自${device.ownerName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = status.dotColor,
                            modifier = Modifier.size(8.dp)
                        ) {}
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = status.description,
                            style = MaterialTheme.typography.bodyMedium,
                            color = status.textColor
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "· ${status.timeAgo}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            device.lastLocation?.battery?.let { level ->
                BatteryIndicator(level = level, isCharging = device.lastLocation?.charging == true)
            }
        }
    }
}

/** 根据设备最后更新时间和电量推导展示状态（在线/离线/低电量）。 */
data class DeviceDisplayStatus(
    val description: String,
    val timeAgo: String,
    val dotColor: androidx.compose.ui.graphics.Color,
    val textColor: androidx.compose.ui.graphics.Color
)

@Composable
fun deviceStatusOf(device: Device): DeviceDisplayStatus {
    val lastTime = device.lastLocation?.time ?: device.lastUpdateTime
    val diff = System.currentTimeMillis() - lastTime
    val timeAgo = when {
        lastTime <= 0 -> "暂无定位"
        diff < 60_000 -> "刚刚"
        diff < 3_600_000 -> "${diff / 60_000}分钟前"
        diff < 86_400_000 -> "${diff / 3_600_000}小时前"
        else -> "${diff / 86_400_000}天前"
    }
    val battery = device.lastLocation?.battery
    return when {
        lastTime <= 0 -> DeviceDisplayStatus("未定位", timeAgo, OfflineGray, OfflineGray)
        battery != null && battery <= 20 ->
            DeviceDisplayStatus("电量低", timeAgo, LowBatteryOrange, LowBatteryOrange)
        diff < 3_600_000 -> DeviceDisplayStatus("刚刚更新", timeAgo, OnlineGreen, OnlineGreen)
        diff < 10_800_000 -> DeviceDisplayStatus("在线", timeAgo, OnlineGreen, OnlineGreen)
        else -> DeviceDisplayStatus("离线", timeAgo, OfflineGray, OfflineGray)
    }
}

@Composable
fun BatteryIndicator(
    level: Int,
    isCharging: Boolean,
    size: Dp = 24.dp
) {
    val batteryColor = when {
        isCharging -> OnlineGreen
        level <= 20 -> LowBatteryRed
        level <= 40 -> LowBatteryOrange
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Icon(
        imageVector = when {
            isCharging -> Icons.Default.BatteryChargingFull
            level <= 20 -> Icons.Default.BatteryAlert
            level <= 60 -> Icons.Default.BatteryStd
            else -> Icons.Default.BatteryFull
        },
        contentDescription = "$level%",
        tint = batteryColor,
        modifier = Modifier.size(size)
    )
}
