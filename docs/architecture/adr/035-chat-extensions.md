# ADR-035: Replies, reactions, delete for everyone, typing and read receipts in private chats

Status: **Decided** 2026-12-11 (developer), merged with PR #5 on 2026-12-12; not device-verified in full
([14-device-results.md](../14-device-results.md)). Changes §5.5 ([05-wire-format.md](../05-wire-format.md)), §6.1 and
§4.3. Extends the inner payloads of §5.5, the handshake payload of [ADR-029](029-identity-in-handshake.md) and the
Outbox of [ADR-009](009-transactional-outbox.md). Number 034 is reserved for the Wi-Fi Aware draft.
Reactions: one emoji per reaction and 35 B with PR #6 (2026-12-13).
Amended 2026-12-13 (lead): the receiver skips an emoji it does not know and acks the set.

## Context
PR #2 and PR #4 put the Telegram-style chat UI in place (quote block, reaction chips, emoji picker, who-reacted
sheet, delete dialog, Read note). Most of it is Preview-only because the protocol carries none of it: §5.5 names
READ_RECEIPT (0x03) and REACTION (0x04, "emoji index 0-5") but neither is implemented; `replyTo` is on the wire
in PRIVATE_MESSAGE but not stored. The design canvas (C3b) wants any emoji, several per person.

Ruslan asked (2026-12-11) for replies, reactions, delete for everyone, typing and read receipts between phones,
with typing and read receipts designed to spend as little radio airtime as possible.

What makes this mesh different from a server chat:
- Every inner payload rides in a NOISE_TRANSPORT packet padded to **256 B at least** (ADR-029). On air a 3-byte
  "typing" signal costs the same 256 B as a short text. A standalone signal is never cheap; piggybacking is.
- There is no server to hold state or arbitrate: each phone keeps its own copy, updates arrive late, twice, or
  out of order, and the other phone may run an older build.
- "Delete for everyone" can only be a request to the other phone. A modified or older app can keep the message.

## Decision

### 1. Wire: inner payloads (first byte of the Noise plaintext, then TLV §5.4)

Inner codes are a separate number space from mesh packet types and link control frames, so they cannot collide
with the Live area work (packet types ANNOUNCE 0x01, LEAVE 0x02, LIVE_MESSAGE 0x03; control frame ANNOUNCE_REQUEST
0x06). The reservation in 05-wire-format (2026-12-11) lists inner codes 0x01-0x08 as assigned and 0x09-0x0F as free
for new private payloads. This ADR keeps 0x03 and 0x04 for the features §5.5 already assigned them to (read
receipts, reactions), replacing their never-implemented payloads, and takes 0x09 and 0x0A from the free range for
the two new ones. The lead's review of PR #5 confirmed the four codes.

Why 0x03 and 0x04 sit outside the free range 0x09-0x0F: §5.5 assigned them to read receipts and reactions before
this ADR, and the reservation lists them as assigned for that reason, not because a build sends them. No released
or test build ever encoded or decoded them (the M2 receiver treats both as unknown and drops them), so giving them
new payloads breaks nothing on the air. Keeping them means the numbering still says what §5.5 says: 0x03 is read
state, 0x04 is reactions. Moving the features to 0x0B and 0x0C instead would leave 0x03 and 0x04 assigned to
nothing, spend two of the seven free codes, and still need §5.5 changed. Delete and typing are new features, so they
take the first free codes, 0x09 and 0x0A. Old builds that see any of the four codes drop them; the capability bits
(rule 2) keep this build from sending them to such a peer.

None of these payloads is signed with the identity key: they ride inside the Noise session, which already proves
who sent them (ADR-029). So the signature domain labels of ADR-032 do not apply to them.

