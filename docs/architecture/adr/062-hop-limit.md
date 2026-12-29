# ADR-062: One hop limit for broadcasts, also in a crowd

Status: **Accepted** by Ruslan 2026-12-29 ("7 everywhere"), also for the crowds of 100 to 200 where the busiest relay carries 20 to 36 % more. Simulated, not device-verified.
**Amends [ADR-020](020-mesh-routing.md)** (option B: "TTL clamp 5 when a node has 6 links or more"). No frame changes.

## Problem
A relay with 6 neighbors or more sent a broadcast on with an initial TTL of at most 5 instead of 7. The idea is from bitchat; ADR-020 took
it with an estimate, and nobody measured it alone. The relay writes the 5 into the packet, so the cut holds for the rest of the way.
In a crowd that stands in groups the way is longer than 5 hops. The far phones then get neither the announce nor the text, and a repeat
of a group text ends at the same place.

What the cut is for: in a crowd wider than 5 hops, each relay carries the traffic of fewer senders, mostly announces.

## Numbers
Texts that reach those who have a way of links to the author; packets a second passed on by the busiest relay; kB/s written per phone (mean,
busiest). Live = a text every second. 10 seeds; 100 phones 5 seeds; strip of 200 2 seeds; square of 200 2 seeds with 5 and **one** with 7.
"5 kB/s" = all links of a phone share that speed. Clusters = three in a chain, a single relay phone between two.
Strip and square = phones by chance, each hears about 15 to 30 others.

| Case, phones | arrive % 5 → 7 | busiest relay /s | air kB/s mean; busiest |
|---|---|---|---|
| Live, together, 16 / 32 / 50 | 99.4 → 99.3 / 99.6 → 99.6 / 99.7 → 99.7 | 1.6 / 2.7 / 3.9, same | same |
| Live, clusters, 16 | 99.3 → 98.9 | 1.8 → 1.8 | 1.5 → 1.5 |
| Live, clusters, 32 | 93.8 → 99.4 | 2.9 → 2.8 | 2.2 → 2.4; 4.2 → 4.3 |
| Live, clusters, 50 | **85.2 → 98.5** | 4.0 → 4.1 | 2.7 → 3.3; 5.5 → 6.1 |
| Live, strip, 50 | 98.1 → 99.7 | 4.0 → 4.0 | 3.1 → 3.4; 5.5 → 5.5 |
| Live, strip, 50, 5 kB/s | 94.5 → 99.5 | 4.0 → 4.0 | 3.4 → 3.9; 4.9 → 5.0 |
| Live, one own link each, 50 | 70.1 → 78.1 | 3.3 → 3.3 | 0.6 → 0.7; 3.9 → 4.3 |
| Group, clusters, 50 | **86.7 → 99.5** | 6.1 → 6.1 | 5.9 → 6.6; 11.4 → 11.9 |
| the same with 10 strangers in the clusters | 85.6 → 99.3 | 6.5 → 7.1 (+9 %) | 6.8 → 8.1; 12.9 → 14.1 |
| without strangers, 5 kB/s | 84.2 → 94.6 | 5.8 → 6.3 (+9 %) | 7.0 → 7.6; 8.7 → 8.7 |
| Group, strip, 50 | 98.4 → 100 | 6.0 → 5.9 | 6.6 → 6.8; 10.4 → 11.4 |
| Group, together, 50, 5 kB/s | 99.9 → 99.9 | 6.5 → 6.5 | 7.8 → 7.9 |
| Group, together + 10 strangers, 50 | 100 → 100 | 6.9 → 6.9 | 8.6 → 8.6; 17.6 → 17.4 |
| Live, square, 200 | 84.4 → 99.2 | 13.9 → 14.0 | 7.3 → 9.8; 14.0 → 17.4 |
| Live, strip, 100 | 68.5 → 82.8 | 5.7 → 7.2 (**+26 %**) | 3.4 → 4.3; 6.8 → 8.0 |
| Live, strip, 100, 5 kB/s | 64.7 → 75.1 | 5.5 → 6.6 (**+20 %**) | 3.6 → 4.2; 5.3 → 5.3 |
| Live, strip, 200 | 38.6 → 51.0 | 6.1 → 8.3 (**+36 %**) | 3.3 → 4.6; 6.0 → 8.7 |

What it costs besides:
- Refused by the share of a neighbor (10/s): none with 5 up to 50 phones; with 7 about 1 packet a run (0.6 to 1.3), when everybody
  announces at the start; 9 with 10 strangers beside the group. Strip of 100: 0 → 2.6. **Square of 200: 0 → 713** in the whole crowd, so the share is reached there.
- When a phone's links share 5 kB/s, the relay queues drop more and texts come later. Clusters of 50, group: 48 000 → 99 000 frames, p50
  7.3 → 14.5 s, p95 52 → 64 s. Strip of 50, Live: 11 000 → 26 000, p50 2.5 → 3.3 s. Strip of 100, Live: 35 000 → 150 000, p50 3.0 → 7.1 s.
  In part these are the texts that did not arrive at all before.

Private texts are not touched by the cut. Two strangers at the two ends of the clusters, beside the group of 50: every text arrives when there is a
way of at most 7 relays (0 of 765 lost, p50 0.5 s, p95 0.6 s; without the group 0 of 595). Without such a way none does: in 1 to 3 of 10 runs the
links that 62 phones choose by chance make no way between the two, or a longer one.

**A limit by type (announces 5, texts 7) does not help:** group in clusters 89.2 %, Live in clusters 86.4 %, strip of 100 70.0 %. Relays and
receivers check a text with the key in its sender's announce, so a text is worth nothing beyond the announce.

## Decision
No cut: a broadcast goes as far as its sender allowed, at most 7 hops, whatever its type and however many neighbors a relay has. One rule for
everybody, so nobody can tell group traffic by its hops.

Up to 50 phones the busiest relay carries 0 to 9 % more, under the 15 % set for this. A strip of 100 or 200 is over it. We take that: most
of the additional load is texts and announces that did not arrive before, and the limits per neighbor and sender hold.

## Not measured
- 100 phones in a square, and anything over 200. A run with 350 did not fit in memory.
- Phones that take air time from each other: the simulation has none. Real phones.
- Battery.

## If large crowds become a goal
Do not cut by the number of neighbors: it hits the crowd in groups and says nothing of the size. Cut, or announce less often, when the
directory shows many phones or the relay queue is full.
