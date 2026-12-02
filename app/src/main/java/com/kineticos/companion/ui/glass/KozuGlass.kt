package com.kineticos.companion.ui.glass

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.GlobalPositionAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kineticos.companion.ui.theme.Kozu
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Kozu frost levels (foundations.md, "Frost and opaque surfaces"), dark appearance. */
enum class FrostLevel(val fillAlpha: Float, val blur: Dp) {
    /** Buttons, chips, pills. */
    Control(0.34f, 28.dp),

    /** Cards, grouped lists, toolbars, the navigation capsule. */
    Card(0.44f, 28.dp),

    /** Sheets and dialogs. */
    Overlay(0.60f, 40.dp),
}

/**
 * Static two-colour off-screen radial backdrop behind the app, plus pre-blurred copies for frost.
 *
 * Every frosted surface paints the screen-aligned crop of the blurred field behind it, then a flat
 * dark frost tint (no gradients on elements). Blur is computed once in Kotlin at 2 dp per pixel so
 * it renders identically on API 26–37 and in Paparazzi.
 */
@Immutable
class KozuBackdrop internal constructor(
    internal val field: ImageBitmap?,
    internal val rootSize: IntSize,
    /** Root pixels per field pixel on each axis. */
    internal val scaleX: Float,
    internal val scaleY: Float,
    private val blurred: Map<Dp, ImageBitmap>,
    val reduceTransparency: Boolean,
    internal val origin: OriginHolder,
) {
    internal fun fieldFor(level: FrostLevel): ImageBitmap? = blurred[level.blur]

    companion object {
        /** Solid canvas with opaque surfaces: previews outside a host and Reduce Transparency. */
        val Opaque = KozuBackdrop(null, IntSize.Zero, 1f, 1f, emptyMap(), true, OriginHolder())
    }
}

/** Host position on screen. Written after layout and read during draw, so it is never stale in a frame. */
internal class OriginHolder {
    var onScreen: Offset = Offset.Zero
}

val LocalKozuBackdrop = staticCompositionLocalOf { KozuBackdrop.Opaque }

/** Field resolution: one field pixel per 2 dp. Smooth for a 28 dp blur, cheap to compute. */
private const val FIELD_DP_PER_PIXEL = 2f

/** Off-screen radial origin (top-right, outside the viewport) and reach. */
private const val RADIAL_CENTER_X = 1.28f
private const val RADIAL_CENTER_Y = -0.14f
private const val RADIAL_RADIUS = 1.25f

/**
 * Fills its bounds with a calm two-colour radial gradient radiating from off-screen top-right
 * (deep navy canvas into a muted slate-blue glow) and provides blurred copies to every [kozuFrost]
 * surface inside, including dialogs.
 */
