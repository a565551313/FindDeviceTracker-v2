package com.kiro.finddevicetracker.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kiro.finddevicetracker.coord.CoordConverter.LatLng

/** 高德地图：使用 GCJ02 坐标。从原项目完全迁移。 */
class AmapProvider : MapProvider {
    override val id = "amap"
    override val displayName = "高德地图"
    override val coordType = CoordType.GCJ02
    override val packageName = "com.autonavi.minimap"

    override fun buildNavIntent(context: Context, dest: LatLng, label: String?): Intent? {
        val dname = label?.let { "&dname=${Uri.encode(it)}" } ?: ""
        val uri = Uri.parse(
            "androidamap://route?sourceApplication=findDeviceTracker" +
                "&dlat=${dest.lat}&dlon=${dest.lng}$dname&dev=0&t=0&m=0"
        )
        val intent = Intent(Intent.ACTION_VIEW, uri).setPackage(packageName)
        intent.addCategory(Intent.CATEGORY_DEFAULT)
        return intent
    }
}
