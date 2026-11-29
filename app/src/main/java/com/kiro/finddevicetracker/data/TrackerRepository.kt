package com.kiro.finddevicetracker.data

import android.content.Context
import com.kiro.finddevicetracker.net.AuthExpiredException
import com.kiro.finddevicetracker.net.CookieStore
import com.kiro.finddevicetracker.net.Device
import com.kiro.finddevicetracker.net.HuaweiApi
import com.kiro.finddevicetracker.range.RangeCalculator
import com.kiro.finddevicetracker.coord.CoordConverter
import com.kiro.finddevicetracker.coord.CoordConverter.LatLng
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** 一次定位刷新的结果摘要。 */
data class RefreshResult(
    val deviceName: String,
    val ok: Boolean,
    val message: String,
    val geofenceEvents: List<String> = emptyList()
)

/** 把网络、数据库、围栏逻辑串起来的仓库。 */
class TrackerRepository(context: Context) {
    private val appContext = context.applicationContext
    private val dao = TrackerDatabase.get(context).dao()
    private val store = CookieStore(context)
    private val api = HuaweiApi(store)

    suspend fun refreshDevices(): Result<List<Device>> = try {
        val list = api.getDevices()
        val old = dao.devices().associate { it.key to (it.trackEnabled to it.notifyEnabled) }
        val entities = list.map {
            val (track, notify) = old[it.key] ?: (true to false)
            it.trackEnabled = track
            it.notifyEnabled = notify
            DeviceEntity(
                key = it.key, rawId = it.id, name = it.name, model = it.model,
                deviceType = it.deviceType, perDeviceType = it.perDeviceType,
                isShared = it.isShared, senderUserId = it.senderUserId,
                ownerName = it.ownerName,
                trackEnabled = track, notifyEnabled = notify
            )
        }
        dao.replaceDevices(entities)
        Result.success(list)
    } catch (e: Exception) {
        Result.failure(e)
    }

    suspend fun cachedDevices(): List<Device> = dao.devices().map {
        Device(
            id = it.rawId, key = it.key, name = it.name, model = it.model,
            deviceType = it.deviceType, perDeviceType = it.perDeviceType,
            isShared = it.isShared, senderUserId = it.senderUserId,
            ownerName = it.ownerName,
            trackEnabled = it.trackEnabled, notifyEnabled = it.notifyEnabled
        )
    }

    suspend fun setTrackEnabled(key: String, enabled: Boolean) = dao.setTrackEnabled(key, enabled)
    suspend fun setNotifyEnabled(key: String, enabled: Boolean) = dao.setNotifyEnabled(key, enabled)

    private suspend fun saveFix(device: Device, fix: com.kiro.finddevicetracker.net.LocateFix): TrackPoint {
        val wgsLat = fix.wgsLat ?: CoordConverter.gcj02ToWgs84(fix.gcjLat, fix.gcjLng).lat
        val wgsLng = fix.wgsLng ?: CoordConverter.gcj02ToWgs84(fix.gcjLat, fix.gcjLng).lng
        val point = TrackPoint(
            deviceId = device.key,
            time = fix.time,
            gcjLat = fix.gcjLat, gcjLng = fix.gcjLng,
            wgsLat = wgsLat,
            wgsLng = wgsLng,
            accuracy = fix.accuracy,
            battery = fix.battery
        )
        dao.addPoint(point)
        return point
    }

    /** 轻量刷新：只查云端最新结果，不唤醒设备（对应官方地图页的自动刷新）。 */
    suspend fun pollOnce(device: Device): RefreshResult = try {
        val fix = api.pollLatest(device)
        if (fix == null) RefreshResult(device.name, false, "云端暂无新位置")
        else {
            saveFix(device, fix)
            RefreshResult(device.name, true,
                "刷新 (${String.format("%.5f", fix.gcjLat)}, ${String.format("%.5f", fix.gcjLng)})")
        }
    } catch (e: AuthExpiredException) {
        RefreshResult(device.name, false, "登录态失效：${e.message}")
    } catch (e: Exception) {
        RefreshResult(device.name, false, "错误：${e.message}")
    }

