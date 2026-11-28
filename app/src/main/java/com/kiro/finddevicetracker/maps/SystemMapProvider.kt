package com.kiro.finddevicetracker.maps

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kiro.finddevicetracker.coord.CoordConverter.LatLng

/**
 * 系统地图 / 通用兜底：使用 WGS84 的 geo: URI。
 * 从原项目完全迁移。
 */
class SystemMapProvider : MapProvider {
    override val id = "system"
    override val displayName = "系统地图（选择）"
    override val coordType = CoordType.WGS84
    override val packageName: String? = null

    override fun buildNavIntent(context: Context, dest: LatLng, label: String?): Intent? {
        val q = label?.let { Uri.encode(it) } ?: "${dest.lat},${dest.lng}"
        val uri = Uri.parse("geo:${dest.lat},${dest.lng}?q=${dest.lat},${dest.lng}($q)")
        return Intent(Intent.ACTION_VIEW, uri)
    }
}
