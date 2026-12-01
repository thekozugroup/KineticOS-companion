package com.kineticos.companion.ble.fake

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
 * implementation: it answers the fake handshake bytes defined in [FakeWire] only.
 */
class FakeTransport(
    private val connectDelayMs: Long = 150,
    private val deviceName: String = "KineticOS Fake",
) : Transport {
    override val kind = TransportKind.InMemory

    private val _state = MutableStateFlow<TransportState>(TransportState.Disconnected)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    private val inbox = Channel<ByteArray>(Channel.UNLIMITED)
    override val incoming: Flow<ByteArray> = inbox.receiveAsFlow()

    /** Every frame the client sent, for assertions. */
    val sent = mutableListOf<ByteArray>()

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
        }
    }

    override suspend fun disconnect() {
        _state.value = TransportState.Disconnected
    }

    companion object {
        val previewDevice = DeviceDescriptor("KineticOS Fake", "00:00:00:00:00:00", TransportKind.InMemory)
    }
}

/** Throwaway text framing used only by the fakes. The real wire format is protobuf. */
internal object FakeWire {
    const val PROTOCOL_MAJOR = 0
    const val PROTOCOL_MINOR = 1
    val HELLO = "HELLO".encodeToByteArray()
    val PING = "PING".encodeToByteArray()
    val PONG = "PONG".encodeToByteArray()

    fun welcome(name: String) = "WELCOME $PROTOCOL_MAJOR.$PROTOCOL_MINOR $name".encodeToByteArray()

    fun parseWelcome(bytes: ByteArray): Triple<Int, Int, String>? {
        val parts = bytes.decodeToString().split(" ", limit = 3)
        if (parts.size != 3 || parts[0] != "WELCOME") return null
        val version = parts[1].split(".").mapNotNull { it.toIntOrNull() }
        if (version.size != 2) return null
        return Triple(version[0], version[1], parts[2])
    }
}
