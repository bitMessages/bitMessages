# ADR-023: BLE file size limit per hop count

Status: **Decided** by the developer (changed from the recommendation) · 2026-11-27. Amended by [ADR-049](049-photos-and-files.md): a photo of at most
128 KiB goes in parts as a voice note does, relays too; files stay on a direct link

## Context
Design (approved): "Bluetooth: maximum 1 MB per file. Larger files use fast transfer". A relayed file costs
airtime on every hop and on every relay's other links. Rough cost at a 5 kB/s GATT link: 1 MB ≈ 200 s per hop.

## Options considered
| Option | User effect | Mesh cost |
|---|---|---|
| A. 1 MB at any hop count | photos always go | a 1 MB file over 3 hops blocks 3 relays' links for minutes |
| B. 1 MB direct; 256 KB for 2-3 hops; nothing beyond 3 hops (was recommended) | photos compressed harder when relayed | bounded |
| **C. Direct link only (chosen)** | a photo to a peer who is not nearby waits | relays never carry file data |

## Decision
C for v1.
- Files and photos go only over a direct link (1 hop): BLE Bulk channel, up to 1 MB per file, or fast transfer.
- FILE_OFFER, FILE_ACCEPT, FILE_RESUME, FILE_COMPLETE (small, inside Noise) may be relayed; FILE_CHUNK is
  sent only on a link bound to the peer (`hops == 0`); relays drop FILE_CHUNK (`relay_file_drops`).
- Private chat: the transfer waits in the Outbox (Offered / Paused) until the peer is nearby, within the Outbox
  period. Group: photos go only to members who are nearby now (design: media in groups never waits).
- UI text for a peer who is not nearby: **"This photo goes when Sam is nearby."** (design change: not drawn yet).
- Relayed file transfer is a later milestone (M12 in [12-milestones.md](../12-milestones.md)); it needs a new
  ADR with per-hop limits.

## Consequences
- The compression target is fixed (≤ 1 MB) and does not depend on the hop count.
- No file data on relay links → mesh frames on relays never wait behind Bulk.
