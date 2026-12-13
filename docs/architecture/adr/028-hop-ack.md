# ADR-028: Hop ack: "Sent" means the next phone has it

Status: **Decided** by the developer (2026-12-01) · implemented in M2, together with Noise · changes §4.3
([04-state-machines.md](../04-state-machines.md)), §5.2 ([05-wire-format.md](../05-wire-format.md)) and the status
map ([13-ui-coverage.md](../13-ui-coverage.md))

## Context
In M1, "Sent" means a link accepted the write ("written to ≥ 1 link"). A write the radio accepts can still be
lost: the other phone's app dies, its Bluetooth turns off, or the link drops before the bytes are read. Such a
message stays Sent until the end-to-end ack timeout (30 s) sends it again. The M1 device runs measured this
tail ([14-device-results.md](../14-device-results.md), 2026-11-27): after a receiver restart or a Bluetooth
toggle, the last messages arrived 30-53 s after the start, while the link was back after 3-16 s.

## Options
| Option | Pros | Cons |
|---|---|---|
| A. Hop ack per mesh packet from the next phone; a link drop sends every message without a hop ack back to Queued (chosen) | recovery after a link loss is bounded by the link, not by 30 s; "Sent" means a phone has it, which also holds for relays (M3) | one more control frame; a few bytes per packet back over the link |
| B. On a link drop, move every Sent message on that link back to Queued | no new frame | for relays (M3) a message the relay already took would be sent again; Sent still means "written" |
| C. Shorter end-to-end ack timeout | no new frame | more resends of delivered messages over long paths; never right for both 1 hop and 7 hops |

## Decision
A.

**Frame.** A new link control frame `0x05 LINK_ACK`: `count(1) packetId(8) × count`, 1 ≤ count ≤ 32, on the
Control channel of the link the packets came in on. It acknowledges mesh packets by `packetId` (new per
attempt, §5.7), so an ack never confirms an older attempt. A frame with count 0 or more than 32, or a length
that does not match, is malformed and dropped.

**Receiver (the next hop).** The mesh layer hop-acks a packet once it has taken custody of it:
- addressed to us: after the header checks (version, clock skew) and the seen-set, when the packet is handed
  to the session layer (or to reassembly, for a FRAGMENT);
- a relay (M3): when the packet is in the relay queue;
- a duplicate (already in the seen-set): acked again, because the sender did not get the first ack;
- malformed, wrong version, clock skew, or dropped for any other reason: no ack.
Acks are batched per link: sent when 32 are pending or 50 ms after the first one.

**Sender.** The delivery machine (§4.3) changes as follows:

| Transition | M1 | From M2 |
|---|---|---|
| `Sending → Sent` | written to ≥ 1 link | LINK_ACK for every packet of the attempt (all fragments) from at least one next hop |
| `Sending → Queued` | no path / session failed | also: every link the attempt was written to dropped before its hop ack, **at once**; or no hop ack within 5 s while a link stays up |
| `Sending → Delivered` | — | DELIVERY_ACK before the hop ack (the hop ack was lost) |
| `Sent → Queued` | no ack in 30 s | unchanged: only the end-to-end ack timeout moves a hop-acked message back |

A message with a hop ack stays Sent when its link drops: the next phone has it, and for a relay (M3) it may
already be on its way. The receiver's dedup by `messageId` keeps delivery exactly once when a message goes back
to Queued and is sent again.

**Restart.** Sending messages go back to Queued, as in M1. Sent messages restart their 30 s end-to-end ack
timer when the runtime starts.

**Names in the UI.** "Sending": on the way to the next phone. "Sent": the next phone has it (for a nearby
peer that is the recipient's phone, before it stores the message). "Delivered": the recipient's phone stored
it and acknowledged end to end.

## Consequences
- LINK_ACK travels outside Noise, like every control frame, so a phone in range can forge one. A forged ack
  can only mark a message Sent: Delivered needs the DELIVERY_ACK inside Noise, and the 30 s end-to-end timeout
  still resends a message that was never stored.
- Link protocol: LINK_ACK is part of link protocol v1 from M2. M1 builds do not send it; the test phones are
  reset at M2 (ADR-027), so there is no mixed M1/M2 pair.
- The device runs of M2 repeat the kill and Bluetooth runs of M1; both must recover in less than 30 s.
- Counters: `hop_acks_sent`, `hop_acks_received`, `hop_ack_timeouts`, `requeued_on_link_drop`.

## Amendment (2026-12-01, the developer's review of M2)
- **Ack after open.** When the next hop is the recipient, it hop-acks a packet only after the session layer
  opened it (for a fragmented message: every fragment, once the whole opened). "Sent" therefore means the
  recipient's phone decrypted it. A relay (M3) acks on custody.
- **Epoch in the ack.** LINK_ACK = `epoch(4) count(1) packetId(8) × count`. The epoch names the session that
  opened the packets: the first 4 bytes of its handshake hash, which both sides share; 0 = a relay's custody ack.
  The sender keeps the epoch of each attempt and counts an ack only when the epochs match: an ack for an old
  session is dropped by that field, not by timing.
- **Removed rules.** A new session no longer sends Sent messages again (their hop ack proves they were opened),
  and the "a late hop ack must not make it Sent" special case is gone. What remains is an epoch rule: a written
  attempt sealed in another session than the new one is sealed again at once.
- **Owed delivery acks.** A `pending_ack` row is deleted only when the DELIVERY_ACK carrying it was hop-acked;
  until then it goes out again whenever the peer is reachable (before, a DELIVERY_ACK lost with a link was gone).
  It also goes out again when the Ready link it was written to is gone while the session stays (a duplicate link
  closed at first contact); otherwise it would wait for the sender's 30 s timeout. Amended 2026-12-08 (P2).

## Amendment (2026-12-13, the developer): a relay's ack is not delivery
Hop ack and end-to-end delivery stay separate, also over several hops (M3 phase 3).
- **A relay's LINK_ACK (epoch 0)** means only "this neighbor has the packet". It stops the resends to that neighbor and
  may show **Sent**. It never shows Delivered, never finishes an Outbox entry and never proves that the recipient is
  reachable or has the packet.
- **Delivered** comes only from the recipient's DELIVERY_ACK, sealed inside Noise. It travels back over the hops as a
  directed packet of its own. No relay can make, read or change one.
- The 30 s end-to-end timeout runs on after a relay's ack: without a DELIVERY_ACK the message goes back to Queued and
  is sent again; the `messageId` keeps it exactly once.
- **The way back is the same.** A relay's ack for a packet that carries a DELIVERY_ACK or a READ stops the resends to that
  neighbor, but does not settle what is owed. Only a hop ack of the recipient of that packet (the session's epoch) does.
  Until then it stays owed and goes out again at the next reachability change or new session, and a DELIVERY_ACK also
  whenever the message arrives again.
- An epoch of 0 counts only for an attempt that went out over relays. For a packet sent directly to the recipient the
  epoch must match, as before.
