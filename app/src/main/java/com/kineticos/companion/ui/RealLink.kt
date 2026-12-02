package com.kineticos.companion.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import com.kineticos.companion.ble.rpc.FlipperRpcClient
import com.kineticos.companion.ble.transport.DeviceDescriptor
import com.kineticos.companion.ble.transport.TransportKind
import com.kineticos.companion.ble.transport.ble.BleRpcTransport
import com.kineticos.companion.ble.transport.ble.CompanionPairing
import com.kineticos.companion.ble.transport.ble.PairingListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

/**
 * Wiring for the real BLE transport (debug toggle "use fake transport" off).
 *
 * Device choice: the last associated device is remembered; otherwise the Companion Device Manager
 * chooser runs. The activity owns the launchers, so it sets [launchChooser] and
 * [requestConnectPermission] and reports results back through [onChooserResult] and
 * [onPermissionResult].
 */
class RealLink(private val context: Context) : PairingListener {
    private val pairing = CompanionPairing(context)
    private val prefs = context.getSharedPreferences("real_link", Context.MODE_PRIVATE)

    private val _note = MutableStateFlow<String?>(null)
    /** Pairing guidance and errors for the debug row. */
    val note: StateFlow<String?> = _note.asStateFlow()

    var launchChooser: ((IntentSender) -> Unit)? = null
    var requestConnectPermission: ((Array<String>) -> Unit)? = null

    private var pendingDevice: CompletableDeferred<DeviceDescriptor?>? = null
    private var pendingPermission: CompletableDeferred<Boolean>? = null

    fun controller(scope: CoroutineScope, appVersion: String): DeviceController {
        val transport = BleRpcTransport(context.applicationContext, pairingListener = this)
        val client = FlipperRpcClient(transport, scope)
        return DeviceController(scope, transport, client, appVersion, deviceProvider = ::resolveDevice)
    }

    suspend fun resolveDevice(): DeviceDescriptor? {
        if (!ensurePermission()) {
            _note.value = "Bluetooth permission is needed to connect."
            return null
        }
        stored()?.let { return it }
        val result = CompletableDeferred<DeviceDescriptor?>()
        pendingDevice = result
        withContext(Dispatchers.Main) {
            pairing.associate(
                onChooser = { sender -> launchChooser?.invoke(sender) ?: result.complete(null) },
                onFailure = { reason ->
                    _note.value = reason
                    result.complete(null)
                },
            )
        }
        return result.await()?.also(::store)
    }

    fun onChooserResult(data: Intent?) {
        pendingDevice?.complete(pairing.deviceFromResult(data))
        pendingDevice = null
    }

    fun onPermissionResult(granted: Boolean) {
        pendingPermission?.complete(granted)
        pendingPermission = null
    }

    private suspend fun ensurePermission(): Boolean {
        if (Build.VERSION.SDK_INT < 31) return true
        val perm = Manifest.permission.BLUETOOTH_CONNECT
        if (context.checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED) return true
        val ask = requestConnectPermission ?: return false
        val result = CompletableDeferred<Boolean>()
        pendingPermission = result
        withContext(Dispatchers.Main) { ask(arrayOf(perm)) }
        return result.await()
    }

    private fun stored(): DeviceDescriptor? {
        val address = prefs.getString(KEY_ADDRESS, null) ?: return null
        return DeviceDescriptor(prefs.getString(KEY_NAME, null) ?: "KineticOS", address, TransportKind.BleUart)
    }

    private fun store(d: DeviceDescriptor) {
        prefs.edit().putString(KEY_ADDRESS, d.address).putString(KEY_NAME, d.name).apply()
    }

    override fun onShowPinPrompt(device: DeviceDescriptor) {
        _note.value = "Pairing: enter the 6-digit PIN shown on ${device.name} into the Android pairing dialog."
    }

    override fun onBonded(device: DeviceDescriptor) {
        _note.value = null
    }

    override fun onPairingFailed(device: DeviceDescriptor, reason: String) {
        _note.value = reason
    }

    private companion object {
        const val KEY_ADDRESS = "address"
        const val KEY_NAME = "name"
    }
}
