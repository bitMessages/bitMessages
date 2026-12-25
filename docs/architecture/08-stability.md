# 8. Stability

One section per property of this phase. Numbers marked "tune" are first values for the device matrix.

## 8.1 Link lifecycle

State machine: [04-state-machines.md §4.1](04-state-machines.md#41-peer-link-linkmanager-one-per-physical-connection).

| Concern | Rule |
|---|---|
| Discovery | Scan and advertise one service UUID. iOS scans filtered by that UUID. Android does **not** yet: Blue Falcon 3.8.1 always passes an empty platform `ScanFilter` and matches the UUID in software (its #222), so Android may stop the scan with the screen off (not measured yet) and makes it opportunistic after 30 min (device run 2026-12-01); `ScanLoop` restarts it every 25 min. A platform filter needs a Blue Falcon change (draft: `docs/drafts/blue-falcon-issue-hardware-scan-filter.md`; review 2026-12-09, finding 1). |
| Connect | Admission: link budget free, neighbor not in backoff, not already linked by `PeerId`. Connect timeout 10 s. |
| Role | Both roles always on. Central links ≤ budget; peripheral links accepted up to budget, the rest disconnected after hello with `LINK_CLOSE(busy)`. |
| GATT before stream | All GATT work (discovery, CCCD, MTU) finishes in `GattSetup` before any mesh or bulk frame. L2CAP upgrade waits 3 s after `Ready` (worked in Blue Falcon #330 measurements). No GATT request is issued while an L2CAP stream is active. |
| Duplicate link | Detected at `LINK_HELLO`; lower `PeerId` keeps the central link; deterministic on both sides. |
| Reconnect | Exponential backoff 1-30 s with ±20 % jitter per neighbor; reset after 60 s of a healthy link. |
| Liveness | `LINK_KEEPALIVE` once at Ready and after 20 s idle; link closed after 45 s without a frame other than `LINK_HELLO` (tune). While a hop ack is outstanding the limit is 10 s, counted from the end of the oldest unacknowledged write or the last inbound frame other than `LINK_HELLO`, whichever is later. A fragmented packet counts from its last fragment; handshakes and broadcasts do not count. A `LINK_ACK` ends the wait for its packet and for every packet written before it on that link (ADR-036). A link reopened by the neighbor's new `LINK_HELLO` is Ready only on the neighbor's next other frame, within 5 s; a peripheral marks it dead locally if not (ADR-031). |
| Frames before Ready | A mesh or bulk frame that arrives before its link is Ready is dropped (the sender's hop-ack timeout resends it), except right behind the peer's `LINK_HELLO`, where it waits up to 5 s for Ready. Waiting on every early frame held the peer's hello behind it (device run V2 D6, 105 s; R4). |
| Reader ordering | The reader relies on two orderings: the radio emits `PeripheralReady` (or `CentralReady`) before that connection's segments, and the link owner and the readers run on one serial dispatcher (`limitedParallelism(1)`). A frame that finds no link is treated as refused. A change to either ordering must revisit the reader's wait (R4 review). |
| Teardown | `Closing`: stop accepting new frames, drain ≤ 2 s, `LINK_CLOSE`, disconnect, release queues. Every exit path goes through `Closing` or `Backoff`, never straight to "gone". |
| iOS L2CAP close | Do not reopen the same PSM within 1 s after `close()` (iOS closes it 0.5-0.8 s later; the reopen bug is fixed in Blue Falcon #338, the delay is not). |
| Bond | Never bond. An old bond disabled Data Length Extension (7-11 kB/s, Blue Falcon #330). The device matrix uses unpaired phones. |

## 8.2 Delivery

| Concern | Rule |
|---|---|
| Idempotency | 16-byte random `messageId` per message, stable across retries and Send again. Receiver keeps it unique (one message table per id, ADR-045, + `received_id` tombstones). |
| Dedup at every hop | `(sender, packetId)` seen-set, 16 384 entries, 15 min. |
| TTL | initial 7; hops counted in the header; relays never raise it. |
| Acks | End-to-end `DELIVERY_ACK` inside Noise, sent only after the receiver's commit. Batched: up to 32 ids, flushed after 200 ms. Read receipts only when the receiver's setting is on. |
| Retries | Event-driven (peer reachable, session established, Retry now) plus per-entry backoff 5 s, 15 s, 60 s, 5 min cap; a `Sent` without ack in 30 s goes back to `Queued`. A reachability change or a new session starts the backoff again. After one missed ack an entry is overdue until acked: overdue entries share 4 of the 16 window slots per peer, fewest attempts first, so entries that are never acked cannot hold back the others. |
| Expiry | `expires_at` = enqueue + Outbox period; then Failed. |
| Ordering | No head-of-line blocking. Display order by `sort_key` (§6.3). Per-sender order kept by `sender_seq`. |
| Groups | One broadcast, per-member acks, member-to-member ciphertext sync, Outbox per member (§3.4). |

## 8.3 Crash safety

Invariant: **a message exists for the UI only after its row and its Outbox entry are committed in one
transaction; a radio action happens only after the state change that it reports is committed.**

| Kill point | After restart | Lost? | Sent twice to the UI? |
|---|---|---|---|
| Before the enqueue commit | composer keeps the draft (draft cleared only after commit) | no | no |
| After commit, before any send | Outbox entry PENDING → sent | no | no |
| After radio write, before IN_FLIGHT commit | sent again with a new packetId | no | no (receiver dedups `messageId`) |
| Receiver: packet received, before its commit | no ack was sent → sender retries | no | no |
| Receiver: after commit, before ack sent | `pending_ack` row → ack sent on restart | no | no |
| Sender: ack received, before DONE commit | retry → receiver re-acks the duplicate | no | no |
| File: mid-transfer | bitmap persisted every 16 chunks; resume sends the missing ones; writes at offsets are idempotent | no | no |
| Group rotation | new epoch key written to vault first, then epoch + Outbox entries in one DB tx; an orphan vault key is swept | no | no |
| Wipe | `wipe.marker` → wipe resumes first at next launch | — | — |
| Encryption migration | `migrate.marker` + atomic rename (§6.7) | no | — |

Not persisted on purpose: Noise sessions (no nonce reuse after a crash), dedup set, fragments, links.

## 8.4 Determinism

- Every engine is a pure reducer + effect interpreter ([02-interfaces.md §2.0](02-interfaces.md)). Same events
  in → same state and effects out. Tests replay event logs.
- Time, randomness and I/O are inputs: `MonotonicClock`, `WallClock`, `SecureRandom` behind interfaces.
- No shared mutable state between engines; they talk through `offer(event)` and read each other's
  `StateFlow` snapshots.
- Tie-breaks are total orders on `PeerId` bytes (duplicate links, concurrent handshakes).
- The UI never derives protocol state; it maps snapshots in `mapper/` (template rule).

## 8.5 Backpressure and flow control

| Queue | Bound | Full → |
|---|---|---|
| Owner inbox (each engine) | 1 024 events | drop + `inbox_drops{owner}`; link events also reset that link. **Today:** drop + a warning log only (`ActorStateOwner.onDrop` in `DefaultLinkManager` and `DeliveryEngine`); no counter, no link reset. The reset is deferred until R4 and B1 + B2 are in, because it lives in `DefaultLinkManager` (review 2026-12-09, finding 10). |
| Per-link Control | 16 frames | close link (protocol error) |
| Per-link Mesh, own directed | 64 frames | `QueueFull` → message stays in Outbox (retried later) |
| Per-link Mesh, relay/broadcast | 128 frames / 64 KiB | drop oldest relay frame + `queue_drops{relay}` |
| Per-link Bulk | credit window (ADR-022, 16 KiB) | sender waits for `LINK_CREDIT` |
| GATT writes | 1 outstanding write-with-response, or wait for `WriteReady` on write-without-response | wait (per link only): a segment's waits for readiness add up to at most 8 s on a central write and 10.5 s on a notification (past Blue Falcon's own 10 s notification deadline, so a stuck lane ends in its own failure); then the write fails and the link ends through the writer's usual `Disconnected` path (review 2026-12-09, finding 4). These budgets bound the waits, not one Blue Falcon call, which can itself hold up to 10 s. On a notification only waits that time out count toward the 20-attempt backstop, so other links' readiness changes do not end a link early |
| L2CAP | paced at 30 kB/s (tune; worked in #330); Android `write()` returning is not delivery | wait |

The router never waits on a link. It calls `LinkManager.send` (non-suspending) for each target link; a full
link only affects itself. Multiplexer: strict priority for Control, then Mesh, then Bulk; after 4 KiB of relayed traffic one Bulk frame may go (ADR-049 amendment §4).

## 8.6 Battery

Power profile = f(battery mode setting, app state, battery level). Below 15 % or with OS power saver on,
the profile is Saver whatever the setting.

| Profile | Scan (Android) | Advertise (Android) | Announce interval | Links (central + peripheral) | Budget target (tune) |
|---|---|---|---|---|---|
| Always on, foreground | LOW_LATENCY continuous | LOW_LATENCY | 10 s | 4 + 4 | ≤ 8 % battery per hour |
| Normal, foreground | BALANCED, 10 s on / 5 s off | BALANCED | 15 s | 3 + 3 | ≤ 4 %/h |
| Normal, background | LOW_POWER, 5 s on / 25 s off | LOW_POWER | 30 s | 2 + 3 | ≤ 1.5 %/h |
| Saver (any state) | LOW_POWER, 5 s on / 55 s off | LOW_POWER | 60 s | 1 + 2 | ≤ 0.7 %/h |

- iOS: scan and advertise intervals are set by the OS; the profile controls scan on/off windows, announce
  interval and the link budget only.
- Scan windows respect the 4-starts-per-30-s rule (§7.3).
- Status 2026-12-09: no profile is implemented. Scan and advertise always run at LOW_LATENCY (`BlueFalconRadio`),
  and the link budget is fixed. The table is the target (review 2026-12-09, finding 10).
- Connection priority (Android central): HIGH while a burst runs (6 segments within 1 s, above what a link-up sends), BALANCED after 5 s
  without a segment (`BlueFalconRadio`, review 2026-12-09, finding 6). Throughput at either priority is not
  measured yet; the profiles may later bound how long HIGH is held.
- Budget targets are not verified; the device matrix measures them (Android Battery Historian, iOS Energy
  log). A profile that misses its budget by > 25 % blocks the milestone.

## 8.7 Observability

See [09-errors-observability.md](09-errors-observability.md): structured events without secrets or peer
identifiers; counters for drops, retries, link failures; a debug-only diagnostics screen.

## 8.8 Testing

See [10-testing.md](10-testing.md): reducers with replayed events, transport fakes, a simulated mesh of N
nodes with loss, delay, reorder, duplicates, partition and rejoin, kill-at-any-point tests, crypto vectors,
and the device matrix.
