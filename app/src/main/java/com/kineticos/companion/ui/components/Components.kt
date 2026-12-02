package com.kineticos.companion.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.kineticos.companion.ble.rpc.RpcResponse
import com.kineticos.companion.ui.glass.FrostLevel
import com.kineticos.companion.ui.glass.KozuFrostSurface
import com.kineticos.companion.ui.glass.kozuFrost
import com.kineticos.companion.ui.theme.KineticOrange
import com.kineticos.companion.ui.theme.Kozu
import com.kineticos.companion.ui.theme.Telemetry
import com.kineticos.companion.ui.theme.tabular
import java.text.NumberFormat

val ScreenPadding = 20.dp

/** Kozu radius roles. Capsules use half their height ([CircleShape]). */
object KozuRadius {
    val Small = 14.dp
    val Control = 24.dp
    val Panel = 28.dp
    val Sheet = 32.dp

    /** Nested corner for a symmetric [inset]: max(0, outer - inset). */
    fun inner(outer: Dp, inset: Dp): Dp = (outer - inset).coerceAtLeast(0.dp)
}

/** Kozu regular touch target. */
val TouchTarget = 48.dp

/**
 * Standard screen frame:
 * - a floating Liquid Glass top bar: a circular glass button at the leading edge (brand mark, or
 *   Back inside a sub-view), an optional glass status capsule, and circular glass actions trailing;
 * - a left-aligned large title;
 * - a scrollable body, and at most one primary action pinned in the thumb zone.
 */
@Composable
fun ScreenScaffold(
    title: String,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    status: (@Composable () -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
    bottom: (@Composable () -> Unit)? = null,
    body: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (leading != null) leading() else BrandMark()
            Box(Modifier.weight(1f)) { status?.invoke() }
            actions()
        }
        Text(
            title,
            Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 20.dp, bottom = 4.dp),
            style = MaterialTheme.typography.headlineMedium,
            color = Kozu.Ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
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
            Box(Modifier.fillMaxWidth().padding(start = ScreenPadding, end = ScreenPadding, top = 8.dp, bottom = 12.dp)) {
                bottom()
            }
        }
    }
}

/**
 * 48 dp circular Liquid Glass button: backdrop blur, dark control frost and a top-lit specular rim.
 * [selected] fills it with the action role for toggles that are on.
 */
@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    selected: Boolean = false,
    size: Dp = TouchTarget,
    iconSize: Dp = 22.dp,
) {
    val tint = when {
        !enabled -> Kozu.Secondary.copy(alpha = 0.5f)
        selected -> Kozu.OnAction
        else -> Kozu.Ink
    }
    Box(
        modifier
            .size(size)
            .kozuFrost(FrostLevel.Control, CircleShape, liquidRim = true)
            .then(if (selected) Modifier.background(Kozu.Action, CircleShape) else Modifier)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = size / 2),
                enabled = enabled,
                role = Role.Button,
                onClickLabel = contentDescription,
                onClick = onClick,
            )
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(iconSize))
    }
}

/** Leading glass circle on top-level screens: a small device glyph, the app's mark. */
@Composable
fun BrandMark(modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(TouchTarget)
            .kozuFrost(FrostLevel.Control, CircleShape, liquidRim = true)
            .semantics { contentDescription = "KineticOS" },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(width = 24.dp, height = 18.dp)) {
            val stroke = 1.8.dp.toPx()
            // Device body.
            drawRoundRect(
                Kozu.Ink,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(size.width - stroke, size.height - stroke),
                cornerRadius = CornerRadius(5.dp.toPx()),
                style = Stroke(stroke),
            )
            // Screen.
            drawRoundRect(
                Kozu.Action,
                topLeft = Offset(4.5.dp.toPx(), 4.5.dp.toPx()),
                size = Size(9.dp.toPx(), 6.dp.toPx()),
                cornerRadius = CornerRadius(1.5.dp.toPx()),
            )
            // D-pad dot.
            drawCircle(Kozu.Ink, radius = 2.dp.toPx(), center = Offset(size.width - 6.5.dp.toPx(), size.height / 2))
        }
    }
}

enum class Tone(val color: Color) {
    Good(Kozu.Success),
    Busy(Kozu.Info),
    Bad(Kozu.Notice),
    Idle(Kozu.Secondary),
    Accent(Kozu.Action),
}

