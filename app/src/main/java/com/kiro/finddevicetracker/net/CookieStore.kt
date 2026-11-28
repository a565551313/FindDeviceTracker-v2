package com.kiro.finddevicetracker.net

import android.content.Context
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import android.content.SharedPreferences

/**
 * 会话与账号的加密存储。
 * - Cookie/账号密码存 EncryptedSharedPreferences（密钥在 Android Keystore）。
 * - 每次请求前校验 Cookie 必备字段，失效则触发自动重登。
 *
 * 从原项目 FindDeviceTracker 完全迁移，保持业务逻辑一致性。
 */
class CookieStore(context: Context) {
    private val prefs: SharedPreferences = run {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "fdt_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    var cookieHeader: String
        get() = prefs.getString(KEY_COOKIE, "") ?: ""
        set(value) = prefs.edit().putString(KEY_COOKIE, value).apply()

    var account: String
        get() = prefs.getString(KEY_ACCOUNT, "") ?: ""
        set(value) = prefs.edit().putString(KEY_ACCOUNT, value).apply()

    var password: String
        get() = prefs.getString(KEY_PASSWORD, "") ?: ""
        set(value) = prefs.edit().putString(KEY_PASSWORD, value).apply()

    var rememberCredentials: Boolean
        get() = prefs.getBoolean(KEY_REMEMBER, true)
        set(value) = prefs.edit().putBoolean(KEY_REMEMBER, value).apply()

    var preferredMap: String?
        get() = prefs.getString(KEY_PREFERRED_MAP, null)
        set(value) = prefs.edit().putString(KEY_PREFERRED_MAP, value).apply()

    var intervalMinutes: Int
        get() = prefs.getInt(KEY_INTERVAL, 15)
        set(value) = prefs.edit().putInt(KEY_INTERVAL, value).apply()

    // v2 新增：主题模式 "light" / "dark" / "system"
    var themeMode: String
        get() = prefs.getString(KEY_THEME_MODE, "system") ?: "system"
        set(value) = prefs.edit().putString(KEY_THEME_MODE, value).apply()

    // v2 新增：自动刷新默认间隔（秒）
    var autoRefreshSeconds: Int
        get() = prefs.getInt(KEY_AUTO_REFRESH_SEC, 10)
        set(value) = prefs.edit().putInt(KEY_AUTO_REFRESH_SEC, value).apply()

    /**
     * Cookie 是否可用：会话 id + CSRF + user 三类缺一不可。
     * 参考逆向实现 cookie_is_usable()。
     */
    fun isCookieUsable(): Boolean {
        val names = parseCookie(cookieHeader).keys.map { it.lowercase() }
        val hasSession = names.any { it in setOf("jsessionid", "hwwafsesid", "token", "sessionid", "sid") }
        val hasCsrf = names.any { it in setOf("csrftoken", "hicloud_csrf", "csrf_token", "xsrf-token", "_csrf", "csrf") }
        // 业务接口头 userId 必须是 USER_ID；loginID 只是登录标识，不能替代。
        val hasUser = names.any { it in setOf("user_id", "userid", "uid") }
        return hasSession && hasCsrf && hasUser
    }

    fun csrfToken(): String? = parseCookie(cookieHeader).let { c ->
        listOf("CSRFToken", "hicloud_csrf", "csrfToken", "XSRF-TOKEN")
            .firstNotNullOfOrNull { c[it] }
    }

    fun userId(): String? = parseCookie(cookieHeader).let { c ->
        listOf("USER_ID", "userId", "uid").firstNotNullOfOrNull { c[it] }
    }

    fun clearSession() {
        prefs.edit().remove(KEY_COOKIE).apply()
    }

    /** 把服务端新下发的 Cookie 合并进现有 Cookie 头（同名覆盖）。 */
    fun mergeCookies(newOnes: Map<String, String>) {
        if (newOnes.isEmpty()) return
        val merged = parseCookie(cookieHeader).toMutableMap()
        newOnes.forEach { (k, v) -> merged[k] = v }
        cookieHeader = merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    companion object {
        private const val KEY_COOKIE = "cookie"
        private const val KEY_ACCOUNT = "account"
        private const val KEY_PASSWORD = "password"
        private const val KEY_REMEMBER = "remember"
        private const val KEY_PREFERRED_MAP = "preferred_map"
        private const val KEY_INTERVAL = "interval_minutes"
        private const val KEY_THEME_MODE = "theme_mode"
        private const val KEY_AUTO_REFRESH_SEC = "auto_refresh_seconds"

        fun parseCookie(raw: String): Map<String, String> {
            val out = mutableMapOf<String, String>()
            raw.split(";").map { it.trim() }.filter { "=" in it }.forEach {
                val (k, v) = it.split("=", limit = 2)
                out[k.trim()] = v.trim()
            }
            return out
        }
    }
}
