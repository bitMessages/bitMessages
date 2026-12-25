# 10. Testing strategy

| Level | Where | Runs on | What |
|---|---|---|---|
| Reducer unit tests | each module `commonTest` | `testAndroidHostTest`, `iosSimulatorArm64Test` | every transition in §4, unexpected events ignored, replayed event logs give the same state |
| Codec tests | `:core:mesh`, `:core:protocol` | both | golden byte vectors for every packet and TLV; round trip; fuzz (random bytes never throw, never allocate past limits) |
| Transport fakes | `:core:testing` | both | `FakeRadio`: MTU, write readiness, notify drops, disconnects, GATT 133, ATT timeout, L2CAP open failure |
| Simulated mesh | `:core:messaging` `commonTest` | both | N virtual nodes running the real stack (below) |
| Crypto vectors | `:core:crypto` | both (JDK+BC and CryptoKit providers) | Noise XX vectors from snow (`snow/tests/vectors`), RFC 7748 X25519, RFC 8032 Ed25519, RFC 8439 ChaCha20-Poly1305, RFC 5869 HKDF |
| Interop | `:core:crypto` + device | JVM ↔ iOS | handshake transcripts recorded on one provider and replayed on the other; snow-based reference responder (Rust CLI, CI only) |
| Database | `:core:database` `androidHostTest` | JVM | migrations, retention sweeps, Outbox queries, kill-point tests with a real SQLite file |
| Media | `:core:media` | both | metadata fixtures (GPS EXIF, XMP, IPTC, maker notes): the output must have only the JPEG segments of our allow list (ADR-049 §2) |
| Stores and mappers | features `commonTest` | both | every design state in §13 maps from a domain snapshot |
| Device matrix | real phones | manual + scripted | §10.3 |

## 10.1 Simulated mesh

```kotlin
// :core:testing — sketch
class SimNetwork(seed: Long, scheduler: TestCoroutineScheduler) {
    fun node(name: String, power: PowerProfile = Normal): SimNode     // real LinkManager … DeliveryEngine, in-memory DB
    fun link(a: SimNode, b: SimNode, impairment: Impairment = Impairment.None)
    fun partition(vararg groups: Set<SimNode>); fun heal()
    fun kill(node: SimNode); fun restart(node: SimNode)               // drops memory, keeps DB and vault
}
data class Impairment(val loss: Double = 0.0, val delayMs: IntRange = 5..40, val reorder: Double = 0.0,
                      val duplicate: Double = 0.0, val mtu: Int = 185, val bytesPerSec: Int = 8_000)
```

Scenarios (each with fixed seeds; a failing test prints its seed):

| Scenario | Pass condition |
|---|---|
| 2 nodes, 1 000 messages, 5 % loss, reorder, duplicates | each message shown exactly once; all Delivered |
| Chain of 8 (7 hops) | delivered; 8 nodes: dropped by TTL, counted |
| Dense room, 16 nodes all linked | relays per broadcast ≤ budget of ADR-020; no queue growth after 10 min |
| Partition and rejoin after 2 h | Outbox empties after rejoin; no message Failed before 72 h |
| Kill at a random event, 500 runs | crash table §8.3 holds: no loss, no duplicate in the UI |
| Slow peer (500 B/s) next to fast peers | fast peers' latency unchanged (±10 %) |
| Group of 16, half out of range | per-member acks correct; sync delivers to returning members |
| Concurrent handshakes, duplicate links | one session, one link per neighbor |
| File transfer with pauses | resume, hash confirmed, no duplicate chunks written twice to the file |
| Clock skew ±10 min | still works; > 15 min counted as `clock_skew_drops` |

## 10.2 CI gates

- `testAndroidHostTest` and `iosSimulatorArm64Test` (template CI) run all of the above except the device matrix.
- `checkNoKotlinRandom`: no `kotlin.random` (or another non-cryptographic random) in production sources, so
  keys, nonces and IDs come only from `RandomBytes` (the platform CSPRNG).
- Release build gate: raw (no Noise) mode is a debug-only source set; a test asserts it is absent in release.
- Before beta: a test asserts the database file does not start with `SQLite format 3` (encryption on).

## 10.3 Device test matrix

Phones are unpaired (no bond) for every run ([Blue Falcon #330](https://github.com/Reedyuk/blue-falcon/pull/330)).
Every run records the distance between the phones (and walls or bodies between them) next to its numbers in
[14-device-results.md](14-device-results.md).

| Device | OS | Why |
|---|---|---|
| iPhone 16 Pro | iOS 27 | measured baseline (#330) |
| iPhone 12 or SE 2 | oldest supported iOS | slower radio, smaller MTU |
| Pixel 6a | Android 16 | measured baseline (#330) |
| Samsung Galaxy A-series | One UI current | OEM battery management, GATT limits |
| Xiaomi / Redmi | HyperOS | aggressive background killing |
| Android 10 device (API 29) | Android 10 | `minSdk` floor (ADR-010) |

| Scenario | Pairs |
|---|---|
| Discover, connect, message both ways | A-A, A-i, i-i |
| Both in background / one locked / one force-quit | A-i, i-i |
| iOS relaunch before first unlock (reboot, do not unlock, send to it) | i |
| 3-hop chain in a corridor; walk out and back in | mixed 4 phones |
| 8 phones in one room for 1 h | mixed; battery per profile (§8.6) |
| Photo 1 MB direct, paused by walking away, resumed | A-i |
| L2CAP throughput and ATT-starvation check (M7) | A-i both directions |
| Bluetooth toggle, airplane mode, app update with a non-empty Outbox | all |
| Emergency wipe from the app shortcut / quick action | A, i |
