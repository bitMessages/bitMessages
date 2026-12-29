# 1. Module graph

The template rules hold ([AGENTS.md](../../AGENTS.md)): dependencies point inward
(`feature → core:domain ← implementation modules`), implementations are `internal`, each module contributes
bindings from one `di/<Module>Bindings` container (Metro), Apple code goes in `nativeMain`.
New modules use the convention plugins (`local.kotlin.multiplatform`, `local.feature`, `local.sqlDelight`).

## Layers

```mermaid
flowchart TB
  subgraph UI["UI (Compose, shared/ui)"]
    sharedUI[":sharedUI"]
  end
  subgraph F["Features (Decompose + MVIKotlin)"]
    root[":feature:root"] --- onboarding[":feature:onboarding"] --- tabMain[":feature:tab:main"] --- chat[":feature:chat"]
    chats[":feature:tab:chats"] --- people[":feature:tab:people"] --- outbox[":feature:tab:outbox"] --- settings[":feature:tab:settings"]
    profile[":feature:profile"] --- wipeF[":feature:wipe"] --- media[":feature:media"] --- pairing[":feature:pairing"]
  end
  domain[":core:domain<br/>entities, repository interfaces"]
  subgraph IMPL["Implementation (internal, bound by Metro)"]
    data[":core:data<br/>repositories"]
    messaging[":core:messaging<br/>Outbox, delivery, file transfer, runtime"]
    protocol[":core:protocol<br/>Noise sessions, groups, verification"]
    mesh[":core:mesh<br/>packets, dedup, TTL, relay, peer table"]
    transport[":core:transport<br/>BLE links, L2CAP, multiplexer, fast transfer"]
    crypto[":core:crypto<br/>Noise XX, primitives, safety number"]
    vault[":core:vault<br/>KeyVault over KSafe"]
    mediaC[":core:media<br/>photo encoders, JPEG check, blurhash,<br/>files on disk"]
    db[":core:database<br/>SQLDelight, DatabaseDriverFactory"]
    wipe[":core:wipe<br/>WipeService"]
  end
  common[":core:common<br/>dispatchers, Log, clock, Decompose glue"]
  logic[":sharedLogic<br/>Metro AppGraph, platform graphs"]

  sharedUI --> F
  F --> domain
  data --> domain
  data --> messaging
  data --> db
  messaging --> protocol
  messaging --> db
  messaging --> mediaC
  protocol --> mesh
  protocol --> crypto
  protocol --> vault
  mesh --> transport
  mesh --> crypto
  vault --> crypto
  wipe --> vault
  wipe --> db
  wipe --> messaging
  messaging --> domain
  wipe --> domain
  logic --> F
  logic --> IMPL
  IMPL --> common
```

Rules that the graph enforces:

- A feature sees only `:core:domain` and `:core:common`. It never sees a packet, a link, a session or a table.
- `:core:transport` knows nothing about packets: it moves opaque frames over links.
- `:core:mesh` knows nothing about encryption keys: it verifies signatures with public keys handed to it.
- `:core:protocol` never touches the database: it gets and returns state through interfaces that
  `:core:messaging` implements on top of `:core:database`.
- `:core:crypto` has no I/O and no coroutines. Pure functions plus the Noise state machine.

## Modules

