package com.kineticos.companion.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ui.components.EmptyMessage
import com.kineticos.companion.ui.components.GlassCircleButton
import com.kineticos.companion.ui.components.Group
import com.kineticos.companion.ui.components.InfoRow
import com.kineticos.companion.ui.components.KozuProgressLine
import com.kineticos.companion.ui.components.PrimaryButton
import com.kineticos.companion.ui.components.ScreenScaffold
import com.kineticos.companion.ui.components.SectionLabel
import com.kineticos.companion.ui.glass.FrostLevel
import com.kineticos.companion.ui.glass.kozuFrost
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.DebugState
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.model.formatBytes
import com.kineticos.companion.ui.theme.Kozu
import com.kineticos.companion.ui.theme.tabular
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    state: CompanionState,
    actions: CompanionActions,
    modifier: Modifier = Modifier,
    onOpenFinder: (() -> Unit)? = null,
) {
    val connected = state.link == LinkState.Connected
    ScreenScaffold(
        title = state.device?.name ?: "Dashboard",
        modifier = modifier,
        status = { LinkChip(state.link) },
        actions = {
            GlassCircleButton(
                Icons.Filled.Notifications,
                if (state.ringing) "Ringing" else "Ring device",
                actions::ring,
                enabled = connected,
                selected = state.ringing,
            )
            ConnectionButton(state.link, actions)
        },
        bottom = when (state.link) {
            // The ring button is the primary action, pinned in the thumb zone.
            LinkState.Connected -> { {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    RingButton(
                        ringing = state.ringing,
                        onClick = {
                            actions.ring()
                            onOpenFinder?.invoke()
                        },
                    )
                }
            } }
            LinkState.Connecting -> { { PrimaryButton("Connecting…", {}, enabled = false) } }
            LinkState.Disconnected -> { { PrimaryButton("Reconnect", actions::connect) } }
            LinkState.NeverPaired -> { { PrimaryButton("Connect", actions::connect) } }
        },
    ) {
        state.debug?.let { DebugTransportRow(it, actions) }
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
                            if (device.charging) "Charging" else "On battery",
                            muted = true,
                        ) {
                            KozuProgressLine(
                                "Battery",
                                device.batteryPercent,
                                when {
                                    !connected -> Kozu.Secondary
                                    device.batteryPercent <= 15 -> Kozu.Notice
                                    else -> Kozu.Success
                                },
                            )
                        }
                    },
                    { InfoRow("Firmware", device.firmwareVersion, muted = !connected, telemetry = true) },
                    {
                        InfoRow(
                            "microSD",
                            "${formatBytes(device.storageFreeBytes)} free",
                            muted = !connected,
                        ) {
                            val used = 1.0 - device.storageFreeBytes.toDouble() / device.storageTotalBytes
                            KozuProgressLine(
                                "microSD used",
                                (used * 100).roundToInt(),
                                if (connected) Kozu.Info else Kozu.Secondary,
                            )
                            Text(
                                "${formatBytes(device.storageTotalBytes - device.storageFreeBytes)} used of ${formatBytes(device.storageTotalBytes)}",
                                Modifier.padding(top = 6.dp),
                                style = MaterialTheme.typography.bodySmall.tabular(),
                                color = Kozu.Secondary,
                            )
                        }
                    },
                ),
            )
        }
        if (!connected && state.lastConnectedLabel != null) {
            Text(
                "Last connected ${state.lastConnectedLabel}",
                Modifier.padding(start = 4.dp),
                style = MaterialTheme.typography.bodyMedium.tabular(),
                color = Kozu.OnFieldSecondary,
            )
        }
    }
}

/** Large circular Liquid Glass "Find my device" control. Fills with the action role while ringing. */
@Composable
fun RingButton(ringing: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, label: String = "Find my device") {
    val content = if (ringing) Kozu.OnAction else Kozu.Ink
    Box(
        modifier
            .size(168.dp)
            .kozuFrost(FrostLevel.Card, CircleShape, liquidRim = true)
            .then(if (ringing) Modifier.background(Kozu.Action, CircleShape) else Modifier)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Icon(
                Icons.Filled.Notifications,
                contentDescription = null,
                tint = if (ringing) Kozu.OnAction else Kozu.Action,
                modifier = Modifier.size(36.dp),
            )
            Text(
                if (ringing) "Ringing…" else label,
                style = MaterialTheme.typography.titleMedium,
                color = content,
            )
        }
    }
}

/** Debug builds only: chooses between the in-memory fake and the real BLE transport. */
@Composable
private fun DebugTransportRow(debug: DebugState, actions: CompanionActions) {
    Group(
        rows = listOf {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .toggleable(value = debug.useFakeTransport, role = Role.Switch, onValueChange = actions::setUseFakeTransport),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f).padding(end = 12.dp)) {
                        Text("Use fake transport", style = MaterialTheme.typography.bodyLarge, color = Kozu.Ink)
                        Text(
                            if (debug.useFakeTransport) "Debug: in-memory device" else "Debug: real Bluetooth device",
                            style = MaterialTheme.typography.bodySmall,
                            color = Kozu.Secondary,
                        )
                    }
                    Switch(checked = debug.useFakeTransport, onCheckedChange = null)
                }
                debug.transportNote?.let {
                    Text(
                        it,
                        Modifier.padding(bottom = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kozu.Secondary,
                    )
                }
            }
        },
    )
}
