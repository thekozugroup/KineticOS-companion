package com.kineticos.companion.ble.fake

import com.kineticos.companion.ble.rpc.InputKey
import com.kineticos.companion.ble.rpc.InputType
import com.kineticos.companion.ble.rpc.RpcResponse
import com.kineticos.companion.ble.transport.DeviceDescriptor
import com.kineticos.companion.ble.transport.Transport
import com.kineticos.companion.ble.transport.TransportKind
import com.kineticos.companion.ble.transport.TransportState
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * In-memory loopback "device" for Compose previews and unit tests. Not a protocol
 * implementation: it answers the fake text commands defined in [FakeWire] only.
 *
 * Besides the handshake it returns canned battery, firmware version and storage values,
 * acknowledges RING, serves one scripted screen frame, and echoes every INPUT event back.
 */
class FakeTransport(
    private val connectDelayMs: Long = 150,
    private val deviceName: String = "KineticOS Fake",
    private val batteryPercent: Int = 82,
    private val charging: Boolean = false,
    private val firmwareVersion: String = "0.1.0-kineticos",
    private val storageTotalBytes: Long = 31_914_983_424,
    private val storageFreeBytes: Long = 27_380_416_512,
) : Transport {
    override val kind = TransportKind.InMemory

    private val _state = MutableStateFlow<TransportState>(TransportState.Disconnected)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    private val inbox = Channel<ByteArray>(Channel.UNLIMITED)
    override val incoming: Flow<ByteArray> = inbox.receiveAsFlow()

    /** Every frame the client sent, for assertions. */
    val sent = mutableListOf<ByteArray>()

    /** Input events the fake device received, in order. */
    val inputLog = mutableListOf<Pair<InputKey, InputType>>()

    /** Number of RING commands received. */
    var ringCount = 0
        private set

    override suspend fun connect(device: DeviceDescriptor) {
        _state.value = TransportState.Connecting
        delay(connectDelayMs)
        _state.value = TransportState.Connected
    }

    override suspend fun send(bytes: ByteArray) {
        check(_state.value == TransportState.Connected) { "Not connected" }
        sent += bytes
        when {
            bytes.contentEquals(FakeWire.HELLO) -> inbox.send(FakeWire.welcome(deviceName))
            bytes.contentEquals(FakeWire.PING) -> inbox.send(FakeWire.PONG)
            bytes.contentEquals(FakeWire.POWER) ->
                inbox.send("POWER $batteryPercent ${if (charging) 1 else 0}".encodeToByteArray())
            bytes.contentEquals(FakeWire.VERSION) -> inbox.send("VERSION $firmwareVersion".encodeToByteArray())
            bytes.contentEquals(FakeWire.RING) -> {
                ringCount++
                inbox.send(FakeWire.OK)
            }
            bytes.contentEquals(FakeWire.SCREEN) -> inbox.send(FakeWire.FRAME_PREFIX + FakeWire.scriptedFrame())
            else -> {
                val text = bytes.decodeToString()
                when {
                    text.startsWith("STORAGE ") -> {
                        val path = text.removePrefix("STORAGE ")
                        inbox.send("STORAGE $path $storageTotalBytes $storageFreeBytes".encodeToByteArray())
                    }
                    text.startsWith("INPUT ") -> {
                        val parsed = FakeWire.parseInput(text.removePrefix("INPUT "))
                        if (parsed != null) {
                            inputLog += parsed
                            inbox.send("ECHO ${parsed.first.name} ${parsed.second.name}".encodeToByteArray())
                        }
                    }
                }
            }
        }
    }

    override suspend fun disconnect() {
        _state.value = TransportState.Disconnected
    }

    companion object {
        val previewDevice = DeviceDescriptor("KineticOS Fake", "00:00:00:00:00:00", TransportKind.InMemory)

        /** The scripted frame the fake streams, for Compose previews and screenshot tests. */
        val previewFrame: RpcResponse.ScreenFrame
            get() = RpcResponse.ScreenFrame(FakeWire.SCREEN_WIDTH, FakeWire.SCREEN_HEIGHT, FakeWire.scriptedFrame())
    }
}

/** Throwaway text framing used only by the fakes. The real wire format is protobuf. */
internal object FakeWire {
    const val PROTOCOL_MAJOR = 0
    const val PROTOCOL_MINOR = 1
    val HELLO = "HELLO".encodeToByteArray()
    val PING = "PING".encodeToByteArray()
    val PONG = "PONG".encodeToByteArray()
    val OK = "OK".encodeToByteArray()
    val POWER = "POWER".encodeToByteArray()
    val VERSION = "VERSION".encodeToByteArray()
    val RING = "RING".encodeToByteArray()
    val SCREEN = "SCREEN".encodeToByteArray()
    val FRAME_PREFIX = "FRAME ".encodeToByteArray()
    const val SCREEN_WIDTH = 128
    const val SCREEN_HEIGHT = 64

    fun input(key: InputKey, type: InputType) = "INPUT ${key.name} ${type.name}".encodeToByteArray()

    fun parseInput(text: String): Pair<InputKey, InputType>? {
        val parts = text.split(" ")
        if (parts.size != 2) return null
        val key = InputKey.entries.firstOrNull { it.name == parts[0] } ?: return null
        val type = InputType.entries.firstOrNull { it.name == parts[1] } ?: return null
        return key to type
    }

    /**
     * A deterministic menu-like frame: a status bar, three list rows with the middle one
     * highlighted, and a scroll bar. Stands in for a real streamed frame in previews.
     */
    fun scriptedFrame(): ByteArray {
        val w = SCREEN_WIDTH
        val h = SCREEN_HEIGHT
        val bits = ByteArray(w * h / 8)
        fun set(x: Int, y: Int) {
            val i = y * w + x
            bits[i / 8] = (bits[i / 8].toInt() or (1 shl (7 - i % 8))).toByte()
        }
        fun rect(x0: Int, y0: Int, x1: Int, y1: Int) {
            for (y in y0..y1) for (x in x0..x1) set(x, y)
        }
        // Status bar: battery outline at the right, a separator line.
        rect(108, 1, 123, 1); rect(108, 7, 123, 7); rect(108, 1, 108, 7); rect(123, 1, 123, 7)
        rect(124, 3, 125, 5); rect(110, 3, 119, 5)
        rect(2, 2, 30, 6)
        rect(0, 10, 127, 10)
        // Rows: text bars of varying length; row 2 inverted to show the selection.
        rect(6, 16, 70, 21)
        rect(2, 27, 119, 39)
        for (y in 30..36) for (x in 6..86) {
            val i = y * w + x
            bits[i / 8] = (bits[i / 8].toInt() and (1 shl (7 - i % 8)).inv()).toByte()
        }
        rect(6, 45, 58, 50)
        // Scroll bar.
        rect(124, 14, 124, 62); rect(123, 26, 125, 40)
        return bits
    }

    fun welcome(name: String) = "WELCOME $PROTOCOL_MAJOR.$PROTOCOL_MINOR $name".encodeToByteArray()

    fun parseWelcome(bytes: ByteArray): Triple<Int, Int, String>? {
        val parts = bytes.decodeToString().split(" ", limit = 3)
        if (parts.size != 3 || parts[0] != "WELCOME") return null
        val version = parts[1].split(".").mapNotNull { it.toIntOrNull() }
        if (version.size != 2) return null
        return Triple(version[0], version[1], parts[2])
    }
}
