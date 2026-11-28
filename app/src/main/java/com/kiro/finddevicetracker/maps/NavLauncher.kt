package com.kiro.finddevicetracker.maps

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.kiro.finddevicetracker.coord.CoordConverter.LatLng

/**
 * 导航拉起器：把云端 GCJ02 坐标按目标地图的坐标系转换后拉起 App。
 * 自动按偏好顺序回退：百度没装就用高德，高德没装用腾讯，最后系统地图。
 * 从原项目 FindDeviceTracker 完全迁移。
 */
object NavLauncher {

    fun navigate(
        context: Context,
        destGcj02: LatLng,
        providerId: String? = null,
        label: String? = null,
        preferredOrder: List<String> = emptyList()
    ): NavResult {
        val candidates = buildCandidateList(providerId, preferredOrder)

        for (provider in candidates) {
            if (!provider.isInstalled(context)) continue
            val dest = destGcj02.toCoordType(provider.coordType)
            val intent = try {
                provider.buildNavIntent(context, dest, label)
            } catch (e: Exception) {
                return NavResult.Failed(provider.id, e.message ?: "构建 Intent 失败")
            } ?: continue

            return try {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val resolves = intent.resolveActivity(context.packageManager) != null ||
                    queryImplicitly(context, intent)
                if (resolves) {
                    context.startActivity(intent)
                    NavResult.Launched(provider.id)
                } else {
                    NavResult.NotInstalled(provider.id)
                }
            } catch (e: Exception) {
                NavResult.Failed(provider.id, e.message ?: "拉起失败")
            }
        }
        return NavResult.NotInstalled(providerId ?: "any")
    }

    private fun buildCandidateList(
        providerId: String?,
        preferredOrder: List<String>
    ): List<MapProvider> {
        if (providerId != null) {
            return MapProviderRegistry.get(providerId)?.let { listOf(it) }
                ?: emptyList()
        }
        val ordered = preferredOrder.mapNotNull { MapProviderRegistry.get(it) }
        val rest = MapProviderRegistry.preferredOrder(null).filterNot { it.id in preferredOrder }
        return (ordered + rest).sortedBy { if (it.id == "system") 1 else 0 }
    }

    private fun queryImplicitly(context: Context, intent: Intent): Boolean {
        return try {
            @Suppress("DEPRECATION")
            context.packageManager.queryIntentActivities(
                intent, PackageManager.MATCH_DEFAULT_ONLY
            ).isNotEmpty()
        } catch (e: Exception) {
            false
        }
    }

    fun installedProviders(context: Context): List<MapProvider> =
        MapProviderRegistry.all().filter { it.isInstalled(context) }
}
