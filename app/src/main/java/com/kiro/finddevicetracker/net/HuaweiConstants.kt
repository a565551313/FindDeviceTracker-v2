package com.kiro.finddevicetracker.net

/**
 * 华为云「查找设备」门户接口常量。
 * 来源：cloud.huawei.com/webFindPhone.html 门户的公开逆向实现
 * (ha-huawei-find-device/const.py, auth.py, api.py)，本 App 用 OkHttp 复刻。
 * 
 * 从原项目完全迁移，保持业务逻辑一致性。
 */
object HuaweiConstants {
    const val BASE_URL = "https://cloud.huawei.com"
    const val WEB_PORTAL = "$BASE_URL/webFindPhone.html"

    // CAS 账号登录网关
    const val CAS_BASE = "https://id1.cloud.huawei.com"
    const val CAS_LOGIN_PAGE = "$CAS_BASE/CAS/portal/login.html"
    const val CAS_AJAX = "$CAS_BASE/CAS/IDM_W/ajaxHandler"
    const val CAS_CVERSION_BASE = "UP_CAS_6.26.2.100"

    // 门户登录 / OAuth
    const val PORTAL_LOGIN = "$BASE_URL:443/others/login.action"
    const val PORTAL_SCOPE = "https://www.huawei.com/auth/account/pwdlowlogin"
    const val OAUTH_BASE = "https://oauth-login.cloud.huawei.com"
    const val OAUTH_LOGIN_BASE = "https://oauth-login1.cloud.huawei.com"
    const val OAUTH_REDIRECT_URI = "$BASE_URL:443/homeTransit"
    const val OAUTH_SCOPE = "openid"

    const val CLIENT_ID = "4805300"
    const val LOGIN_CHANNEL = "1000002"
    const val REQUEST_CLIENT_TYPE = "1"
    const val SITE_ID = "1"

    // 业务接口
    const val EP_DEVICE_LIST = "/findDevice/getMobileDeviceList"
    const val EP_SHARE_GRANTS = "/findDevice/getShareGrantInfo"
    const val EP_LOCATE = "/findDevice/locate"
    const val EP_QUERY = "/findDevice/queryLocateResult"
    const val EP_HEARTBEAT = "/heartbeatCheck"
    const val EP_BELL = "/findDevice/portalBellReq"
    const val EP_STOP_BELL = "/findDevice/portalStopBellReq"

    const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    /** traceId 格式：01100_02_<unix秒>_<8位随机数> */
    fun traceId(module: String = "01100"): String =
        "${module}_02_${System.currentTimeMillis() / 1000}_" +
            "%08d".format((0..99999999).random())
}