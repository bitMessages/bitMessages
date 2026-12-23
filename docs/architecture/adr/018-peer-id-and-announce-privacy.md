# ADR-018: Peer ID and announce contents

Status: Accepted · 2026-11-27. Amended 2026-12-22 by [ADR-055](055-peer-and-avatar.md): the announce carries a 3-byte
avatar seed. Photos stay out of it.

## Context
Every packet carries a sender ID. The design shows nicknames and `#fingerprint` suffixes to everyone in the
area, so the identity is public in the area by product choice. bitchat documents the same trade-off: its
8-byte sender ID derives from the static key and is linkable across sessions (bitchat `WHITEPAPER.md` §3, §7).

## Options
| Option | Pros | Cons |
|---|---|---|
| A. `PeerId` = first 8 bytes of the fingerprint; announce = nickname + public keys, signed (chosen) | simple; stable reachability; matches the design's public `#fingerprint` | a listener can follow a phone between places |
| B. Rotating ephemeral IDs, keys only inside Noise | less tracking | People list and live area need identity anyway; complex mapping; more handshakes |
| C. A + announce neighbor lists (as bitchat) | topology knowledge for routing | hands the local graph to any sniffer |

## Decision
A. Fingerprint = `SHA-256("bitmessage/fp/1" ‖ noiseStaticKey ‖ signingKey)`; shown as the first 16 bytes
(8 groups of 4 hex). Announces carry no neighbor lists, no capabilities, no status text, no avatar.
Rotating IDs are a post-beta item (privacy ADR then).

## Consequences
Recorded in the risks (metadata exposure). The onboarding copy already says the nickname is seen by people nearby.
