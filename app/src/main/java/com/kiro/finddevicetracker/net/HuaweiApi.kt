package com.kiro.finddevicetracker.net

import com.kiro.finddevicetracker.coord.CoordConverter
import com.google.gson.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * 华为云查找设备业务 API 客户端。
 * - 使用会话 Cookie 鉴权。
 * - 检测到 code=990 / HTTP 401/403 时自动重新登录（账密已存）并重试一次。
 * - 账密未存或登录触发验证码时抛 AuthExpiredException，UI 提示重新登录。
 */
class HuaweiApi(private val store: CookieStore) {

    private val gson = Gson()
    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()
    private val auth = HuaweiAuth(store)
    private val jsonType = "application/json;charset=UTF-8".toMediaType()

    private suspend fun post(path: String, payload: Map<String, Any?>): JsonObject =
        withContext(Dispatchers.IO) {
            val body = gson.toJson(payload).toRequestBody(jsonType)
            executeWithRetry(path, body)
        }

    private suspend fun executeWithRetry(path: String, body: RequestBody, retried: Boolean = false): JsonObject {
        if (!store.isCookieUsable() && !retried) {
            val filled = tryEnsureUserId(path)
            if (!filled && store.account.isNotEmpty() && store.password.isNotEmpty()) {
                reloginOrThrow()
            }
        }
        val req = Request.Builder()
            .url(HuaweiConstants.BASE_URL + path)
            .post(body)
            .headers(buildHeaders())
            .build()
        val (status, text) = client.newCall(req).execute().use { resp ->
            resp.code to resp.body?.string().orEmpty()
        }
        if (status == 401 || status == 403) {
            if (!retried && store.account.isNotEmpty() && store.password.isNotEmpty()) {
                reloginOrThrow()
                return executeWithRetry(path, body, true)
            }
            throw AuthExpiredException("登录会话已过期，请重新登录")
        }
        val parsed = try {
            JsonParser.parseString(text)
        } catch (e: Exception) {
            throw RuntimeException("响应非 JSON（登录态可能已失效）: ${text.take(120)}")
        }
        if (parsed == null || !parsed.isJsonObject) {
            throw RuntimeException("响应非 JSON 对象（登录态可能已失效）: ${text.take(120)}")
        }
        val obj = parsed.asJsonObject
        val code = obj.optInt("code", -1)
        val errInfo = obj.optStr("info")
        if (code == 990 || code == 401) {
            if (!retried && store.account.isNotEmpty() && store.password.isNotEmpty()) {
                reloginOrThrow()
                return executeWithRetry(path, body, true)
            }
            throw AuthExpiredException("登录状态已过期，请重新登录")
        }
        return obj
    }

    /**
     * Cookie 缺 USER_ID 时，用现有 Cookie 访问门户 /home，
     * 捕获服务端 Set-Cookie 里新下发的 USER_ID 等身份 Cookie 并合并。
     */
    private suspend fun tryEnsureUserId(forPath: String): Boolean = withContext(Dispatchers.IO) {
        if (store.cookieHeader.isEmpty()) return@withContext false
        val captured = mutableMapOf<String, String>()
        val probe = OkHttpClient.Builder()
            .followRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .cookieJar(object : CookieJar {
                override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                    cookies.forEach { captured[it.name] = it.value }
                }
                override fun loadForRequest(url: HttpUrl): List<Cookie> =
                    CookieStore.parseCookie(store.cookieHeader).map { (k, v) ->
                        Cookie.Builder().name(k).value(v).domain(url.host).path("/").build()
                    }
            }).build()
        try {
            val req = Request.Builder()
                .url(HuaweiConstants.BASE_URL + "/home")
                .header("User-Agent", HuaweiConstants.USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .build()
            probe.newCall(req).execute().use { it.body?.string() }
            if (captured.isNotEmpty()) store.mergeCookies(captured)
            store.isCookieUsable()
        } catch (e: Exception) {
            false
        }
    }

    private suspend fun reloginOrThrow() {
        if (store.account.isEmpty() || store.password.isEmpty()) {
            throw AuthExpiredException("登录状态已过期，请重新登录")
        }
        try {
            auth.login(store.account, store.password)
        } catch (e: LoginException) {
            throw AuthExpiredException("自动重新登录失败：${e.message}")
        }
    }

    private fun buildHeaders(): Headers {
        val b = Headers.Builder()
            .add("Accept", "application/json, text/plain, */*")
            .add("X-Requested-With", "XMLHttpRequest")
            .add("Origin", HuaweiConstants.BASE_URL)
            .add("Referer", HuaweiConstants.WEB_PORTAL)
            .add("User-Agent", HuaweiConstants.USER_AGENT)
            .add("x-hw-framework-type", "web")
            .add("x-hw-need-location", "1")
            .add("x-hw-trace-id", HuaweiConstants.traceId())
            .add("Content-Type", "application/json;charset=UTF-8")
        store.csrfToken()?.let { b.add("CSRFToken", it) }
        store.userId()?.let { b.add("userId", it) }
        if (store.cookieHeader.isNotEmpty()) b.add("Cookie", store.cookieHeader)
        return b.build()
    }

