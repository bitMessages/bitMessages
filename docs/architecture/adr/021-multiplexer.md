# ADR-021: Multiplexer: L2CAP vs GATT for mesh frames

Status: **Decided** by the developer · 2026-11-27: option B

## Facts
| Fact | Source |
|---|---|
| L2CAP Android → iPhone 34-51 kB/s with DLE; iPhone → Android server ~37 kB/s | Blue Falcon #330 comments (task input) |
| GATT requests share the link queue with L2CAP data; an unpaced stream starves them, the 30 s ATT timeout fires, the link drops | same |
| Reliable: finish GATT work before streaming (3 s pause worked) or pace the sender (30 kB/s worked) | same |
| Android L2CAP `write()` returns before the data is sent | same |
| iOS channel closes 0.5-0.8 s after `close()`; do not reopen the same PSM at once | iOS behaviour; reopen bug fixed in Blue Falcon #338 (merged) |
| Peripheral L2CAP server `publishL2capChannel` merged 2026-11-26; on the fork checkout (`master` f3d4d64) | Blue Falcon PR #330, #340, ADR-003 |

## Options
| Option | Pros | Cons |
|---|---|---|
| A. Everything on GATT | one bearer; works today | slow (a few kB/s); 1 MB photo takes minutes |
| B. After L2CAP opens, **all** frames (Control, Mesh, Bulk) go over L2CAP with priorities; GATT only for link setup and as fallback (recommended) | no GATT traffic while streaming → no ATT starvation; mesh frames keep priority over file chunks | one more state (`Upgrading`) |
| C. Mesh frames on GATT, only file chunks on L2CAP | mesh path unchanged | exactly the measured failure: GATT writes starve behind the stream unless both are paced |

## Decision
B, from M7. M1-M6 use A. Rules: upgrade 3 s after `Ready`; no GATT request during an L2CAP stream; pace Bulk
at 30 kB/s (tune); strict priority Control > Mesh, Mesh : Bulk = 4 : 1 by bytes; on L2CAP failure fall back to
GATT and do not retry L2CAP for 5 min.

## Amendment (2026-12-25)
Mesh : Bulk = 4 : 1 is replaced: Bulk goes last, with one frame after each 4 KiB of relayed traffic ([ADR-049](049-photos-and-files.md), amendment §4).
