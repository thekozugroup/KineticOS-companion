package com.kineticos.companion.ui

import com.kineticos.companion.ble.fake.FakeRpcClient
import com.kineticos.companion.ble.fake.FakeTransport
import com.kineticos.companion.ble.rpc.InputKey
import com.kineticos.companion.ble.rpc.InputType
import com.kineticos.companion.ble.rpc.RemoteFile
import com.kineticos.companion.ble.rpc.RpcClient
import com.kineticos.companion.ble.rpc.RpcRequest
import com.kineticos.companion.ble.rpc.RpcResponse
import com.kineticos.companion.ble.transport.DeviceDescriptor
import com.kineticos.companion.ble.transport.Transport
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.DeviceSnapshot
import com.kineticos.companion.ui.model.FolderSummary
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.model.Transfer
import com.kineticos.companion.ui.model.formatLastConnected
import com.kineticos.companion.ui.model.md5Hex
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.ZonedDateTime

/**
 * Owns the device session and turns RPC replies into [CompanionState].
 *
 * Defaults to [FakeTransport]/[FakeRpcClient]. Debug builds can switch to the real BLE transport
 * and protobuf client (see [RealLink]). Remaining fake-only behaviour is listed in docs/TODO-rpc-hooks.md.
 */
class DeviceController(
    private val scope: CoroutineScope,
    private val transport: Transport = FakeTransport(),
    private val client: RpcClient = FakeRpcClient(transport),
    appVersion: String = "0.1.0",
    private val now: () -> ZonedDateTime = { ZonedDateTime.now() },
    /** The device to connect to; null aborts the attempt (no permission, chooser cancelled). */
    private val deviceProvider: suspend () -> DeviceDescriptor? = { FakeTransport.previewDevice },
) : CompanionActions {
    private val _state = MutableStateFlow(CompanionState(appVersion = appVersion))
    val state: StateFlow<CompanionState> = _state.asStateFlow()

    private var lastConnected: ZonedDateTime? = null
    private var ringJob: Job? = null
    private var nextTransferId = 1

    override fun connect() {
        val link = _state.value.link
        if (link == LinkState.Connecting || link == LinkState.Connected) return
        _state.update { it.copy(link = LinkState.Connecting) }
        scope.launch {
            try {
                val target = deviceProvider() ?: throw IllegalStateException("No device chosen")
                transport.connect(target)
                val hello = client.handshake()
                val power = client.call(RpcRequest.PowerInfo) as RpcResponse.PowerInfo
                val firmware = client.call(RpcRequest.FirmwareVersion) as RpcResponse.FirmwareVersion
                val storage = client.call(RpcRequest.StorageInfo("/ext")) as RpcResponse.StorageInfo
                val folders = _state.value.files.folders.map { f ->
                    val listing = client.call(RpcRequest.ListFiles(f.path)) as? RpcResponse.FileListing
                    f.copy(count = listing?.files?.size)
                }
                lastConnected = now()
                _state.update {
                    it.copy(
                        link = LinkState.Connected,
                        device = DeviceSnapshot(
                            name = hello.deviceName,
                            firmwareVersion = firmware.version,
                            protocolVersion = "${hello.protocolMajor}.${hello.protocolMinor}",
                            batteryPercent = power.batteryPercent,
                            charging = power.charging,
                            storageTotalBytes = storage.totalBytes,
                            storageFreeBytes = storage.freeBytes,
                        ),
                        lastConnectedLabel = "Now",
                        rssiDbm = FAKE_RSSI_DBM, // TODO(rpc): BluetoothGatt.readRemoteRssi
                        files = it.files.copy(folders = folders),
                    )
                }
            } catch (e: Exception) {
                transport.disconnect()
                _state.update { it.copy(link = if (it.device == null) LinkState.NeverPaired else LinkState.Disconnected) }
            }
        }
    }

    override fun disconnect() {
        scope.launch {
            client.close()
            _state.update {
                it.copy(
                    link = LinkState.Disconnected,
                    rssiDbm = null,
                    ringing = false,
                    lastConnectedLabel = lastConnected?.let { at -> formatLastConnected(at, now()) },
                    remote = it.remote.copy(streaming = false, frame = null),
                )
            }
        }
    }

    override fun ring() {
        if (_state.value.link != LinkState.Connected) return
        ringJob?.cancel()
        ringJob = scope.launch {
            client.call(RpcRequest.Ring)
            _state.update { it.copy(ringing = true) }
            delay(RING_SECONDS * 1000L)
            _state.update { it.copy(ringing = false) }
        }
    }

    override fun input(key: InputKey, type: InputType) {
        if (_state.value.link != LinkState.Connected) return
        scope.launch {
            val echo = client.call(RpcRequest.Input(key, type)) as? RpcResponse.InputEcho ?: return@launch
            _state.update { it.copy(remote = it.remote.copy(lastEcho = echo.key to echo.type)) }
            if (_state.value.remote.streaming) refreshFrame()
        }
    }

    override fun setStreaming(on: Boolean) {
        _state.update { it.copy(remote = it.remote.copy(streaming = on, frame = if (on) it.remote.frame else null)) }
        if (on) scope.launch { refreshFrame() }
    }

    private suspend fun refreshFrame() {
        // TODO(rpc): subscribe to unsolicited gui screen_frame messages instead of polling.
        val frame = client.call(RpcRequest.ScreenFrame) as? RpcResponse.ScreenFrame ?: return
        _state.update { it.copy(remote = it.remote.copy(frame = frame)) }
    }

    override fun openFolder(folder: FolderSummary) {
        _state.update { it.copy(files = it.files.copy(openFolder = folder, entries = emptyList())) }
        scope.launch { reloadEntries(folder) }
    }

    override fun closeFolder() {
        _state.update { it.copy(files = it.files.copy(openFolder = null, entries = emptyList())) }
    }

    private suspend fun reloadEntries(folder: FolderSummary) {
        val listing = client.call(RpcRequest.ListFiles(folder.path)) as? RpcResponse.FileListing ?: return
        _state.update { s ->
            s.copy(
                files = s.files.copy(
                    entries = if (s.files.openFolder?.path == folder.path) listing.files else s.files.entries,
                    folders = s.files.folders.map { if (it.path == folder.path) it.copy(count = listing.files.size) else it },
                ),
            )
        }
    }

    override fun rename(file: RemoteFile, newName: String) {
        val folder = _state.value.files.openFolder ?: return
        scope.launch {
            client.call(RpcRequest.Rename("${folder.path}/${file.name}", "${folder.path}/$newName"))
            reloadEntries(folder)
        }
    }

    override fun delete(file: RemoteFile) {
        val folder = _state.value.files.openFolder ?: return
        scope.launch {
            client.call(RpcRequest.Delete("${folder.path}/${file.name}"))
            reloadEntries(folder)
        }
    }

    /**
     * Copies the file to the phone and checks it against the device's own md5sum.
     * TODO(rpc): hand the verified bytes to the Android share sheet via a FileProvider.
     */
    override fun share(file: RemoteFile) {
        val folder = _state.value.files.openFolder ?: return
        val path = "${folder.path}/${file.name}"
        val id = nextTransferId++
        updateTransfer(Transfer(id, file.name, 0f, Transfer.Status.InProgress))
        scope.launch {
            val contents = client.call(RpcRequest.ReadFile(path)) as? RpcResponse.FileContents
            if (contents == null) {
                updateTransfer(Transfer(id, file.name, 1f, Transfer.Status.Mismatch)); return@launch
            }
            for (step in 1..4) {
                delay(150) // Fake chunk pacing; the real read is multi-part.
                updateTransfer(Transfer(id, file.name, step / 4f, Transfer.Status.InProgress))
            }
            updateTransfer(Transfer(id, file.name, 1f, Transfer.Status.Verifying))
            val device = client.call(RpcRequest.Md5(path)) as? RpcResponse.Md5
            val ok = device != null && device.hex.equals(md5Hex(contents.bytes), ignoreCase = true)
            updateTransfer(Transfer(id, file.name, 1f, if (ok) Transfer.Status.Verified else Transfer.Status.Mismatch))
        }
    }

    private fun updateTransfer(t: Transfer) = _state.update { s ->
        val others = s.files.transfers.filter { it.id != t.id }
        s.copy(files = s.files.copy(transfers = (listOf(t) + others).take(MAX_TRANSFERS_SHOWN)))
    }

    // TODO(settings): persist with DataStore; only kept in memory today.
    override fun setAutoConnect(on: Boolean) = _state.update { it.copy(settings = it.settings.copy(autoConnect = on)) }
    override fun setKeepAwake(on: Boolean) = _state.update { it.copy(settings = it.settings.copy(keepAwake = on)) }
    override fun setHaptics(on: Boolean) = _state.update { it.copy(settings = it.settings.copy(haptics = on)) }

    companion object {
        const val FAKE_RSSI_DBM = -62
        const val RING_SECONDS = 4
        const val MAX_TRANSFERS_SHOWN = 4
    }
}