| Code | Payload | TLVs | Delivery |
|---|---|---|---|
| 0x01 | PRIVATE_MESSAGE (existing) | + 0x05 replyTo(16) (already defined, now stored), + **0x06 readUpTo(16)** (new, optional; decoded, not sent by this build) | Outbox, DELIVERY_ACK |
| 0x02 | DELIVERY_ACK (existing) | + **0x06 readUpTo(16)** (new, optional) | owed rows, hop ack |
| 0x03 | READ (replaces the unimplemented READ_RECEIPT) | 0x81 readUpTo(16) | owed mark, hop ack, no end-to-end ack |
| 0x04 | REACTIONS (replaces the unimplemented REACTION index 0-5) | 0x81 eventId(16), 0x82 target(16), 0x83 version(8), 0x84 emoji list | Outbox, DELIVERY_ACK(eventId) |
| 0x09 | DELETE | 0x81 eventId(16), 0x82 targets(16 × 1..32) | Outbox, DELIVERY_ACK(eventId) |
| 0x0A | TYPING | 0x81 state(1): 1 typing, 0 stopped | fire and forget |

- **Emoji list (0x84):** `count(1)` then per emoji `length(1) UTF-8`; 0..8 emoji, each 1..35 bytes (the longest
  recommended emoji of Unicode 15.1, a kiss with two skin tones, is 35 B). An empty list removes all your reactions on the target. The list is the
  **whole set** of the sender's reactions on that message, in the order they were added, never a delta. The limit
  of 8 is one rule, `MessageReactions.MAX_PER_PERSON` in `core:domain`; the codec uses it.
- **What counts as an emoji:** exactly one recommended (RGI) emoji of UTS #51 (`ReactionEmoji` in `core:domain`,
  tables in `ReactionEmojiData`), checked by the sender and by the decoder. It is one of: a keycap, exactly
  `0-9 # *`, optional U+FE0F, then U+20E3; one of the 258 recommended region flags (two regional indicators); the
  England, Scotland or Wales flag, U+1F3F4, the tag letters `gbeng`, `gbsct` or `gbwls` and the cancel tag U+E007F
  (the only recommended tag sequences, so tags never carry other text); one Extended_Pictographic code point with
  an optional U+FE0F, or with a skin tone U+1F3FB..U+1F3FF when it is one of the 131 emoji that take one; or one of
  the 254 recommended ZWJ sequences (2 to 4 elements), with tones only where Unicode has them. U+FE0F may be
  present or not. The sender refuses anything else, and the receiver skips it: words ("да"), punctuation, other
  format characters (U+202E, U+200B), a lone modifier, and several emoji in one entry (eight thumbs, stacked flags,
  a made-up ZWJ chain, an emoji followed by tag characters or by a tone it does not take). The emoji picker's
  catalogue is a test set: every one of its emoji passes.
- **Unicode version:** the tables are Unicode 15.1, generated by `scripts/unicode/reaction_emoji_data.py` from
  Unicode's `emoji-sequences.txt` and `emoji-zwj-sequences.txt`. A single new emoji in a range that
  Extended_Pictographic keeps for future emoji passes. A new flag, ZWJ sequence, toned emoji or tag flag is not known to
  these tables.
- **An emoji the receiver does not know:** an entry of 1..64 bytes of valid UTF-8 that is not an emoji to this build is
  skipped: the set is applied without it (an all-unknown set is an empty set) and the event is acked, so the sender is
  done. The skipped text is never stored, shown or logged, only counted. Only a broken structure is Malformed and not
  acked: a field missing or of the wrong size, more than 8 entries, an entry empty or over 64 bytes, invalid UTF-8, a
  repeated entry, bytes cut or left over. So regenerating the tables for a newer Unicode no longer breaks older phones:
  they leave the new emoji out. A build from before this rule still drops the whole set and does not ack it.
- **version (0x83):** per reactor, strictly increasing: `max(now_ms, last_version + 1)`. The receiver keeps a set
  only if its version is higher than the stored one, so late, repeated and reordered updates converge.
- **eventId:** random 16 B, like a message id. It is what DELIVERY_ACK names, so reactions and deletes reuse the
  whole delivery machinery (Outbox, hop ack, window, retries, restart) without a second ack scheme.
- **readUpTo:** the message id of the newest message from the other side that the reader has seen in this chat.
- Every new field in an existing payload is optional (type < 0x80): an M2 build skips it.

#### Changes to 05-wire-format §5.5

The inner payload table changes in these rows (the others stay):

