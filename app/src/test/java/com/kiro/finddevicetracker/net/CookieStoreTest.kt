package com.kiro.finddevicetracker.net

import org.junit.Assert.*
import org.junit.Test

class CookieStoreTest {

    @Test
    fun testParseCookie() {
        val raw = "JSESSIONID=abc12345; CSRFToken=xyz789; USER_ID=10001; theme=dark"
        val parsed = CookieStore.parseCookie(raw)

        assertEquals("abc12345", parsed["JSESSIONID"])
        assertEquals("xyz789", parsed["CSRFToken"])
        assertEquals("10001", parsed["USER_ID"])
        assertEquals("dark", parsed["theme"])
    }

    @Test
    fun testParseCookieWithEmptyAndWhitespace() {
        val raw = "  ; key1=val1; ; key2=val2=extra ;  "
        val parsed = CookieStore.parseCookie(raw)

        assertEquals("val1", parsed["key1"])
        assertEquals("val2=extra", parsed["key2"])
    }

    @Test
    fun testCookieUsabilityRules() {
        // Full valid cookie
        val validCookie = "JSESSIONID=sess1; CSRFToken=csrf1; USER_ID=u123"
        val validMap = CookieStore.parseCookie(validCookie).keys.map { it.lowercase() }
        val hasSession1 = validMap.any { it in setOf("jsessionid", "hwwafsesid", "token", "sessionid", "sid") }
        val hasCsrf1 = validMap.any { it in setOf("csrftoken", "hicloud_csrf", "csrf_token", "xsrf-token", "_csrf", "csrf") }
        val hasUser1 = validMap.any { it in setOf("user_id", "userid", "uid") }
        assertTrue(hasSession1 && hasCsrf1 && hasUser1)

        // Missing CSRF token
        val missingCsrf = "JSESSIONID=sess1; USER_ID=u123"
        val map2 = CookieStore.parseCookie(missingCsrf).keys.map { it.lowercase() }
        val hasCsrf2 = map2.any { it in setOf("csrftoken", "hicloud_csrf", "csrf_token", "xsrf-token", "_csrf", "csrf") }
        assertFalse(hasCsrf2)

        // Missing USER_ID (loginID alone is insufficient)
        val missingUser = "JSESSIONID=sess1; CSRFToken=csrf1; loginID=my_phone"
        val map3 = CookieStore.parseCookie(missingUser).keys.map { it.lowercase() }
        val hasUser3 = map3.any { it in setOf("user_id", "userid", "uid") }
        assertFalse(hasUser3)
    }
}
