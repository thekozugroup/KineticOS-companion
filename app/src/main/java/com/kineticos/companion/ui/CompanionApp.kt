package com.kineticos.companion.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.preview.SampleStates
import com.kineticos.companion.ui.screens.DashboardScreen
import com.kineticos.companion.ui.screens.FilesScreen
import com.kineticos.companion.ui.screens.FinderScreen
import com.kineticos.companion.ui.screens.RemoteScreen
import com.kineticos.companion.ui.screens.SettingsScreen
import com.kineticos.companion.ui.theme.KineticTheme

enum class Destination(val label: String, val icon: ImageVector) {
    Dashboard("Dashboard", Icons.Filled.Home),
    Files("Files", Icons.AutoMirrored.Filled.List),
    Remote("Remote", Icons.Filled.PlayArrow),
    Finder("Finder", Icons.Filled.Search),
    Settings("Settings", Icons.Filled.Settings),
}

/** Stateful entry point: owns the device controller (fake transport for now). */
@Composable
fun CompanionApp(appVersion: String = "0.1.0") {
    val scope = rememberCoroutineScope()
    val controller = remember { DeviceController(scope, appVersion = appVersion) }
    val state by controller.state.collectAsState()
    var current by rememberSaveable { mutableStateOf(Destination.Dashboard) }

    BackHandler(enabled = current == Destination.Files && state.files.openFolder != null) { controller.closeFolder() }
    BackHandler(enabled = current != Destination.Dashboard && state.files.openFolder == null) {
        current = Destination.Dashboard
    }

    val view = LocalView.current
    DisposableEffect(state.settings.keepAwake) {
        view.keepScreenOn = state.settings.keepAwake
        onDispose { view.keepScreenOn = false }
    }

    CompanionScaffold(current, { current = it }, state, controller)
}

/** Stateless shell: bottom navigation plus the current screen. Screenshot tests render this. */
@Composable
fun CompanionScaffold(
    current: Destination,
    onNavigate: (Destination) -> Unit,
    state: CompanionState,
    actions: CompanionActions,
) {
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                Destination.entries.forEach { dest ->
                    NavigationBarItem(
                        selected = dest == current,
                        onClick = { onNavigate(dest) },
                        icon = { Icon(dest.icon, contentDescription = null) },
                        label = { Text(dest.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            selectedTextColor = MaterialTheme.colorScheme.onSurface,
                            indicatorColor = MaterialTheme.colorScheme.secondaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        ),
                    )
                }
            }
        },
    ) { padding ->
        val modifier = Modifier.padding(padding)
        when (current) {
            Destination.Dashboard -> DashboardScreen(state, actions, modifier)
            Destination.Files -> FilesScreen(state, actions, modifier)
            Destination.Remote -> RemoteScreen(state, actions, modifier)
            Destination.Finder -> FinderScreen(state, actions, modifier)
            Destination.Settings -> SettingsScreen(state, actions, modifier)
        }
    }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun DashboardConnectedPreview() {
    KineticTheme { CompanionScaffold(Destination.Dashboard, {}, SampleStates.connected, CompanionActions.None) }
}

@Preview(widthDp = 360, heightDp = 800)
@Composable
private fun DashboardEmptyPreview() {
    KineticTheme { CompanionScaffold(Destination.Dashboard, {}, SampleStates.empty, CompanionActions.None) }
}
