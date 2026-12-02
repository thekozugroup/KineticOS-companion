package com.kineticos.companion.ble.transport.ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.le.ScanResult
import android.companion.AssociationRequest
import android.companion.BluetoothLeDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.os.Handler
import android.os.Looper
import com.kineticos.companion.ble.transport.DeviceDescriptor
import com.kineticos.companion.ble.transport.TransportKind
import java.util.regex.Pattern

/**
 * Device discovery through [CompanionDeviceManager]: the system scans for advertisers whose name
 * starts with "Flipper", shows its own chooser, and grants this app an association with the chosen
 * device (no location or scan permission needed for that). The app launches the returned
 * [IntentSender] and passes the activity result to [deviceFromResult].
 *
 * Bonding (the PIN step) happens later, in [BleRpcTransport.connect].
 */
class CompanionPairing(private val context: Context) {
    private val manager: CompanionDeviceManager
        get() = context.getSystemService(CompanionDeviceManager::class.java)

    fun associate(onChooser: (IntentSender) -> Unit, onFailure: (String) -> Unit) {
        val filter = BluetoothLeDeviceFilter.Builder()
            .setNamePattern(Pattern.compile("^${BleSerialUuids.NAME_PREFIX}.*"))
            .build()
        val request = AssociationRequest.Builder()
            .addDeviceFilter(filter)
            .setSingleDevice(false)
            .build()
        manager.associate(
            request,
            object : CompanionDeviceManager.Callback() {
                @Deprecated("Replaced by onAssociationPending on API 33; still called through its default.")
                override fun onDeviceFound(chooserLauncher: IntentSender) = onChooser(chooserLauncher)
                override fun onFailure(error: CharSequence?) = onFailure(error?.toString() ?: "Association failed")
            },
            Handler(Looper.getMainLooper()),
        )
    }

    /** Reads the chosen device from the chooser's activity result. */
    @Suppress("DEPRECATION")
    fun deviceFromResult(data: Intent?): DeviceDescriptor? {
        val extra = data?.getParcelableExtra<android.os.Parcelable>(CompanionDeviceManager.EXTRA_DEVICE) ?: return null
        val device: BluetoothDevice = when (extra) {
            is ScanResult -> extra.device
            is BluetoothDevice -> extra
            else -> return null
        }
        val name = (extra as? ScanResult)?.scanRecord?.deviceName ?: BleSerialUuids.NAME_PREFIX
        return DeviceDescriptor(name, device.address, TransportKind.BleUart)
    }

    /** MAC addresses this app is associated with (API 26+ `getAssociations`). */
    @Suppress("DEPRECATION")
    fun associatedAddresses(): List<String> = runCatching { manager.associations }.getOrDefault(emptyList())
}
