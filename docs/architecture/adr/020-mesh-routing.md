# ADR-020: Mesh routing scheme

Status: **Decided** by the developer · 2026-11-27: option B. The TTL clamp of 5 is gone since 2026-12-29 ([ADR-062](062-hop-limit.md)). The neighbor shortcut takes only a bound link since [ADR-064](064-route-by-bound-link.md)

## Context
Maximum 7 hops. Links appear and vanish as people walk. Bandwidth per GATT link is a few kB/s; L2CAP
34-51 kB/s measured (Blue Falcon #330). Cost model: a node with `d` links relays one packet with `d − 1`
link writes; a flood costs about `2E − N + 1` writes for `N` nodes and `E` links.

Example: 16 phones, 6 links each (E = 48): one flooded packet ≈ **81 link writes**. Announces every 15 s from
16 phones ≈ 86 writes/s area-wide, ≈ 5 writes/s and ~0.7 kB/s per phone.

## Options
| Option | Battery / bandwidth | Robustness under churn | Complexity |
|---|---|---|---|
| A. Pure flood + TTL + dedup (bitchat baseline) | highest: every node relays every packet once per link | best: no route state | low |
| B. Flood + dedup + **neighbor shortcut** (directed packet to a 1-hop recipient goes only on that link) + **counter-based suppression** for broadcasts (skip relay if the packet was heard on ≥ 2 links during a 20-80 ms jitter) + TTL clamp 5 when a node has ≥ 6 links (recommended) | ~40-50 % fewer writes in dense rooms (estimate, to measure in the 16-node sim); directed traffic to neighbors costs 1 write | as A | medium |
| C. Reactive source routing (DSR/AODV-like) | lowest when stable | poor: every link break costs a new route flood; BLE churn is high | high |
| D. Probabilistic gossip (relay with p < 1) | tunable | delivery holes in sparse chains | medium |

bitchat uses ideas of B (dense-graph TTL clamp, deterministic fanout subsets, split horizon; `WHITEPAPER.md` §4).

## Decision
B for v1. Directed packets are never suppressed (only deduped) and always split-horizon. The header keeps a
reserved flag bit so a source route could be added later without a new major version. Accept B only if the
16-node sim stays within 60 % of A's writes with 100 % delivery.
