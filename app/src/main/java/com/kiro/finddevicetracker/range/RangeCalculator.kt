package com.kiro.finddevicetracker.range

import com.kiro.finddevicetracker.coord.CoordConverter
import com.kiro.finddevicetracker.coord.CoordConverter.LatLng
import com.kiro.finddevicetracker.data.TrackPoint
import kotlin.math.*

/**
 * 活动范围计算：
 *   1) 凸包（Convex Hull）—— 活动外包边界 + 面积
 *   2) DBSCAN 简化聚类 —— 常去地点（家/公司）
 *   3) 地理围栏进出判定 —— 本地坐标计算，不额外请求接口
 *   4) 簇状气泡数据 —— 供 v2 新版可视化使用（替代原热力点堆叠）
 *
 * 算法逻辑从原项目 FindDeviceTracker 完全迁移，只有可视化呈现方式在 UI 层重做。
 */
object RangeCalculator {

    // ---------- 1. 凸包 ----------

    /** Andrew's monotone chain 凸包，输入 WGS84 点，输出按逆时针排列的顶点。 */
    fun convexHull(points: List<LatLng>): List<LatLng> {
        if (points.size < 3) return points.distinct()
        val sorted = points.distinct().sortedWith(compareBy({ it.lng }, { it.lat }))
        fun cross(o: LatLng, a: LatLng, b: LatLng) =
            (a.lng - o.lng) * (b.lat - o.lat) - (a.lat - o.lat) * (b.lng - o.lng)

        val lower = mutableListOf<LatLng>()
        for (p in sorted) {
            while (lower.size >= 2 && cross(lower[lower.size - 2], lower.last(), p) <= 0)
                lower.removeAt(lower.lastIndex)
            lower.add(p)
        }
        val upper = mutableListOf<LatLng>()
        for (p in sorted.asReversed()) {
            while (upper.size >= 2 && cross(upper[upper.size - 2], upper.last(), p) <= 0)
                upper.removeAt(upper.lastIndex)
            upper.add(p)
        }
        return (lower.dropLast(1) + upper.dropLast(1)).distinct()
    }

    /** 球面多边形面积（平方公里），顶点为 WGS84 凸包。 */
    fun areaKm2(hull: List<LatLng>): Double {
        if (hull.size < 3) return 0.0
        val r = 6371.0088 // km
        var sum = 0.0
        for (i in hull.indices) {
            val a = hull[i]
            val b = hull[(i + 1) % hull.size]
            sum += Math.toRadians(b.lng - a.lng) *
                (2 + sin(Math.toRadians(a.lat)) + sin(Math.toRadians(b.lat)))
        }
        return abs(sum * r * r / 2.0)
    }

    // ---------- 2. 常去地点聚类（DBSCAN 简化版） ----------

    data class HotSpot(
        val center: LatLng,
        val pointCount: Int,
        val radiusMeters: Double,
        val firstSeen: Long,
        val lastSeen: Long
    )

    /**
     * @param epsMeters  邻域半径
     * @param minPoints 构成簇的最少点数
     */
    fun findHotSpots(
        points: List<TrackPoint>,
        epsMeters: Double = 300.0,
        minPoints: Int = 5
    ): List<HotSpot> {
        val visited = BooleanArray(points.size)
        val clustered = BooleanArray(points.size)
        val spots = mutableListOf<HotSpot>()

        fun neighbors(i: Int): List<Int> {
            val a = LatLng(points[i].wgsLat, points[i].wgsLng)
            return points.indices.filter { j ->
                CoordConverter.distanceMeters(a, LatLng(points[j].wgsLat, points[j].wgsLng)) <= epsMeters
            }
        }

        for (i in points.indices) {
            if (visited[i]) continue
            visited[i] = true
            val nb = neighbors(i)
            if (nb.size < minPoints) continue
            val cluster = mutableListOf<Int>()
            val queue = ArrayDeque(nb)
            while (queue.isNotEmpty()) {
                val j = queue.removeFirst()
                if (!visited[j]) {
                    visited[j] = true
                    val jnb = neighbors(j)
                    if (jnb.size >= minPoints) queue.addAll(jnb)
                }
                if (!clustered[j]) { clustered[j] = true; cluster.add(j) }
            }
            val cLat = cluster.map { points[it].wgsLat }.average()
            val cLng = cluster.map { points[it].wgsLng }.average()
            val center = LatLng(cLat, cLng)
            val radius = cluster.maxOf { p ->
                CoordConverter.distanceMeters(center, LatLng(points[p].wgsLat, points[p].wgsLng))
            }
            spots.add(HotSpot(
                center = center,
                pointCount = cluster.size,
                radiusMeters = radius,
                firstSeen = cluster.minOf { points[it].time },
                lastSeen = cluster.maxOf { points[it].time }
            ))
        }
        return spots.sortedByDescending { it.pointCount }
    }

    // ---------- 3. 地理围栏进出 ----------

    data class FenceState(val inside: Boolean, val distanceMeters: Double)

    fun checkFence(
        point: LatLng,
        center: LatLng,
        radiusMeters: Float
    ): FenceState {
        val d = CoordConverter.distanceMeters(point, center)
        return FenceState(inside = d <= radiusMeters, distanceMeters = d)
    }

    // ---------- 4. 簇状气泡（v2 可视化用，替代原热力点） ----------

    data class ClusterBubble(val lat: Double, val lng: Double, val visitCount: Int, val radiusMeters: Double)

    /** 把常去地点聚类结果转换成气泡展示数据（到访次数用于气泡大小/数字）。 */
    fun clusterBubbles(points: List<TrackPoint>, epsMeters: Double = 300.0, minPoints: Int = 5): List<ClusterBubble> =
        findHotSpots(points, epsMeters, minPoints).map {
            ClusterBubble(it.center.lat, it.center.lng, it.pointCount, it.radiusMeters)
        }

    // 保留原热力点数据结构供需要网格密度场景使用（例如调试），默认不在 UI 中展示。
    data class HeatPoint(val lat: Double, val lng: Double, val weight: Float)

    fun heatPoints(points: List<TrackPoint>, gridMeters: Double = 200.0): List<HeatPoint> {
        val cell = gridMeters / 111_000.0
        val buckets = mutableMapOf<Pair<Int, Int>, MutableList<TrackPoint>>()
        points.forEach { p ->
            val key = (p.wgsLat / cell).toInt() to (p.wgsLng / cell).toInt()
            buckets.getOrPut(key) { mutableListOf() }.add(p)
        }
        return buckets.map { (_, list) ->
            HeatPoint(
                lat = list.map { it.wgsLat }.average(),
                lng = list.map { it.wgsLng }.average(),
                weight = list.size.toFloat()
            )
        }
    }
}
