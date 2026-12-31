# ADR-038: Relay of directed packets: custody, resends and limits

Status: **Accepted** 2026-12-15 (M3 steps 3.2 and 3.5, merged together). Simulated only, not device-verified. Details ADR-020 (option B) and ADR-028 (custody ack). No frame changes.

## Context
ADR-020 decides the routes and ADR-028 says that a relay acks on custody. Open were: what a relay does when its own
forward gets no hop ack, what it does with a packet it refuses, and how much it spends on other phones.

## Options for a forward without a hop ack
| Option | Pros | Cons |
|---|---|---|
| A. Leave it to the end-to-end retry | no state on a relay | the sender already shows Sent, so every loss costs 30 s and a new trip over all hops |
| B. Bounded resend on the relay, the same packet, on the route of that moment (chosen) | a lost packet costs 5 s on one hop; also covers a next phone that left | at most 256 packets of state; a phone that cannot ack gets two copies more |
| C. Resend until acked | no loss while the relay lives | unbounded work for strangers |

## Decision
1. **Route** (amended by [ADR-064](064-route-by-bound-link.md): the link must be bound). To the recipient's link only if it is a Ready neighbor, otherwise to every Ready link. Never to the
   neighbor the packet came from, on any link. Only `ttl` changes. Up to 7 relays: a packet with hops = initial TTL is not
   relayed, and the last hop goes only to the recipient itself, because any other phone would drop it.
2. **Custody.** A relay acks (epoch 0) when at least one link queue took the packet, and acks every later copy. A refused
   packet is not acked and not remembered, so a resend or a copy on another path gets a new chance.
3. **Resend.** B: 5 s after the end of the write, at most twice. A copy still in a link queue is not queued again. The first ack of any neighbor it went to ends it. A handshake
   sent to its recipient is not repeated by the relay: a recipient never acks one. After that the end-to-end retry remains.
4. **Liveness.** The 10 s rule of ADR-036 never counts a relayed packet, nor our own packet to a peer that is not a
   neighbor. A healthy phone may refuse it (limits, no other link), and a forged packet must not end a link.
5. **Limits** (tune): 20 packets/s (burst 120) per neighbor; 8/s (burst 64) per sender *and link*, because a
   directed packet's sender is not authenticated and a forger must not use up the share of the real one; 64 relayed
   frames per link in a queue of their own, behind our traffic. A full queue refuses the new packet. Shares are kept by
   the neighbor's LINK_HELLO name and survive a reconnect until they are full again. At most 256 forwards wait for an
   ack, 32 per neighbor. Our own packets for a peer that is not a neighbor go on every link, in a queue of their own
   behind those to neighbors, with a share of 6/s (burst 48) and 2/s (burst 16) for handshakes, so that answers to
   forged messages 1 neither crowd out our texts nor use up our share at the next relay.
6. **A relay's ack is not delivery** (Ruslan, 2026-12-13). It only stops the resends to that neighbor and may show Sent.
   Delivered comes only from the recipient's DELIVERY_ACK inside Noise, which comes back over the hops as a directed
   packet. A relay's ack of that packet does not settle the owed ack either. Rules: ADR-028, amendment of 2026-12-13.

## Consequences
- An ack of a phone that had already seen the packet also ends the resend. If the only useful link lost its copy while
  another neighbor acked, the end-to-end retry repairs it.
- A neighbor that fills its share with forged senders also takes it from honest senders behind it. The share bounds the
  cost for this phone, not that unfairness.
- **An altered copy that comes first wins.** Directed packets are not authenticated (ADR-030), so a neighbor that sends
  (sender, packetId) with a changed payload before the real packet makes the real one a duplicate: it is dropped and
  acked at every phone that saw the altered copy first, and the recipient cannot open the altered one. So one bad phone
  cancels the other paths for that packet. The end-to-end retry repairs it with a new packetId, though a phone that
  keeps doing it can hit the retry again. Only signatures would end this (not planned for directed packets).
- A copy over a long path can arrive first and use up the hops; a later copy on a shorter path is a duplicate.
- The name in a LINK_HELLO is a hint. Since [ADR-064](064-route-by-bound-link.md) a packet goes on one link alone only when that link is bound.

## Text for the architecture documents
- 05 §5.7: "Relay: a packet with hops = initial TTL is not relayed; otherwise hops + 1. So at most 7 relays."
- 08 §8.5, relay row: split from broadcast. "Per-link Mesh, relayed directed | 64 frames (at most 64 KiB), after our own
  | refuse the new packet: not acked, `relayQueueDrops`". Dropping the oldest would lose a packet that was already acked.
- ADR-028, Receiver: "dropped for any other reason: no ack" also covers a relay's limits and a relay with no other link.
