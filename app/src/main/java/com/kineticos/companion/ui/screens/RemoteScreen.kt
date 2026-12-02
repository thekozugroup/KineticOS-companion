package com.kineticos.companion.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ble.rpc.InputKey
import com.kineticos.companion.ble.rpc.InputType
import com.kineticos.companion.ui.components.LcdPanel
import com.kineticos.companion.ui.components.PrimaryButton
import com.kineticos.companion.ui.components.ScreenScaffold
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.LinkState

@Composable
fun RemoteScreen(state: CompanionState, actions: CompanionActions, modifier: Modifier = Modifier) {
    val connected = state.link == LinkState.Connected
    val remote = state.remote
    val haptics = LocalHapticFeedback.current
    val press: (InputKey, InputType) -> Unit = { key, type ->
        if (state.settings.haptics) haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        actions.input(key, type)
    }

    ScreenScaffold(
        title = "Remote",
        modifier = modifier,
        status = { LinkChip(state.link) },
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
                        FilledTonalButton(
                            onClick = { press(InputKey.Back, InputType.Short) },
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) { Text("Back", style = MaterialTheme.typography.titleMedium) }
                        FilledTonalButton(
                            onClick = { press(InputKey.Ok, InputType.Long) },
                            modifier = Modifier.weight(1f).heightIn(min = 56.dp),
                            shape = RoundedCornerShape(14.dp),
                        ) { Text("Emulate", style = MaterialTheme.typography.titleMedium) }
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
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            LcdPanel(
                frame = remote.frame.takeIf { connected && remote.streaming },
                placeholder = if (!connected) "Not connected" else "Streaming off",
            )
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Show device screen", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        remote.lastEcho?.let { (k, t) -> "Device received ${k.name}" + if (t == InputType.Long) " (hold)" else "" }
                            ?: "Presses go to the device as button events",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = remote.streaming && connected, onCheckedChange = actions::setStreaming, enabled = connected)
            }
        }
    }
}

@Composable
private fun DPad(enabled: Boolean, onPress: (InputKey, InputType) -> Unit) {
    @Composable
    fun Arrow(icon: ImageVector, key: InputKey) {
        FilledIconButton(
            onClick = { onPress(key, InputType.Short) },
            enabled = enabled,
            modifier = Modifier.size(64.dp),
            shape = CircleShape,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ),
        ) { Icon(icon, contentDescription = key.name, modifier = Modifier.size(32.dp)) }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Arrow(Icons.Filled.KeyboardArrowUp, InputKey.Up)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Arrow(Icons.AutoMirrored.Filled.KeyboardArrowLeft, InputKey.Left)
            FilledIconButton(
                onClick = { onPress(InputKey.Ok, InputType.Short) },
                enabled = enabled,
                modifier = Modifier.size(80.dp),
                shape = CircleShape,
            ) { Text("OK", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) }
            Arrow(Icons.AutoMirrored.Filled.KeyboardArrowRight, InputKey.Right)
        }
        Arrow(Icons.Filled.KeyboardArrowDown, InputKey.Down)
    }
}

