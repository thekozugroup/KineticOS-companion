package com.kineticos.companion.ui.screens

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ui.components.GlassCircleButton
import com.kineticos.companion.ui.components.StatusChip
import com.kineticos.companion.ui.components.Tone
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.LinkState

/** Link status as a Liquid Glass capsule sized to sit beside the 48 dp top-bar circles. */
@Composable
internal fun LinkChip(link: LinkState) {
    when (link) {
        LinkState.NeverPaired -> BarChip("No device", Tone.Idle)
        LinkState.Disconnected -> BarChip("Disconnected", Tone.Idle)
        LinkState.Connecting -> BarChip("Connecting", Tone.Busy)
        LinkState.Connected -> BarChip("Connected", Tone.Good)
    }
}

@Composable
internal fun BarChip(text: String, tone: Tone) = StatusChip(text, tone, height = 48.dp, liquidRim = true)

/** Top-bar circle that connects when offline and disconnects when online. */
@Composable
internal fun ConnectionButton(link: LinkState, actions: CompanionActions) {
    when (link) {
        LinkState.Connected -> GlassCircleButton(Icons.Filled.Close, "Disconnect", actions::disconnect)
        LinkState.Connecting -> GlassCircleButton(Icons.Filled.Refresh, "Connecting", {}, enabled = false)
        else -> GlassCircleButton(Icons.Filled.Refresh, "Connect", actions::connect)
    }
}

@Composable
internal fun BackButton(contentDescription: String, onClick: () -> Unit) =
    GlassCircleButton(Icons.AutoMirrored.Filled.ArrowBack, contentDescription, onClick)