    /** 定位一台设备并落库，同时做围栏进出判定。 */
    suspend fun locateAndRecord(device: Device): RefreshResult = try {
        val fix = api.locateAndWait(device)
        if (fix == null) {
            RefreshResult(device.name, false, "定位失败或设备离线")
        } else {
            val point = saveFix(device, fix)
            val events = checkGeofences(device.key, point)
            val msg = "定位成功 (${String.format("%.5f", fix.gcjLat)}, ${String.format("%.5f", fix.gcjLng)})"
            if (device.notifyEnabled && !isInDoNotDisturb(device.key)) {
                com.kiro.finddevicetracker.service.Notifier.notify(
                    appContext, device.key.hashCode(), "${device.name} 已定位", msg
                )
                events.forEach { e ->
                    com.kiro.finddevicetracker.service.Notifier.notify(
                        appContext, (device.key + e).hashCode(), "${device.name} 围栏事件", e
                    )
                }
            }
            RefreshResult(device.name, true, msg, events)
        }
    } catch (e: AuthExpiredException) {
        RefreshResult(device.name, false, "登录态失效：${e.message}")
    } catch (e: Exception) {
        RefreshResult(device.name, false, "错误：${e.message}")
    }

    /**
     * 刷新全部设备：限流并发（最多 3 台同时），避免一次性对多台设备下发定位
     * 触发华为限流。逐台结果汇总，单台失败不影响其它设备。
     */
    suspend fun locateAll(): List<RefreshResult> {
        val allDevices = cachedDevices().ifEmpty {
            refreshDevices().getOrElse { emptyList() }
        }
        val devices = allDevices.filter { it.trackEnabled }
        val results = mutableListOf<RefreshResult>()
        for (batch in devices.chunked(MAX_CONCURRENT_LOCATES)) {
            val partial: List<RefreshResult> = coroutineScope {
                batch.map { d -> async { locateAndRecord(d) } }.awaitAll()
            }
            results.addAll(partial)
        }
        return results
    }

    companion object {
        private const val MAX_CONCURRENT_LOCATES = 3
    }

    private suspend fun checkGeofences(deviceId: String, point: TrackPoint): List<String> {
        val out = mutableListOf<String>()
        val pos = LatLng(point.wgsLat, point.wgsLng)
        for (fence in dao.geofences().filter { it.deviceId == deviceId }) {
            val state = RangeCalculator.checkFence(
                pos,
                LatLng(fence.centerLat, fence.centerLng),
                fence.radiusMeters
            )
            val last = dao.recentEvents(100).firstOrNull {
                it.geofenceId == fence.id && it.deviceId == deviceId
            }
            val wasInside = last?.event == "enter"
            if (state.inside != wasInside) {
                val ev = if (state.inside) "enter" else "exit"
                dao.addEvent(GeofenceEvent(0, fence.id, deviceId, ev, point.time))
                out.add("${fence.name}: ${if (ev == "enter") "进入" else "离开"}围栏")
            }
        }
        return out
    }

    /** 供地图页使用的聚合数据（坐标统一为 GCJ02，与高德底图坐标一致）。 */
    data class MapData(
        val latest: TrackPoint?,
        val trackGcj02: List<Pair<Double, Double>>,
        val hullGcj02: List<Pair<Double, Double>>,
        val bubbles: List<RangeCalculator.ClusterBubble>
    )

