package com.kineticos.companion.ui

import com.kineticos.companion.ui.components.dotColumns
import com.kineticos.companion.ui.components.progressDotIsLit
import com.kineticos.companion.ui.glass.FrostBlur
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KozuMaterialsTest {

    private fun gray(v: Int) = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
    private fun red(p: Int) = (p shr 16) and 0xFF

    @Test fun blurKeepsAUniformFieldUnchanged() {
        val field = IntArray(40 * 30) { gray(90) }
        assertArrayEquals(field, FrostBlur.gaussian(field, 40, 30, 6f))
    }

    @Test fun blurSpreadsAnImpulseSymmetrically() {
        val w = 41
        val field = IntArray(w * w) { gray(0) }
        field[20 * w + 20] = gray(255)
        val out = FrostBlur.gaussian(field, w, w, 3f)
        val centre = red(out[20 * w + 20])
        assertTrue("peak is softened", centre in 1..254)
        assertEquals(red(out[20 * w + 17]), red(out[20 * w + 23]))
        assertEquals(red(out[17 * w + 20]), red(out[23 * w + 20]))
        assertTrue("falls off with distance", red(out[20 * w + 26]) <= red(out[20 * w + 22]))
    }

    @Test fun boxSizesAreOdd() {
        for (sigma in listOf(2f, 7.5f, 14f, 20f)) {
            FrostBlur.boxSizes(sigma, 3).forEach { assertEquals(1, it % 2) }
        }
    }

    @Test fun downsampleAveragesTheCoveredArea() {
        // 4x2 source: left half 0, right half 200; 2x1 output averages each half.
        val src = intArrayOf(gray(0), gray(0), gray(200), gray(200), gray(0), gray(0), gray(200), gray(200))
        val out = FrostBlur.downsample(src, 4, 0, 0, 4, 2, 2, 1)
        assertEquals(0, red(out[0]))
        assertEquals(200, red(out[1]))
    }

    @Test fun dotMatrixMatchesTheKozuSpec() {
        // A 15-unit track fits two columns (foundations.md, "Dot matrices").
        assertEquals(2, dotColumns(15f, 8f, 4f))
        assertEquals(0, dotColumns(3f, 8f, 4f))
        // Ten visible dots at 56%: five lit, filling column by column, top before bottom.
        val lit = (0 until 5).flatMap { c -> (0 until 2).map { r -> progressDotIsLit(c, r, 5, 56) } }
        assertEquals(listOf(true, true, true, true, true, false, false, false, false, false), lit)
        assertTrue((0 until 5).none { progressDotIsLit(it, 0, 5, 0) })
        assertTrue((0 until 5).all { progressDotIsLit(it, 1, 5, 100) })
    }
}
