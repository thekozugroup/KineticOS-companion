package com.kineticos.companion.ble.rpc

import com.kineticos.companion.ble.transport.Transport

/** Result of the session-opening handshake. */
data class HandshakeResult(
    val protocolMajor: Int,
    val protocolMinor: Int,
    val deviceName: String,
)

/** Typed request/response surface. Message types are placeholders until the protobuf schema lands. */
sealed interface RpcRequest {
    data object Ping : RpcRequest
    data object DeviceInfo : RpcRequest
    data class ListDirectory(val path: String) : RpcRequest
}

sealed interface RpcResponse {
    data object Pong : RpcResponse
    data class DeviceInfo(val fields: Map<String, String>) : RpcResponse
    data class DirectoryListing(val path: String, val entries: List<String>) : RpcResponse
    data class Error(val code: Int, val message: String) : RpcResponse
}

class RpcException(message: String) : Exception(message)

/**
 * Protobuf RPC client over a [Transport] (placeholder).
 *
 * The real implementation will length-prefix protobuf messages, correlate command ids and
 * stream multi-part responses. Only the shape is defined here.
 */
interface RpcClient {
    val transport: Transport

    /** Opens an RPC session; must succeed before [call]. */
    suspend fun handshake(): HandshakeResult

    suspend fun call(request: RpcRequest): RpcResponse

    suspend fun close()
}
