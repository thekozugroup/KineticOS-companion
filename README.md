# KineticOS Companion (Android)

Android companion app for KineticOS devices. Kotlin + Jetpack Compose, Material 3, dark-first.

Status: UI on fakes. All five screens (Dashboard, Files, Remote, Finder, Settings) are built and covered by
JVM screenshot tests; the real Bluetooth transport and protobuf wire protocol come later. Everything
device-facing currently runs against an in-memory fake. The list of fake-backed calls that must move to real
RPC is in [docs/TODO-rpc-hooks.md](docs/TODO-rpc-hooks.md).

## Layout

| Module | Contents |
| --- | --- |
| `app` | Single-activity Compose shell (`com.kineticos.companion`), bottom nav: Dashboard, Files, Remote, Finder, Settings. `DeviceController` drives every screen from the fake transport; screens are stateless (`CompanionState` in, `CompanionActions` out). Paparazzi screenshot tests live in `app/src/test`. |
| `ble` | Android library. `Transport`, `BluetoothSppTransport`, `BleUartTransport` and `RpcClient` placeholder interfaces, plus `FakeTransport` / `FakeRpcClient` / `FakeFileSystem` for previews and unit tests (canned battery, firmware version and storage replies, input echo, ring, one scripted screen frame, md5-checked files). |

Versions are in `gradle/libs.versions.toml` (AGP 9.4.1 with built-in Kotlin, Kotlin 2.4.21, Gradle 9.7.1,
Compose BOM 2026.09.00). minSdk 26, targetSdk 35, compileSdk 37. Debug signing only (AGP default debug key).

## Build

Builds headless; Android Studio is not required.

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@21/libexec/openjdk.jdk/Contents/Home  # JDK 21+ (Paparazzi's Gradle plugin needs 21)
export GRADLE_USER_HOME="$PWD/.gradle"   # keep the Gradle distribution and caches inside the project
./gradlew assembleDebug                  # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew test                           # ble + app unit tests and screenshot rendering
```

The code still compiles to Java 17 bytecode; only the build JVM must be 21 or newer.

Install on a connected device: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

## Screenshots

Design review happens without a phone or emulator. [Paparazzi](https://github.com/cashapp/paparazzi)
renders every screen on the JVM through layoutlib at 360x800 dp, xxhdpi (1080x2400 px), inside the real
Kozu UI shell (blue-to-jade backdrop, frosted surfaces, Liquid Glass top bar and navigation capsule).
`ScreenSnapshotTest` covers 13 states: two or three per screen (connected, disconnected, empty or
populated) plus the Reduce Transparency fallback. The fixed states are in `ui/preview/SampleStates.kt`.
Frost blur is computed in Kotlin (`ui/glass/`), so Paparazzi renders the same glass as a device.

```sh
./gradlew :app:verifyPaparazziDebug   # compare renders with the committed references; fails on any change
./gradlew :app:recordPaparazziDebug   # accept the current UI as the new references
./gradlew :app:exportScreens          # copy references to docs/screens/ with short names
```

- References: `app/src/test/snapshots/images/` (committed). Review copies: [docs/screens/](docs/screens/).
- On a failed verify, the diff images are in `app/build/paparazzi/failures/` and the HTML report is
  `app/build/reports/paparazzi/debug/index.html`.
- After an intentional UI change: record, export, look at the PNGs, commit references and `docs/screens/`
  together.

| Dashboard | Files | Remote | Finder | Settings |
| --- | --- | --- | --- | --- |
| ![](docs/screens/dashboard_connected.png) | ![](docs/screens/files_open_folder.png) | ![](docs/screens/remote_streaming.png) | ![](docs/screens/finder_in_range.png) | ![](docs/screens/settings_connected.png) |
| ![](docs/screens/dashboard_disconnected.png) | ![](docs/screens/files_disconnected.png) | ![](docs/screens/remote_disconnected.png) | ![](docs/screens/finder_out_of_range.png) | ![](docs/screens/settings_disconnected.png) |

## Android SDK

`local.properties` (not committed) points at the existing machine SDK:

```
sdk.dir=/opt/homebrew/share/android-commandlinetools
```

That is the Homebrew `android-commandlinetools` SDK, reused rather than duplicated. It provides
`platforms/android-37.0` and build-tools 36.0.0/37.0.0, which is why compileSdk is 37 while targetSdk is 35.
On another machine, set `sdk.dir` or `ANDROID_HOME` to any SDK with platform 37 installed.

## Disk usage

With `GRADLE_USER_HOME=./.gradle`, the Gradle distribution (`.gradle/wrapper`) and dependency/transform
caches (`.gradle/caches`) live inside the repo directory and are git-ignored. Delete `.gradle/` and the
`build/` directories to reclaim the space; the next build re-downloads them. With Paparazzi (layoutlib and
its native renderer) the project-local `.gradle/` is about 2.2 GB after a full build; the committed
reference PNGs are about 1 MB, and `docs/screens/` holds the same 1 MB again.

## License posture

This app is written from scratch against documented protocol behavior. The official Flipper Mobile
App (`flipperdevices/Flipper-Android-App`) is MIT-licensed; no code has been copied from it. The
firmware it talks to is GPL-3.0. Only publicly documented wire-protocol information (message
formats, service UUIDs) may be used as a reference when the real transports and RPC layer are written.
A license for this repository has not been chosen yet.
