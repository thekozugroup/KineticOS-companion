package com.kineticos.companion.ble.transport

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FlowControlTest {

    private fun be(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())

    @Test
    fun windowIsBigEndianU32() {
        assertEquals(1024, FlowControlWindow.parseWindow(byteArrayOf(0, 0, 0x04, 0)))
        assertEquals(0x01020304, FlowControlWindow.parseWindow(byteArrayOf(1, 2, 3, 4)))
        assertEquals(Int.MAX_VALUE, FlowControlWindow.parseWindow(byteArrayOf(-1, -1, -1, -1)))
    }

    @Test
    fun acquireGrantsWhatRemainsWithoutWaiting() = runTest {
        val w = FlowControlWindow()
        w.onWindowValue(be(100))
        assertEquals(60, w.acquire(60))
        assertEquals(40, w.acquire(60)) // partial grant, not a stall
        assertEquals(0, w.remaining.value)
    }

    @Test
    fun acquireSuspendsOnlyAtZeroAndResumesOnNotify() = runTest {
        val w = FlowControlWindow(0)
        var granted = -1
        launch { granted = w.acquire(10) }
        runCurrent()
        assertEquals(-1, granted)
        w.onWindowValue(be(1024))
        runCurrent()
        assertEquals(10, granted)
        assertEquals(1014, w.remaining.value)
    }

    @Test
    fun notifyReplacesRatherThanAddsBudget() {
        val w = FlowControlWindow(5)
        w.onWindowValue(be(1024))
        assertEquals(1024, w.remaining.value)
    }

    /**
     * 1500 bytes, ATT payload 244, window 1024: the writer must spend the whole window (four full
     * writes and one 48-byte write), then wait, then finish after the firmware refreshes the window.
     */
    @Test
    fun writerSplitsToConsumeWindowThenWaitsForRefresh() = runTest {
        val w = FlowControlWindow()
        w.onWindowValue(be(1024))
        val writes = mutableListOf<ByteArray>()
        val writer = FlowControlledWriter(w, maxWrite = { 244 }) { writes += it }
        val data = ByteArray(1500) { it.toByte() }
        var done = false
        launch { writer.write(data); done = true }
        runCurrent()
        assertEquals(listOf(244, 244, 244, 244, 48), writes.map { it.size })
        assertEquals(0, w.remaining.value)
        assertFalse(done)

        w.onWindowValue(be(1024))
        runCurrent()
        assertTrue(done)
        assertEquals(listOf(244, 244, 244, 244, 48, 244, 232), writes.map { it.size })
        assertArrayEquals(data, writes.reduce { a, b -> a + b })
        assertEquals(1024 - 476, w.remaining.value)
    }

    @Test
    fun concurrentWritesDoNotInterleave() = runTest {
        val w = FlowControlWindow()
        w.onWindowValue(be(10))
        val writes = mutableListOf<ByteArray>()
        val writer = FlowControlledWriter(w, maxWrite = { 4 }) { writes += it }
        launch { writer.write(ByteArray(8) { 1 }) }
        launch { writer.write(ByteArray(8) { 2 }) }
        runCurrent()
        w.onWindowValue(be(10))
        runCurrent()
        val stream = writes.reduce { a, b -> a + b }
        assertArrayEquals(ByteArray(8) { 1 } + ByteArray(8) { 2 }, stream)
    }
}
