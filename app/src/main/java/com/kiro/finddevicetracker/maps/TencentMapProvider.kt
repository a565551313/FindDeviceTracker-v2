package com.kiro.finddevicetracker.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kiro.finddevicetracker.coord.CoordConverter.LatLng

/** 腾讯地图：使用 GCJ02 坐标。从原项目完全迁移。 */
class TencentMapProvider : MapProvider {
    override val id = "tencent"
    override val displayName = "腾讯地图"
    override val coordType = CoordType.GCJ02
    override val packageName = "com.tencent.map"

    override fun buildNavIntent(context: Context, dest: LatLng, label: String?): Intent? {
        val to = label?.let { Uri.encode(it) } ?: "目的地"
        val uri = Uri.parse(
            "qqmap://map/routeplan?type=drive&to=$to" +
                "&tocoord=${dest.lat},${dest.lng}&referer=findDeviceTracker"
        )
        return Intent(Intent.ACTION_VIEW, uri).setPackage(packageName)
    }
}
