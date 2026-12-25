# ADR-049: Photos and files: small ones in parts like a voice note, large ones as a file over a direct link

Status: **Accepted** 2026-12-24 (Ruslan), photos implemented below the screens, files not yet. Order 3, D1. Amends [ADR-014](014-media-pipeline.md) (size, check of the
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
  installer (.apk) or a script is offered for saving only.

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
