package com.kineticos.companion.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.tooling.preview.Preview
import com.kineticos.companion.ui.screens.DashboardScreen
import com.kineticos.companion.ui.screens.StubScreen
import com.kineticos.companion.ui.theme.KineticTheme

enum class Destination(val label: String, val icon: ImageVector) {
    Dashboard("Dashboard", Icons.Filled.Home),
    Files("Files", Icons.AutoMirrored.Filled.List),
    Remote("Remote", Icons.Filled.PlayArrow),
    Finder("Finder", Icons.Filled.Search),
    Settings("Settings", Icons.Filled.Settings),
}

/** Single-activity shell with bottom navigation. Each destination is a stub for now. */
@Composable
fun CompanionApp() {
    var current by rememberSaveable { mutableStateOf(Destination.Dashboard) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                Destination.entries.forEach { dest ->
                    NavigationBarItem(
                        selected = dest == current,
                        onClick = { current = dest },
                        icon = { Icon(dest.icon, contentDescription = dest.label) },
                        label = { Text(dest.label) },
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (current) {
            Destination.Dashboard -> DashboardScreen(modifier)
            else -> StubScreen(current.label, modifier)
        }
    }
}

@Preview
@Composable
private fun CompanionAppPreview() {
    KineticTheme { CompanionApp() }
}
