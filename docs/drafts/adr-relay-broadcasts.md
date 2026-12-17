# ADR draft: Relay of broadcasts: suppression without gaps, limits, the peer directory

Status: **Draft** 2026-12-17 (M3 steps 3.3 and 3.4). Built and simulated, not device-verified. Details ADR-020 (option B) and ADR-033 §7.
No frame changes. Point 2 narrows a rule of ADR-020 and needs a yes.

## Context
ADR-020 B skips the relay of a broadcast "heard on 2 links" during a 20-80 ms wait, and accepts this only with 100 % delivery
for at most 60 % of a plain flood's writes. In the 16-node sim (48 links, 300 texts and everyone's announces in 5 minutes,
no loss) the rule as written meets the cost but not the delivery: a phone whose neighbors all heard two copies gets nothing.

| Rule | Writes against a plain flood | Every text at every phone |
|---|---|---|
| Wait only; not to neighbors that sent us the packet | 79-82 % | yes |
| ADR-020 as written: 2 copies heard, relay to nobody | 55-56 % | **no** |
| 2 copies heard, relay only to neighbors that may have no other way (chosen) | 57-59 % | yes |
| The same, but after 1 copy | 46-50 % | yes; goes further than ADR-020, not built |

## Decision
1. **What goes on.** ANNOUNCE and LIVE_MESSAGE, only after the signature, the sequence and the protocol side's decision, and after
   the packet is in the seen-set. Not LEAVE, GROUP_MESSAGE or unknown types: nobody checks their signature yet (§5.9 says "relay per flags").
2. **Suppression.** After the wait the packet goes to each neighbor that did not send it to us and is not its sender. With 2 copies
   or more it is not sent to a neighbor that has a link to the sender or to a phone that sent us a copy. Such a link is
   known from a broadcast with hop count 1: its sender and the neighbor that gave it to us are linked. Kept 45 s.
   Each phone relies only on phones that had the packet before it, so two phones cannot leave a third to each other.
3. **TTL.** With 6 neighbors or more the initial TTL goes out as at most 5. Never raised.
4. **Limits** (tune), apart from those of directed packets: 10 new broadcasts/s (burst 60) per neighbor, 2/s (burst 16) per
   sender, the latter for all neighbors together because the signature proves the sender. Over the limit we still take the
   packet ourselves. Frames go in the relay queue, behind all our own traffic. No hop ack, no resend.
5. **ANNOUNCE_REQUEST.** A relay answers for another phone with the last announce it accepted, within the same 2 s per link.
6. **Directory.** Nearby with a Ready link, at once. Otherwise the shortest path heard in the last 45 s, shown after it held 10 s.
   Out of range after 180 s without a broadcast (three intervals of the slowest profile), or 10 s after our last link went.
   At most 1 024 peers; strangers push out only those out of range.

## Consequences
- The hop count is not signed. A neighbor can claim a link it does not have and so keep from a third phone what it gave us
  itself. With the rule as written, any two copies would do that for everyone. The distance shown is never used for trust.
- A link between two other phones that just broke is believed for up to 45 s; a live text can be lost there. Announces repair themselves.
- A peer whose own link went is shown as "1 relay away" until a relayed announce says more, at most 180 s, if we have another link.

## Text for the architecture documents
- 04 §4.1, table, "no link, no announce for 3 announce intervals": "3 intervals of the slowest profile (180 s), or no link at all for 10 s".
- 05 §5.5, LEAVE, GROUP_MESSAGE: "not relayed until their signature is checked". §5.7, seen-set: "broadcasts: 30 min, and longer while the timestamp can still pass".
- 08 §8.5, relay row: relayed broadcasts share the 64-frame relay queue; a full queue refuses the new frame (`broadcastQueueDrops`).
