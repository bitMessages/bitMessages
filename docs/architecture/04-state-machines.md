# 4. State machines

Each machine is a pure `Reducer` owned by one `StateOwner` ([02-interfaces.md](02-interfaces.md) §2.0).
Timers are effects (`StartTimer(key, atMs)`, `CancelTimer(key)`) and come back as events. Any event not
listed for a state is ignored and counted (`sm_unexpected_event{machine,state,event}`), never thrown.

## 4.1 Peer link (`LinkManager`, one per physical connection)

```mermaid
stateDiagram-v2
  [*] --> Discovered: advertisement seen (UUID filter)
  Discovered --> Connecting: admission ok (link budget, not in backoff)
  Discovered --> [*]: not seen for 30 s
  Connecting --> GattSetup: connected
  Connecting --> Backoff: timeout 10 s / error
  GattSetup --> Hello: services + CCCD subscribed + MTU set (all GATT work done here)
  GattSetup --> Backoff: ATT error / timeout 15 s / service missing (sighting forgotten)
  Hello --> Ready: LINK_HELLO exchanged, not a duplicate
  Hello --> Closing: duplicate of an existing link (tie-break lost)
  Hello --> Backoff: no hello in 5 s (reopened: no other frame from the neighbor in 5 s) / bad version
  Ready --> Upgrading: L2CAP PSM in hello and policy says upgrade (M7)
  Upgrading --> ReadyL2cap: channel open
  Upgrading --> Ready: open failed (stay on GATT, no retry for 5 min)
  Ready --> Closing: idle budget / power profile / wipe
  ReadyL2cap --> Closing: idle budget / power profile / wipe
  Ready --> Backoff: supervision timeout / disconnect / 45 s without a frame other than LINK_HELLO (10 s while a hop ack is outstanding)
  Ready --> Hello: the neighbor's LINK_HELLO with a new nonce (it reopened over the same connection): new link, Ready on its next other frame
  ReadyL2cap --> Backoff: channel or link lost
  Closing --> Closed: queues drained or 2 s, then disconnect
  Backoff --> Connecting: backoff timer (1, 2, 4, 8, 16, 30 s; ±20 % jitter)
  Backoff --> [*]: device not seen for 60 s
  Closed --> [*]
```

- **Role selection**: both phones scan and advertise. A phone connects as central only while its
  central link budget has room. Duplicates are expected and resolved after `LINK_HELLO`.
- **Duplicate link**: two links whose hellos name the same neighbor peer. Keep the link where the central is the
  phone with the lower `PeerId` (byte order); the other side closes the loser after a 2 s drain. The rule is
  symmetric, so both phones pick the same link without a round trip.
  Exception (ADR-037): if a Ready link refused a link that the neighbor opened to us, and the neighbor opens another
  one within 30 s, the new link wins. The neighbor does not connect while it counts us as linked, so the Ready link
  is one it ended and whose hang-up did not reach us.
- **Reconnect**: backoff state is kept per neighbor `PeerId` (falls back to device ref before the first hello),
  so address rotation does not reset it.
- **Reopen** (ADR-031): a LINK_HELLO with a new nonce on a Ready link means the neighbor opened a new link over the
  same connection (an iOS peripheral is not told that a central left). The old link is dropped without a goodbye.
  The new one sends our LINK_HELLO and stays in Hello until the neighbor's first frame other than LINK_HELLO (its
  LINK_KEEPALIVE at Ready), within 5 s. Otherwise it backs off like any hello timeout; on a peripheral the link is
  dead locally even if the radio does not close. Every link sends one LINK_KEEPALIVE when it becomes Ready.
- **Reopen damping** (ADR-031 item 5): a further reopening LINK_HELLO (a new nonce on a Ready link or on one still waiting for proof) on the same
  radio ref within 2 s of a reopen
  ends the link as a hello timeout does, so two sides cannot reopen each other in a loop.
- **Service missing**: a connect that finds no service of ours (the phone is there, its app is not running) forgets
  that device's sighting, so Backoff ends at its timer with no reconnect on the old sighting; the next connect waits
  for a fresh advertisement of our service. Any other setup failure keeps the sighting and retries (R2, 2026-12-08).
