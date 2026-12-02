package com.kineticos.companion.ble.fake

import com.kineticos.companion.ble.rpc.HandshakeResult
import com.kineticos.companion.ble.rpc.InputKey
import com.kineticos.companion.ble.rpc.InputType
import com.kineticos.companion.ble.rpc.RpcClient
import com.kineticos.companion.ble.rpc.RpcException
import com.kineticos.companion.ble.rpc.RpcRequest
import com.kineticos.companion.ble.rpc.RpcResponse
import com.kineticos.companion.ble.transport.Transport
import com.kineticos.companion.ble.transport.TransportState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/**
 * In-memory RPC client for previews and tests. Pairs with [FakeTransport].
 *
 * Power, firmware version, storage, input, ring and screen requests travel over the
 * transport as [FakeWire] text. File operations are served from [fileSystem] directly.
 */
class FakeRpcClient(
    override val transport: Transport,
    private val timeoutMs: Long = 1_000,
    val fileSystem: FakeFileSystem = FakeFileSystem(),
) : RpcClient {
    private var session: HandshakeResult? = null
    private val wire = Mutex()

    override suspend fun handshake(): HandshakeResult {
        if (transport.state.value != TransportState.Connected) throw RpcException("Transport not connected")
        val reply = exchange(FakeWire.HELLO)
        val (major, minor, name) = FakeWire.parseWelcome(reply) ?: throw RpcException("Bad handshake reply")
        return HandshakeResult(major, minor, name).also { session = it }
    }

    override suspend fun call(request: RpcRequest): RpcResponse {
        val info = session ?: throw RpcException("Handshake required")
        return when (request) {
            RpcRequest.Ping -> {
                exchange(FakeWire.PING)
                RpcResponse.Pong
            }
            RpcRequest.DeviceInfo -> RpcResponse.DeviceInfo(
                mapOf("name" to info.deviceName, "protocol" to "${info.protocolMajor}.${info.protocolMinor}"),
            )
            is RpcRequest.ListDirectory -> RpcResponse.DirectoryListing(
                request.path,
                listOf("apps", "infrared", "subghz", "nfc"),
            )
            RpcRequest.PowerInfo -> {
                val parts = text(exchange(FakeWire.POWER), "POWER")
                RpcResponse.PowerInfo(parts[0].toInt(), parts[1] == "1")
            }
            RpcRequest.FirmwareVersion ->
                RpcResponse.FirmwareVersion(text(exchange(FakeWire.VERSION), "VERSION", limit = 1)[0])
            is RpcRequest.StorageInfo -> {
                val parts = text(exchange("STORAGE ${request.path}".encodeToByteArray()), "STORAGE")
                RpcResponse.StorageInfo(parts[0], parts[1].toLong(), parts[2].toLong())
            }
            is RpcRequest.Input -> {
                val parts = text(exchange(FakeWire.input(request.key, request.type)), "ECHO")
                RpcResponse.InputEcho(InputKey.valueOf(parts[0]), InputType.valueOf(parts[1]))
            }
            RpcRequest.Ring -> {
                exchange(FakeWire.RING)
                RpcResponse.Ok
            }
            RpcRequest.ScreenFrame -> {
                val reply = exchange(FakeWire.SCREEN)
                val prefix = FakeWire.FRAME_PREFIX
                if (reply.size < prefix.size || !reply.copyOfRange(0, prefix.size).contentEquals(prefix)) {
                    throw RpcException("Bad frame reply")
                }
                RpcResponse.ScreenFrame(
                    FakeWire.SCREEN_WIDTH,
                    FakeWire.SCREEN_HEIGHT,
                    reply.copyOfRange(prefix.size, reply.size),
                )
            }
            is RpcRequest.ListFiles -> fileSystem.list(request.path)
                ?.let { RpcResponse.FileListing(request.path, it) }
                ?: RpcResponse.Error(2, "No such directory: ${request.path}")
            is RpcRequest.ReadFile -> fileSystem.read(request.path)
                ?.let { RpcResponse.FileContents(request.path, it) }
                ?: RpcResponse.Error(2, "No such file: ${request.path}")
            is RpcRequest.Md5 -> fileSystem.read(request.path)
                ?.let { RpcResponse.Md5(request.path, FakeFileSystem.md5Hex(it)) }
                ?: RpcResponse.Error(2, "No such file: ${request.path}")
            is RpcRequest.Rename ->
                if (fileSystem.rename(request.from, request.to)) RpcResponse.Ok
                else RpcResponse.Error(5, "Rename failed")
            is RpcRequest.Delete ->
                if (fileSystem.delete(request.path)) RpcResponse.Ok
                else RpcResponse.Error(2, "No such file: ${request.path}")
        }
    }

    override suspend fun close() {
        session = null
        transport.disconnect()
    }

    /** Sends one frame and waits for the single reply; serialised so replies never cross. */
    private suspend fun exchange(bytes: ByteArray): ByteArray = wire.withLock {
        transport.send(bytes)
        withTimeout(timeoutMs) { transport.incoming.first() }
    }

    private fun text(reply: ByteArray, tag: String, limit: Int = 0): List<String> {
        val s = reply.decodeToString()
        if (!s.startsWith("$tag ")) throw RpcException("Unexpected reply: $s")
        return s.removePrefix("$tag ").split(" ", limit = limit)
    }
}
