# ADR-003: Blue Falcon as the BLE layer

Status: Accepted (fixed decision) · 2026-11-27 · development setup: published 3.8.0 from Maven Central since M1 (2026-11-27; the composite build failed on AGP 8 vs 9, [ADR-026](026-blue-falcon-maven-local.md), superseded)

## Context
Fixed: Blue Falcon (core + peripheral); the phone is central and peripheral at the same time; composite build
from the developer's fork during development; a published release before the first beta.

Facts checked on 2026-11-27 (GitHub PR states and the fork checkout `../blue-falcon`, `master` at `f3d4d64`,
fast-forwarded to upstream `master`):
| Fact | Source |
|---|---|
| Central L2CAP client (`openL2capChannel`, `BluetoothSocket`) on Android and Apple | `library/core/.../BlueFalcon.kt`, `engines/android/L2CapSocket.kt`, `engines/apple-shared/AppleL2CapSocket.kt` |
| Peripheral L2CAP CoC server: `BlueFalconPeripheral.publishL2capChannel(secure)` → `L2capListener` (`psm`, `sockets`), gated by `PeripheralCapabilities.l2capServer`; Android API 29+ | PR [#330](https://github.com/Reedyuk/blue-falcon/pull/330), **merged** 2026-11-26; `peripheral/.../BlueFalconPeripheral.kt:45` |
| Apple central `close()` left the L2CAP channel open; reopening the same PSM failed | PR [#338](https://github.com/Reedyuk/blue-falcon/pull/338), **merged** 2026-11-26 (the 0.5-0.8 s close delay is an iOS behaviour; keep the 1 s rule) |
| L2CAP server sockets use the core `L2capInboundBuffer` | PR [#340](https://github.com/Reedyuk/blue-falcon/pull/340), **merged** 2026-11-26 |
| Central scan restoration after an iOS background relaunch | PR [#339](https://github.com/Reedyuk/blue-falcon/pull/339), **open** on 2026-11-27; on `master` the Apple engine still reports `restoration = false` (`AppleEngine.kt:135`). Update 2026-12-09: merged 2026-11-27 and shipped in 3.8.0 ([ADR-026](026-blue-falcon-maven-local.md)); 3.8.1 restores the scan through `AppleEngineConfiguration(restorationIdentifier)` → `AppleEngine.restoredScan`. `restoration` stays `false` because connections are not restored. |
| Peripheral state restoration: Apple yes, Android no | `peripheral/.../ApplePeripheralBackend.kt`, `AndroidPeripheralBackend.kt` |

## Options
| Option | Pros | Cons |
|---|---|---|
| A. Blue Falcon behind our `BleRadio` interface (chosen) | fixed decision; KMP; L2CAP both roles now on master | central scan restoration waits for #339 |
| B. Own expect/actual over CoreBluetooth and `BluetoothGatt` | full control | large effort; duplicates Blue Falcon |
| C. Kable (central only) + own peripheral | mature central | no peripheral; violates the fixed decision |

## Decision
A. Only `:core:transport` platform source sets import Blue Falcon. `BleRadio` is the seam for `FakeRadio`.
Development: `includeBuild("../blue-falcon/library")` with dependency substitution, the checkout kept on
upstream `master`. Before beta: published release pinned in the catalog.

## Consequences
- M1-M6 run on GATT only; M7 uses `publishL2capChannel` / `openL2capChannel` (ADR-021). No own L2CAP code.
- Until #339 is merged and released, iOS background scan restoration is unavailable; links are rebuilt on foreground.
  Update 2026-12-09: #339 ships in 3.8.0 and 3.8.1, but `appleBleRadio()` sets no restoration identifier, so the
  app still rebuilds links on foreground until M8 (review 2026-12-09, findings 8 and 10).
  Update 2026-12-30: it sets both, for the scan and for the GATT server (ADR-059, step 5).
