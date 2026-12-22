# ADR-056: Runtime permissions through Grant, from common code

Status: Proposed 2026-12-22 (permissions PR), for the lead's review. Host-tested and compiled for Android and iOS,
not device-verified.

## Context
Each permission had two platform classes: Bluetooth in `app/androidApp` (`AndroidBluetoothAccess`, an Activity launcher
attached in `MainActivity`, its own "asked" flag) and in `shared/ui` iosMain (`IosBluetoothAccess`, `CBManager`), the
microphone in `core:audio` androidMain and nativeMain. The screens already saw one interface each (`BluetoothAccess`,
`MicrophoneAccess` in `core:domain`), but every new permission (notifications, background location for M8, the
microphone for M7) meant two more classes, and Android could only ask from an attached Activity. Ruslan asked to move
the requests to Grant so that common code can check Bluetooth and the rest, and components can use it later.

Grant (`dev.brewkits:grant-*`, 3.0.0, Maven Central, Apache-2.0, compatible with GPLv3): one `GrantManager` for
Android 8+ and iOS 13+. Android asks from its own transparent activity (`GrantRequestActivity`), so nothing has to be
attached to ours; iOS needs the optional handler modules registered (`GrantBluetooth.initialize()`,
`GrantCamera.initialize()` for the microphone). It declares no permissions in its manifest.

## Decision
- **Interfaces stay.** `BluetoothAccess` and `MicrophoneAccess` keep their states, so no screen, store or the mesh
  service changes. `MicrophoneAccess.current()` becomes `suspend`, as Grant's check is.
- **One implementation each, in common code.** `GrantBluetoothAccess` (`shared:logic` commonMain) and
  `GrantMicrophoneAccess` (`core:audio` commonMain), each over a `GrantManager`. The platform factories only make the
  manager and say what differs: `androidBluetoothAccess(application)`, `nativeBluetoothAccess(lifecycle)`,
  `androidMicrophoneAccess(context)`, `nativeMicrophoneAccess()`.
- **Bluetooth** asks for `AppGrant.BLUETOOTH` and `AppGrant.BLUETOOTH_ADVERTISE` in one system dialog. Grant maps them
  per version: Android 12+ scan, connect and advertise ("Nearby devices"); Android 10 and 11 fine location, and
  advertise needs nothing; iOS the one Bluetooth authorization. States: all granted is `Granted`, or `LocationOff` on
  Android 10 and 11 while location services are off (Grant's `ServiceManager`, GPS or network provider on); any refusal
  is `Denied`; otherwise `NotAsked`.
- **The value is there at once.** The first read starts undispatched in the constructor. Grant answers without
  suspending on the main thread on both platforms, so `permission.value` is the real state when the object exists, as
  `ChatsStore` and `MeshSystemStart` expect.
- **Refresh** when the app comes back: Android on any activity resume (lifecycle callbacks registered by the factory;
  `MainActivity` no longer calls anything); iOS when the application lifecycle resumes (didBecomeActive).
- **Carry-over on Android.** The old `bluetooth_access` "asked" flag moves into Grant's request history once and the old
  file is deleted, so a phone that refused for good still reads `Denied` after the update, not `NotAsked`.
- **Simulator.** Grant reports Bluetooth as granted on the iOS simulator by default; `nativeBluetoothAccess` turns that
  off so the simulator asks as before.
- **Microphone** stays disabled (ADR-017): while it is not declared, the answer is `Denied` and Grant is not called.
  `core:audio` is still not linked into iOS release builds, so `grant-camera` does not ship on iOS.

## Consequences
- A new permission is one `AppGrant` in common code, not two platform classes. Components can check or ask through a
  domain interface backed by Grant.
- On Android Grant moves `androidx.fragment` from 1.6.2 to 1.8.9 and adds two manifest entries (its activity and an
  initializer provider).
- iOS: Grant waits at most 10 s for an answer to the Bluetooth prompt. If the user takes longer, `request()` returns
  `NotAsked`; the refresh when the prompt closes (the app becomes active again) then publishes the answer.
- Android request history is Grant's (`SharedPreferencesGrantStore`); iOS history is in memory, which does not matter:
  `CBManager` and the audio session keep their own.

## Not in this decision
- Notifications: `POST_NOTIFICATIONS` is declared but never asked for today. `AppGrant.NOTIFICATION` is the way when a
  screen needs it.
- Background location for M8 (Android 10 and 11 scanning in the background needs `ACCESS_BACKGROUND_LOCATION`, asked on
  its own after the foreground one, on Android 11 only through the settings): `grant-location-always`
  (`AppGrant.LOCATION_ALWAYS`) when M8 starts. Android 12+ needs nothing more (`BLUETOOTH_SCAN` is `neverForLocation`).
- A domain-level "permissions" interface for every permission: not before a second consumer needs it.