- **iOS L2CAP**: after `close()`, the same PSM is not reopened for 1 s (the iOS channel closes 0.5-0.8 s later; the stale-channel bug itself is fixed in Blue Falcon #338).

| Link state | UI (C2 chip, C3 header, C6 rows, C7) |
|---|---|
| Discovered, Connecting, GattSetup, Hello, Backoff | nothing on its own; the peer can still be "Via N hops" through others |
| Ready / ReadyL2cap with the peer's announce at hops 0 | "Nearby" (1 hop), counts in "Nearby (1 hop)" |
| no link, announce via others | "Via 2 hops" (route icon) |
| no link, no announce for 3 announce intervals | "Out of range · seen 14:20"; system line "Sam went out of range at 14:20" |
| adapter off | "Bluetooth is off" card and chip (error colour) |

## 4.2 Noise session (`SessionManager`, one per peer)

```mermaid
stateDiagram-v2
  [*] --> None
  None --> Initiating: ensure() and I win the tie-break, send msg 1
  None --> Responding: msg 1 received
  Initiating --> Responding: msg 1 received from a peer with lower PeerId (I yield)
  Initiating --> Unconfirmed: msg 2 read, msg 3 sent
  Unconfirmed --> Unconfirmed: no answer, same msg 3 again after 1, 3, 7, 15 s
  Unconfirmed --> Established: first transport message of the responder opens
  Unconfirmed --> Failed: timeout 20 s after msg 1
  Responding --> Established: msg 3 read, confirmation sent
  Initiating --> Failed: timeout 20 s (hops ≤ 7) / bad message
  Responding --> Failed: timeout 20 s / bad message
  Established --> Established: transport message (explicit nonce, replay window 1024)
  Established --> Rekeying: 24 h (on the next send or receive, within 5 min) or 2^20 messages
  Established --> Rekeying: our last handshake was never confirmed: on a link by a timer, over hops with the next packet, pauses 5, 15, 60 s
  Rekeying --> Established: new handshake done (old keys kept 60 s for in-flight packets)
  Established --> None: peer restarted (msg 1 from the same static key) / app restart / wipe
  Failed --> None: backoff 5, 15, 60 s
```

During a rekey the old session stays in use until the new one is Established
([ADR-030 amendment](adr/030-amendment-message-3-confirmation.md)).

Sessions live in memory only. A restart starts at `None`. Nothing is lost: messages wait in the Outbox.
A session ends only when the peer has no path: no Ready link, nothing shown by the peer directory, and no message from
it opened for 3 min ([ADR-030 amendment 2](adr/030-amendment-2-sessions-over-hops.md)). Over hops a handshake starts on a
send; message 1 goes again after 3, 6 and 12 s, spread by up to 25 %. A change to another link keeps an Established session and restarts a handshake in progress ([ADR-029](adr/029-identity-in-handshake.md)). Messages 2 and 3 prove the `PeerId`
(signing key + bind signature); a mismatch is dropped and counted.

| Session state | UI |
|---|---|
| None, Initiating, Unconfirmed, Responding | message stays "Sending" (path exists) or "Queued" (no path) |
| Established | the peer is reachable; "Nearby" only with a Ready link to it; the lock icon is not a session state, it shows the chat kind (13-ui-coverage) |
| Failed (3 times in a row) | message stays "Queued"; counter `handshake_failures`; no new UI state |

## 4.3 Message delivery status (`DeliveryEngine`, one per outgoing message)

```mermaid
stateDiagram-v2
  [*] --> Sending: enqueued and a path exists
  [*] --> Queued: enqueued, no path
  Sending --> Sent: LINK_ACK for every packet of the attempt (ADR-028)
  Sending --> Queued: no path / session failed / every link it was written to dropped before the hop ack / no hop ack in 5 s
  Sending --> Delivered: DELIVERY_ACK (the hop ack was lost)
  Sent --> Delivered: DELIVERY_ACK
  Sent --> Queued: no end-to-end ack in 30 s (retry with backoff); a link drop does not move it
  Queued --> Sending: path found / Retry now / backoff timer
  Delivered --> Read: read mark (READ or readUpTo on an ack, ADR-035), only if both phones have read receipts on
  Queued --> Failed: expiresAt
  Sent --> Failed: expiresAt
  Failed --> Queued: Send again (same messageId, new expiresAt)
  Queued --> Cancelled: Cancel (Outbox)
  Cancelled --> [*]
  Read --> [*]
```

| State | C3 bubble | C2 row | C9 Outbox |
|---|---|---|---|
| Sending (on the way to the next phone) | Sending icon | Sending | — |
| Sent (the next phone has it: hop ack, ADR-028) | Sent icon | Sent | — |
| Delivered (the recipient stored it: end-to-end ack) | Delivered icon | Delivered icon | — |
| Read | "Read 14:04" | same icon as Delivered | — |
| Queued | queued icon, "Queued in the Outbox · fails in 47 h" | Queued | waiting card: reason + "Fails in 70 h", Cancel, Retry now |
| Failed | "Not delivered. The Outbox time limit ended." + Send again | Failed | failed card: Delete, Send again; tab badge |

On a restart, Sending goes back to Queued and Sent restarts its 30 s end-to-end ack timer (ADR-028).

Group message (one row per message): `0 acks` → "Waiting for N members"; `k acks` → "Delivered to k of N";
expired with missing members → "Not delivered to m members" + Send again (to those m only).
Per-member sub-states: `Waiting → Delivered | Failed`.

## 4.4 Group epoch (`GroupKeyManager`, one per group)

```mermaid
stateDiagram-v2
  [*] --> Active: create (epoch 0, roster signed by creator)
  Active --> Rotating: member removed / member leaves / creator rotates
  Rotating --> Active: new epoch key committed; GROUP_KEY_UPDATE entries in the Outbox per member
  Active --> Grace: new epoch from creator received
  Grace --> Active: previous epoch key deleted after 72 h (Outbox period)
  Active --> Left: Leave group
  Active --> Dormant: no member reachable (group moves to Recent / Out of range)
  Dormant --> Active: a member becomes reachable
  Left --> [*]: history deleted after the Group history setting
```

| Epoch state | UI (C4, C8) |
|---|---|
| Active | normal chat; title "8 members · 4 in reach" |
| Rotating | member list note "A removed member loses access after the key changes. Other members get the new key when they meet." |
| Grace | invisible; old-epoch messages still decrypt |
| Dormant | "This group is out of range": text waits, photos not sent; group in Recent / Out of range, history kept 7 days |
| Left | chat removed from lists |

## 4.5 File transfer (`FileTransfer`, one per file; an album is N transfers under one message)

```mermaid
stateDiagram-v2
  [*] --> Preparing: sender picks photo/file
  Preparing --> Offered: MediaPipeline ok, offer committed
  Preparing --> Rejected: MetadataLeft / too large for Bluetooth and no fast transfer ("Needs fast transfer")
  Offered --> Accepted: FILE_ACCEPT (or auto-download rule on receiver)
  Offered --> Declined: FILE_DECLINE
  Offered --> Failed: Outbox period ends (private) / member out of range (group: never waits)
  Accepted --> WaitingNearby: peer not nearby (no direct link, ADR-023)
  WaitingNearby --> Transferring: direct link or fast transfer ready
  WaitingNearby --> Failed: Outbox period ends
  Accepted --> Transferring: direct link ready (BLE Bulk or fast transfer)
  Transferring --> Paused: direct link lost / app background on a bearer that stops
  Paused --> Transferring: the receiver asks for the next chunk
  Transferring --> Verifying: all chunks received
  Verifying --> Completed: sha256 matches → FILE_COMPLETE
  Verifying --> Transferring: mismatch → request all chunks again (once), then Failed
  Transferring --> Cancelled: Cancel on either side
  Paused --> Failed: Outbox period ends
  Completed --> [*]
```

| Transfer state | C3 / C12 UI |
|---|---|
| Offered (receiver) | request card: blurred preview, "Sam wants to send a photo", Accept / Decline / Choose / Accept all, "Pair for fast transfer" (Favorite/Verified only) |
| Offered (sender) | tiles queued |
| WaitingNearby | "This photo goes when Sam is nearby." (design change: not drawn yet) |
| Transferring | progress "7.6 of 18 MB · Fast transfer", Cancel |
| Paused | "Paused: peer out of range (resumes)" |
| Completed | photo or file bubble, Delivered status |
| Failed | tile "Retry" |
| Rejected (Needs fast transfer) | dialog "Needs fast transfer" with OK |
