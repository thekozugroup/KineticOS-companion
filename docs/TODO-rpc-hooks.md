# Fake-backed hooks to replace with real RPC

Everything below runs against `FakeTransport` / `FakeRpcClient` / `FakeFileSystem` in the `ble` module today.
Each line names the fake, where the UI uses it, and the stock firmware call it should map to. Message tags
and behaviour are from `KineticOS/documentation/Companion-Protocol.md` and `Companion-App.md`.

## Transport and session

- [ ] **Transport.** `DeviceController` is built with `FakeTransport()`. Replace with a BLE GATT serial transport
  (the firmware has no Bluetooth Classic, so `BluetoothSppTransport` is likely to be dropped). Needs scan
  (`Flipper` name prefix), bonding with the passkey shown on the device, MTU and the flow-control characteristic.
- [ ] **Device choice.** `DeviceController.connect()` connects to `FakeTransport.previewDevice`. Replace with the
  bonded device chosen during pairing, persisted on the phone.
- [ ] **Handshake.** `FakeRpcClient.handshake()` sends `HELLO` text. Real session: read the RPC version
  characteristic, then length-delimited protobuf `Main` messages with `command_id` correlation.
- [ ] **Framing.** `FakeWire` text commands (`POWER`, `VERSION`, `STORAGE`, `INPUT`, `RING`, `SCREEN`) are
  throwaway. Replace with protobuf encode/decode; protos are under `ble/src/main/proto/` (added separately).

## Dashboard

- [ ] **Battery.** `RpcRequest.PowerInfo` -> `FakeTransport` replies `POWER 82 0`. Real: system `power_info`
  (tags 44/45, one key/value per message with `has_next`), or the BLE Battery service level `0x2A19`.
- [ ] **Firmware version.** `RpcRequest.FirmwareVersion` -> `VERSION 0.1.0-kineticos`. Real: system `device_info`
  (tags 32/33), key `firmware_version` (plus `firmware_commit`, `firmware_branch`).
- [ ] **microSD free space.** `RpcRequest.StorageInfo("/ext")` -> canned total/free bytes. Real: storage `info`
  (tag 28) for `/ext`.
- [ ] **Find my device / Ring.** `RpcRequest.Ring` -> `OK`. Real: system `audiovisual_alert` (tag 38).
  The UI clears "Ringing" after a fixed 4 s (`DeviceController.RING_SECONDS`); keep or tie to device feedback.

## Files

- [ ] **Folder counts and listings.** `RpcRequest.ListFiles(path)` is served by `FakeFileSystem` with canned files.
  Real: storage `list` (tag 7) with `include_md5`. Note the firmware hashes every file while holding the RPC
  lock, so request md5 only for the open folder, not for counts.
- [ ] **Folder names.** `KnownFolders` maps names to paths (`/ext/nfc`, `/ext/lfrfid`, `/ext/infrared`,
  `/ext/subghz`, `/ext/ibutton`, `/ext/apps`, `/ext/badusb`). Confirm paths and the "USB apps" name against the
  firmware; the spec also lists Security key and a whole-card row.
- [ ] **Share (export).** `DeviceController.share()` reads via `RpcRequest.ReadFile`, fakes chunk progress
  (4 x 150 ms), then compares phone-side md5 with `RpcRequest.Md5`. Real: storage `read` (multi-part, real
  progress from bytes received) and storage `md5sum` (tag 14). Still missing: hand the verified bytes to the
  Android share sheet through a `FileProvider`.
- [ ] **Import.** Not built. Real: storage `write` (multi-part) then `md5sum` check, from the system file picker.
- [ ] **Rename.** `RpcRequest.Rename` -> `FakeFileSystem.rename`. Real: storage `rename` (tag 30).
- [ ] **Delete.** `RpcRequest.Delete` -> `FakeFileSystem.delete`. Real: storage `delete` (tag 12), not recursive
  for files.
- [ ] **Errors.** Fake failures return `RpcResponse.Error`; the UI does not show them yet beyond an
  "md5 mismatch" chip. Map real `CommandStatus` codes to short messages.

## Remote

- [ ] **Input events.** `RpcRequest.Input(key, type)` -> `FakeTransport` echoes `ECHO <KEY> <TYPE>` and logs to
  `inputLog`. Real: gui `send_input_event` with press, short/long, release. The real device does not echo; the
  "Device received" line should come from the command's OK status instead.
- [ ] **Emulate button.** Sends a long OK as a stand-in. Decide the real behaviour (for example start the open
  app's emulate action through `app_load_file` plus a press) before shipping.
- [ ] **Screen preview.** `RpcRequest.ScreenFrame` returns one scripted 128x64 frame (`FakeWire.scriptedFrame`),
  re-requested after each press. Real: gui `start_screen_stream` / `stop_screen_stream`, then unsolicited
  `screen_frame` messages (`command_id = 0`) with 1024-byte XBM-style data and orientation. Check bit order
  against `RpcResponse.ScreenFrame.pixel()` (fake is row-major, MSB first).

## Finder

- [ ] **Signal bars.** `DeviceController.FAKE_RSSI_DBM = -62`. Real: `BluetoothGatt.readRemoteRssi()` about
  once a second while connected; the bar/word thresholds are in `signalFor()`.
- [ ] **Last connected.** Kept in memory only (`DeviceController.lastConnected`). Persist on the phone; store no
  location.
- [ ] **If found poster.** `CompanionState.posterLines` is placeholder text. Real: read and edit the device's
  owner text (v1.1 per spec); needs a firmware-side file or property to read and write.

## Settings

- [ ] **Persistence.** Auto-connect, keep-awake and haptics live in `DeviceController` memory. Move to DataStore.
- [ ] **Auto-connect.** Toggle has no effect yet; wire it to a background reconnect for the bonded device.
- [ ] **About rows.** "Transport: In-memory fake" is hard-coded in `SettingsScreen`; show the real transport.
