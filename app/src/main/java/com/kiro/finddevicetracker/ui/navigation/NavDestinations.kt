package com.kiro.finddevicetracker.ui.navigation

/**
 * Navigation destinations for FindDeviceTracker-v2
 * 
 * 新的导航架构（设备为中心）：
 * 1. 登录 → 主界面（必须登录成功才能进入）
 * 2. 主界面（设备总览）→ 设备详情页 → 活动范围页
 * 3. 我的（设置）页
 */

sealed class Screen(val route: String) {
    // Authentication
    object Login : Screen("login")
    
    // Main flow
    object Home : Screen("home") {
        // Device detail with parameters
        fun createRoute(deviceKey: String): String {
            return "deviceDetail/$deviceKey"
        }
    }
    
    object DeviceDetail : Screen("deviceDetail/{deviceKey}") {
        fun createRoute(deviceKey: String): String {
            return "deviceDetail/$deviceKey"
        }
    }
    
    object ActivityRange : Screen("activityRange/{deviceKey}") {
        fun createRoute(deviceKey: String): String {
            return "activityRange/$deviceKey"
        }
    }
    
    // Settings
    object Settings : Screen("settings")
    
    // Sub-screens
    object NotificationSettings : Screen("notificationSettings")
    object PrivacySettings : Screen("privacySettings")
    object About : Screen("about")
}