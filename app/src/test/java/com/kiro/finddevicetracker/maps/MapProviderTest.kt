package com.kiro.finddevicetracker.maps

import com.kiro.finddevicetracker.coord.CoordConverter
import com.kiro.finddevicetracker.coord.CoordConverter.LatLng
import org.junit.Assert.*
import org.junit.Test

class MapProviderTest {

    private val gcjCoord = LatLng(39.9087, 116.3975)

    @Test
    fun testToCoordType() {
        val gcj = gcjCoord.toCoordType(CoordType.GCJ02)
        assertEquals(gcjCoord.lat, gcj.lat, 1e-7)
        assertEquals(gcjCoord.lng, gcj.lng, 1e-7)

        val bd09 = gcjCoord.toCoordType(CoordType.BD09)
        assertNotEquals(gcjCoord.lat, bd09.lat)

        val wgs84 = gcjCoord.toCoordType(CoordType.WGS84)
        assertNotEquals(gcjCoord.lat, wgs84.lat)
    }

    @Test
    fun testMapProviderRegistryContainsAllProviders() {
        val all = MapProviderRegistry.all()
        val ids = all.map { it.id }

        assertTrue(ids.contains("amap"))
        assertTrue(ids.contains("baidu"))
        assertTrue(ids.contains("tencent"))
        assertTrue(ids.contains("system"))
    }

    @Test
    fun testMapProviderPreferredOrder() {
        val orderAmap = MapProviderRegistry.preferredOrder("amap")
        assertEquals("amap", orderAmap.first().id)
        // System map fallback should be last
        assertEquals("system", orderAmap.last().id)

        val orderBaidu = MapProviderRegistry.preferredOrder("baidu")
        assertEquals("baidu", orderBaidu.first().id)
        assertEquals("system", orderBaidu.last().id)
    }
}