| Code | Inner payload | Key fields |
|---|---|---|
| 0x01 | PRIVATE_MESSAGE | messageId(16), senderSeq(4), sentAt(8), text, replyTo, readUpTo (optional) |
| 0x02 | DELIVERY_ACK | messageIds (≤ 32 per ack), readUpTo (optional) |
| 0x03 | READ | readUpTo(16) |
| 0x04 | REACTIONS | eventId(16), target(16), version(8), emoji list (0..8 emoji, 1..35 B UTF-8 each) |
| 0x09 | DELETE | eventId(16), targets (16 B each, 1..32) |
| 0x0A | TYPING | state(1) |

The old 0x03 READ_RECEIPT (messageIds, readAt) and 0x04 REACTION ("emoji index (0-5), on/off") rows go; nothing
ever sent them. The reservation note's free range becomes 0x0B-0x0F.

A new sub-table, the one place where the nested fields of the handshake's TLV 0x04 `capabilities` are numbered
(ADR-029; rule 2 below):

| Nested type | Field | Size | Meaning |
|---|---|---|---|
| 0x01 | chatFeatures | 1 | bit 0 reactions, bit 1 delete, bit 2 typing, bit 3 read; bits 4-7 free for chat features |
| 0x02-0x7F, 0x82-0xFF | free | | taken by an ADR that names them (the Wi-Fi Aware draft, ADR-034, takes its fast-transfer flags here) |

chatFeatures is one byte, so a ninth chat feature needs a new nested field, not a wider chatFeatures.

### 2. Compatibility: capabilities in the handshake

ADR-029 reserved TLV 0x04 `capabilities` (≤ 64 B) in handshake messages 2 and 3; M2 builds read and ignore it.
It now carries a nested TLV (§5.4 rules, the sub-table above): **0x01 chatFeatures(1)**, a bit mask: bit 0
reactions, bit 1 delete, bit 2 typing, bit 3 read. Absent or unknown bits = not supported; an unknown optional
nested field is skipped, an unknown critical one reads as no capabilities at all.

This **amends a fixed rule**. §5.5 says capabilities travel "only in PEER_STATE inside Noise (fixed decision)", and
ADR-004 and ADR-029 call the handshake's 0x04 slot "capabilities (PEER_STATE; empty in M2)". From this ADR on, the
capabilities a peer needs to talk to us are the handshake's TLV 0x04, a nested TLV of its own, not a PEER_STATE
payload; PEER_STATE (inner 0x05) keeps its other fields for later. The intent of the rule holds: nothing in a
public packet, everything inside Noise, and changing or stripping 0x04 breaks the handshake's AEAD tag, so a
downgrade needs the peer's static key. The session layer keeps each peer's mask in memory for the life of the session
(`SessionLayer.capabilities`); nothing is stored, because every new session announces it again. A build announces
a bit only once it handles that feature end to end (this branch announces all four).

A phone sends REACTIONS, DELETE, TYPING and READ only to a peer whose mask has the bit. To an older peer:
- reply works fully (replyTo is already in its decoder; it shows a plain message);
- reactions, deletes and read marks stay in the Outbox, **parked**: no airtime, no retry timer and no database
  write, because nothing can change before the peer's next handshake. The peer's next session unparks them and
  they go if it announces the bit (an older peer would drop them as malformed and never ack, so sending would
  only waste airtime every 30 s);
- typing is not sent at all; an owed read mark is kept and goes when the peer's next session announces READ;
- the delete dialog does not yet say when the other phone's app cannot delete for everyone (to do, see Open
  questions); the DELETE waits in the Outbox like a reaction.

### 3. Reply with quote
Stored as `message.reply_to`. The quote shows the original when it is on this phone; when it is not (deleted,
never arrived) the bubble has no quote block. Nothing is fetched from the other phone.

`message.reply_to` is fixed from this ADR on, so other features can use it (the Live area branch takes the same
column after this PR merges):
- `BLOB`, nullable, added by migration `1.sqm` (schema 1 → 2). NULL means the message is not a reply.
- The value is the 16-byte `message_id` of the quoted message, exactly as TLV 0x05 replyTo carries it on the wire.
- The quoted message is looked up **in the same chat only** (`q.message_id = m.reply_to AND q.chat_id =
  m.chat_id`), so a reply can never quote a message from another conversation.
- It is not a foreign key and is never cleared: the quoted message may never arrive or may be deleted later, and
  the reply keeps the id. Readers treat a missing original as "no quote".
