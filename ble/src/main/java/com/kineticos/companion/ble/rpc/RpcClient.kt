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

    // Additive requests used by the UI. Placeholders mapped to stock RPC later (see docs/TODO-rpc-hooks.md).
    /** Battery level and charging state (stock: system power_info). */
    data object PowerInfo : RpcRequest
    /** Firmware version string (stock: system device_info key firmware_version). */
    data object FirmwareVersion : RpcRequest
    /** Total and free bytes of a storage root (stock: storage info). */
    data class StorageInfo(val path: String = "/ext") : RpcRequest
    /** Press of a hardware button (stock: gui send_input_event). */
    data class Input(val key: InputKey, val type: InputType = InputType.Short) : RpcRequest
    /** Make the device beep, vibrate and flash (stock: system audiovisual_alert). */
    data object Ring : RpcRequest
    /** One 128x64 monochrome frame (stock: gui start_screen_stream, unsolicited frames). */
    data object ScreenFrame : RpcRequest
    /** Files in a directory with sizes and md5 (stock: storage list with include_md5). */
    data class ListFiles(val path: String) : RpcRequest
    /** Whole file contents (stock: storage read, multi-part). */
    data class ReadFile(val path: String) : RpcRequest
    /** md5 of a file as computed on the device (stock: storage md5sum). */
    data class Md5(val path: String) : RpcRequest
    data class Rename(val from: String, val to: String) : RpcRequest
    data class Delete(val path: String) : RpcRequest
}

/** The five navigation buttons plus Back. */
enum class InputKey { Up, Down, Left, Right, Ok, Back }

enum class InputType { Short, Long }

/** One file in a listing. [md5] is the 32-character lowercase hex digest reported by the device. */
data class RemoteFile(val name: String, val sizeBytes: Long, val md5: String)

sealed interface RpcResponse {
    data object Pong : RpcResponse
    data class DeviceInfo(val fields: Map<String, String>) : RpcResponse
    data class DirectoryListing(val path: String, val entries: List<String>) : RpcResponse
    data class Error(val code: Int, val message: String) : RpcResponse

    data object Ok : RpcResponse
    data class PowerInfo(val batteryPercent: Int, val charging: Boolean) : RpcResponse
    data class FirmwareVersion(val version: String) : RpcResponse
    data class StorageInfo(val path: String, val totalBytes: Long, val freeBytes: Long) : RpcResponse
    /** The device's acknowledgement of an input event, echoing what it received. */
    data class InputEcho(val key: InputKey, val type: InputType) : RpcResponse
    /** Row-major, 1 bit per pixel, MSB first, `width * height / 8` bytes. */
    data class ScreenFrame(val width: Int, val height: Int, val bits: ByteArray) : RpcResponse {
        fun pixel(x: Int, y: Int): Boolean {
            val i = y * width + x
            return (bits[i / 8].toInt() shr (7 - i % 8)) and 1 == 1
        }
        override fun equals(other: Any?) = other is ScreenFrame && other.width == width &&
            other.height == height && other.bits.contentEquals(bits)
        override fun hashCode() = 31 * (31 * width + height) + bits.contentHashCode()
    }
    data class FileListing(val path: String, val files: List<RemoteFile>) : RpcResponse
    data class FileContents(val path: String, val bytes: ByteArray) : RpcResponse {
        override fun equals(other: Any?) = other is FileContents && other.path == path && other.bytes.contentEquals(bytes)
        override fun hashCode() = 31 * path.hashCode() + bytes.contentHashCode()
    }
    data class Md5(val path: String, val hex: String) : RpcResponse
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
