package com.kineticos.companion.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ui.components.Group
import com.kineticos.companion.ui.components.InfoRow
import com.kineticos.companion.ui.components.LcdText
import com.kineticos.companion.ui.components.PrimaryButton
import com.kineticos.companion.ui.components.ScreenScaffold
import com.kineticos.companion.ui.components.SectionLabel
import com.kineticos.companion.ui.components.StatusChip
import com.kineticos.companion.ui.components.Tone
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.model.signalFor
import com.kineticos.companion.ui.theme.KineticOrange

@Composable
fun FinderScreen(state: CompanionState, actions: CompanionActions, modifier: Modifier = Modifier) {
    val inRange = state.link == LinkState.Connected
    val signal = signalFor(state.rssiDbm.takeIf { inRange })
    ScreenScaffold(
        title = "Find",
        modifier = modifier,
        status = {
            when (state.link) {
                LinkState.Connected -> StatusChip("In range", Tone.Good)
                LinkState.Connecting -> StatusChip("Searching", Tone.Busy)
                else -> StatusChip("Out of range", Tone.Idle)
            }
        },
        bottom = {
            when (state.link) {
                LinkState.Connected -> PrimaryButton(if (state.ringing) "Ringing…" else "Ring", actions::ring)
                LinkState.Connecting -> PrimaryButton("Searching…", {}, enabled = false)
                else -> PrimaryButton("Search again", actions::connect)
            }
        },
    ) {
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            SignalBars(signal.bars)
            Column {
                Text(signal.word, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                Text(
                    if (inRange) "Getting closer raises the bars. Walls lower them."
                    else "It must be switched on with Bluetooth on to be found.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Group(rows = listOf({ InfoRow("Last connected", state.lastConnectedLabel ?: "Never", muted = !inRange) }))
        Column {
            SectionLabel("If found poster")
            LcdText(state.posterLines)
            Text(
                "Shown on the device so whoever finds it can reach you.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** Four ascending bars; lit bars are orange, the rest a dim track. */
@Composable
fun SignalBars(bars: Int, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.size(width = 92.dp, height = 72.dp).semantics { contentDescription = "Signal $bars of 4 bars" }) {
        val gap = 8.dp.toPx()
        val w = (size.width - gap * 3) / 4
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4f
            drawRoundRect(
                color = if (i < bars) KineticOrange else track,
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(3.dp.toPx()),
            )
        }
    }
}
