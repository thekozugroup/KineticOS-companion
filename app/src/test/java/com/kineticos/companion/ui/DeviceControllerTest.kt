package com.kineticos.companion.ui

import com.kineticos.companion.ble.fake.FakeTransport
import com.kineticos.companion.ble.rpc.InputKey
import com.kineticos.companion.ble.rpc.InputType
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.model.Transfer
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DeviceControllerTest {

    private fun TestScope.connected(transport: FakeTransport = FakeTransport()): DeviceController {
        val c = DeviceController(this, transport)
        c.connect()
        runCurrent()
        assertEquals(LinkState.Connecting, c.state.value.link)
        advanceUntilIdle()
        return c
    }

    @Test
    fun connectRunsFakeHandshakeAndReadsDeviceValues() = runTest {
        val c = connected()
        val s = c.state.value
        assertEquals(LinkState.Connected, s.link)
        assertEquals(82, s.device!!.batteryPercent)
        assertEquals("0.1.0-kineticos", s.device!!.firmwareVersion)
        assertEquals("0.1", s.device!!.protocolVersion)
        assertEquals(4, s.files.folders.first { it.path == "/ext/infrared" }.count)
    }

    @Test
    fun remotePressesReachTransportAndEchoBack() = runTest {
        val transport = FakeTransport()
        val c = connected(transport)
        c.input(InputKey.Left, InputType.Short)
        c.input(InputKey.Ok, InputType.Long)
        advanceUntilIdle()
        assertEquals(listOf(InputKey.Left to InputType.Short, InputKey.Ok to InputType.Long), transport.inputLog)
        assertEquals(InputKey.Ok to InputType.Long, c.state.value.remote.lastEcho)
    }

    @Test
    fun streamingLoadsAFrame() = runTest {
        val c = connected()
        c.setStreaming(true)
        advanceUntilIdle()
        assertNotNull(c.state.value.remote.frame)
    }

    @Test
    fun shareEndsMd5Verified() = runTest {
        val c = connected()
        val folder = c.state.value.files.folders.first { it.path == "/ext/nfc" }
        c.openFolder(folder)
        advanceUntilIdle()
        c.share(c.state.value.files.entries.first())
        advanceUntilIdle()
        assertEquals(Transfer.Status.Verified, c.state.value.files.transfers.single().status)
    }

    @Test
    fun renameAndDeleteUpdateTheList() = runTest {
        val c = connected()
        c.openFolder(c.state.value.files.folders.first { it.path == "/ext/subghz" })
        advanceUntilIdle()
        val first = c.state.value.files.entries.first()
        c.rename(first, "Front gate.sub")
        advanceUntilIdle()
        assertEquals(true, c.state.value.files.entries.any { it.name == "Front gate.sub" })
        c.delete(c.state.value.files.entries.first { it.name == "Front gate.sub" })
        advanceUntilIdle()
        assertEquals(1, c.state.value.files.entries.size)
    }

    @Test
    fun ringMarksRingingThenClears() = runTest {
        val transport = FakeTransport()
        val c = connected(transport)
        c.ring()
        runCurrent()
        assertEquals(true, c.state.value.ringing)
        assertEquals(1, transport.ringCount)
        advanceUntilIdle()
        assertEquals(false, c.state.value.ringing)
    }
}