/** Kozu status chip: glass capsule, semantic dot and a status word in the same role. */
@Composable
fun StatusChip(
    text: String,
    tone: Tone,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
    liquidRim: Boolean = false,
) {
    Row(
        modifier
            .height(height)
            .kozuFrost(FrostLevel.Control, CircleShape, liquidRim)
            .semantics(mergeDescendants = true) { contentDescription = "Status: $text" }
            .padding(start = 14.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(tone.color, CircleShape))
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = tone.color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        modifier = modifier.padding(start = 4.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelMedium,
        letterSpacing = 1.2.sp,
        color = Kozu.OnFieldSecondary,
    )
}

/** Frosted card holding rows. Separators are functional hairlines, inset from the leading edge. */
@Composable
fun Group(modifier: Modifier = Modifier, rows: List<@Composable () -> Unit>) {
    KozuFrostSurface(FrostLevel.Card, RoundedCornerShape(KozuRadius.Control), modifier.fillMaxWidth()) {
        Column(Modifier.padding(vertical = 4.dp)) {
            rows.forEachIndexed { i, row ->
                if (i > 0) HorizontalDivider(Modifier.padding(start = 16.dp), thickness = 0.5.dp, color = Kozu.Ink.copy(alpha = 0.10f))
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
    telemetry: Boolean = false,
    supporting: (@Composable () -> Unit)? = null,
) {
    Column(
        modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, color = Kozu.Ink)
            Text(
                value,
                style = if (telemetry) MaterialTheme.typography.bodyMedium.copy(fontFamily = Telemetry)
                else MaterialTheme.typography.bodyLarge.tabular(),
                color = if (muted) Kozu.Secondary else Kozu.Ink,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
        if (supporting != null) {
            Spacer(Modifier.height(10.dp))
            supporting()
        }
    }
}

// Kozu dot matrix: 4 dp circles on a fixed 8 dp pitch (KozuUI/platforms/android/KozuActivity.kt).
private const val DOT_PITCH = 8
private const val DOT_DIAMETER = 4

internal fun dotColumns(width: Float, pitch: Float, diameter: Float): Int =
    if (width < diameter) 0 else 1 + ((width - diameter) / pitch).toInt()

/** Columns fill leading to trailing; within a column the top dot lights before the bottom one. */
internal fun progressDotIsLit(column: Int, row: Int, columns: Int, percent: Int): Boolean =
    column * 2 + row < columns * 2 * percent / 100

/** Two-row determinate dot matrix. Whole columns only, centred with equal leftover margins. */
@Composable
fun KozuDots(percent: Int, color: Color, modifier: Modifier = Modifier) {
    val value = percent.coerceIn(0, 100)
    Canvas(modifier.fillMaxWidth().defaultMinSize(minWidth = (DOT_DIAMETER + 9 * DOT_PITCH).dp).height(20.dp)) {
        val diameter = DOT_DIAMETER.dp.toPx()
        val pitch = DOT_PITCH.dp.toPx()
        val columns = dotColumns(size.width, pitch, diameter)
        if (columns == 0) return@Canvas
        val left = (size.width - (columns - 1) * pitch) / 2
        val top = (size.height - pitch) / 2
        for (column in 0 until columns) {
            val x = left + column * pitch
            val cx = if (layoutDirection == LayoutDirection.Rtl) size.width - x else x
            for (row in 0 until 2) {
                drawCircle(
                    color = if (progressDotIsLit(column, row, columns, value)) color else color.copy(alpha = color.alpha * 0.24f),
                    radius = diameter / 2,
                    center = Offset(cx, top + row * pitch),
                )
            }
        }
    }
}

/** Dot matrix with the exact percentage alongside in tabular figures; exposed as a progress value. */
@Composable
fun KozuProgressLine(label: String, percent: Int, color: Color, modifier: Modifier = Modifier) {
    val value = percent.coerceIn(0, 100)
    val locale = LocalConfiguration.current.locales[0]
    val exact = remember(value, locale) { NumberFormat.getPercentInstance(locale).format(value / 100.0) }
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics {
            contentDescription = label
            stateDescription = exact
            progressBarRangeInfo = ProgressBarRangeInfo(value.toFloat(), 0f..100f)
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        KozuDots(value, color, Modifier.weight(1f))
        Spacer(Modifier.width(12.dp))
        Text(
            exact,
            Modifier.widthIn(min = 44.dp),
            style = MaterialTheme.typography.labelLarge.tabular(),
            color = Kozu.Ink,
            textAlign = TextAlign.End,
        )
    }
}

/** Kozu primary action: a capsule in the action role. */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(if (enabled) Kozu.Action else Kozu.Subtle, CircleShape)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) Kozu.OnAction else Kozu.Secondary,
        )
    }
}

