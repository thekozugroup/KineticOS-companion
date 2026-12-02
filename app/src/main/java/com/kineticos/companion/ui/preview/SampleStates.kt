package com.kineticos.companion.ui.preview

import com.kineticos.companion.ble.fake.FakeFileSystem
import com.kineticos.companion.ble.fake.FakeTransport
import com.kineticos.companion.ble.rpc.InputKey
import com.kineticos.companion.ble.rpc.InputType
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.model.DeviceSnapshot
import com.kineticos.companion.ui.model.FilesState
import com.kineticos.companion.ui.model.KnownFolders
import com.kineticos.companion.ui.model.LinkState
import com.kineticos.companion.ui.model.RemoteState
import com.kineticos.companion.ui.model.SettingsState
import com.kineticos.companion.ui.model.Transfer

/** Fixed states for @Preview and Paparazzi. Values match what the fakes return. */
object SampleStates {
    private val fs = FakeFileSystem()

    val device = DeviceSnapshot(
        name = "KineticOS Fake",
        firmwareVersion = "0.1.0-kineticos",
        protocolVersion = "0.1",
        batteryPercent = 82,
        charging = false,
        storageTotalBytes = 31_914_983_424,
        storageFreeBytes = 27_380_416_512,
    )

    private val folders = KnownFolders.all.map { it.copy(count = fs.list(it.path)?.size) }

    val empty = CompanionState(link = LinkState.NeverPaired)

    val connected = CompanionState(
        link = LinkState.Connected,
        device = device,
        lastConnectedLabel = "Now",
        rssiDbm = -62,
        files = FilesState(folders = folders),
    )

    val disconnected = CompanionState(
        link = LinkState.Disconnected,
        device = device,
        lastConnectedLabel = "Today 14:32",
        files = FilesState(folders = folders),
        settings = SettingsState(autoConnect = false, keepAwake = true, haptics = false),
    )

    val filesFolders = connected.copy(
        files = connected.files.copy(
            transfers = listOf(
                Transfer(2, "Garage fob.rfid", 0.64f, Transfer.Status.InProgress),
                Transfer(1, "Office badge.nfc", 1f, Transfer.Status.Verified),
            ),
        ),
    )

    val filesOpenFolder = connected.copy(
        files = connected.files.copy(
            openFolder = folders.first { it.path == "/ext/infrared" },
            entries = fs.list("/ext/infrared").orEmpty(),
            transfers = listOf(
                Transfer(3, "Living room TV.ir", 1f, Transfer.Status.Verifying),
                Transfer(2, "Soundbar.ir", 1f, Transfer.Status.Verified),
            ),
        ),
    )

    val remoteStreaming = connected.copy(
        remote = RemoteState(streaming = true, frame = FakeTransport.previewFrame, lastEcho = InputKey.Down to InputType.Short),
    )
}
