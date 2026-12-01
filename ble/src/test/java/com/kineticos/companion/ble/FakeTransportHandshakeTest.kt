package com.kineticos.companion.ble

import com.kineticos.companion.ble.fake.FakeRpcClient
import com.kineticos.companion.ble.fake.FakeTransport
import com.kineticos.companion.ble.rpc.RpcException
import com.kineticos.companion.ble.rpc.RpcRequest
import com.kineticos.companion.ble.rpc.RpcResponse
import com.kineticos.companion.ble.transport.TransportState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FakeTransportHandshakeTest {

    @Test
    fun connectMovesThroughConnectingToConnected() = runTest {
        val transport = FakeTransport(connectDelayMs = 200)
        val job = launch { transport.connect(FakeTransport.previewDevice) }

        runCurrent()
        assertEquals(TransportState.Connecting, transport.state.value)

        advanceTimeBy(201)
        assertEquals(TransportState.Connected, transport.state.value)
        job.join()
    }

    @Test
    fun handshakeReturnsProtocolVersionAndName() = runTest {
        val transport = FakeTransport(deviceName = "Bench Unit")
        transport.connect(FakeTransport.previewDevice)
        val client = FakeRpcClient(transport)

        val result = client.handshake()

        assertEquals(0, result.protocolMajor)
        assertEquals(1, result.protocolMinor)
        assertEquals("Bench Unit", result.deviceName)
        assertEquals("HELLO", transport.sent.single().decodeToString())
        assertEquals(RpcResponse.Pong, client.call(RpcRequest.Ping))

        client.close()
        assertEquals(TransportState.Disconnected, transport.state.value)
    }

    @Test
    fun handshakeFailsWhenNotConnected() = runTest {
        val client = FakeRpcClient(FakeTransport())
        try {
            client.handshake()
            fail("Expected RpcException")
        } catch (e: RpcException) {
            assertTrue(e.message!!.contains("not connected"))
        }
    }

    @Test
    fun callBeforeHandshakeIsRejected() = runTest {
        val transport = FakeTransport()
        transport.connect(FakeTransport.previewDevice)
        try {
            FakeRpcClient(transport).call(RpcRequest.DeviceInfo)
            fail("Expected RpcException")
        } catch (e: RpcException) {
            assertEquals("Handshake required", e.message)
        }
    }
}
