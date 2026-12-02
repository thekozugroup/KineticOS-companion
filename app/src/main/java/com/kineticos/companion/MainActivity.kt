package com.kineticos.companion

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.kineticos.companion.ui.CompanionApp
import com.kineticos.companion.ui.theme.KineticTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown"
        setContent {
            KineticTheme {
                CompanionApp(appVersion = version)
            }
        }
    }
}
