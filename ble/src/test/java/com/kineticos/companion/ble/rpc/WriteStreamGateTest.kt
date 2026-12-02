package com.kineticos.companion.ble.rpc

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WriteStreamGateTest {

    @Test
    fun idleToStreamingToIdle() {
        val g = WriteStreamGate()
        assertTrue(g.tryBegin(4))
        assertEquals(WriteStreamGate.State.Streaming(4), g.state.value)
        assertTrue(g.shouldContinue(4))
        assertFalse(g.shouldContinue(5))
        g.finish(4)
        assertEquals(WriteStreamGate.State.Idle, g.state.value)
    }

    @Test
    fun onlyOneStreamAtATime() {
        val g = WriteStreamGate()
        assertTrue(g.tryBegin(1))
        assertFalse(g.tryBegin(2))
    }

    @Test
    fun abortStopsTheStreamButKeepsItOpenUntilFinished() {
        val g = WriteStreamGate()
        assertNull(g.requestAbort())
        g.tryBegin(7)
        assertEquals(7, g.requestAbort())
        assertEquals(WriteStreamGate.State.Aborting(7), g.state.value)
        assertFalse(g.shouldContinue(7))
        assertFalse(g.tryBegin(8))
        g.finish(7)
        assertTrue(g.tryBegin(8))
    }

    @Test
    fun finishForAnotherIdIsIgnored() {
        val g = WriteStreamGate()
        g.tryBegin(3)
        g.finish(99)
        assertEquals(WriteStreamGate.State.Streaming(3), g.state.value)
    }

    @Test
    fun preemptWaitsForTheStreamToClose() = runTest {
        val g = WriteStreamGate()
        g.tryBegin(1)
        var proceeded = false
        launch { g.preempt(); proceeded = true }
        runCurrent()
        assertFalse(proceeded)
        assertEquals(WriteStreamGate.State.Aborting(1), g.state.value)
        g.finish(1)
        runCurrent()
        assertTrue(proceeded)
    }

    @Test
    fun preemptWhenIdleReturnsImmediately() = runTest {
        WriteStreamGate().preempt()
    }
}
