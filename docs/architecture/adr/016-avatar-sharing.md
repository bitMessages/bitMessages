# ADR-016: Avatar shared inside Noise

Status: Decided by the developer ("Share inside Noise") · 2026-11-27. Amended 2026-12-22 by
[ADR-055](055-peer-and-avatar.md): photos come after the beta. Until then the avatar is generated from a 3-byte seed in
the announce, and today's initials become its kind "letter". The rules below hold for the photo.

## Context
C1 has "Add photo"; other screens draw initials on the identity colour. Options offered: local only, share
inside Noise, remove.

## Decision
- The avatar goes through the media pipeline at 128 × 128 px, ≤ 8 KiB, metadata stripped (ADR-014).
- PEER_STATE carries `avatarHash` (SHA-256, first 8 bytes). A peer with a session that lacks this hash sends
  AVATAR_REQUEST; the owner answers AVATAR inside Noise. Never in announces.
- Cached per peer in `avatar/<hash>`; deleted with the peer row, and by the wipe.
- Blocked peers never receive it.

## Consequences
- Design: C2, C3, C6, C7 rows need an image variant of the avatar (initials stay the fallback).
- ≤ 8 KiB per new session is cheap; only on hash change. Milestone M7 (needs the pipeline).