- A feature that renames it, changes its type or gives it another meaning needs a new migration and an amendment
  to this ADR.

### 4. Reactions (any emoji, several per person)
- Limits: 8 emoji per person per message, 35 B each, one recommended emoji each (rule 1). The UI refuses a 9th.
- Sender: the new set is written to `reaction` + `reaction_set` and an Outbox entry (kind REACTIONS, payload
  stored) in one transaction (ADR-009). A chip is **pending** (50 %) until that entry is Delivered.
- Rapid toggles produce several entries; each is idempotent and versioned, so stale ones are harmless. When a
  newer set is written, the older entry for the same target is marked DONE in the same transaction if it is not
  acked yet, and the delivery engine drops it (one packet for the final set, not N).
- Receiver: honours a set only for a message in the chat with that peer. A set for a message it does not have yet
  is acked and **held in memory for 5 minutes** (at most 64 sets, the oldest dropped first); when the message
  arrives in that time the set is applied, as if it had come after it. A held set that expires, or is pushed out,
  is dropped. The counters `earlyReactionsHeld`, `earlyReactionsApplied` and `earlyReactionsDropped` show how
  often this happens. Held sets are lost if the process dies; the reactor's next change repairs it. Duplicates
  are acked again.
- Built: the menu row toggles the quick six, and its "+" opens the emoji picker (about 1 000 emoji in 8 categories,
  English Unicode names for search and the screen reader, no skin tones yet). The chips show the sets, and the
  +N chip opens who reacted (you first, then the peer by code), where a tap on one of yours removes it and the add
  button opens the picker.

### 5. Delete for everyone
- Only **your own** messages can be deleted for everyone; the receiver honours a target only when its sender is
  the requester. (Telegram also lets you delete the other side's messages; that is left out on purpose and is a
  decision for Ruslan, see Open questions.)
- Sender: deletes the rows and their reactions on this phone at once and closes their open Outbox entries in one
  transaction, so a message being resent (its DELIVERY_ACK lost) is never sent again after the delete. A sim test
  keeps the acks from coming back, deletes, lets the receiver's tombstone expire and checks the message does not
  return. Every deleted own message goes in a DELETE event (≤ 32 targets each), even one with no write recorded:
  its send may already be under way and reach the peer after the delete. For a message the peer never got, the
  DELETE costs one small packet and leaves a tombstone there that keeps a late copy out.
- Receiver: deletes only messages the requester wrote in its own chat, with their reactions, and keeps a
  **tombstone** for each (`deleted_message(message_id, sender, deleted_at)`, PK (message_id, sender)), so a late
  retransmit or a copy still on the mesh is acked but not shown again. A target that is this phone's own message
  or another peer's is left alone and gets no tombstone. A target that is not here gets one only while that
  sender has fewer than **1024** tombstones, so an authenticated peer cannot grow the table without end.
- Tombstones are purged at start after 96 h (the 72 h Outbox period + 24 h, as `received_id` in §6.4). **That life
  depends on the 72 h Outbox expiry, which M4 enforces; before M4 nothing expires.** Until then a peer whose
  DELIVERY_ACKs keep getting lost can resend a message deleted here after 96 h and it shows again, and DELETE and
  REACTIONS events to an older peer never expire. The sender's own resends stop at the delete (above), so once
  M4 enforces expiry only a copy held elsewhere longer than 96 h could bring a message back; see Open questions.
- Delete on this phone works for any message: an own message's send is cancelled, a peer's message is
  tombstoned so a resend does not bring it back.
- The UI never promises more than the mesh can do. Built: when every selected message is yours the dialog offers
  "Also delete for Sam" (unticked); ticked, it says "They also go from Sam's phone once that phone is in range."
  It does not yet say that a changed or older app can keep them. Nothing is shown in the chat where a message was
  deleted by the other side (as in Telegram).

### 6. Read receipts (low airtime)
- Reading: the peer's messages count as read while the chat screen is resumed (Decompose lifecycle) and the list
  holds a message from the peer. Scroll position is not used: a long backlog counts as read on opening.
- The reader keeps **one mark per chat**: `chat.read_up_to` (the newest peer message in display order) and
  `chat.read_owed`. A newer mark replaces the owed one; nothing per message is stored.
