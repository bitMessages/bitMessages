# ADR-052: Saved messages stay on this phone, and what a wipe keeps

Status: Accepted 2026-12-16 (PR 18, merged). The wipe rules are in the code; the separate store and key are not yet, see
"State of the code". Not device-verified.

## Context
Users want notes to themselves and copies of messages that never leave the phone (C16). C10 has a switch, "Also erase Saved
messages". With it off, an emergency wipe must keep them, while ADR-039 requires a wipe to destroy the platform key of
the secret store. PR 18 puts the kept copy in that same store, so both cannot hold.

## Decision: the chat
- One `chat` row of kind `SAVED` with no peer, made on first use.
- Nothing in it is ever sent. Since schema 8 ([ADR-045](045-message-tables.md)) its rows are in `saved_message`, and a mesh
  query reads `private_message` only; a new query that feeds the mesh must too.
- A note can reply to another Saved row (since schema 8). The quote names the author of a forwarded copy, else "You". When the
  quoted row is deleted, the quote is gone.
- You can react to a note. The reactions are rows of `reaction` with no `reaction_set` and no Outbox entry, so nothing about
  them is sent. Deleting the note deletes them.
- The copy a wipe keeps has texts and author labels only: replies and reactions are lost.
- A forwarded copy keeps the text and the author's label ("3F2A"), not the id, the time or the reply. A forward to a
  person is a new message of the user's own, with nothing about its origin.
- Forward reports success only after the text is stored (Saved) or in the Outbox (a person), and says so when it failed.
  One text that cannot be stored does not stop the others.

## Decision: the wipe
1. **Erase is the default and the fallback.** Missing choice, failed read of the choice, unreadable copy: erase.
2. **A wipe that reports success has erased.** Step 1 first clears any kept copy. If that fails, the step fails, the marker
   stays and the wipe is retried, as for the identity keys. No time limit may skip this clear.
3. **Only then, with the switch off,** Saved messages are copied: texts and author labels, nothing else. The copy has
   1.5 s. If it fails or is too slow, the erase wins and the notes are lost: an emergency wipe does not wait for notes.
   The text in Settings must not promise more than that.
4. **A resumed wipe** runs step 1 again while `app.db` still exists: it reads the choice and the notes from the old database
   over a connection of its own, with no graph and no radio. If `app.db` is gone, step 1 had finished, so the copy is
   left as it is. For this, the database step deletes `app.db` before its side files.
5. **The next launch** puts the notes back, switches the setting off again, and clears the copy.

## Decision: key destruction and the kept copy
- The kept copy moves to **its own KSafe store, `saved-keep`, with its own platform key**. `KeyVault.wipeAll()` destroys
  every entry and the key of the `secrets` store and never touches `saved-keep`.
- Clearing the kept copy means `clearAll()` on `saved-keep`: the value and its key. So with the switch on, nothing
  readable is left of an older copy either, and after a restore the copy's key is gone as well.
- The purge at the first launch after an install on iOS (ADR-039) covers both stores.
- To verify when it is built, on both platforms: `clearAll()` on one store leaves the other store's key working.

Rejected:
- *`wipeAll()` skips the entry in the shared store:* the platform key must then survive, so the wipe is no crypto-erase.
- *Re-encrypt the copy under a new key in the same store:* the same result as a second store, with key handling of our own.
- *Drop the switch:* the simplest and safest, but the user asked for the choice.

## Consequences
- With the switch off, a wipe leaves Saved texts and author labels on the phone. They can show who the user talked to.
  The note in Privacy says so; the wipe screen should too (backlog).
- Restored notes get the time of the restore, not their own.
- The restore happens once per database: the notes, the setting and a mark (`saved_restored` in `setting`) are written in one
  transaction, so a copy that cannot be cleared is neither restored twice nor overrides a later choice of the user.
- KSafe keeps values in a DataStore file, which is in iOS backups, encrypted with a key that never leaves the device.
- The size of the copy is not capped. Files and voice notes are not in Saved messages yet; before they are (M7), this ADR needs
  a rule for them, since they do not fit in a secret store.
- Until M11 the limits of ADR-039 apply to the copy as to everything else: cleared is not securely erased.

## State of the code (2026-12-16)
| Rule | State |
|---|---|
| The chat, no path to the mesh | in PR 18 |
| Wipe rules 1-5; Forward reports after storing | in the code since the fixes of PR 18's review (`docs/reviews/2026-12-16-saved-wipe-fix.md`) |
| Own store and key | with `KeyVault.wipeAll()`: protocol engineer. Until then the copy is `saved.keep.v1` in `secrets` |
