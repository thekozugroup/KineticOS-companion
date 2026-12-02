package com.kineticos.companion.ble.transport.ble

import com.kineticos.companion.ble.transport.DeviceDescriptor
import java.util.UUID

/**
 * KineticOS (Flipper 1.5.1) BLE serial service, Companion-Protocol.md section 1.3.
 * Names are from the phone's point of view: the phone subscribes to [TX] and writes to [RX].
 */
object BleSerialUuids {
    val SERVICE: UUID = UUID.fromString("8fe5b3d5-2e7f-4a98-2a48-7acc60fe0000")
    /** Device to phone. Read, Indicate. Firmware name: TX. */
    val TX: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e61fe0000")
    /** Phone to device. Read, Write, Write Without Response. Firmware name: RX. */
    val RX: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e62fe0000")
    /** Flow-control window, big-endian u32. Read, Notify. */
    val FLOW_CONTROL: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e63fe0000")
    /** 1 while an RPC session is active. Writing 0 restarts the serial profile (drops the link). */
    val RPC_STATUS: UUID = UUID.fromString("19ed82ae-ed21-4c9d-4145-228e64fe0000")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    /** Advertised local names start with this (`furi_hal_version.c:96-105`). */
    const val NAME_PREFIX = "Flipper"
    const val REQUESTED_MTU = 512
}

/**
 * Pairing callbacks. The firmware pairs with passkey entry, the device acting as display-only:
 * it shows a random 6-digit PIN on its own screen and the user types that PIN into Android's
 * system pairing dialog (Companion-Protocol.md section 3.1). The phone never shows a code to
 * confirm, so the app's only job is to tell the user where to look.
 */
interface PairingListener {
    /** Bonding started: ask the user to read the PIN on the device and enter it in the system dialog. */
    fun onShowPinPrompt(device: DeviceDescriptor) {}
    fun onBonded(device: DeviceDescriptor) {}
    fun onPairingFailed(device: DeviceDescriptor, reason: String) {}

    object None : PairingListener
}
