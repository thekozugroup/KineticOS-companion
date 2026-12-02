package com.kineticos.companion.ble.rpc

import com.google.protobuf.ByteString
import com.kineticos.companion.proto.Flipper
import com.kineticos.companion.proto.Flipper.CommandStatus
import com.kineticos.companion.proto.screen.Gui
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FlipperRpcClientTest {

    private fun TestScope.client(device: PbFakeDevice, timeoutMs: Long = 1_000) =
        FlipperRpcClient(device, backgroundScope, timeoutMs).also { runCurrent() }

    @Test
    fun pingEchoesDataAndIdsStartAtOne() = runTest {
        val device = PbFakeDevice()
        val c = client(device)
        val r = c.ping(byteArrayOf(1, 2, 3))
        assertArrayEquals(byteArrayOf(1, 2, 3), (r as RpcResult.Ok).value)
        assertEquals(1, device.received.single().commandId)
        c.ping()
        assertEquals(2, device.received.last().commandId)
    }

    @Test
    fun multiPartResponsesAreCollectedUntilHasNextFalse() = runTest {
        val c = client(PbFakeDevice())
        val info = c.getDeviceInfo().getOrNull()!!
        assertEquals("Kinetic", info["hardware_name"])
        assertEquals("1.5.1-kineticos", info["firmware_version"])
        assertEquals(3, info.size)
        assertEquals(mapOf("pwrinfo.charge.level" to "82"), c.propertyGet("pwrinfo.charge").getOrNull())
    }

    @Test
    fun handshakeReadsVersionAndName() = runTest {
        val c = client(PbFakeDevice())
        val h = c.handshake()
        assertEquals(HandshakeResult(0, 25, "Kinetic"), h)
    }

    @Test
    fun errorStatusBecomesFailed() = runTest {
        val c = client(PbFakeDevice())
        assertEquals(RpcResult.Failed(CommandStatus.ERROR_STORAGE_NOT_EXIST), c.storageRead("/ext/missing"))
    }

    @Test
    fun silentDeviceTimesOutAtTheGivenDeadline() = runTest {
        val device = PbFakeDevice().apply { silent = true }
        val c = client(device)
        val r = async { c.ping(timeoutMs = 250) }
        advanceTimeBy(249)
        assertTrue(r.isActive)
        advanceTimeBy(2)
        assertEquals(RpcResult.TimedOut(250), r.await())
    }

    @Test
    fun writeStreamsChunksUnderOneIdAndGetsOneReply() = runTest {
        val device = PbFakeDevice()
        val c = client(device)
        device.files["/ext/a.txt"] = ByteArray(5000) // existing content is truncated
        val data = ByteArray(1300) { (it % 251).toByte() }
        assertEquals(RpcResult.Ok(Unit), c.storageWrite("/ext/a.txt", data))
        val writes = device.received.filter { it.hasStorageWriteRequest() }
        assertEquals(listOf(512, 512, 276), writes.map { it.storageWriteRequest.file.data.size() })
        assertEquals(1, writes.map { it.commandId }.distinct().size)
        assertEquals(listOf(true, true, false), writes.map { it.hasNext })
        assertArrayEquals(data, device.files["/ext/a.txt"])
        assertEquals(WriteStreamGate.State.Idle, c.writeGate.state.value)
    }

    @Test
    fun emptyWriteIsOneFinalChunk() = runTest {
        val device = PbFakeDevice()
        val c = client(device)
        assertEquals(RpcResult.Ok(Unit), c.storageWrite("/ext/empty", ByteArray(0)))
        assertEquals(0, device.files["/ext/empty"]!!.size)
        assertEquals(false, device.received.single().hasNext)
    }

    @Test
    fun interleavedCallAbortsTheWriteCleanly() = runTest {
        val device = PbFakeDevice(sendDelayMs = 10)
        val c = client(device)
        val data = ByteArray(512 * 10) { 7 }
        val write = async { c.storageWrite("/ext/big.bin", data, timeoutMs = 10_000) }
        advanceTimeBy(35) // three chunks out
        val ping = async { c.ping(byteArrayOf(9)) }
        advanceTimeBy(1_000)

        val w = write.await()
        assertTrue("write result $w", w is RpcResult.Aborted)
        val sent = (w as RpcResult.Aborted).bytesSent
        assertTrue(sent in 512 until data.size)
        assertArrayEquals(byteArrayOf(9), (ping.await() as RpcResult.Ok).value)

        // The stream was closed by the client (final empty chunk) before the ping went out,
        // so the firmware never had to interrupt it.
        assertEquals(0, device.interruptedWrites)
        val writes = device.received.filter { it.hasStorageWriteRequest() }
        assertEquals(false, writes.last().hasNext)
        assertEquals(0, writes.last().storageWriteRequest.file.data.size())
        val pingIndex = device.received.indexOfFirst { it.hasSystemPingRequest() }
        assertTrue(pingIndex > device.received.indexOf(writes.last()))
        assertEquals(sent, device.files["/ext/big.bin"]!!.size)
    }

    @Test
    fun secondWritePreemptsTheFirst() = runTest {
        val device = PbFakeDevice(sendDelayMs = 10)
        val c = client(device)
        val first = async { c.storageWrite("/ext/one", ByteArray(4096), timeoutMs = 10_000) }
        advanceTimeBy(25)
        val second = async { c.storageWrite("/ext/two", ByteArray(600) { 1 }, timeoutMs = 10_000) }
        advanceTimeBy(1_000)
        assertTrue(first.await() is RpcResult.Aborted)
        assertEquals(RpcResult.Ok(Unit), second.await())
        assertEquals(600, device.files["/ext/two"]!!.size)
        assertEquals(0, device.interruptedWrites)
    }

    @Test
    fun readListMd5AndInfo() = runTest {
        val device = PbFakeDevice()
        val c = client(device)
        val big = ByteArray(1500) { it.toByte() }
        for (i in 0 until 10) device.files["/ext/nfc/card$i.nfc"] = byteArrayOf(i.toByte())
        device.files["/ext/big"] = big
        assertArrayEquals(big, c.storageRead("/ext/big").getOrNull())
        assertEquals(10, c.storageList("/ext/nfc").getOrNull()!!.size) // two list pages
        assertEquals(
            java.security.MessageDigest.getInstance("MD5").digest(big).joinToString("") { "%02x".format(it) },
            c.storageMd5("/ext/big").getOrNull(),
        )
        assertEquals(32_000_000_000L to 27_000_000_000L, c.storageInfo("/ext").getOrNull())
        assertEquals(RpcResult.Ok(Unit), c.storageMkdir("/ext/new"))
        assertEquals(RpcResult.Ok(Unit), c.storageDelete("/ext/big"))
    }

    @Test
    fun unsolicitedFramesGoToScreenFrames() = runTest {
        val device = PbFakeDevice()
        val c = client(device)
        val frame = async { c.captureFrame() }
        runCurrent()
        device.pushUnsolicited(
            Flipper.Main.newBuilder().setGuiScreenFrame(
                Gui.ScreenFrame.newBuilder().setData(ByteString.copyFrom(ByteArray(1024) { 1 })),
            ).build(),
        )
        val f = (frame.await() as RpcResult.Ok).value
        assertEquals(1024, f.data.size)
        val kinds = device.received.map { it.contentCase }
        assertEquals(
            listOf(Flipper.Main.ContentCase.GUI_START_SCREEN_STREAM_REQUEST, Flipper.Main.ContentCase.GUI_STOP_SCREEN_STREAM_REQUEST),
            kinds,
        )
    }

    @Test
    fun buttonPressIsPressShortRelease() = runTest {
        val device = PbFakeDevice()
        val c = client(device)
        assertEquals(RpcResult.Ok(Unit), c.pressButton(Gui.InputKey.OK, long = false))
        assertEquals(
            listOf(Gui.InputType.PRESS, Gui.InputType.SHORT, Gui.InputType.RELEASE),
            device.received.map { it.guiSendInputEventRequest.type },
        )
    }

    @Test
    fun stopSessionIsSentOnlyOnClose() = runTest {
        val device = PbFakeDevice()
        val c = client(device)
        c.handshake()
        c.call(RpcRequest.Ping)
        assertEquals(0, device.stopSessions)
        c.close()
        assertEquals(1, device.stopSessions)
        assertTrue(c.ping() is RpcResult.Disconnected)
    }

    @Test
    fun rpcClientCallMapsToUiResponses() = runTest {
        val device = PbFakeDevice()
        val c = client(device)
        c.handshake()
        assertEquals(RpcResponse.FirmwareVersion("1.5.1-kineticos"), c.call(RpcRequest.FirmwareVersion))
        assertEquals(RpcResponse.StorageInfo("/ext", 32_000_000_000, 27_000_000_000), c.call(RpcRequest.StorageInfo("/ext")))
        assertEquals(RpcResponse.Error(CommandStatus.ERROR_STORAGE_NOT_EXIST.number, "ERROR_STORAGE_NOT_EXIST"), c.call(RpcRequest.Md5("/nope")))
    }
}