    suspend fun mapData(deviceKey: String, days: Int = 7): MapData {
        val from = System.currentTimeMillis() - days * 24L * 3600_000
        val pts = dao.points(deviceKey, from, System.currentTimeMillis())
        val track = pts.map { it.gcjLat to it.gcjLng }
        val wgsPts = pts.map { LatLng(it.wgsLat, it.wgsLng) }
        val hullWgs = RangeCalculator.convexHull(wgsPts)
        val hullGcj = hullWgs.map {
            val g = CoordConverter.wgs84ToGcj02(it.lat, it.lng)
            g.lat to g.lng
        }
        // 聚类算法基于 WGS84 距离计算，输出到地图展示前需将气泡中心转换为 GCJ02
        val bubbles = RangeCalculator.clusterBubbles(pts).map { b ->
            val g = CoordConverter.wgs84ToGcj02(b.lat, b.lng)
            b.copy(lat = g.lat, lng = g.lng)
        }
        return MapData(dao.lastPoint(deviceKey), track, hullGcj, bubbles)
    }

    /** 按天分段的轨迹点，供时间轴回放使用。key 为 "yyyy-MM-dd"。 */
    suspend fun pointsByDay(deviceKey: String, days: Int = 7): Map<String, List<TrackPoint>> {
        val from = System.currentTimeMillis() - days * 24L * 3600_000
        val pts = dao.points(deviceKey, from, System.currentTimeMillis())
        val fmt = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.CHINA)
        return pts.groupBy { fmt.format(java.util.Date(it.time)) }
    }

    /** 常去地点列表（供活动范围页展示：到访次数、最近到访时间）。 */
    suspend fun frequentPlaces(deviceKey: String, days: Int = 30): List<RangeCalculator.HotSpot> {
        val from = System.currentTimeMillis() - days * 24L * 3600_000
        val pts = dao.points(deviceKey, from, System.currentTimeMillis())
        return RangeCalculator.findHotSpots(pts)
    }

    // ---------- 围栏管理 ----------
    suspend fun geofencesFor(deviceKey: String): List<GeofenceEntity> =
        dao.geofences().filter { it.deviceId == deviceKey }

    suspend fun saveGeofence(fence: GeofenceEntity) = dao.saveGeofence(fence)
    suspend fun deleteGeofence(id: Long) = dao.deleteGeofence(id)

    // ---------- 免打扰矩阵（每设备 + 时间段） ----------
    suspend fun doNotDisturbTimes(deviceKey: String): List<DoNotDisturbTime> =
        dao.doNotDisturbTimes(deviceKey)

    suspend fun saveDoNotDisturbTime(dnd: DoNotDisturbTime) = dao.saveDoNotDisturbTime(dnd)
    suspend fun deleteDoNotDisturbTime(id: Long) = dao.deleteDoNotDisturbTime(id)

    /** 判断此刻该设备是否处于免打扰时间段内。 */
    suspend fun isInDoNotDisturb(deviceKey: String, calendar: java.util.Calendar = java.util.Calendar.getInstance()): Boolean {
        val rules = dao.doNotDisturbTimes(deviceKey).filter { it.enabled }
        if (rules.isEmpty()) return false
        val weekday = calendar.get(java.util.Calendar.DAY_OF_WEEK) - 1 // 0=周日
        val minutesNow = calendar.get(java.util.Calendar.HOUR_OF_DAY) * 60 + calendar.get(java.util.Calendar.MINUTE)
        return rules.any { r ->
            val days = r.weekdays.split(",").mapNotNull { it.toIntOrNull() }
            if (weekday !in days) return@any false
            val start = r.startHour * 60 + r.startMinute
            val end = r.endHour * 60 + r.endMinute
            if (start <= end) minutesNow in start..end
            else minutesNow >= start || minutesNow <= end // 跨午夜（例如 22:00 ~ 07:00）
        }
    }

    suspend fun points(deviceId: String, from: Long, to: Long) = dao.points(deviceId, from, to)
    suspend fun lastPoint(deviceId: String) = dao.lastPoint(deviceId)
    suspend fun pruneOld(before: Long) = dao.pruneOld(before)

    fun store(): CookieStore = store
}
