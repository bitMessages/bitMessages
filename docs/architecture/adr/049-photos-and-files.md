# ADR-049: Photos and files: small ones in parts like a voice note, large ones as a file over a direct link

Status: **Accepted** 2026-12-24 (Ruslan), photos and files implemented (schema 17); the speed between two phones is not measured yet. Order 3, D1. Amends [ADR-014](014-media-pipeline.md) (size, check of the
metadata, automatic receiving) and [ADR-023](023-ble-file-limit-per-hop.md) (a small photo may be relayed). Uses
[ADR-040](040-voice-note-format.md) amendment 1 (MEDIA_MESSAGE, MEDIA_PART) and [ADR-048](048-message-features.md) (capability bits).

## Context
Nothing of photos and files is built except preview screens. The voice notes brought a path that was made generic on purpose:
a message that arrives at once, its content in up to 16 parts of 8 KiB, each an Outbox event with its own ack, over relays, across
restarts, with the text of a chat ahead of relayed parts. The first beta waits for photos and files over Bluetooth; video and Wi-Fi
come later. The speed is not measured: the documents assume 5 kB/s over GATT, so 128 KB take about 26 s and 1 MB over 3 minutes.

## Decision

### 1. Two paths, by what is sent
| | Photo | File |
|---|---|---|
| What | a picture picked as a photo, pasted, or taken with the camera | anything picked as a file, a picture as well |
| Content | re-encoded JPEG, at most **128 KiB** | the bytes as they are |
| Way | MEDIA_MESSAGE + MEDIA_PART, relays too | FILE_OFFER ... over a direct link, later Wi-Fi |
| Receiving | by itself | after a tap on the file |
| Limit over Bluetooth | 128 KiB | **1 MB**, as in the design, until the speed is measured |
| Capability | moreFeatures bit 7 | bit 8 |

A photo always takes the small path: there is no border by size that the user would have to understand. Whoever wants the
original sends it as a file.

### 2. A photo
- **Encoding.** The longest side is at most 1 280 px, orientation applied, sRGB, JPEG. Quality goes down from 80 to 50 until it fits
  in 128 KiB, then the side goes to 1 024 and 800 px. HEIC, PNG and WebP become JPEG; transparent parts become white. What does not
  fit even then, or has more than 220 megapixels, is not sent. A file that is cut off is refused on Android; iOS reads it as a picture
  without its rest, and the user sees that before sending.
- **No metadata.** The re-encoded file is checked before it is sent by our own reader of JPEG segments with a **list of what
  may be there** (tables, frame, scan, the plain JFIF header). Anything else, EXIF, XMP, IPTC, comments, a colour profile, a second picture
  after the end: it is not sent. This replaces the Kim library of ADR-014: a list of what is allowed is stricter than a
  search for what is known, and it is one small file without a dependency. At most 32 scans, because a decoder goes over the
  whole picture once for each. A CI test runs it with real metadata.
- **On the wire.** MEDIA_MESSAGE with mime `image/jpeg` and new optional fields: 0x0B width(2) height(2), 0x0C blurhash (6..40 B
  ASCII), 0x0D caption (UTF-8, 1..1 024 B), 0x0E album id(8) index(1) count(1). A bubble with the right shape, the blur
  and the caption is there before the first part. Up to **10** photos make an album; each is a message of its own, so one that is
  late or lost does not hold the others.
- **The receiver trusts nothing.** Sides of 1..4 096 px and at most 16 megapixels before decoding, the segment check again before
  the picture is shown, saved or shared; a file that does not match its SHA-256, fails the check or does not decode is broken, as a voice note is.
- **From somebody I never wrote to** a photo stays blurred until I tap it. Its parts still arrive, as those of a voice note do.
- **Caption** is changed with EDIT 0x15 (ADR-048), where an empty text then means: no caption. A build that announces photo and
  edit handles it.
- Delete, Outbox, 72 hours, Send again, relays and "waits for an update of the other app": as for a voice note.
  The text about the update is not there yet, for voice notes either: the chat says only that the message waits. Every build of the first beta
  announces photos, so it must be there before the first capability that is added after the beta.

### 3. A file
- **Offer.** FILE_OFFER 0x20 inside Noise and through the Outbox: messageId(16), senderSeq, sentAt, name (1..255 B, no path, no
  control characters), size(8), sha256(32), fileKey(32), chunkSize(2), caption. It makes the bubble. May go over relays; content never does.
- **Accept.** A tap sends FILE_ACCEPT 0x21 with the next chunk wanted, 0 at first. Also after a break and a restart: the receiver
  asks for the next one again, so there is no bitmap and no separate FILE_RESUME (0x23 is free again). Chunks go in order.
- **Chunks.** FILE_CHUNK 0x40 on the Bulk channel, only on a link to that peer: AEAD with the key of the file and the index as
  the nonce. One key belongs to one offer and one content, so no nonce is used twice; "Send again" makes a new key. The receiver
  grants credits, so a slow phone is not flooded.
