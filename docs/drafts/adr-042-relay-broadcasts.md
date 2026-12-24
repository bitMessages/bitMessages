# ADR-042: Relay of broadcasts: longer wait, two witnesses, limits, the peer directory

Status: **Accepted** by Ruslan · 2026-12-17: the wait of 150-600 ms and the two-witness rule (point 2). **Amends ADR-020** (option B: the
20-80 ms wait and "skip when heard on 2 links"). Details ADR-033 §7. No frame changes. M3 steps 3.3 and 3.4,
in code on `m3/relay` with the peer directory wired into the app (2026-12-24).

**Everything here is simulated, not device-verified.** In short:
- Cost: 52-60 % of a plain flood's writes, by air; one room reached 60.9 % on the slowest air, just over ADR-020's limit of 60 %.
- Every text arrives when no write is lost. With 5 % of all writes lost, 0.6 % of the texts are lost.
- Public messages come about 0.3 s later per relay. Private messages do not wait.
- One lying neighbor cannot keep another phone's text from a third phone. What a liar can still do is listed below.

## Context
ADR-020 B skips the relay of a broadcast "heard on 2 links" during a 20-80 ms wait, and accepts this only with 100 % delivery
for at most 60 % of a plain flood's writes. The rule as written loses texts: a phone whose neighbors all heard two copies gets nothing.
The wait is too short for slow links: the copies come after it.

16 phones, 48 links, 300 texts and everyone's announces in 5 minutes. Average of the same 3 rooms and seeds. 100 % = a plain flood, 50 220
writes (simulated on each air: 99-99.7 % of that). In brackets: texts lost of 4 500, range over the rooms; without brackets none.

| Rule, wait | 5-40 ms delay, 8 ms a write | 20-80, 15 | 30-150, 30 | 60-300, 60 |
|---|---|---|---|---|
| (a) ADR-020 as written, 20-80 ms | 55 % (151-279) | 69 % (51-141) | 77 % (23-69) | 85 % (6-27) |
| (b) 2 copies, and one phone that had it is linked to the target, 20-80 | 58 % | 71 % | 79 % | 86 % |
| (b), 150-600 ms | 43 % | 46 % | 50 % | 59 % |
| (c) as (b), but after 1 copy, 20-80 | 47 % | 51 % | 53 % | 55 % |
| (c), 150-600 ms | 44 % | 45 % | 45 % | 47 % |
| (d) two witnesses (point 2), 20-80 | 59 % | 65 % | 68 % | 71 % |
| **(d), 150-600 ms (chosen)** | 52 % | 54 % | 56 % | 60 % (58.7-60.9) |

With 5 % of all writes lost on 30-150 / 30, texts lost per room: (b) 150-600 8 / 14 / 18, (d) 150-600 19 / 32 / 32, (c) 100-400 38 / 44 / 56.

Which air is real is an **estimate**: 30-150 / 30. No device run measured the one-way time of a frame. It fits what was measured
(14-device-results): 287-450 ms from a text to its ack at p50, two ways with database and crypto, and 45-50 texts/s on one busy link.

(b) is cheaper and loses less when links are bad. (d) is there for one reason: with (b), one lying neighbor can keep other phones' texts from a third phone.

## Decision
1. **What goes on.** ANNOUNCE and LIVE_MESSAGE, only after the signature, the sequence and the protocol side's decision, and after
   the packet is in the seen-set. Not LEAVE, GROUP_MESSAGE or unknown types: nobody checks their signature yet (§5.9 says "relay per flags").
2. **Suppression.** A packet waits a random 150-600 ms, then goes to each neighbor that did not send it to us and is not its sender, except
   a neighbor that is linked to the packet's sender, or to two neighbors that had the packet before us. A link is known from a
   broadcast with hop count 1: its sender and the neighbor that gave it to us are linked. Kept 45 s. One copy is enough for the
   first case: the sender gave the packet to all its neighbors itself.
3. **Unsigned hops.** A packet with 0 hops that does not come from its sender counts as 1. Of several copies the one that can still
   go furthest counts. A packet that could not go on (hops used up, the giver over its share) is kept 10 s, and a later genuine copy
   can start it. Only a copy that equals the verified packet in every byte but `ttl` counts for anything.
