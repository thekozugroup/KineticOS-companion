package com.kineticos.companion.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kineticos.companion.ble.rpc.RpcResponse
import com.kineticos.companion.ui.theme.KineticOrange
import com.kineticos.companion.ui.theme.StatusColors
import com.kineticos.companion.ui.theme.StatusContainerAlpha

val ScreenPadding = 20.dp
private val GroupShape = RoundedCornerShape(14.dp)

/**
 * Standard screen frame: left-aligned title block at the top, scrollable body in the middle
 * and at most one primary action pinned to the bottom, inside the thumb zone.
 */
@Composable
fun ScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    status: (@Composable () -> Unit)? = null,
    bottom: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 20.dp, bottom = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (leading != null) {
                    leading()
                    Spacer(Modifier.width(4.dp))
                }
                Text(
                    title,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onBackground,
                )
            }
            if (status != null) {
                Spacer(Modifier.padding(top = 12.dp))
                status()
            }
        }
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
            content = body,
        )
        if (bottom != null) {
            Box(Modifier.fillMaxWidth().padding(start = ScreenPadding, end = ScreenPadding, top = 8.dp, bottom = 20.dp)) {
                bottom()
            }
        }
    }
}

enum class Tone(val color: Color) {
    Good(StatusColors.Good),
    Busy(StatusColors.Busy),
    Bad(StatusColors.Bad),
    Idle(StatusColors.Idle),
    Accent(KineticOrange),
}

/** Square status chip: hairline border, tinted fill, a square dot and a short word. */
@Composable
fun StatusChip(text: String, tone: Tone, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.semantics { contentDescription = "Status: $text" },
        shape = RoundedCornerShape(2.dp),
        color = tone.color.copy(alpha = StatusContainerAlpha),
        border = BorderStroke(1.dp, tone.color.copy(alpha = 0.55f)),
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.size(8.dp).background(tone.color, RectangleShape))
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.labelLarge, color = tone.color)
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        letterSpacing = 1.2.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

/** Rounded group of rows separated by hairlines, like an inset grouped list. */
@Composable
fun Group(modifier: Modifier = Modifier, rows: List<@Composable () -> Unit>) {
    Surface(modifier.fillMaxWidth(), shape = GroupShape, color = MaterialTheme.colorScheme.surfaceContainer) {
        Column {
            rows.forEachIndexed { i, row ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.colorScheme.outlineVariant)
                row()
            }
        }
    }
}

@Composable
fun InfoRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    muted: Boolean = false,
    supporting: (@Composable () -> Unit)? = null,
) {
    Column(modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                value,
                style = MaterialTheme.typography.bodyLarge,
                color = if (muted) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium,
            )
        }
        if (supporting != null) {
            Spacer(Modifier.padding(top = 10.dp))
            supporting()
        }
    }
}

/** Thin capacity bar used for battery and storage. */
@Composable
fun MeterBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    val track = MaterialTheme.colorScheme.surfaceContainerHighest
    Canvas(modifier.fillMaxWidth().padding(top = 0.dp).heightIn(min = 4.dp, max = 4.dp)) {
        drawRect(track)
        drawRect(color, size = Size(size.width * fraction.coerceIn(0f, 1f), size.height))
    }
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 56.dp),
        shape = RoundedCornerShape(14.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

/** Calm empty or disconnected message: a short headline and one sentence. */
@Composable
fun EmptyMessage(headline: String, body: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().padding(top = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(headline, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * The device's 128x64 LCD: black pixels on the orange backlight, scaled to fill the width
 * at a 2:1 aspect. Shows [placeholder] on a dark panel when there is no frame.
 */
@Composable
fun LcdPanel(frame: RpcResponse.ScreenFrame?, placeholder: String, modifier: Modifier = Modifier) {
    val panel = modifier.fillMaxWidth().aspectRatio(2f)
    if (frame == null) {
        Surface(panel, shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
            Box(contentAlignment = Alignment.Center) {
                Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        return
    }
    Surface(modifier.fillMaxWidth().semantics { contentDescription = "Device screen" }, shape = RoundedCornerShape(10.dp), color = KineticOrange) {
        val image = remember(frame) {
            val pixels = IntArray(frame.width * frame.height) { i ->
                if (frame.pixel(i % frame.width, i / frame.width)) android.graphics.Color.BLACK
                else android.graphics.Color.TRANSPARENT
            }
            Bitmap.createBitmap(pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888).asImageBitmap()
        }
        Canvas(Modifier.padding(10.dp).fillMaxWidth().aspectRatio(2f)) {
            // Nearest-neighbour scaling keeps every LCD pixel a crisp square.
            drawImage(
                image,
                dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                filterQuality = FilterQuality.None,
            )
        }
    }
}

/** Text rendered the way the device's poster screen shows it: mono, black on orange, 2:1. */
@Composable
fun LcdText(lines: List<String>, modifier: Modifier = Modifier) {
    Surface(modifier.fillMaxWidth().aspectRatio(2f), shape = RoundedCornerShape(10.dp), color = KineticOrange) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 16.dp), verticalArrangement = Arrangement.Center) {
            lines.forEach {
                Text(it, color = Color.Black, fontFamily = FontFamily.Monospace, fontSize = 15.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun RowScope.Fill() = Spacer(Modifier.weight(1f))
