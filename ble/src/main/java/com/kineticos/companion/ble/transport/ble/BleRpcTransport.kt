package com.kineticos.companion.ble.transport.ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import com.kineticos.companion.ble.transport.BleUartTransport
import com.kineticos.companion.ble.transport.DeviceDescriptor
import com.kineticos.companion.ble.transport.FlowControlWindow
import com.kineticos.companion.ble.transport.FlowControlledWriter
import com.kineticos.companion.ble.transport.TransportKind
import com.kineticos.companion.ble.transport.TransportState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

/**
 * BLE GATT transport to the KineticOS serial service.
 *
 * Connect sequence: bond (passkey shown on the device, typed into Android's dialog; see
 * [PairingListener.onShowPinPrompt]) -> GATT connect -> MTU 512 request (the firmware stack caps
 * at 414) -> service discovery -> TX indications on -> read and subscribe to the flow-control
 * window. The firmware opens the RPC session itself once pairing completes, so nothing else is
 * sent here; the RPC layer ([com.kineticos.companion.ble.rpc.FlipperRpcClient]) owns the session.
 *
 * Writes go to RX, split to fit both the ATT payload (MTU - 3) and the flow-control window.
 * GATT operations are strictly one at a time, as Android requires.
 *
 * The caller must hold BLUETOOTH_CONNECT (API 31+) before [connect].
 */
