package com.kiro.finddevicetracker.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * FindDeviceTracker Color Palette
 *
 * Design principles:
 * 1. 克制、沉稳、信息密度适中，类似苹果"查找"App 调性
 * 2. 主色用克制的低饱和色（墨绿色系）
 * 3. 状态色独立管理：在线=绿色系，离线=灰色系，低电量=橙红色系
 * 4. 浅色/深色双主题作为一等公民
 */

// Primary color palette (克制的主色 - 墨绿色系)
val ForestGreen = Color(0xFF2E5A44)  // 深墨绿
val SageGreen = Color(0xFF5A8F78)    // 中墨绿
val MintGreen = Color(0xFF8BC4A9)    // 浅墨绿
val PaleGreen = Color(0xFFC7E6D5)    // 极浅墨绿

// Status colors (状态色 - 唯一强调色来源)
val OnlineGreen = Color(0xFF4CAF50)
val OnlineGreenLight = Color(0xFFC8E6C9)
val OnlineGreenDark = Color(0xFF388E3C)

val OfflineGray = Color(0xFF9E9E9E)
val OfflineGrayLight = Color(0xFFF5F5F5)
val OfflineGrayDark = Color(0xFF616161)

val LowBatteryOrange = Color(0xFFFF9800)
val LowBatteryRed = Color(0xFFF44336)

// Semantic colors
val ErrorRed = Color(0xFFD32F2F)
val WarningAmber = Color(0xFFFFA000)
val SuccessGreen = Color(0xFF4CAF50)
val InfoBlue = Color(0xFF2196F3)

// Neutral colors for light theme
val LightBackground = Color(0xFFFCFCFC)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFF5F5F5)
val LightOutline = Color(0xFFE0E0E0)
val LightTextPrimary = Color(0xFF1A1A1A)
val LightTextSecondary = Color(0xFF666666)
val LightTextTertiary = Color(0xFF999999)
val LightTextDisabled = Color(0xFFB3B3B3)

// Neutral colors for dark theme
val DarkBackground = Color(0xFF121212)
val DarkSurface = Color(0xFF1E1E1E)
val DarkSurfaceVariant = Color(0xFF2D2D2D)
val DarkOutline = Color(0xFF3D3D3D)
val DarkTextPrimary = Color(0xFFF0F0F0)
val DarkTextSecondary = Color(0xFFB3B3B3)
val DarkTextTertiary = Color(0xFF8A8A8A)
val DarkTextDisabled = Color(0xFF666666)
