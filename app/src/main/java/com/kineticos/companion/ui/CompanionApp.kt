package com.kineticos.companion.ui

import android.app.Activity
import android.content.pm.ApplicationInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kineticos.companion.ui.components.TouchTarget
import com.kineticos.companion.ui.glass.FrostLevel
import com.kineticos.companion.ui.glass.KozuBackdropHost
import com.kineticos.companion.ui.glass.KozuFrostSurface
import com.kineticos.companion.ui.theme.Kozu
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.tooling.preview.Preview
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.DebugState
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

/**
 * Stateful entry point: owns the device controller. The fake transport is the default; debuggable
 * builds show a dashboard switch that rebuilds the controller on the real BLE transport.
 */
@Composable
fun CompanionApp(appVersion: String = "0.1.0") {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val debuggable = remember { context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
    var useFake by rememberSaveable { mutableStateOf(true) }
    val realLink = remember { RealLink(context.applicationContext) }

    val chooser = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        realLink.onChooserResult(if (result.resultCode == Activity.RESULT_OK) result.data else null)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
        realLink.onPermissionResult(grants.values.all { it })
    }
    DisposableEffect(realLink) {
        realLink.launchChooser = { chooser.launch(IntentSenderRequest.Builder(it).build()) }
        realLink.requestConnectPermission = { permission.launch(it) }
        onDispose {
            realLink.launchChooser = null
            realLink.requestConnectPermission = null
        }
    }

    val controller = remember(useFake) {
        if (useFake) DeviceController(scope, appVersion = appVersion) else realLink.controller(scope, appVersion)
    }
    val actions = remember(controller) {
        object : CompanionActions by controller {
            override fun setUseFakeTransport(on: Boolean) {
                if (on == useFake) return
                controller.disconnect()
                useFake = on
            }
        }
    }
    val controllerState by controller.state.collectAsState()
    val note by realLink.note.collectAsState()
    val state = if (debuggable) {
        controllerState.copy(debug = DebugState(useFakeTransport = useFake, transportNote = if (useFake) null else note))
    } else controllerState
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

    CompanionScaffold(current, { current = it }, state, actions)
}

/**
 * Stateless shell: the static Kozu backdrop, the current screen and the floating glass navigation
 * capsule. Screenshot tests render this.
 */
@Composable
fun CompanionScaffold(
    current: Destination,
    onNavigate: (Destination) -> Unit,
    state: CompanionState,
    actions: CompanionActions,
    reduceTransparency: Boolean = false,
) {
    KozuBackdropHost(reduceTransparency = reduceTransparency) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            val modifier = Modifier.weight(1f)
            when (current) {
                Destination.Dashboard -> DashboardScreen(state, actions, modifier)
                Destination.Files -> FilesScreen(state, actions, modifier)
                Destination.Remote -> RemoteScreen(state, actions, modifier)
                Destination.Finder -> FinderScreen(state, actions, modifier)
                Destination.Settings -> SettingsScreen(state, actions, modifier)
            }
            KozuNavBar(current, onNavigate, Modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 12.dp))
        }
    }
}

/**
 * Floating card-frost capsule (Kozu "Account home" bottom bar): the current destination is an
 * action-filled pill with its icon and label; the others are 48 dp circular targets.
 */
@Composable
private fun KozuNavBar(current: Destination, onNavigate: (Destination) -> Unit, modifier: Modifier = Modifier) {
    // Labels move to accessibility only when large text would no longer fit one line.
    val showLabel = LocalDensity.current.fontScale <= 1.15f
    KozuFrostSurface(FrostLevel.Card, CircleShape, modifier.fillMaxWidth(), liquidRim = true) {
        Row(
            Modifier.fillMaxWidth().padding(4.dp).selectableGroup(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Destination.entries.forEach { dest ->
                val selected = dest == current
                Row(
                    Modifier
                        .height(TouchTarget)
                        .widthIn(min = TouchTarget)
                        .then(if (selected) Modifier.background(Kozu.Action, CircleShape) else Modifier)
                        .clip(CircleShape)
                        .selectable(selected = selected, role = Role.Tab, onClick = { onNavigate(dest) })
                        .semantics { contentDescription = dest.label }
                        .padding(horizontal = if (selected && showLabel) 12.dp else 0.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        dest.icon,
                        contentDescription = null,
                        tint = if (selected) Kozu.OnAction else Kozu.Secondary,
                        modifier = Modifier.size(if (selected) 18.dp else 22.dp),
                    )
                    if (selected && showLabel) {
                        Spacer(Modifier.width(6.dp))
                        Text(
                            dest.label,
                            style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 0.sp),
                            color = Kozu.OnAction,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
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
