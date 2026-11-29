package com.kiro.finddevicetracker.coord

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class CoordConverterTest {

    // Beijing Tiananmen coordinate (WGS84)
    private val bjWgsLat = 39.9087
    private val bjWgsLng = 116.3975

    @Test
    fun testWgs84ToGcj02AndBack() {
        val gcj = CoordConverter.wgs84ToGcj02(bjWgsLat, bjWgsLng)
        // GCJ02 should have offset in China
        assertTrue("GCJ02 latitude should differ from WGS84", abs(gcj.lat - bjWgsLat) > 0.0001)
        assertTrue("GCJ02 longitude should differ from WGS84", abs(gcj.lng - bjWgsLng) > 0.0001)

        val wgsRevert = CoordConverter.gcj02ToWgs84(gcj.lat, gcj.lng)
        val distance = CoordConverter.distanceMeters(
            CoordConverter.LatLng(bjWgsLat, bjWgsLng),
            CoordConverter.LatLng(wgsRevert.lat, wgsRevert.lng)
        )
        // Approximate iteration error should be less than 2 meters
        assertTrue("Revert distance should be < 2.0 meters, was: $distance", distance < 2.0)
    }

    @Test
    fun testGcj02ToBd09AndBack() {
        val gcj = CoordConverter.wgs84ToGcj02(bjWgsLat, bjWgsLng)
        val bd = CoordConverter.gcj02ToBd09(gcj.lat, gcj.lng)
        val gcjRevert = CoordConverter.bd09ToGcj02(bd.lat, bd.lng)

        val distance = CoordConverter.distanceMeters(
            CoordConverter.LatLng(gcj.lat, gcj.lng),
            CoordConverter.LatLng(gcjRevert.lat, gcjRevert.lng)
        )
        assertTrue("BD09 to GCJ02 round trip error should be < 1.0 meter, was: $distance", distance < 1.0)
    }

    @Test
    fun testOutOfChinaCoordinates() {
        // Tokyo coordinates (outside China)
        val tokyoLat = 35.6762
        val tokyoLng = 139.6503
        val gcj = CoordConverter.wgs84ToGcj02(tokyoLat, tokyoLng)
        assertEquals(tokyoLat, gcj.lat, 1e-6)
        assertEquals(tokyoLng, gcj.lng, 1e-6)
    }

    @Test
    fun testDistanceMeters() {
        val p1 = CoordConverter.LatLng(39.9087, 116.3975)
        val p2 = CoordConverter.LatLng(39.9087, 116.3975)
        assertEquals(0.0, CoordConverter.distanceMeters(p1, p2), 1e-3)

        // 1 degree latitude is approx 111,000 meters
        val p3 = CoordConverter.LatLng(40.9087, 116.3975)
        val dist = CoordConverter.distanceMeters(p1, p3)
        assertTrue("1 degree latitude should be ~111km, was $dist", dist in 110000.0..112000.0)
    }
}
