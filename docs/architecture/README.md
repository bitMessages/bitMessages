# Architecture: BitMessage offline BLE mesh messenger

Status: **draft for review**, phase 1 (stable BLE mesh). No production code yet.
The design source is the canvas "Offline Mesh Messenger" (<https://claude.ai/artifact/DUd3V7udWUsZDF5boxTZDu>).
Its screen numbers (C1 to C13, B1 to B3, A1 to A6) are used everywhere in these documents.

## Documents

| # | Document | What it answers |
|---|---|---|
| 1 | [01-module-graph.md](01-module-graph.md) | Gradle modules, dependencies, commonMain / platform split |
| 2 | [02-interfaces.md](02-interfaces.md) | Kotlin signatures (sketches) at every module boundary |
| 3 | [03-data-flows.md](03-data-flows.md) | 8 sequence diagrams |
| 4 | [04-state-machines.md](04-state-machines.md) | Peer link, Noise session, delivery status, group epoch, file transfer, with UI mapping |
| 5 | [05-wire-format.md](05-wire-format.md) | Packet header, types, TLV, fragmentation, TTL, dedup, sizes, versioning |
| 6 | [06-storage.md](06-storage.md) | Tables, indexes, retention, wipe order, encryption migration |
| 7 | [07-concurrency-lifecycle.md](07-concurrency-lifecycle.md) | Scopes, threads, Android foreground service, iOS background |
| 8 | [08-stability.md](08-stability.md) | One section per stability property |
| 9 | [09-errors-observability.md](09-errors-observability.md) | Error model, logs, counters |
| 10 | [10-testing.md](10-testing.md) | Unit, fakes, simulated mesh, vectors, interop, device matrix |
| 11 | [11-risks.md](11-risks.md) | Top 10 risks with mitigations |
| 12 | [12-milestones.md](12-milestones.md) | M1 to beta, in order |
| 13 | [13-ui-coverage.md](13-ui-coverage.md) | Every design screen and state mapped to its data source; status icon map |
| 14 | [14-device-results.md](14-device-results.md) | Measured numbers from real phones, with date, devices and build |
| — | [adr/](adr/README.md) | Decision records: accepted and open ones |

## Terms (from the design)

| Term | Meaning in the architecture |
|---|---|
| **peer** | Another phone with an identity. Key: `PeerId` (8 bytes of the fingerprint). |
| **hop** | One radio link between two phones. A packet that reaches a peer directly travels 1 hop. |
| **nearby** | Reachable over 1 hop (a direct link). The network sheet: "Nearby (1 hop)". |
| **in this area** / **area** | All peers reachable now, over up to 7 hops. The network chip count. |
| **out of range** | No path to the peer now. Shown with the last-seen time. |
| **Outbox** | Sender-side store of messages that wait for a path. 72 h, then Failed. |
| **fingerprint** | SHA-256 over the peer's public identity keys; shown as 8 groups of 4 hex. |
| **verified** | The peer was verified by QR scan or safety-number compare. |
| **fast transfer** | Wi-Fi Aware (Android-Android, iPhone-iPhone) or a local hotspot (Android-iPhone). The UI never says "Wi-Fi Aware". |

## Principles for this phase

1. **Stability first.** Every link, session, delivery and transfer is an explicit state machine with one owner.
2. **Crash safety by construction.** Every state change that matters is a database transaction before any radio action.
3. **At-least-once on the radio, exactly-once in the UI.** Idempotent message IDs and dedup at every hop.
4. **A slow peer never blocks another peer.** Bounded queues per link, never a shared blocking queue.
5. **YAGNI.** A module, table or packet type is added in the milestone that needs it ([12-milestones.md](12-milestones.md)).

## Source policy

Statements that depend on a platform fact cite a source. "not verified" marks a fact we could not confirm.
Ideas taken from other projects (bitchat, Signal, WireGuard) name the source in the ADR. No code is copied.
