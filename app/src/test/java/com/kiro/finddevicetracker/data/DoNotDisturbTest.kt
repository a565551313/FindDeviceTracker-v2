package com.kiro.finddevicetracker.data

import org.junit.Assert.*
import org.junit.Test
import java.util.Calendar

class DoNotDisturbTest {

    private fun checkDndRule(
        rule: DoNotDisturbTime,
        weekday: Int, // 0=Sunday, 1=Monday... 6=Saturday
        hour: Int,
        minute: Int
    ): Boolean {
        if (!rule.enabled) return false
        val days = rule.weekdays.split(",").mapNotNull { it.toIntOrNull() }
        if (weekday !in days) return false
        val minutesNow = hour * 60 + minute
        val start = rule.startHour * 60 + rule.startMinute
        val end = rule.endHour * 60 + rule.endMinute
        return if (start <= end) minutesNow in start..end
        else minutesNow >= start || minutesNow <= end
    }

    @Test
    fun testSameDayInterval() {
        // Working hours rule: 09:00 - 18:00, weekdays only (1,2,3,4,5)
        val rule = DoNotDisturbTime(
            deviceId = "dev1",
            startHour = 9, startMinute = 0,
            endHour = 18, endMinute = 0,
            weekdays = "1,2,3,4,5",
            enabled = true
        )

        // Monday 14:30 -> In DND
        assertTrue(checkDndRule(rule, weekday = 1, hour = 14, minute = 30))
        // Monday 08:30 -> Not in DND
        assertFalse(checkDndRule(rule, weekday = 1, hour = 8, minute = 30))
        // Monday 18:30 -> Not in DND
        assertFalse(checkDndRule(rule, weekday = 1, hour = 18, minute = 30))
        // Sunday 14:30 -> Not in DND (Sunday is 0)
        assertFalse(checkDndRule(rule, weekday = 0, hour = 14, minute = 30))
    }

    @Test
    fun testCrossMidnightInterval() {
        // Night sleep rule: 22:00 - 07:00 next morning, every day (0,1,2,3,4,5,6)
        val rule = DoNotDisturbTime(
            deviceId = "dev1",
            startHour = 22, startMinute = 0,
            endHour = 7, endMinute = 0,
            weekdays = "0,1,2,3,4,5,6",
            enabled = true
        )

        // 23:30 -> In DND
        assertTrue(checkDndRule(rule, weekday = 3, hour = 23, minute = 30))
        // 03:15 -> In DND
        assertTrue(checkDndRule(rule, weekday = 3, hour = 3, minute = 15))
        // 07:00 -> In DND (boundary)
        assertTrue(checkDndRule(rule, weekday = 3, hour = 7, minute = 0))
        // 07:01 -> Not in DND
        assertFalse(checkDndRule(rule, weekday = 3, hour = 7, minute = 1))
        // 15:00 -> Not in DND
        assertFalse(checkDndRule(rule, weekday = 3, hour = 15, minute = 0))
    }

    @Test
    fun testDisabledRule() {
        val rule = DoNotDisturbTime(
            deviceId = "dev1",
            startHour = 0, startMinute = 0,
            endHour = 23, endMinute = 59,
            weekdays = "0,1,2,3,4,5,6",
            enabled = false
        )
        assertFalse(checkDndRule(rule, weekday = 1, hour = 12, minute = 0))
    }
}
