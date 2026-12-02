package com.kineticos.companion

import android.os.Bundle
import android.graphics.Color
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.kineticos.companion.ui.CompanionApp
import com.kineticos.companion.ui.theme.KineticTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The Kozu field is always dark, so system bar icons stay light whatever the system theme.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
        setContent {
            KineticTheme {
                CompanionApp(appVersion = version)
            }
        }
    }
}
