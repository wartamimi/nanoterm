package com.nanoterm.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nanoterm.app.settings.AppSettings
import com.nanoterm.app.ui.NanoTermApp
import com.nanoterm.app.ui.theme.NanoTermTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        val settingsFlow = container.settings.settings
        // Debug builds only: lets CI open a given screen for screenshots (adb shell am start --es route servers).
        val debugRoute = if (BuildConfig.DEBUG) intent?.getStringExtra("route") else null
        val debugLocal = BuildConfig.DEBUG && intent?.getBooleanExtra("newLocal", false) == true
        setContent {
            val settings by settingsFlow.collectAsStateWithLifecycle(AppSettings())
            NanoTermTheme(settings.themeMode) { NanoTermApp(debugRoute, debugLocal) }
        }
    }
}