| Module | Milestone | commonMain | androidMain | nativeMain | iosMain |
|---|---|---|---|---|---|
| `:core:common` (exists) | M1 | `AppDispatchers`, `Log`, add `MonotonicClock`, `Timers` | dispatcher | dispatcher | — |
| `:core:domain` (exists) | M1 | `Peer`, `Chat`, `Message`, `DeliveryStatus`, `Reachability`, repository interfaces | — | — | — |
| `:core:data` (exists) | M1 | repository implementations | — | — | — |
| `:core:database` (exists) | M1 | `.sq` schema, DAOs, `DatabaseDriverFactory` interface | Android driver | native driver | — |
| `:core:vault` | M1 | `KeyVault`, identity key types, `KeyVaultResult` | KSafe setup | KSafe setup, Keychain class check | — |
| `:core:transport` | M1 (GATT), M7 (L2CAP), M10 (fast transfer) | `LinkManager` reducer, link frame codec, `Multiplexer`, pacing, backoff | Blue Falcon adapter (GATT, L2CAP client and server), Wi-Fi Aware, LocalOnlyHotspot | Blue Falcon adapter (GATT, L2CAP client and server) | Swift bridge entry for Wi-Fi Aware and `NEHotspotConfiguration` (UIKit-free where possible; see note) |
| `:core:mesh` | M1 (1 hop), M3 (relay) | packet codec, dedup, TTL, relay scheduler, announces, `PeerDirectory` | — | — | — |
| `:core:crypto` | M2 | Noise XX, X25519, Ed25519, ChaCha20-Poly1305, HKDF via cryptography-kotlin; safety number, check code, group ratchet | provider JDK + BC | provider CryptoKit | — |
| `:core:protocol` | M2 | `SessionManager`, payload codecs, `VerificationService` (M5), `GroupKeyManager` (M6) | — | — | — |
| `:core:messaging` | M1 | `DeliveryEngine`, `Outbox`, `FileTransfer` (M7), `MeshRuntime` | foreground service controller interface impl lives in `:androidApp` | background task hooks | — |
| `:core:media` | M7 | the JPEG segment check, blurhash, `FreeSpace`, `FileStore` (files on disk, encrypted); implements `PhotoEncoder` of `core:domain` (ADR-049) | platform decode, resize, re-encode | `ImageIO` / `CGImage` re-encode | — |
| `:core:wipe` | M9 | `WipeService` state machine, wipe marker | shortcut intent target | — | quick action hook |
| `:core:testing` | M1 | `SimNetwork`, `FakeRadio`, virtual clock, in-memory driver factory (`expect`) | JDBC in-memory driver | native in-memory driver | — |

Note on fast transfer: iOS Wi-Fi Aware and `NEHotspotConfiguration` are Swift-first APIs. The Swift bridge
(`app/iosApp`) implements a Kotlin interface declared in `nativeMain` and is passed into `NativeAppGraph`.
`iosMain` is only used if a bridge piece needs UIKit.

`:core:testing` is a normal KMP module consumed only from `commonTest` source sets (`testImplementation`-style
dependency). It is the home of the simulated mesh ([10-testing.md](10-testing.md)).

## Features and design screens

| Feature module | Screens | Milestone |
|---|---|---|
| `:feature:root` (exists) | child stack: onboarding, then `:feature:tab:main` only | M1 |
| `:feature:tab:main` (exists) | tabs (Chats, People, Outbox, Settings) in a child stack; `ChildPanels` for Chats + C3 chat and Settings + subpage | M2 |
| `:feature:tab:chats` (exists, was `:feature:home`) | C2 Home (the Chats tab) | M1 (minimal), M3 (network chip, sections) |
| `:feature:chat` | C3 private chat, C16 Saved messages, C5 Live area, C4 group chat, B1-B3 message actions, attachment sheet | M1, M6, M7 |
| `:feature:onboarding` | C1 | M2 |
| `:feature:tab:people` (placeholder) | C6 People, C8 New chat / New group | M3, M6 |
| `:feature:tab:outbox` (placeholder) | C9 Outbox | M4 |
| `:feature:profile` | C7 profile, verification, My QR code, Scan QR code | M5 |
| `:feature:tab:settings` (exists) | C10 Settings list, its dialogs, subpages (About today) | M2 (minimal), grows per milestone |
| `:feature:media` | C12 viewer, share | M7 |
| `:feature:wipe` | C11 | M9 |
| `:feature:pairing` | C13 (on hold in the design) | M10 |

A screen whose state is small (C11 wipe) still gets its own feature module, because its entry point
(app shortcut) must open it without the rest of the stack.

## Build changes this graph needs

| Change | Where | ADR |
|---|---|---|
| `minSdk` 24 → 29 | `gradle/libs.versions.toml` | [ADR-010](adr/010-android-min-sdk.md) (proposed) |
| Blue Falcon 3.8.0 from Maven Central (`blueFalcon` in the catalog; ADR-026 superseded the composite build) | `settings.gradle.kts` | [ADR-003](adr/003-blue-falcon.md) |
| New libraries in the catalog: cryptography-kotlin, KSafe, Kim, qrose, KScan, kotlinx-io, Blue Falcon | `gradle/libs.versions.toml` | ADR-003 to ADR-008, ADR-014 |
| No `-lsqlite3`: SQLCipher is the only SQLite of the app | `SqlDelightConventionPlugin.kt`, `Config.xcconfig` | [ADR-006](adr/006-database-encryption-deferred.md) |
