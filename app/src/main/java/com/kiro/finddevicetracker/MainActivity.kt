package com.kiro.finddevicetracker

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.kiro.finddevicetracker.ui.navigation.FindDeviceApp
import com.kiro.finddevicetracker.ui.theme.FindDeviceTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        
        val store = (application as FindDeviceApplication).repository.store()
        
        setContent {
            var themeMode by remember { mutableStateOf(store.themeMode) }
            
            FindDeviceTheme(themeMode = themeMode) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    FindDeviceApp(
                        themeMode = themeMode,
                        onThemeModeChanged = { newMode ->
                            themeMode = newMode
                            store.themeMode = newMode
                        }
                    )
                }
            }
        }
    }
}
