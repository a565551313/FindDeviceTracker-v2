package com.kiro.finddevicetracker.range

import com.kiro.finddevicetracker.coord.CoordConverter.LatLng
import com.kiro.finddevicetracker.data.TrackPoint
import org.junit.Assert.*
import org.junit.Test

class RangeCalculatorTest {

    @Test
    fun testConvexHullWithTriangleAndInteriorPoints() {
        val p1 = LatLng(39.9, 116.3)
        val p2 = LatLng(39.9, 116.5)
        val p3 = LatLng(40.1, 116.4)
        val interior = LatLng(39.95, 116.4) // inside the triangle

        val hull = RangeCalculator.convexHull(listOf(p1, p2, p3, interior))
        assertEquals(3, hull.size)
        assertTrue(hull.contains(p1))
        assertTrue(hull.contains(p2))
        assertTrue(hull.contains(p3))
        assertFalse(hull.contains(interior))
    }

    @Test
    fun testConvexHullWithFewerThanThreePoints() {
        val p1 = LatLng(39.9, 116.3)
        val p2 = LatLng(39.9, 116.5)
        val hull = RangeCalculator.convexHull(listOf(p1, p2))
        assertEquals(2, hull.size)
    }

    @Test
    fun testAreaKm2() {
        val p1 = LatLng(39.9, 116.3)
        val p2 = LatLng(39.9, 116.5)
        val p3 = LatLng(40.1, 116.4)
        val area = RangeCalculator.areaKm2(listOf(p1, p2, p3))
        assertTrue("Area of triangle should be positive and realistic", area > 10.0 && area < 500.0)
    }

    @Test
    fun testCheckFence() {
        val center = LatLng(39.9087, 116.3975)
        val insidePoint = LatLng(39.9088, 116.3976) // ~15 meters away
        val outsidePoint = LatLng(39.9500, 116.4500) // ~6 km away

        val insideState = RangeCalculator.checkFence(insidePoint, center, 100f)
        assertTrue(insideState.inside)
        assertTrue(insideState.distanceMeters < 100.0)

        val outsideState = RangeCalculator.checkFence(outsidePoint, center, 100f)
        assertFalse(outsideState.inside)
        assertTrue(outsideState.distanceMeters > 1000.0)
    }

    @Test
    fun testFindHotSpotsAndClusterBubbles() {
        val now = System.currentTimeMillis()
        // Create 6 points near home (lat 39.900, lng 116.400)
        val homePoints = (0..5).map { i ->
            TrackPoint(
                deviceId = "dev1",
                time = now + i * 60_000,
                gcjLat = 39.9001 + i * 0.00005,
                gcjLng = 116.4001 + i * 0.00005,
                wgsLat = 39.9001 + i * 0.00005,
                wgsLng = 116.4001 + i * 0.00005,
                accuracy = 10.0,
                battery = 80
            )
        }

        // Create 2 isolated points (should not form a cluster with minPoints = 5)
        val isolatedPoints = listOf(
            TrackPoint(
                deviceId = "dev1",
                time = now + 10 * 60_000,
                gcjLat = 40.0, gcjLng = 116.5,
                wgsLat = 40.0, wgsLng = 116.5,
                accuracy = 10.0, battery = 80
            )
        )

        val allPoints = homePoints + isolatedPoints
        val spots = RangeCalculator.findHotSpots(allPoints, epsMeters = 300.0, minPoints = 5)
        assertEquals(1, spots.size)
        assertEquals(6, spots[0].pointCount)

        val bubbles = RangeCalculator.clusterBubbles(allPoints, epsMeters = 300.0, minPoints = 5)
        assertEquals(1, bubbles.size)
        assertEquals(6, bubbles[0].visitCount)
    }
}
