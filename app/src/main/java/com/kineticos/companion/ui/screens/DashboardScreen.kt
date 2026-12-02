package com.kineticos.companion.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ui.components.Group
import com.kineticos.companion.ui.components.InfoRow
import com.kineticos.companion.ui.components.MeterBar
import com.kineticos.companion.ui.components.PrimaryButton
import com.kineticos.companion.ui.components.EmptyMessage
import com.kineticos.companion.ui.components.ScreenScaffold
import com.kineticos.companion.ui.components.SectionLabel
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.model.formatBytes
import com.kineticos.companion.ui.theme.KineticOrange
import com.kineticos.companion.ui.theme.StatusColors

@Composable
fun DashboardScreen(state: CompanionState, actions: CompanionActions, modifier: Modifier = Modifier) {
    val connected = state.link == LinkState.Connected
    ScreenScaffold(
        title = state.device?.name ?: "Dashboard",
        modifier = modifier,
        status = { LinkChip(state.link) },
        bottom = when (state.link) {
            // The ring button is the primary action, pinned in the thumb zone.
            LinkState.Connected -> { {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    RingButton(ringing = state.ringing, onClick = actions::ring)
                }
            } }
            LinkState.Connecting -> { { PrimaryButton("Connecting…", {}, enabled = false) } }
            LinkState.Disconnected -> { { PrimaryButton("Reconnect", actions::connect) } }
            LinkState.NeverPaired -> { { PrimaryButton("Connect", actions::connect) } }
        },
    ) {
        val device = state.device
        if (device == null) {
            EmptyMessage(
                headline = "No device yet",
                body = "Switch on your KineticOS device, turn on Bluetooth and keep it near this phone.",
            )
            return@ScreenScaffold
        }
        Column {
            SectionLabel(if (connected) "Device" else "Last known")
            Group(
                rows = listOf(
                    {
                        InfoRow(
                            "Battery",
                            "${device.batteryPercent}%" + if (device.charging) " · Charging" else "",
                            muted = !connected,
                        ) {
                            MeterBar(
                                device.batteryPercent / 100f,
                                when {
                                    !connected -> StatusColors.Idle
                                    device.batteryPercent <= 15 -> StatusColors.Bad
                                    else -> StatusColors.Good
                                },
                            )
                        }
                    },
                    { InfoRow("Firmware", device.firmwareVersion, muted = !connected) },
                    {
                        InfoRow(
                            "microSD",
                            "${formatBytes(device.storageFreeBytes)} free",
                            muted = !connected,
                        ) {
                            val used = 1f - device.storageFreeBytes.toFloat() / device.storageTotalBytes
                            MeterBar(used, if (connected) KineticOrange else StatusColors.Idle)
                            Text(
                                "${formatBytes(device.storageTotalBytes - device.storageFreeBytes)} used of ${formatBytes(device.storageTotalBytes)}",
                                Modifier.padding(top = 8.dp),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    },
                ),
            )
        }
        if (!connected && state.lastConnectedLabel != null) {
            Text(
                "Last connected ${state.lastConnectedLabel}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** Big circular "Find my device" control: an orange ring that fills while the device rings. */
@Composable
fun RingButton(ringing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, label: String = "Find my device") {
    val fill = if (ringing) KineticOrange else Color.Transparent
    val content = if (ringing) Color.Black else KineticOrange
    Box(
        modifier
            .size(184.dp)
            .clip(CircleShape)
            .border(BorderStroke(3.dp, KineticOrange.copy(alpha = 0.35f)), CircleShape)
            .padding(12.dp)
            .clip(CircleShape)
            .background(fill)
            .border(BorderStroke(3.dp, KineticOrange), CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(Icons.Filled.Notifications, contentDescription = null, tint = content, modifier = Modifier.size(36.dp))
            Text(
                if (ringing) "Ringing…" else label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = content,
            )
        }
    }
}
