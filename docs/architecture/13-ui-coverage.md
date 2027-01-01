# 13. UI coverage

Every screen and state in the design canvas, mapped to the domain data and the mechanism that produces it.
"Gap" rows need a decision or a design change.

| Screen | States in the design | Data source (domain) | Mechanism |
|---|---|---|---|
| C1 Onboarding | welcome, how messages travel, permissions, Bluetooth refused (blocking), create identity (colour from key), no nickname error, my QR code | `IdentityRepository`, permission state | `KeyVault.createIdentity` only after `Absent`; colour = fingerprint[0] mod 8; QR from `VerificationService.myQr` |
| C2 Home | normal, scrolled, network details sheet, swipe (Pin / Archive), multi-select, delete + Undo, empty, no peers (snackbar once), Bluetooth off + 1 failed | `ChatRepository.chats`, `NetworkRepository.status` | sections from `chat` flags; chip = `PeerDirectory.area` (in this area / nearby 1 hop / via hops); Undo = `hidden_at`, hard delete after the snackbar; "You left the area. 2 groups moved to Recent." when `area.inArea` drops to 0 |
| C3 Private chat | normal (Delivered + Read 14:04), scrolled, typing, keyboard 5 lines, empty, no peers, error failed + peer reachable, out of range queued | `ChatRepository.messages`, `PeerRepository.peer` | delivery machine §4.3; header reach + transport + lock from `PeerDirectory` + `SessionManager`; "Sam is reachable now." + Send again = Failed + reachable; system lines from reachability transitions |
| C3 Attachment sheet | full / partial / no access, original quality on/off, Bluetooth only (original needs fast transfer), sent | `MediaPipeline`, `FastTransferAvailability` | "Send 2 · 1.4 MB" = sum of `PreparedMedia.bytes`; files > BLE limit disabled when only Bluetooth reaches the peer |
| C3/C4 Album grid | 1-6+ photos, tiles: blurred, downloading, failed, done; sender queued; request with / without pair; group album | `FileTransfer.progress` | album = N transfers under one message; blurhash from the offer |
| B1-B3 Message actions | long press menu, react (6 emoji), swipe reply, reply preview, quote, highlight, info sheet, chat menus, live-area menu | `ChatRepository` | REACTION, `reply_to`; Info: sent, delivered, read times, transport, hops (from the ack's `ReceivedPacket.hops`) |
| C4 Group chat | normal, menu, member list "8 members", > 50 % out of range, out of range (text waits, photos off), empty | `GroupRepository` | §3.4, epoch machine §4.4; "more than 50 %" from member reachability |
| C5 Live area (the shared chat screen, `ChatKind.Live`) | normal (nickname with its code, verified icon), author menu, empty, left the area, not sent | `ChatRepository` | signed LIVE_MESSAGE (ADR-011); #suffix = 4 hex of the fingerprint; "Alex joined the area" from announces; with nobody near a text stays as not sent (ADR-046 §7) |
| C6 People / C8 New chat, New group | people, search, no peers, empty; New message (verified people, then those in this area; Bluetooth off, no peers); Scan QR code; New group: people, name and avatar ([ADR-061](adr/061-groups.md)) | `PeopleRepository.people` | sections: In this area now, Favorites, Verified, Recently seen; a peer changes section only after 10 s (design rule, applied in the store) |
| C7 Profile and verification | not verified, verified, muted, scrolled, menu, out of range, blocked, block confirm, my QR (30 s), scan any, camera permission, scan, compare, waiting, scanned phone, verified each other, different code (both sides), compare success, mismatch | `PeerRepository.peer`, `VerificationService` | §3.6; the page is built from the parts of the group page (`DetailsPage`). Not there: favorite, status text, fast transfer |
| Call (private, debug builds only: `BuildMode.CALLS`) | button reasons (not in range, mesh off, phone too old, this phone cannot), microphone asked and refused, calling, incoming, connecting, talking, muted, weak (3 s), still talking? (1 h), no answer, declined, busy, lost, ended; strip on top and tile; line in the chat, in the list of chats; Android and iPhone notification | `CallRepository`, `PastCall` | one `CallComponent` in a slot of the root draws the page, the strip and the tile; TALK_OFFER/ANSWER/END inside Noise, TALK_FRAME on the direct link ([ADR-047](adr/047-live-talk.md)) |
| Call in a group (debug builds only) | start and join questions, bar in the chat, connecting, people as tiles, who speaks, no sound from somebody, weak, low battery of the host, too far from the host with Try again, full, crowded, somebody was first, host left, ended; strip and tile | `GroupCallRepository` | the host's phone mixes: each other member has a private call with it; the group learns of it by CALL inside GROUP_MESSAGE (ADR-065) |
| Live call (debug builds only) | listen and open questions, warning before the first Talk, nobody speaks, somebody speaks, you speak with the time left, pause after a turn, somebody was first, weak, no sound, too far to hear, muted for me, microphone refused, ended; people who spoke; bar in Live, strip and tile | `LiveCallRepository` | LIVE_VOICE, signed and open; sound only over links that asked (ADR-065) |
| C9 Outbox | normal (private + group), empty, no peers, error (2 failed, group not delivered to 4) | `OutboxRepository.items` | §4.3 table; "Fails in 70 h" = `expires_at − now` |
| C10 Settings | main, Bluetooth off, theme, privacy, network (+ scrolled), data and storage (ADR-063), about, turn off mesh, unpair, blocked list, battery mode, group history, live history, Outbox period, auto-download, large text | `SettingsRepository` | each choice is a `setting` row; battery mode → power profile §8.6; "Protocol version" from §5.9 |
| C11 Wipe | ready, holding (3 s), error, after wipe = C1 | `WipeService.state` | §3.7 |
| C11 entry points | Android static shortcut, iOS quick action | — | §7.3, §7.4 |
| C12 Media | request (verified: pair / unknown: no pair), progress + cancel, paused, needs fast transfer, viewer, share sheet, iPhone↔Android hotspot dialog + iOS alert | `FileTransfer`, `LocalLinkTransport` | §4.5; share passes the file only |
| C13 Pairing | (on hold in the design) | `LocalLinkTransport.availability` | M10 after the technical test |
| A1-A6 Accessibility | large text, labels, focus, reduce motion | UI only | labels need full status text (reach, transport, encryption) from the same snapshots: no extra data |

## Gaps

| Gap | Status |
|---|---|
| Mic button "Record voice note" (C3, C4 composer) | **Decided by the developer:** keep the button visible and disabled ("Not available yet"); voice notes after the beta. [ADR-017](adr/017-voice-note-deferred.md). Design change: the disabled state is not drawn. |
| "Add photo" avatar (C1, C10) | **Decided by the developer:** shared inside Noise, small, on request. [ADR-016](adr/016-avatar-sharing.md). Design: other screens still show initials; they need an avatar-image variant. |
| Photo to a peer who is not nearby | **Decided** (ADR-023): files go only over a direct link in v1. Text: "This photo goes when Sam is nearby." Design change: not drawn yet. |
| Files keep their own metadata | **Decided:** under the Files chip in the attach sheet: "Files are sent as they are, including any information saved inside them." (ADR-014). Design change: not drawn yet. |
| C13 Android-iPhone PIN frames | Wi-Fi Aware Android-iPhone is not proven; hotspot needs no PIN. The Android PIN UI may never be needed (ADR-015). |

## Status icon map

From the design's status icon map (`Icons.dc.html`, given by the developer on 2026-11-27). Material Symbols
Rounded, sizes 20 / 24 / 28 / 32, `opsz` = size, `wght` 400, `GRAD` 0. In code the glyphs are vector XML from
google/material-design-icons, which has opsz 20, 24, 40 and 48 only: 14-20 dp icons use opsz 20, 24 dp icons
opsz 24, and the 32 dp heroes also use opsz 24 (decided by the developer, 2026-12-01). FILL 0 and colour `on-surface-variant`
unless stated. The screen-reader label is the status name. Each icon maps to exactly one domain value.

| Group | Status | Icon | Colour / fill | Domain source |
|---|---|---|---|---|
| Transport | BLE mesh | `bluetooth` | on-surface-variant | `Bearer.Gatt` / `L2cap` on the path |
| Transport | Fast transfer | `wifi_tethering` | — | `Bearer.WifiAware` / `Hotspot` |
| Transport | Bluetooth off | `bluetooth_disabled` | error | `NetworkStatus.bluetooth == Off` |
| Reach | Nearby / peer count | `radar` | — | `Reachability.Nearby`, `AreaSummary.inArea` |
| Reach | Via N hops | `route` | — | `Reachability.ViaHops(n)` |
| Reach | Out of range | `link_off` | — | `Reachability.OutOfRange` |
| Delivery | Sending | `schedule` | — | `DeliveryStatus.Sending`: on the way to the next phone |
| Delivery | Sent | `check` | — | `Sent`: the next phone has it (hop ack, ADR-028) |
| Delivery | Delivered | `done_all` | — | `Delivered`: the recipient stored it (end-to-end ack) |
| Delivery | Read | `done_all` | primary in the chat only; in chat rows same as Delivered | `Read` |
| Delivery | Queued | `outbox` | — | `Queued` |
| Delivery | Failed | `error` | error | `Failed` |
| Trust | Encrypted | `lock` | — | the chat kind: every private chat (and group chat) is end-to-end encrypted, so its header always shows it; not the session state |
| Trust | Public | `public` | — | live area |
| Trust | Group | `group` | — | `ChatKind.Group` |
| Trust | Verified | `verified` | — | `Trust.Verified` |
| Trust | Favorite | `star` | FILL 1 when on | `Peer.favorite` |
| Trust | Blocked | `block` | — | `Peer.blocked` |
| Actions | Scan QR code | `qr_code_scanner` | — | — |
| Actions | My QR code | `qr_code` | — | — |
| Actions | Emergency wipe | `delete_forever` | error | — |
| Actions | Incoming media | `download` | — | `TransferState.Offered` (receiver) |

The mapping lives in the feature `mapper/` code as one exhaustive `when` per group, so a new domain status
does not compile until it has an icon.
