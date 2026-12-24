# ADR-014: Media pipeline: re-encode, Kim check, blurhash

Status: Accepted (fixed decision) · 2026-11-27. Amended by [ADR-049](049-photos-and-files.md): photos at most 128 KiB, our own list of allowed
JPEG segments in place of Kim, photos are received by themselves; video comes after the first beta

## Context
Fixed: expect/actual image pipeline (resize, EXIF strip); Kim as a metadata validator; own blurhash in
commonMain; photos compressed to fit the BLE limit; original quality needs fast transfer; no video in v1;
blurhash (~28 B) in the offer; full file after accept; auto-download only from Verified and Favorite peers;
strip all metadata; a CI test checks the output with a metadata reader.

## Decision
| Step | Platform | Rule |
|---|---|---|
| Decode | Android `ImageDecoder`; Apple `CGImageSource` | apply orientation to pixels, then forget it |
| Resize + encode | JPEG (HEIC input converted) | quality loop until ≤ 1 MB for Bluetooth (direct link only, ADR-023); original quality = re-encode at source size (still strips metadata) |
| Strip | re-encode writes no EXIF, XMP, IPTC, GPS, maker notes; ICC kept only as sRGB tag | — |
| Validate | Kim reads the output; any metadata field present → `MetadataLeft`, never sent | runtime and CI |
| Blurhash | commonMain, 4×3 components on a 32×32 thumbnail | ~28 B in FILE_OFFER |
| Files (PDF etc. from "Files") | sent as is; no metadata rewrite. The attach sheet says so under the Files chip: "Files are sent as they are, including any information saved inside them." | developer decision 2026-11-27 |

Auto-download: only from Favorite and Verified peers, never over Bluetooth, stops below a storage floor
(design C10). Avatars use the same pipeline at 128 px, ≤ 8 KiB (ADR-016).

## Consequences
Files picked from "Files" keep their own metadata; the attach-sheet line above tells the user (design change: not drawn yet).