- **Piggyback first.** The owed mark rides as TLV 0x06 on the first DELIVERY_ACK chunk to that peer. Reading a
  message that arrives while the chat is open therefore costs **zero** extra packets: its DELIVERY_ACK carries the
  mark (18 B inside the same 256 B packet). This build does not attach it to PRIVATE_MESSAGE (it reads it there).
- **Coalesce otherwise.** If no ack takes it within **400 ms**, one standalone READ goes. Opening a chat with 50
  unread messages costs one packet.
- Owed until the packet carrying it is hop-acked (`read_owed` clears only if the mark did not move meanwhile);
  sent again when the peer is reachable again, and to a peer that gains the READ bit. No end-to-end ack: a lost
  mark is repaired by the next one.
- Sender side: a mark X reads the own message X and every own message of that chat that is **Delivered** with a
  lower `sender_seq` than X. Read is the last status (`setStatus` and `setDelivered` never move it back);
  `delivered_at` stays, `read_at` is set. An earlier message whose DELIVERY_ACK arrives after the mark stays
  Delivered until the next mark (no per-chat watermark is kept on the sender side).
- Setting **Read receipts** (Settings → Privacy, default on) works **both ways**, as in Telegram: off sends no
  marks and shows the peer's Read as Delivered, in the chat and the chat list. Turning it off also drops the
  marks still owed (`read_owed` cleared on every chat), so a chat read while it was on does not tell the peer
  later. The peer's marks are still stored, so turning it back on shows them. Built.

### 7. Typing (low airtime)
- **Never sent over a relay.** Sent only from a chat on screen to a peer this phone has a Ready link to (a mesh
  neighbour, not a peer reached through other phones), with an Established session that announces the TYPING
  bit. Never stored, queued or retried. The receiver also drops a TYPING with hops > 0.
- The chat sends composer changes to messaging through one conflated channel: one call at a time, the newest
  change waiting, so a stop can never overtake the start before it.
- **Start**, not keystrokes: the composer calls `setTyping` on every change and it costs nothing; one TYPING(1)
  goes when the composer gets text, and while it keeps changing a start goes again at most **every 10 s**. At most
  one packet per 10 s per chat while typing (≈ 26 B/s), nothing while idle.
- **Stop** only when it matters: sending the message needs no stop (a message from the peer clears the indicator
  on the receiver) and resets the throttle, so the next keystroke is a new start at once. TYPING(0) goes when the
  composer is cleared or the chat leaves the screen, only after a start, and not once 15 s have passed since that
  start (the receiver has dropped it already).
- Receiver: "typing…" in the chat header, in place of the reach line, until TYPING(0), a message from the peer,
  the peer leaving nearby, or 15 s after the last TYPING(1).
- Setting **Typing indicator** (Settings → Privacy, default on) works both ways too: off sends no TYPING and hides
  the peer's "typing…". Built.

### 7a. The message menu on a long message
A tap anywhere on a bubble opens the menu. When the bubble is taller than the screen, the reaction row and the
actions open at the tap point, kept inside the visible part of the screen, instead of above or below the bubble
(where they could fall off screen). Shorter bubbles keep the old placement. Unit-tested; not yet checked on a
phone.

### 8. Storage (schema 2 replies, 3 reactions, 4 delete, 5 read)

Amended by [ADR-045](045-message-tables.md): since schema 8 `message` is `private_message`, and foreign keys are on.

| Change | Why |
|---|---|
| `message` + `reply_to BLOB` (2), `read_at INTEGER` (5); status adds `READ` | reply, read |
| `reaction(message_id, reactor, emoji, position)`, PK (message_id, reactor, emoji); reactor `X''` = this phone | multi-emoji, several per person |
| `reaction_set(message_id, reactor, version, event_id)`, PK (message_id, reactor) | last-writer-wins version; pending chip |
| `deleted_message(message_id, sender, deleted_at)`, PK (message_id, sender) | tombstones for delete |
| `outbox` rebuilt without its reference to `message`, + `payload BLOB` (REACTION, DELETE entries carry their encoded inner payload; `message_id` holds the event id) | reuse the Outbox |
| `chat` + `read_up_to BLOB`, `read_owed INTEGER` (5) | this phone's read mark for the peer and whether it is still owed |

