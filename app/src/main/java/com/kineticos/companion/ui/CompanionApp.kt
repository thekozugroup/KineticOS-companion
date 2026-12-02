package com.kineticos.companion.ui

import android.app.Activity
import android.content.pm.ApplicationInfo
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ui.glass.FrostLevel
import com.kineticos.companion.ui.glass.KozuBackdropHost
import com.kineticos.companion.ui.glass.kozuFrost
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
import com.kineticos.companion.ui.theme.Kozu

/**
 * Top-level destinations. The first four live in the icon-only bottom navigation bar; [Finder] is
 * reached from Dashboard's "Find my device" control so the bar stays at four spacious targets.
 */
enum class Destination(val label: String, val icon: ImageVector) {
    Dashboard("Dashboard", Icons.Filled.Home),
    Files("Files", Icons.AutoMirrored.Filled.List),
    Remote("Remote", Icons.Filled.PlayArrow),
    Settings("Settings", Icons.Filled.Settings),
    Finder("Finder", Icons.Filled.Search);

    companion object {
        val navTabs = listOf(Dashboard, Files, Remote, Settings)
    }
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
 * Stateless shell: the static radial backdrop, animated screen switcher and the 4-tab icon-only
 * floating navigation bar. Screenshot tests render this.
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
            AnimatedContent(
                targetState = current,
                modifier = Modifier.weight(1f),
                transitionSpec = {
                    val forward = targetState.ordinal >= initialState.ordinal
                    val shift = if (forward) 1 else -1
                    (fadeIn(tween(220)) + slideInHorizontally(tween(260)) { shift * (it / 14) })
                        .togetherWith(fadeOut(tween(160)) + slideOutHorizontally(tween(200)) { -shift * (it / 18) })
                },
                label = "DestinationTransition",
            ) { dest ->
                when (dest) {
                    Destination.Dashboard -> DashboardScreen(
                        state = state,
                        actions = actions,
                        onOpenFinder = { onNavigate(Destination.Finder) },
                        modifier = Modifier.fillMaxSize(),
                    )
                    Destination.Files -> FilesScreen(state, actions, Modifier.fillMaxSize())
                    Destination.Remote -> RemoteScreen(state, actions, Modifier.fillMaxSize())
                    Destination.Finder -> FinderScreen(
                        state = state,
                        actions = actions,
                        onBack = { onNavigate(Destination.Dashboard) },
                        modifier = Modifier.fillMaxSize(),
                    )
                    Destination.Settings -> SettingsScreen(state, actions, Modifier.fillMaxSize())
                }
            }
            KozuNavBar(
                current = if (current == Destination.Finder) Destination.Dashboard else current,
                onNavigate = onNavigate,
                modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp),
            )
        }
    }
}

/**
 * Four separate icon-only floating glass pills, matching the reference bottom bar: inactive tabs
 * are 52 dp glass circles; the active tab smoothly springs wider into a capsule with a subtle
 * active dot beside the icon and no text labels.
 */
@Composable
private fun KozuNavBar(current: Destination, onNavigate: (Destination) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Destination.navTabs.forEach { dest ->
            val selected = dest == current
            val targetWidth by animateDpAsState(
                targetValue = if (selected) 88.dp else 52.dp,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "NavTabWidth_${dest.name}",
            )
            val iconTint by animateColorAsState(
                targetValue = if (selected) Kozu.OnAction else Kozu.Secondary,
                animationSpec = tween(200),
                label = "NavIconTint_${dest.name}",
            )
            val fillTint by animateColorAsState(
                targetValue = if (selected) Kozu.Action else Color.Transparent,
                animationSpec = tween(220),
                label = "NavFillTint_${dest.name}",
            )
            val dotAlpha by animateFloatAsState(
                targetValue = if (selected) 1f else 0f,
                animationSpec = tween(180),
                label = "NavDotAlpha_${dest.name}",
            )
            val iconScale by animateFloatAsState(
                targetValue = if (selected) 1.04f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "NavIconScale_${dest.name}",
            )

            Box(
                Modifier
                    .height(52.dp)
                    .width(targetWidth)
                    .kozuFrost(FrostLevel.Card, CircleShape, liquidRim = !selected)
                    .background(fillTint, CircleShape)
                    .clip(CircleShape)
                    .selectable(selected = selected, role = Role.Tab, onClick = { onNavigate(dest) })
                    .semantics { contentDescription = dest.label },
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Icon(
                        dest.icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp).scale(iconScale),
                    )
                    if (dotAlpha > 0.02f) {
                        Spacer(Modifier.width(10.dp))
                        Box(
                            Modifier
                                .size(5.dp)
                                .alpha(dotAlpha)
                                .background(Kozu.OnAction, CircleShape),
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