- **End.** The receiver checks size and SHA-256, then FILE_COMPLETE 0x24. FILE_CANCEL 0x25 from either side, FILE_DECLINE 0x22 never
  sent by itself: a file nobody taps just stays offered. An offer ends after 72 hours; the bubble then says so.
- **Honest before sending.** The notice of ADR-014, "Files are sent as they are, including any information saved inside them",
  the size and the expected time from the speed of this link in the last minutes, or no time when nothing is known.
- **Opening.** Never by itself. Only through the system (Quick Look, a viewer of the phone), with the type taken from the name; an
  installer (.apk), a script, a web page or a certificate is only saved or shared, never opened from the chat (`FileName.canBeOpened`).

### 4. Where it is kept
- **Photos** in the database as parts, as voice notes are: small, one place, gone with the message.
- **Files** on disk, never in the database: `files/<random name>`, encrypted in blocks with a random key of its own that is in the
  database row. Deleting the row destroys the key, so what is left on the flash is unreadable; when M11 encrypts the
  database, the files are covered without another step. To open or share one, a readable copy goes to the cache of the app and is
  removed when the app is next started or left for 10 minutes.
- **Emergency wipe:** both folders are on its list, before the database. Saved messages: photos and files in Saved are always
  erased, as voice notes are. Backups of the system never take these folders.
- Below 200 MB of free space nothing new is received: the bubble says "Not enough space", the parts wait at the sender.

### 5. Text first
A text goes before the parts of photos and voice notes, and before chunks of files, which are on the Bulk channel below all messages. At most 4 parts
to a peer are under way at once, at most 2 of them overdue ones, and a waiting text goes between the fragments of a part.

Goal: about **1 second** behind a photo or a file on the same link. Measured on a simulated link with an album of ten: under 1 s for a text
written while the album is on its way, on every link tried. A text written right behind the album waits for the album's ten own messages, up to
1.5 s on the slowest direct link (3 KB/s) and 2.5 s over a relay. Accepted: a text that overtakes them would be read before the photos it is about.
The big phone test measures it over real Bluetooth.

### 6. Chats
Private: both. Saved: both, without sending. Live: neither; a picture to everybody near is not wanted. Groups (M6) decide for themselves.

### 7. Storage (after schema 15)
Schema 16: `media_photo` beside `media_message` (a table of its own: SQLDelight does not check a CHECK on an added column, and half a
photo is impossible this way), and `saved_photo` beside `saved_voice`. Schema 17: `file_message` (name, size, key, state, next
chunk) for private chats and Saved. Each a migration with a test.

## Order of work
1. Encoder, segment check, blurhash (no radio). 2. Wire, storage and delivery of a photo. 3. Picker, camera, paste, bubble,
album, viewer. 4. Files: storage with keys, transfer, then the screens. The speed is measured in the big phone test; only the
1 MB limit and the shown time depend on it.

## Options considered
| Topic | Chosen | Rejected and why |
|---|---|---|
| Photo size | 128 KiB | 1 MB of ADR-014: over 3 minutes per photo, direct link only, a second path for the same thing |
| Checking metadata | our list of allowed segments | Kim: a dependency that finds only what it knows |
| Photo format | JPEG | WebP: iOS cannot write it; HEIC: not every Android can |
| Resume | next chunk | a bitmap: needed only when chunks come out of order, and they do not |
| Files in the database | on disk with a key in the database | BLOBs: every backup, checkpoint and M11 re-encryption would copy megabytes |

## Consequences
- A photo looks good on a phone screen and is not made for printing.
- With no person nearby a file waits; a photo may travel over other phones.
- Permissions: the system photo pickers need none; the camera needs one text on iOS.
- Open until measured: whether 1 MB can become 5 MB.

## Amendment (2026-12-25): the fields of the file payloads
Fills in §3 (what the four events carry) and changes one sentence of §4. The limits, the order and "content only over a direct link" stay.

### 1. An offer has a version
Send again makes a new key and may find the peer in any state. So FILE_OFFER also carries `version`(8): the time of the offer, higher than that of
the one before. The peer keeps the highest one. A new one starts the file anew (what came of the old one is deleted), except a file that is
whole already and has the same size and SHA-256: the peer answers FILE_COMPLETE at once.
A file that is whole at the receiver never changes: an offer with other content is acked and ignored, and the name stays the one it came with.

Each offer also has a new `eventId`(16), and DELIVERY_ACK names that, not the message: a late ack of the first offer must not end the second. For the
same reason a read mark does not stand for the ack of the present offer: the message becomes Read when that ack comes.

