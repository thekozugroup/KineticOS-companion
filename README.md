# KineticOS Companion (Android)

Android companion app for KineticOS devices. Kotlin + Jetpack Compose, Material 3, dark-first.

Status: foundation only. The app shell, bottom navigation and transport/RPC interfaces exist; the real
Bluetooth transports and protobuf wire protocol come later. Everything device-facing currently runs
against an in-memory fake.

## Layout

| Module | Contents |
| --- | --- |
| `app` | Single-activity Compose shell (`com.kineticos.companion`), bottom nav: Dashboard, Files, Remote, Finder, Settings. Dashboard is wired to the fake transport; the rest are stubs. |
| `ble` | Android library. `Transport`, `BluetoothSppTransport`, `BleUartTransport` and `RpcClient` placeholder interfaces, plus `FakeTransport` / `FakeRpcClient` for previews and unit tests. |

Versions are in `gradle/libs.versions.toml` (AGP 9.4.1 with built-in Kotlin, Kotlin 2.4.21, Gradle 9.7.1,
Compose BOM 2026.09.00). minSdk 26, targetSdk 35, compileSdk 37. Debug signing only (AGP default debug key).

## Build

Builds headless; Android Studio is not required.

```sh
export JAVA_HOME=/opt/homebrew/opt/openjdk@17/libexec/openjdk.jdk/Contents/Home  # any JDK 17+
export GRADLE_USER_HOME="$PWD/.gradle"   # keep the Gradle distribution and caches inside the project
./gradlew assembleDebug                  # -> app/build/outputs/apk/debug/app-debug.apk
./gradlew test                           # ble unit tests (kotlinx-coroutines-test)
```

Install on a connected device: `adb install -r app/build/outputs/apk/debug/app-debug.apk`.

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
`build/` directories to reclaim the space; the next build re-downloads them.

## License posture

This is a clean-room implementation. The official Flipper Mobile App is GPL-3.0; no code has been copied
from it or from any other GPL project. Only publicly documented wire-protocol information (message
formats, service UUIDs) may be used as a reference when the real transports and RPC layer are written.
A license for this repository has not been chosen yet.