    /** 获取设备列表（含共享设备）。 */
    suspend fun getDevices(): List<Device> {
        val own = mutableListOf<Device>()
        for (tab in listOf(2, 1)) {
            val obj = post(HuaweiConstants.EP_DEVICE_LIST, mapOf(
                "traceId" to HuaweiConstants.traceId(),
                "tabLocation" to tab,
                "portalType" to 0,
                "deviceType" to 0
            ))
            val code = obj.optInt("code", -1)
            if (code != 0 && code != 1) continue
            obj.optJsonArray("deviceList")?.forEach { el ->
                val d = el.optJsonObject() ?: return@forEach
                val id = d.optStr("deviceId")
                if (id.isEmpty()) return@forEach
                own.add(Device(
                    id = id,
                    key = id,
                    name = d.optStr("deviceAliasName").ifEmpty { d.optStr("deviceName") }
                        .ifEmpty { d.optStr("model") }.ifEmpty { "Huawei device" },
                    model = d.optStr("model").ifEmpty { d.optStr("deviceTypeName") }.ifEmpty { null },
                    category = d.optStr("deviceCategory").ifEmpty { null },
                    deviceType = d.optInt("deviceType", 9),
                    perDeviceType = d.optStr("perDeviceType").ifEmpty { "0" }
                ))
            }
        }
        val shared = post(HuaweiConstants.EP_SHARE_GRANTS, mapOf("traceId" to HuaweiConstants.traceId()))
        val sharedCode = shared.optInt("code", -1)
        if (sharedCode == 0 || sharedCode == 1) {
            shared.optJsonArray("shareGrantInfoList")?.forEach { el ->
                val g = el.optJsonObject() ?: return@forEach
                val id = g.optStr("senderDeviceId")
                val sender = g.optStr("senderUserId")
                if (id.isEmpty() || sender.isEmpty()) return@forEach
                own.add(Device(
                    id = id,
                    key = "$sender:$id",
                    name = g.optStr("senderDeviceName").ifEmpty { "Family device" },
                    model = g.optStr("senderDeviceModel").ifEmpty { null },
                    deviceType = g.optInt("senderDeviceType", 9),
                    isShared = true,
                    senderUserId = sender,
                    ownerName = g.optStr("senderNickName").ifEmpty { g.optStr("senderName") }
                        .ifEmpty { null }
                ))
            }
        }
        return own.distinctBy { it.key }
    }

    /** 下发定位命令。返回是否成功。 */
    suspend fun locate(device: Device): Boolean {
        val obj = post(HuaweiConstants.EP_LOCATE, locatePayload(device))
        val code = obj.optInt("code", -1)
        return code == 0 || code == 1
    }

    /** 查询定位结果（单次）。 */
    suspend fun query(device: Device, sequence: Int): JsonObject =
        post(HuaweiConstants.EP_QUERY, queryPayload(device, sequence))

    /**
     * 轻量刷新：只查询云端最新定位结果，不下发 locate 唤醒设备。
     */
    suspend fun pollLatest(device: Device): LocateFix? {
        for (seq in 0..3) {
            val obj = query(device, seq)
            val code = obj.optInt("code", -1)
            if (code == 0 || code == 1) {
                parseLocate(obj)?.let { return it }
            } else if (code == 990 || code == 401) {
                throw AuthExpiredException("登录状态已过期，请重新登录")
            }
            if (seq < 3) delay(1000)
        }
        return null
    }

    /**
     * 完整定位：locate → 轮询 query，最多 30 秒、每 2 秒一次。
     */
    suspend fun locateAndWait(device: Device, timeoutMs: Long = 30_000): LocateFix? {
        locate(device)
        val deadline = System.currentTimeMillis() + timeoutMs
        var seq = 0
        while (System.currentTimeMillis() < deadline) {
            val obj = query(device, seq)
            val code = obj.optInt("code", -1)
            if (code == 0 || code == 1) {
                val fix = parseLocate(obj)
                if (fix != null) return fix
            } else if (code == 990 || code == 401) {
                throw AuthExpiredException("登录状态已过期，请重新登录")
            }
            seq++
            delay(2000)
        }
        return null
    }

    private fun locatePayload(d: Device) = mutableMapOf<String, Any?>(
        "deviceType" to d.deviceType,
        "deviceId" to d.id,
        "perDeviceType" to d.perDeviceType,
        "cptList" to "",
        "traceId" to HuaweiConstants.traceId()
    ).apply {
        if (d.isShared) { put("senderUserId", d.senderUserId); put("relationType", 2) }
    }

