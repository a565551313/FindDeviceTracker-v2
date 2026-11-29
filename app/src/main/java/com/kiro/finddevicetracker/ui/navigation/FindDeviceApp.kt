package com.kiro.finddevicetracker.ui.navigation

import android.webkit.CookieManager
import android.webkit.WebStorage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kiro.finddevicetracker.net.CookieStore
import com.kiro.finddevicetracker.ui.screens.*

@Composable
fun FindDeviceApp(
    themeMode: String = "system",
    onThemeModeChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val store = remember { CookieStore(context) }

    fun performLogout() {
        store.clearAllAuth()
        val cookieMgr = CookieManager.getInstance()
        cookieMgr.removeAllCookies(null)
        cookieMgr.flush()
        WebStorage.getInstance().deleteAllData()
        navController.navigate(Screen.Login.route) {
            popUpTo(0) { inclusive = true }
        }
    }

    // 已登录则跳过登录页，首次冷启动直达首页
    val startDestination = if (store.isCookieUsable()) Screen.Home.route else Screen.Login.route

    NavHost(
        navController = navController,
        startDestination = startDestination
    ) {
        // 登录页（必须登录成功才能访问主界面）
        composable(Screen.Login.route) {
            LoginScreen(
                onLoginSuccess = {
                    navController.navigate(Screen.Home.route) {
                        popUpTo(Screen.Login.route) { inclusive = true }
                    }
                }
            )
        }

        // 首页（设备总览）
        composable(Screen.Home.route) {
            HomeScreen(
                onDeviceClick = { deviceKey ->
                    navController.navigate(Screen.DeviceDetail.createRoute(deviceKey))
                },
                onActivityRangeClick = { deviceKey ->
                    navController.navigate(Screen.ActivityRange.createRoute(deviceKey))
                },
                onSettingsClick = {
                    navController.navigate(Screen.Settings.route)
                },
                onNavigateToLogin = {
                    performLogout()
                }
            )
        }

        // 设备详情页
        composable(Screen.DeviceDetail.route) { backStackEntry ->
            val deviceKey = backStackEntry.arguments?.getString("deviceKey") ?: ""
            DeviceDetailScreen(
                deviceKey = deviceKey,
                themeMode = themeMode,
                onNavigateUp = { navController.navigateUp() },
                onActivityRangeClick = {
                    navController.navigate(Screen.ActivityRange.createRoute(deviceKey))
                },
                onNavigateToLogin = {
                    performLogout()
                }
            )
        }

        // 活动范围页
        composable(Screen.ActivityRange.route) { backStackEntry ->
            val deviceKey = backStackEntry.arguments?.getString("deviceKey") ?: ""
            ActivityRangeScreen(
                deviceKey = deviceKey,
                onNavigateUp = { navController.navigateUp() }
            )
        }

        // 设置页（我的）
        composable(Screen.Settings.route) {
            SettingsScreen(
                themeMode = themeMode,
                onThemeModeChanged = onThemeModeChanged,
                onNavigateUp = { navController.navigateUp() },
                onNotificationSettingsClick = {
                    navController.navigate(Screen.NotificationSettings.route)
                },
                onPrivacySettingsClick = {
                    navController.navigate(Screen.PrivacySettings.route)
                },
                onAboutClick = {
                    navController.navigate(Screen.About.route)
                },
                onLogout = {
                    performLogout()
                }
            )
        }

        // 通知设置
        composable(Screen.NotificationSettings.route) {
            NotificationSettingsScreen(
                onNavigateUp = { navController.navigateUp() }
            )
        }

        // 隐私设置
        composable(Screen.PrivacySettings.route) {
            PrivacySettingsScreen(
                onNavigateUp = { navController.navigateUp() }
            )
        }

        // 关于
        composable(Screen.About.route) {
            AboutScreen(
                onNavigateUp = { navController.navigateUp() }
            )
        }
    }
}
