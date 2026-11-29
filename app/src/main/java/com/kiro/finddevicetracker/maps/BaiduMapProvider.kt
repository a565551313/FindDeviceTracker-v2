package com.kiro.finddevicetracker.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kiro.finddevicetracker.coord.CoordConverter.LatLng

/** 百度地图：使用 BD09 坐标。 */
class BaiduMapProvider : MapProvider {
    override val id = "baidu"
    override val displayName = "百度地图"
    override val coordType = CoordType.BD09
    override val packageName = "com.baidu.BaiduMap"

    override fun buildNavIntent(context: Context, dest: LatLng, label: String?): Intent? {
        val name = label?.let { "&destination_name=${Uri.encode(it)}" } ?: ""
        val uri = Uri.parse(
            "baidumap://map/direction?destination=${dest.lat},${dest.lng}" +
                "$name&coord_type=bd09ll&mode=driving&src=findDeviceTracker"
        )
        return Intent(Intent.ACTION_VIEW, uri).setPackage(packageName)
    }
}
