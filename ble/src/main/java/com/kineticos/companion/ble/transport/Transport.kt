package com.kineticos.companion.ble.transport

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/** Connection lifecycle shared by every byte transport. */
sealed interface TransportState {
    data object Disconnected : TransportState
    data object Connecting : TransportState
    data object Connected : TransportState
    data class Failed(val reason: String) : TransportState
}

/** A discovered device that a transport can connect to. */
data class DeviceDescriptor(
    val name: String,
    val address: String,
    val kind: TransportKind,
)

enum class TransportKind { BluetoothClassicSpp, BleUart, InMemory }

/**
 * Raw, framed-agnostic byte pipe to a KineticOS device.
 *
 * Placeholder interface: the real SPP and BLE UART implementations, MTU handling and
 * flow control arrive with the wire protocol work.
 */
interface Transport {
    val kind: TransportKind
    val state: StateFlow<TransportState>

    /** Bytes received from the device, in arrival order. */
    val incoming: Flow<ByteArray>

    suspend fun connect(device: DeviceDescriptor)
    suspend fun send(bytes: ByteArray)
    suspend fun disconnect()
}

/** Bluetooth Classic RFCOMM serial port profile transport (placeholder). */
interface BluetoothSppTransport : Transport {
    /** Standard SPP service UUID; may be overridden once the firmware advertises its own. */
    val serviceUuid: String get() = SPP_UUID

    companion object {
        const val SPP_UUID = "00001101-0000-1000-8000-00805F9B34FB"
    }
}

/** BLE GATT UART-style transport with separate RX/TX characteristics (placeholder). */
interface BleUartTransport : Transport {
    val serviceUuid: String
    val rxCharacteristicUuid: String
    val txCharacteristicUuid: String

    /** Negotiated ATT MTU, or null before negotiation. */
    val mtu: Int?
}
