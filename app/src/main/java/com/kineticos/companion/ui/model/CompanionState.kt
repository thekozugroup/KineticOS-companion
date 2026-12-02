package com.kineticos.companion.ui.model

import com.kineticos.companion.ble.rpc.InputKey
import com.kineticos.companion.ble.rpc.InputType
import com.kineticos.companion.ble.rpc.RemoteFile
import com.kineticos.companion.ble.rpc.RpcResponse

/** Link to the owner's device, as the UI presents it. */
enum class LinkState { NeverPaired, Disconnected, Connecting, Connected }

/** Values read from the device. Kept after disconnecting and shown as "last known". */
data class DeviceSnapshot(
    val name: String,
    val firmwareVersion: String,
    val protocolVersion: String,
    val batteryPercent: Int,
    val charging: Boolean,
    val storageTotalBytes: Long,
    val storageFreeBytes: Long,
)

/** A known microSD folder, shown by name rather than by path. */
data class FolderSummary(val name: String, val path: String, val count: Int? = null)

object KnownFolders {
    val all = listOf(
        FolderSummary("NFC cards", "/ext/nfc"),
        FolderSummary("RFID cards", "/ext/lfrfid"),
        FolderSummary("Remotes", "/ext/infrared"),
        FolderSummary("Sub-GHz", "/ext/subghz"),
        FolderSummary("iButton", "/ext/ibutton"),
        FolderSummary("USB apps", "/ext/apps"),
        FolderSummary("Bad USB", "/ext/badusb"),
    )
}

data class Transfer(
    val id: Int,
    val fileName: String,
    val progress: Float,
    val status: Status,
) {
    enum class Status { InProgress, Verifying, Verified, Mismatch }
}

data class FilesState(
    val folders: List<FolderSummary> = KnownFolders.all,
    val openFolder: FolderSummary? = null,
    val entries: List<RemoteFile> = emptyList(),
    val transfers: List<Transfer> = emptyList(),
)

data class RemoteState(
    val streaming: Boolean = false,
    val frame: RpcResponse.ScreenFrame? = null,
    val lastEcho: Pair<InputKey, InputType>? = null,
)

data class SettingsState(
    val autoConnect: Boolean = true,
    val keepAwake: Boolean = false,
    val haptics: Boolean = true,
)

/**
 * Debug-build-only controls. Null in release builds and in every screenshot state, so the
 * dashboard renders exactly as designed unless a debuggable build sets it.
 */
data class DebugState(
    /** True: in-memory fake device. False: real BLE transport and protobuf RPC. */
    val useFakeTransport: Boolean = true,
    /** Pairing guidance or error from the real transport, for example the "enter the PIN" prompt. */
    val transportNote: String? = null,
)

data class CompanionState(
    val link: LinkState = LinkState.NeverPaired,
    val device: DeviceSnapshot? = null,
    /** Human label such as "Today 14:32", or "Now" while connected. */
    val lastConnectedLabel: String? = null,
    val rssiDbm: Int? = null,
    val ringing: Boolean = false,
    /** Owner text the device shows on its "If found" poster screen. */
    val posterLines: List<String> = listOf("If found, please contact", "the owner:", "owner@example.com"),
    val files: FilesState = FilesState(),
    val remote: RemoteState = RemoteState(),
    val settings: SettingsState = SettingsState(),
    val appVersion: String = "0.1.0",
    val debug: DebugState? = null,
)

/** Everything a screen can ask for. Defaults are no-ops so previews and tests can pass [None]. */
interface CompanionActions {
    fun connect() {}
    fun disconnect() {}
    fun ring() {}
    fun input(key: InputKey, type: InputType) {}
    fun setStreaming(on: Boolean) {}
    fun openFolder(folder: FolderSummary) {}
    fun closeFolder() {}
    fun rename(file: RemoteFile, newName: String) {}
    fun delete(file: RemoteFile) {}
    fun share(file: RemoteFile) {}
    fun setAutoConnect(on: Boolean) {}
    fun setKeepAwake(on: Boolean) {}
    fun setHaptics(on: Boolean) {}
    fun setUseFakeTransport(on: Boolean) {}

    object None : CompanionActions
}