The M1→M2 schema changed in place (test phones were reset). These keep the phones' data: SQLDelight runs the
`.sqm` migrations on the next launch (`1.sqm` adds `reply_to`; `2.sqm` rebuilds `outbox` and adds the reaction
tables; `3.sqm` adds `deleted_message`; `4.sqm` adds the read columns). Foreign keys were not switched on then (they are since ADR-045), but the outbox is rebuilt rather than keep a reference that event
entries would break.

### 9. Over hops (M3)
Replies, reactions, deletes and read marks are ordinary private payloads and travel over hops like texts. Typing
is never sent over a relay (rule 7): the sender needs a direct link, and the receiver drops one with hops > 0. The 400 ms read coalescing stays; the lead may raise it for hops > 1 once M3 routing exists.

## Airtime summary (one direct link, 256 B minimum packet)

| Action | Packets |
|---|---|
| Reply | the message itself (+16 B) |
| Read a message that arrives while the chat is open | 0 (inside the DELIVERY_ACK) |
| Open a chat with N unread | 1 |
| Typing for 1 minute | 6 at most (start + one every 10 s), 0 when idle |
| Add or change reactions | 1 per final set (+ DELIVERY_ACK back) |
| Delete up to 32 messages | 1 (+ DELIVERY_ACK back) |

## Options considered
| Topic | Chosen | Rejected and why |
|---|---|---|
| Reaction encoding | whole set per reactor with a version | add/remove deltas: order and loss bugs; the 0-5 index: the design wants any emoji |
| Reaction/delete reliability | Outbox + DELIVERY_ACK on an event id | a second ack scheme; best effort (a lost delete would silently keep a message) |
| Read receipts | one mark per chat, piggybacked on acks, coalesced | one receipt per message (N packets); a per-message owed row; none |
| Typing | start + 10 s refresh, direct link only | per keystroke (dozens of 256 B packets a minute); relayed (floods the mesh) |
| Compatibility | capability bits in the handshake | protocol version bump (forces both phones to update together); send and hope (old peers never ack, retries forever) |

## Consequences
- The quick six stay as the menu row; any emoji goes through the picker. `QuickReaction` loses its "protocol
  order" role (the index is not on the wire any more).
- The architecture docs (§5.5, §6.1, §4.3) and `13-ui-coverage.md` must be updated by the lead after acceptance.
- Device runs (validation-engineer): reply, reactions both ways, delete both ways incl. a retransmit after delete,
  typing start/stop/timeout, read while open and on opening, and an old build (M2 main) against this branch.

## Open questions for Ruslan and the lead
1. Inner codes 0x03, 0x04, 0x09, 0x0A: confirmed in the lead's review of PR #5. The capability format (nested TLV
   in handshake 0x04, amending the PEER_STATE-only rule, rule 2): the review asked for the amendment and the
   sub-table, both above; the lead accepts it with this ADR.
2. Delete the other side's messages for both, as Telegram does? Recommended: no (own messages only).
3. Read receipts reciprocal like Telegram (off = you don't see theirs either)? Ruslan: yes. Built (rule 6), and
   the Typing indicator setting works the same way.
4. Edit is not in this ADR (Ruslan did not ask). It would be a seventh code reusing the eventId scheme.
5. A reaction to a message this phone does not have yet is held in memory for 5 minutes (rule 4). Confirm the
   hold time and the 64-set cap; if M3 relays show longer gaps, a persisted table can replace it.
6. Delete for everyone closes the sender's Outbox entry, so the sender never resends a deleted message (tested).
   What is left is a copy held by another phone for more than the 96 h tombstone life, which needs M3 relays, and,
   until M4 enforces the 72 h Outbox expiry, a resend from a peer whose acks keep getting lost (rule 5).
   Recommended: enforce the expiry in M4 and the 72 h packet expiry in M3 relays; nothing more is needed on one
   hop.
7. Read is counted when the chat screen is resumed, not by scroll position. Recommended: keep it until the chat
   list reports what is on screen.
8. The settings, the picker and the who-reacted sheet are built in this PR. Left for later: the delete dialog's
   note for an older peer, emoji names in the app language, skin tones and a real recent-reactions history.
