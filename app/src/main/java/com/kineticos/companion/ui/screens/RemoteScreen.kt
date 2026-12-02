package com.kineticos.companion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ble.rpc.InputKey
import com.kineticos.companion.ble.rpc.InputType
import com.kineticos.companion.ui.components.GlassButton
import com.kineticos.companion.ui.components.GlassCircleButton
import com.kineticos.companion.ui.components.LcdPanel
import com.kineticos.companion.ui.components.PrimaryButton
import com.kineticos.companion.ui.components.ScreenScaffold
import com.kineticos.companion.ui.glass.FrostLevel
import com.kineticos.companion.ui.glass.kozuFrost
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.theme.Kozu

@Composable
fun RemoteScreen(state: CompanionState, actions: CompanionActions, modifier: Modifier = Modifier) {
    val connected = state.link == LinkState.Connected
    val remote = state.remote
    val streaming = remote.streaming && connected
    val haptics = LocalHapticFeedback.current
    val press: (InputKey, InputType) -> Unit = { key, type ->
        if (state.settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        actions.input(key, type)
    }

    ScreenScaffold(
        title = "Remote",
        modifier = modifier,
        status = { LinkChip(state.link) },
        actions = {
            GlassCircleButton(
                Icons.Filled.PlayArrow,
                if (streaming) "Stop showing device screen" else "Show device screen",
                { actions.setStreaming(!remote.streaming) },
                enabled = connected,
                selected = streaming,
            )
            if (connected) {
                GlassCircleButton(Icons.Filled.Refresh, "Refresh device screen", { actions.setStreaming(true) })
            } else {
                ConnectionButton(state.link, actions)
            }
        },
        // Controls are pinned to the bottom of the screen, inside the thumb zone.
        bottom = {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                DPad(enabled = connected, onPress = press)
                if (connected) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        GlassButton("Back", { press(InputKey.Back, InputType.Short) }, Modifier.weight(1f))
                        GlassButton("Emulate", { press(InputKey.Ok, InputType.Long) }, Modifier.weight(1f))
                    }
                } else {
                    PrimaryButton(
                        if (state.link == LinkState.Connecting) "Connecting…" else "Connect",
                        actions::connect,
                        enabled = state.link != LinkState.Connecting,
                    )
                }
            }
        },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            LcdPanel(
                frame = remote.frame.takeIf { streaming },
                placeholder = if (!connected) "Not connected" else "Screen hidden",
            )
            Text(
                remote.lastEcho?.takeIf { connected }?.let { (k, t) -> "Device received ${k.name}" + if (t == InputType.Long) " (hold)" else "" }
                    ?: "Presses go to the device as button events",
                Modifier.padding(start = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = Kozu.OnFieldSecondary,
            )
        }
    }
}

@Composable
private fun DPad(enabled: Boolean, onPress: (InputKey, InputType) -> Unit) {
    @Composable
    fun Arrow(icon: ImageVector, key: InputKey) {
        GlassCircleButton(icon, key.name, { onPress(key, InputType.Short) }, enabled = enabled, size = 64.dp, iconSize = 30.dp)
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Arrow(Icons.Filled.KeyboardArrowUp, InputKey.Up)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Arrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, InputKey.Left)
            Box(
                Modifier
                    .size(80.dp)
                    .kozuFrost(FrostLevel.Control, CircleShape, liquidRim = true)
                    .background(if (enabled) Kozu.Action else Kozu.Subtle.copy(alpha = 0.6f), CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = ripple(bounded = false, radius = 40.dp),
                        enabled = enabled,
                        role = Role.Button,
                        onClick = { onPress(InputKey.Ok, InputType.Short) },
                    )
                    .semantics { contentDescription = "OK" },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    "OK",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (enabled) Kozu.OnAction else Kozu.Secondary,
                )
            }
            Arrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, InputKey.Right)
        }
        Arrow(Icons.Filled.KeyboardArrowDown, InputKey.Down)
    }
}
