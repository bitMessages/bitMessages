# Draft: ADR-040 amendment 1, voice notes in Opus, sent in parts inside the private chat

Status: **Draft** for the lead, 2026-12-22. Ruslan's decisions of 2026-12-22, relayed in the task "Довести фичи
BitMessage, отключённые флагами": the note travels inside the encrypted private chat, not as a new outer packet and not
on 0x0F ("Да, передай агенту"); Opus at about 12 kbit/s, a small first packet with the length and the bars, and listening
before the whole note has arrived ("Да, все три"); up to 60 s, sent in ordered parts ("60 секунд частями"). Resume
after a broken link stays with M7. Not device-verified. The inner codes and the capability bit below are proposals:
ADRs are the lead's, so this file names them and the lead takes or moves them.

## Context
ADR-040 sends a voice note as an AAC file over FILE_OFFER and FILE_CHUNK (M7, a direct link). Neither exists yet, and
M7 is far. One encrypted message holds at most 64 KiB after reassembly (§5.6) and one TLV value at most 16 383 B
(§5.4), so a 60 s note of about 90 KB cannot be one message.

## Decision
### 1. Codec 2: Opus frames, length-prefixed
- 16 kHz, mono, 12 kbit/s constant, frames of 20 ms: the settings of ADR-047 §2, through the same `SpeechCodec` (the
  phones' own encoders: `MediaCodec` `audio/opus` on Android 10 and later, `AVAudioConverter` `kAudioFormatOpus` on iOS;
  kopus stays in reserve as there).
- The note's content is the frames in order, each `length(1) ‖ opus frame`, length 1..255. At 30 B a frame that is
  31 B per 20 ms, about 1.55 KB/s, **at most 93 KB for 60 s**. The length byte costs 3 % and keeps a note readable if an
  encoder does not hold exactly 30 B.
- No container, no stream header: the receiver builds the decoder's header itself, as ADR-047 does.
- `VoiceCodec` id **2** = this format. Id 1 (AAC-LC in MPEG-4) stays defined; this build sends only 2.
- Constant bitrate as in ADR-047, so the size of a note tells its length and nothing about what is said.

### 2. Two inner payloads inside Noise
| Code | Payload | Fields |
|---|---|---|
| 0x13 | MEDIA_MESSAGE | 0x81 messageId(16), 0x82 senderSeq(4), 0x83 sentAt(8), 0x84 mime (UTF-8, 1..64 B; `audio/opus` now), 0x85 size(4), 0x86 parts(1), 0x87 sha256(32); for `audio/*` also 0x88 codec(1), 0x89 durationMs(4), 0x8A waveform (1..64 B, each 0..255 one bar); 0x05 replyTo(16), 0x06 readUpTo(16) |
| 0x14 | MEDIA_PART | 0x81 partId(16), 0x82 messageId(16), 0x83 index(1), 0x84 data (1..8 192 B) |

- MEDIA_MESSAGE is the message: it has a message id, a sender sequence and a time like PRIVATE_MESSAGE, and it is
  acked by DELIVERY_ACK like one. It is small (about 150 B), so the bubble with its length and bars shows at the peer
  at once.
- MEDIA_MESSAGE is generic on purpose: a picture or a small file can use it later with another mime and no codec or
  waveform. In this build `codec`, `durationMs` and `waveform` are required for `audio/*`; a mime this build does not
  know is shown as "Update BitMessage to open this", acked, and its parts are stored and acked as they come, so a later
  build can open it.
- MEDIA_PART `index` carries the next piece of the content, in order, of at most 8 192 B and cut **on a frame border** so
  each part plays alone; the content is the parts joined by index.
  Each part is an event of its own in the Outbox with its own id (`partId`), acked by DELIVERY_ACK like a reaction set,
  so **a lost part is sent again on its own**, not the whole note.
- Limits: `parts` 1..16, `size` ≤ 16 × 8 192 = 131 072 B. Parts end on frame borders, so they differ in size: the
  receiver checks `sum(part sizes) == size` and the SHA-256 when the last part is in.
