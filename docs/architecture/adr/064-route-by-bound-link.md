# ADR-064: A packet goes to a neighbor alone only over its bound link

Status: **Proposed** 2026-12-30. Host-tested and simulated, not device-verified.
**Amends [ADR-020](020-mesh-routing.md)** (option B, the neighbor shortcut) and **[ADR-038](038-relay-directed-packets.md)** §1. Uses the bind of
[ADR-013](013-identity-binding.md). No frame changes, so old and new builds talk to each other.

## Problem
Two parts of the app answered "which link is this peer's?" in two ways. Live talk took the link that the peer proved inside the session (`LINK_BIND`,
ADR-013). The mesh and the file transfer took the link whose LINK_HELLO names the peer, which is only a hint until the bind. One rule should hold for all.

## Decision
1. **Route.** A directed packet, ours or a relayed one, goes to the recipient alone only over its bound link. Without one it goes on every Ready link, the one that
   names the recipient first. The rest of ADR-038 §1 stays: never back to where it came from, and the last hop only to a link that names the recipient.
2. **Who knows.** The session layer tells the mesh the bound links at every change (`MeshRouter.setBound`). The mesh does not learn why a link is bound.
3. **Shares.** What goes to relays counts against our share for them (ADR-038 §5). When the share is used up, the link that names the peer still gets the packet.
4. **First handshake packets.** A link is bound only after a handshake, so the first message 1 and the first message 3 go only on the link that names the peer,
   if there is one. Their repeats (3 s and 1 s later, ADR-030) take every way. So a crowd does not relay the handshakes of phones that hear each other.
5. **Files.** The file transfer starts on the bound link. No bound link means "not nearby", as before without a link.
6. **Hop acks.** The link that names the peer is still watched as in ADR-036, bound or not. The other links are not (ADR-038 §4).

## Extra traffic
None once the link is bound, and that is the normal state: both phones bind each link right after their session stands, about two round trips after it is Ready.

| Case | Extra writes |
|---|---|
| Link bound | 0 |
| Handshake that arrives at the first try | 0 |
| A text or an ack between Ready and bound | one for each other Ready link of the sender, and what those neighbors pass on; they drop later copies |
| A link that is never bound | the same for each packet, at most our share: 6 packets a second, 2 handshake packets |

Simulated with the whole stack, all phones in one room, three texts in each direction written before the links are up: packets sent by all phones in the first
30 s, before and after this change.

| Phones | seed 5 | seed 6 |
|---|---|---|
| 3 | 48 → 48 | 54 → 54 |
| 6 | 90 → 90 | 84 → 84 |
| 9 | 126 → 126 | 126 → 126 |

20 texts between two of them after 20 s: 58 → 58 (2 phones), 92 → 92 (3), 134 → 134 (6), 176 → 176 (9). A text waits for the session, and the bind follows the
session at once, so in these runs nothing fell into the gap. With losses on the air some packets will.

## Consequences
- `Sent.links` can have more than one link for a neighbor, for a moment. Delivery already takes the acks of all of them.
- A lost first handshake packet costs what it cost before: the repeat comes at the same time, now on more links.
- A file starts a moment later than before: at the bind, not at the session.

## Rejected
- **Only the bound link, nothing without one.** A phone whose bind is lost would be unreachable for its neighbors.
- **Every link always.** One write more per neighbor and packet, for ever, also in a crowd.
- **The mesh checks the bind itself.** It has no session keys, and ADR-013 keeps the proof in the session layer.
