package com.kineticos.companion.ui.screens

import androidx.compose.runtime.Composable
import com.kineticos.companion.ui.components.StatusChip
import com.kineticos.companion.ui.components.Tone
import com.kineticos.companion.ui.model.LinkState

@Composable
internal fun LinkChip(link: LinkState) {
    when (link) {
        LinkState.NeverPaired -> StatusChip("No device", Tone.Idle)
        LinkState.Disconnected -> StatusChip("Disconnected", Tone.Idle)
        LinkState.Connecting -> StatusChip("Connecting", Tone.Busy)
        LinkState.Connected -> StatusChip("Connected", Tone.Good)
    }
}
