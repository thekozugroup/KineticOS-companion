package com.kineticos.companion.ui.glass

import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure-Kotlin image operations behind the frosted backdrop. No platform blur is used, so the same
 * pixels come out of Paparazzi's layoutlib, API 26 and API 37.
 */
internal object FrostBlur {

    /**
     * Renders a two-colour radial gradient into an ARGB array of size [w]x[h]. The centre sits at
     * ([centerXFrac] * w, [centerYFrac] * h), which may lie off-screen so only a gentle sweep enters
     * the viewport. [radiusFrac] is measured against max(w, h).
     */
    fun radialField(
        w: Int,
        h: Int,
        innerColor: Int,
        outerColor: Int,
        centerXFrac: Float,
        centerYFrac: Float,
        radiusFrac: Float,
    ): IntArray {
        val cx = w * centerXFrac
        val cy = h * centerYFrac
        val radius = maxOf(w, h) * radiusFrac
        val r0 = (innerColor shr 16) and 0xFF
        val g0 = (innerColor shr 8) and 0xFF
        val b0 = innerColor and 0xFF
        val r1 = (outerColor shr 16) and 0xFF
        val g1 = (outerColor shr 8) and 0xFF
        val b1 = outerColor and 0xFF
        val out = IntArray(w * h)
        for (y in 0 until h) {
            val dy = y + 0.5f - cy
            val row = y * w
            for (x in 0 until w) {
                val dx = x + 0.5f - cx
                val t = (hypot(dx, dy) / radius).coerceIn(0f, 1f)
                // Smoothstep falloff prevents a hard ring where the radius ends.
                val s = t * t * (3f - 2f * t)
                val r = (r0 + (r1 - r0) * s).roundToInt().coerceIn(0, 255)
                val g = (g0 + (g1 - g0) * s).roundToInt().coerceIn(0, 255)
                val b = (b0 + (b1 - b0) * s).roundToInt().coerceIn(0, 255)
                out[row + x] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return out
    }

    /**
     * Area-averages the [cropW]x[cropH] region at ([cropX], [cropY]) of an ARGB [src] image
     * ([srcW] wide) down to [outW]x[outH]. Each output pixel averages the source pixels it covers.
     */
    fun downsample(
        src: IntArray, srcW: Int,
        cropX: Int, cropY: Int, cropW: Int, cropH: Int,
        outW: Int, outH: Int,
    ): IntArray {
        val out = IntArray(outW * outH)
        for (oy in 0 until outH) {
            val y0 = cropY + oy * cropH / outH
            val y1 = maxOf(y0 + 1, cropY + (oy + 1) * cropH / outH)
            for (ox in 0 until outW) {
                val x0 = cropX + ox * cropW / outW
                val x1 = maxOf(x0 + 1, cropX + (ox + 1) * cropW / outW)
                var r = 0L; var g = 0L; var b = 0L
                for (y in y0 until y1) {
                    val row = y * srcW
                    for (x in x0 until x1) {
                        val p = src[row + x]
                        r += (p shr 16) and 0xFF; g += (p shr 8) and 0xFF; b += p and 0xFF
                    }
                }
                val n = ((y1 - y0) * (x1 - x0)).toLong()
                out[oy * outW + ox] =
                    (0xFF shl 24) or ((r / n).toInt() shl 16) or ((g / n).toInt() shl 8) or (b / n).toInt()
            }
        }
        return out
    }

    /**
     * Gaussian blur with standard deviation [sigma] pixels, approximated by three box passes per axis
     * (W. Jarosz, "Fast Image Convolutions"). Edges clamp. Returns a new opaque ARGB array.
     */
    fun gaussian(pixels: IntArray, w: Int, h: Int, sigma: Float): IntArray {
        if (sigma < 0.5f) return pixels.copyOf()
        val r = IntArray(w * h) { (pixels[it] shr 16) and 0xFF }
        val g = IntArray(w * h) { (pixels[it] shr 8) and 0xFF }
        val b = IntArray(w * h) { pixels[it] and 0xFF }
        val tmp = IntArray(w * h)
        for (box in boxSizes(sigma, 3)) {
            val radius = (box - 1) / 2
            for (ch in arrayOf(r, g, b)) {
                boxHorizontal(ch, tmp, w, h, radius)
                boxVertical(tmp, ch, w, h, radius)
            }
        }
        return IntArray(w * h) { (0xFF shl 24) or (r[it] shl 16) or (g[it] shl 8) or b[it] }
    }

    /** Odd box widths whose three-pass convolution has standard deviation close to [sigma]. */
    fun boxSizes(sigma: Float, n: Int): IntArray {
        val ideal = sqrt(12.0 * sigma * sigma / n + 1)
        var wl = floor(ideal).toInt()
        if (wl % 2 == 0) wl--
        val wu = wl + 2
        val mIdeal = (12.0 * sigma * sigma - n * wl * wl - 4 * n * wl - 3 * n) / (-4 * wl - 4)
        val m = mIdeal.roundToInt()
        return IntArray(n) { if (it < m) wl else wu }
    }

    private fun boxHorizontal(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val span = 2 * radius + 1
        for (y in 0 until h) {
            val row = y * w
            var sum = 0
            for (k in -radius..radius) sum += src[row + k.coerceIn(0, w - 1)]
            for (x in 0 until w) {
                dst[row + x] = (sum + span / 2) / span
                sum += src[row + (x + radius + 1).coerceAtMost(w - 1)] - src[row + (x - radius).coerceAtLeast(0)]
            }
        }
    }

    private fun boxVertical(src: IntArray, dst: IntArray, w: Int, h: Int, radius: Int) {
        val span = 2 * radius + 1
        for (x in 0 until w) {
            var sum = 0
            for (k in -radius..radius) sum += src[k.coerceIn(0, h - 1) * w + x]
            for (y in 0 until h) {
                dst[y * w + x] = (sum + span / 2) / span
                sum += src[(y + radius + 1).coerceAtMost(h - 1) * w + x] - src[(y - radius).coerceAtLeast(0) * w + x]
            }
        }
    }
}
