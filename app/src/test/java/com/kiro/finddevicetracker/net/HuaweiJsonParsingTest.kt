package com.kiro.finddevicetracker.net

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class HuaweiJsonParsingTest {

    private fun JsonObject.optJsonObject(k: String): JsonObject? =
        this.get(k)?.takeIf { !it.isJsonNull && it.isJsonObject }?.asJsonObject

    private fun JsonObject.optStr(k: String): String =
        this.get(k)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.let {
            try { it.asString } catch (e: Exception) { "" }
        } ?: ""

    @Test
    fun testOfflineLocateResponseWithEmptyStringLocateInfo() {
        // Huawei cloud returns locateInfo as "" when device is offline or locating failed
        val rawJson = """{"code": 0, "locateInfo": "", "exeResult": "0"}"""
        val parsed = JsonParser.parseString(rawJson).asJsonObject

        // Using safe optJsonObject should return null and NOT throw ClassCastException
        val locateInfo = parsed.optJsonObject("locateInfo")
        assertNull(locateInfo)
        assertEquals("0", parsed.optStr("exeResult"))
    }

    @Test
    fun testValidLocateResponse() {
        val rawJson = """
            {
                "code": 0,
                "locateInfo": {
                    "coordinateInfo": {
                        "latitude": 39.9087,
                        "longitude": 116.3975,
                        "accuracy": 15.0,
                        "time": 1700000000000
                    },
                    "batteryStatus": {
                        "percentage": 85,
                        "isCharging": true
                    },
                    "isLockScreen": "1"
                },
                "exeResult": "1"
            }
        """.trimIndent()
        val parsed = JsonParser.parseString(rawJson).asJsonObject
        val locateInfo = parsed.optJsonObject("locateInfo")
        assertNotNull(locateInfo)

        val coord = locateInfo?.optJsonObject("coordinateInfo")
        assertNotNull(coord)
        val lat = coord?.get("latitude")?.asDouble
        assertEquals(39.9087, lat!!, 1e-5)
    }

    @Test
    fun testPrimitiveResponseSafelyHandled() {
        // Some gateway responses may return raw primitives like "0" or "true"
        val primitiveJson = """"0""""
        val parsed = JsonParser.parseString(primitiveJson)
        assertTrue(parsed.isJsonPrimitive)
        assertFalse(parsed.isJsonObject)
    }
}