| 0x20 FILE_OFFER | |
|---|---|
| 0x81 messageId(16), 0x82 senderSeq(4), 0x83 sentAt(8) | as in PRIVATE_MESSAGE |
| 0x84 name | 1..255 B UTF-8. The receiver cleans it as the sender does (path, control characters, marks that turn text); nothing left = malformed |
| 0x85 size(8) | 1..1 048 576; more is malformed. A higher limit needs a capability of its own |
| 0x86 sha256(32), 0x87 fileKey(32) | |
| 0x88 chunkSize(2) | 256..1 024 and a power of two, so that a stored block ends at a chunk and a chunk fits its frame; more needs a capability of its own |
| 0x89 version(8) | above 0 |
| 0x8A eventId(16) | critical, new for each offer |
| 0x0D caption, 0x05 replyTo(16), 0x06 readUpTo(16) | optional, as for a photo |

### 2. Accept, decline, complete and cancel are events
Each goes through the Outbox like a reaction: it must arrive, once, also after a restart, and over relays. So each has
0x81 eventId(16) (acked by DELIVERY_ACK), 0x82 messageId(16), 0x83 version(8), 0x84 offer(8) (the version of the offer it is about), and:

| Code | More | From |
|---|---|---|
| 0x21 FILE_ACCEPT | 0x85 nextChunk(4) | receiver |
| 0x22 FILE_DECLINE | | receiver |
| 0x24 FILE_COMPLETE | | receiver |
| 0x25 FILE_CANCEL | 0x85 reason(1): 0 the user, 1 the offer is over (72 h, or its message was deleted); any other value counts as 0 | either |

- Each phone numbers its own events of a file with `version`; the other one applies only a higher one, so a late copy changes nothing. A newer event
  takes the place of one that is not acked yet, as with reactions.
- An event about another `offer` than the stored one is acked and changes nothing.
- An accept of an offer that is over is answered with FILE_CANCEL reason 1, so nobody waits for a file that cannot come.
- An event about a file whose message is gone here is acked and changes nothing: the FILE_CANCEL of the delete is on its way.
- After FILE_CANCEL of the sender the file cannot be asked for again; after the receiver's own cancel or decline it can, while the offer stands.
- All five go only to a peer with moreFeatures bit 8. The bit is announced since the transfer and the screens are there.

72 hours: each phone counts them on its own clock, the receiver from the time the offer came.

### 3. Stored blocks (§4)
A block is 8 KiB, half of the credit window: only 15 chunks with their frames fit 16 KiB, so a block of 16 KiB would never fill up and never bring new credit.

"Encrypted in blocks with a random key of its own": the nonce of a block is 4 random bytes and the block index, not the index alone, and the random
bytes stand before the block. A block that was torn by a crash is written once more, with the same key and index and maybe other bytes: with the
index alone that would use a nonce twice, and the cipher of Java refuses to.

### 4. The bytes of a file on a link (§3)
- **Frame.** FILE_CHUNK is a frame of its own on the Bulk channel, without the header of a mesh packet: it never leaves its link, so it needs no
  TTL, dedup or relay rule. 0x40(1), fileId(8), index(4), then the sealed chunk. fileId is the first 8 bytes of SHA-256(fileKey), so it names one offer.
  Chunks of this app are 1 024 B: a frame is 1 053 B, and a link frame holds 2 048 B.
- **Credit.** LINK_CREDIT carries the **total** of Bulk bytes granted since the link came up (the bytes of the frames, without the header of the link
  frame), so a lost one is healed by the next. A new link starts at 0: nobody streams to a phone that did not ask. A total that is not higher than
  the last one changes nothing. The transport counts on both sides; `:core:messaging` grants, 16 KiB when it asks for a file and then as much
  as it has written to the disk. A sender never has more than 16 KiB under way, whatever it was granted (ADR-022). Frames beyond
  the grant are dropped and counted; the link stays.
- **Going on is up to the receiver.** After a new link, a restart of either phone, a gap, or 10 s without a chunk it sends FILE_ACCEPT with the next
  chunk it needs. The sender starts only on an accept. A chunk sent twice has the same key, index and content. One file at a time per link and direction.
- **Order.** Bulk is last in the writer, behind every message and every part of a photo or voice note, in place of the 4 : 1 of
  [ADR-021](021-multiplexer.md). After 4 KiB of other phones' relayed traffic one chunk may go, so a busy relay does not stop a file. The Bulk queue holds 4 frames.
- **Seal.** The nonce of a chunk is 12 bytes: the index, big-endian, with zeros in front. There is no associated data.
- **Silence.** After 10 s without a chunk, then 20 s, 40 s and up to every 5 minutes, the receiver asks again and grants one more window, each
  time: it cannot tell bytes that were lost from bytes that did not go yet, and with a cap a link that loses frames would stand still for good. At most
  64 chunks of a file wait for the disk; more are dropped and asked for again. A file that stands still for 10 s lets the next one to the same peer go.
- **A sender that cannot read its file** ends the offer with FILE_CANCEL, and its next file goes on. Send again offers it anew.
- **A restart of the receiver** loses less than one stored block (8 KiB) and what was under way.

Measured on simulated links with 182 B a write: 1 MB takes 49 s on the usual link and 6 min 11 s on the slowest (3 KB/s). A text written while a file
runs waits at most 80 ms and 480 ms. The big phone test measures both over real Bluetooth.
