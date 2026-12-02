package com.kineticos.companion.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ui.components.Group
import com.kineticos.companion.ui.components.InfoRow
import com.kineticos.companion.ui.components.ScreenScaffold
import com.kineticos.companion.ui.components.SectionLabel
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.theme.Kozu

@Composable
fun SettingsScreen(state: CompanionState, actions: CompanionActions, modifier: Modifier = Modifier) {
    val s = state.settings
    val connected = state.link == LinkState.Connected
    ScreenScaffold(
        title = "Settings",
        modifier = modifier,
        status = { LinkChip(state.link) },
        actions = { ConnectionButton(state.link, actions) },
    ) {
        Column {
            SectionLabel("Connection")
            Group(
                rows = listOf(
                    { ToggleRow("Auto-connect", "Reconnect when the device is nearby", s.autoConnect, actions::setAutoConnect) },
                    { ToggleRow("Keep screen awake", "While this app is open", s.keepAwake, actions::setKeepAwake) },
                    { ToggleRow("Haptics", "A light tap on remote presses", s.haptics, actions::setHaptics) },
                ),
            )
        }
        Column {
            SectionLabel("About")
            val device = state.device
            Group(
                rows = listOf(
                    { InfoRow("App version", state.appVersion, telemetry = true) },
                    { InfoRow("Device", device?.name ?: "None", muted = !connected) },
                    { InfoRow("Firmware", device?.firmwareVersion ?: "Not connected", muted = !connected, telemetry = device != null) },
                    { InfoRow("Protocol", device?.protocolVersion ?: "Not connected", muted = !connected, telemetry = device != null) },
                    { InfoRow("Transport", "In-memory fake", muted = true) },
                ),
            )
        }
    }
}

@Composable
private fun ToggleRow(title: String, subtitle: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = Kozu.Ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Kozu.Secondary)
        }
        // The row owns the toggle semantics; the switch is visual only.
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedTrackColor = Kozu.Action,
                checkedThumbColor = Kozu.OnAction,
                uncheckedTrackColor = Kozu.FrostTint.copy(alpha = 0.6f),
                uncheckedBorderColor = Kozu.Graphite500,
                uncheckedThumbColor = Kozu.Secondary,
            ),
        )
    }
}
