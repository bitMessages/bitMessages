# ADR-052: Saved messages stay on this phone, and what a wipe keeps

Status: Accepted 2026-12-16 (PR 18, merged); amendment 1 accepted 2026-12-23. The wipe rules are in the code; the separate store and key are not yet, see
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
- The size of the copy is not capped. Files are not in Saved messages yet; before they are (M7), this ADR needs a rule for
  them, since they do not fit in a secret store. Voice notes have theirs in amendment 1.
- Until M11 the limits of ADR-039 apply to the copy as to everything else: cleared is not securely erased.

## State of the code (2026-12-16)
| Rule | State |
|---|---|
| The chat, no path to the mesh | in PR 18 |
| Wipe rules 1-5; Forward reports after storing | in the code since the fixes of PR 18's review (`docs/reviews/2026-12-16-saved-wipe-fix.md`) |
| Own store and key | with `KeyVault.wipeAll()`: protocol engineer. Until then the copy is `saved.keep.v1` in `secrets` |

## Amendment 1 (2026-12-23, accepted by Ruslan): voice notes in Saved messages
In the code since schema 12 (2026-12-23). It answers the open point of "Consequences" for voice notes; files are still without a rule.

### The chat
- `ChatKind.Saved` gets `sendsVoice` (ADR-044). A note is recorded and played as in a private chat, up to 60 s, and is stored
  only on this phone: no parts, no Outbox entry, no ticks, no 72 h limit. The status is "saved" at once.
- Storage: a table of its own, `saved_voice`, one row per note: `message_id` (key, names `saved_message`, goes with it),
  codec, duration, waveform and the Opus bytes, at most 93 KB. **Not `media_message` / `media_part`:** they name
  `private_message`, which feeds the mesh, and nothing here may reach a mesh query. The `saved_message` row has an empty text.
- Forward stays for texts. A voice note is not a target or a source of it yet.

### The wipe
6. **An emergency wipe always erases the voice notes of Saved messages, also with "Also erase Saved messages" off.** The
   copy has 1.5 s and lives in a secret store; audio does not fit in either. An encrypted file with its key in that store was
   rejected: one more thing that outlives a wipe, and one more that can fail in the middle of it.
7. The copy leaves a voice row out altogether, so no empty note comes back. This holds for the hold and for a resumed wipe,
   which reads the old database itself and must accept databases with and without `saved_voice`.
8. A note that plays or is recorded during the wipe stops first, and its decoded file in the drafts folder goes with the drafts.
9. **The app says so where the choice is made.** In Settings under the switch when it is off, and on the wipe screen:

| String | Text |
|---|---|
| `saved_wipe_erase_off` | Text notes are usually kept after a wipe. Voice messages are always erased. |
| `wipe_body_keep_saved` | This erases all chats, your identity and the voice messages in Saved messages. Text notes there usually stay on this phone, and the ones forwarded there can show who you talk to. You cannot undo this. |

   The texts change in the pull request that brings the voice notes, not before: until then there are none to erase.

### Schema
Schema 12, `11.sqm`: `saved_voice` alone. Schema 11 is the auto-cleanup (`peer/sweep`), which merges first. The reactions of the
Live area take schema 13 (ADR-046).

### Tests it needs
Migration 11 to 12 with data kept; a wipe with the switch off keeps the texts and no voice row, by the hold and resumed from an
old database; deleting a note deletes its audio; no query of the mesh sees it; the texts above in both places.
