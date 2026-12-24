# ADR-048: Message features after the chat extensions: a second capability field, and editing a sent text

Status: **Accepted** 2026-12-24 (Ruslan); editing is implemented below the UI. Extends [ADR-035](035-chat-extensions.md) (events in the Outbox,
capabilities) and [ADR-044](044-chat-kind.md) (what a chat offers). Order 3, C1.

## Context
Order 3 asks for eight message features (edit, forwarded from, pin, formatting, quote a part, silent and later, delete for
both, listened). Edit comes before the first beta, the others after it. `chatFeatures` in the handshake is one byte: bits 0-3
and 5 are used, bit 4 is held for live talk, so two are left. There is no server: each phone has its own copy, and an edit is a
request to the other phone, as a delete is.

What helps: a text is built from its database row on every attempt, so a resend always carries the newest text. An event in
the Outbox (reactions, delete) already has an id, an ack, a version, parking for an older peer and a restart.

## Decision

### 1. A second capability field
- The nested TLV of the handshake's `capabilities` gets **0x02 moreFeatures**, 1..8 bytes, bit 0 is the lowest bit of the first
  byte. A shorter field means the missing bits are 0; a wrong size reads as no bits of this field, `chatFeatures` stays valid.
- Today's builds skip an unknown optional field, so they still read `chatFeatures` (a test with today's decoder proves it).
- A build announces a bit only when it handles the feature end to end.

| Bit | Feature | Payload | Number is |
|---|---|---|---|
| 0 | edit | EDIT 0x15 | decided here |
| 1 | forwarded from | field of the message | reserved |
| 2 | pin for both | PIN 0x16 | reserved |
| 3 | formatting | field of the message | reserved |
| 4 | quote a part | field of the message | reserved |
| 5 | silent | field of the message | reserved |
| 6 | listened | LISTENED 0x17 | reserved |
| 7, 8, 9 | photo, file, video | ADR-049, to be written | reserved |

Each reserved feature gets an amendment here before its code. Fast transfer (ADR-034) takes the next free nested field, not 0x02.

### 2. EDIT on the wire
Inner code **0x15**: 0x81 eventId(16), 0x82 target(16), 0x83 version(8), 0x84 text (UTF-8, 1..4 096 B). The whole new text, never
a difference. Sent only inside Noise, through the Outbox, acked by DELIVERY_ACK(eventId), only to a peer with bit 0.

### 3. The sender
- **What:** your own text messages in a private chat, for **48 hours** after sending. Not a voice note. A caption follows with
  photos (ADR-049) through the same payload.
- **Not empty, not the same:** an empty text cannot be saved; an unchanged one closes the edit and sends nothing.
- **Never tried yet** (Outbox entry PENDING with no attempt): only the row changes. Nobody saw the first text, so there is no
  event and no "edited".
- **Tried at least once:** the row changes and an EDIT event is stored in the same transaction, with
  `version = max(now, last version + 1)`. It waits until the message is Delivered, then goes. So the other phone always has the
  message when its edit comes, and a copy it got without our hearing the ack is corrected too. When it is not certain that no
  attempt was made, the event is stored: one too many does no harm.
- A newer edit closes the older event that is not acked. Deleting the message, on this phone or for everyone, closes it too.
- A message that failed (after 72 hours) is past its 48 hours and is not edited. "Send again" sends the text the row has, so an
  edit made before it failed goes with it.
- Events do not expire (ADR-035): an edit waits for the peer like a reaction.

### 4. The receiver
- Applies it only to a **text of that same sender** in their private chat, and only when the version is higher than the stored
  one. In every other well-formed case (older version, message deleted or cleaned up, not theirs, a voice note) it changes
  nothing. It is acked either way, so the sender is done.
- It does not check the 48 hours: clocks differ and an edit may wait for days. A changed app can edit later; "edited" shows it.
- An edit is no new message: no unread, no notification, no move in the chat or the list. A notification that is already shown
  gets the new text silently (ADR-058). A quote, the list row and the search show the new text. Reactions and replies stay.

### 5. What the user sees
- "Edit" in the menu of a message; the composer shows "Edit message" with the old text over it and a check mark in place of
  Send. A draft in the composer comes back afterwards. Leaving the chat ends the edit without a change.
- "edited" before the time in the bubble, on both phones. The earlier text is not kept anywhere.
- Info says when it was edited, and "The other phone still shows the earlier text" while the event is not acked. That is also
  what a peer with an older app leads to: it keeps the first text until it is updated.
- Saved messages: edit without a time limit, no event, "edited" shown. Live: no edit; the text is public, signed and gone soon.
- `ChatCapabilities` gets `canEdit` (Private, Saved).

### 6. Storage (schema 15, after the drafts)
`private_message` gets `edited_at INTEGER`, `edit_version INTEGER`, `edit_event BLOB` (null: never edited, or the edit is acked);
`saved_message` gets `edited_at`. `edited_at` is this phone's own time, never the peer's number. A migration with a test.

## Options considered
| Topic | Chosen | Rejected and why |
|---|---|---|
| Capability | a second field of 1..8 bytes | the last two bits of the first byte: used up at once; a new protocol version: both phones would have to update |
| Order of edits | a version per message, the highest wins | order of arrival: a late packet would bring an old text back |
| Edit before its message | the sender waits for Delivered | hold it in memory as reactions do: lost when the app is closed, and the old text would stay for good |
| Time limit | 48 h, as Telegram | none: old agreements could be changed quietly; 1 h: too short where phones meet once a day |
| Earlier texts | not kept | a history: more to protect and to wipe, and nobody asked |

## Consequences
- One EDIT costs one packet of 256 B and its ack.
- "Edit" cannot take back what was read. The UI does not say it can.
- Tests: today's decoder with the new field; edits out of order, twice, after a delete, of a message never tried, tried and lost,
  failed and sent again; an older peer that updates later; an edit of somebody else's message, of a voice note; restart
  between the edit and its ack; migration from 14.
