package com.kineticos.companion.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ui.components.GlassCircleButton
import com.kineticos.companion.ui.components.Group
import com.kineticos.companion.ui.components.InfoRow
import com.kineticos.companion.ui.components.KozuRadius
import com.kineticos.companion.ui.components.LcdText
import com.kineticos.companion.ui.components.PrimaryButton
import com.kineticos.companion.ui.components.ScreenScaffold
import com.kineticos.companion.ui.components.SectionLabel
import com.kineticos.companion.ui.components.Tone
import com.kineticos.companion.ui.glass.FrostLevel
import com.kineticos.companion.ui.glass.KozuFrostSurface
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.model.signalFor
import com.kineticos.companion.ui.theme.Kozu
import com.kineticos.companion.ui.theme.tabular

@Composable
fun FinderScreen(
    state: CompanionState,
    actions: CompanionActions,
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
) {
    val inRange = state.link == LinkState.Connected
    val signal = signalFor(state.rssiDbm.takeIf { inRange })
    ScreenScaffold(
        title = "Find",
        modifier = modifier,
        leading = onBack?.let { back ->
            { GlassCircleButton(Icons.AutoMirrored.Filled.ArrowBack, "Back", back) }
        },
        status = {
            when (state.link) {
                LinkState.Connected -> BarChip("In range", Tone.Good)
                LinkState.Connecting -> BarChip("Searching", Tone.Busy)
                else -> BarChip("Out of range", Tone.Idle)
            }
        },
        actions = {
            GlassCircleButton(
                Icons.Filled.Refresh,
                if (state.link == LinkState.Connecting) "Searching" else "Search again",
                actions::connect,
                enabled = state.link != LinkState.Connecting && !inRange,
            )
        },
        bottom = {
            when (state.link) {
                LinkState.Connected -> PrimaryButton(if (state.ringing) "Ringing…" else "Ring", actions::ring)
                LinkState.Connecting -> PrimaryButton("Searching…", {}, enabled = false)
                else -> PrimaryButton("Search again", actions::connect)
            }
        },
    ) {
        KozuFrostSurface(FrostLevel.Card, RoundedCornerShape(KozuRadius.Control), Modifier.fillMaxWidth()) {
            Row(
                Modifier.padding(20.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                SignalBars(signal.bars, lit = if (inRange) Kozu.Action else Kozu.Secondary)
                Column {
                    Text(signal.word, style = MaterialTheme.typography.headlineSmall, color = Kozu.Ink)
                    state.rssiDbm?.takeIf { inRange }?.let {
                        Text(
                            "$it dBm",
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            color = Kozu.Secondary,
                        )
                    }
                    Text(
                        if (inRange) "Getting closer raises the bars. Walls lower them."
                        else "It must be switched on with Bluetooth on to be found.",
                        Modifier.padding(top = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Kozu.Secondary,
                    )
                }
            }
        }
        Group(rows = listOf({ InfoRow("Last connected", state.lastConnectedLabel ?: "Never", muted = !inRange) }))
        Column {
            SectionLabel("If found poster")
            LcdText(state.posterLines)
            Text(
                "Shown on the device so whoever finds it can reach you.",
                style = MaterialTheme.typography.bodySmall,
                color = Kozu.OnFieldSecondary,
                modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            )
        }
    }
}

/** Four ascending bars; lit bars use [lit], the rest a dim track. */
@Composable
fun SignalBars(bars: Int, modifier: Modifier = Modifier, lit: androidx.compose.ui.graphics.Color = Kozu.Action) {
    val track = Kozu.Ink.copy(alpha = 0.16f)
    Canvas(modifier.size(width = 88.dp, height = 72.dp).semantics { contentDescription = "Signal $bars of 4 bars" }) {
        val gap = 8.dp.toPx()
        val w = (size.width - gap * 3) / 4
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4f
            drawRoundRect(
                color = if (i < bars) lit else track,
                topLeft = Offset(i * (w + gap), size.height - h),
                size = Size(w, h),
                cornerRadius = CornerRadius(w / 2),
            )
        }
    }
}