/** Kozu secondary action: a frosted glass capsule with ink text. */
@Composable
fun GlassButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Box(
        modifier
            .heightIn(min = 56.dp)
            .kozuFrost(FrostLevel.Control, CircleShape)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) Kozu.Ink else Kozu.Secondary,
        )
    }
}

/** Calm empty or disconnected message on a frosted card: a short headline and one sentence. */
@Composable
fun EmptyMessage(headline: String, body: String, modifier: Modifier = Modifier) {
    KozuFrostSurface(FrostLevel.Card, RoundedCornerShape(KozuRadius.Control), modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(headline, style = MaterialTheme.typography.titleLarge, color = Kozu.Ink)
            Text(body, style = MaterialTheme.typography.bodyLarge, color = Kozu.Secondary)
        }
    }
}

/**
 * The device's 128x64 LCD: black pixels on the orange backlight, scaled to fill the width
 * at a 2:1 aspect. Shows [placeholder] on a frosted panel when there is no frame.
 */
@Composable
fun LcdPanel(frame: RpcResponse.ScreenFrame?, placeholder: String, modifier: Modifier = Modifier) {
    if (frame == null) {
        KozuFrostSurface(
            FrostLevel.Card,
            RoundedCornerShape(KozuRadius.Control),
            modifier.fillMaxWidth().aspectRatio(2f),
            contentAlignment = Alignment.Center,
        ) {
            Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = Kozu.Secondary)
        }
        return
    }
    val image = remember(frame) {
        val pixels = IntArray(frame.width * frame.height) { i ->
            if (frame.pixel(i % frame.width, i / frame.width)) android.graphics.Color.BLACK
            else android.graphics.Color.TRANSPARENT
        }
        Bitmap.createBitmap(pixels, frame.width, frame.height, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    // The bezel is a frosted card; the backlight keeps the hardware's orange.
    KozuFrostSurface(
        FrostLevel.Card,
        RoundedCornerShape(KozuRadius.Control),
        modifier.fillMaxWidth().semantics { contentDescription = "Device screen" },
    ) {
        Box(
            Modifier
                .padding(10.dp)
                .fillMaxWidth()
                .aspectRatio(2f)
                .background(KineticOrange, RoundedCornerShape(KozuRadius.inner(KozuRadius.Control, 10.dp))),
        ) {
            Canvas(Modifier.padding(8.dp).fillMaxSize()) {
                // Nearest-neighbour scaling keeps every LCD pixel a crisp square.
                drawImage(
                    image,
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                    filterQuality = FilterQuality.None,
                )
            }
        }
    }
}

/** Text rendered the way the device's poster screen shows it: mono, black on orange, 2:1. */
@Composable
fun LcdText(lines: List<String>, modifier: Modifier = Modifier) {
    KozuFrostSurface(FrostLevel.Card, RoundedCornerShape(KozuRadius.Control), modifier.fillMaxWidth()) {
        Column(
            Modifier
                .padding(10.dp)
                .fillMaxWidth()
                .aspectRatio(2f)
                .background(KineticOrange, RoundedCornerShape(KozuRadius.inner(KozuRadius.Control, 10.dp)))
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            lines.forEach {
                Text(it, color = Color.Black, fontFamily = FontFamily.Monospace, fontSize = 15.sp, lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold)
            }
        }
    }
}

/** Kozu dialog: an overlay-frost sheet (60% tint, 40 dp blur) with a 32 dp corner. */
@Composable
fun KozuDialog(
    title: String,
    onDismissRequest: () -> Unit,
    confirm: @Composable RowScope.() -> Unit,
    dismiss: @Composable RowScope.() -> Unit,
    body: @Composable ColumnScope.() -> Unit,
) {
    Dialog(onDismissRequest = onDismissRequest) {
        KozuFrostSurface(FrostLevel.Overlay, RoundedCornerShape(KozuRadius.Sheet), Modifier.fillMaxWidth()) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(title, style = MaterialTheme.typography.titleLarge, color = Kozu.Ink)
                CompositionLocalProvider(LocalContentColor provides Kozu.Secondary) { body() }
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                ) {
                    dismiss()
                    confirm()
                }
            }
        }
    }
}

@Composable
fun RowScope.Fill() = Spacer(Modifier.weight(1f))
