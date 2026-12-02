package com.kineticos.companion.ble

import com.kineticos.companion.ble.fake.FakeFileSystem
import com.kineticos.companion.ble.fake.FakeRpcClient
import com.kineticos.companion.ble.fake.FakeTransport
import com.kineticos.companion.ble.rpc.InputKey
import com.kineticos.companion.ble.rpc.InputType
import com.kineticos.companion.ble.rpc.RpcRequest
import com.kineticos.companion.ble.rpc.RpcResponse
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FakeDeviceResponsesTest {

    private suspend fun connectedClient(transport: FakeTransport = FakeTransport()): FakeRpcClient {
        transport.connect(FakeTransport.previewDevice)
        return FakeRpcClient(transport).also { it.handshake() }
    }

    @Test
    fun cannedPowerVersionAndStorage() = runTest {
        val client = connectedClient(FakeTransport(batteryPercent = 64, charging = true, firmwareVersion = "9.9 test"))
        assertEquals(RpcResponse.PowerInfo(64, true), client.call(RpcRequest.PowerInfo))
        assertEquals(RpcResponse.FirmwareVersion("9.9 test"), client.call(RpcRequest.FirmwareVersion))
        val storage = client.call(RpcRequest.StorageInfo("/ext")) as RpcResponse.StorageInfo
        assertEquals("/ext", storage.path)
        assertTrue(storage.freeBytes in 1..storage.totalBytes)
    }

    @Test
    fun inputEventsAreEchoedInOrder() = runTest {
        val transport = FakeTransport()
        val client = connectedClient(transport)
        assertEquals(RpcResponse.InputEcho(InputKey.Up, InputType.Short), client.call(RpcRequest.Input(InputKey.Up)))
        assertEquals(
            RpcResponse.InputEcho(InputKey.Back, InputType.Long),
            client.call(RpcRequest.Input(InputKey.Back, InputType.Long)),
        )
        assertEquals(listOf(InputKey.Up to InputType.Short, InputKey.Back to InputType.Long), transport.inputLog)
    }

    @Test
    fun ringAndScreenFrame() = runTest {
        val transport = FakeTransport()
        val client = connectedClient(transport)
        assertEquals(RpcResponse.Ok, client.call(RpcRequest.Ring))
        assertEquals(1, transport.ringCount)
        val frame = client.call(RpcRequest.ScreenFrame) as RpcResponse.ScreenFrame
        assertEquals(128 * 64 / 8, frame.bits.size)
        assertTrue(frame.pixel(0, 10)) // separator line
        assertTrue(!frame.pixel(0, 0))
    }

    @Test
    fun fileTransferMd5MatchesDeviceMd5() = runTest {
        val client = connectedClient()
        val listing = client.call(RpcRequest.ListFiles("/ext/infrared")) as RpcResponse.FileListing
        val first = listing.files.first()
        val path = "/ext/infrared/${first.name}"
        val bytes = (client.call(RpcRequest.ReadFile(path)) as RpcResponse.FileContents).bytes
        val device = (client.call(RpcRequest.Md5(path)) as RpcResponse.Md5).hex
        assertEquals(device, FakeFileSystem.md5Hex(bytes))
        assertEquals(first.md5, device)
        assertEquals(32, device.length)

        assertEquals(RpcResponse.Ok, client.call(RpcRequest.Rename(path, "/ext/infrared/Den TV.ir")))
        assertEquals(RpcResponse.Ok, client.call(RpcRequest.Delete("/ext/infrared/Den TV.ir")))
        val after = client.call(RpcRequest.ListFiles("/ext/infrared")) as RpcResponse.FileListing
        assertEquals(listing.files.size - 1, after.files.size)
    }
}