@SuppressLint("MissingPermission")
class BleRpcTransport(
    private val context: Context,
    private val pairingListener: PairingListener = PairingListener.None,
    private val bondTimeoutMs: Long = 60_000,
    private val opTimeoutMs: Long = 10_000,
) : BleUartTransport {
    override val kind = TransportKind.BleUart
    override val serviceUuid = BleSerialUuids.SERVICE.toString()
    override val rxCharacteristicUuid = BleSerialUuids.RX.toString()
    override val txCharacteristicUuid = BleSerialUuids.TX.toString()

    private val _state = MutableStateFlow<TransportState>(TransportState.Disconnected)
    override val state: StateFlow<TransportState> = _state.asStateFlow()

    /** One channel for the transport's lifetime so a client's collector survives reconnects. */
    private val inbox = Channel<ByteArray>(Channel.UNLIMITED)
    override val incoming: Flow<ByteArray> = inbox.receiveAsFlow()

    @Volatile override var mtu: Int? = null
        private set

    private val window = FlowControlWindow()
    private val writer = FlowControlledWriter(window, maxWrite = { (mtu ?: 23) - 3 }, writeChunk = ::writeRx)

    private var gatt: BluetoothGatt? = null
    private var rx: BluetoothGattCharacteristic? = null
    private val opLock = Mutex()
    @Volatile private var pendingOp: CompletableDeferred<Any?>? = null
    private var connected = CompletableDeferred<Unit>()

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                connected.complete(Unit)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val reason = "GATT disconnected (status $status)"
                connected.completeExceptionally(IllegalStateException(reason))
                pendingOp?.completeExceptionally(IllegalStateException(reason))
                if (_state.value != TransportState.Disconnected) _state.value = TransportState.Failed(reason)
                g.close()
                gatt = null
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = newMtu
            pendingOp?.complete(newMtu)
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) = completeOp(status, Unit)

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = completeOp(status, Unit)

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = completeOp(status, Unit)

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) =
            completeOp(status, value)

        @Deprecated("API < 33 path")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            if (Build.VERSION.SDK_INT < 33) completeOp(status, c.value ?: ByteArray(0))
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) =
            onChanged(c, value)

        @Deprecated("API < 33 path")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT < 33) onChanged(c, c.value ?: ByteArray(0))
        }
    }

    private fun completeOp(status: Int, value: Any?) {
        val op = pendingOp ?: return
        if (status == BluetoothGatt.GATT_SUCCESS) op.complete(value)
        else op.completeExceptionally(IllegalStateException("GATT operation failed (status $status)"))
    }

    private fun onChanged(c: BluetoothGattCharacteristic, value: ByteArray) {
        when (c.uuid) {
            BleSerialUuids.TX -> inbox.trySend(value.copyOf())
            BleSerialUuids.FLOW_CONTROL -> if (value.size >= 4) window.onWindowValue(value)
        }
    }

    /** Runs one GATT operation and waits for its callback. [start] returns false if Android refused it. */
    private suspend fun <T> gattOp(name: String, start: (BluetoothGatt) -> Boolean): T = opLock.withLock {
        val g = gatt ?: throw IllegalStateException("Not connected")
        val d = CompletableDeferred<Any?>()
        pendingOp = d
        try {
            if (!start(g)) throw IllegalStateException("$name was not started")
            @Suppress("UNCHECKED_CAST")
            withTimeout(opTimeoutMs) { d.await() } as T
        } finally {
            pendingOp = null
        }
    }

    override suspend fun connect(device: DeviceDescriptor) {
        if (_state.value == TransportState.Connected || _state.value == TransportState.Connecting) return
        _state.value = TransportState.Connecting
        while (inbox.tryReceive().isSuccess) Unit // drop bytes left from a previous link
        connected = CompletableDeferred()
        window.setWindow(0)
        mtu = null
        try {
            val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
                ?: throw IllegalStateException("Bluetooth unavailable")
            val remote = adapter.getRemoteDevice(device.address)
            ensureBond(remote, device)

            gatt = remote.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
                ?: throw IllegalStateException("connectGatt returned null")
            withTimeout(opTimeoutMs * 3) { connected.await() }

            gattOp<Int>("requestMtu") { it.requestMtu(BleSerialUuids.REQUESTED_MTU) }
            gattOp<Unit>("discoverServices") { it.discoverServices() }

            val service = gatt?.getService(BleSerialUuids.SERVICE) ?: throw IllegalStateException("Serial service not found")
            val tx = service.getCharacteristic(BleSerialUuids.TX) ?: throw IllegalStateException("TX characteristic missing")
            val flow = service.getCharacteristic(BleSerialUuids.FLOW_CONTROL) ?: throw IllegalStateException("Flow-control characteristic missing")
            rx = service.getCharacteristic(BleSerialUuids.RX) ?: throw IllegalStateException("RX characteristic missing")

            subscribe(tx, BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)
            val initial = gattOp<ByteArray>("readFlowControl") { it.readCharacteristic(flow) }
            if (initial.size >= 4) window.onWindowValue(initial)
            subscribe(flow, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)

            _state.value = TransportState.Connected
        } catch (e: Exception) {
            _state.value = TransportState.Failed(e.message ?: e.javaClass.simpleName)
            closeGatt()
            throw e
        }
    }

    /** Bonds if needed. The PIN is shown on the device; Android's own dialog takes it. */
    private suspend fun ensureBond(remote: BluetoothDevice, device: DeviceDescriptor) {
        if (remote.bondState == BluetoothDevice.BOND_BONDED) return
        val result = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                @Suppress("DEPRECATION")
                val d = intent.getParcelableExtra<BluetoothDevice>(BluetoothDevice.EXTRA_DEVICE) ?: return
                if (d.address != remote.address) return
                when (intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
                    BluetoothDevice.BOND_BONDING -> pairingListener.onShowPinPrompt(device)
                    BluetoothDevice.BOND_BONDED -> result.complete(true)
                    BluetoothDevice.BOND_NONE -> result.complete(false)
                }
            }
        }
        val filter = IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        else context.registerReceiver(receiver, filter)
        try {
            if (remote.bondState == BluetoothDevice.BOND_BONDING) pairingListener.onShowPinPrompt(device)
            else if (!remote.createBond()) throw IllegalStateException("createBond refused")
            val ok = withTimeout(bondTimeoutMs) { result.await() }
            if (!ok) {
                pairingListener.onPairingFailed(device, "Pairing was cancelled or the PIN was wrong")
                throw IllegalStateException("Pairing failed")
            }
            pairingListener.onBonded(device)
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun subscribe(c: BluetoothGattCharacteristic, value: ByteArray) {
        val g = gatt ?: throw IllegalStateException("Not connected")
        if (!g.setCharacteristicNotification(c, true)) throw IllegalStateException("setCharacteristicNotification failed for ${c.uuid}")
        val cccd = c.getDescriptor(BleSerialUuids.CCCD) ?: throw IllegalStateException("CCCD missing on ${c.uuid}")
        gattOp<Unit>("writeDescriptor ${c.uuid}") {
            if (Build.VERSION.SDK_INT >= 33) {
                it.writeDescriptor(cccd, value) == BluetoothGatt.GATT_SUCCESS
            } else {
                cccd.value = value
                it.writeDescriptor(cccd)
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun writeRx(chunk: ByteArray) {
        val c = rx ?: throw IllegalStateException("Not connected")
        gattOp<Unit>("writeRx") {
            if (Build.VERSION.SDK_INT >= 33) {
                it.writeCharacteristic(c, chunk, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothGatt.GATT_SUCCESS
            } else {
                c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                c.value = chunk
                it.writeCharacteristic(c)
            }
        }
    }

    /** Sends raw bytes (already framed by the RPC layer), gated by the flow-control window. */
    override suspend fun send(bytes: ByteArray) {
        check(_state.value == TransportState.Connected) { "Not connected" }
        writer.write(bytes)
    }

    override suspend fun disconnect() {
        _state.value = TransportState.Disconnected
        closeGatt()
    }

    private fun closeGatt() {
        gatt?.let {
            it.disconnect()
            it.close()
        }
        gatt = null
        rx = null
    }
}
