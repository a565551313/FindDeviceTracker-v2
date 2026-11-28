package com.kiro.finddevicetracker.coord

import kotlin.math.*

/**
 * 中国区坐标系转换。
 *
 * 背景：华为云查找设备接口返回的经纬度是 GCJ02（俗称"火星坐标"）。
 * 各家地图使用的坐标系不同：
 *   - GCJ02：高德、腾讯
 *   - BD09 ：百度
 *   - WGS84：系统 geo: URI、Google Maps、大多数国际服务
 *
 * 不转换直接把 GCJ02 当 WGS84/BD09 用，会有 300~600 米偏移。
 *
 * 算法来源：公开的 GCJ02 加密算法（逆向实现 api.py:124-181 亦使用同一套）。
 * 
 * 从原项目完全迁移，保持业务逻辑一致性。
 */
object CoordConverter {

    private const val PI = 3.1415926535897932384626
    private const val A = 6378245.0          // 克拉索夫斯基椭球长半轴
    private const val EE = 0.00669342162296594323 // 偏心率平方

    data class LatLng(val lat: Double, val lng: Double)

    /** 判断是否在中国境外（境外 GCJ02 与 WGS84 基本一致，无需转换）。 */
    private fun outOfChina(lat: Double, lng: Double): Boolean {
        if (lng < 72.004 || lng > 137.8347) return true
        if (lat < 0.8293 || lat > 55.8271) return true
        return false
    }

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y +
            0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x +
            0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }

    /** WGS84 -> GCJ02（正向加密）。 */
    fun wgs84ToGcj02(lat: Double, lng: Double): LatLng {
        if (outOfChina(lat, lng)) return LatLng(lat, lng)
        var dLat = transformLat(lng - 105.0, lat - 35.0)
        var dLng = transformLng(lng - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = dLat * 180.0 / ((A * (1 - EE)) / (magic * sqrtMagic) * PI)
        dLng = dLng * 180.0 / (A / sqrtMagic * cos(radLat) * PI)
        return LatLng(lat + dLat, lng + dLng)
    }

    /** GCJ02 -> WGS84（逆向，用一次迭代近似，精度约 1~2 米，足够导航）。 */
    fun gcj02ToWgs84(lat: Double, lng: Double): LatLng {
        if (outOfChina(lat, lng)) return LatLng(lat, lng)
        val wgs = wgs84ToGcj02(lat, lng)
        return LatLng(lat - (wgs.lat - lat), lng - (wgs.lng - lng))
    }

    /** GCJ02 -> BD09。 */
    fun gcj02ToBd09(lat: Double, lng: Double): LatLng {
        if (outOfChina(lat, lng)) return LatLng(lat, lng)
        val z = sqrt(lng * lng + lat * lat) + 0.00002 * sin(lat * PI * 3000.0 / 180.0)
        val theta = atan2(lat, lng) + 0.000003 * cos(lng * PI * 3000.0 / 180.0)
        return LatLng(z * sin(theta) + 0.006, z * cos(theta) + 0.0065)
    }

    /** BD09 -> GCJ02。 */
    fun bd09ToGcj02(lat: Double, lng: Double): LatLng {
        if (outOfChina(lat, lng)) return LatLng(lat, lng)
        val x = lng - 0.0065
        val y = lat - 0.006
        val z = sqrt(x * x + y * y) - 0.00002 * sin(y * PI * 3000.0 / 180.0)
        val theta = atan2(y, x) - 0.000003 * cos(x * PI * 3000.0 / 180.0)
        return LatLng(z * sin(theta), z * cos(theta))
    }

    /** BD09 -> WGS84（先转 GCJ02 再转 WGS84）。 */
    fun bd09ToWgs84(lat: Double, lng: Double): LatLng {
        val gcj = bd09ToGcj02(lat, lng)
        return gcj02ToWgs84(gcj.lat, gcj.lng)
    }

    /** WGS84 -> BD09。 */
    fun wgs84ToBd09(lat: Double, lng: Double): LatLng {
        val gcj = wgs84ToGcj02(lat, lng)
        return gcj02ToBd09(gcj.lat, gcj.lng)
    }

    /** 两个坐标点之间的直线距离（米，Haversine）。 */
    fun distanceMeters(a: LatLng, b: LatLng): Double {
        val r = 6371000.0
        val dLat = Math.toRadians(b.lat - a.lat)
        val dLng = Math.toRadians(b.lng - a.lng)
        val s = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(a.lat)) * cos(Math.toRadians(b.lat)) * sin(dLng / 2).pow(2)
        return 2 * r * asin(sqrt(s))
    }
}