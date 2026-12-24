# ADR-046: Live area v2: public reactions, hide on this phone, not sent, forward, search

Status: **Accepted** 2026-12-22 (lead, from Ruslan's order of that day). Implemented: §7 (not sent) and
§10 (Message privately; Block waits for M5). Extends
[ADR-011](011-signed-live-messages.md) and §5.5 ([05-wire-format.md](../05-wire-format.md)). One chat screen draws it:
[ADR-044](044-chat-kind.md), amendment.

## Context
The Live area has reply, copy and a menu. The design (canvas, C5 v2) gives it every chat feature that fits a public area:
reactions, message info, selection, forward, search, hide, and a message that was not sent. Only reactions need the wire.

The Live area stays public and signed. It still has no typing, no read or delivery ticks and no delete for everyone: each
of them would tell the area who is active, or promise what a broadcast cannot do.

## Decision

### 1. LIVE_REACTION, packet type 0x04
Broadcast, signed, TTL and timestamp rules as LIVE_MESSAGE. The signature is the packet signature with its label
`bitmessage/pkt/1` (ADR-032). The packet type is among the signed bytes, so a reaction can never pass for a message.

| TLV | Field | Size | Meaning |
|---|---|---|---|
| 0x81 | target | 16 | the messageId of a LIVE_MESSAGE |
| 0x82 | emoji | 0-35 | one emoji after rule 1 of ADR-035; empty removes yours |
| 0x83 | version | 8 | unsigned; per target `max(last + 1, now in ms)` |

- All three are required. 0x04 joins the broadcast-only types: with a recipient it is malformed.
- An older build does not process an unknown broadcast type, so it shows no reactions and nothing breaks.
- The codec is a file of its own, `wire/LiveReaction.kt`.

### 2. One reaction per person on a message
A new one replaces the old one: the highest version of a (message, person) wins, equal or lower is dropped. Private chats
allow eight. The Live area allows one, because:
- a public count reads as people, and with one per person it is;
- every change is a signed packet to everybody, about 130 B, where a private reaction goes to one phone;
- eight per person let one key fill the row under somebody else's message.

### 3. Sending
- A tap changes your own row at once. The packet goes at once too, and further changes on the same message within 2 s go as one
  packet with the last choice.
- It never enters the Outbox and is never repeated. With nobody in range it is not sent, your choice is undone, and the screen
  says so.
- System lines and messages that were not sent take no reactions.

### 4. Receiving
1. The checks of a LIVE_MESSAGE, in its order: dedup, sender budget, signature with the accepted key. The budget is shared, so
   somebody who floods reactions uses up their own messages. A reaction of an unknown signer is held under the rules and
   the caps of ADR-033 §6, together with the held messages.
2. The target must be a text message in this phone's history. Else the reaction is dropped and counted
   (`live_reaction_drops`), never kept for later.
3. At most 256 people per message are stored; more are dropped and counted.
4. An emoji this build does not know is stored as "no reaction" with its version, so an older one of that person goes.
5. A reaction makes no unread message and no notification.

**The count is what reached this phone.** Somebody who came later, or is out of range of one who reacted, sees fewer. Nothing is
repeated to repair that, and the UI promises nothing else.

### 5. Relay
One hop today, as every broadcast. When ADR-042 brings the relay of broadcasts, a LIVE_REACTION follows the rule of LIVE_MESSAGE:
verified first, then relayed. When a relay has to drop, reactions go before messages.

### 6. Hide on this phone
- Local only, for messages of others and your own. The text says that others still see it.
- `live_hidden(message_id)` names the hidden rows. The message stays in its table, so Undo removes one row, and a replay
  cannot bring it back. Every read (list, search, the newest line on Chats, the unread count) leaves hidden rows out.
- A quote of a hidden message says that the message is not here, as for one this phone never had.
- Undo is offered with the snackbar. After that there is no way back in the UI. The history setting removes both rows.

### 7. Not sent, and send again
- With nobody in range the message is stored with status `NOT_SENT` and the field is cleared. Today the text stays in the field.
- **Send again** sends the same messageId, because nobody has it, with a new time, and moves the row to the end. The app never
  sends it by itself: a public message must not go out in another place later.
- It survives "Clear on leave": that clears the history when somebody comes near again, which is when Send again is of use. The
  1-day rule and the wipe remove it. If its quoted message is gone here, the quote's id still goes along.
- `SENT` means that at least one link took it.

### 8. Message info
Sent and received time, hops, the author's full fingerprint, and "Signature checked". The signature line is always true, since an
unverified message is never stored; it explains the area rather than the message. `hops` is stored with the row and is not
authenticated: shown, never used for a decision.

### 9. Copy, forward, search, unread
- **Forward goes from the Live area to a private chat or to Saved messages. Nothing can be forwarded into the Live area:**
  one wrong tap would publish a private message. The target list leaves it out, and the repository refuses it.
- In Saved messages the label is the author's name, "Alex #B71C". In a private chat it is plain text, as every forward today.
- Search looks through the history on this phone with the search of the chat screen.
- The "new messages" line and the count on Chats use the `unread` of the Live chat row, on this phone only. The Live row is
  always muted.

### 10. Message privately, Block
- **Message privately** opens the private chat of the author's `PeerId`. Opening does not make them known (ADR-055); your first
  message does.
- **Block waits for M5** (Ruslan). Until then the menu does not show it.

## Storage
Schema 9 (`8.sqm`, ADR-055): `live_message.hops` and the status `NOT_SENT`.
Schema 13 (`12.sqm`, with this feature; 10 went to voice notes, 11 is the auto-cleanup, 12 voice in Saved messages):

| Table | Key | Columns |
|---|---|---|
| `live_reaction` | (message_id, reactor) | reactor `X''` = you, else the 16 B fingerprint; emoji, NULL = removed; version |
| `live_hidden` | message_id | hidden_at |

Both name `live_message` with a foreign key and go with it.

## Alternatives
- Reactions as a LIVE_MESSAGE with a reply and one emoji: older builds would show them as messages.
- Eight per person, as in private chats: see §2.
- The packet's timestamp instead of a version: after a clock change people would ignore your reactions for hours.
- Delete the row to hide it: no Undo, and a replay after the 30 minutes of `live_seen` could return it.
- A digest that repairs counts for newcomers: airtime for a decoration.

## Consequences
- Counts differ between phones.
- A reaction is public and signed, like a message. The menu says "public".
- Tests: replace, remove, an older version after a newer one, a target this phone does not have, a forged signature, a reaction
  held until the announce, the 257th person, a flood of one sender, hide and Undo over a restart, a replay of a hidden
  message, send again after coming back, forward into the Live area refused; two phones with the simulated air.