@Composable
fun KozuBackdropHost(
    modifier: Modifier = Modifier,
    reduceTransparency: Boolean = false,
    content: @Composable () -> Unit,
) {
    val density = LocalDensity.current.density
    BoxWithConstraints(modifier.fillMaxSize()) {
        val w = if (constraints.hasBoundedWidth) constraints.maxWidth else 1080
        val h = if (constraints.hasBoundedHeight) constraints.maxHeight else 2400
        val origin = remember { OriginHolder() }
        val backdrop = remember(w, h, density, reduceTransparency) {
            if (reduceTransparency || w <= 0 || h <= 0) {
                KozuBackdrop(null, IntSize(w, h), 1f, 1f, emptyMap(), true, origin)
            } else {
                buildBackdrop(IntSize(w, h), density, origin)
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .onGloballyPositioned { origin.onScreen = it.positionOnScreen() }
                .drawBehind {
                    val image = backdrop.field
                    if (image == null) {
                        drawRect(Kozu.Canvas)
                    } else {
                        drawImage(
                            image,
                            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                            filterQuality = FilterQuality.Medium,
                        )
                    }
                },
        ) {
            CompositionLocalProvider(LocalKozuBackdrop provides backdrop, content = content)
        }
    }
}

private fun buildBackdrop(
    root: IntSize,
    density: Float,
    origin: OriginHolder,
): KozuBackdrop {
    val pxPerField = FIELD_DP_PER_PIXEL * density
    val fw = ceil(root.width / pxPerField).toInt().coerceAtLeast(1)
    val fh = ceil(root.height / pxPerField).toInt().coerceAtLeast(1)
    val rawField = FrostBlur.radialField(
        w = fw,
        h = fh,
        innerColor = Kozu.BackdropGlow.toArgb(),
        outerColor = Kozu.Canvas.toArgb(),
        centerXFrac = RADIAL_CENTER_X,
        centerYFrac = RADIAL_CENTER_Y,
        radiusFrac = RADIAL_RADIUS,
    )
    val fieldBitmap = Bitmap.createBitmap(rawField, fw, fh, Bitmap.Config.ARGB_8888).asImageBitmap()
    val scaleX = root.width.toFloat() / fw
    val scaleY = root.height.toFloat() / fh

    val blurred = FrostLevel.entries.map { it.blur }.distinct().associateWith { blur ->
        val sigma = blur.value * density / scaleX
        val out = FrostBlur.gaussian(rawField, fw, fh, sigma)
        Bitmap.createBitmap(out, fw, fh, Bitmap.Config.ARGB_8888).asImageBitmap()
    }
    return KozuBackdrop(
        field = fieldBitmap,
        rootSize = root,
        scaleX = scaleX,
        scaleY = scaleY,
        blurred = blurred,
        reduceTransparency = false,
        origin = origin,
    )
}

/**
 * Kozu frost: draws the blurred backdrop crop that sits behind this element, clipped to [shape],
 * then a flat dark frost tint at the [level]'s fill opacity. No gradients are painted on elements.
 *
 * [liquidRim] adds a crisp flat hairline rim for circular Liquid Glass buttons and floating bars.
 */
fun Modifier.kozuFrost(
    level: FrostLevel,
    shape: Shape,
    liquidRim: Boolean = false,
    tint: Color = Kozu.FrostTint,
): Modifier = this then FrostElement(level, shape, liquidRim, tint)

private data class FrostElement(
    val level: FrostLevel,
    val shape: Shape,
    val liquidRim: Boolean,
    val tint: Color,
) : ModifierNodeElement<FrostNode>() {
    override fun create() = FrostNode(level, shape, liquidRim, tint)
    override fun update(node: FrostNode) {
        node.level = level
        node.shape = shape
        node.liquidRim = liquidRim
        node.tint = tint
        node.invalidateDraw()
    }
}

private class FrostNode(
    var level: FrostLevel,
    var shape: Shape,
    var liquidRim: Boolean,
    var tint: Color,
) : Modifier.Node(), DrawModifierNode, GlobalPositionAwareModifierNode, CompositionLocalConsumerModifierNode {

    private var onScreen = Offset.Unspecified
    private val paint = android.graphics.Paint(
        android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG or
            android.graphics.Paint.DITHER_FLAG,
    )
    private val matrix = Matrix()

    override fun onGloballyPositioned(coordinates: LayoutCoordinates) {
        val p = coordinates.positionOnScreen()
        if (p != onScreen) {
            onScreen = p
            invalidateDraw()
        }
    }

    override fun ContentDrawScope.draw() {
        val backdrop = currentValueOf(LocalKozuBackdrop)
        val outline = shape.createOutline(size, layoutDirection, this)
        val field = backdrop.fieldFor(level)
        if (!backdrop.reduceTransparency && field != null && onScreen.isSpecified) {
            val rel = onScreen - backdrop.origin.onScreen
            matrix.setScale(backdrop.scaleX, backdrop.scaleY)
            matrix.postTranslate(-rel.x, -rel.y)
            paint.shader = BitmapShader(field.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                .apply { setLocalMatrix(matrix) }
            val path = Path().apply { addOutline(outline) }.asAndroidPath()
            drawIntoCanvas { it.nativeCanvas.drawPath(path, paint) }
            drawOutline(outline, tint.copy(alpha = level.fillAlpha))
        } else {
            drawOutline(outline, Kozu.Surface)
        }
        drawContent()
        if (liquidRim) drawFlatGlassRim()
    }

    private fun ContentDrawScope.drawFlatGlassRim() {
        // Flat translucent rim — no gradient fill or gradient stroke on elements.
        val stroke = 0.75.dp.toPx()
        val inset = stroke / 2
        val inner = Size(size.width - stroke, size.height - stroke)
        val rimOutline: Outline = shape.createOutline(inner, layoutDirection, this)
        translate(inset, inset) {
            drawOutline(
                rimOutline,
                color = Color.White.copy(alpha = 0.16f),
                style = Stroke(stroke),
            )
        }
    }
}

/** A frosted container. Content defaults to Kozu ink. */
@Composable
fun KozuFrostSurface(
    level: FrostLevel,
    shape: Shape,
    modifier: Modifier = Modifier,
    liquidRim: Boolean = false,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(modifier.kozuFrost(level, shape, liquidRim), contentAlignment = contentAlignment) {
        CompositionLocalProvider(LocalContentColor provides Kozu.Ink) { content() }
    }
}
