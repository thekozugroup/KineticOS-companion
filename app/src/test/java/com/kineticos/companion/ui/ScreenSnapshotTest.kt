package com.kineticos.companion.ui

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.Density
import com.kineticos.companion.ui.model.CompanionActions
import com.kineticos.companion.ui.model.CompanionState
import com.kineticos.companion.ui.preview.SampleStates
import com.kineticos.companion.ui.theme.KineticTheme
import org.junit.Rule
import org.junit.Test

/**
 * JVM screenshots of every screen inside the real bottom-bar shell, at 360x800 dp, xxhdpi.
 * Record: ./gradlew :app:recordPaparazziDebug   Verify: ./gradlew :app:verifyPaparazziDebug
 * Copy references to docs/screens/: ./gradlew :app:exportScreens
 */
class ScreenSnapshotTest {
    @get:Rule
    val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.PIXEL_5.copy(
            screenWidth = 1080,
            screenHeight = 2400,
            xdpi = 480,
            ydpi = 480,
            density = Density.XXHIGH,
        ),
        theme = "android:Theme.Material.NoActionBar",
        // Store full 1080x2400 renders instead of Paparazzi's default 1000 px thumbnails.
        useDeviceResolution = true,
    )

    private fun shot(destination: Destination, state: CompanionState, reduceTransparency: Boolean = false) =
        paparazzi.snapshot {
            KineticTheme { CompanionScaffold(destination, {}, state, CompanionActions.None, reduceTransparency) }
        }

    @Test fun dashboard_connected() = shot(Destination.Dashboard, SampleStates.connected)
    @Test fun dashboard_reduce_transparency() = shot(Destination.Dashboard, SampleStates.connected, reduceTransparency = true)
    @Test fun dashboard_disconnected() = shot(Destination.Dashboard, SampleStates.disconnected)
    @Test fun dashboard_empty() = shot(Destination.Dashboard, SampleStates.empty)

    @Test fun files_folders() = shot(Destination.Files, SampleStates.filesFolders)
    @Test fun files_open_folder() = shot(Destination.Files, SampleStates.filesOpenFolder)
    @Test fun files_disconnected() = shot(Destination.Files, SampleStates.disconnected)

    @Test fun remote_streaming() = shot(Destination.Remote, SampleStates.remoteStreaming)
    @Test fun remote_disconnected() = shot(Destination.Remote, SampleStates.disconnected)

    @Test fun finder_in_range() = shot(Destination.Finder, SampleStates.connected)
    @Test fun finder_out_of_range() = shot(Destination.Finder, SampleStates.disconnected)

    @Test fun settings_connected() = shot(Destination.Settings, SampleStates.connected)
    @Test fun settings_disconnected() = shot(Destination.Settings, SampleStates.disconnected)
}