- Both payloads are sent only to a peer whose handshake sets bit 5 (`0x20`) of `chatFeatures`, **"voice notes"**. For
  any other peer they wait in the Outbox, as reactions do. Bit 4 stays live talk (ADR-047).

### 3. Order and listening early
- The sender queues MEDIA_MESSAGE first, then the parts in order, in one transaction (ADR-009).
- The receiver stores the message at once and each part as it arrives. A part that comes before its MEDIA_MESSAGE is
  not acked and is dropped; the Outbox sends it again. A part from another sender than the message's, an index over
  `parts`, or a second copy of a part already stored is acked and dropped.
- Play can start once part 0 is in: the player decodes the parts it has in order and waits at the first missing one,
  showing "Loading". The bubble shows how much has arrived.
- When every part is in and the sizes and the SHA-256 match, the note is complete. A note whose hash does not match is
  shown as "This voice message could not be received" and its parts are deleted; the parts are acked anyway, because
  sending them again would not help.

### 3a. Delivered and the 72 h limit (review of PR #59, 2026-12-23)
- The sender shows the note **Delivered only when the MEDIA_MESSAGE and every part are acked**, in whatever order
  the acks come. Until then the hop ack of the MEDIA_MESSAGE shows Sent.
- The note goes for the Outbox period of ADR-025, **72 h** (`expires_at`). At each start and every 5 minutes the
  sender closes a note whose message or parts are still open past it: those entries are EXPIRED, nothing of the note
  goes again, and the note is **Failed** ("Not delivered"), a final status.
- The receiver waits as long for the parts, **72 h from the arrival of the MEDIA_MESSAGE** (`received_at`), checked at
  each start and every 5 minutes: a note still missing parts is then **broken** (`BROKEN`, parts deleted, final). A part
  that comes after that wait is acked and not stored, so the sender stops sending it.
- A received part keeps the id the peer gave it; that id never names an entry of this phone's Outbox.
- Plain texts and other events do not expire yet; they get the same limit with the text Outbox expiry.

### 4. Storage
A migration of its own (provisional number; renumbered after the lead's 10 and 11 before it reaches `main`):
- `media_message`: message id (references `private_message`, cascade), mime, size, parts, sha256, codec, duration,
  waveform, state (`RECEIVING`, `COMPLETE`, `BROKEN`). The `private_message` row has an empty body; an own note that
  did not arrive in time has the status `FAILED`, which needs no new column.
- `media_part`: message id (cascade), index, data. Delete, Clear history, Delete chat and the wipe remove it with the
  message.
- The sender keeps its own copy the same way, so its note plays from the database too, and the voice-drafts folder is
  emptied when the note is sent.

### 5. Links and relays
Parts go the way any message goes, also over relays. An 8 KiB part is about nine fragments of 960 B on each hop, and a
60 s note is twelve parts. ADR-023 keeps big files on direct links; a voice note is small enough for the mesh. If
the device tests show relays suffering, the sender holds parts (not the MEDIA_MESSAGE) until the peer has a direct
link: a change of the sender only.

### 6. What changes in ADR-040
- The format section: codec 2 is the one sent; AAC-LC stays readable as id 1 for nothing that was ever sent (no build
  sent voice notes).
- The FILE_OFFER line: replaced by §2 here; FILE_OFFER of media kind `audio` is no longer how a voice note travels.
- The module rule stays: `VoiceFormat`, `VoiceCodec` and `SpeechCodec` live in `core:domain/domain/audio`.

## Alternatives
- One message of up to 64 KiB, 30 s at most: Ruslan chose 60 s in parts.
- FILE_OFFER and FILE_CHUNK of M7: the right home for photos and files, too far for voice now.
- A part as one entry that is resent whole: a lost fragment would cost the whole note.

## Consequences
- Inner codes 0x13 and 0x14 and `chatFeatures` bit 5 are taken, once the lead accepts.
- A listener on the air sees a message of about 90 KB, not what is said.
- The Outbox holds up to 17 entries per note; a 90 KB note stays in it, duplicated in `media_part`, until it is acked.
