package com.kiro.finddevicetracker.maps

import android.content.Context
import android.content.Intent
import com.kiro.finddevicetracker.coord.CoordConverter
import com.kiro.finddevicetracker.coord.CoordConverter.LatLng

/**
 * 可插拔地图 Provider 接口。
 *
 * 新增地图（例如 Apple Maps、Google Maps、某个国内新图）只需：
 *   1. 新建一个类实现本接口；
 *   2. 在 MapProviderRegistry 里 register 一个实例。
 * 核心代码、UI、导航调用方完全不用改。
 *
 * 从原项目 FindDeviceTracker 完全迁移。
 */
interface MapProvider {
    val id: String
    val displayName: String
    val coordType: CoordType
    val packageName: String?

    fun buildNavIntent(context: Context, dest: LatLng, label: String?): Intent?

    fun isInstalled(context: Context): Boolean {
        val pkg = packageName ?: return true
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (e: Exception) {
            false
        }
    }
}

enum class CoordType { GCJ02, BD09, WGS84 }

fun LatLng.toCoordType(target: CoordType): LatLng = when (target) {
    CoordType.GCJ02 -> this
    CoordType.BD09 -> CoordConverter.gcj02ToBd09(lat, lng)
    CoordType.WGS84 -> CoordConverter.gcj02ToWgs84(lat, lng)
}

sealed class NavResult {
    data class Launched(val providerId: String) : NavResult()
    data class NotInstalled(val providerId: String) : NavResult()
    data class Failed(val providerId: String, val reason: String) : NavResult()
}
