package com.kiro.finddevicetracker.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColorScheme = lightColorScheme(
    // Primary colors (克制的主色 - 墨绿色系)
    primary = ForestGreen,
    onPrimary = Color.White,
    primaryContainer = PaleGreen,
    onPrimaryContainer = ForestGreen,
    
    // Secondary colors (保持中性，避免过多强调色)
    secondary = OfflineGray,
    onSecondary = Color.White,
    secondaryContainer = OfflineGrayLight,
    onSecondaryContainer = OfflineGrayDark,
    
    // Tertiary colors (备用)
    tertiary = MintGreen,
    onTertiary = Color.Black,
    tertiaryContainer = PaleGreen,
    onTertiaryContainer = ForestGreen,
    
    // Background colors
    background = LightBackground,
    onBackground = LightTextPrimary,
    
    // Surface colors
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightTextSecondary,
    
    // Outline colors
    outline = LightOutline,
    outlineVariant = LightOutline.copy(alpha = 0.5f),
    
    // Error colors
    error = ErrorRed,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    
    // 状态色作为自定义颜色，不在 Material3 系统色中使用
)

private val DarkColorScheme = darkColorScheme(
    // Primary colors (克制的主色 - 墨绿色系，暗色下稍浅)
    primary = SageGreen,
    onPrimary = Color.Black,
    primaryContainer = ForestGreen,
    onPrimaryContainer = PaleGreen,
    
    // Secondary colors (保持中性)
    secondary = OfflineGrayLight,
    onSecondary = Color.Black,
    secondaryContainer = DarkSurfaceVariant,
    onSecondaryContainer = DarkTextSecondary,
    
    // Tertiary colors
    tertiary = MintGreen,
    onTertiary = Color.Black,
    tertiaryContainer = ForestGreen,
    onTertiaryContainer = PaleGreen,
    
    // Background colors
    background = DarkBackground,
    onBackground = DarkTextPrimary,
    
    // Surface colors
    surface = DarkSurface,
    onSurface = DarkTextPrimary,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkTextSecondary,
    
    // Outline colors
    outline = DarkOutline,
    outlineVariant = DarkOutline.copy(alpha = 0.5f),
    
    // Error colors
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
)

@Composable
fun FindDeviceTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    
    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}