    private fun queryPayload(d: Device, seq: Int) = mutableMapOf<String, Any?>(
        "traceId" to HuaweiConstants.traceId(),
        "deviceId" to d.id,
        "deviceType" to d.deviceType,
        "perDeviceType" to d.perDeviceType,
        "sequence" to seq,
        "presetDevice" to false
    ).apply {
        if (d.isShared) { put("senderUserId", d.senderUserId); put("relationType", 2) }
    }

    /** 解析定位结果为 LocateFix（云端返回 GCJ02，同步算好 WGS84）。 */
    private fun parseLocate(obj: JsonObject): LocateFix? {
        val info = obj.optJsonObject("locateInfo") ?: obj
        val coord = info.optJsonObject("coordinateInfo")
        val batteryStatus = info.optJsonObject("batteryStatus") ?: obj.optJsonObject("batteryStatus")

        var lat = coord?.optDouble("latitude") 
            ?: info.optDouble("latitude") 
            ?: info.optDouble("lat")
        var lng = coord?.optDouble("longitude") 
            ?: info.optDouble("longitude") 
            ?: info.optDouble("lng")
        val wLat = coord?.optDouble("latitude_WGS") ?: info.optDouble("latitude_WGS")
        val wLng = coord?.optDouble("longitude_WGS") ?: info.optDouble("longitude_WGS")

        if ((lat == null || lng == null) && wLat != null && wLng != null) {
            val g = CoordConverter.wgs84ToGcj02(wLat, wLng)
            lat = g.lat; lng = g.lng
        }
        if (lat == null || lng == null || (lat == 0.0 && lng == 0.0)) return null

        val wgs = if (wLat != null && wLng != null) wLat to wLng
            else CoordConverter.gcj02ToWgs84(lat, lng).let { it.lat to it.lng }

        val batt = (batteryStatus?.optInt("percentage", -1)?.takeIf { it >= 0 }
            ?: batteryStatus?.optInt("battery", -1)?.takeIf { it >= 0 }
            ?: info.optInt("battery", -1).takeIf { it >= 0 })

        val time = (coord?.optLong("time") 
            ?: coord?.optLong("locateTime")
            ?: info.optLong("executeTime")
            ?: info.optLong("locateTime")
            ?: info.optLong("time")) ?: System.currentTimeMillis()

        val charging = batteryStatus?.get("isCharging")?.takeIf { it.isJsonPrimitive }?.let {
            try { it.asBoolean } catch (e: Exception) { null }
        } ?: info.get("isCharging")?.takeIf { it.isJsonPrimitive }?.let {
            try { it.asBoolean } catch (e: Exception) { null }
        }

        val screenLocked = (info.get("isLockScreen") ?: obj.get("isLockScreen"))?.takeIf { it.isJsonPrimitive }?.let {
            try { it.asString == "1" || it.asBoolean } catch (e: Exception) { null }
        }

        return LocateFix(
            gcjLat = lat, gcjLng = lng,
            wgsLat = wgs.first, wgsLng = wgs.second,
            accuracy = coord?.optDouble("accuracy") ?: info.optDouble("accuracy"),
            battery = batt,
            charging = charging,
            screenLocked = screenLocked,
            time = time,
            exResult = obj.optStr("exeResult").ifEmpty { info.optStr("exeResult") }.ifEmpty { null }
        )
    }

    private fun JsonObject.optJsonObject(k: String): JsonObject? =
        this.get(k)?.takeIf { !it.isJsonNull && it.isJsonObject }?.asJsonObject

    private fun JsonObject.optJsonArray(k: String): JsonArray? =
        this.get(k)?.takeIf { !it.isJsonNull && it.isJsonArray }?.asJsonArray

    private fun JsonElement.optJsonObject(): JsonObject? =
        this.takeIf { !it.isJsonNull && it.isJsonObject }?.asJsonObject

    private fun JsonObject.optStr(k: String): String =
        this.get(k)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.let {
            try { it.asString } catch (e: Exception) { "" }
        } ?: ""

    private fun JsonObject.optInt(k: String, default: Int): Int =
        this.get(k)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.let {
            it.asString.toIntOrNull() ?: try { it.asInt } catch (e: Exception) { default }
        } ?: default

    private fun JsonObject.optDouble(k: String): Double? =
        this.get(k)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.let {
            it.asString.toDoubleOrNull() ?: try { it.asDouble } catch (e: Exception) { null }
        }

    private fun JsonObject.optLong(k: String): Long? =
        this.get(k)?.takeIf { !it.isJsonNull && it.isJsonPrimitive }?.let {
            it.asString.toLongOrNull() ?: try { it.asLong } catch (e: Exception) { null }
        }
}
