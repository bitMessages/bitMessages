# ADR-035 amendment (draft): a reaction emoji this build does not know

- Status: draft for the lead; decision of 2026-12-13.
- Amends ADR-035 §1, "Emoji list" and "What counts as an emoji". No change to the bytes a sender writes.

## Context
The receiver took a REACTIONS payload with one emoji outside its list as Malformed: dropped, never acked. The list
follows a Unicode version, so a newer build can send an emoji an older one does not know. The sender then repeated the
event until it expired, and the receiver lost the known emoji of the same set too (PR 6 review, finding 1).

## Decision
1. The decoder separates structure from meaning.
   - **Structure**, still Malformed (dropped, counted, not acked): missing or wrong-sized fields, a count over 8, an
     entry of 0 bytes or over 64 bytes, invalid UTF-8, the same entry twice, bytes cut or left over.
   - **Meaning**: an entry of 1..64 bytes of valid UTF-8 that `ReactionEmoji` does not accept is skipped. The set is
     applied without it and the event is acked.
2. Version and eventId work as before. A set whose entries are all skipped is an empty set: it replaces (removes) the
   older one, because the sender no longer has those reactions. A resend is a duplicate: acked, not applied.
3. A skipped string is never stored, shown, logged or put in an error text. Only the number of skipped entries is
   counted (`InboxCounters.unknownReactionsSkipped`).
4. The sender keeps the strict check (`ReactionEmoji`, its own byte limit). The 64 bytes are the receiver's bound only:
   room for longer sequences than today's longest emoji (35 B), and at most 8 x 65 + 1 bytes for the list.

## Consequences
- The reactor sees its own reaction as delivered; the other phone does not show the unknown one. After an update the old
  set is not repaired: the reactor has to change its set, which sends a new version.
- Text as a "reaction" (a word, U+202E) from a modified client is still never shown. It is now acked, which tells the
  sender nothing it does not learn from the hop ack.
- Builds before this change still drop such a set without an ack. The delivery backoff and the window share for overdue
  entries (section 8.2) limit that cost.

## Text to replace in ADR-035 §1
"Anything else ... makes the whole REACTIONS payload Malformed" becomes: "The sender refuses anything else. The receiver
skips such an entry (up to 64 bytes of valid UTF-8), applies the rest of the set and acks the event; only a broken
structure is Malformed."
