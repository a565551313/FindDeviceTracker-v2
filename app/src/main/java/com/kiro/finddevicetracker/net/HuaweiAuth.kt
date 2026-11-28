package com.kiro.finddevicetracker.net

import com.google.gson.Gson
import com.google.gson.JsonObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * 华为云账号登录（账密直连路径）。复刻 auth.py 的流程：
 *   登录页 → getBaseSwitchInfo → getPageInfo → dev(设备指纹)
 *   → chkRisk → remoteLogin → 票据回调 → OAuth 授权 → /home → 收集 Cookie
 *
 * 注意：验证码/风控触发时无法全自动，会抛 LoginException 带 code。
 * v2 中这条路径仅作为 HuaweiApi 自动重登的后备；主登录路径是 LoginScreen 的 WebView。
 *
 * 从原项目 FindDeviceTracker 完全迁移，保持业务逻辑一致性。
 */
class HuaweiAuth(private val store: CookieStore) {

    private val jar = mutableMapOf<String, Cookie>()
    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
                cookies.forEach { jar[it.name] = it }
            }
            override fun loadForRequest(url: HttpUrl): List<Cookie> = jar.values.toList()
        })
        .build()
    private val gson = Gson()

    private var cversion = HuaweiConstants.CAS_CVERSION_BASE
    private var pageToken: String? = null
    private var pageTokenKey: String? = null

    /** 登录并返回门户 Cookie。account 支持手机号或邮箱。 */
    suspend fun login(
        account: String,
        password: String,
        loginId: String? = null,
        deviceId: String? = null
    ): LoginResult = withContext(Dispatchers.IO) {
        val userAccount = normalizeAccount(account)
        val prefixed = prefixedAccount(account)

        get(HuaweiConstants.CAS_LOGIN_PAGE, navHeaders())

        val sw = ajax("common/getBaseSwitchInfo", emptyMap(), withTokens = false)
        sw.optString("cookieVersion").takeIf { it.isNotEmpty() }?.let { cversion = it }

        val pageInfo = ajax("login/getPageInfo", mapOf("pageName" to "login"), withTokens = false)
        pageToken = pageInfo.optString("pageToken")
        pageTokenKey = pageInfo.optString("pageTokenKey")
        if (pageToken.isNullOrEmpty() || pageTokenKey.isNullOrEmpty())
            throw LoginException("账号网关未返回页面令牌")

        val fp = deviceId ?: java.util.UUID.randomUUID().toString().replace("-", "")
        ajax(
            "dev",
            baseParams() + mapOf(
                "fp" to fp, "reqClientType" to "7", "loginChannel" to "7000000"
            )
        )

        val common = mapOf(
            "lowLogin" to "",
            "service" to HuaweiConstants.PORTAL_LOGIN,
            "scope" to HuaweiConstants.PORTAL_SCOPE
        )

        ajax("chkRisk", mapOf("userAccount" to userAccount, "operType" to "0") + common)
        val withPrefix = ajax(
            "chkRisk",
            mapOf(
                "userAccount" to prefixed, "operType" to "12", "lowLogin" to "",
                "scope" to HuaweiConstants.PORTAL_SCOPE,
                "service" to HuaweiConstants.PORTAL_LOGIN,
                "registerCountry" to "CN"
            )
        )
        val siteId = withPrefix.optString("siteID").ifEmpty { HuaweiConstants.SITE_ID }

        val login = ajax(
            "remoteLogin",
            tokens() + mapOf(
                "loginUrl" to HuaweiConstants.PORTAL_LOGIN,
                "service" to HuaweiConstants.PORTAL_LOGIN,
                "scenesType" to "0",
                "scope" to HuaweiConstants.PORTAL_SCOPE,
                "quickAuth" to "false",
                "isThirdBind" to "0",
                "lowLogin" to "false",
                "userAccount" to userAccount,
                "password" to password,
                "siteID" to siteId
            ),
            withTokens = false
        )
        checkSuccess(login, "登录")
        val callback = login.optString("callbackURL")
        if (callback.isEmpty()) throw LoginException("登录成功但无回调地址")

        get(callback, navHeaders())
        completeOAuthIfNeeded(callback)
        get("${HuaweiConstants.BASE_URL}/home", navHeaders())

        val cookieHeader = jar.values.filter { it.domain.contains("cloud.huawei.com") }
            .joinToString("; ") { "${it.name}=${it.value}" }
        val csrf = jar["CSRFToken"]?.value
        val uid = jar["userId"]?.value
        val missing = listOf("token", "loginID", "siteID", "CSRFToken")
            .filter { jar[it] == null }
        if (missing.isNotEmpty())
            throw LoginException("门户未下发 Cookie: ${missing.joinToString()}（可能需要处理验证码）")

        store.cookieHeader = cookieHeader
        LoginResult(cookieHeader, uid, csrf, loginId, siteId)
    }

    private suspend fun completeOAuthIfNeeded(callback: String) {
        if (callback.contains("oauth-login", ignoreCase = true)) {
            throw LoginException(
                "登录票据需完成 OAuth 授权（可能需验证码），请在网页登录后手动粘贴 Cookie"
            )
        }
    }

    private fun checkSuccess(obj: JsonObject, action: String) {
        val code = obj.optString("errorCode")
        if (code.isNotEmpty() && code != "0") {
            throw LoginException(
                obj.optString("errorDesc").ifEmpty { "$action 失败 code=$code" }, code
            )
        }
    }

    private fun baseParams() = mapOf(
        "reqClientType" to HuaweiConstants.REQUEST_CLIENT_TYPE,
        "loginChannel" to HuaweiConstants.LOGIN_CHANNEL,
        "clientID" to HuaweiConstants.CLIENT_ID,
        "lang" to "zh-cn",
        "languageCode" to "zh-cn"
    )

    private fun tokens() = mapOf(
        "pageToken" to (pageToken ?: ""),
        "pageTokenKey" to (pageTokenKey ?: "")
    )

    private suspend fun ajax(
        action: String,
        values: Map<String, String>,
        withTokens: Boolean = true
    ): JsonObject = withContext(Dispatchers.IO) {
        val params = baseParams().toMutableMap()
        if (withTokens) params.putAll(tokens())
        params.putAll(values)
        val body = params.entries.joinToString("&") { (k, v) ->
            "$k=${URLEncoder.encode(v, "UTF-8")}"
        }.toRequestBody("application/x-www-form-urlencoded; charset=UTF-8".toMediaType())
        val url = "${HuaweiConstants.CAS_AJAX}/$action" +
            "?reflushCode=${Math.random()}&cVersion=$cversion"
        val req = Request.Builder().url(url).post(body)
            .headers(Headers.Builder()
                .add("User-Agent", HuaweiConstants.USER_AGENT)
                .add("Accept", "application/json, text/javascript, */*; q=0.01")
                .add("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
                .add("Origin", HuaweiConstants.CAS_BASE)
                .add("Referer", HuaweiConstants.CAS_LOGIN_PAGE)
                .add("X-Requested-With", "XMLHttpRequest")
                .build())
            .build()
        val text = client.newCall(req).execute().use { it.body?.string().orEmpty() }
        gson.fromJson(text, JsonObject::class.java) ?: JsonObject()
    }

    private suspend fun get(url: String, headers: Headers): String = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).headers(headers).build())
            .execute().use { it.body?.string().orEmpty() }
    }

    private fun navHeaders() = Headers.Builder()
        .add("User-Agent", HuaweiConstants.USER_AGENT)
        .add("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        .add("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.8")
        .add("Upgrade-Insecure-Requests", "1")
        .build()

    private fun normalizeAccount(account: String): String {
        val text = account.trim().replace(" ", "")
        if ("@" in text) return text
        val digits = text.replace(Regex("[^\\d]"), "")
        return when {
            digits.startsWith("0086") -> digits.removePrefix("0086")
            digits.startsWith("86") && digits.length >= 13 -> digits.removePrefix("86")
            else -> digits.ifEmpty { text }
        }
    }

    private fun prefixedAccount(account: String): String {
        val n = normalizeAccount(account)
        return if ("@" in n) n else "0086$n"
    }

    private fun JsonObject.optString(k: String): String = this.get(k)?.asString ?: ""
}