4. **TTL.** With 6 neighbors or more the initial TTL goes out as at most 5. Never raised.
5. **Limits** (tune), apart from those of directed packets: 10 new broadcasts/s (burst 60) per neighbor, 2/s (burst 16) per
   sender, the latter for all neighbors together because the signature proves the sender. Over the limit we still take the
   packet ourselves. Frames go in the relay queue, behind our own small frames
   and before the fragments of large packets (`adr-draft-parts-over-relays.md`), and take at most 32 of its 64 places per link. No hop ack, no resend.
6. **ANNOUNCE_REQUEST.** A relay answers for another phone with the last announce it accepted, if that was less than 180 s ago, within the
   same 2 s per link. The answer says 1 hop only while that phone is our neighbor.
7. **Directory.** Nearby with a Ready link, at once. Otherwise the shortest path heard in the last 45 s, shown after it held 10 s.
   Out of range after 180 s without a broadcast (three intervals of the slowest profile), or 10 s after our last link went.
   At most 1 024 peers; strangers push out only those out of range.

## What a liar can still do
The name a neighbor gives in LINK_HELLO and the hop count are not proven. Without a wire change this stays:
- **Two names.** One phone with two links to us under two names is two witnesses. It can then keep other phones' texts that both names
  gave us from a neighbor of ours. One name is not enough.
- **A false name.** A phone that links to a neighbor X of ours under the name of S makes X say "I am linked to S". Then we do not send
  packets of S to X. It must be in X's radio range and keep doing it every 45 s.
- **Late copies.** A copy with 1 hop left that comes first is sent with that if no better copy comes within the wait. The next phone still gets it, the ones behind it
  may not.
- **A full list.** A neighbor over its share brings a packet first and then 64 more of its own. We have forgotten the first by then, and
  an honest copy of it no longer starts anything. It needs more than a second of a full link before the honest copy comes.
- It can drop what it should relay. That costs only phones with no other way.
It cannot make us send more than a plain flood: each packet goes at most once to each neighbor. The distance shown is never used for trust.

## Consequences
- **Delay.** On average 375 ms per relay instead of 50: a live text comes 0.3 s later over one relay, 2.3 s over seven. Texts sent less than
  about half a second apart can arrive in another order; the signed time gives the right one. Private texts do not wait.
- **Large packets in turn over a stuck link.** A relay gives each neighbor its own share of a link's queue for fragments. Fragments of several large
  packets that come from one neighbor in turn can then all be cut: with 6 links (a share of 25) and a link that writes nothing, five notes of 9
  fragments got 5 of 9 each through and none whole (probe of the review). This is the price of the share per neighbor, which keeps one
  neighbor from using up another's room. The resends of the refused fragments repair it later at best.
- A link between two other phones that just broke is believed for up to 45 s; a live text can be lost there. Announces repair themselves.
- A peer whose own link went is shown as "1 relay away" until a relayed announce says more, at most 180 s, if we have another link.
- **What others learn now.** The nickname and the permanent public keys go up to 8 hops away, with the distance; before, only to phones in radio
  range. Anyone there can follow when a phone is present. A neighbor can also ask for the announce of any `PeerId` it knows and learns whether we heard that phone in the last 3 minutes.
- **A full directory.** One phone can announce 1 024 invented names, each again every 180 s: 5.7 a second, below the limit, so it spreads. New
  strangers are then not shown anywhere in reach. Neighbors, peers the user knows and those already shown stay.
- **An old announce.** The directory goes by the time of arrival, because clocks may differ by 15 minutes. After a restart the sequences are gone, so
  a replayed announce of up to 15 minutes shows its sender as reachable for 3 minutes, with a wrong "last seen". A text to it only waits.

## Text for the architecture documents
- 04 §4.1, table, "no link, no announce for 3 announce intervals": "3 intervals of the slowest profile (180 s), or no link at all for 10 s".
- 05 §5.5, LEAVE, GROUP_MESSAGE: "not relayed until their signature is checked". §5.7, seen-set: "broadcasts: 30 min, and longer while the timestamp can still pass".
- 08 §8.5, relay row: relayed broadcasts take at most 32 of the 64 frames of the relay queue; past it the new frame is refused (`broadcastQueueDrops`). Relayed fragments of large packets have 128 places of their own.
