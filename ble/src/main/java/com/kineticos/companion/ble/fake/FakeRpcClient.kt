package com.kineticos.companion.ble.fake

import com.kineticos.companion.ble.rpc.HandshakeResult
import com.kineticos.companion.ble.rpc.RpcClient
import com.kineticos.companion.ble.rpc.RpcException
import com.kineticos.companion.ble.rpc.RpcRequest
import com.kineticos.companion.ble.rpc.RpcResponse
import com.kineticos.companion.ble.transport.Transport
import com.kineticos.companion.ble.transport.TransportState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout

/** In-memory RPC client for previews and tests. Pairs with [FakeTransport]. */
class FakeRpcClient(
    override val transport: Transport,
    private val timeoutMs: Long = 1_000,
) : RpcClient {
    private var session: HandshakeResult? = null

    override suspend fun handshake(): HandshakeResult {
        if (transport.state.value != TransportState.Connected) throw RpcException("Transport not connected")
        transport.send(FakeWire.HELLO)
        val reply = withTimeout(timeoutMs) { transport.incoming.first() }
        val (major, minor, name) = FakeWire.parseWelcome(reply) ?: throw RpcException("Bad handshake reply")
        return HandshakeResult(major, minor, name).also { session = it }
    }

    override suspend fun call(request: RpcRequest): RpcResponse {
        val info = session ?: throw RpcException("Handshake required")
        return when (request) {
            RpcRequest.Ping -> {
                transport.send(FakeWire.PING)
                withTimeout(timeoutMs) { transport.incoming.first() }
                RpcResponse.Pong
            }
            RpcRequest.DeviceInfo -> RpcResponse.DeviceInfo(
                mapOf("name" to info.deviceName, "protocol" to "${info.protocolMajor}.${info.protocolMinor}"),
            )
            is RpcRequest.ListDirectory -> RpcResponse.DirectoryListing(
                request.path,
                listOf("apps", "infrared", "subghz", "nfc"),
            )
        }
    }

    override suspend fun close() {
        session = null
        transport.disconnect()
    }
}
